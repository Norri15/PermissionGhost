package com.dynperm.ghost.ui

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import com.dynperm.ghost.R
import com.google.android.material.card.MaterialCardView

class HelpActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vBox().apply {
            setBackgroundColor(clr(R.color.bg))
            fitsSystemWindows = true
        }
        setContentView(root)

        val bar = hBox().apply { setPadding(dp(8), dp(10), dp(16), dp(6)) }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            setColorFilter(clr(R.color.text))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rippleForeground()
            isClickable = true
            setOnClickListener { finish() }
        }
        bar.addView(back, lp(dp(44), dp(44)))
        bar.addView(tv("使用说明", 18f, clr(R.color.text), bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 2))
        root.addView(bar)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = vBox().apply { setPadding(dp(16), dp(6), dp(16), dp(28)) }
        scroll.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Hero
        val hero = card(pad = 18, radius = 22f)
        val heroRow = hBox()
        heroRow.addView(iconBadge(R.drawable.ic_shield_eye, R.color.accent, R.color.accentDeep, 46, 26))
        val heroCol = vBox()
        heroCol.addView(tv("不是伪装，是按需临时授权", 15.5f, clr(R.color.text), bold = true))
        heroCol.addView(
            tv(
                "平时返回空值或「设备被占用」，只有当你点击应用内「附近商家」「扫一扫」「按住说话」这类按钮的瞬间，才临时放行真实权限；倒计时结束自动收回。",
                12f, clr(R.color.textDim)
            ).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 5)
                setLineSpacing(0f, 1.25f)
            }
        )
        heroRow.addView(heroCol, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 12))
        hero.col.addView(heroRow)
        content.addView(hero)

        content.addView(
            sectionCard(
                "首次配置 · 5 步", R.color.accent,
                listOf(
                    "1. 安装本 APK，在 LSPosed 管理器中启用「权限动态隐身器」。",
                    "2. 进入模块的「作用域」，勾选需要保护的目标应用（建议先只勾 1 个应用测试）。",
                    "3. 强行停止目标应用后重新打开，确保 LSPosed 把模块加载进它的进程。",
                    "4. 回到本应用，在首页打开该应用的开关（默认即定位 / 相机 / 麦克风「按需授予」）。",
                    "5. 在目标应用里点击「附近商家」等按钮测试；修改规则 1 秒内热生效，无需再次重启。"
                )
            )
        )

        content.addView(
            sectionCard(
                "一次动态授权的完整过程（以定位为例）", R.color.cyan,
                listOf(
                    "① 平时：应用读取定位 → 返回空值（回调被丢弃、getLastKnownLocation 为 null、坐标读数归零）。",
                    "② 点击瞬间：命中触发词「附近 / 附近商家 / 定位」→ 立即开启 10 秒授权窗口，返回真实定位。",
                    "③ 倒计时结束：授权窗口自动关闭 → 应用再读定位只能拿到配置的假位置。",
                    "④ 相机 / 麦克风：应用退到后台时，调用直接返回「摄像头被占用 / 麦克风被占用」；前台时按「前台即放行」或「点击触发后才放行」放行。"
                )
            )
        )

        content.addView(
            sectionCard(
                "三种守护模式", R.color.amber,
                listOf(
                    "• 放行：完全不拦截，应用直接使用系统能力。",
                    "• 始终隐身：任何时刻都不给真实权限——定位按「空值 / 假位置 / 智能」返回，相机与麦克风始终返回设备被占用。",
                    "• 按需授予：默认隐身；命中触发行为时临时放行并启动倒计时，超时自动收回。定位在超时后切换为假位置，相机 / 麦克风在后台调用时返回被占用。"
                )
            )
        )

        content.addView(
            sectionCard(
                "触发词如何匹配", R.color.pink,
                listOf(
                    "• 通过 Hook View.performClick / performLongClick 感知点击，不注入界面、不读取输入法。",
                    "• 采集被点击控件的 TextView 文本、contentDescription、资源条目名（如 btn_nearby），以及两级子容器的文本。",
                    "• 按钮任意文字包含关键词即命中（忽略大小写）：默认定位「附近、定位、位置、周边、地图…」，相机「扫一扫、扫码、拍照…」，麦克风「语音、按住说话、录音…」。",
                    "• 可在应用规则页为每个应用单独增删关键词、调整时长（3 ~ 120 秒）。"
                )
            )
        )

        content.addView(
            sectionCard(
                "排查日志", R.color.cyan,
                listOf(
                    "• 在 LSPosed 管理器的「日志」页搜索 PermissionGhost。",
                    "• 或使用 adb：adb logcat | grep PermissionGhost。",
                    "• 日志会记录：模块加载、触发词命中、临时授权时长、相机 / 麦克风被拦截的原因（隐身 / 后台 / 未触发）。"
                )
            )
        )

        content.addView(
            sectionCard(
                "兼容性与已知限制", R.color.amber,
                listOf(
                    "• 必须先在 LSPosed 作用域中勾选目标应用，模块才能进入其进程；首次启用后需重启目标应用。",
                    "• 触发识别依赖 Android View 文本。Jetpack Compose 编写的按钮、WebView / 小程序 / 游戏引擎内自绘按钮没有可读取的 View 文本，无法命中触发词——此时按需模式会保持隐身（安全优先），可改用相机 / 麦克风的「前台即放行」或放行模式。",
                    "• 定位拦截覆盖 android.location.Location 的全部常见读取路径；若应用通过 NDK / 私有 SDK 直接读取 GNSS 原始数据，则不在 Hook 范围内。",
                    "• 麦克风拦截覆盖 AudioRecord（含 Builder）与 MediaRecorder；使用 OpenSL ES / AAudio 在 native 层直接录音的应用可能不受影响。",
                    "• 系统框架（android）、SystemUI 与模块自身不会被 Hook；配置改动对已加载进程 1 秒内热生效。"
                )
            )
        )

        content.addView(
            sectionCard(
                "隐私说明", R.color.accent,
                listOf(
                    "• 本模块不申请网络权限，配置、关键词与假坐标只保存在本机，不会上传任何数据。",
                    "• Hook 逻辑运行在目标应用进程内，只做权限结果的拦截与放行，不采集、不保存你的真实位置或录音。"
                )
            )
        )
    }

    private fun sectionCard(title: String, tintRes: Int, lines: List<String>): MaterialCardView {
        val card = card(pad = 16, radius = 20f)
        val head = hBox()
        val dot = View(this).apply {
            background = roundDrawable(clr(tintRes), 4f)
        }
        head.addView(dot, lp(dp(8), dp(8), r = 8))
        head.addView(tv(title, 14.5f, clr(R.color.text), bold = true))
        card.col.addView(head)
        for (line in lines) {
            card.col.addView(
                tv(line, 12f, clr(R.color.textDim)).apply {
                    layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 9)
                    setLineSpacing(0f, 1.3f)
                }
            )
        }
        return card
    }
}
