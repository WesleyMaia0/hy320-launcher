package com.hy320.controle

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

/** Bolinha de "inteligência artificial": gira sempre e cresce conforme a voz. */
class OrbView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    enum class Mode { LISTENING, WORKING, DONE, ERROR }

    var mode = Mode.LISTENING
        set(value) {
            field = value
            invalidate()
        }

    private var angle = 0f
    private var level = 0f
    private var shown = 0f
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

    private val spin = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = it.animatedValue as Float
            shown += (level - shown) * 0.25f
            invalidate()
        }
    }

    /** Volume da voz (o reconhecedor manda de -2 a 10 dB, mais ou menos). */
    fun setLevel(rmsDb: Float) {
        level = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        spin.start()
    }

    override fun onDetachedFromWindow() {
        spin.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy)
        val (a, b) = when (mode) {
            Mode.LISTENING -> Color.parseColor("#B26BFF") to Color.parseColor("#3D6BFF")
            Mode.WORKING -> Color.parseColor("#3D6BFF") to Color.parseColor("#00E5FF")
            Mode.DONE -> Color.parseColor("#2BD67B") to Color.parseColor("#7CFFB2")
            Mode.ERROR -> Color.parseColor("#FF5C8A") to Color.parseColor("#FF9FBF")
        }
        val pulse = if (mode == Mode.LISTENING) 0.62f + 0.3f * shown else 0.7f

        glow.shader = RadialGradient(cx, cy, r, intArrayOf(a and 0x66FFFFFF, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, glow)

        core.shader = RadialGradient(cx - r * 0.2f, cy - r * 0.25f, r * pulse, intArrayOf(Color.WHITE, a, b), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * pulse, core)

        ring.strokeWidth = r * 0.12f
        ring.shader = SweepGradient(cx, cy, intArrayOf(Color.TRANSPARENT, a, b, Color.TRANSPARENT), null)
        canvas.save()
        canvas.rotate(if (mode == Mode.WORKING) angle * 2 else angle, cx, cy)
        canvas.drawCircle(cx, cy, r * 0.86f, ring)
        canvas.restore()
    }
}
