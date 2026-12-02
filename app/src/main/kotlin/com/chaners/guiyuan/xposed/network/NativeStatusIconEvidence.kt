package com.chaners.guiyuan.xposed.network

import android.graphics.drawable.Icon
import android.view.View
import android.view.ViewGroup
import com.chaners.guiyuan.xposed.PresentationStore
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import java.lang.reflect.Method

// Read-only status-icon evidence; accessor discovery and lifetime remain with the observer.
internal object NativeStatusIconEvidence {
    fun isNativeStatusIconVisible(view: View, accessor: Method?): Boolean {
        if (view.visibility != View.VISIBLE) {
            return false
        }
        accessor ?: return true
        return optionalNativeRead {
            accessor.invoke(view) as? Boolean
        } ?: true
    }

    fun resolveNativeIconResource(
        view: View,
        accessor: Method?,
    ): PresentationStore.NativeIconResource? {
        accessor ?: return null
        val icon =
            optionalNativeRead {
                accessor.invoke(view) as? Icon
            } ?: return null
        if (icon.type != Icon.TYPE_RESOURCE) {
            return null
        }
        val packageName =
            icon.resPackage
                .takeIf(String::isNotBlank)
                ?: view.context.packageName
        val resourceId = icon.resId
        if (resourceId == 0) {
            return null
        }
        return PresentationStore.NativeIconResource(
            packageName = packageName,
            resourceId = resourceId,
        )
    }

    private fun resolveStaticDrawableColor(view: View, accessor: Method?): Int? {
        accessor ?: return null
        if (!accessor.declaringClass.isInstance(view)) {
            return null
        }
        return optionalNativeRead {
            (accessor.invoke(view) as? Number)?.toInt()
        }?.takeIf { color -> (color ushr 24) != 0 }
    }

    fun resolveAppliedStatusIconTint(group: ViewGroup, staticColorAccessor: Method?): Int? {
        for (index in group.childCount - 1 downTo 0) {
            val child = group.getChildAt(index)
            if (!NativeStatusTintResolver.isTintAuthorityCandidate(child)) continue
            NativeStatusTintResolver.findAppliedTint(child)?.let { return it }
        }
        for (index in group.childCount - 1 downTo 0) {
            val child = group.getChildAt(index)
            if (!NativeStatusTintResolver.isTintAuthorityCandidate(child)) continue
            resolveStaticDrawableColor(child, staticColorAccessor)?.let { return it }
        }
        return null
    }
}
