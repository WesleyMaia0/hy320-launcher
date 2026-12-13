package com.hy320.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.TextView
import java.util.concurrent.Executors

/** Protetor de tela da HY320 Home: fotos passando devagar, com relógio. */
class PhotoDream : DreamService() {

    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var photos: List<Uri> = emptyList()
    private var index = 0
    private var showingA = true

    private lateinit var imageA: ImageView
    private lateinit var imageB: ImageView

    private val next = object : Runnable {
        override fun run() {
            showNext()
            handler.postDelayed(this, SLIDE_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Interativo: a tecla que acorda o projetor chega aqui, e o protetor abre a HY320 Home
        // antes de fechar (ele está na tela, então o Android deixa). Assim não cai no CPTP.
        isInteractive = true
        isFullscreen = true
        setContentView(R.layout.dream_photos)
        imageA = findViewById(R.id.dreamA)
        imageB = findViewById(R.id.dreamB)

        io.execute {
            val list = PhotoSource.all(this).shuffled()
            handler.post {
                photos = list
                if (list.isEmpty()) {
                    findViewById<TextView>(R.id.dreamHint).visibility = View.VISIBLE
                } else {
                    handler.post(next)
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_UP) wakeToHome()
        return true
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action == android.view.MotionEvent.ACTION_UP) wakeToHome()
        return true
    }

    private var leaving = false

    private fun wakeToHome() {
        if (leaving) return
        leaving = true
        try {
            startActivity(
                android.content.Intent(this, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (e: Exception) {
            // Se não der para abrir, só fecha o protetor.
        }
        finish()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        io.shutdown()
        super.onDetachedFromWindow()
    }

    private fun showNext() {
        if (photos.isEmpty() || io.isShutdown) return
        val uri = photos[index % photos.size]
        index++
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        io.execute {
            val bitmap = decode(uri, width, height) ?: return@execute
            handler.post { crossfade(bitmap) }
        }
    }

    /** Troca a foto com fade e um zoom lento (efeito "Ken Burns"). */
    private fun crossfade(bitmap: Bitmap) {
        val incoming = if (showingA) imageB else imageA
        val outgoing = if (showingA) imageA else imageB
        showingA = !showingA

        incoming.setImageBitmap(bitmap)
        incoming.alpha = 0f
        incoming.scaleX = 1f
        incoming.scaleY = 1f
        incoming.bringToFront()
        findViewById<View>(R.id.dreamOverlay).bringToFront()
        incoming.animate().alpha(1f).setDuration(FADE_MS).start()
        incoming.animate().scaleX(1.08f).scaleY(1.08f)
            .setDuration(SLIDE_MS + FADE_MS).setInterpolator(LinearInterpolator()).start()
        outgoing.animate().alpha(0f).setDuration(FADE_MS).withEndAction { outgoing.setImageDrawable(null) }.start()
    }

    /** Lê a foto já reduzida para o tamanho da tela (economiza memória). */
    private fun decode(uri: Uri, width: Int, height: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val SLIDE_MS = 10_000L
        const val FADE_MS = 1_500L
    }
}
