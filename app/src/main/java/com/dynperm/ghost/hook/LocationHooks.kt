package com.dynperm.ghost.hook

import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import com.dynperm.ghost.core.LocationAccess
import com.dynperm.ghost.core.PolicyEngine
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.Executor

/**
 * 定位权限 Hook。
 *
 * 双层拦截：
 * 1) LocationManager 层：getLastKnownLocation / isProviderEnabled / 定位回调监听器；
 * 2) Location 对象层：对 getLatitude / getLongitude / getAccuracy 等 getter 做结果净化。
 *
 * 这样即便定位来自 GMS FusedLocationProvider 或其它封装库，只要最终读取的是
 * android.location.Location 的坐标，也会在读取瞬间按当前策略返回真实 / 空值 / 假位置。
 */
object LocationHooks {
    private val proxyMap = WeakHashMap<LocationListener, ListenerProxy>()
    private val proxyLock = Any()

    fun install(classLoader: ClassLoader, runtime: HookRuntime) {
        installLocationGetters(classLoader, runtime)
        installLocationManagerHooks(classLoader, runtime)
        HookLog.i("location hooks installed, enabled=${runtime.engine.isEnabled}")
    }

    // ---------------------------------------------------------------------
    // 1. Location 对象 getter 净化
    // ---------------------------------------------------------------------

