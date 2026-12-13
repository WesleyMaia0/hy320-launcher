package com.hy320.launcher

import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/** Animação de foco: o item cresce com um leve "pulo" e ganha sombra. */
object FocusAnim {

    private val grow = OvershootInterpolator(1.6f)
    private val shrink = DecelerateInterpolator()

    fun attach(view: View, scale: Float = 1.08f) {
        val lift = 18f * view.resources.displayMetrics.density
        view.setOnFocusChangeListener { v, hasFocus ->
            val target = if (hasFocus) scale else 1f
            v.animate()
                .scaleX(target)
                .scaleY(target)
                .translationZ(if (hasFocus) lift else 0f)
                .setDuration(if (hasFocus) 240L else 160L)
                .setInterpolator(if (hasFocus) grow else shrink)
                .start()
        }
    }

    /** Ajusta o tamanho sem animar (usado quando a lista recicla itens). */
    fun snap(view: View, scale: Float) {
        val s = if (view.isFocused) scale else 1f
        view.animate().cancel()
        view.scaleX = s
        view.scaleY = s
        view.translationZ = 0f
    }
}
