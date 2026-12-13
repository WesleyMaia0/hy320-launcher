package com.hy320.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.DisplayMetrics
import kotlin.math.abs

/**
 * Logo "em tela cheia" para os destaques: o cartão inteiro fica da cor de fundo do ícone do app
 * (YouTube branco, Netflix preto) e só a logo aparece no meio, sem quadrado dentro de quadrado.
 */
object LogoArt {

    class Logo(val drawable: Drawable, val background: Int)

    private val cache = HashMap<String, Logo?>()

    fun forApp(context: Context, app: AppEntry): Logo? = cache.getOrPut(app.packageName) {
        try {
            build(context, app)
        } catch (e: Exception) {
            null
        }
    }

    private fun build(context: Context, app: AppEntry): Logo? {
        val icon = hiResIcon(context, app) ?: return null
        if (icon is AdaptiveIconDrawable) {
            // Ícone moderno: separa o fundo (vira a cor do cartão) da logo (fica no meio).
            val bg = icon.background?.let { pixel(it, 0.5f, 0.5f) } ?: Color.BLACK
            val fg = icon.foreground ?: return Logo(icon, opaque(bg))
            return Logo(fg, opaque(bg))
        }
        // Ícone comum: usa a cor da borda do próprio ícone, para ele se misturar ao cartão.
        val top = pixel(icon, 0.5f, 0.04f) ?: return null
        val side = pixel(icon, 0.04f, 0.5f) ?: return null
        if (Color.alpha(top) < 230 || Color.alpha(side) < 230 || !similar(top, side)) return null
        return Logo(icon, opaque(top))
    }

    private fun hiResIcon(context: Context, app: AppEntry): Drawable? {
        val pm = context.packageManager
        return try {
            val info = pm.getActivityInfo(app.component, 0)
            val res = pm.getResourcesForApplication(info.applicationInfo)
            res.getDrawableForDensity(info.iconResource, DisplayMetrics.DENSITY_XXXHIGH, null)
        } catch (e: Exception) {
            null
        } ?: try {
            pm.getActivityIcon(app.component)
        } catch (e: Exception) {
            null
        }
    }

    private fun pixel(drawable: Drawable, fx: Float, fy: Float): Int? {
        val size = 96
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val old = copy.copyBounds()
        copy.setBounds(0, 0, size, size)
        copy.draw(canvas)
        if (copy === drawable) drawable.bounds = old
        val color = bmp.getPixel((fx * (size - 1)).toInt(), (fy * (size - 1)).toInt())
        bmp.recycle()
        return color
    }

    private fun opaque(color: Int) = Color.rgb(Color.red(color), Color.green(color), Color.blue(color))

    private fun similar(a: Int, b: Int) =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) < 40

    /** Fundo do cartão na cor da logo; com foco ganha uma borda roxa bem visível. */
    fun cardBackground(context: Context, color: Int): Drawable {
        val d = context.resources.displayMetrics.density
        fun shape(stroke: Int, strokeColor: Int) = GradientDrawable().apply {
            cornerRadius = 20 * d
            setColor(color)
            if (stroke > 0) setStroke((stroke * d).toInt(), strokeColor)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(4, context.getColor(R.color.roxo_vivo)))
            addState(intArrayOf(), shape(1, 0x559B4DFF))
        }
    }
}
