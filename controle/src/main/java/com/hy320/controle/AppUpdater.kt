package com.hy320.controle

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * O app se atualiza sozinho: toda vez que abre, olha a última versão no GitHub e, se houver,
 * baixa e instala. Depois da primeira vez o Android instala sem perguntar (Android 12+).
 */
object AppUpdater {

    const val ACTION_STATUS = "com.hy320.controle.INSTALL_STATUS"
    private val io = Executors.newSingleThreadExecutor()
    private var lastCheck = 0L
    @Volatile private var busy = false

    private val base get() = "https://github.com/${BuildConfig.GITHUB_REPO}/releases/latest/download"

    fun check(activity: Activity, manual: Boolean, onMessage: (String) -> Unit) {
        val now = System.currentTimeMillis()
        if (busy || (!manual && now - lastCheck < 2 * 60 * 1000L)) return
        lastCheck = now
        busy = true
        if (manual) onMessage("Procurando atualização…")
        io.execute {
            try {
                val latest = JSONObject(get("$base/version.json")).optInt("versionCode")
                if (latest <= BuildConfig.VERSION_CODE) {
                    if (manual) activity.runOnUiThread { onMessage("O app já está na versão mais nova (v${BuildConfig.VERSION_CODE}) ✓") }
                    return@execute
                }
                if (!activity.packageManager.canRequestPackageInstalls()) {
                    activity.runOnUiThread { askPermission(activity) }
                    return@execute
                }
                activity.runOnUiThread { onMessage("Atualizando o app para a v$latest…") }
                val apk = File(activity.cacheDir, "controle.apk")
                download("$base/HY320-Controle.apk", apk)
                install(activity, apk)
            } catch (e: Exception) {
                if (manual) activity.runOnUiThread { onMessage("Não deu para atualizar agora: ${e.message ?: "sem internet"}") }
            } finally {
                busy = false
            }
        }
    }

    private fun askPermission(activity: Activity) {
        if (activity.isFinishing) return
        AlertDialog.Builder(activity)
            .setTitle("Atualizar sozinho")
            .setMessage("Para o app se atualizar sozinho, permita que ele instale atualizações (só uma vez). Na próxima tela, ative \"Permitir desta fonte\".")
            .setPositiveButton("Permitir") { _, _ ->
                activity.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
                )
                lastCheck = 0 // ao voltar para o app, tenta de novo
            }
            .setNegativeButton("Agora não", null)
            .show()
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 20000
        c.instanceFollowRedirects = true
        c.useCaches = false
        c.setRequestProperty("User-Agent", "HY320-Controle")
        if (c.responseCode != 200) throw IllegalStateException("servidor respondeu ${c.responseCode}")
        return c
    }

    private fun get(url: String): String = open(url).let { c -> c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() } }

    private fun download(url: String, target: File) {
        val c = open(url)
        try {
            c.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        } finally {
            c.disconnect()
        }
    }

    private fun install(activity: Activity, apk: File) {
        val installer = activity.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(activity.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("controle.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // O resultado volta para a própria tela do app: o Android reabre o app atualizado.
            val intent = Intent(activity, MainActivity::class.java).setAction(ACTION_STATUS)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            session.commit(PendingIntent.getActivity(activity, id, intent, flags).intentSender)
        }
    }

    /** Trata o resultado da instalação (chamado pela MainActivity). */
    fun handleStatus(activity: Activity, intent: Intent, onMessage: (String) -> Unit) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirm?.let { activity.startActivity(it) }
            }
            PackageInstaller.STATUS_SUCCESS -> onMessage("App atualizado para a v${BuildConfig.VERSION_CODE} ✓")
            Int.MIN_VALUE -> Unit
            else -> onMessage("Atualização não instalada: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "erro"}")
        }
    }
}
