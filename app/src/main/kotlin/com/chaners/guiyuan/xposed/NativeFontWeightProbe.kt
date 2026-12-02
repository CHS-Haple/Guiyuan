package com.chaners.guiyuan.xposed

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.text.PositionedGlyphs
import android.graphics.text.TextRunShaper
import com.chaners.guiyuan.settings.FontAxes
import com.chaners.guiyuan.settings.FontFamilyNames
import com.chaners.guiyuan.settings.FontWeightSupport
import com.chaners.guiyuan.settings.FontWeightMode
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.settings.FontFamilyChoice
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import com.chaners.guiyuan.settings.FontWeightAxis
import com.chaners.guiyuan.settings.NativeFontAxisPolicy
import java.io.File
import java.io.FileInputStream
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.roundToInt

// Only invoked at the existing native font report boundary, never during drawing.
internal object NativeFontWeightProbe {
    private const val MAX_FONT_BYTES = 64 * 1024 * 1024
    // Cover the sandbox's network labels and the actual live label, not unused alphabets.
    private const val MOBILE_GLYPHS = "2345GAEHLT+"

    // A file supplies only an axis hint; shaping still verifies the captured face.
    fun fileAxis(path: String?, mode: FontWeightMode): FontWeightAxis? {
        if (path == null || mode == FontWeightMode.TYPEFACE) return null
        val axis = SysUiPresentationRuntime.optionalNativeRead {
            val file = File(path)
            if (!file.isFile || file.length() !in 1L..MAX_FONT_BYTES.toLong()) null
            else FileInputStream(file).channel.use { channel ->
                FontAxes.weight(channel.map(FileChannel.MapMode.READ_ONLY, 0L, channel.size()))
            }
        }
        return FontWeightSupport.continuous(axis)?.axis
    }

    fun mobileCoverage(label: String): String? = when {
        label.length > 24 -> null
        label.all { it in MOBILE_GLYPHS || it == '-' || it == '_' } -> MOBILE_GLYPHS
        else -> (MOBILE_GLYPHS + label.filterNot { it == '-' || it == '_' }).toSortedSet().joinToString("")
    }

    fun mobile(
        native: Typeface?,
        coverage: String?,
        selection: FontSelection,
        hint: FontWeightAxis? = null,
    ): NativeMobileFont? = select(native, coverage, selection, hint)

    fun battery(
        native: Typeface?,
        selection: FontSelection,
        hint: FontWeightAxis? = null,
    ): NativeMobileFont? = select(native, "0123456789", selection, hint)

    private fun select(
        native: Typeface?,
        coverage: String?,
        selection: FontSelection,
        hint: FontWeightAxis?,
    ): NativeMobileFont? {
        val custom = selection.family.resolve()?.takeIf {
            coverage != null && SysUiPresentationRuntime.optionalNativeRead {
                val paint = Paint().apply { typeface = it }
                val glyphs = shape(coverage, paint)
                glyphs.glyphCount() > 0 && (0 until glyphs.glyphCount()).all { i -> glyphs.getGlyphId(i) != 0 }
            } == true
        }
        val face = custom ?: native ?: return null
        val family = if (custom != null) selection.family else FontFamilyChoice.SYSTEM
        // Forced matching skips general ranking. Only matching-family recovery is probed.
        val verified = coverage?.takeUnless { selection.mode == FontWeightMode.TYPEFACE }
            ?.let {
                SysUiPresentationRuntime.optionalNativeRead {
                    verifyWeightSupport(face, it, hint.takeIf { custom == null }, selection.mode)
                }
            }
        val useMatching = selection.mode == FontWeightMode.TYPEFACE ||
            verified?.method == NativeWeightMethod.TYPEFACE ||
            (selection.mode == FontWeightMode.AUTO && verified == null)
        val weight = if (useMatching) {
            NativeFontWeight(
                FontWeightSupport.Requested,
                NativeWeightMethod.TYPEFACE,
                coverage?.let { text ->
                    SysUiPresentationRuntime.optionalNativeRead { variableMatchingFace(face, text) }
                },
            )
        } else verified
        return NativeMobileFont(face, weight, family)
    }