    private fun installLocationGetters(cl: ClassLoader, runtime: HookRuntime) {
        hookDouble(cl, runtime, "getLatitude") { e -> e.globalConfig.fakeLat }
        hookDouble(cl, runtime, "getLongitude") { e -> e.globalConfig.fakeLng }
        hookDouble(cl, runtime, "getAltitude") { 0.0 }

        hookFloat(cl, runtime, "getSpeed") { 0f }
        hookFloat(cl, runtime, "getBearing") { 0f }
        hookFloat(cl, runtime, "getAccuracy") { 20f }
        hookFloat(cl, runtime, "getVerticalAccuracyMeters") { 0f }
        hookFloat(cl, runtime, "getSpeedAccuracyMetersPerSecond") { 0f }
        hookFloat(cl, runtime, "getBearingAccuracyDegrees") { 0f }

        // 避免应用通过 isFromMockProvider / isMock 识别出假位置
        safeHook("Location.isFromMockProvider") {
            XposedHelpers.findAndHookMethod(
                "android.location.Location", cl, "isFromMockProvider",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        runtime.refreshIfNeeded()
                        if (runtime.engine.locationDecision() != LocationAccess.REAL) {
                            param.result = false
                        }
                    }
                }
            )
        }
        if (Build.VERSION.SDK_INT >= 31) {
            safeHook("Location.isMock") {
                XposedHelpers.findAndHookMethod(
                    "android.location.Location", cl, "isMock",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            runtime.refreshIfNeeded()
                            if (runtime.engine.locationDecision() != LocationAccess.REAL) {
                                param.result = false
                            }
                        }
                    }
                )
            }
        }
    }

    private fun hookDouble(
        cl: ClassLoader,
        runtime: HookRuntime,
        method: String,
        fakeValue: (PolicyEngine) -> Double
    ) {
        safeHook("Location.$method") {
            XposedHelpers.findAndHookMethod(
                "android.location.Location", cl, method,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        runtime.refreshIfNeeded()
                        val engine = runtime.engine
                        when (engine.locationDecision()) {
                            LocationAccess.REAL -> {}
                            LocationAccess.FAKE -> param.result = fakeValue(engine)
                            LocationAccess.EMPTY -> param.result = 0.0
                        }
                    }
                }
            )
        }
    }

    private fun hookFloat(
        cl: ClassLoader,
        runtime: HookRuntime,
        method: String,
        fakeValue: (PolicyEngine) -> Float
    ) {
        safeHook("Location.$method") {
            XposedHelpers.findAndHookMethod(
                "android.location.Location", cl, method,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        runtime.refreshIfNeeded()
                        val engine = runtime.engine
                        when (engine.locationDecision()) {
                            LocationAccess.REAL -> {}
                            LocationAccess.FAKE -> param.result = fakeValue(engine)
                            LocationAccess.EMPTY -> param.result = 0f
                        }
                    }
                }
            )
        }
    }

    // ---------------------------------------------------------------------
    // 2. LocationManager 层
    // ---------------------------------------------------------------------

    private fun installLocationManagerHooks(cl: ClassLoader, runtime: HookRuntime) {
        safeHook("LocationManager.getLastKnownLocation") {
            XposedHelpers.findAndHookMethod(
                "android.location.LocationManager", cl, "getLastKnownLocation", String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        runtime.refreshIfNeeded()
                        val engine = runtime.engine
                        when (engine.locationDecision()) {
                            LocationAccess.REAL -> {}
                            LocationAccess.EMPTY -> param.result = null
                            LocationAccess.FAKE -> param.result =
                                buildFakeLocation(engine, param.args.getOrNull(0) as? String)
                        }
                    }
                }
            )
        }

        safeHook("LocationManager.isProviderEnabled") {
            XposedHelpers.findAndHookMethod(
                "android.location.LocationManager", cl, "isProviderEnabled", String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        runtime.refreshIfNeeded()
                        if (runtime.engine.locationDecision() == LocationAccess.EMPTY) {
                            param.result = false
                        }
                    }
                }
            )
        }

        // 定位回调：空值模式下直接丢弃回调；假位置模式下回调仍触发，但 Location getter 会返回假坐标
        hookListenerMethod(cl, runtime, "requestLocationUpdates", String::class.java, java.lang.Long.TYPE, java.lang.Float.TYPE, LocationListener::class.java)
        hookListenerMethod(cl, runtime, "requestLocationUpdates", String::class.java, java.lang.Long.TYPE, java.lang.Float.TYPE, LocationListener::class.java, Looper::class.java)
        hookListenerMethod(cl, runtime, "requestLocationUpdates", java.lang.Long.TYPE, java.lang.Float.TYPE, Criteria::class.java, LocationListener::class.java, Looper::class.java)
        hookListenerMethod(cl, runtime, "requestSingleUpdate", String::class.java, LocationListener::class.java, Looper::class.java)
        hookListenerMethod(cl, runtime, "requestSingleUpdate", String::class.java, LocationListener::class.java)
        hookListenerMethod(cl, runtime, "requestSingleUpdate", Criteria::class.java, LocationListener::class.java, Looper::class.java)
        hookListenerMethod(cl, runtime, "removeUpdates", LocationListener::class.java)

        if (Build.VERSION.SDK_INT >= 30) {
            val locationRequest = try {
                Class.forName("android.location.LocationRequest", false, cl)
            } catch (_: Throwable) {
                null
            }
            if (locationRequest != null) {
                hookListenerMethod(cl, runtime, "requestLocationUpdates", String::class.java, locationRequest, LocationListener::class.java, Looper::class.java)
                hookListenerMethod(cl, runtime, "requestLocationUpdates", String::class.java, locationRequest, Executor::class.java, LocationListener::class.java)
                hookListenerMethod(cl, runtime, "requestSingleUpdate", String::class.java, locationRequest, LocationListener::class.java, Looper::class.java)
            }
        }
    }

    private fun hookListenerMethod(cl: ClassLoader, runtime: HookRuntime, name: String, vararg params: Class<*>) {
        safeHook("LocationManager.$name(${params.joinToString { it.simpleName }})") {
            val hook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    runtime.refreshIfNeeded()
                    for (i in param.args.indices) {
                        val arg = param.args[i]
                        if (arg is LocationListener) {
                            param.args[i] = proxyFor(arg, runtime)
                        }
                    }
                }
            }
            XposedHelpers.findAndHookMethod("android.location.LocationManager", cl, name, *params, hook)
        }
    }

    private fun proxyFor(listener: LocationListener, runtime: HookRuntime): LocationListener {
        synchronized(proxyLock) {
            val cached = proxyMap[listener]
            if (cached != null && cached.runtime === runtime) return cached
            return ListenerProxy(listener, runtime).also { proxyMap[listener] = it }
        }
    }

    /**
     * 定位监听器代理：空值模式下拦截 onLocationChanged；真实 / 假位置模式下透传。
     * 代理持有原监听器的弱引用，避免 WeakHashMap 值反向强引用 key 造成泄漏。
     */
    private class ListenerProxy(listener: LocationListener, val runtime: HookRuntime) : LocationListener {
        private val ref = WeakReference(listener)

        override fun onLocationChanged(location: Location) {
            runtime.refreshIfNeeded()
            if (runtime.engine.locationDecision() == LocationAccess.EMPTY) return
            ref.get()?.onLocationChanged(location)
        }

        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            try {
                ref.get()?.onStatusChanged(provider, status, extras)
            } catch (_: Throwable) {
            }
        }

        override fun onProviderEnabled(provider: String) {
            ref.get()?.onProviderEnabled(provider)
        }

        override fun onProviderDisabled(provider: String) {
            ref.get()?.onProviderDisabled(provider)
        }
    }

    private fun buildFakeLocation(engine: PolicyEngine, provider: String?): Location {
        val g = engine.globalConfig
        return Location(provider ?: "gps").apply {
            latitude = g.fakeLat
            longitude = g.fakeLng
            accuracy = 20f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
    }

    private inline fun safeHook(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            // 不同 Android 版本方法签名可能存在差异，单个 Hook 失败不影响其余 Hook
            HookLog.i("hook $tag skipped: ${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
