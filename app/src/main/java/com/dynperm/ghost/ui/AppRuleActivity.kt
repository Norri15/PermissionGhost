package com.dynperm.ghost.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.dynperm.ghost.R
import com.dynperm.ghost.core.AppRule
import com.dynperm.ghost.core.GuardMode
import com.dynperm.ghost.core.LocationFallback
import com.dynperm.ghost.core.PermKind
import com.dynperm.ghost.core.PermRule
import com.dynperm.ghost.core.defaultEnabledRule
import com.dynperm.ghost.data.ConfigManager
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.util.EnumMap

class AppRuleActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_LABEL = "label"

        fun intent(context: Context, pkg: String, label: String): Intent =
            Intent(context, AppRuleActivity::class.java)
                .putExtra(EXTRA_PKG, pkg)
                .putExtra(EXTRA_LABEL, label)
    }

    private lateinit var pkg: String
    private lateinit var label: String
    private lateinit var enableSwitch: MaterialSwitch
    private val sections = EnumMap<PermKind, PermSectionView>(PermKind::class.java)

    private val rule: AppRule
        get() = ConfigManager.ruleFor(pkg)
    private val global
        get() = ConfigManager.global

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra(EXTRA_PKG) ?: run {
            finish()
            return
        }
        label = intent.getStringExtra(EXTRA_LABEL) ?: pkg

        val root = vBox().apply {
            setBackgroundColor(clr(R.color.bg))
            fitsSystemWindows = true
        }
        setContentView(root)

        // ---------------- 顶部栏 ----------------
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
        val barCol = vBox().apply { layoutParams = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 2) }
        barCol.addView(
            tv(label, 17f, clr(R.color.text), bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        barCol.addView(
            tv(pkg, 11f, clr(R.color.textFaint)).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        bar.addView(barCol)
        root.addView(bar)

        // ---------------- 滚动内容 ----------------
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val content = vBox().apply { setPadding(dp(16), dp(6), dp(16), dp(28)) }
        scroll.addView(
            content,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // 启用开关
        val enableCard = card(pad = 14, radius = 18f)
        val erow = hBox()
        erow.addView(iconBadge(R.drawable.ic_shield, R.color.accent, R.color.accentDeep, 38, 20))
        val ecol = vBox()
        ecol.addView(tv("对此应用启用动态隐身", 14.5f, clr(R.color.text), bold = true))
        ecol.addView(
            tv("关闭时下方规则仅作预配置，不会生效", 11f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 2)
            }
        )
        erow.addView(ecol, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 10, r = 8))
        enableSwitch = msw(rule.enabled) { checked -> onEnableToggled(checked) }
        erow.addView(enableSwitch)
        enableCard.col.addView(erow)
        content.addView(enableCard)

        // 三个权限分区
        for (kind in PermKind.values()) {
            val section = PermSectionView(this, kind)
            sections[kind] = section
            content.addView(section)
        }

        // 提示
        val note = card(pad = 14, radius = 16f, fill = R.color.panelSoft, stroke = R.color.strokeSoft)
        note.col.addView(tv("生效提示", 12.5f, clr(R.color.amber), bold = true))
        note.col.addView(
            tv(
                "LSPosed 作用域决定模块能否进入目标应用进程；这里的开关只决定进入后是否按规则拦截。" +
                    "所有修改即时保存，Hook 进程会在 1 秒内热更新规则；首次启用后建议强行停止目标应用再重新打开。",
                11.5f, clr(R.color.textDim)
            ).apply { layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 5) }
        )
        content.addView(note)

        val reset = btn("恢复默认规则", primary = false) { confirmReset() }
        reset.layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(46), t = 2)
        content.addView(reset)

        refreshAll()
    }

    private fun saveRule(newRule: AppRule) {
        ConfigManager.setAppRule(pkg, newRule)
    }

    private fun onEnableToggled(checked: Boolean) {
        val cur = rule
        val next = if (checked && cur.isPristine) defaultEnabledRule(global, true) else cur.copy(enabled = checked)
        saveRule(next)
        refreshAll()
    }

    private fun refreshAll() {
        enableSwitch.setOnCheckedChangeListener(null)
        enableSwitch.isChecked = rule.enabled
        enableSwitch.setOnCheckedChangeListener { _, checked -> onEnableToggled(checked) }
        sections.values.forEach { it.refresh() }
    }

    private fun confirmReset() {
        MaterialAlertDialogBuilder(this, R.style.Theme_PermissionGhost_Dialog)
            .setTitle("恢复默认规则？")
            .setMessage("定位、相机、麦克风将恢复为默认的「按需临时授予」配置，并套用全局默认关键词、时长与假位置。")
            .setNegativeButton("取消", null)
            .setPositiveButton("恢复") { _, _ ->
                saveRule(defaultEnabledRule(global, enabled = rule.enabled))
                refreshAll()
            }
            .show()
    }

    // =====================================================================
    // 单个权限的规则卡片
    // =====================================================================

    private inner class PermSectionView(context: Context, val kind: PermKind) : MaterialCardView(context) {
        private val body: LinearLayout = vBox()
        private val modeControl: SegmentedControl
        private val descView: TextView
        private val fallbackBox: LinearLayout
        private val fallbackControl: SegmentedControl
        private val fallbackDesc: TextView
        private val dynamicBox: LinearLayout
        private val gateRow: LinearLayout
        private val gateSwitch: MaterialSwitch
        private val keywordBox: LinearLayout
        private val keywordTitle: TextView
        private val keywordHint: TextView
        private val keywordHost: LinearLayout
        private val durationBox: LinearLayout
        private val durationValue: TextView
        private val durationSlider: Slider
        private var keywordEditor: KeywordEditor? = null
        private var editorKeywords: List<String>? = null

        init {
            radius = context.dpf(20f)
            setCardBackgroundColor(clr(R.color.panel))
            strokeColor = clr(R.color.stroke)
            strokeWidth = dp(1)
            cardElevation = 0f
            setContentPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            // MaterialCardView 是 FrameLayout，必须用一个纵向 LinearLayout 承载全部内容，避免子 View 重叠
            addView(body, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))

            val curRule = rule.ruleOf(kind)

            // 标题行
            val header = hBox()
            header.addView(iconBadge(kindIcon(kind), kindTint(kind), kindTintDeep(kind), 38, 20))
            val titleCol = vBox()
            titleCol.addView(tv(kindTitle(kind), 15.5f, clr(R.color.text), bold = true))
            titleCol.addView(
                tv(kindSubtitle(kind), 11f, clr(R.color.textDim)).apply {
                    layoutParams = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 2)
                }
            )
            header.addView(titleCol, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 10))
            body.addView(header)

            // 模式选择
            modeControl = SegmentedControl(
                context,
                listOf(
                    GuardMode.ALLOW.name to "放行",
                    GuardMode.STEALTH.name to "始终隐身",
                    GuardMode.DYNAMIC.name to "按需授予"
                ),
                curRule.mode.name
            ) { key -> onModeChanged(GuardMode.valueOf(key)) }
            body.addView(
                modeControl,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 14)
            )

            descView = tv("", 12f, clr(R.color.textDim))
            descView.setLineSpacing(0f, 1.2f)
            body.addView(
                descView,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 10)
            )

            // 定位：隐身返回值策略
            fallbackBox = vBox()
            if (kind == PermKind.LOCATION) {
                fallbackBox.addView(sectionLabel("隐身时返回", top = 14))
                fallbackControl = SegmentedControl(
                    context,
                    listOf(
                        LocationFallback.EMPTY.name to "空值",
                        LocationFallback.FAKE.name to "假位置",
                        LocationFallback.SMART.name to "智能"
                    ),
                    curRule.fallback.name
                ) { key -> onFallbackChanged(LocationFallback.valueOf(key)) }
                fallbackBox.addView(
                    fallbackControl,
                    lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 8)
                )
                fallbackDesc = tv("", 11.5f, clr(R.color.textFaint))
                fallbackDesc.setLineSpacing(0f, 1.2f)
                fallbackBox.addView(
                    fallbackDesc,
                    lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 7)
                )
            } else {
                fallbackControl = SegmentedControl(context, emptyList(), "") { }
                fallbackDesc = tv("", 11f, clr(R.color.textFaint))
            }
            body.addView(fallbackBox)

            // 动态模式配置区
            dynamicBox = vBox()

            // 相机/麦克风：是否需要点击触发按钮
            gateRow = hBox()
            gateSwitch = msw(curRule.gateByTrigger) { checked ->
                updateRuleOfKind { it.copy(gateByTrigger = checked) }
                refresh()
            }
            if (kind != PermKind.LOCATION) {
                val gateCol = vBox()
                gateCol.addView(tv("需点击触发按钮后才放行", 13f, clr(R.color.text), bold = true))
                gateCol.addView(
                    tv("关闭：应用在前台即可使用；开启：仅点击命中关键词的按钮后临时放行", 11f, clr(R.color.textFaint)).apply {
                        layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 2)
                    }
                )
                gateRow.addView(gateCol, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 8))
                gateRow.addView(gateSwitch)
            }
            dynamicBox.addView(
                gateRow,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 12)
            )

            // 关键词
            keywordBox = vBox()
            keywordTitle = tv("触发按钮关键词", 13f, clr(R.color.text), bold = true)
            keywordBox.addView(
                keywordTitle,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 12)
            )
            keywordHint = tv("", 11f, clr(R.color.textFaint))
            keywordHint.setLineSpacing(0f, 1.2f)
            keywordBox.addView(
                keywordHint,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 4)
            )
            keywordHost = vBox()
            keywordBox.addView(
                keywordHost,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 8)
            )
            dynamicBox.addView(keywordBox)

            // 时长
            durationBox = vBox()
            val durHead = hBox()
            durHead.addView(
                tv("临时放行时长", 13f, clr(R.color.text), bold = true),
                lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            durationValue = tv("", 13f, clr(R.color.accent), bold = true)
            durHead.addView(durationValue)
            durationBox.addView(
                durHead,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 12)
            )
            durationSlider = Slider(context).apply {
                valueFrom = 3f
                valueTo = 120f
                stepSize = 1f
                value = curRule.durationSec.coerceIn(3, 120).toFloat()
                addOnChangeListener { _, value, fromUser ->
                    if (fromUser) {
                        updateRuleOfKind { it.copy(durationSec = value.toInt()) }
                        refresh()
                    }
                }
            }
            durationBox.addView(
                durationSlider,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 2)
            )
            dynamicBox.addView(durationBox)

            body.addView(dynamicBox)
            refresh()
        }

        private fun onModeChanged(mode: GuardMode) {
            updateRuleOfKind { it.copy(mode = mode) }
            refresh()
        }

        private fun onFallbackChanged(fb: LocationFallback) {
            updateRuleOfKind { it.copy(fallback = fb) }
            refresh()
        }

        fun refresh() {
            val r = rule.ruleOf(kind)

            modeControl.select(r.mode.name, notify = false)
            applyModeColors(r.mode)
            if (kind == PermKind.LOCATION) {
                fallbackControl.select(r.fallback.name, notify = false)
            }

            gateSwitch.setOnCheckedChangeListener(null)
            gateSwitch.isChecked = r.gateByTrigger
            gateSwitch.setOnCheckedChangeListener { _, checked ->
                updateRuleOfKind { it.copy(gateByTrigger = checked) }
                refresh()
            }

            durationValue.text = "${r.durationSec} 秒"
            val dur = r.durationSec.coerceIn(3, 120)
            if (durationSlider.value.toInt() != dur) {
                durationSlider.value = dur.toFloat()
            }

            val mode = r.mode
            val isLocation = kind == PermKind.LOCATION
            fallbackBox.visibility = if (isLocation && mode != GuardMode.ALLOW) View.VISIBLE else View.GONE
            dynamicBox.visibility = if (mode == GuardMode.DYNAMIC) View.VISIBLE else View.GONE
            val needTrigger = isLocation || r.gateByTrigger
            keywordBox.visibility = if (needTrigger) View.VISIBLE else View.GONE
            durationBox.visibility = if (needTrigger) View.VISIBLE else View.GONE
            keywordTitle.text = if (isLocation) "触发按钮关键词" else "触发按钮关键词（仅点击后放行）"
            keywordHint.text = when (kind) {
                PermKind.LOCATION ->
                    "用户点击的按钮文字包含以下任意词时，立即临时放行真实定位；倒计时结束后自动收回。"
                PermKind.CAMERA ->
                    "用户点击的按钮文字包含以下任意词时，临时放行相机；与前后台判断、倒计时同时生效。"
                PermKind.MIC ->
                    "用户点击的按钮文字包含以下任意词时，临时放行麦克风；与前后台判断、倒计时同时生效。"
            }

            if (keywordEditor == null || editorKeywords != r.keywords) {
                keywordHost.removeAllViews()
                editorKeywords = r.keywords
                val editor = KeywordEditor(context, r.keywords) { list ->
                    updateRuleOfKind { it.copy(keywords = list) }
                    editorKeywords = list
                }
                keywordEditor = editor
                keywordHost.addView(
                    editor,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }

            descView.text = modeDescription(kind, mode, r)
            fallbackDesc.text = fallbackDescription(mode, r.fallback)
        }

        private fun applyModeColors(mode: GuardMode) {
            val fillRes: Int
            val textRes: Int
            when (mode) {
                GuardMode.DYNAMIC -> {
                    fillRes = R.color.accent
                    textRes = R.color.accentInk
                }
                GuardMode.STEALTH -> {
                    fillRes = R.color.amber
                    textRes = R.color.bg
                }
                GuardMode.ALLOW -> {
                    fillRes = R.color.cyan
                    textRes = R.color.bg
                }
            }
            modeControl.setActiveColors(clr(fillRes), clr(textRes))
        }

        private fun updateRuleOfKind(transform: (PermRule) -> PermRule) {
            saveRule(rule.withRule(kind, transform(rule.ruleOf(kind))))
        }

        private fun sectionLabel(text: String, top: Int): TextView =
            tv(text, 12.5f, clr(R.color.textDim), bold = true).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = top)
            }
    }

    // =====================================================================
    // 文案
    // =====================================================================

    private fun kindSubtitle(kind: PermKind): String = when (kind) {
        PermKind.LOCATION -> "位置信息 · GPS / 网络定位 / Fused 定位"
        PermKind.CAMERA -> "摄像头 · Camera1 / Camera2 / CameraX"
        PermKind.MIC -> "麦克风 · AudioRecord / MediaRecorder"
    }

    private fun modeDescription(kind: PermKind, mode: GuardMode, r: PermRule): String = when (mode) {
        GuardMode.ALLOW -> when (kind) {
            PermKind.LOCATION -> "不做任何拦截：应用可以直接获取真实定位。"
            PermKind.CAMERA -> "不做任何拦截：应用可以直接使用相机。"
            PermKind.MIC -> "不做任何拦截：应用可以直接使用麦克风。"
        }
        GuardMode.STEALTH -> when (kind) {
            PermKind.LOCATION -> "任何时刻都不返回真实位置，按下方「隐身时返回」策略返回空值或假位置。"
            PermKind.CAMERA -> "任何时刻调用相机都返回「摄像头被占用」：Camera1 抛出连接失败，Camera2 / CameraX 回调 ERROR_CAMERA_IN_USE。"
            PermKind.MIC -> "任何时刻调用麦克风都返回「麦克风被占用」：AudioRecord 保持停止状态、read 返回错误，MediaRecorder 启动失败。"
        }
        GuardMode.DYNAMIC -> when (kind) {
            PermKind.LOCATION ->
                "默认隐身；用户点击命中触发词的按钮（如「附近商家」）时，临时放行 ${r.durationSec} 秒真实定位，倒计时结束自动收回并切换为假位置。"
            PermKind.CAMERA -> if (r.gateByTrigger) {
                "应用在前台且点击命中触发词的按钮（如「扫一扫」）后，临时放行 ${r.durationSec} 秒；其余时刻与后台均返回「摄像头被占用」。"
            } else {
                "应用在前台时可正常使用相机；一旦退到后台，调用立即返回「摄像头被占用」。"
            }
            PermKind.MIC -> if (r.gateByTrigger) {
                "应用在前台且点击命中触发词的按钮（如「按住说话」）后，临时放行 ${r.durationSec} 秒；其余时刻与后台均返回「麦克风被占用」。"
            } else {
                "应用在前台时可正常使用麦克风；一旦退到后台，调用立即返回「麦克风被占用」。"
            }
        }
    }

    private fun fallbackDescription(mode: GuardMode, fb: LocationFallback): String {
        val g = global
        val coords = String.format(java.util.Locale.US, "%.4f, %.4f", g.fakeLat, g.fakeLng)
        return if (mode == GuardMode.STEALTH) {
            when (fb) {
                LocationFallback.EMPTY -> "空值：定位回调被丢弃，getLastKnownLocation 返回 null，坐标读数归零。"
                LocationFallback.FAKE -> "假位置：始终返回全局参数中配置的假坐标（$coords）。"
                LocationFallback.SMART -> "智能（始终隐身模式下等同假位置）：始终返回全局配置的假坐标（$coords）。"
            }
        } else {
            when (fb) {
                LocationFallback.EMPTY -> "空值：未放行时定位保持空值，不产生任何真实位置。"
                LocationFallback.FAKE -> "假位置：未放行时直接返回全局配置的假坐标（$coords）。"
                LocationFallback.SMART -> "智能：首次触发前返回空值；临时放行结束超时后自动切换为假位置（平时空值 → 点击瞬间真实 → 倒计时结束假位置）。"
            }
        }
    }
}
