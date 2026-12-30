package com.dynperm.ghost.hook

import android.os.SystemClock
import de.robv.android.xposed.XposedBridge
import java.util.concurrent.ConcurrentHashMap

/** 统一日志出口：写入 LSPosed/XposedBridge 日志（adb logcat 可按 "PermissionGhost" 过滤）。 */
object HookLog {
    private const val TAG = "PermissionGhost"
    private val last = ConcurrentHashMap<String, Long>()

    fun i(msg: String) {
        try {
            XposedBridge.log("$TAG: $msg")
        } catch (_: Throwable) {
        }
    }

    fun throttled(key: String, msg: String, intervalMs: Long = 2000L) {
        val now = SystemClock.elapsedRealtime()
        val prev = last[key] ?: 0L
        if (now - prev >= intervalMs) {
            last[key] = now
            i(msg)
        }
    }
}
