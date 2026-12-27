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
    @Volatile private var statusSeen = true
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    private val base get() = "https://github.com/${BuildConfig.GITHUB_REPO}/releases/latest/download"

    /** Etapas da atualização, para a tela mostrar sempre o que está acontecendo. */
    sealed class Step {
        object Checking : Step()
        object UpToDate : Step()
        class Downloading(val version: Int, val percent: Int) : Step()
        class Installing(val version: Int) : Step()
        object NeedsPermission : Step()
        class Failed(val reason: String) : Step()
    }

    fun check(activity: Activity, manual: Boolean, onStep: (Step) -> Unit) {
        val now = System.currentTimeMillis()
        if (busy || (!manual && now - lastCheck < 2 * 60 * 1000L)) return
        lastCheck = now
        busy = true
        fun step(s: Step) = activity.runOnUiThread { onStep(s) }
        step(Step.Checking)
        io.execute {
            try {
                val latest = JSONObject(get("$base/version.json")).optInt("versionCode")
                if (latest <= BuildConfig.VERSION_CODE) {
                    step(Step.UpToDate)
                    return@execute
                }
                if (!activity.packageManager.canRequestPackageInstalls()) {
                    step(Step.NeedsPermission)
                    activity.runOnUiThread { askPermission(activity) }
                    return@execute
                }
                step(Step.Downloading(latest, 0))
                val apk = File(activity.cacheDir, "controle.apk")
                download("$base/HY320-Controle.apk", apk) { step(Step.Downloading(latest, it)) }
                step(Step.Installing(latest))
                install(activity, apk)
            } catch (e: Exception) {
                step(Step.Failed(e.message ?: "sem internet"))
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

    private fun download(url: String, target: File, onPercent: (Int) -> Unit) {
        val c = open(url)
        try {
            val total = c.contentLengthLong
            var done = 0L
            var shown = -1
            c.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != shown && pct % 10 == 0) {
                            shown = pct
                            onPercent(pct)
                        }
                    }
                }
            }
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
            statusSeen = false
            session.commit(PendingIntent.getActivity(activity, id, intent, flags).intentSender)
        }
        // Alguns celulares (Xiaomi/Poco/Redmi) seguram a instalação sem avisar nada.
        // Se em 15 segundos o Android não respondeu, abre a tela normal de instalação.
        main.postDelayed({
            if (!statusSeen && !activity.isFinishing) openInstaller(activity)
        }, 15_000)
    }

    /** Plano B: a tela "Instalar atualização" do próprio Android (funciona em qualquer celular). */
    fun openInstaller(activity: Activity) {
        statusSeen = true
        val apk = File(activity.cacheDir, "controle.apk")
        if (!apk.exists() || apk.length() == 0L) return
        try {
            @Suppress("DEPRECATION")
            val intent = Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(ApkProvider.uri(activity.packageName), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            activity.startActivity(intent)
        } catch (e: Exception) {
            try {
                activity.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(ApkProvider.uri(activity.packageName), "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            } catch (e2: Exception) {
            }
        }
    }

    /** Trata o resultado da instalação (chamado pela MainActivity). */
    fun handleStatus(activity: Activity, intent: Intent, onMessage: (String) -> Unit) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)
        if (status != Int.MIN_VALUE) statusSeen = true
        when (status) {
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
            PackageInstaller.STATUS_FAILURE_ABORTED -> onMessage("Atualização cancelada. Toque em ⟳ para tentar de novo.")
            else -> {
                // O celular recusou a instalação silenciosa: usa a tela normal de instalação.
                onMessage("Abrindo a instalação da atualização…")
                openInstaller(activity)
            }
        }
    }
}
