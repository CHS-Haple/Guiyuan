package com.chaners.guiyuan.xposed

import android.view.View
import com.chaners.guiyuan.settings.FeatureCfg

internal data class TransitionSourceWitness(
    val renderView: View,
    val logicalLeftPx: Int,
    val logicalTopPx: Int,
    val logicalWidthPx: Int,
    val logicalHeightPx: Int,
    val positionHost: View,
    val motionCarrier: View,
    val representedSlots: Set<String>,
)

internal enum class SourceScene {
    HOME,
    KEYGUARD,
    UNKNOWN,
}

internal object ScenePolicy {

    // Prove the actual keyguard source before considering a native CC lease.
    fun keyguardCcLeaseSourceEligible(
        sourceScene: SourceScene,
        featureEnabled: Boolean,
        keyguardEnabled: Boolean,
        hostAttached: Boolean,
    ): Boolean =
        sourceScene == SourceScene.KEYGUARD &&
            featureEnabled && keyguardEnabled && hostAttached

    // Native panel progress and AOD boundary evidence remain independent lease gates.
    fun shouldRetainKeyguardCcLease(
        leaseActive: Boolean,
        sourceEligible: Boolean,
        aodBlocked: Boolean,
        incomingBoundaryPresentationReady: Boolean = false,
        nativeFraction: Float,
    ): Boolean =
        leaseActive && sourceEligible &&
            (!aodBlocked || incomingBoundaryPresentationReady) &&
            nativeFraction > 0f

    enum class KeyguardAodProjection {
        NATIVE,
        KEYGUARD,
        AOD,
    }

    enum class StableKeyguardAodScene {
        UNKNOWN,
        KEYGUARD,
        AOD,
    }

    enum class AodPeerAction {
        NONE,
        RELEASE,
        RECLAIM,
    }

    internal data class AodFeatureFlags(
        val featureEnabled: Boolean,
        val keyguardEnabled: Boolean,
        val aodEnabled: Boolean,
        val toAod: Boolean,
        val isAodAnimate: Boolean,
    )

    internal data class AodSceneEvidence(
        val steadySourceScene: SourceScene = SourceScene.UNKNOWN,
        val lastStableFamilyScene: StableKeyguardAodScene = StableKeyguardAodScene.UNKNOWN,
        val homePresentationOwned: Boolean = false,
    )

    internal data class AodNativeSignalEvidence(
        val keyguardStatusIconsAlpha: Float? = null,
        val nativeToLockScreenTarget: Boolean? = null,
    )

    internal data class AodNativeBoundaryEvidence(
        val fullAodTargetSourceReady: Boolean = false,
        val fullAodTargetPending: Boolean = false,
        val fullAodVisualBoundary: Boolean = false,
        val outgoingAodOwned: Boolean = false,
    )

    internal data class AodHomeEvidence(
        val homeAodTransitionOrigin: Boolean = false,
        val homeAodTargetPrearm: Boolean = false,
        val homeNativeAodFallbackActive: Boolean = false,
    )

    internal data class KeyguardAodProjectionInputs(
        val feature: AodFeatureFlags,
        val scene: AodSceneEvidence = AodSceneEvidence(),
        val signal: AodNativeSignalEvidence = AodNativeSignalEvidence(),
        val boundary: AodNativeBoundaryEvidence = AodNativeBoundaryEvidence(),
        val home: AodHomeEvidence = AodHomeEvidence(),
    )

    fun resolveKeyguardAodProjection(input: KeyguardAodProjectionInputs): KeyguardAodProjection {
        if (!input.feature.featureEnabled) return KeyguardAodProjection.NATIVE
        SceneAodOverridePolicy.homeAodOverride(input)?.let { return it }
        SceneAodOverridePolicy.nativeAodBoundaryOverride(input)?.let { return it }
        return ongoingKeyguardAodProjection(input)
    }

    private fun ongoingKeyguardAodProjection(input: KeyguardAodProjectionInputs): KeyguardAodProjection {
        val feature = input.feature
        val scene = input.scene
        if (feature.isAodAnimate) {
            return resolveAnimatingKeyguardAodProjection(input)
        }
        if (SysUiKeyguardAodPolicy.isStableAod(feature.toAod, feature.isAodAnimate)) {
            return if (feature.aodEnabled) KeyguardAodProjection.AOD else KeyguardAodProjection.NATIVE
        }
        if (SysUiKeyguardAodPolicy.blocksKeyguardProjection(feature.toAod, feature.isAodAnimate)) {
            return KeyguardAodProjection.NATIVE
        }
        if (scene.steadySourceScene == SourceScene.HOME) return KeyguardAodProjection.NATIVE
        return if (scene.steadySourceScene == SourceScene.KEYGUARD && feature.keyguardEnabled) {
            KeyguardAodProjection.KEYGUARD
        } else {
            KeyguardAodProjection.NATIVE
        }
    }

    fun shouldArmHomeAodTargetPrearm(
        settings: FeatureCfg,
        steadySourceScene: SourceScene,
        lastStableFamilyScene: StableKeyguardAodScene,
        homePresentationOwned: Boolean,
        nativeToLockScreenTarget: Boolean?,
    ): Boolean =
        settings.enabled &&
            settings.aod &&
            steadySourceScene == SourceScene.HOME &&
            lastStableFamilyScene == StableKeyguardAodScene.UNKNOWN &&
            homePresentationOwned &&
            nativeToLockScreenTarget == false

