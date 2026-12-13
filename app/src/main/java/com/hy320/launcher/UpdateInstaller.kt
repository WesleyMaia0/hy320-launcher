package com.hy320.launcher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Download e instalação do APK de atualização. Chamar fora da thread principal. */
object UpdateInstaller {

    /**
     * Até quando o Guardião pode confirmar sozinho o aviso "Instalar" do Android.
     * Só é ligado quando a pessoa clica em "Instalar agora" na nossa tela.
     */
    @Volatile
    var autoConfirmUntil = 0L

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.useCaches = false
        conn.setRequestProperty("User-Agent", "HY320-Launcher")
        conn.setRequestProperty("Cache-Control", "no-cache")
        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            conn.disconnect()
            throw IOException("servidor respondeu $code")
        }
        return conn
    }

    fun httpGet(url: String): String {
        val conn = open(url)
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Baixa um arquivo qualquer (fotos do protetor de tela). */
    fun downloadTo(url: String, target: File) {
        val conn = open(url)
        try {
            conn.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
    }

    /** Baixa o APK informando o progresso (0 a 100). */
    fun download(context: Context, url: String, onProgress: (Int) -> Unit): File {
        val target = File(context.cacheDir, "update.apk")
        val conn = open(url)
        try {
            val total = conn.contentLengthLong
            var done = 0L
            var lastPercent = -1
            conn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        onProgress(100)
        return target
    }

    fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Se o Android permitir, instala sem a janela do sistema.
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        autoConfirmUntil = System.currentTimeMillis() + 3 * 60 * 1000L
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("update.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            // Resultado entregue a uma tela (e não a um broadcast): o Android deixa ela abrir
            // a HY320 Home logo depois da atualização, sem cair na tela do fabricante.
            val callback = PendingIntent.getActivity(
                context, sessionId,
                Intent(context, InstallStatusActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags,
            )
            session.commit(callback.intentSender)
        }
    }
}
