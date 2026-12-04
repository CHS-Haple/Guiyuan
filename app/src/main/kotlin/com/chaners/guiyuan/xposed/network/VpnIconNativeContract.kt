package com.chaners.guiyuan.xposed.network

import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import java.lang.reflect.Field
import java.lang.reflect.Method

internal const val VPN_SLOT = "vpn"

/** Read-only native slot evidence; never create a slot when the holder is absent. */
internal class VpnIconNativeContract private constructor(
    val visibilityMethod: Method,
    private val iconList: Field,
    private val slots: Field,
    private val name: Field,
    private val holder: Field,
    private val isVisible: Method,
) {
    fun visible(controller: Any?): Boolean =
        optionalNativeRead { readVisibility(controller) } == true

    private fun readVisibility(controller: Any?): Boolean {
        if (!iconList.declaringClass.isInstance(controller)) return false
        val list = iconList.get(controller) ?: return false
        val nativeSlots = slots.get(list) as? List<*> ?: return false
        val slot = nativeSlots.firstOrNull { it != null && name.get(it) == VPN_SLOT }
            ?: return false
        val value = holder.get(slot) ?: return false
        return isVisible.invoke(value) == true
    }

    companion object {
        fun resolve(loader: ClassLoader): VpnIconNativeContract {
            val controller = loader.loadClass("com.android.systemui.statusbar.phone.ui.StatusBarIconControllerImpl")
            val list = loader.loadClass("com.android.systemui.statusbar.phone.ui.StatusBarIconList")
            val slot = loader.loadClass("com.android.systemui.statusbar.phone.ui.StatusBarIconList\$Slot")
            val holder = loader.loadClass("com.android.systemui.statusbar.phone.StatusBarIconHolder")
            return VpnIconNativeContract(
                controller.getDeclaredMethod("setIconVisibility", String::class.java, java.lang.Boolean.TYPE)
                    .apply { isAccessible = true },
                controller.getDeclaredField("mStatusBarIconList").apply { isAccessible = true },
                list.getDeclaredField("mSlots").apply { isAccessible = true },
                slot.getDeclaredField("mName").apply { isAccessible = true },
                slot.getDeclaredField("mHolder").apply { isAccessible = true },
                holder.getDeclaredMethod("isVisible").apply { isAccessible = true },
            )
        }
    }
}
