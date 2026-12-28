package com.hy320.launcher.remote

import android.app.Instrumentation
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.tv.TvContract
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import com.hy320.launcher.Actions
import com.hy320.launcher.AppEntry
import com.hy320.launcher.AppRepository
import com.hy320.launcher.CalendarActivity
import com.hy320.launcher.DefaultHome
import com.hy320.launcher.HdmiLauncher
import com.hy320.launcher.MainActivity
import com.hy320.launcher.SettingsActivity
import java.net.URLEncoder

/**
 * O que o projetor sabe fazer quando recebe um comando pela rede.
 * Abrir apps funciona mesmo com outro app na tela porque a HY320 Home é a tela inicial padrão
 * (o Android deixa a tela inicial abrir apps). Volume e play/pausa funcionam sempre.
 */
class RemoteCommands(private val context: Context) {

    class Result(val ok: Boolean, val message: String)

    private val audio = context.getSystemService(AudioManager::class.java)
    private var appsCache: List<AppEntry> = emptyList()
    private var appsAt = 0L

    fun apps(): List<AppEntry> {
        val now = SystemClock.elapsedRealtime()
        if (appsCache.isEmpty() || now - appsAt > 60_000) {
            appsCache = AppRepository(context).loadApps()
            appsAt = now
        }
        return appsCache
    }

    fun invalidateApps() {
        appsCache = emptyList()
    }

