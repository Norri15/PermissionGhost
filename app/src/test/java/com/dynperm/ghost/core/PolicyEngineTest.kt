package com.dynperm.ghost.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyEngineTest {

    private var now = 1_000L
    private val defaultGlobal = GlobalConfig()

    private fun engine(rule: AppRule, global: GlobalConfig = defaultGlobal): PolicyEngine =
        PolicyEngine(rule, global) { now }

    private fun dynamicLocation(
        fallback: LocationFallback = LocationFallback.SMART,
        durationSec: Int = 10,
        keywords: List<String> = listOf("附近商家", "附近", "Nearby")
    ) = AppRule(
        enabled = true,
        location = PermRule(
            mode = GuardMode.DYNAMIC,
            keywords = keywords,
            durationSec = durationSec,
            fallback = fallback
        )
    )

    // ------------------------------------------------------------ 定位

    @Test
    fun locationSmart_flowMatchesSpec() {
        val e = engine(dynamicLocation())

        // 平时直接返回空值
        assertEquals(LocationAccess.EMPTY, e.locationDecision())

        // 点击「附近商家」命中触发词 → 临时放行
        assertTrue(e.keywordHit(PermKind.LOCATION, "首页 附近商家 按钮"))
        assertTrue(e.arm(PermKind.LOCATION))
        assertEquals(LocationAccess.REAL, e.locationDecision())

        // 10 秒内保持真实
        now += 9_999
        assertEquals(LocationAccess.REAL, e.locationDecision())
        assertEquals(1L, e.remainingMs(PermKind.LOCATION))

        // 10 秒到点自动切断 → 返回假位置
        now += 1
        assertEquals(LocationAccess.FAKE, e.locationDecision())
        assertEquals(0L, e.remainingMs(PermKind.LOCATION))

        // 再次点击可再次临时放行
        assertTrue(e.arm(PermKind.LOCATION))
        assertEquals(LocationAccess.REAL, e.locationDecision())
        now += 10_000
        assertEquals(LocationAccess.FAKE, e.locationDecision())
    }

    @Test
    fun locationDynamic_emptyFallback_returnsEmptyAfterExpiry() {
        val e = engine(dynamicLocation(fallback = LocationFallback.EMPTY))
        assertEquals(LocationAccess.EMPTY, e.locationDecision())
        assertTrue(e.arm(PermKind.LOCATION))
        assertEquals(LocationAccess.REAL, e.locationDecision())
        now += 10_000
        assertEquals(LocationAccess.EMPTY, e.locationDecision())
    }

    @Test
    fun locationDynamic_fakeFallback_returnsFakeEvenBeforeFirstTrigger() {
        val e = engine(dynamicLocation(fallback = LocationFallback.FAKE))
        assertEquals(LocationAccess.FAKE, e.locationDecision())
        assertTrue(e.arm(PermKind.LOCATION))
        assertEquals(LocationAccess.REAL, e.locationDecision())
        now += 10_000
        assertEquals(LocationAccess.FAKE, e.locationDecision())
    }

    @Test
    fun locationStealth_neverReturnsReal() {
        val empty = engine(AppRule(enabled = true, location = PermRule(GuardMode.STEALTH, fallback = LocationFallback.EMPTY)))
        assertEquals(LocationAccess.EMPTY, empty.locationDecision())
        assertFalse(empty.arm(PermKind.LOCATION))
        assertEquals(LocationAccess.EMPTY, empty.locationDecision())

        val fake = engine(AppRule(enabled = true, location = PermRule(GuardMode.STEALTH, fallback = LocationFallback.FAKE)))
        assertEquals(LocationAccess.FAKE, fake.locationDecision())

        val smart = engine(AppRule(enabled = true, location = PermRule(GuardMode.STEALTH, fallback = LocationFallback.SMART)))
        assertEquals(LocationAccess.FAKE, smart.locationDecision())
    }

    @Test
    fun allowMode_andMasterSwitch_passThrough() {
        val allow = engine(AppRule(enabled = true, location = PermRule(GuardMode.ALLOW)))
        assertEquals(LocationAccess.REAL, allow.locationDecision())
        assertFalse(allow.arm(PermKind.LOCATION))

        val e = engine(dynamicLocation(), defaultGlobal.copy(masterEnabled = false))
        assertEquals(LocationAccess.REAL, e.locationDecision())
        assertFalse(e.arm(PermKind.LOCATION))
        assertEquals(MediaAccess.ALLOW, e.cameraDecision(false))
    }

    @Test
    fun disabledApp_passesThrough() {
        val e = engine(dynamicLocation().copy(enabled = false))
        assertEquals(LocationAccess.REAL, e.locationDecision())
        assertEquals(MediaAccess.ALLOW, e.micDecision(false))
        assertFalse(e.keywordHit(PermKind.LOCATION, "附近商家"))
    }

    @Test
    fun customDuration_isHonored() {
        val e = engine(dynamicLocation(durationSec = 3))
        assertTrue(e.arm(PermKind.LOCATION))
        now += 2_999
        assertEquals(LocationAccess.REAL, e.locationDecision())
        now += 1
        assertEquals(LocationAccess.FAKE, e.locationDecision())
    }

    // ------------------------------------------------------------ 相机 / 麦克风

    @Test
    fun cameraDynamic_foregroundAllowed_backgroundBlocked() {
        val rule = AppRule(
            enabled = true,
            camera = PermRule(GuardMode.DYNAMIC, listOf("扫一扫"), 10, gateByTrigger = false)
        )
        val e = engine(rule)
        assertEquals(MediaAccess.ALLOW, e.cameraDecision(foreground = true))
        assertEquals(MediaAccess.BLOCK_BACKGROUND, e.cameraDecision(foreground = false))
        // 前台即放行时无需触发
        assertFalse(e.keywordHit(PermKind.CAMERA, "扫一扫"))
    }

    @Test
    fun cameraDynamic_gateByTrigger_windowAndBackgroundOverride() {
        val rule = AppRule(
            enabled = true,
            camera = PermRule(GuardMode.DYNAMIC, listOf("扫一扫", "扫码"), 10, gateByTrigger = true)
        )
        val e = engine(rule)
        assertEquals(MediaAccess.BLOCK_NOT_TRIGGERED, e.cameraDecision(foreground = true))

        assertTrue(e.keywordHit(PermKind.CAMERA, "首页 扫一扫 图标"))
        assertTrue(e.arm(PermKind.CAMERA))
        assertEquals(MediaAccess.ALLOW, e.cameraDecision(foreground = true))
        // 即使处于授权窗口内，退到后台仍然被占用
        assertEquals(MediaAccess.BLOCK_BACKGROUND, e.cameraDecision(foreground = false))

        now += 10_000
        assertEquals(MediaAccess.BLOCK_NOT_TRIGGERED, e.cameraDecision(foreground = true))
    }

    @Test
    fun micDynamic_matchesCameraSemantics() {
        val rule = AppRule(
            enabled = true,
            mic = PermRule(GuardMode.DYNAMIC, listOf("按住说话", "语音"), 10, gateByTrigger = true)
        )
        val e = engine(rule)
        assertEquals(MediaAccess.BLOCK_NOT_TRIGGERED, e.micDecision(true))
        assertEquals(MediaAccess.BLOCK_BACKGROUND, e.micDecision(false))
        assertTrue(e.keywordHit(PermKind.MIC, "按住说话"))
        assertTrue(e.arm(PermKind.MIC))
        assertEquals(MediaAccess.ALLOW, e.micDecision(true))
        now += 10_000
        assertEquals(MediaAccess.BLOCK_NOT_TRIGGERED, e.micDecision(true))
    }

    @Test
    fun mediaStealth_alwaysBlocked() {
        val rule = AppRule(
            enabled = true,
            camera = PermRule(GuardMode.STEALTH),
            mic = PermRule(GuardMode.STEALTH)
        )
        val e = engine(rule)
        assertEquals(MediaAccess.BLOCK_STEALTH, e.cameraDecision(true))
        assertEquals(MediaAccess.BLOCK_STEALTH, e.cameraDecision(false))
        assertEquals(MediaAccess.BLOCK_STEALTH, e.micDecision(true))
        assertFalse(e.arm(PermKind.CAMERA))
    }

    // ------------------------------------------------------------ 关键词匹配

    @Test
    fun keywordHit_isCaseInsensitiveContains_andIgnoresBlank() {
        val e = engine(dynamicLocation(keywords = listOf("Nearby", "  ", "附近商家")))
        assertTrue(e.keywordHit(PermKind.LOCATION, "OPEN NEARBY STORE"))
        assertTrue(e.keywordHit(PermKind.LOCATION, "点击附近商家"))
        assertFalse(e.keywordHit(PermKind.LOCATION, "我的订单"))
        assertFalse(e.keywordHit(PermKind.LOCATION, ""))
        assertFalse(e.keywordHit(PermKind.LOCATION, "   "))
    }

    @Test
    fun keywordHit_onlyAppliesToDynamicMode() {
        val stealth = engine(AppRule(enabled = true, location = PermRule(GuardMode.STEALTH, listOf("附近"))))
        assertFalse(stealth.keywordHit(PermKind.LOCATION, "附近商家"))
        val allow = engine(AppRule(enabled = true, location = PermRule(GuardMode.ALLOW, listOf("附近"))))
        assertFalse(allow.keywordHit(PermKind.LOCATION, "附近商家"))
    }

    // ------------------------------------------------------------ 配置热更新

    @Test
    fun updateConfig_clearsArmStateWhenDisabledOrModeChanged() {
        val rule = dynamicLocation()
        val e = engine(rule)
        assertTrue(e.arm(PermKind.LOCATION))
        assertEquals(LocationAccess.REAL, e.locationDecision())

        // 关闭应用 → 立即透传，且清除已授权状态
        e.updateConfig(rule.copy(enabled = false), defaultGlobal)
        assertEquals(LocationAccess.REAL, e.locationDecision())
        assertFalse(e.isArmed(PermKind.LOCATION))

        // 重新启用 → 回到"从未授权"的空值状态
        e.updateConfig(rule, defaultGlobal)
        assertEquals(LocationAccess.EMPTY, e.locationDecision())
    }

    @Test
    fun updateConfig_keepsArmWhileStillDynamicAndEnabled() {
        val rule = dynamicLocation()
        val e = engine(rule)
        assertTrue(e.arm(PermKind.LOCATION))
        e.updateConfig(rule.copy(location = rule.location.copy(keywords = listOf("定位"))), defaultGlobal)
        assertEquals(LocationAccess.REAL, e.locationDecision())
        now += 10_000
        assertEquals(LocationAccess.FAKE, e.locationDecision())
    }

    @Test
    fun updateConfig_masterOffClearsArm() {
        val rule = dynamicLocation()
        val e = engine(rule)
        assertTrue(e.arm(PermKind.LOCATION))
        e.updateConfig(rule, defaultGlobal.copy(masterEnabled = false))
        assertFalse(e.isArmed(PermKind.LOCATION))
        // 再次打开总开关，应回到初始空值，而不是上一次的授权状态
        e.updateConfig(rule, defaultGlobal)
        assertEquals(LocationAccess.EMPTY, e.locationDecision())
    }

    @Test
    fun fakeCoordinates_comeFromGlobalConfig() {
        val g = GlobalConfig(fakeLat = 22.5, fakeLng = 113.9)
        val e = engine(dynamicLocation(), g)
        assertEquals(22.5, e.globalConfig.fakeLat, 0.0)
        assertEquals(113.9, e.globalConfig.fakeLng, 0.0)
    }
}
