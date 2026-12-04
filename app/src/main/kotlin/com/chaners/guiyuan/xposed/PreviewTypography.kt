package com.chaners.guiyuan.xposed

import android.graphics.Typeface
import com.chaners.guiyuan.settings.FontSelection

/** One process-local preview result shared by Home, Sandbox and compact dock views. */
internal data class PreviewTypography(
    val mobile: NativeMobileFont?,
    val battery: NativeMobileFont?,
) {
    companion object {
        private data class Key(val selection: FontSelection, val configuration: Int, val face: Typeface)
        private var cached: Pair<Key, PreviewTypography>? = null

        @Synchronized
        fun resolve(selection: FontSelection, configuration: Int): PreviewTypography {
            val face = Typeface.DEFAULT
            val key = Key(selection, configuration, face)
            cached?.takeIf { it.first == key }?.let { return it.second }
            val result = PreviewTypography(
                mobile = NativeFontWeightProbe.mobile(face, NativeFontInputEvidence.mobileCoverage(""), selection),
                battery = NativeFontWeightProbe.battery(face, selection),
            )
            cached = key to result
            return result
        }
    }
}
