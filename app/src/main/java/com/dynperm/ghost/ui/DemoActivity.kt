package com.dynperm.ghost.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import com.dynperm.ghost.core.LocationAccess
import com.dynperm.ghost.core.LocationFallback
import com.dynperm.ghost.core.MediaAccess
import com.dynperm.ghost.core.PermKind
import com.dynperm.ghost.core.PermRule
import com.dynperm.ghost.core.PolicyEngine
import com.dynperm.ghost.data.ConfigManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 动态授权演示：不依赖 LSPosed，直接驱动与 Hook 引擎相同的 PolicyEngine，
 * 用于直观展示「平时空值 → 点击瞬间真实 → 倒计时结束假位置」与后台占用逻辑。
 */
class DemoActivity : AppCompatActivity() {

    private class StatusWidgets(val pill: TextView, val sub: TextView)

    private lateinit var engine: PolicyEngine
    private var foreground = true

    private lateinit var locWidgets: StatusWidgets
    private lateinit var camWidgets: StatusWidgets
    private lateinit var micWidgets: StatusWidgets
    private lateinit var foregroundControl: SegmentedControl
    private lateinit var logView: TextView
    private val logs = ArrayList<String>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private var prevLoc: LocationAccess? = null
    private var prevCam: MediaAccess? = null
    private var prevMic: MediaAccess? = null

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            updateStatuses()
            handler.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val g = ConfigManager.global
        val demoRule = AppRule(
            enabled = true,
            location = PermRule(
                mode = GuardMode.DYNAMIC,
                keywords = g.defaultLocationKeywords,
                durationSec = g.defaultDurationSec,
                fallback = LocationFallback.SMART
            ),
            camera = PermRule(
                mode = GuardMode.DYNAMIC,
                keywords = g.defaultCameraKeywords,
                durationSec = g.defaultDurationSec,
                gateByTrigger = true
            ),
            mic = PermRule(
                mode = GuardMode.DYNAMIC,
                keywords = g.defaultMicKeywords,
                durationSec = g.defaultDurationSec,
                gateByTrigger = true
            )
        )
        engine = PolicyEngine(demoRule, g) { SystemClock.elapsedRealtime() }

        val root = vBox().apply {
            setBackgroundColor(clr(R.color.bg))
            fitsSystemWindows = true
        }
        setContentView(root)

        // 顶部栏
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
        bar.addView(tv("动态授权演示", 18f, clr(R.color.text), bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 2))
        root.addView(bar)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = vBox().apply { setPadding(dp(16), dp(6), dp(16), dp(28)) }
        scroll.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // 说明
        val intro = card(pad = 14, radius = 18f, fill = R.color.panelSoft, stroke = R.color.strokeSoft)
        intro.col.addView(
            tv(
                "演示页直接运行与 Hook 引擎相同的策略核心（PolicyEngine），不需要 LSPosed 即可体验：" +
                    "点击下方模拟应用里的按钮，观察权限如何在瞬间临时放行、倒计时结束后自动收回。",
                11.8f, clr(R.color.textDim)
            ).apply { setLineSpacing(0f, 1.25f) }
        )
        content.addView(intro)

