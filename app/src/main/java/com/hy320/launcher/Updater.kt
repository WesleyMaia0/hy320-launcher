package com.hy320.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Verifica se há versão nova: lê o version.json do último Release do GitHub
 * (endereço de download, sem o limite de consultas da API).
 * Quando há, avisa por [onAvailable]; quem baixa e instala é a [UpdateActivity].
 */
class Updater(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onAvailable: (Release, Boolean) -> Unit,
) {
    /** Uma versão publicada no GitHub. */
    data class Release(val versionCode: Int, val apkUrl: String, val notes: String)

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
                val info = JSONObject(
                    UpdateInstaller.httpGet("https://github.com/$repo/releases/latest/download/version.json")
                )
                val latest = info.optInt("versionCode", 0)
                val apk = info.optString("apk")
                when {
                    latest <= BuildConfig.VERSION_CODE -> {
                        if (manual) post("Você já está na versão mais nova (v${BuildConfig.VERSION_CODE})")
                    }
                    apk.isEmpty() -> {
                        if (manual) post("A versão v$latest não tem APK")
                    }
                    else -> {
                        val release = Release(
                            versionCode = latest,
                            apkUrl = "https://github.com/$repo/releases/download/v$latest/$apk",
                            notes = info.optString("notes").ifBlank { "Melhorias e correções." },
                        )
                        main.post { onAvailable(release, manual) }
                    }
                }
            } catch (e: Exception) {
                if (manual) post("Não foi possível verificar: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false
            }
        }
    }

    private fun post(message: String) {
        main.post { onStatus(message) }
    }
}
