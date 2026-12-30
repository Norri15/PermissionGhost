package com.dynperm.ghost.data

import com.dynperm.ghost.core.AppRule
import com.dynperm.ghost.core.GlobalConfig
import com.dynperm.ghost.core.GuardMode
import com.dynperm.ghost.core.LocationFallback
import com.dynperm.ghost.core.PermRule
import com.dynperm.ghost.core.StealthConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConfigCodecTest {

    @Test
    fun encodeDecode_isLossless() {
        val cfg = StealthConfig(
            global = GlobalConfig(
                masterEnabled = false,
                defaultDurationSec = 15,
                fakeLat = 1.5,
                fakeLng = -2.5,
                defaultLocationKeywords = listOf("附近"),
                defaultCameraKeywords = listOf("扫码"),
                defaultMicKeywords = listOf("语音")
            ),
            apps = mapOf(
                "com.a.b" to AppRule(
                    enabled = true,
                    location = PermRule(GuardMode.DYNAMIC, listOf("附近商家"), 12, fallback = LocationFallback.FAKE),
                    camera = PermRule(GuardMode.STEALTH, listOf("扫一扫"), 8, gateByTrigger = true),
                    mic = PermRule(GuardMode.DYNAMIC, listOf("按住说话"), 9, gateByTrigger = true)
                ),
                "com.c.d" to AppRule(enabled = false)
            )
        )
        val decoded = ConfigCodec.decode(ConfigCodec.encode(cfg))
        assertEquals(cfg, decoded)
    }

    @Test
    fun decode_toleratesMalformedInputAndUnknownEnums() {
        assertEquals(StealthConfig(), ConfigCodec.decode("{not-json"))
        assertEquals(StealthConfig(), ConfigCodec.decode(null))
        assertEquals(StealthConfig(), ConfigCodec.decode(""))

        val partial = ConfigCodec.decode(
            """{"apps":{"x.y":{"enabled":true,"location":{"mode":"DYNAMIC","fallback":"WHATEVER","keywords":["附近","附近"," "]},"camera":{"mode":"BOGUS"}}}}"""
        )
        val rule = partial.apps.getValue("x.y")
        assertTrue(rule.enabled)
        assertEquals(GuardMode.DYNAMIC, rule.location.mode)
        assertEquals(LocationFallback.SMART, rule.location.fallback)
        assertEquals(listOf("附近"), rule.location.keywords)
        // 未知枚举回退为默认值：放行
        assertEquals(GuardMode.ALLOW, rule.camera.mode)
    }
}
