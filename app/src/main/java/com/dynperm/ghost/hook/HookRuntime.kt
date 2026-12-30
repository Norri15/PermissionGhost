package com.dynperm.ghost.hook

import android.os.SystemClock
import com.dynperm.ghost.core.PolicyEngine
import com.dynperm.ghost.data.ConfigCodec
import de.robv.android.xposed.XSharedPreferences

/**
 * 单个 Hook 进程的运行时上下文：
 * - 持有策略引擎（纯逻辑）
 * - 每秒最多一次检查配置偏好文件是否变化，变化后热更新规则（无需重启目标应用）
 */
class HookRuntime(
    val packageName: String,
    private val prefs: XSharedPreferences,
    val engine: PolicyEngine,
    val tracker: ForegroundTracker
) {
    val isForeground: Boolean
        get() = tracker.isForeground

    @Volatile
    private var lastChecked = 0L

    fun refreshIfNeeded() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastChecked < 1000L) return
        synchronized(this) {
            if (now - lastChecked < 1000L) return
            lastChecked = now
            try {
                if (prefs.hasFileChanged()) {
                    prefs.reload()
                    val cfg = ConfigCodec.decode(prefs.getString(ConfigCodec.KEY_CONFIG, null))
                    engine.updateConfig(cfg.apps[packageName], cfg.global)
                }
            } catch (t: Throwable) {
                HookLog.i("config reload failed: $t")
            }
        }
    }
}
