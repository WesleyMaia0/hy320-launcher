package com.hy320.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ProgressBar
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/** Tela "Nova atualização": mostra o que mudou, e baixa e instala ao confirmar. */
class UpdateActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private var downloading = false

    private lateinit var install: TextView
    private lateinit var later: TextView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_update)
        current = WeakReference(this)

        val version = intent.getIntExtra(EXTRA_VERSION, 0)
        findViewById<TextView>(R.id.updVersion).text =
            "Versão v$version  ·  você está na v${BuildConfig.VERSION_CODE}"
        findViewById<TextView>(R.id.updNotes).text = intent.getStringExtra(EXTRA_NOTES).orEmpty()

        install = findViewById(R.id.btnInstall)
        later = findViewById(R.id.btnLater)
        progress = findViewById(R.id.updProgress)
        status = findViewById(R.id.updStatus)

        install.setOnClickListener { startDownload() }
        later.setOnClickListener { finish() }
        FocusAnim.attach(install, 1.08f)
        FocusAnim.attach(later, 1.08f)
        install.requestFocus()

        // O cartão entra crescendo suavemente.
        findViewById<View>(R.id.updCard).apply {
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
            animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(380L).setInterpolator(OvershootInterpolator(1.2f)).start()
        }
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        io.shutdown()
        super.onDestroy()
    }

    @Deprecated("Durante o download o Voltar é ignorado")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (!downloading) super.onBackPressed()
    }

    private fun startDownload() {
        val url = intent.getStringExtra(EXTRA_URL) ?: return
        downloading = true
        install.visibility = View.GONE
        later.visibility = View.GONE
        progress.visibility = View.VISIBLE
        status.visibility = View.VISIBLE
        progress.progress = 0
        status.text = "Baixando… 0%"

        io.execute {
            try {
                val apk = UpdateInstaller.download(this, url) { percent ->
                    runOnUiThread {
                        progress.progress = percent
                        status.text = "Baixando… $percent%"
                    }
                }
                runOnUiThread { status.text = "Instalando… a tela inicial vai reiniciar sozinha" }
                UpdateInstaller.install(this, apk)
            } catch (e: Exception) {
                runOnUiThread { showError(e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    private fun showError(message: String) {
        downloading = false
        status.text = "Não foi possível baixar: $message"
        progress.visibility = View.GONE
        install.text = "Tentar de novo"
        install.visibility = View.VISIBLE
        later.visibility = View.VISIBLE
        install.alpha = 0f
        install.animate().alpha(1f).setDuration(250L).setInterpolator(DecelerateInterpolator()).start()
        install.requestFocus()
    }

    /** Mostra a confirmação do Android por cima desta tela (e não da tela antiga do fabricante). */
    fun showSystemConfirmation(confirm: Intent) {
        status.text = "Confirme a instalação no aviso do Android"
        startActivity(confirm)
    }

    companion object {
        /** A tela de atualização aberta no momento, se houver. */
        @Volatile
        var current: WeakReference<UpdateActivity>? = null
            private set

        private const val EXTRA_VERSION = "version"
        private const val EXTRA_URL = "url"
        private const val EXTRA_NOTES = "notes"

        fun intent(context: Context, release: Updater.Release): Intent =
            Intent(context, UpdateActivity::class.java)
                .putExtra(EXTRA_VERSION, release.versionCode)
                .putExtra(EXTRA_URL, release.apkUrl)
                .putExtra(EXTRA_NOTES, release.notes)
    }
}