    fun shouldUseKeyguardBoundaryVisualHandoff(
        settings: FeatureCfg,
        lastStableFamilyScene: StableKeyguardAodScene,
        nativeToLockScreenTarget: Boolean?,
        homeNativeAodFallbackActive: Boolean = false,
    ): Boolean =
        settings.enabled &&
            !homeNativeAodFallbackActive &&
            settings.keyguard &&
            !settings.aod &&
            lastStableFamilyScene == StableKeyguardAodScene.AOD &&
            nativeToLockScreenTarget == true

    // The caller first proves the scene handoff; this stage checks only native geometry.
    fun shouldPrecommitKeyguardBoundaryLayout(
        visualHandoffEligible: Boolean,
        statusIconsPresentationAlpha: Float?,
        nativeAodLayout: Boolean = false,
    ): Boolean =
        visualHandoffEligible &&
            // Claim the existing reservation before revealing Keyguard only at a native boundary.
            (statusIconsPresentationAlpha == 0f ||
                (statusIconsPresentationAlpha == 1f && nativeAodLayout))

    fun shouldConsumeHomeNativeAodFallbackOnAodState(
        candidateActive: Boolean,
        settings: FeatureCfg,
        toAod: Boolean,
        isAodAnimate: Boolean,
    ): Boolean =
        candidateActive &&
            settings.enabled &&
            settings.keyguard &&
            !settings.aod &&
            toAod &&
            isAodAnimate

    fun shouldReleaseTransientHomeKeyguardForDisabledAod(
        settings: FeatureCfg,
        homeNativeAodFallbackCandidate: Boolean,
        homePresentationOwnedAtFullAodStart: Boolean,
        nativeToLockScreenTarget: Boolean?,
    ): Boolean =
        settings.enabled &&
            settings.keyguard &&
            !settings.aod &&
            homeNativeAodFallbackCandidate &&
            homePresentationOwnedAtFullAodStart &&
            nativeToLockScreenTarget == false

    // Native AOD target facts determine eligibility, not the overlay's own lease.
    fun keyguardAodBatteryEligible(
        settings: FeatureCfg,
        sourceScene: SourceScene,
        nativeToLockScreenTarget: Boolean?,
        batteryInAodMode: Boolean,
    ): Boolean =
        settings.enabled && settings.keyguard && !settings.aod &&
            sourceScene == SourceScene.KEYGUARD &&
            nativeToLockScreenTarget == false &&
            !batteryInAodMode

    fun shouldHoldKeyguardForAodBattery(
        eligible: Boolean,
        nativeHandoffActive: Boolean,
        keyguardClaimed: Boolean,
        animatedBatteryMode: Boolean,
    ): Boolean =
        eligible && nativeHandoffActive && keyguardClaimed && animatedBatteryMode

    internal fun resolveAnimatingKeyguardAodProjection(
        input: KeyguardAodProjectionInputs,
    ): KeyguardAodProjection {
        val keyguardEnabled = input.feature.keyguardEnabled
        val aodEnabled = input.feature.aodEnabled
        val steadySourceScene = input.scene.steadySourceScene
        val lastStableFamilyScene = input.scene.lastStableFamilyScene
        val homePresentationOwned = input.scene.homePresentationOwned
        val keyguardStatusIconsAlpha = input.signal.keyguardStatusIconsAlpha
        val nativeToLockScreenTarget = input.signal.nativeToLockScreenTarget
        val fullAodTargetSourceReady = input.boundary.fullAodTargetSourceReady
        val fullAodTargetPending = input.boundary.fullAodTargetPending
        val fullAodVisualBoundary = input.boundary.fullAodVisualBoundary
        val homeOrigin =
            SceneAodBoundaryPolicy.resolveAnimatingHomeOrigin(
                steadySourceScene = steadySourceScene,
                lastStableFamilyScene = lastStableFamilyScene,
                homePresentationOwned = homePresentationOwned,
                aodEnabled = aodEnabled,
            )
        if (homeOrigin != null) return homeOrigin

        // mToLockScreen tells us the direction, not that the visible handoff is done.
        // While the target is pending, keep the enabled outgoing child (otherwise Native);
        // only animateIconContainer may consume the target.
        if (
            fullAodTargetSourceReady &&
            nativeToLockScreenTarget != null &&
            steadySourceScene == SourceScene.KEYGUARD &&
            lastStableFamilyScene != StableKeyguardAodScene.UNKNOWN &&
            keyguardEnabled != aodEnabled
        ) {
            if (fullAodVisualBoundary) {
                return SceneAodBoundaryPolicy.resolveFullAodVisualBoundary(
                    nativeToLockScreenTarget = nativeToLockScreenTarget,
                    keyguardEnabled = keyguardEnabled,
                    aodEnabled = aodEnabled,
                    lastStableFamilyScene = lastStableFamilyScene,
                    keyguardStatusIconsAlpha = keyguardStatusIconsAlpha,
                )
            }
            if (fullAodTargetPending) {
                return SceneAodBoundaryPolicy.resolvePendingFullAodTarget(
                    lastStableFamilyScene = lastStableFamilyScene,
                    keyguardEnabled = keyguardEnabled,
                    aodEnabled = aodEnabled,
                )
            }
        }

        val alphaDecision =
            SceneAodBoundaryPolicy.resolveAnimatingNativeAlpha(
                steadySourceScene = steadySourceScene,
                lastStableFamilyScene = lastStableFamilyScene,
                keyguardEnabled = keyguardEnabled,
                aodEnabled = aodEnabled,
                keyguardStatusIconsAlpha = keyguardStatusIconsAlpha,
            )
        if (alphaDecision != null) return alphaDecision

        return SceneAodBoundaryPolicy.resolveAnimatingStableFamily(
            steadySourceScene = steadySourceScene,
            lastStableFamilyScene = lastStableFamilyScene,
            keyguardEnabled = keyguardEnabled,
            aodEnabled = aodEnabled,
        )
    }

}
