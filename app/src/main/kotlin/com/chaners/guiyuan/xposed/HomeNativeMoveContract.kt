package com.chaners.guiyuan.xposed

import android.view.View
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Exact target-ROM MOVE engine. Only the Guiyuan-owned View is registered.
 * The native config factory supplies the same translation-only easing used
 * by native status icons; no duration, spring or animation clock is copied.
 */
internal class HomeNativeMoveContract private constructor(
    val gate: Method,
    private val useView: Method,
    private val state: Method,
    private val resetTo: Method,
    private val animateTo: Method,
    private val clean: Method,
    private val config: Method,
    private val move: Field,
    private val translation: Field,
) {
    fun bind(view: View): Motion = Motion(view)

    inner class Motion internal constructor(private val view: View) {
        private var leased = false

        fun retarget(correction: Float) {
            val start = view.translationX + correction
            require(start.isFinite())
            if (start == 0f) {
                clear()
                return
            }
            val property = requireNotNull(translation.get(null))
            val nativeConfig = requireNotNull(config.invoke(null, move.get(null)))
            // Mark before use: a partially initialized target still needs cleanup.
            leased = true
            val folme = requireNotNull(useView.invoke(null, view))
            val style = requireNotNull(state.invoke(folme))
            resetTo.invoke(style, arrayOf<Any>(property, start))
            animateTo.invoke(style, arrayOf(property, 0f, nativeConfig))
        }

        fun clear(preservePosition: Boolean = false) {
            val position = if (preservePosition) view.translationX else 0f
            if (leased) {
                clean.invoke(null, view)
                leased = false
            }
            if (view.translationX != position) view.translationX = position
        }
    }

    companion object {
        fun resolve(statusClass: Class<*>): HomeNativeMoveContract {
            val loader = requireNotNull(statusClass.classLoader)
            fun type(name: String) = Class.forName(name, false, loader)
            val gate = statusClass.getDeclaredMethod("enableAnimation\$1").apply {
                require(returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
                isAccessible = true
            }
            val folme = type("miuix.animation.Folme")
            val instance = type("miuix.animation.IFolme")
            val style = type("miuix.animation.IStateStyle")
            val configType = type("miuix.animation.base.AnimConfig")
            val propertyType = type("miuix.animation.property.ViewProperty")
            val controller = "com.android.systemui.statusbar.anim.MiuiStatusBarIconAnimatorController"
            val transition = type(controller + "\$StateTransition")
            val companion = type(controller + "\$Companion")
            val arrayType = Array<Any>::class.java
            return HomeNativeMoveContract(
                gate = gate,
                useView = exact(folme, "use", instance, true, View::class.java),
                state = exact(instance, "state", style, false),
                resetTo = exact(style, "resetTo", style, false, arrayType),
                animateTo = exact(style, "to", style, false, arrayType),
                clean = exact(folme, "clean", Void.TYPE, true, View::class.java),
                config = exact(companion, "getConfig", configType, true, transition),
                move = staticField(transition, "MOVE", transition),
                translation = staticField(propertyType, "TRANSLATION_X", propertyType),
            )
        }

        private fun exact(
            type: Class<*>,
            name: String,
            result: Class<*>,
            static: Boolean,
            vararg parameters: Class<*>,
        ): Method = type.getMethod(name, *parameters).apply {
            require(returnType == result && Modifier.isStatic(modifiers) == static)
        }

        private fun staticField(type: Class<*>, name: String, fieldType: Class<*>): Field =
            type.getField(name).apply {
                require(this.type == fieldType && Modifier.isStatic(modifiers))
            }
    }
}
