package com.chaners.guiyuan.xposed

import android.graphics.Rect
import android.view.View

// Read-only render diagnostics. Sessions retain their own readiness and visual ownership.
internal object RenderNativeEvidence {
    fun anchorSummary(anchorRect: Rect, view: RenderView): String =
        "bounds=" + anchorRect.left + "," + anchorRect.top + "-" +
        anchorRect.right + "," + anchorRect.bottom +
        " logicalSize=" + anchorRect.width() + "x" + anchorRect.height() +
        " physicalSize=" + view.width + "x" + view.height +
        " topOverflowPx=" + view.currentLogicalViewportTopInsetPx()

    fun visualChainSummary(view: View?): String {
        if (view == null) return "none"
        var current: View? = view
        var effectiveAlpha = 1f
        var allVisible = true
        val chain = ArrayList<String>(6)
        var depth = 0
        while (current != null && depth < 8) {
            effectiveAlpha *= current.alpha
            allVisible = allVisible && current.visibility == View.VISIBLE
            chain +=
                current.javaClass.simpleName +
                    "(v=" + current.visibility +
                    ",a=" + current.alpha +
                    ",shown=" + current.isShown + ")"
            current = current.parent as? View
            depth += 1
        }
        return "effectiveAlpha=" + effectiveAlpha +
            ",allVisible=" + allVisible +
            ",leafShown=" + view.isShown +
            ",chain=" + chain.joinToString(">")
    }
}
