package com.hy320.launcher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Atualização pelo GitHub: lê o version.json do último Release e, se o número
 * da versão for maior que o instalado, baixa o APK e instala.
 */
class Updater(
    private val context: Context,
    private val onStatus: (String) -> Unit,
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var busy = false

    /** Momento da última verificação (para não consultar o GitHub sem necessidade). */
    @Volatile
    var lastCheckAt = 0L
        private set

    fun check(manual: Boolean) {
        if (busy) return
        lastCheckAt = System.currentTimeMillis()
        val repo = BuildConfig.GITHUB_REPO
        if (repo.startsWith("OWNER/")) {
            if (manual) post("Atualização automática ainda não configurada")
            return
        }
        busy = true
        if (manual) post("Verificando atualizações…")

        executor.execute {
            try {
                // Arquivo publicado junto com cada Release; o endereço de download
                // do GitHub não tem o limite de 60 consultas/hora da API.
                val info = JSONObject(httpGet("https://github.com/$repo/releases/latest/download/version.json"))
                val latest = info.optInt("versionCode", 0)
                if (latest <= BuildConfig.VERSION_CODE) {
                    if (manual) post("Você já está na versão mais nova (v${BuildConfig.VERSION_CODE})")
                    return@execute
                }

                val apkName = info.optString("apk")
                if (apkName.isEmpty()) {
                    if (manual) post("A versão v$latest não tem APK")
                    return@execute
                }
                val url = "https://github.com/$repo/releases/download/v$latest/$apkName"

                post("Baixando versão v$latest…")
                val apk = File(context.cacheDir, "update.apk")
                download(url, apk)

                post("Instalando versão v$latest…")
                install(apk)
            } catch (e: Exception) {
                if (manual) post("Não foi possível atualizar: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false
            }
        }
    }

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.useCaches = false
        conn.setRequestProperty("User-Agent", "HY320-Launcher")
        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            conn.disconnect()
            throw IOException("servidor respondeu $code")
        }
        return conn
    }

    private fun httpGet(url: String): String {
        val conn = open(url)
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun download(url: String, target: File) {
        val conn = open(url)
        try {
            conn.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
    }

    private fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Se o Android permitir, instala sem pedir confirmação; senão, mostra "Instalar?".
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("update.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val callback = PendingIntent.getBroadcast(
                context, sessionId, Intent(context, InstallResultReceiver::class.java), flags
            )
            session.commit(callback.intentSender)
        }
    }

    private fun post(message: String) {
        main.post { onStatus(message) }
    }
}
