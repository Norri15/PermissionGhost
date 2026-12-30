package com.dynperm.ghost.core

/**
 * 纯策略核心：不依赖 Android / Xposed，可在 Hook 进程、模块 UI 演示页与 JVM 单元测试中复用。
 *
 * 状态机只维护每个权限的"授权窗口截止时刻 armedUntil"与"是否曾经授权过 everArmed"，
 * 所有判断都以传入时钟为准，因此可以精确验证"10 秒后自动切断"。
 */
class PolicyEngine(
    initialRule: AppRule?,
    initialGlobal: GlobalConfig,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    @Volatile
    private var rule: AppRule? = initialRule

    @Volatile
    private var global: GlobalConfig = initialGlobal

    private val armedUntil = LongArray(PermKind.values().size)
    private val everArmed = BooleanArray(PermKind.values().size)

    val globalConfig: GlobalConfig
        get() = global

    val currentRule: AppRule?
        get() = rule

    val isEnabled: Boolean
        get() = global.masterEnabled && rule?.enabled == true

    @Synchronized
    fun updateConfig(newRule: AppRule?, newGlobal: GlobalConfig) {
        rule = newRule
        global = newGlobal
        val enabledNow = newRule?.enabled == true
        for (kind in PermKind.values()) {
            val idx = kind.ordinal
            val keepArmed = enabledNow &&
                newGlobal.masterEnabled &&
                newRule?.ruleOf(kind)?.mode == GuardMode.DYNAMIC
            if (!keepArmed) {
                armedUntil[idx] = 0L
                everArmed[idx] = false
            }
        }
    }

    @Synchronized
    fun clearAll() {
        for (i in armedUntil.indices) {
            armedUntil[i] = 0L
            everArmed[i] = false
        }
    }

    fun ruleOf(kind: PermKind): PermRule? = rule?.ruleOf(kind)

    /** 当前实际生效的模式：总开关关闭、应用未启用或未配置时一律视为放行。 */
    fun modeOf(kind: PermKind): GuardMode {
        if (!global.masterEnabled) return GuardMode.ALLOW
        val r = rule ?: return GuardMode.ALLOW
        if (!r.enabled) return GuardMode.ALLOW
        return r.ruleOf(kind).mode
    }

    fun isArmed(kind: PermKind): Boolean = clock() < armedUntil[kind.ordinal]

    /** 剩余授权时间（毫秒），未在窗口内时为 0。 */
    fun remainingMs(kind: PermKind): Long = (armedUntil[kind.ordinal] - clock()).coerceAtLeast(0L)

    /**
     * 触发一次临时授权。仅当应用已启用、总开关开启且该权限为 DYNAMIC 模式时生效。
     * @return 是否成功进入授权窗口
     */
    @Synchronized
    fun arm(kind: PermKind): Boolean {
        if (!isEnabled) return false
        val r = rule?.ruleOf(kind) ?: return false
        if (r.mode != GuardMode.DYNAMIC) return false
        val durationMs = r.durationSec.coerceIn(1, 600) * 1000L
        armedUntil[kind.ordinal] = clock() + durationMs
        everArmed[kind.ordinal] = true
        return true
    }

    /**
     * 定位权限此刻应返回什么。
     * - DYNAMIC：授权窗口内 → REAL；窗口外按 fallback 策略（SMART：授权前 EMPTY，授权超时后 FAKE）
     * - STEALTH：按 fallback 策略返回（SMART 视为 FAKE）
     * - ALLOW：REAL
     */
    fun locationDecision(): LocationAccess {
        return when (modeOf(PermKind.LOCATION)) {
            GuardMode.ALLOW -> LocationAccess.REAL
            GuardMode.STEALTH -> {
                val fb = rule?.location?.fallback ?: LocationFallback.SMART
                when (fb) {
                    LocationFallback.EMPTY -> LocationAccess.EMPTY
                    LocationFallback.FAKE, LocationFallback.SMART -> LocationAccess.FAKE
                }
            }
            GuardMode.DYNAMIC -> {
                val idx = PermKind.LOCATION.ordinal
                if (clock() < armedUntil[idx]) {
                    LocationAccess.REAL
                } else {
                    when (rule?.location?.fallback ?: LocationFallback.SMART) {
                        LocationFallback.EMPTY -> LocationAccess.EMPTY
                        LocationFallback.FAKE -> LocationAccess.FAKE
                        LocationFallback.SMART -> if (everArmed[idx]) LocationAccess.FAKE else LocationAccess.EMPTY
                    }
                }
            }
        }
    }

    /**
     * 相机 / 麦克风此刻应返回什么。
     * - ALLOW：放行
     * - STEALTH：始终返回设备被占用
     * - DYNAMIC：后台一律占用；前台时，未开启"仅触发后放行"则直接放行，否则需处于授权窗口内
     */
    fun mediaDecision(kind: PermKind, foreground: Boolean): MediaAccess {
        require(kind == PermKind.CAMERA || kind == PermKind.MIC) { "only camera/mic" }
        return when (modeOf(kind)) {
            GuardMode.ALLOW -> MediaAccess.ALLOW
            GuardMode.STEALTH -> MediaAccess.BLOCK_STEALTH
            GuardMode.DYNAMIC -> {
                if (!foreground) return MediaAccess.BLOCK_BACKGROUND
                val r = rule?.ruleOf(kind)
                if (r != null && r.gateByTrigger && !isArmed(kind)) {
                    MediaAccess.BLOCK_NOT_TRIGGERED
                } else {
                    MediaAccess.ALLOW
                }
            }
        }
    }

    fun cameraDecision(foreground: Boolean): MediaAccess = mediaDecision(PermKind.CAMERA, foreground)

    fun micDecision(foreground: Boolean): MediaAccess = mediaDecision(PermKind.MIC, foreground)

    /**
     * 判断一次点击行为是否命中某权限的触发词。
     * 只有动态模式且（定位，或相机/麦克风开启了"仅触发后放行"）才参与匹配。
     */
    fun keywordHit(kind: PermKind, input: String): Boolean {
        if (input.isBlank() || !isEnabled) return false
        val r = rule?.ruleOf(kind) ?: return false
        if (r.mode != GuardMode.DYNAMIC) return false
        if (kind != PermKind.LOCATION && !r.gateByTrigger) return false
        val text = input.lowercase()
        return r.keywords.any { kw -> kw.isNotBlank() && text.contains(kw.trim().lowercase()) }
    }
}
