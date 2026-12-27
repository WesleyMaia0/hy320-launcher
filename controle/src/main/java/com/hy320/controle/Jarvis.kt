package com.hy320.controle

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.text.Normalizer

/**
 * Reconhecimento de voz do app, sem a janela do Google: mostra ao vivo o que está ouvindo.
 * - [listenOnce]: botão Falar (uma frase).
 * - [startContinuous]: Modo assistente (fica ouvindo; só age quando ouve o nome, ex.: "Jarvis").
 */
class Jarvis(private val context: Context, private val events: Events) {

    interface Events {
        fun onHearing(text: String)          // texto parcial (só quando é com a gente)
        fun onLevel(rmsDb: Float)
        fun onCommand(text: String)          // frase final para executar
        fun onNothingHeard()                 // botão Falar e não ouviu nada
        fun onState(listening: Boolean)
    }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var once = false
    private var paused = false
    private var hearingUs = false

    var continuous = false
        private set
    var name = "Jarvis"

    val available get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun listenOnce() {
        once = true
        hearingUs = true
        cancelCurrent()
        start()
    }

    fun startContinuous() {
        continuous = true
        paused = false
        start()
    }

    fun stop() {
        continuous = false
        once = false
        main.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        events.onState(false)
    }

    /** Para de ouvir enquanto o projetor responde (para não ouvir a própria voz). */
    fun pause() {
        paused = true
        main.removeCallbacksAndMessages(null)
        cancelCurrent()
    }

    fun resume() {
        paused = false
        if (continuous) again(300)
    }

    private fun cancelCurrent() {
        try {
            recognizer?.cancel()
        } catch (e: Exception) {
        }
    }

    /** Palavras que o reconhecimento deve preferir (nomes dos apps do projetor + comandos). */
    var hints: List<String> = emptyList()

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        // Espera a pessoa terminar a frase (não corta no meio de "abrir… Netflix").
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
        .apply {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(
                    (listOf(name, "abrir", "tocar", "pesquisar", "YouTube", "Netflix", "HDMI", "volume", "pausa",
                        "assistir mais tarde", "voltar", "início") + hints).distinct().take(100)
                ))
            }
        }

    private fun start() {
        if (paused && !once) return
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        if (!once) hearingUs = false
        try {
            r.startListening(intent())
        } catch (e: Exception) {
            again(1000)
        }
    }

    private fun again(delay: Long) {
        if (!continuous || paused) return
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ start() }, delay)
    }

    /** O nome do assistente aparece na frase? Aceita jeitos parecidos de falar "Jarvis". */
    fun mentionsName(text: String): Boolean {
        val t = normalize(text)
        val n = normalize(name)
        if (n.isEmpty()) return true
        val variants = mutableListOf(n)
        if (n == "jarvis") variants += listOf("jarves", "jarbas", "javis", "djarvis", "jervis")
        return variants.any { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(t) }
    }

    /** Todas as opções do que ouviu na última frase (o projetor escolhe a que faz mais sentido). */
    var alternatives: List<String> = emptyList()
        private set

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = events.onState(true)
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) {
            if (hearingUs) events.onLevel(rmsdB)
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = events.onState(false)
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isBlank()) return
            if (once || mentionsName(text)) {
                hearingUs = true
                events.onHearing(text)
            }
        }

        override fun onResults(results: Bundle?) {
            val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            alternatives = texts
            if (once) {
                once = false
                val text = texts.firstOrNull()
                if (text.isNullOrBlank()) events.onNothingHeard() else events.onCommand(text)
            } else {
                texts.firstOrNull { mentionsName(it) }?.let { events.onCommand(it) }
            }
            again(200)
        }

        override fun onError(error: Int) {
            events.onState(false)
            if (once) {
                once = false
                events.onNothingHeard()
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                stop()
                return
            }
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) cancelCurrent()
            again(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) 150 else 800)
        }
    }

    companion object {
        fun normalize(s: String): String =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
                .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    }
}
