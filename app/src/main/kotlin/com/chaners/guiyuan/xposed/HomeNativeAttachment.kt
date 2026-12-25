package com.chaners.guiyuan.xposed

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.chaners.guiyuan.xposed.network.SysUiCarrierMetrics
import java.lang.ref.WeakReference

/** Resolved host identity is transient; Session retains only weak references. */
internal class HomeNativeViews(
    val host: ViewGroup,
    val batteryContainer: ViewGroup,
    val statusIcons: ViewGroup,
    val batteryView: ViewGroup,
    val batteryCarrier: View,
)

/** Weak native binding and geometry/observer access for one Home render attachment. */
internal class HomeNativeAttachment(native: HomeNativeViews) {
    val host = WeakReference(native.host)
    val batteryContainer = WeakReference(native.batteryContainer)
    val statusIcons = WeakReference(native.statusIcons)
    val batteryView = WeakReference(native.batteryView)
    val batteryCarrier = WeakReference(native.batteryCarrier)
    private val carrierWindowLocation = IntArray(2)
    private val hostWindowLocation = IntArray(2)
    private var nativeDrawObserver: ViewTreeObserver? = null

    fun syncNativeIconOpacity(probeView: RenderView) {
        val carrier = batteryContainer.get()
        val iconGroup = statusIcons.get()
        val nativeOpacity = HomeRenderSession.nativeStatusIconOpacity(
            carrierShown = carrier?.isShown == true,
            carrierAlpha = carrier?.alpha ?: 0f,
            iconGroupShown = iconGroup?.isShown == true,
            iconGroupAlpha = iconGroup?.alpha ?: 0f,
        )
        if (probeView.alpha != nativeOpacity) probeView.alpha = nativeOpacity
    }

    fun registerNativeDrawListener(nativeDrawListener: ViewTreeObserver.OnPreDrawListener) {
        val observer = host.get()
            ?.takeIf { it.isAttachedToWindow }
            ?.viewTreeObserver
            ?.takeIf { it.isAlive }
            ?: return
        if (nativeDrawObserver === observer) return
        unregisterNativeDrawListener(nativeDrawListener)
        nativeDrawObserver = observer
        observer.addOnPreDrawListener(nativeDrawListener)
    }

    fun unregisterNativeDrawListener(nativeDrawListener: ViewTreeObserver.OnPreDrawListener) {
        nativeDrawObserver?.let { observer ->
            if (observer.isAlive) observer.removeOnPreDrawListener(nativeDrawListener)
        }
        nativeDrawObserver = null
    }

    fun matches(native: HomeNativeViews): Boolean =
        this.host.get() === native.host &&
            this.batteryContainer.get() === native.batteryContainer &&
            this.statusIcons.get() === native.statusIcons &&
            this.batteryView.get() === native.batteryView &&
            this.batteryCarrier.get() === native.batteryCarrier

    fun transitionSourceWitness(probeView: RenderView): TransitionSourceWitness? {
        val motion = statusIcons.get() ?: return null
        val witness = probeView.captureTransitionWitness(motion, host) {
            SysUiPresentationOwner.homeSlots()
        } ?: return null
        val normalLeft = if (witness.positionHost.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            0
        } else {
            witness.positionHost.width - witness.logicalWidthPx
        }
        return witness.copy(positionOffsetX = probeView.left + probeView.translationX - normalLeft)
    }

    fun resolveNativeAnchor(out: Rect): Boolean {
        val overlayHost = host.get() ?: return false
        val nativeContainer = batteryContainer.get() ?: return false
        val carrier = batteryCarrier.get() ?: return false
        if (!overlayHost.isAttachedToWindow || !nativeContainer.isAttachedToWindow ||
            !carrier.isAttachedToWindow
        ) return false
        val hostWidth = overlayHost.width
        val hostHeight = overlayHost.height
        val baseCarrierWidth =
            SysUiCarrierMetrics
                .resolveWidthPx(carrier)
                ?.coerceAtMost(hostWidth)
                ?: return false
        if (
            !overlayHost.isLaidOut ||
            hostWidth <= 0 ||
            hostHeight <= 0 ||
            baseCarrierWidth <= 0
        ) {
            return false
        }

        val isRtl = overlayHost.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val privacyOccupiesEnd =
            SysUiPresentationOwner.homePrivacyOccupiesEnd(nativeContainer)
        val resolved =
            if (privacyOccupiesEnd == true) {
                val nativeIcons = statusIcons.get() ?: return false
                if (nativeIcons.parent !== nativeContainer ||
                    !nativeIcons.isAttachedToWindow || !nativeIcons.isLaidOut ||
                    nativeIcons.width <= 0
                ) return false
                nativeIcons.getLocationInWindow(carrierWindowLocation)
                overlayHost.getLocationInWindow(hostWindowLocation)
                val iconStart = carrierWindowLocation[0] - hostWindowLocation[0]
                HomePrivacyAnchorPolicy.resolve(
                    hostWidthPx = hostWidth,
                    hostHeightPx = hostHeight,
                    baseCarrierWidthPx = baseCarrierWidth,
                    statusIconsEndPx =
                        if (isRtl) iconStart else iconStart + nativeIcons.width,
                    isRtl = isRtl,
                )
            } else {
                // Width is already resolved by resolveWidthPx above,
                // which accepts a valid native measuredWidth while the
                // battery_icon_container's laid-out width is transiently
                // zero during the charging-island layout traversal.
                // system_icon_area owns Home placement and island motion.
                // Battery child translation/fade on island exit must not
                // invalidate or move the independently hosted overlay.
                SteadyLayoutResolver.resolve(
                    hostWidthPx = hostWidth,
                    hostHeightPx = hostHeight,
                    baseCarrierWidthPx = baseCarrierWidth,
                    isRtl = isRtl,
                )
            } ?: return false
        out.set(resolved.left, 0, resolved.right, hostHeight)
        return out.width() > 0 && out.height() > 0
    }
}
