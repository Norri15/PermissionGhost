package com.dynperm.ghost.hook

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.dynperm.ghost.core.PermKind
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * 行为触发引擎：通过 Hook View.performClick / performLongClick 感知用户点击，
 * 提取被点击控件的文字（TextView 文本、contentDescription、资源名、两级子容器文本），
 * 与各权限的触发关键词匹配；命中后立即开启对应权限的临时授权窗口。
 *
 * 例如点击「附近商家」→ 命中定位关键词「附近」/「附近商家」→ 定位临时放行 10 秒。
 */
object TriggerHooks {
    fun install(classLoader: ClassLoader, runtime: HookRuntime) {
        val hook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val handled = param.result as? Boolean ?: return
                if (!handled) return
                val view = param.thisObject as? View ?: return
                handle(runtime, view)
            }
        }
        safeHook("View.performClick") {
            XposedHelpers.findAndHookMethod("android.view.View", classLoader, "performClick", hook)
        }
        safeHook("View.performLongClick") {
            XposedHelpers.findAndHookMethod("android.view.View", classLoader, "performLongClick", hook)
        }
        HookLog.i("trigger hooks installed")
    }

    private fun handle(runtime: HookRuntime, view: View) {
        runtime.refreshIfNeeded()
        val engine = runtime.engine
        if (!engine.isEnabled) return
        val text = try {
            collectText(view)
        } catch (_: Throwable) {
            return
        }
        if (text.isBlank()) return
        for (kind in PermKind.values()) {
            if (!engine.keywordHit(kind, text)) continue
            if (engine.arm(kind)) {
                HookLog.i(
                    "trigger hit kind=${kind.key} duration=${engine.ruleOf(kind)?.durationSec}s " +
                        "pkg=${runtime.packageName} text=\"${text.replace('\n', ' ').take(80)}\""
                )
            }
        }
    }

    /**
     * 汇总一个可点击控件可能携带的"文字信号"：
     * 1) 自身及两级子容器的 TextView 文本；
     * 2) contentDescription；
     * 3) 资源条目名（如 btn_nearby_merchant / iv_scan）；
     * 4) 若自身子树没有文字（例如无文字的 ImageView 图标），向上找 1~2 层父容器，收集同级控件的文字。
     */
    private fun collectText(view: View): String {
        val sb = StringBuilder()
        collectInto(sb, view, 0)
        if (sb.length < 2) {
            var parent = view.parent
            var up = 0
            while (parent is View && up < 2) {
                val parentView: View = parent
                if (parentView is ViewGroup) {
                    val count = parentView.childCount
                    for (i in 0 until count) {
                        val child = parentView.getChildAt(i)
                        if (child !== view) collectInto(sb, child, 1)
                    }
                }
                parent = parentView.parent
                up++
            }
        }
        val s = sb.toString()
        return if (s.length > 800) s.substring(0, 800) else s
    }

    private fun collectInto(sb: StringBuilder, v: View, depth: Int) {
        if (v.visibility != View.VISIBLE) return
        if (v is TextView) {
            val t = v.text
            if (!t.isNullOrEmpty()) sb.append(t).append(' ')
        }
        val cd = v.contentDescription
        if (!cd.isNullOrEmpty()) sb.append(cd).append(' ')
        if (v.id != View.NO_ID) {
            try {
                sb.append(v.resources.getResourceEntryName(v.id)).append(' ')
            } catch (_: Throwable) {
            }
        }
        if (v is ViewGroup && depth < 2) {
            val count = v.childCount
            for (i in 0 until count) {
                collectInto(sb, v.getChildAt(i), depth + 1)
            }
        }
    }

    private inline fun safeHook(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.i("hook $tag skipped: ${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
