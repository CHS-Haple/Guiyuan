package com.chaners.guiyuan.xposed

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CcRenderSessionTest {
    @Test
    fun projectionReadinessRequiresPreparedFakeRootAndCompactPresentation() {
        assertTrue(
            ProjectionReadinessPolicy.canProject(
                structuralReady = ProjectionReadinessPolicy.structuralReady(
                    featureEnabled = true,
                    modelReady = true,
                    tintReady = true,
                    layoutReady = true,
                    hostAttached = true,
                ),
                sceneEligible = true,
                nativePresentationReady = true,
            ),
        )
        assertFalse(
            ProjectionReadinessPolicy.canProject(
                structuralReady = ProjectionReadinessPolicy.structuralReady(
                    featureEnabled = true,
                    modelReady = true,
                    tintReady = true,
                    layoutReady = true,
                    hostAttached = true,
                ),
                sceneEligible = false,
                nativePresentationReady = true,
            ),
        )
        assertFalse(
            ProjectionReadinessPolicy.canProject(
                structuralReady = ProjectionReadinessPolicy.structuralReady(
                    featureEnabled = true,
                    modelReady = true,
                    tintReady = true,
                    layoutReady = true,
                    hostAttached = true,
                ),
                sceneEligible = true,
                nativePresentationReady = false,
            ),
        )
        assertFalse(
            ProjectionReadinessPolicy.canProject(
                structuralReady = ProjectionReadinessPolicy.structuralReady(
                    featureEnabled = true,
                    modelReady = true,
                    tintReady = false,
                    layoutReady = true,
                    hostAttached = true,
                ),
                sceneEligible = true,
                nativePresentationReady = true,
            ),
        )
    }

    @Test
    fun detachedFakeNativeAnchorCannotRemainProjectionReady() {
        assertFalse(ProjectionReadinessPolicy.canProject(
            structuralReady = ProjectionReadinessPolicy.structuralReady(
                featureEnabled = true,
                modelReady = true,
                tintReady = true,
                layoutReady = true,
                hostAttached = false,
            ),
            sceneEligible = true,
            nativePresentationReady = true,
        ))
    }

    @Test
    fun hotReloadRestoreRequiresAttachedLaidOutHostOutsideNativeLayout() {
        assertTrue(
            CcRenderSession
                .canRestoreAfterReload(
                    attached = true,
                    inLayout = false,
                    width = 829,
                    height = 169,
                ),
        )
        assertFalse(
            CcRenderSession
                .canRestoreAfterReload(
                    attached = true,
                    inLayout = true,
                    width = 829,
                    height = 169,
                ),
        )
        assertFalse(
            CcRenderSession
                .canRestoreAfterReload(
                    attached = true,
                    inLayout = false,
                    width = 0,
                    height = 169,
                ),
        )
        assertFalse(
            CcRenderSession
                .canRestoreAfterReload(
                    attached = false,
                    inLayout = false,
                    width = 829,
                    height = 169,
                ),
        )
    }


    @Test
    fun fakeVisualRetiresAtHomeCutoverWithoutRetiringNativePanelLease() {
        assertTrue(
            CcRenderSession.resolveFakeVisible(
                nativeRequested = true,
                projectionReady = true,
                panelVisualOwner = true,
            ),
        )
        // Native visible=true may outlive native fraction zero; it must not
        // keep Guiyuan FAKE painting over the newly returned Home projection.
        assertFalse(
            CcRenderSession.resolveFakeVisible(
                nativeRequested = true,
                projectionReady = true,
                panelVisualOwner = false,
            ),
        )
        assertFalse(
            CcRenderSession.resolveFakeVisible(
                nativeRequested = false,
                projectionReady = true,
                panelVisualOwner = true,
            ),
        )
        assertFalse(
            CcRenderSession.resolveFakeVisible(
                nativeRequested = true,
                projectionReady = false,
                panelVisualOwner = true,
            ),
        )
    }
}
