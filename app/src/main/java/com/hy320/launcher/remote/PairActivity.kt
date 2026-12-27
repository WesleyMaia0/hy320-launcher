package com.hy320.launcher.remote

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.hy320.launcher.R
import java.lang.ref.WeakReference

/** Mostra NA TELA do projetor o código que o celular/computador precisa digitar para ser liberado. */
class PairActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        render(intent)
    }

    private fun render(intent: Intent) {
        val d = resources.displayMetrics.density
        val code = intent.getStringExtra(EXTRA_CODE).orEmpty()
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(R.drawable.update_card_bg)
            setPadding((40 * d).toInt(), (32 * d).toInt(), (40 * d).toInt(), (32 * d).toInt())
        }
        fun text(value: String, size: Float, color: Int, bold: Boolean = false, top: Int = 0) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                gravity = Gravity.CENTER
                if (bold) typeface = Typeface.DEFAULT_BOLD
                setPadding(0, (top * d).toInt(), 0, 0)
            }
        box.addView(text("Liberar controle pela rede", 22f, getColor(R.color.branco), bold = true))
        box.addView(text("\"$name\" quer controlar o projetor.\nDigite este código nele:", 16f, getColor(R.color.branco_70), top = 8))
        box.addView(text(code.toCharArray().joinToString("  "), 64f, getColor(R.color.branco), bold = true, top = 12).apply {
            letterSpacing = 0.1f
        })
        box.addView(text("Vale por 2 minutos · aperte Voltar para recusar", 13f, getColor(R.color.branco_70), top = 8))
        val dim = android.widget.FrameLayout(this).apply {
            setBackgroundColor(0xCC0A0414.toInt())
            addView(box, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ))
        }
        setContentView(dim)

        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ finish() }, 2 * 60 * 1000L)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_CODE = "code"
        private const val EXTRA_NAME = "name"
        private var current: WeakReference<PairActivity>? = null

        fun show(context: Context, code: String, name: String): Boolean = try {
            context.startActivity(
                Intent(context, PairActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_CODE, code)
                    .putExtra(EXTRA_NAME, name)
            )
            true
        } catch (e: Exception) {
            false
        }

        fun close() {
            current?.get()?.finish()
        }
    }
}
