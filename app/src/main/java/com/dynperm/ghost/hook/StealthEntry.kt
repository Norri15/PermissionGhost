package com.dynperm.ghost.hook

import android.os.SystemClock
import com.dynperm.ghost.BuildConfig
import com.dynperm.ghost.core.PolicyEngine
import com.dynperm.ghost.data.ConfigCodec
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * LSPosed 模块入口（assets/xposed_init 指向本类）。
 *
 * 对模块作用域内的每个应用进程：
 * 1) 通过 LSPosed New XSharedPreferences 读取模块配置；
 * 2) 创建该进程专属的 PolicyEngine 与 HookRuntime；
 * 3) 安装前台追踪、行为触发、定位、相机、麦克风 Hook。
 *
 * Hook 安装后即使规则被关闭也保持"透传"，规则修改 1 秒内热生效，无需重启目标应用。
 */
class StealthEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            val pkg = lpparam.packageName ?: return
            // 不处理系统进程、SystemUI 及模块自身
            if (pkg == "android" || pkg == "com.android.systemui" || pkg == BuildConfig.APPLICATION_ID) return
            if (lpparam.processName == "android") return

            val prefs = XSharedPreferences(BuildConfig.APPLICATION_ID, ConfigCodec.PREFS_NAME)
            val file = prefs.file
            if (file == null || !file.canRead()) {
                HookLog.i("skip $pkg: prefs unreadable (open module UI once before enabling)")
                return
            }
            prefs.reload()
            val cfg = ConfigCodec.decode(prefs.getString(ConfigCodec.KEY_CONFIG, null))
            val engine = PolicyEngine(cfg.apps[pkg], cfg.global) { SystemClock.elapsedRealtime() }
            val tracker = ForegroundTracker()
            val runtime = HookRuntime(pkg, prefs, engine, tracker)
            val cl = lpparam.classLoader

            tracker.install(cl)
            TriggerHooks.install(cl, runtime)
            LocationHooks.install(cl, runtime)
            CameraHooks.install(cl, runtime)
            MicHooks.install(cl, runtime)

            HookLog.i(
                "loaded in $pkg (process=${lpparam.processName}, " +
                    "configured=${cfg.apps[pkg]?.enabled == true})"
            )
        } catch (t: Throwable) {
            HookLog.i("init failed for ${lpparam.packageName}: ${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
