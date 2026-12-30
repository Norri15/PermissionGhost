package com.dynperm.ghost.ui

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dynperm.ghost.R
import com.dynperm.ghost.core.GuardMode
import com.dynperm.ghost.core.PermKind
import com.dynperm.ghost.core.defaultEnabledRule
import com.dynperm.ghost.data.ConfigManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch

private data class AppEntry(
    val pkg: String,
    val label: String,
    val icon: Drawable,
    val system: Boolean
)

class MainActivity : AppCompatActivity() {

    private val allApps = ArrayList<AppEntry>()
    private val shown = ArrayList<AppEntry>()
    private var loaded = false
    private var query = ""
    private var onlyEnabled = false

    private lateinit var adapter: AppAdapter
    private lateinit var emptyView: TextView
    private lateinit var countView: TextView
    private lateinit var statEnabled: TextView
    private lateinit var statDynamic: TextView
    private lateinit var statDuration: TextView
    private lateinit var masterSwitch: MaterialSwitch
    private lateinit var filterBtn: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = vBox().apply {
            setBackgroundColor(clr(R.color.bg))
            fitsSystemWindows = true
        }
        setContentView(root)

        buildHeader(root)
        buildActions(root)
        buildSearch(root)
        buildList(root)
        buildFooter(root)
    }

    override fun onResume() {
        super.onResume()
        refreshStats()
        if (loaded) applyFilter()
    }

    // ------------------------------------------------------------------ header

    private fun buildHeader(root: LinearLayout) {
        val head = hBox().apply {
            setPadding(dp(20), dp(14), dp(20), 0)
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = vBox()
        titles.addView(tv("权限动态隐身器", 23f, clr(R.color.text), bold = true))
        titles.addView(
            tv("LSPosed · 基于操作行为的动态权限控制", 11.5f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 4)
            }
        )
        head.addView(titles, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(iconBadge(R.drawable.ic_shield_eye, R.color.accent, R.color.accentDeep, 44, 24))
        root.addView(head)

        val master = card(pad = 16, radius = 22f)
        (master.layoutParams as LinearLayout.LayoutParams).setMargins(dp(16), dp(14), dp(16), dp(12))

        val row = hBox()
        val col = vBox()
        col.addView(tv("隐身总开关", 15f, clr(R.color.text), bold = true))
        col.addView(
            tv("关闭后所有应用、所有权限直接放行", 11.5f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 3)
            }
        )
        row.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        masterSwitch = msw(ConfigManager.global.masterEnabled) { checked ->
            ConfigManager.setGlobal(ConfigManager.global.copy(masterEnabled = checked))
            refreshStats()
        }
        row.addView(masterSwitch)
        master.col.addView(row)

        master.col.addView(divider().apply { layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(1), t = 12, b = 12) })

        val stats = hBox()
        statEnabled = addStat(stats, "已启用应用", R.color.accent)
        statDynamic = addStat(stats, "按需保护", R.color.cyan)
        statDuration = addStat(stats, "默认放行", R.color.amber)
        master.col.addView(stats)

        master.col.addView(
            tv(
                "首次使用：在 LSPosed 管理器中启用本模块，并将目标应用加入作用域；再回到这里打开应用开关。",
                11f, clr(R.color.amber)
            ).apply { layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 12) }
        )
        root.addView(master)
    }

    private fun addStat(parent: LinearLayout, label: String, colorRes: Int): TextView {
        val box = vBox()
        val value = tv("—", 17f, clr(colorRes), bold = true)
        val labelTv = tv(label, 10.5f, clr(R.color.textFaint))
        box.addView(value)
        box.addView(labelTv, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 3))
        parent.addView(box, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return value
    }

    private fun buildActions(root: LinearLayout) {
        val actions = hBox().apply { setPadding(dp(16), 0, dp(16), dp(10)) }
        val b1 = actionCard("全局参数", R.drawable.ic_tune, R.color.accent) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        val b2 = actionCard("动态演示", R.drawable.ic_play, R.color.cyan) {
            startActivity(Intent(this, DemoActivity::class.java))
        }
        val b3 = actionCard("使用说明", R.drawable.ic_help, R.color.amber) {
            startActivity(Intent(this, HelpActivity::class.java))
        }
        actions.addView(b1, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 4))
        actions.addView(b2, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4, r = 4))
        actions.addView(b3, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 4))
        root.addView(actions)
    }

    private fun actionCard(title: String, iconRes: Int, tintRes: Int, onClick: () -> Unit): MaterialCardView {
        val c = card(pad = 10, radius = 16f, bottomMargin = 0)
        c.isClickable = true
        c.isFocusable = true
        c.foreground = rippleForeground()
        val col = vBox().apply { gravity = Gravity.CENTER_HORIZONTAL }
        val iv = ImageView(this)
        iv.setImageResource(iconRes)
        iv.setColorFilter(clr(tintRes))
        col.addView(iv, lp(dp(22), dp(22)))
        col.addView(
            tv(title, 11.5f, clr(R.color.text), bold = true).apply {
                gravity = Gravity.CENTER
                layoutParams = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 6)
            }
        )
        c.col.addView(col, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        c.setOnClickListener { onClick() }
        return c
    }

    // ------------------------------------------------------------------ search

    private fun buildSearch(root: LinearLayout) {
        val searchRow = hBox().apply { setPadding(dp(16), 2, dp(16), dp(8)) }

        val searchBox = hBox().apply {
            background = roundDrawable(clr(R.color.panel), 14f, clr(R.color.stroke), 1f)
            setPadding(dp(12), 0, dp(8), 0)
        }
        val searchIcon = ImageView(this)
        searchIcon.setImageResource(R.drawable.ic_search)
        searchIcon.setColorFilter(clr(R.color.textFaint))
        searchBox.addView(searchIcon, lp(dp(18), dp(18)))

        val searchInput = EditText(this).apply {
            hint = "搜索应用名称或包名"
            setHintTextColor(clr(R.color.textFaint))
            setTextColor(clr(R.color.text))
            textSize = 13.5f
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    applyFilter()
                }
            })
        }
        searchBox.addView(searchInput, lp(0, dp(44), 1f, l = 8))
        searchRow.addView(searchBox, lp(0, dp(44), 1f))

        filterBtn = MaterialButton(this).apply {
            text = "仅看已启用"
            textSize = 11.5f
            isAllCaps = false
            cornerRadius = dp(14)
            insetTop = 0
            insetBottom = 0
            setPadding(dp(10), 0, dp(10), 0)
            minWidth = 0
            minimumWidth = 0
            setOnClickListener {
                onlyEnabled = !onlyEnabled
                styleFilterButton()
                applyFilter()
            }
        }
        styleFilterButton()
        searchRow.addView(filterBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44), l = 8))
        root.addView(searchRow)
    }

    private fun styleFilterButton() {
        filterBtn.backgroundTintList =
            ColorStateList.valueOf(clr(if (onlyEnabled) R.color.accentDeep else R.color.panel))
        filterBtn.setTextColor(clr(if (onlyEnabled) R.color.accent else R.color.textDim))
        filterBtn.strokeColor = ColorStateList.valueOf(clr(if (onlyEnabled) R.color.accent else R.color.stroke))
        filterBtn.strokeWidth = dp(1)
    }

    // ------------------------------------------------------------------ list

    private fun buildList(root: LinearLayout) {
        val listHead = hBox().apply {
            setPadding(dp(20), 2, dp(20), dp(6))
        }
        listHead.addView(tv("应用列表", 13f, clr(R.color.textDim), bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        countView = tv("", 11f, clr(R.color.textFaint))
        listHead.addView(countView)
        root.addView(listHead)

        val container = FrameLayout(this)
        val listView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            itemAnimator = DefaultItemAnimator()
            setPadding(dp(16), 2, dp(16), dp(16))
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        adapter = AppAdapter(
            shown,
            onClick = { entry -> openRule(entry) },
            onToggle = { entry, checked -> toggleApp(entry, checked) }
        )
        listView.adapter = adapter
        container.addView(listView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        emptyView = tv("正在读取已安装应用…", 13f, clr(R.color.textFaint)).apply {
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        container.addView(emptyView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        root.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        loadApps()
    }

    private fun buildFooter(root: LinearLayout) {
        root.addView(
            tv("配置热生效 · 无需重启目标应用 · 无网络权限", 10.5f, clr(R.color.textFaint)).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(6), dp(12), dp(10))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val result = ArrayList<AppEntry>()
            try {
                for (ai in pm.getInstalledApplications(0)) {
                    if (ai.packageName == packageName) continue
                    try {
                        val label = pm.getApplicationLabel(ai).toString()
                        val icon = ai.loadIcon(pm)
                        val system = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                        result.add(AppEntry(ai.packageName, label, icon, system))
                    } catch (_: Throwable) {
                    }
                }
            } catch (_: Throwable) {
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps.clear()
                allApps.addAll(result)
                loaded = true
                applyFilter()
                refreshStats()
            }
        }.start()
    }

    private fun applyFilter() {
        if (!::adapter.isInitialized || !::countView.isInitialized || !::emptyView.isInitialized) return
        val q = query.trim().lowercase()
        shown.clear()
        for (a in allApps) {
            if (q.isNotEmpty() && !a.label.lowercase().contains(q) && !a.pkg.lowercase().contains(q)) continue
            if (onlyEnabled && !ConfigManager.isEnabledFor(a.pkg)) continue
            shown.add(a)
        }
        shown.sortWith(
            compareBy<AppEntry>(
                { if (ConfigManager.isEnabledFor(it.pkg)) 0 else 1 },
                { if (it.system) 1 else 0 },
                { it.label.lowercase() }
            )
        )
        adapter.notifyDataSetChanged()
        countView.text = "${shown.size} 个应用"
        emptyView.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        emptyView.text = when {
            !loaded -> "正在读取已安装应用…"
            onlyEnabled -> "还没有启用任何应用\n打开下方列表的应用开关即可开始保护"
            q.isNotEmpty() -> "没有匹配「$query」的应用"
            else -> "暂无可配置的应用"
        }
    }

    private fun refreshStats() {
        val cfg = ConfigManager.config
        val enabled = cfg.apps.values.count { it.enabled }
        val dynamic = cfg.apps.values.count {
            it.enabled && (it.location.mode == GuardMode.DYNAMIC ||
                it.camera.mode == GuardMode.DYNAMIC ||
                it.mic.mode == GuardMode.DYNAMIC)
        }
        statEnabled.text = "$enabled 个"
        statDynamic.text = "$dynamic 个"
        statDuration.text = "${cfg.global.defaultDurationSec} 秒"

        masterSwitch.setOnCheckedChangeListener(null)
        masterSwitch.isChecked = cfg.global.masterEnabled
        masterSwitch.setOnCheckedChangeListener { _, checked ->
            ConfigManager.setGlobal(ConfigManager.global.copy(masterEnabled = checked))
            refreshStats()
        }
    }

    private fun openRule(entry: AppEntry) {
        startActivity(AppRuleActivity.intent(this, entry.pkg, entry.label))
    }

    private fun toggleApp(entry: AppEntry, checked: Boolean) {
        val cur = ConfigManager.ruleFor(entry.pkg)
        val next = if (checked && cur.isPristine) {
            defaultEnabledRule(ConfigManager.global, enabled = true)
        } else {
            cur.copy(enabled = checked)
        }
        ConfigManager.setAppRule(entry.pkg, next)
        refreshStats()
        applyFilter()
    }
}

// ---------------------------------------------------------------------------
// 列表适配器
// ---------------------------------------------------------------------------

private class AppAdapter(
    private val items: List<AppEntry>,
    private val onClick: (AppEntry) -> Unit,
    private val onToggle: (AppEntry, Boolean) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    class VH(val view: AppItemView) : RecyclerView.ViewHolder(view)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH = VH(AppItemView(parent.context))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val entry = items[position]
        val v = holder.view
        val ctx = v.context
        v.name.text = entry.label
        v.pkg.text = entry.pkg
        v.icon.setImageDrawable(entry.icon)

        val enabled = ConfigManager.isEnabledFor(entry.pkg)
        val rule = ConfigManager.ruleFor(entry.pkg)
        v.chips.removeAllViews()
        if (!enabled) {
            v.chips.addView(modeChip(ctx, "未启用", R.color.textFaint, R.color.panelHigh))
        } else {
            v.chips.addView(ruleChip(ctx, PermKind.LOCATION, rule.location.mode))
            v.chips.addView(ruleChip(ctx, PermKind.CAMERA, rule.camera.mode))
            v.chips.addView(ruleChip(ctx, PermKind.MIC, rule.mic.mode))
        }

        v.sw.setOnCheckedChangeListener(null)
        v.sw.isChecked = enabled
        v.sw.setOnCheckedChangeListener { _, checked -> onToggle(entry, checked) }
        v.setOnClickListener { onClick(entry) }
    }

    private fun ruleChip(ctx: Context, kind: PermKind, mode: GuardMode): TextView {
        val short = when (kind) {
            PermKind.LOCATION -> "定位"
            PermKind.CAMERA -> "相机"
            PermKind.MIC -> "麦克风"
        }
        val modeText = when (mode) {
            GuardMode.ALLOW -> "放行"
            GuardMode.STEALTH -> "隐身"
            GuardMode.DYNAMIC -> "按需"
        }
        val colorRes: Int
        val bgRes: Int
        when (mode) {
            GuardMode.DYNAMIC -> {
                colorRes = R.color.accent
                bgRes = R.color.accentDeep
            }
            GuardMode.STEALTH -> {
                colorRes = R.color.amber
                bgRes = R.color.amberDeep
            }
            GuardMode.ALLOW -> {
                colorRes = R.color.textFaint
                bgRes = R.color.panelHigh
            }
        }
        return modeChip(ctx, "$short·$modeText", colorRes, bgRes)
    }

    private fun modeChip(ctx: Context, text: String, colorRes: Int, bgRes: Int): TextView =
        ctx.tv(text, 10f, ctx.clr(colorRes), bold = true).apply {
            setPadding(ctx.dp(7), ctx.dp(3), ctx.dp(7), ctx.dp(3))
            background = ctx.roundDrawable(ctx.clr(bgRes), 8f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = ctx.dp(5) }
        }
}

private class AppItemView(context: Context) : MaterialCardView(context) {
    val icon = ImageView(context)
    val name = context.tv("", 15f, context.clr(R.color.text), bold = true)
    val pkg = context.tv("", 11f, context.clr(R.color.textFaint))
    val chips = LinearLayout(context)
    val sw = MaterialSwitch(context)

    init {
        radius = context.dpf(18f)
        setCardBackgroundColor(context.clr(R.color.panel))
        strokeColor = context.clr(R.color.stroke)
        strokeWidth = context.dp(1)
        cardElevation = 0f
        isClickable = true
        isFocusable = true
        foreground = context.rippleForeground()
        setContentPadding(context.dp(14), context.dp(12), context.dp(10), context.dp(12))

        val row = context.hBox()

        val iconBox = FrameLayout(context)
        iconBox.background = context.roundDrawable(context.clr(R.color.panelHigh), 12f)
        iconBox.addView(icon, FrameLayout.LayoutParams(context.dp(26), context.dp(26), Gravity.CENTER))
        row.addView(iconBox, LinearLayout.LayoutParams(context.dp(44), context.dp(44)))

        val col = context.vBox()
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.END
        col.addView(name)
        col.addView(
            pkg,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(2)
            }
        )
        chips.orientation = LinearLayout.HORIZONTAL
        chips.setPadding(0, context.dp(6), 0, 0)
        col.addView(chips)
        row.addView(
            col,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = context.dp(12)
                marginEnd = context.dp(6)
            }
        )
        row.addView(sw)
        addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
}
