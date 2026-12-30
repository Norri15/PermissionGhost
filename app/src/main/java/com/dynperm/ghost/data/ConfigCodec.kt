package com.dynperm.ghost.data

import com.dynperm.ghost.core.AppRule
import com.dynperm.ghost.core.GlobalConfig
import com.dynperm.ghost.core.GuardMode
import com.dynperm.ghost.core.LocationFallback
import com.dynperm.ghost.core.PermRule
import com.dynperm.ghost.core.StealthConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * 配置 JSON 编解码。模块 UI 写入、Hook 进程通过 XSharedPreferences 读取同一份 JSON。
 * 解析采用容错策略：字段缺失、枚举未知、类型错误均回退到默认值，避免脏配置影响 Hook 进程。
 */
object ConfigCodec {
    const val PREFS_NAME = "stealth_config"
    const val KEY_CONFIG = "config_json"
    const val VERSION = 1

    fun encode(cfg: StealthConfig): String {
        val root = JSONObject()
        root.put("version", VERSION)
        root.put("global", encodeGlobal(cfg.global))
        val apps = JSONObject()
        for ((pkg, rule) in cfg.apps) {
            apps.put(pkg, encodeApp(rule))
        }
        root.put("apps", apps)
        return root.toString()
    }

    fun decode(raw: String?): StealthConfig {
        if (raw.isNullOrBlank()) return StealthConfig()
        return try {
            val root = JSONObject(raw)
            val global = root.optJSONObject("global")?.let { decodeGlobal(it) } ?: GlobalConfig()
            val apps = LinkedHashMap<String, AppRule>()
            root.optJSONObject("apps")?.let { obj ->
                for (pkg in obj.keys()) {
                    obj.optJSONObject(pkg)?.let { apps[pkg] = decodeApp(it, global) }
                }
            }
            StealthConfig(version = VERSION, global = global, apps = apps)
        } catch (_: Throwable) {
            StealthConfig()
        }
    }

    private fun encodeGlobal(g: GlobalConfig): JSONObject = JSONObject().apply {
        put("masterEnabled", g.masterEnabled)
        put("defaultDurationSec", g.defaultDurationSec)
        put("fakeLat", g.fakeLat)
        put("fakeLng", g.fakeLng)
        put("defaultLocationKeywords", JSONArray(g.defaultLocationKeywords))
        put("defaultCameraKeywords", JSONArray(g.defaultCameraKeywords))
        put("defaultMicKeywords", JSONArray(g.defaultMicKeywords))
    }

    private fun decodeGlobal(o: JSONObject): GlobalConfig {
        val d = GlobalConfig()
        return GlobalConfig(
            masterEnabled = o.optBoolean("masterEnabled", d.masterEnabled),
            defaultDurationSec = o.optInt("defaultDurationSec", d.defaultDurationSec).coerceIn(3, 120),
            fakeLat = o.optDouble("fakeLat", d.fakeLat).takeIf { !it.isNaN() } ?: d.fakeLat,
            fakeLng = o.optDouble("fakeLng", d.fakeLng).takeIf { !it.isNaN() } ?: d.fakeLng,
            defaultLocationKeywords = decodeKeywords(o.optJSONArray("defaultLocationKeywords"), d.defaultLocationKeywords),
            defaultCameraKeywords = decodeKeywords(o.optJSONArray("defaultCameraKeywords"), d.defaultCameraKeywords),
            defaultMicKeywords = decodeKeywords(o.optJSONArray("defaultMicKeywords"), d.defaultMicKeywords)
        )
    }

    private fun encodeApp(rule: AppRule): JSONObject = JSONObject().apply {
        put("enabled", rule.enabled)
        put("location", encodeRule(rule.location))
        put("camera", encodeRule(rule.camera))
        put("mic", encodeRule(rule.mic))
    }

    private fun decodeApp(o: JSONObject, global: GlobalConfig): AppRule {
        val d = com.dynperm.ghost.core.emptyRule(global)
        return AppRule(
            enabled = o.optBoolean("enabled", false),
            location = o.optJSONObject("location")?.let { decodeRule(it, d.location) } ?: d.location,
            camera = o.optJSONObject("camera")?.let { decodeRule(it, d.camera) } ?: d.camera,
            mic = o.optJSONObject("mic")?.let { decodeRule(it, d.mic) } ?: d.mic
        )
    }

    private fun encodeRule(r: PermRule): JSONObject = JSONObject().apply {
        put("mode", r.mode.name)
        put("keywords", JSONArray(r.keywords))
        put("durationSec", r.durationSec)
        put("gateByTrigger", r.gateByTrigger)
        put("fallback", r.fallback.name)
    }

    private fun decodeRule(o: JSONObject, def: PermRule): PermRule {
        val mode = enumOrNull<GuardMode>(o.optString("mode")) ?: def.mode
        val fallback = enumOrNull<LocationFallback>(o.optString("fallback")) ?: def.fallback
        return PermRule(
            mode = mode,
            keywords = decodeKeywords(o.optJSONArray("keywords"), def.keywords),
            durationSec = o.optInt("durationSec", def.durationSec).coerceIn(1, 600),
            gateByTrigger = o.optBoolean("gateByTrigger", def.gateByTrigger),
            fallback = fallback
        )
    }

    private fun decodeKeywords(arr: JSONArray?, def: List<String>): List<String> {
        if (arr == null) return def
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty() && out.none { it.equals(s, ignoreCase = true) }) out.add(s)
        }
        return out
    }

    private inline fun <reified T : Enum<T>> enumOrNull(name: String?): T? {
        if (name.isNullOrBlank()) return null
        return try {
            enumValueOf<T>(name)
        } catch (_: Throwable) {
            null
        }
    }
}
