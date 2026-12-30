package com.dynperm.ghost.ui

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.dynperm.ghost.R
import com.dynperm.ghost.core.GlobalConfig
import com.dynperm.ghost.core.PermKind
import com.dynperm.ghost.data.ConfigManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private lateinit var durationValue: TextView
    private lateinit var latInput: EditText
    private lateinit var lngInput: EditText
    private lateinit var coordError: TextView
    private lateinit var coordPreview: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        bar.addView(tv("全局参数", 18f, clr(R.color.text), bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 2))
        root.addView(bar)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = vBox().apply { setPadding(dp(16), dp(6), dp(16), dp(28)) }
        scroll.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        buildDurationCard(content)
        buildCoordCard(content)
        buildKeywordCards(content)
        buildDangerCard(content)
    }

    // ------------------------------------------------------------ 默认时长

    private fun buildDurationCard(parent: LinearLayout) {
        val card = card(pad = 16, radius = 20f)
        val head = hBox()
        head.addView(tv("默认临时放行时长", 15f, clr(R.color.text), bold = true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        durationValue = tv("", 15f, clr(R.color.accent), bold = true)
        head.addView(durationValue)
        card.col.addView(head)
        card.col.addView(
            tv("仅作用于此后新启用的应用；已配置应用保留各自时长，可在应用规则页单独调整。", 11.5f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 5)
                setLineSpacing(0f, 1.2f)
            }
        )
        val slider = Slider(this).apply {
            valueFrom = 3f
            valueTo = 120f
            stepSize = 1f
            value = ConfigManager.global.defaultDurationSec.coerceIn(3, 120).toFloat()
            addOnChangeListener { _, value, fromUser ->
                if (fromUser) {
                    ConfigManager.setGlobal(ConfigManager.global.copy(defaultDurationSec = value.toInt()))
                    updateDurationLabel()
                }
            }
        }
        card.col.addView(slider, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 6))
        parent.addView(card)
        updateDurationLabel()
    }

    private fun updateDurationLabel() {
        durationValue.text = "${ConfigManager.global.defaultDurationSec} 秒"
    }

    // ------------------------------------------------------------ 假位置坐标

    private fun buildCoordCard(parent: LinearLayout) {
        val card = card(pad = 16, radius = 20f)
        card.col.addView(tv("假位置坐标", 15f, clr(R.color.text), bold = true))
        card.col.addView(
            tv("用于定位的「假位置」与「智能」模式。默认 39.9042, 116.4074（北京）。", 11.5f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 5)
            }
        )

        val row = hBox().apply { layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 12) }
        val latCol = vBox().apply { layoutParams = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, r = 6) }
        latCol.addView(tv("纬度（-90 ~ 90）", 11f, clr(R.color.textFaint)))
        latInput = coordInput()
        latCol.addView(latInput, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(44), t = 5))
        row.addView(latCol)

        val lngCol = vBox().apply { layoutParams = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 6) }
        lngCol.addView(tv("经度（-180 ~ 180）", 11f, clr(R.color.textFaint)))
        lngInput = coordInput()
        lngCol.addView(lngInput, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(44), t = 5))
        row.addView(lngCol)
        card.col.addView(row)

        coordError = tv("", 11.5f, clr(R.color.red)).apply { visibility = View.GONE }
        card.col.addView(coordError, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 6))

        coordPreview = tv("", 11.5f, clr(R.color.cyan))
        card.col.addView(coordPreview, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 8))

        latInput.setText(String.format(Locale.US, "%.6f", ConfigManager.global.fakeLat))
        lngInput.setText(String.format(Locale.US, "%.6f", ConfigManager.global.fakeLng))
        updateCoordPreview()

        val apply = btn("应用坐标", primary = true) { applyCoords() }
        apply.layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(44), t = 12)
        card.col.addView(apply)
        parent.addView(card)
    }

    private fun coordInput(): EditText = EditText(this).apply {
        setTextColor(clr(R.color.text))
        setHintTextColor(clr(R.color.textFaint))
        textSize = 14f
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        background = roundDrawable(clr(R.color.panelSoft), 12f, clr(R.color.stroke), 1f)
        setPadding(dp(12), 0, dp(12), 0)
    }

    private fun updateCoordPreview() {
        val g = ConfigManager.global
        coordPreview.text = String.format(Locale.US, "当前假位置：%.6f, %.6f", g.fakeLat, g.fakeLng)
    }

    private fun applyCoords() {
        val lat = latInput.text?.toString()?.trim()?.toDoubleOrNull()
        val lng = lngInput.text?.toString()?.trim()?.toDoubleOrNull()
        if (lat == null || lat < -90.0 || lat > 90.0) {
            coordError.text = "纬度需为 -90 ~ 90 之间的数字"
            coordError.visibility = View.VISIBLE
            return
        }
        if (lng == null || lng < -180.0 || lng > 180.0) {
            coordError.text = "经度需为 -180 ~ 180 之间的数字"
            coordError.visibility = View.VISIBLE
            return
        }
        coordError.visibility = View.GONE
        ConfigManager.setGlobal(ConfigManager.global.copy(fakeLat = lat, fakeLng = lng))
        updateCoordPreview()
        hideKeyboard()
        Toast.makeText(this, "假位置坐标已保存", Toast.LENGTH_SHORT).show()
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(currentFocus?.windowToken, 0)
            currentFocus?.clearFocus()
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------ 默认触发关键词

    private fun buildKeywordCards(parent: LinearLayout) {
        val card = card(pad = 16, radius = 20f)
        card.col.addView(tv("默认触发关键词", 15f, clr(R.color.text), bold = true))
        card.col.addView(
            tv("新启用应用时会复制到应用规则中；之后可在各自的应用规则页单独增删。", 11.5f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 5)
            }
        )
        for (kind in PermKind.values()) {
            val head = hBox().apply { layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 14) }
            head.addView(iconBadge(kindIcon(kind), kindTint(kind), kindTintDeep(kind), 28, 15))
            head.addView(
                tv(kindTitle(kind), 13.5f, clr(R.color.text), bold = true),
                lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f, l = 8)
            )
            card.col.addView(head)

            val initial = when (kind) {
                PermKind.LOCATION -> ConfigManager.global.defaultLocationKeywords
                PermKind.CAMERA -> ConfigManager.global.defaultCameraKeywords
                PermKind.MIC -> ConfigManager.global.defaultMicKeywords
            }
            val editor = KeywordEditor(this, initial, hintText = "添加默认关键词") { list ->
                val g: GlobalConfig = ConfigManager.global
                val next = when (kind) {
                    PermKind.LOCATION -> g.copy(defaultLocationKeywords = list)
                    PermKind.CAMERA -> g.copy(defaultCameraKeywords = list)
                    PermKind.MIC -> g.copy(defaultMicKeywords = list)
                }
                ConfigManager.setGlobal(next)
            }
            card.col.addView(
                editor,
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 8)
            )
        }
        parent.addView(card)
    }

    // ------------------------------------------------------------ 危险操作

    private fun buildDangerCard(parent: LinearLayout) {
        val card = card(pad = 16, radius = 20f, fill = R.color.panel, stroke = R.color.strokeSoft)
        card.col.addView(tv("重置", 15f, clr(R.color.text), bold = true))
        card.col.addView(
            tv("清空所有应用的单独规则（包括启用状态、关键词与时长）。全局参数与触发关键词保留。", 11.5f, clr(R.color.textDim)).apply {
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, t = 5)
                setLineSpacing(0f, 1.2f)
            }
        )
        val clearBtn = btn("清空所有应用规则", primary = false) { confirmClear() }
        clearBtn.setTextColor(clr(R.color.red))
        clearBtn.strokeColor = android.content.res.ColorStateList.valueOf(clr(R.color.redDeep))
        clearBtn.layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(44), t = 12)
        card.col.addView(clearBtn)
        parent.addView(card)
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this, R.style.Theme_PermissionGhost_Dialog)
            .setTitle("清空所有应用规则？")
            .setMessage("所有应用将回到「未启用、全部放行」状态，此操作不可撤销。")
            .setNegativeButton("取消", null)
            .setPositiveButton("清空") { _, _ ->
                ConfigManager.clearApps()
                Toast.makeText(this, "已清空所有应用规则", Toast.LENGTH_SHORT).show()
            }
            .show()
    }
}