        // 模拟应用卡片
        val sim = card(pad = 16, radius = 22f)
        val simHead = hBox()
        simHead.addView(iconBadge(R.drawable.ic_apps, R.color.cyan, R.color.cyanDeep, 40, 21))
        val simCol = vBox()
        simCol.addView(tv("模拟目标应用", 15f, clr(R.color.text), bold = true))
        simCol.addView(
            tv("以下按钮模拟应用内可点击控件，点击会走真实的关键词触发流程", 11f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 2)
            }
        )
        simHead.addView(simCol, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 10))
        sim.col.addView(simHead)

        foregroundControl = SegmentedControl(
            this,
            listOf("fg" to "前台运行", "bg" to "退到后台"),
            "fg"
        ) { key ->
            foreground = key == "fg"
            addLog(if (foreground) "应用切回前台 → 相机 / 麦克风恢复前台可用策略" else "应用退到后台 → 相机 / 麦克风后台调用将返回「被占用」")
            updateStatuses()
        }
        sim.col.addView(foregroundControl, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 12))

        sim.col.addView(divider().apply { layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1), t = 12, b = 2) })

        locWidgets = statusRow(sim.col, PermKind.LOCATION)
        camWidgets = statusRow(sim.col, PermKind.CAMERA)
        micWidgets = statusRow(sim.col, PermKind.MIC)

        sim.col.addView(
            tv("模拟 APP 内按钮（点击触发临时授权）", 11.5f, clr(R.color.textFaint), bold = true).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 14, b = 4)
            }
        )
        val btnRow = hBox()
        val bLoc = btn("附近商家", primary = false) { onSimClick(PermKind.LOCATION, "附近商家") }.apply {
            setTextColor(clr(R.color.cyan))
            textSize = 12.5f
        }
        val bCam = btn("扫一扫", primary = false) { onSimClick(PermKind.CAMERA, "扫一扫") }.apply {
            setTextColor(clr(R.color.amber))
            textSize = 12.5f
        }
        val bMic = btn("按住说话", primary = false) { onSimClick(PermKind.MIC, "按住说话") }.apply {
            setTextColor(clr(R.color.pink))
            textSize = 12.5f
        }
        btnRow.addView(bLoc, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 4))
        btnRow.addView(bCam, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4, r = 4))
        btnRow.addView(bMic, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4))
        sim.col.addView(btnRow)

        sim.col.addView(
            tv(
                "相机 / 麦克风演示规则已开启「需点击触发按钮后才放行」；点击「扫一扫」或「按住说话」后开始 10 秒倒计时，切到后台则立即被占用。",
                11f, clr(R.color.textFaint)
            ).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 10)
                setLineSpacing(0f, 1.2f)
            }
        )
        content.addView(sim)

        // 日志卡片
        val logCard = card(pad = 16, radius = 20f)
        logCard.col.addView(tv("行为日志", 14.5f, clr(R.color.text), bold = true))
        logView = tv("", 11.5f, clr(R.color.textDim)).apply {
            setLineSpacing(0f, 1.35f)
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 8)
        }
        logCard.col.addView(logView)
        content.addView(logCard)

        addLog("演示开始：定位为动态模式（智能），相机 / 麦克风为动态模式（需点击触发）")
        updateStatuses()
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(ticker)
    }

    // ------------------------------------------------------------------ UI

    private fun statusRow(parent: ViewGroup, kind: PermKind): StatusWidgets {
        val row = hBox().apply {
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 10)
            gravity = Gravity.TOP
        }
        row.addView(iconBadge(kindIcon(kind), kindTint(kind), kindTintDeep(kind), 32, 17))
        val col = vBox()
        col.addView(tv(kindTitle(kind), 13f, clr(R.color.text), bold = true))
        val sub = tv("", 11f, clr(R.color.textDim))
        sub.setLineSpacing(0f, 1.15f)
        col.addView(
            sub,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(2)
            }
        )
        row.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 10, r = 8))
        val pill = tv("", 11f, clr(R.color.textDim), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(9), dp(5), dp(9), dp(5))
        }
        row.addView(pill)
        parent.addView(row)
        return StatusWidgets(pill, sub)
    }

    private fun setPill(pill: TextView, text: String, textColorRes: Int, bgRes: Int) {
        pill.text = text
        pill.setTextColor(clr(textColorRes))
        pill.background = roundDrawable(clr(bgRes), 10f)
    }

    private fun onSimClick(kind: PermKind, text: String) {
        val hit = engine.keywordHit(kind, text)
        if (hit && engine.arm(kind)) {
            val dur = engine.ruleOf(kind)?.durationSec ?: 10
            addLog("点击「$text」→ 命中${kindName(kind)}触发词，临时放行 $dur 秒")
        } else {
            addLog("点击「$text」→ 未命中触发条件（检查关键词或应用是否已启用）")
        }
        updateStatuses()
    }

    private fun updateStatuses() {
        val g = engine.globalConfig
        val fakeCoords = String.format(Locale.US, "%.4f, %.4f", g.fakeLat, g.fakeLng)

        // ---------- 定位 ----------
        val loc = engine.locationDecision()
        val locRemain = engine.remainingMs(PermKind.LOCATION) / 1000.0
        when (loc) {
            LocationAccess.REAL -> {
                setPill(locWidgets.pill, "真实定位", R.color.accent, R.color.accentDeep)
                locWidgets.sub.text = String.format(Locale.US, "临时放行中 · 剩余 %.1f 秒 · 真实坐标 23.1291, 113.2644", locRemain)
            }
            LocationAccess.EMPTY -> {
                setPill(locWidgets.pill, "空值", R.color.textDim, R.color.panelHigh)
                locWidgets.sub.text = "未授权：定位回调被丢弃，getLastKnownLocation 返回 null"
            }
            LocationAccess.FAKE -> {
                setPill(locWidgets.pill, "假位置", R.color.amber, R.color.amberDeep)
                locWidgets.sub.text = "授权已收回：后续读取返回假坐标 $fakeCoords"
            }
        }
        if (prevLoc == LocationAccess.REAL && loc != LocationAccess.REAL) {
            addLog("倒计时结束 → 定位授权自动收回，后续读取返回${if (loc == LocationAccess.FAKE) "假位置 $fakeCoords" else "空值"}")
        }
        prevLoc = loc

        // ---------- 相机 ----------
        val cam = engine.cameraDecision(foreground)
        val camRemain = engine.remainingMs(PermKind.CAMERA) / 1000.0
        updateMediaStatus(
            camWidgets, cam,
            allowText = "临时放行",
            allowSub = { String.format(Locale.US, "前台可用 · 剩余 %.1f 秒", camRemain) },
            bgSub = "应用在后台 → openCamera 回调 ERROR_CAMERA_IN_USE / Camera.open 连接失败",
            notTriggeredSub = "未在授权窗口内 → 返回「摄像头被占用」"
        )
        if (prevCam == MediaAccess.ALLOW && cam != MediaAccess.ALLOW) {
            addLog(
                if (cam == MediaAccess.BLOCK_BACKGROUND) "应用位于后台 → 相机授权已收回（摄像头被占用）"
                else "相机倒计时结束 → 授权已收回（摄像头被占用）"
            )
        }
        prevCam = cam

        // ---------- 麦克风 ----------
        val mic = engine.micDecision(foreground)
        val micRemain = engine.remainingMs(PermKind.MIC) / 1000.0
        updateMediaStatus(
            micWidgets, mic,
            allowText = "临时放行",
            allowSub = { String.format(Locale.US, "前台可用 · 剩余 %.1f 秒", micRemain) },
            bgSub = "应用在后台 → AudioRecord 保持停止 / MediaRecorder 启动失败",
            notTriggeredSub = "未在授权窗口内 → 返回「麦克风被占用」"
        )
        if (prevMic == MediaAccess.ALLOW && mic != MediaAccess.ALLOW) {
            addLog(
                if (mic == MediaAccess.BLOCK_BACKGROUND) "应用位于后台 → 麦克风授权已收回（麦克风被占用）"
                else "麦克风倒计时结束 → 授权已收回（麦克风被占用）"
            )
        }
        prevMic = mic
    }

    private fun updateMediaStatus(
        widgets: StatusWidgets,
        access: MediaAccess,
        allowText: String,
        allowSub: () -> String,
        bgSub: String,
        notTriggeredSub: String
    ) {
        when (access) {
            MediaAccess.ALLOW -> {
                setPill(widgets.pill, allowText, R.color.accent, R.color.accentDeep)
                widgets.sub.text = allowSub()
            }
            MediaAccess.BLOCK_BACKGROUND -> {
                setPill(widgets.pill, "被占用", R.color.red, R.color.redDeep)
                widgets.sub.text = bgSub
            }
            MediaAccess.BLOCK_NOT_TRIGGERED -> {
                setPill(widgets.pill, "被占用", R.color.red, R.color.redDeep)
                widgets.sub.text = notTriggeredSub
            }
            MediaAccess.BLOCK_STEALTH -> {
                setPill(widgets.pill, "被占用", R.color.red, R.color.redDeep)
                widgets.sub.text = "始终隐身模式 → 返回设备被占用"
            }
        }
    }

    private fun addLog(text: String) {
        logs.add(0, "${timeFmt.format(Date())}  $text")
        while (logs.size > 16) logs.removeAt(logs.size - 1)
        if (::logView.isInitialized) {
            logView.text = logs.joinToString("\n")
        }
    }

    private fun kindName(kind: PermKind): String = when (kind) {
        PermKind.LOCATION -> "定位"
        PermKind.CAMERA -> "相机"
        PermKind.MIC -> "麦克风"
    }
}
