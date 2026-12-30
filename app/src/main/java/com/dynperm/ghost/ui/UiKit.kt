package com.dynperm.ghost.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.dynperm.ghost.R
import com.dynperm.ghost.core.GuardMode
import com.dynperm.ghost.core.PermKind
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch

/* -------------------------------------------------------------------------
 * 基础尺寸 / 颜色 / 背景工具
 * ---------------------------------------------------------------------- */

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.clr(resId: Int): Int = ContextCompat.getColor(this, resId)

fun Context.roundDrawable(
    fill: Int,
    radiusDp: Float,
    strokeColor: Int? = null,
    strokeWidthDp: Float = 0f
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = dpf(radiusDp)
    setColor(fill)
    if (strokeColor != null && strokeWidthDp > 0f) {
        setStroke(dp(strokeWidthDp.toInt().coerceAtLeast(1)), strokeColor)
    }
}

fun Context.rippleForeground(color: Int = 0x22FFFFFF): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(color), null, null)

/* -------------------------------------------------------------------------
 * 文本 / 布局 / 卡片
 * ---------------------------------------------------------------------- */

fun Context.tv(
    text: String,
    sizeSp: Float,
    color: Int,
    bold: Boolean = false
): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    includeFontPadding = false
    if (bold) {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}

fun Context.vBox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
}

fun Context.hBox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.lp(
    w: Int,
    h: Int,
    weight: Float = 0f,
    l: Int = 0,
    t: Int = 0,
    r: Int = 0,
    b: Int = 0
): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight).apply {
    setMargins(dp(l), dp(t), dp(r), dp(b))
}

fun Context.card(
    pad: Int = 16,
    fill: Int = R.color.panel,
    stroke: Int = R.color.stroke,
    radius: Float = 20f,
    bottomMargin: Int = 12
): MaterialCardView = MaterialCardView(this).apply {
    this.radius = dpf(radius)
    setCardBackgroundColor(clr(fill))
    strokeColor = clr(stroke)
    strokeWidth = dp(1)
    cardElevation = 0f
    isClickable = false
    isFocusable = false
    setContentPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { setMargins(0, 0, 0, dp(bottomMargin)) }
    // MaterialCardView 继承自 FrameLayout：多个子 View 直接 addView 会层叠在同一位置，
    // 因此统一在卡片内部放一个纵向 LinearLayout 作为唯一子容器，内容都加到这个容器里。
    addView(vBox(), FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ))
}

/** 卡片内容容器：card() 内部创建的纵向 LinearLayout，后续内容统一 add 到这里 */
val MaterialCardView.col: LinearLayout
    get() = getChildAt(0) as LinearLayout

