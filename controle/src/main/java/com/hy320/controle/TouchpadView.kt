package com.hy320.controle

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Área de mouse: deslizar move o cursor, tocar clica, dois dedos arrastando rolam,
 * pinçar dá zoom (Ctrl + rodinha) e tocar com dois dedos volta (botão direito).
 */
class TouchpadView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private var lastX = 0f
    private var lastY = 0f
    private var downAt = 0L
    private var moved = 0f
    private var restX = 0f
    private var restY = 0f
    private var scrollRest = 0f
    private var zoomRest = 0f
    private var twoFingers = false
    private var twoAt = 0L
    private var lastSpread = 0f
    private var gesture = 0 // 0 = ainda não sabe, 1 = rolar, 2 = zoom

    /** Sensibilidade (a "DPI" do mouse): multiplica o movimento do dedo. */
    var speed = 1.6f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.x; lastY = e.y
                downAt = e.eventTime
                moved = 0f
                twoFingers = false
                gesture = 0
                animate().scaleX(0.985f).scaleY(0.985f).setDuration(120).start()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.pointerCount == 2) {
                    twoFingers = true
                    twoAt = e.eventTime
                    lastY = avgY(e)
                    lastSpread = spread(e)
                    gesture = 0
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (twoFingers && e.pointerCount >= 2) {
                    val y = avgY(e)
                    val s = spread(e)
                    val dy = lastY - y
                    val ds = s - lastSpread
                    if (gesture == 0 && (abs(dy) > 6 || abs(ds) > 6)) gesture = if (abs(ds) > abs(dy)) 2 else 1
                    if (gesture == 1) {
                        scrollRest += dy / 40f
                        val steps = scrollRest.toInt()
                        if (steps != 0) {
                            Hid.mouse(0, 0, wheel = steps)
                            scrollRest -= steps
                        }
                    } else if (gesture == 2) {
                        zoomRest += ds / 60f
                        val steps = zoomRest.toInt()
                        if (steps != 0) {
                            Hid.zoom(steps)
                            zoomRest -= steps
                        }
                    }
                    lastY = y
                    lastSpread = s
                    moved += abs(dy) + abs(ds)
                } else if (!twoFingers) {
                    val dx = (e.x - lastX) * speed + restX
                    val dy = (e.y - lastY) * speed + restY
                    lastX = e.x; lastY = e.y
                    moved += abs(dx) + abs(dy)
                    val ix = dx.toInt()
                    val iy = dy.toInt()
                    restX = dx - ix
                    restY = dy - iy
                    if (ix != 0 || iy != 0) Hid.mouse(ix, iy)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // Toque rápido com dois dedos = botão direito (no Android, volta).
                if (twoFingers && gesture == 0 && moved < 20f && e.eventTime - twoAt < 300) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    Hid.rightClick()
                    gesture = 3
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
                if (e.actionMasked == MotionEvent.ACTION_UP && !twoFingers && moved < 12f && e.eventTime - downAt < 250) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    Hid.click()
                    ripple(e.x, e.y)
                    performClick()
                }
            }
        }
        return true
    }

    // Um círculo que se espalha onde o dedo clicou.
    private var rippleX = 0f
    private var rippleY = 0f
    private var rippleT = 1f
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB26BFF.toInt() }

    private fun ripple(x: Float, y: Float) {
        rippleX = x; rippleY = y
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            addUpdateListener { rippleT = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        if (rippleT < 1f) {
            paint.alpha = ((1f - rippleT) * 150).toInt()
            canvas.drawCircle(rippleX, rippleY, 20f + rippleT * 110f, paint)
        }
    }

    override fun performClick(): Boolean = super.performClick()

    private fun avgY(e: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until e.pointerCount) sum += e.getY(i)
        return sum / e.pointerCount
    }

    private fun spread(e: MotionEvent): Float =
        if (e.pointerCount < 2) 0f else hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
}