    // ---------- Abrir coisas ----------

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }

    private fun startFirst(intents: List<Intent>) = intents.any { start(it) }

    private fun blockedHint() =
        if (DefaultHome.isDefault(context)) "" else " (abra a HY320 Home uma vez e confirme como tela inicial)"

    fun home(): Result {
        val ok = start(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        return Result(ok, if (ok) "Voltando para o início" else "Não consegui abrir o início" + blockedHint())
    }

    fun open(app: AppEntry): Result {
        val intent = Intent(Intent.ACTION_MAIN).setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val ok = start(intent)
        return Result(ok, if (ok) "Abrindo ${app.label}" else "Não consegui abrir ${app.label}" + blockedHint())
    }

    fun openPackage(pkg: String): Result {
        val app = apps().firstOrNull { it.packageName == pkg } ?: return Result(false, "App não encontrado")
        return open(app)
    }

    private fun firstInstalled(packages: List<String>) = packages.firstNotNullOfOrNull { p -> apps().firstOrNull { it.packageName == p } }

    fun youtube(): Result = firstInstalled(Actions.YOUTUBE_PACKAGES)?.let { open(it) } ?: Result(false, "O YouTube não está instalado")

    fun netflix(): Result = firstInstalled(Actions.NETFLIX_PACKAGES)?.let { open(it) } ?: Result(false, "A Netflix não está instalada")

    fun hdmi(): Result {
        val inputs = HdmiLauncher.hdmiInputs(context)
        for (input in inputs) {
            if (start(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id)))) {
                return Result(true, "Abrindo ${input.loadLabel(context)}")
            }
        }
        val vendor = HdmiLauncher.findVendorApp(apps()) ?: return Result(false, "Não achei a entrada HDMI")
        val r = open(vendor)
        return Result(r.ok, if (r.ok) "Abrindo HDMI" else r.message)
    }

    fun searchYoutube(query: String): Result {
        val q = query.trim()
        if (q.isEmpty()) return youtube()
        // O YouTube da TV ignora pesquisas vindas de fora: a HY320 Home mostra os resultados
        // numa tela própria e o vídeo escolhido abre direto no YouTube.
        if (YoutubeResultsActivity.show(context, q)) return Result(true, "Pesquisando \"$q\" no YouTube. Escolha o vídeo na tela")
        val pkg = firstInstalled(Actions.YOUTUBE_PACKAGES)?.packageName
        val web = "https://www.youtube.com/results?search_query=${URLEncoder.encode(q, "UTF-8")}"
        val attempts = buildList {
            if (pkg != null) {
                // O link de resultados primeiro: o YouTube da TV às vezes aceita a "pesquisa" e ignora.
                add(Intent(Intent.ACTION_VIEW, Uri.parse(web)).setPackage(pkg))
                add(Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(SearchManager.QUERY, q))
            }
            add(Intent(Intent.ACTION_VIEW, Uri.parse(web)))
        }
        return if (startFirst(attempts)) Result(true, "Pesquisando \"$q\" no YouTube")
        else Result(false, "Não consegui abrir o YouTube" + blockedHint())
    }

    /**
     * "Tocar X": acha o primeiro vídeo da pesquisa e já abre tocando no YouTube.
     * Se não der para descobrir o vídeo, abre a tela de resultados.
     */
    fun playYoutube(query: String): Result {
        val q = query.trim()
        if (q.isEmpty()) return youtube()
        val id = try {
            firstVideoId(q)
        } catch (e: Exception) {
            null
        } ?: return searchYoutube(q)
        val pkg = firstInstalled(Actions.YOUTUBE_PACKAGES)?.packageName
        val url = Uri.parse("https://www.youtube.com/watch?v=$id")
        val attempts = buildList {
            if (pkg != null) add(Intent(Intent.ACTION_VIEW, url).setPackage(pkg))
            add(Intent(Intent.ACTION_VIEW, url))
        }
        return if (startFirst(attempts)) Result(true, "Tocando \"$q\" no YouTube") else searchYoutube(q)
    }

    private fun firstVideoId(query: String): String? {
        val address = "https://www.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}&hl=pt-BR&gl=BR"
        val c = java.net.URL(address).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 5000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
        c.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9")
        c.setRequestProperty("Cookie", "CONSENT=YES+1")
        val html = try {
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
        // "videoRenderer" pula anúncios e playlists: pega o primeiro vídeo de verdade.
        Regex("\"videoRenderer\":\\{\"videoId\":\"([\\w-]{11})\"").find(html)?.let { return it.groupValues[1] }
        return Regex("\"videoId\":\"([\\w-]{11})\"").find(html)?.groupValues?.get(1)
    }

    fun searchNetflix(query: String): Result {
        val q = query.trim()
        val pkg = firstInstalled(Actions.NETFLIX_PACKAGES)?.packageName ?: return Result(false, "A Netflix não está instalada")
        if (q.isEmpty()) return netflix()
        val attempts = listOf(
            Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(SearchManager.QUERY, q),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.netflix.com/search?q=${URLEncoder.encode(q, "UTF-8")}")).setPackage(pkg),
        )
        return if (startFirst(attempts)) Result(true, "Pesquisando \"$q\" na Netflix") else netflix()
    }

    fun settings(): Result = Result(start(Intent(context, SettingsActivity::class.java)), "Abrindo configurações")

    fun calendar(): Result = Result(start(Intent(context, CalendarActivity::class.java)), "Abrindo o calendário")

    // ---------- Som e mídia (funcionam em qualquer app) ----------

    fun media(action: String): Result {
        val (code, label) = when (action) {
            "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Play/pausa"
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY to "Continuando"
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE to "Pausado"
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT to "Próximo"
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Anterior"
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP to "Parado"
            "rewind" -> KeyEvent.KEYCODE_MEDIA_REWIND to "Voltando"
            "forward" -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to "Avançando"
            else -> return Result(false, "Comando de mídia desconhecido")
        }
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        return Result(true, label)
    }

    fun volume(action: String): Result {
        val stream = AudioManager.STREAM_MUSIC
        val flags = AudioManager.FLAG_SHOW_UI
        when {
            action == "up" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, flags)
            action == "down" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, flags)
            action == "mute" -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_TOGGLE_MUTE, flags)
            action.startsWith("set:") -> {
                val percent = action.removePrefix("set:").toIntOrNull()?.coerceIn(0, 100) ?: return Result(false, "Volume inválido")
                val max = audio.getStreamMaxVolume(stream)
                audio.setStreamVolume(stream, Math.round(percent / 100f * max), flags)
            }
            else -> return Result(false, "Comando de volume desconhecido")
        }
        return Result(true, "Volume ${volumePercent()}%")
    }

    fun volumePercent(): Int {
        val stream = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        return Math.round(audio.getStreamVolume(stream) * 100f / max)
    }

    // ---------- Setas (só nas telas da HY320 Home) ----------

    fun key(name: String): Result {
        val code = when (name) {
            "up" -> KeyEvent.KEYCODE_DPAD_UP
            "down" -> KeyEvent.KEYCODE_DPAD_DOWN
            "left" -> KeyEvent.KEYCODE_DPAD_LEFT
            "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "ok" -> KeyEvent.KEYCODE_DPAD_CENTER
            "back" -> KeyEvent.KEYCODE_BACK
            else -> return Result(false, "Tecla desconhecida")
        }
        return try {
            // O Android só deixa um app "apertar teclas" nas próprias telas.
            Instrumentation().sendKeyDownUpSync(code)
            Result(true, "")
        } catch (e: SecurityException) {
            Result(false, "Dentro de outros apps as setas só funcionam pelo controle ou pelo app Android (Bluetooth)")
        } catch (e: Exception) {
            Result(false, "Não foi possível enviar a tecla")
        }
    }
}