fun Context.iconBadge(iconRes: Int, tint: Int, bg: Int, sizeDp: Int = 38, iconDp: Int = 20): FrameLayout {
    val size = dp(sizeDp)
    val box = FrameLayout(this)
    box.layoutParams = LinearLayout.LayoutParams(size, size)
    box.background = roundDrawable(clr(bg), sizeDp / 2f)
    val iv = ImageView(this)
    iv.setImageResource(iconRes)
    iv.setColorFilter(clr(tint))
    box.addView(iv, FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
    return box
}

fun Context.divider(): android.view.View = android.view.View(this).apply {
    setBackgroundColor(clr(R.color.strokeSoft))
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
}

fun Context.btn(
    text: String,
    primary: Boolean = false,
    iconRes: Int? = null,
    onClick: () -> Unit
): MaterialButton = MaterialButton(this).apply {
    this.text = text
    textSize = 13f
    isAllCaps = false
    cornerRadius = dp(14)
    insetTop = 0
    insetBottom = 0
    minHeight = dp(42)
    minimumHeight = dp(42)
    setPadding(dp(12), dp(6), dp(12), dp(6))
    backgroundTintList = ColorStateList.valueOf(clr(if (primary) R.color.accent else R.color.panelHigh))
    setTextColor(clr(if (primary) R.color.accentInk else R.color.text))
    if (!primary) {
        strokeColor = ColorStateList.valueOf(clr(R.color.stroke))
        strokeWidth = dp(1)
    }
    if (iconRes != null) {
        setIconResource(iconRes)
        iconSize = dp(16)
        iconPadding = dp(6)
        iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        iconTint = ColorStateList.valueOf(clr(if (primary) R.color.accentInk else R.color.text))
    }
    setOnClickListener { onClick() }
}

fun Context.msw(checked: Boolean, onChange: ((Boolean) -> Unit)? = null): MaterialSwitch =
    MaterialSwitch(this).apply {
        isChecked = checked
        if (onChange != null) {
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
    }

/* -------------------------------------------------------------------------
 * 分段选择控件
 * ---------------------------------------------------------------------- */

class SegmentedControl(
    context: Context,
    options: List<Pair<String, String>>,
    initialKey: String,
    private val onSelected: (String) -> Unit
) : LinearLayout(context) {

    var selectedKey: String = initialKey
        private set

    private val items = LinkedHashMap<String, TextView>()
    private var activeFill: Int = context.clr(R.color.accent)
    private var activeText: Int = context.clr(R.color.accentInk)

    init {
        orientation = HORIZONTAL
        background = context.roundDrawable(context.clr(R.color.panelHigh), 14f, context.clr(R.color.stroke), 1f)
        setPadding(context.dp(3), context.dp(3), context.dp(3), context.dp(3))
        options.forEach { (key, label) ->
            val item = context.tv(label, 12.5f, context.clr(R.color.textDim), bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(context.dp(4), context.dp(9), context.dp(4), context.dp(9))
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                isClickable = true
                setOnClickListener { select(key, true) }
            }
            items[key] = item
            addView(item)
        }
        render()
    }

    fun setActiveColors(fill: Int, text: Int) {
        activeFill = fill
        activeText = text
        render()
    }

    fun select(key: String, notify: Boolean) {
        if (!items.containsKey(key) || key == selectedKey) return
        selectedKey = key
        render()
        if (notify) onSelected(key)
    }

    private fun render() {
        items.forEach { (key, tv) ->
            val active = key == selectedKey
            tv.background = if (active) context.roundDrawable(activeFill, 11f) else null
            tv.setTextColor(if (active) activeText else context.clr(R.color.textDim))
        }
    }
}

fun modeLabel(mode: GuardMode): String = when (mode) {
    GuardMode.ALLOW -> "放行"
    GuardMode.STEALTH -> "始终隐身"
    GuardMode.DYNAMIC -> "按需授予"
}

fun kindTitle(kind: PermKind): String = when (kind) {
    PermKind.LOCATION -> "定位权限"
    PermKind.CAMERA -> "相机权限"
    PermKind.MIC -> "麦克风权限"
}

fun kindIcon(kind: PermKind): Int = when (kind) {
    PermKind.LOCATION -> R.drawable.ic_location
    PermKind.CAMERA -> R.drawable.ic_camera
    PermKind.MIC -> R.drawable.ic_mic
}

fun kindTint(kind: PermKind): Int = when (kind) {
    PermKind.LOCATION -> R.color.cyan
    PermKind.CAMERA -> R.color.amber
    PermKind.MIC -> R.color.pink
}

fun kindTintDeep(kind: PermKind): Int = when (kind) {
    PermKind.LOCATION -> R.color.cyanDeep
    PermKind.CAMERA -> R.color.amberDeep
    PermKind.MIC -> R.color.pinkDeep
}

/* -------------------------------------------------------------------------
 * 触发关键词编辑器（Chip 流式布局 + 输入行）
 * ---------------------------------------------------------------------- */

class KeywordEditor(
    context: Context,
    initial: List<String>,
    private val hintText: String = "输入关键词，如：附近商家",
    private val onChange: (List<String>) -> Unit
) : LinearLayout(context) {

    private val kws = ArrayList<String>()
    private val chipGroup = ChipGroup(context)
    private val emptyHint = context.tv("（暂无关键词，不会触发临时授权）", 11.5f, context.clr(R.color.textFaint))
    private val input = EditText(context)

    init {
        orientation = VERTICAL
        kws.addAll(initial)

        chipGroup.isSingleLine = false
        chipGroup.chipSpacingHorizontal = context.dp(6)
        chipGroup.chipSpacingVertical = context.dp(5)
        addView(chipGroup, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(emptyHint, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(2)
        })

        val row = context.hBox()
        row.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(8)
        }
        input.hint = hintText
        input.setHintTextColor(context.clr(R.color.textFaint))
        input.setTextColor(context.clr(R.color.text))
        input.textSize = 13f
        input.isSingleLine = true
        input.imeOptions = EditorInfo.IME_ACTION_DONE
        input.inputType = InputType.TYPE_CLASS_TEXT
        input.background = context.roundDrawable(context.clr(R.color.panelSoft), 12f, context.clr(R.color.stroke), 1f)
        input.setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commit()
                true
            } else {
                false
            }
        }
        row.addView(input, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        val addBtn = context.btn("添加", primary = false) { commit() }
        addBtn.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(44)).apply {
            marginStart = context.dp(8)
        }
        row.addView(addBtn)
        addView(row)
        rebuild()
    }

    private fun commit() {
        val raw = input.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return
        val parts = raw.split(',', '，', '、', ';', '；').map { it.trim() }.filter { it.isNotEmpty() }
        var changed = false
        for (p in parts) {
            if (p.length > 24) continue
            if (kws.none { it.equals(p, ignoreCase = true) }) {
                kws.add(p)
                changed = true
            }
        }
        if (changed) {
            input.setText("")
            rebuild()
            onChange(kws.toList())
        }
    }

    private fun rebuild() {
        chipGroup.removeAllViews()
        emptyHint.visibility = if (kws.isEmpty()) VISIBLE else GONE
        for (kw in kws) {
            val chip = Chip(context).apply {
                text = kw
                setTextColor(context.clr(R.color.text))
                setChipBackgroundColor(ColorStateList.valueOf(context.clr(R.color.panelHigh)))
                setChipStrokeColor(ColorStateList.valueOf(context.clr(R.color.stroke)))
                setChipStrokeWidth(context.dpf(1f))
                setChipCornerRadius(context.dpf(15f))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setCloseIconVisible(true)
                closeIconTint = ColorStateList.valueOf(context.clr(R.color.textDim))
                isCheckable = false
                isClickable = false
                setOnCloseIconClickListener {
                    kws.remove(kw)
                    rebuild()
                    onChange(kws.toList())
                }
            }
            chipGroup.addView(chip)
        }
    }
}
