package com.dynperm.ghost.core

/**
 * 权限种类。
 */
enum class PermKind(val key: String) {
    LOCATION("location"),
    CAMERA("camera"),
    MIC("mic");

    companion object {
        fun fromKey(key: String?): PermKind? = values().firstOrNull { it.key == key }
    }
}

/**
 * 单个权限的守护模式。
 */
enum class GuardMode {
    /** 放行：不拦截，应用直接获得系统能力 */
    ALLOW,
    /** 始终隐身：任何时刻都返回空值 / 假位置 / 设备被占用 */
    STEALTH,
    /** 按需临时授予：默认隐身，命中触发行为后临时放行，超时自动收回 */
    DYNAMIC
}

/**
 * 定位在"隐身"时返回什么。
 */
enum class LocationFallback {
    /** 空值：回调丢弃、getLastKnownLocation 返回 null、坐标归零 */
    EMPTY,
    /** 假位置：返回全局配置的假坐标 */
    FAKE,
    /** 智能：动态模式下"授权前返回空值，授权超时后返回假位置"；始终隐身模式下等同假位置 */
    SMART
}

/** 定位权限在某一次调用时刻的决策结果。 */
enum class LocationAccess { REAL, EMPTY, FAKE }

/** 相机 / 麦克风权限在某一次调用时刻的决策结果。 */
enum class MediaAccess {
    ALLOW,
    /** 始终隐身模式：直接返回设备被占用 */
    BLOCK_STEALTH,
    /** 按需模式：应用处于后台 */
    BLOCK_BACKGROUND,
    /** 按需模式：需要点击触发按钮但当前未在授权窗口内 */
    BLOCK_NOT_TRIGGERED
}

/**
 * 单个权限的规则。
 */
data class PermRule(
    val mode: GuardMode = GuardMode.ALLOW,
    /** 触发按钮关键词（按钮文字 / contentDescription / 资源名包含任意一个即命中） */
    val keywords: List<String> = emptyList(),
    /** 临时放行时长（秒） */
    val durationSec: Int = 10,
    /** 相机 / 麦克风（动态模式）：是否必须点击触发按钮后才放行；false = 前台即放行 */
    val gateByTrigger: Boolean = false,
    /** 定位：隐身返回值策略 */
    val fallback: LocationFallback = LocationFallback.SMART
)

/**
 * 单个应用的规则。
 */
data class AppRule(
    val enabled: Boolean = false,
    val location: PermRule = PermRule(keywords = Defaults.LOCATION_KEYWORDS, fallback = LocationFallback.SMART),
    val camera: PermRule = PermRule(keywords = Defaults.CAMERA_KEYWORDS),
    val mic: PermRule = PermRule(keywords = Defaults.MIC_KEYWORDS)
) {
    fun ruleOf(kind: PermKind): PermRule = when (kind) {
        PermKind.LOCATION -> location
        PermKind.CAMERA -> camera
        PermKind.MIC -> mic
    }

    fun withRule(kind: PermKind, rule: PermRule): AppRule = when (kind) {
        PermKind.LOCATION -> copy(location = rule)
        PermKind.CAMERA -> copy(camera = rule)
        PermKind.MIC -> copy(mic = rule)
    }

    /** 从未配置过的默认空规则（全部放行、未启用） */
    val isPristine: Boolean
        get() = !enabled &&
            location.mode == GuardMode.ALLOW &&
            camera.mode == GuardMode.ALLOW &&
            mic.mode == GuardMode.ALLOW
}

/**
 * 全局配置。
 */
data class GlobalConfig(
    /** 隐身总开关：关闭后所有应用、所有权限直接放行 */
    val masterEnabled: Boolean = true,
    /** 新启用应用的默认临时放行时长（秒） */
    val defaultDurationSec: Int = 10,
    /** 假位置坐标 */
    val fakeLat: Double = 39.9042,
    val fakeLng: Double = 116.4074,
    val defaultLocationKeywords: List<String> = Defaults.LOCATION_KEYWORDS,
    val defaultCameraKeywords: List<String> = Defaults.CAMERA_KEYWORDS,
    val defaultMicKeywords: List<String> = Defaults.MIC_KEYWORDS
)

/**
 * 模块全量配置（序列化后写入模块 SharedPreferences，供 Hook 进程通过 XSharedPreferences 读取）。
 */
data class StealthConfig(
    val version: Int = 1,
    val global: GlobalConfig = GlobalConfig(),
    val apps: Map<String, AppRule> = emptyMap()
)

object Defaults {
    val LOCATION_KEYWORDS = listOf(
        "附近", "定位", "位置", "周边", "导航", "地图", "距离",
        "附近商家", "附近门店", "附近的人", "当前城市", "所在位置",
        "nearby", "location", "map"
    )
    val CAMERA_KEYWORDS = listOf(
        "扫一扫", "扫码", "扫描", "拍照", "拍摄", "相机", "照相",
        "上传照片", "拍视频", "视频通话", "scan", "camera", "photo", "qr"
    )
    val MIC_KEYWORDS = listOf(
        "语音", "录音", "按住说话", "按住 说话", "麦克风", "发语音",
        "语音消息", "voice", "mic", "record"
    )

    fun keywordsFor(kind: PermKind, global: GlobalConfig): List<String> = when (kind) {
        PermKind.LOCATION -> global.defaultLocationKeywords
        PermKind.CAMERA -> global.defaultCameraKeywords
        PermKind.MIC -> global.defaultMicKeywords
    }
}

/** 构造一个"未启用、全部放行"的空规则（关键词取全局默认值）。 */
fun emptyRule(global: GlobalConfig): AppRule = AppRule(
    enabled = false,
    location = PermRule(mode = GuardMode.ALLOW, keywords = global.defaultLocationKeywords, durationSec = global.defaultDurationSec, fallback = LocationFallback.SMART),
    camera = PermRule(mode = GuardMode.ALLOW, keywords = global.defaultCameraKeywords, durationSec = global.defaultDurationSec),
    mic = PermRule(mode = GuardMode.ALLOW, keywords = global.defaultMicKeywords, durationSec = global.defaultDurationSec)
)

/** 构造默认的"按需临时授予"规则：定位/相机/麦克风均为动态模式。 */
fun defaultEnabledRule(global: GlobalConfig, enabled: Boolean = true): AppRule = AppRule(
    enabled = enabled,
    location = PermRule(
        mode = GuardMode.DYNAMIC,
        keywords = global.defaultLocationKeywords,
        durationSec = global.defaultDurationSec,
        fallback = LocationFallback.SMART
    ),
    camera = PermRule(
        mode = GuardMode.DYNAMIC,
        keywords = global.defaultCameraKeywords,
        durationSec = global.defaultDurationSec,
        gateByTrigger = false
    ),
    mic = PermRule(
        mode = GuardMode.DYNAMIC,
        keywords = global.defaultMicKeywords,
        durationSec = global.defaultDurationSec,
        gateByTrigger = false
    )
)
