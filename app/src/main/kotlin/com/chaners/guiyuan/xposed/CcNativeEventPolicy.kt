package com.chaners.guiyuan.xposed

/** Pure native CC event meaning; no hooks, receipts, or session state are stored here. */
internal object CcNativeEventPolicy {
    // Preserve the raw native expansion fraction, rejecting only nonfinite input.
    fun nativeFraction(value: Float?): Float? =
        value?.takeIf { it.isFinite() }

    // Only native invisibility permits the Home carrier's presentation.
    fun allowsHome(visible: Boolean?): Boolean =
        visible == false

    // The matching live battery container takes precedence over scene heuristics.
    fun classifySourceScene(
        homeIdentityMatches: Boolean,
        structuralScene: SourceScene,
    ): SourceScene =
        if (homeIdentityMatches) {
            SourceScene.HOME
        } else {
            structuralScene
        }

    fun shouldReport(
            visibleChanged: Boolean,
            sourceSceneChanged: Boolean,
            batteryIslandChanged: Boolean,
        ): Boolean =
            visibleChanged ||
                sourceSceneChanged ||
                batteryIslandChanged
}