    // Reuse the actual captured Font, rather than guessing a registered OEM family name.
    // A single source with a usable wght axis can be promoted to a variable matching family.
    private fun variableMatchingFace(face: Typeface, coverage: String): Typeface? {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = 32f
            color = Color.BLACK
        }
        val original = shape(coverage, paint)
        if (original.glyphCount() == 0) return null
        val font = original.getFont(0)
        if ((0 until original.glyphCount()).any {
                !sameFace(font, original.getFont(it)) || original.getGlyphId(it) == 0
            }
        ) return null
        val support = FontWeightSupport.continuous(commonAxis(original)) ?: return null
        // At least three distinct requests must be verified to improve a two-style match.
        if (support.range.last - support.range.first < 2) return null
        val method = NativeWeightMethod.TYPEFACE
        if (verifyContinuous(ProbeRun(paint, original, coverage), support, method) != null) return null
        val family = FontFamily.Builder(font).buildVariableFamily() ?: return null
        val slant = if (face.isItalic) FontStyle.FONT_SLANT_ITALIC else FontStyle.FONT_SLANT_UPRIGHT
        val matching = Typeface.CustomFallbackBuilder(family)
            .setStyle(FontStyle(face.weight.coerceIn(support.range), slant))
            .build()
        val candidate = Paint(paint).apply { typeface = matching }
        // Compare against the original glyph source and non-weight axes, not the rebuilt family itself.
        return matching.takeIf {
            verifyContinuous(ProbeRun(candidate, original, coverage), support, method) != null
        }
    }

    private data class ProbeRun(
        val paint: Paint,
        val original: PositionedGlyphs,
        val coverage: String,
    )

    private data class Candidate(
        val paint: Paint,
        val effectiveWeights: Set<Float>,
        val nativeBold: Boolean = false,
    )

    private fun verifyWeightSupport(
        face: Typeface,
        coverage: String,
        hint: FontWeightAxis?,
        mode: FontWeightMode,
    ): NativeFontWeight? {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = 32f
            color = Color.BLACK
        }
        val original = shape(coverage, paint)
        if (original.glyphCount() == 0) return null
        val run = ProbeRun(paint, original, coverage)
        val detected = SysUiPresentationRuntime.optionalNativeRead { commonAxis(original) }
        val axis = FontWeightSupport.continuous(detected ?: hint)
        val methods = NativeWeightMethod.candidates(mode)
        if (axis != null) {
            for (method in methods) {
                val verified = SysUiPresentationRuntime.optionalNativeRead {
                    verifyContinuous(run, axis, method)
                }
                if (verified != null) return verified
            }
        }
        // A missing or unusable variable axis does not establish that the family has one weight.
        // Prefer the greatest verified number of distinct choices, with platform order as tie-break.
        var best: NativeFontWeight? = null
        for (method in methods) {
            val verified = SysUiPresentationRuntime.optionalNativeRead {
                verifyDiscrete(run, axis?.range, method)
            } ?: continue
            val weights = (verified.support as FontWeightSupport.Discrete).weights
            val previous = (best?.support as? FontWeightSupport.Discrete)?.weights.orEmpty()
            if (weights.size > previous.size) best = verified
        }
        return best
    }

    private fun verifyContinuous(
        run: ProbeRun,
        support: FontWeightSupport.Continuous,
        method: NativeWeightMethod,
    ): NativeFontWeight? {
        val low = support.range.first
        val high = support.range.last
        val weights = listOf(low, low + (high - low) / 2, high).distinct()
        val candidates = ArrayList<Paint>(weights.size)
        for (weight in weights) {
            val candidate = Paint(run.paint)
            if (!method.apply(candidate, weight) || !matches(run.original, shape(run.coverage, candidate), weight)) return null
            candidates.add(candidate)
        }
        return if (distinctInk(candidates, run.coverage)) NativeFontWeight(support, method) else null
    }

    private fun verifyDiscrete(
        run: ProbeRun,
        range: IntRange?,
        method: NativeWeightMethod,
    ): NativeFontWeight? {
        val face = run.paint.typeface ?: return null
        val limits = if (method == NativeWeightMethod.TYPEFACE) 1..1000 else range ?: 1..1000
        val requests = ((100..1000 step 100).filter { it in limits } +
            listOf(limits.first, limits.last, face.weight.coerceIn(limits))).distinct().sorted()
        val families = mutableMapOf<Pair<Int, Int>, Set<String>>()
        val candidates = linkedMapOf<Int, Candidate>()
        fun collect(weights: Iterable<Int>) {
            for (weight in weights) {
                val candidate = SysUiPresentationRuntime.optionalNativeRead {
                    matchCandidate(run, method, weight, families)
                } ?: continue
                candidates[weight] = candidate
            }
        }
        collect(requests)
        if (method == NativeWeightMethod.TYPEFACE) {
            // Use the actual sibling weights as selectable values rather than duplicate requests.
            val actual = candidates.values.asSequence()
                .flatMap { it.effectiveWeights.asSequence() }
                .map(Float::roundToInt)
                .distinct().filter { it in limits && it !in candidates }.take(20).toList()
            collect(actual)
        }
        val verified = candidates.toSortedMap().filter { (weight, candidate) ->
            !candidate.nativeBold && candidate.effectiveWeights.any { abs(it - weight) <= 0.5f }
        }.mapValues { it.value.paint }
        val weights = distinctWeights(verified, run.coverage)
        val support = FontWeightSupport.discrete(weights)
            ?: nativeBoldChoices(weights, verified, candidates, run.coverage)
            ?: return null
        return NativeFontWeight(support, method)
    }

    // When no real pair exists, retain only distinct native-bold renderings.
    // Repeated matching requests producing the same ink are one choice.
    private fun nativeBoldChoices(
        weights: List<Int>,
        verified: Map<Int, Paint>,
        candidates: Map<Int, Candidate>,
        coverage: String,
    ): FontWeightSupport.Discrete? {
        val normal = weights.singleOrNull() ?: return null
        val heavier = candidates.toSortedMap().filter { (weight, candidate) ->
            weight > normal && candidate.nativeBold
        }.mapValues { it.value.paint }
        if (heavier.isEmpty()) return null
        val distinct = distinctWeights(mapOf(normal to verified.getValue(normal)) + heavier, coverage)
        return FontWeightSupport.discrete(distinct)
    }

    private fun matchCandidate(
        run: ProbeRun,
        method: NativeWeightMethod,
        weight: Int,
        families: MutableMap<Pair<Int, Int>, Set<String>>,
    ): Candidate? {
        val candidate = Paint(run.paint)
        if (!method.apply(candidate, weight)) return null
        val glyphs = shape(run.coverage, candidate)
        if (method != NativeWeightMethod.TYPEFACE) {
            return if (matches(run.original, glyphs, weight)) Candidate(candidate, setOf(weight.toFloat())) else null
        }
        if (!validRun(run.original, glyphs)) return null
        val effectiveWeights = mutableSetOf<Float>()
        var nativeBold = false
        for (i in 0 until glyphs.glyphCount()) {
            val before = run.original.getFont(i)
            val after = glyphs.getFont(i)
            val same = sameFace(before, after)
            val bold = glyphs.getFakeBold(i)
            if (!preservesStyle(run.original, glyphs, i, allowNativeBold = same)) return null
            if (same) {
                if (run.original.getGlyphId(i) != glyphs.getGlyphId(i)) return null
            } else if (bold || familyNames(before, families).intersect(familyNames(after, families)).isEmpty()) {
                return null
            }
            nativeBold = nativeBold || bold
            val effective = effectiveWeight(glyphs, i)
            if (effective.isFinite()) effectiveWeights.add(effective)
        }
        return Candidate(candidate, effectiveWeights, nativeBold)
    }

    private fun familyNames(font: Font, cache: MutableMap<Pair<Int, Int>, Set<String>>): Set<String> =
        cache.getOrPut(font.sourceIdentifier to font.ttcIndex) {
            val buffer = font.buffer.duplicate()
            if (buffer.remaining() in 1..MAX_FONT_BYTES) FontFamilyNames.read(buffer, font.ttcIndex) else emptySet()
        }

    private fun sameFace(before: Font, after: Font): Boolean =
        before.sourceIdentifier == after.sourceIdentifier && before.ttcIndex == after.ttcIndex

    private fun validRun(original: PositionedGlyphs, candidate: PositionedGlyphs): Boolean =
        original.glyphCount() == candidate.glyphCount() &&
            candidate.advance.isFinite() && candidate.advance > 0f &&
            (0 until candidate.glyphCount()).all { original.getGlyphId(it) != 0 && candidate.getGlyphId(it) != 0 }

    private fun preservesStyle(
        original: PositionedGlyphs,
        candidate: PositionedGlyphs,
        i: Int,
        allowNativeBold: Boolean = false,
    ): Boolean =
        (allowNativeBold || !candidate.getFakeBold(i) || original.getFakeBold(i)) &&
            original.getFakeItalic(i) == candidate.getFakeItalic(i) &&
            effectiveItalic(original, i) == effectiveItalic(candidate, i) &&
            nonWeightAxes(original.getFont(i).axes) == nonWeightAxes(candidate.getFont(i).axes)

    private fun effectiveItalic(glyphs: PositionedGlyphs, index: Int): Float {
        val override = glyphs.getItalicOverride(index)
        val font = glyphs.getFont(index)
        return if (override != PositionedGlyphs.NO_OVERRIDE) override
        else font.axes?.firstOrNull { it.tag == "ital" }?.styleValue ?: font.style.slant.toFloat()
    }

    private fun effectiveWeight(glyphs: PositionedGlyphs, index: Int): Float {
        val override = glyphs.getWeightOverride(index)
        if (override != PositionedGlyphs.NO_OVERRIDE) return override
        val font = glyphs.getFont(index)
        return font.axes?.firstOrNull { it.tag == "wght" }?.styleValue ?: font.style.weight.toFloat()
    }

    private fun shape(text: String, paint: Paint): PositionedGlyphs =
        TextRunShaper.shapeTextRun(text, 0, text.length, 0, text.length, 0f, 0f, false, paint)

    // Every tested glyph must have the same usable raw range; do not borrow a fallback face's axis.
    private fun commonAxis(glyphs: PositionedGlyphs): FontWeightAxis? {
        if (glyphs.glyphCount() == 0) return null
        val axes = mutableMapOf<Pair<Int, Int>, FontWeightAxis>()
        for (index in 0 until glyphs.glyphCount()) {
            if (glyphs.getGlyphId(index) == 0) return null
            val font = glyphs.getFont(index)
            val key = font.sourceIdentifier to font.ttcIndex
            if (key in axes) continue
            val buffer = font.buffer.duplicate()
            if (buffer.remaining() !in 1..MAX_FONT_BYTES) return null
            val axis = NativeFontAxisPolicy.checked(FontAxes.weight(buffer, font.ttcIndex)) ?: return null
            axes[key] = axis
        }
        val low = axes.values.maxOfOrNull { it.min } ?: return null
        val high = axes.values.minOfOrNull { it.max } ?: return null
        if (low >= high) return null
        val default = axes.values.first().default.coerceIn(low, high)
        return FontWeightAxis(low, default, high)
    }

    private fun matches(original: PositionedGlyphs, candidate: PositionedGlyphs, weight: Int): Boolean {
        if (!validRun(original, candidate)) return false
        for (index in 0 until candidate.glyphCount()) {
            if (!sameFace(original.getFont(index), candidate.getFont(index)) ||
                original.getGlyphId(index) != candidate.getGlyphId(index) ||
                !preservesStyle(original, candidate, index)
            ) return false
            val font = candidate.getFont(index)
            val override = candidate.getWeightOverride(index)
            val effective = if (override != PositionedGlyphs.NO_OVERRIDE) override
            else font.axes?.firstOrNull { it.tag == "wght" }?.styleValue ?: return false
            if (!effective.isFinite() || abs(effective - weight) > 0.5f) return false
        }
        return true
    }

    private fun nonWeightAxes(axes: Array<android.graphics.fonts.FontVariationAxis>?): Map<String, Float> =
        axes.orEmpty().filter { it.tag != "wght" && it.tag != "ital" }.associate { it.tag to it.styleValue }

    // Sample actual pixels; duplicate nominal matches must never appear as separate steps.
    private fun distinctInk(paints: List<Paint>, text: String): Boolean =
        distinctWeights(paints.withIndex().associate { it.index to it.value }, text).size == paints.size

    private fun distinctWeights(paints: Map<Int, Paint>, text: String): List<Int> {
        if (paints.isEmpty()) return emptyList()
        val bounds = Rect()
        val envelope = Rect()
        for (paint in paints.values) {
            paint.getTextBounds(text, 0, text.length, bounds)
            if (!bounds.isEmpty) envelope.union(bounds)
        }
        val width = envelope.width() + 16
        val height = envelope.height() + 16
        if (envelope.isEmpty || width !in 16..2048 || height !in 16..256) return emptyList()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val pixels = IntArray(width * height)
            val samples = linkedMapOf<Int, ByteArray>()
            for ((weight, paint) in paints) {
                bitmap.eraseColor(Color.TRANSPARENT)
                canvas.drawText(text, 8f - envelope.left, 8f - envelope.top, paint)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                // All probes use the same ink color; exact alpha comparison is sufficient.
                val ink = ByteArray(pixels.size) { (pixels[it] ushr 24).toByte() }
                if (ink.any { it != 0.toByte() } && samples.values.none { it.contentEquals(ink) }) {
                    samples[weight] = ink
                }
            }
            return samples.keys.toList()
        } finally {
            bitmap.recycle()
        }
    }
}
