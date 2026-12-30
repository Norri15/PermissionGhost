package com.dynperm.ghost.data

import android.content.Context
import android.content.SharedPreferences
import com.dynperm.ghost.core.AppRule
import com.dynperm.ghost.core.GlobalConfig
import com.dynperm.ghost.core.StealthConfig
import com.dynperm.ghost.core.emptyRule

/**
 * 模块 UI 侧的配置仓库（单例）。
 * 使用 MODE_WORLD_READABLE 打开 SharedPreferences，使 LSPosed 的 New XSharedPreferences
 * 能把偏好文件放到 Hook 进程可读的位置（依赖 AndroidManifest 中的 xposedsharedprefs 元数据）。
 */
object ConfigManager {
    private lateinit var prefs: SharedPreferences

    @Volatile
    private var state: StealthConfig = StealthConfig()

    fun init(context: Context) {
        val app = context.applicationContext
        prefs = openPrefs(app)
        val raw = prefs.getString(ConfigCodec.KEY_CONFIG, null)
        state = ConfigCodec.decode(raw)
        if (raw == null) {
            // 首次启动即落盘一份默认配置，保证目标应用进程启动时 XSharedPreferences 文件存在
            persist()
        }
    }

    private fun openPrefs(context: Context): SharedPreferences {
        return try {
            @Suppress("DEPRECATION")
            context.getSharedPreferences(ConfigCodec.PREFS_NAME, Context.MODE_WORLD_READABLE)
        } catch (_: SecurityException) {
            // 未在 LSPosed 环境中运行（例如仅预览 UI）时回退为私有模式
            context.getSharedPreferences(ConfigCodec.PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    val config: StealthConfig
        get() = state

    val global: GlobalConfig
        get() = state.global

    fun ruleFor(pkg: String): AppRule = state.apps[pkg] ?: emptyRule(state.global)

    fun isEnabledFor(pkg: String): Boolean = state.apps[pkg]?.enabled == true

    @Synchronized
    fun update(transform: (StealthConfig) -> StealthConfig) {
        state = transform(state)
        persist()
    }

    fun setAppRule(pkg: String, rule: AppRule) {
        update { cfg ->
            val apps = LinkedHashMap(cfg.apps)
            apps[pkg] = rule
            cfg.copy(apps = apps)
        }
    }

    fun setGlobal(global: GlobalConfig) {
        update { it.copy(global = global) }
    }

    fun clearApps() {
        update { it.copy(apps = emptyMap()) }
    }

    private fun persist() {
        prefs.edit().putString(ConfigCodec.KEY_CONFIG, ConfigCodec.encode(state)).apply()
    }
}
