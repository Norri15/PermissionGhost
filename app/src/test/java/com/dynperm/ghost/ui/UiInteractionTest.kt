package com.dynperm.ghost.ui

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.dynperm.ghost.core.GuardMode
import com.dynperm.ghost.core.LocationFallback
import com.dynperm.ghost.data.ConfigManager
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * 交互测试：验证演示页的动态授权闭环，以及应用规则页的修改会即时落盘。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiInteractionTest {

    private fun allViews(root: View): List<View> {
        val out = ArrayList<View>()
        fun walk(v: View) {
            out.add(v)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
        return out
    }

    private fun texts(activity: android.app.Activity): List<String> =
        allViews(activity.window.decorView).filterIsInstance<TextView>().map { it.text?.toString().orEmpty() }

    @Test
    fun demo_clickNearby_grantsThenExpiresToFakeLocation() {
        val activity = Robolectric.buildActivity(DemoActivity::class.java).setup().get()
        val decor = activity.window.decorView

        // 初始状态：定位为空值，相机 / 麦克风被占用
        assertTrue(texts(activity).any { it == "空值" })
        assertTrue(texts(activity).count { it == "被占用" } >= 2)

        // 点击「附近商家」→ 命中触发词，临时放行 10 秒
        val button = allViews(decor).first { it is TextView && it.text?.toString() == "附近商家" && it.isClickable }
        button.performClick()
        val logView = allViews(decor).filterIsInstance<TextView>().first { it.text?.toString()?.contains("演示开始") == true }
        assertTrue(logView.text.toString().contains("命中定位触发词，临时放行 10 秒"))
        assertTrue(texts(activity).any { it == "真实定位" })

        // 推进 10.5 秒：授权窗口到期，自动切换为假位置
        ShadowLooper.idleMainLooper(10_500, TimeUnit.MILLISECONDS)
        assertTrue(texts(activity).any { it == "假位置" })
        val afterExpiry = logView.text.toString()
        assertTrue(afterExpiry.contains("定位授权自动收回"))
        assertTrue(afterExpiry.contains("假位置"))

        // 相机按钮：点击后前台临时放行，切到后台立即变为被占用
        val scanBtn = allViews(decor).first { it is TextView && it.text?.toString() == "扫一扫" && it.isClickable }
        scanBtn.performClick()
        assertTrue(texts(activity).any { it == "临时放行" })
        val bgItem = allViews(decor).first { it is TextView && it.text?.toString() == "退到后台" && it.isClickable }
        bgItem.performClick()
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        assertTrue(texts(activity).count { it == "被占用" } >= 2)
        assertTrue(logView.text.toString().contains("相机授权已收回"))
    }

    @Test
    fun appRule_segmentsAndEnableSwitchPersistImmediately() {
        val pkg = "com.example.rulechange"
        val intent = Intent(RuntimeEnvironment.getApplication(), AppRuleActivity::class.java)
            .putExtra("pkg", pkg)
            .putExtra("label", "测试应用")
        val activity = Robolectric.buildActivity(AppRuleActivity::class.java, intent).setup().get()
        val views = allViews(activity.window.decorView)

        // 第 1 个分段控件为定位模式：选择「按需授予」
        val segments = views.filterIsInstance<SegmentedControl>()
        assertTrue(segments.size >= 4)
        segments[0].select(GuardMode.DYNAMIC.name, true)
        assertEquals(GuardMode.DYNAMIC, ConfigManager.ruleFor(pkg).location.mode)
        assertEquals(LocationFallback.SMART, ConfigManager.ruleFor(pkg).location.fallback)

        // 定位的「隐身时返回」选择「假位置」
        segments[1].select(LocationFallback.FAKE.name, true)
        assertEquals(LocationFallback.FAKE, ConfigManager.ruleFor(pkg).location.fallback)

        // 打开启用开关：启用生效，已自定义的定位保持不变，未改动的相机 / 麦克风保持放行（尊重用户已做的选择）
        val switches = views.filterIsInstance<MaterialSwitch>()
        assertNotNull(switches.firstOrNull())
        switches[0].performClick()
        val rule = ConfigManager.ruleFor(pkg)
        assertTrue(rule.enabled)
        assertEquals(GuardMode.DYNAMIC, rule.location.mode)
        assertEquals(LocationFallback.FAKE, rule.location.fallback)
        assertEquals(GuardMode.ALLOW, rule.camera.mode)
        assertEquals(GuardMode.ALLOW, rule.mic.mode)
    }

    @Test
    fun appRule_enablePristine_appliesDefaultDynamicRule() {
        val pkg = "com.example.pristine"
        val intent = Intent(RuntimeEnvironment.getApplication(), AppRuleActivity::class.java)
            .putExtra("pkg", pkg)
            .putExtra("label", "全新应用")
        val activity = Robolectric.buildActivity(AppRuleActivity::class.java, intent).setup().get()
        val switches = allViews(activity.window.decorView).filterIsInstance<MaterialSwitch>()
        switches[0].performClick()
        val rule = ConfigManager.ruleFor(pkg)
        assertTrue(rule.enabled)
        assertEquals(GuardMode.DYNAMIC, rule.location.mode)
        assertEquals(LocationFallback.SMART, rule.location.fallback)
        assertEquals(GuardMode.DYNAMIC, rule.camera.mode)
        assertEquals(GuardMode.DYNAMIC, rule.mic.mode)
    }
}
