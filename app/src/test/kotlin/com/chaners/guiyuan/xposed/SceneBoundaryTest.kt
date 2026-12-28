package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.settings.FeatureCfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneBoundaryTest {
    @Test
    fun fullAodTargetDoesNotOverrideUnknownOriginOrDualEnabledFamily() {
        assertEquals(
            ScenePolicy.KeyguardAodProjection.AOD,
            ScenePolicy.resolveKeyguardAodProjection(
                ScenePolicy.KeyguardAodProjectionInputs(
                    feature = ScenePolicy.AodFeatureFlags(
                        featureEnabled = true,
                        keyguardEnabled = false,
                        aodEnabled = true,
                        toAod = false,
                        isAodAnimate = true,
                    ),
                    scene = ScenePolicy.AodSceneEvidence(
                        steadySourceScene = SourceScene.KEYGUARD,
                        lastStableFamilyScene =
                            ScenePolicy.StableKeyguardAodScene.UNKNOWN,
                        homePresentationOwned = true,
                    ),
                    signal = ScenePolicy.AodNativeSignalEvidence(
                        keyguardStatusIconsAlpha = 1f,
                        nativeToLockScreenTarget = true,
                    ),
                    boundary = ScenePolicy.AodNativeBoundaryEvidence(
                        fullAodTargetSourceReady = true,
                        fullAodVisualBoundary = true,
                    ),

                ),
            ),
        )
        assertEquals(
            ScenePolicy.KeyguardAodProjection.AOD,
            ScenePolicy.resolveKeyguardAodProjection(
                ScenePolicy.KeyguardAodProjectionInputs(
                    feature = ScenePolicy.AodFeatureFlags(
                        featureEnabled = true,
                        keyguardEnabled = true,
                        aodEnabled = true,
                        toAod = false,
                        isAodAnimate = true,
                    ),
                    scene = ScenePolicy.AodSceneEvidence(
                        steadySourceScene = SourceScene.KEYGUARD,
                        lastStableFamilyScene =
                            ScenePolicy.StableKeyguardAodScene.KEYGUARD,
                    ),
                    signal = ScenePolicy.AodNativeSignalEvidence(
                        nativeToLockScreenTarget = true,
                    ),
                    boundary = ScenePolicy.AodNativeBoundaryEvidence(
                        fullAodTargetSourceReady = true,
                        fullAodVisualBoundary = true,
                    ),

                ),
            ),
        )
    }

    @Test
    fun latchedHomeOriginSurvivesMutableSceneAndOwnershipChanges() {
        assertEquals(
            ScenePolicy.KeyguardAodProjection.AOD,
            ScenePolicy.resolveKeyguardAodProjection(
                ScenePolicy.KeyguardAodProjectionInputs(
                    feature = ScenePolicy.AodFeatureFlags(
                        featureEnabled = true,
                        keyguardEnabled = false,
                        aodEnabled = true,
                        toAod = false,
                        isAodAnimate = false,
                    ),
                    scene = ScenePolicy.AodSceneEvidence(
                        steadySourceScene = SourceScene.KEYGUARD,
                        lastStableFamilyScene =
                            ScenePolicy.StableKeyguardAodScene.UNKNOWN,
                        homePresentationOwned = false,
                    ),
                    signal = ScenePolicy.AodNativeSignalEvidence(
                        nativeToLockScreenTarget = false,
                    ),
                    home = ScenePolicy.AodHomeEvidence(
                        homeAodTransitionOrigin = true,
                    ),
                ),
            ),
        )
        assertEquals(
            ScenePolicy.KeyguardAodProjection.NATIVE,
            ScenePolicy.resolveKeyguardAodProjection(
                ScenePolicy.KeyguardAodProjectionInputs(
                    feature = ScenePolicy.AodFeatureFlags(
                        featureEnabled = true,
                        keyguardEnabled = true,
                        aodEnabled = false,
                        toAod = false,
                        isAodAnimate = true,
                    ),
                    scene = ScenePolicy.AodSceneEvidence(
                        steadySourceScene = SourceScene.KEYGUARD,
                        lastStableFamilyScene =
                            ScenePolicy.StableKeyguardAodScene.UNKNOWN,
                        homePresentationOwned = false,
                    ),
                    signal = ScenePolicy.AodNativeSignalEvidence(
                        nativeToLockScreenTarget = false,
                    ),
                    home = ScenePolicy.AodHomeEvidence(
                        homeAodTransitionOrigin = true,
                    ),
                ),
            ),
        )
    }

    @Test
    fun incomingKeyguardBoundaryRequiresEnabledKeyguardAndNoFallback() {
        assertTrue(
            ScenePolicy.shouldHandoffKeyguardVisuals(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                lastStableFamilyScene =
                    ScenePolicy.StableKeyguardAodScene.AOD,
                nativeToLockScreenTarget = true,
            ),
        )
        assertFalse(
            ScenePolicy.shouldHandoffKeyguardVisuals(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                lastStableFamilyScene =
                    ScenePolicy.StableKeyguardAodScene.AOD,
                nativeToLockScreenTarget = true,
                homeNativeAodFallbackActive = true,
            ),
        )
    }

    @Test
    fun incomingKeyguardBoundaryRejectsOtherScenesAndTargets() {
        assertFalse(
            ScenePolicy.shouldHandoffKeyguardVisuals(
                settings = FeatureCfg(enabled = true, keyguard = false, aod = true),
                lastStableFamilyScene =
                    ScenePolicy.StableKeyguardAodScene.AOD,
                nativeToLockScreenTarget = true,
            ),
        )
        assertFalse(
            ScenePolicy.shouldHandoffKeyguardVisuals(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = true),
                lastStableFamilyScene =
                    ScenePolicy.StableKeyguardAodScene.AOD,
                nativeToLockScreenTarget = true,
            ),
        )
        assertFalse(
            ScenePolicy.shouldHandoffKeyguardVisuals(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                lastStableFamilyScene =
                    ScenePolicy.StableKeyguardAodScene.KEYGUARD,
                nativeToLockScreenTarget = true,
            ),
        )
        assertFalse(
            ScenePolicy.shouldHandoffKeyguardVisuals(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                lastStableFamilyScene =
                    ScenePolicy.StableKeyguardAodScene.AOD,
                nativeToLockScreenTarget = false,
            ),
        )
    }

    @Test
    fun armedKeyguardVisualHandoffCanPrecedeAodAnimateStateChange() {
        assertEquals(
            ScenePolicy.KeyguardAodProjection.KEYGUARD,
            ScenePolicy.resolveKeyguardAodProjection(
                ScenePolicy.KeyguardAodProjectionInputs(
                    feature = ScenePolicy.AodFeatureFlags(
                        featureEnabled = true,
                        keyguardEnabled = true,
                        aodEnabled = false,
                        toAod = true,
                        isAodAnimate = false,
                    ),
                    scene = ScenePolicy.AodSceneEvidence(
                        steadySourceScene = SourceScene.KEYGUARD,
                        lastStableFamilyScene =
                            ScenePolicy.StableKeyguardAodScene.AOD,
                    ),
                    signal = ScenePolicy.AodNativeSignalEvidence(
                        nativeToLockScreenTarget = true,
                    ),
                    boundary = ScenePolicy.AodNativeBoundaryEvidence(
                        fullAodTargetSourceReady = true,
                        fullAodVisualBoundary = true,
                    ),

                ),
            ),
        )
        assertEquals(
            ScenePolicy.KeyguardAodProjection.NATIVE,
            ScenePolicy.resolveKeyguardAodProjection(
                ScenePolicy.KeyguardAodProjectionInputs(
                    feature = ScenePolicy.AodFeatureFlags(
                        featureEnabled = true,
                        keyguardEnabled = true,
                        aodEnabled = false,
                        toAod = true,
                        isAodAnimate = false,
                    ),
                    scene = ScenePolicy.AodSceneEvidence(
                        steadySourceScene = SourceScene.KEYGUARD,
                        lastStableFamilyScene =
                            ScenePolicy.StableKeyguardAodScene.AOD,
                    ),
                    signal = ScenePolicy.AodNativeSignalEvidence(
                        nativeToLockScreenTarget = true,
                    ),
                    boundary = ScenePolicy.AodNativeBoundaryEvidence(
                        fullAodTargetSourceReady = true,
                        fullAodVisualBoundary = false,
                    ),

                ),
            ),
        )
    }

    @Test
    fun keyguardBoundaryLayoutPrecommitRequiresHiddenNativeStatusIcons() {
        val eligible = ScenePolicy.shouldHandoffKeyguardVisuals(
            settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
            lastStableFamilyScene = ScenePolicy.StableKeyguardAodScene.AOD,
            nativeToLockScreenTarget = true,
        )
        val homeFallback = ScenePolicy.shouldHandoffKeyguardVisuals(
            settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
            lastStableFamilyScene = ScenePolicy.StableKeyguardAodScene.AOD,
            nativeToLockScreenTarget = true,
            homeNativeAodFallbackActive = true,
        )
        assertTrue(
            ScenePolicy.shouldPrecommitKeyguardLayout(
                visualHandoffEligible = eligible,
                statusIconsPresentationAlpha = 0f,
            ),
        )
        assertFalse(
            ScenePolicy.shouldPrecommitKeyguardLayout(
                visualHandoffEligible = homeFallback,
                statusIconsPresentationAlpha = 0f,
            ),
        )
        assertFalse(
            ScenePolicy.shouldPrecommitKeyguardLayout(
                visualHandoffEligible = eligible,
                statusIconsPresentationAlpha = 1f,
            ),
        )
        assertFalse(
            ScenePolicy.shouldPrecommitKeyguardLayout(
                visualHandoffEligible = eligible,
                statusIconsPresentationAlpha = null,
            ),
        )
    }

}

