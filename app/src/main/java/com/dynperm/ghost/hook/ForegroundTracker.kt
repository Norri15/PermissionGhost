package com.dynperm.ghost.hook

import android.app.Activity
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.util.WeakHashMap

/**
 * 记录当前进程是否处于前台（以"存在已 onResume 且未 onPause 的 Activity"为准）。
 * 仅依赖 Activity 生命周期回调，不申请任何权限，也不需要查询系统进程状态。
 */
class ForegroundTracker {
    private val resumed = WeakHashMap<Activity, Boolean>()

    @Volatile
    var isForeground: Boolean = false
        private set

    fun install(classLoader: ClassLoader) {
        safeHook {
            XposedHelpers.findAndHookMethod(
                "android.app.Activity", classLoader, "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        markResumed(param.thisObject as? Activity)
                    }
                }
            )
        }
        safeHook {
            XposedHelpers.findAndHookMethod(
                "android.app.Activity", classLoader, "onPause",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        markPaused(param.thisObject as? Activity)
                    }
                }
            )
        }
        safeHook {
            XposedHelpers.findAndHookMethod(
                "android.app.Activity", classLoader, "onDestroy",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        markPaused(param.thisObject as? Activity)
                    }
                }
            )
        }
    }

    @Synchronized
    private fun markResumed(activity: Activity?) {
        if (activity == null) return
        if (resumed.put(activity, true) == null) {
            isForeground = true
        }
    }

    @Synchronized
    private fun markPaused(activity: Activity?) {
        if (activity == null) return
        if (resumed.remove(activity) != null) {
            isForeground = resumed.isNotEmpty()
        }
    }

    private inline fun safeHook(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.i("foreground hook failed: $t")
        }
    }
}
