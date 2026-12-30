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
}