class SceneHomeAodFallbackTest {
    @Test
    fun disabledAodHomeFallbackRequiresHomeOriginAndOwnership() {
        assertTrue(
            SceneAodBoundaryPolicy.shouldArmHomeNativeAodFallback(
                featureEnabled = true,
                keyguardEnabled = true,
                aodEnabled = false,
                homePresentationOwned = true,
                homeOriginConfirmed = true,
            ),
        )
        assertFalse(
            SceneAodBoundaryPolicy.shouldArmHomeNativeAodFallback(
                featureEnabled = true,
                keyguardEnabled = true,
                aodEnabled = false,
                homePresentationOwned = true,
                homeOriginConfirmed = false,
            ),
        )
        assertFalse(
            SceneAodBoundaryPolicy.shouldArmHomeNativeAodFallback(
                featureEnabled = true,
                keyguardEnabled = true,
                aodEnabled = false,
                homePresentationOwned = false,
                homeOriginConfirmed = true,
            ),
        )
        assertFalse(
            SceneAodBoundaryPolicy.shouldArmHomeNativeAodFallback(
                featureEnabled = true,
                keyguardEnabled = true,
                aodEnabled = true,
                homePresentationOwned = true,
                homeOriginConfirmed = true,
            ),
        )
    }

    @Test
    fun disabledAodHomeFallbackConsumesOnNativeAnimationNotKeyguard() {
        assertTrue(
            ScenePolicy.shouldConsumeHomeNativeAodFallback(
                candidateActive = true,
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                toAod = true,
                isAodAnimate = true,
            ),
        )
        assertFalse(
            ScenePolicy.shouldConsumeHomeNativeAodFallback(
                candidateActive = true,
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                toAod = false,
                isAodAnimate = true,
            ),
        )
        assertFalse(
            ScenePolicy.shouldConsumeHomeNativeAodFallback(
                candidateActive = false,
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                toAod = true,
                isAodAnimate = true,
            ),
        )
    }

