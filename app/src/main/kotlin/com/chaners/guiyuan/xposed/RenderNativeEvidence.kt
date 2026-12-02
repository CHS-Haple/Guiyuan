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

    fun geometrySummary(view: View?): String {
        if (view == null) return "none"
        val location = IntArray(2)
        val hasLocation =
            SysUiPresentationRuntime.optionalNativeRead {
                view.getLocationOnScreen(location)
                true
            } == true
        return view.javaClass.simpleName +
            "(v=" + view.visibility +
            ",a=" + view.alpha +
            ",l=" + view.left +
            ",t=" + view.top +
            ",w=" + view.width +
            ",h=" + view.height +
            ",tx=" + view.translationX +
            ",ty=" + view.translationY +
            ",sx=" + (if (hasLocation) location[0] else "na") +
            ",sy=" + (if (hasLocation) location[1] else "na") +
            ",parent=" + (view.parent?.javaClass?.simpleName ?: "none") +
            ")"
    }
}
