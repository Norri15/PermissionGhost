package com.dynperm.ghost.ui

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.dynperm.ghost.GhostApp
import com.dynperm.ghost.R
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * UI 冒烟测试：在 Robolectric 环境下启动各页面，确保主题、资源、布局与交互入口不会崩溃。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiSmokeTest {

    private fun launch(cls: Class<out AppCompatActivity>, configure: (Intent) -> Unit = {}): AppCompatActivity {
        val app = RuntimeEnvironment.getApplication()
        val intent = Intent(app, cls).apply(configure)
        return Robolectric.buildActivity(cls, intent).setup().get()
    }

    @Test
    fun applicationInitializesConfig() {
        val app = RuntimeEnvironment.getApplication()
        assert(app is GhostApp)
        val prefs = app.getSharedPreferences("stealth_config", android.content.Context.MODE_PRIVATE)
        assertNotNull(prefs.getString("config_json", null))
    }

    @Test
    fun mainActivityLaunches() {
        val activity = launch(MainActivity::class.java)
        assertNotNull(activity)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun appRuleActivityLaunchesForLocationDynamic() {
        val activity = launch(AppRuleActivity::class.java) {
            it.putExtra("pkg", "com.example.demo")
            it.putExtra("label", "演示应用")
        }
        assertNotNull(activity)
        // 默认空规则：未启用 → 三个权限分区均为「放行」
        val tv = activity.findViewById<android.view.View>(android.R.id.content)
        assertNotNull(tv)
    }

    @Test
    fun settingsActivityLaunches() {
        assertNotNull(launch(SettingsActivity::class.java))
    }

    @Test
    fun demoActivityLaunchesAndTicks() {
        val activity = launch(DemoActivity::class.java)
        ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertNotNull(activity)
        ShadowLooper.idleMainLooper(15, java.util.concurrent.TimeUnit.SECONDS)
    }

    @Test
    fun helpActivityLaunches() {
        assertNotNull(launch(HelpActivity::class.java))
    }

    /**
     * 回归测试：MaterialCardView 继承自 FrameLayout，如果往卡片里直接 addView 多个子 View，
     * 它们会全部叠在左上角导致文字重叠。所有卡片的直接子 View 必须只有 1 个纵向/横向内容容器。
     */
    @Test
    fun cardsHaveExactlyOneContentContainer() {
        val activities = listOf(
            launch(MainActivity::class.java),
            launch(AppRuleActivity::class.java) {
                it.putExtra("pkg", "com.example.demo")
                it.putExtra("label", "演示应用")
            },
            launch(SettingsActivity::class.java),
            launch(DemoActivity::class.java),
            launch(HelpActivity::class.java)
        )
        var cardCount = 0
        for (activity in activities) {
            ShadowLooper.idleMainLooper()
            val cards = ArrayList<android.view.View>()
            collectCards(activity.window.decorView, cards)
            org.junit.Assert.assertTrue(
                "${activity.javaClass.simpleName} 应至少包含一张卡片",
                cards.isNotEmpty()
            )
            for (card in cards) {
                cardCount++
                org.junit.Assert.assertEquals(
                    "${activity.javaClass.simpleName} 的卡片必须只有 1 个内容容器，避免子 View 重叠",
                    1, (card as android.view.ViewGroup).childCount
                )
                org.junit.Assert.assertTrue(
                    "卡片内容容器应为 LinearLayout",
                    card.getChildAt(0) is android.widget.LinearLayout
                )
            }
        }
        org.junit.Assert.assertTrue("应遍历到卡片", cardCount >= 5)
    }

    private fun collectCards(v: android.view.View, out: MutableList<android.view.View>) {
        if (v is com.google.android.material.card.MaterialCardView) {
            out.add(v)
        }
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) collectCards(v.getChildAt(i), out)
        }
    }
}