    @Test
    fun disabledAodDirectTargetReleasesOnlyArmedHomeFallback() {
        assertTrue(
            ScenePolicy.shouldReleaseHomeKeyguardForNativeAod(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                homeNativeAodFallbackCandidate = true,
                homeOwnedAtFullAodStart = true,
                nativeToLockScreenTarget = false,
            ),
        )
        assertFalse(
            ScenePolicy.shouldReleaseHomeKeyguardForNativeAod(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                homeNativeAodFallbackCandidate = true,
                homeOwnedAtFullAodStart = true,
                nativeToLockScreenTarget = true,
            ),
        )
        assertFalse(
            ScenePolicy.shouldReleaseHomeKeyguardForNativeAod(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                homeNativeAodFallbackCandidate = false,
                homeOwnedAtFullAodStart = true,
                nativeToLockScreenTarget = false,
            ),
        )
        assertFalse(
            ScenePolicy.shouldReleaseHomeKeyguardForNativeAod(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                homeNativeAodFallbackCandidate = true,
                homeOwnedAtFullAodStart = true,
                nativeToLockScreenTarget = null,
            ),
        )
        assertFalse(
            ScenePolicy.shouldReleaseHomeKeyguardForNativeAod(
                settings = FeatureCfg(enabled = true, keyguard = true, aod = false),
                homeNativeAodFallbackCandidate = true,
                homeOwnedAtFullAodStart = false,
                nativeToLockScreenTarget = false,
            ),
        )
    }

