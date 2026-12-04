package com.chaners.guiyuan.xposed.network

import android.content.Context
import android.net.wifi.WifiInfo
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead

/**
 * One-shot read of the existing OEM Wi-Fi producer inputs after Hot Reload.
 * The filtered StateFlow cannot distinguish a suppressed 4/5 from zero.
 * Do not instantiate Dagger dependencies, collect flows or retain native objects.
 */
internal object WifiStandardRestoreSeed {
    private const val APP = "com.android.systemui.application.impl.SystemUIApplicationImpl"
    private const val COMPONENT =
        "com.android.systemui.dagger.DaggerReferenceGlobalRootComponent\$ReferenceSysUIComponentImpl"
    private const val INTERACTOR = "com.android.systemui.statusbar.pipeline.wifi.domain.interactor.WifiInteractorImpl"
    private const val MODEL = "com.android.systemui.statusbar.pipeline.wifi.shared.model.WifiNetworkModel"

    fun read(context: Context, home: Any): Int? = optionalNativeRead { readNative(context, home) }

    private fun readNative(context: Context, home: Any): Int? {
        val app = context.applicationContext ?: return null
        val appType = context.classLoader.loadClass(APP)
        if (!appType.isInstance(app)) return null
        val component = appType.getDeclaredField("mSysUIComponent").apply { isAccessible = true }
            .get(app)?.takeIf { it.javaClass.name == COMPONENT } ?: return null

        val common = home.javaClass.superclass.getDeclaredField("commonImpl").apply { isAccessible = true }.get(home)
        if (common == null || initialized(component, "wifiViewModelProvider") !== common) return null
        val interactor = initialized(component, "wifiInteractorImplProvider")
            ?.takeIf { it.javaClass.name == INTERACTOR } ?: return null
        val stateFlow = interactor.javaClass.getDeclaredField("wifiNetwork").type
        val value = stateFlow.getMethod("getValue").apply { isAccessible = true }
        fun current(flow: Any?): Any? = flow?.takeIf(stateFlow::isInstance)?.let { value.invoke(it) }

        if (current(field(interactor, "isEnabled")) != true) return null
        // The OEM map tests the native forceHiddenSlots set for ConnectivitySlot.WIFI.
        val hidden = field(interactor, "isForceHidden") ?: return null
        val slots = current(field(hidden, "\$this_unsafeTransform\$inlined")) as? Set<*>
            ?: return null
        val wifiSlot = context.classLoader.loadClass(
            "com.android.systemui.statusbar.pipeline.shared.data.model.ConnectivitySlot",
        ).getField("WIFI").get(null)
        if (wifiSlot in slots) return null

        val model = current(field(interactor, "wifiNetwork")) ?: return null
        if (!context.classLoader.loadClass(MODEL).isInstance(model)) return null
        val standard = when (model.javaClass.name) {
            MODEL + "\$CarrierMerged" -> null
            MODEL + "\$Active" -> {
                val ext = field(model, "ext") ?: return null
                if (field(ext, "meteredHint") != false) return null
                field(ext, "wifiStandard") as? Int
            }
            else -> {
                if (current(field(interactor, "slaveEnabled")) != true ||
                    current(field(interactor, "slaveConnected")) != true
                ) return null
                val slave = context.classLoader.loadClass("com.miui.utils.SlaveWifiUtils")
                val instance = slave.getMethod("getInstance", Context::class.java).invoke(null, context)
                (slave.getMethod("getWifiSlaveConnectionInfo").invoke(instance) as? WifiInfo)?.wifiStandard
            }
        }
        // Only the ambiguous native suppression needs reconstruction. 6/7 are
        // already available from the filtered StateFlow; unsupported values stay absent.
        return standard?.takeIf { it in 4..5 }
    }

    private fun field(owner: Any, name: String): Any? =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner)

    // The pinned Dagger providers use DoubleCheck. Reading its already-published
    // instance avoids get(), which could create a dependency during recovery.
    private fun initialized(component: Any, name: String): Any? =
        field(component, name)?.takeIf { it.javaClass.name == "dagger.internal.DoubleCheck" }
            ?.let { field(it, "instance") }
}
