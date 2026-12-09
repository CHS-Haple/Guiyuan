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
    private val engine: FolmeEngine,
    private val properties: MoveProperties,
) {
    private class FolmeEngine(
        val useView: Method,
        val state: Method,
        val resetTo: Method,
        val animateTo: Method,
        val clean: Method,
    )

    private class MoveProperties(
        val config: Method,
        val move: Field,
        val translation: Field,
    )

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
            val property = requireNotNull(properties.translation.get(null))
            val nativeConfig = requireNotNull(properties.config.invoke(null, properties.move.get(null)))
            // Mark before use: a partially initialized target still needs cleanup.
            leased = true
            val folme = requireNotNull(engine.useView.invoke(null, view))
            val style = requireNotNull(engine.state.invoke(folme))
            // ROM403 ViewTarget.post queues resetTo even on its attached
            // target thread. The overlay bounds have already moved in this
            // pre-draw, so preserve the presented position synchronously.
            view.translationX = start
            engine.resetTo.invoke(style, arrayOf<Any>(property, start))
            engine.animateTo.invoke(style, arrayOf(property, 0f, nativeConfig))
        }

        fun clear(preservePosition: Boolean = false) {
            val position = if (preservePosition) view.translationX else 0f
            if (leased) {
                engine.clean.invoke(null, view)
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
                engine = FolmeEngine(
                    useView = exact(folme, "use", instance, true, View::class.java),
                    state = exact(instance, "state", style, false),
                    resetTo = exact(style, "resetTo", style, false, arrayType),
                    animateTo = exact(style, "to", style, false, arrayType),
                    clean = exact(folme, "clean", Void.TYPE, true, View::class.java),
                ),
                properties = MoveProperties(
                    config = exact(companion, "getConfig", configType, true, transition),
                    move = staticField(transition, "MOVE", transition),
                    translation = staticField(propertyType, "TRANSLATION_X", propertyType),
                ),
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
