package com.hy320.controle

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Área de mouse: deslizar move o cursor, tocar clica, dois dedos rolam a tela. */
class TouchpadView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private var lastX = 0f
    private var lastY = 0f
    private var downAt = 0L
    private var moved = 0f
    private var restX = 0f
    private var restY = 0f
    private var scrollRest = 0f
    private var twoFingers = false

    private val speed = 1.6f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.x; lastY = e.y
                downAt = e.eventTime
                moved = 0f
                twoFingers = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                twoFingers = true
                lastY = avgY(e)
            }
            MotionEvent.ACTION_MOVE -> {
                if (twoFingers && e.pointerCount >= 2) {
                    val y = avgY(e)
                    scrollRest += (lastY - y) / 40f
                    lastY = y
                    val steps = scrollRest.toInt()
                    if (steps != 0) {
                        Hid.mouse(0, 0, wheel = steps)
                        scrollRest -= steps
                    }
                    moved += 100f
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
            MotionEvent.ACTION_UP -> {
                if (!twoFingers && moved < 12f && e.eventTime - downAt < 250) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    Hid.click()
                    performClick()
                }
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun avgY(e: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until e.pointerCount) sum += e.getY(i)
        return sum / e.pointerCount
    }
}