    @Test
    fun activeHomeNativeAodFallbackOverridesStaleKeyguardFamilyEvidence() {
        assertEquals(
            ScenePolicy.KeyguardAodProjection.NATIVE,
            ScenePolicy.resolveKeyguardAodProjection(
                ScenePolicy.KeyguardAodProjectionInputs(
                    feature = ScenePolicy.AodFeatureFlags(
                        featureEnabled = true,
                        keyguardEnabled = true,
                        aodEnabled = false,
                        toAod = true,
                        isAodAnimate = true,
                    ),
                    scene = ScenePolicy.AodSceneEvidence(
                        steadySourceScene = SourceScene.KEYGUARD,
                        lastStableFamilyScene =
                            ScenePolicy.StableKeyguardAodScene.AOD,
                    ),
                    signal = ScenePolicy.AodNativeSignalEvidence(
                        keyguardStatusIconsAlpha = 1f,
                    ),
                    home = ScenePolicy.AodHomeEvidence(
                        homeNativeAodFallbackActive = true,
                    ),
                ),
            ),
        )
    }

    @Test
    fun pendingFullAodTargetClosesOnlyAtItsMatchingStableEndpoint() {
        assertFalse(
            SceneAodBoundaryPolicy.hasFullAodTargetSettled(
                pendingTargetToLockScreen = true,
                toAod = true,
                isAodAnimate = false,
            ),
        )
        assertTrue(
            SceneAodBoundaryPolicy.hasFullAodTargetSettled(
                pendingTargetToLockScreen = true,
                toAod = false,
                isAodAnimate = false,
            ),
        )
        assertFalse(
            SceneAodBoundaryPolicy.hasFullAodTargetSettled(
                pendingTargetToLockScreen = false,
                toAod = false,
                isAodAnimate = false,
            ),
        )
        assertTrue(
            SceneAodBoundaryPolicy.hasFullAodTargetSettled(
                pendingTargetToLockScreen = false,
                toAod = true,
                isAodAnimate = false,
            ),
        )
        assertFalse(
            SceneAodBoundaryPolicy.hasFullAodTargetSettled(
                pendingTargetToLockScreen = true,
                toAod = false,
                isAodAnimate = true,
            ),
        )
    }
}
