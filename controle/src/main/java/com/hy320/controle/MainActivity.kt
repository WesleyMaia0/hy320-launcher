package com.hy320.controle

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.util.Locale

/** Tela do controle no celular. Cada botão manda a tecla na hora em que o dedo encosta. */
@SuppressLint("MissingPermission", "ClickableViewAccessibility")
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var typeField: EditText
    private var mouseMode = false
    private var lastTyped = ""
    private var warnedAt = 0L
    private var pendingBond: BluetoothDevice? = null
    private lateinit var voiceReply: TextView
    private lateinit var jarvisButton: ImageButton
    private lateinit var robotGlow: View
    private var robotPulse: android.animation.Animator? = null
    private var youtubeMode = false
    private var watchLaterRunning = false
    private val prefs by lazy { getSharedPreferences("controle", Context.MODE_PRIVATE) }
    private lateinit var jarvis: Jarvis
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // As setas diminuem sozinhas para caber em telas menores (sem cortar).
        val dpad = findViewById<View>(R.id.dpad)
        (dpad.parent as View).addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val size = 300 * resources.displayMetrics.density
            val scale = minOf(1f, v.width / size, v.height / size)
            if (dpad.scaleX != scale) {
                dpad.scaleX = scale
                dpad.scaleY = scale
            }
        }
        status = findViewById(R.id.status)
        typeField = findViewById(R.id.typeField)

        // Setas e OK: teclado (o projetor repete sozinho enquanto o dedo segura).
        hold(R.id.up, { Hid.keyDown(Hid.KEY_UP) }, { Hid.keyUp() })
        hold(R.id.down, { Hid.keyDown(Hid.KEY_DOWN) }, { Hid.keyUp() })
        hold(R.id.left, { Hid.keyDown(Hid.KEY_LEFT) }, { Hid.keyUp() })
        hold(R.id.right, { Hid.keyDown(Hid.KEY_RIGHT) }, { Hid.keyUp() })
        hold(R.id.ok, { Hid.keyDown(Hid.KEY_ENTER) }, { Hid.keyUp() })

        // Botões de controle remoto.
        consumer(R.id.back, Hid.BACK)
        consumer(R.id.home, Hid.HOME)
        consumer(R.id.menu, Hid.MENU)
        consumer(R.id.volDown, Hid.VOL_DOWN)
        consumer(R.id.volUp, Hid.VOL_UP)
        consumer(R.id.mute, Hid.MUTE)
        consumer(R.id.play, Hid.PLAY_PAUSE)
        consumer(R.id.btnPower, Hid.POWER)

        findViewById<View>(R.id.keyboard).setOnClickListener { toggleKeyboard() }
        findViewById<View>(R.id.mode).setOnClickListener { toggleMouse() }
        // Só aparece "toque para conectar" quando o Bluetooth não está ligado ao projetor.
        status.setOnClickListener { if (Hid.state != Hid.State.CONNECTED) pickDevice() }
        findViewById<View>(R.id.btnLater).setOnClickListener { watchLater() }
        setupMouse()
        setupTyping()
        setupVoice()
        listOf(R.id.btnTalk, R.id.btnJarvis, R.id.btnYtMic, R.id.btnLater, R.id.btnUpdate, R.id.btnSettings,
            R.id.keyboard, R.id.mode).forEach { springy(findViewById(it)) }
        showWhatsNew()

        Hid.onChange = { updateStatus() }
        registerSystem(bondReceiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED))
        registerSystem(adapterReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        updateStatus()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == AppUpdater.ACTION_STATUS) {
            AppUpdater.handleStatus(this, intent) { message ->
                val ok = message.contains("✓")
                val opening = message.startsWith("Abrindo")
                showAssistant(
                    when { ok -> OrbView.Mode.DONE; opening -> OrbView.Mode.WORKING; else -> OrbView.Mode.ERROR },
                    when { ok -> "Concluído ✓"; opening -> "Atualizando o app…"; else -> "Não consegui" },
                    if (opening) "Toque em Atualizar (ou Instalar) na próxima tela" else message,
                )
                hideLater(5000)
                findViewById<TextView>(R.id.appVersion).text = "App v${BuildConfig.VERSION_CODE}" + if (ok) " · atualizado ✓" else ""
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (ensurePermissions()) startBluetooth()
        // Toda vez que o app abre, ele confere se há versão nova no GitHub e se atualiza sozinho.
        checkUpdate(manual = false)
    }

    override fun onStop() {
        // Jarvis só ouve com o app aberto (economiza bateria e respeita a privacidade).
        if (jarvis.continuous) {
            jarvis.stop()
            updateJarvisButton()
        }
        super.onStop()
    }

    override fun onDestroy() {
        tts?.shutdown()
        unregisterReceiver(bondReceiver)
        unregisterReceiver(adapterReceiver)
        if (isFinishing) Hid.stop()
        Hid.onChange = null
        super.onDestroy()
    }

    // ---------- Permissões e Bluetooth ----------

    private fun neededPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun ensurePermissions(): Boolean {
        val missing = neededPermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return true
        requestPermissions(missing.toTypedArray(), REQUEST_PERMS)
        return false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC || requestCode == REQUEST_MIC_TALK) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                if (requestCode == REQUEST_MIC) toggleJarvis() else talk()
            } else {
                toast("Sem o microfone o assistente não consegue ouvir")
            }
            return
        }
        if (requestCode != REQUEST_PERMS) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            startBluetooth()
        } else {
            status.text = "Sem permissão de Bluetooth: toque para tentar de novo"
            status.setOnClickListener { if (ensurePermissions()) startBluetooth() }
        }
    }

    private fun startBluetooth() {
        val adapter = Hid.adapter(this)
        if (adapter == null) {
            status.text = "Este celular não tem Bluetooth"
            return
        }
        if (!adapter.isEnabled) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE)
            return
        }
        Hid.start(this)
    }

    @Deprecated("Activity simples, sem AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ENABLE && resultCode == RESULT_OK) Hid.start(this)
    }

    // ---------- Voz e Wi-Fi ----------

    private lateinit var assistant: View
    private lateinit var assistantState: TextView
    private lateinit var assistantText: TextView
    private lateinit var orb: OrbView
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val hideAssistant = Runnable { animateAssistant(false) }

    private fun setupVoice() {
        Net.init(this)
        voiceReply = findViewById(R.id.voiceReply)
        jarvisButton = findViewById(R.id.btnJarvis)
        assistant = findViewById(R.id.assistant)
        assistantState = findViewById(R.id.assistantState)
        assistantText = findViewById(R.id.assistantText)
        orb = findViewById(R.id.orb)
        jarvis = Jarvis(this, voiceEvents)
        jarvis.name = Net.wake
        robotGlow = findViewById(R.id.robotGlow)
        findViewById<View>(R.id.btnTalk).setOnClickListener { talk() }
        findViewById<View>(R.id.btnYtMic).setOnClickListener { talk(youtube = true) }
        jarvisButton.setOnClickListener { toggleJarvis() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<View>(R.id.btnUpdate).setOnClickListener { checkUpdate(manual = true) }
        findViewById<TextView>(R.id.appVersion).text = "App v${BuildConfig.VERSION_CODE}"
        tts = TextToSpeech(this) { st ->
            ttsReady = st == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale("pt", "BR")
                chooseVoice()
                tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        ui.post { jarvis.resume() }
                    }
                    @Deprecated("API antiga")
                    override fun onError(utteranceId: String?) {
                        ui.post { jarvis.resume() }
                    }
                })
            }
        }
        updateJarvisButton()
        // Usa o nome do assistente salvo no projetor (pode ter sido trocado pelo site).
        // Ao abrir: confirma o projetor (aprende o código do controle) ou procura sozinho no Wi-Fi.
        if (Net.known) Net.call("/api/info", null) { code, json ->
            if (code == 200) applyWake(json.optString("wake"))
            loadVoiceHints()
        } else Net.refreshLocal()
    }

    private val voiceEvents = object : Jarvis.Events {
        override fun onHearing(text: String) = showAssistant(OrbView.Mode.LISTENING, "Ouvindo…", text)
        override fun onLevel(rmsDb: Float) = orb.setLevel(rmsDb)
        override fun onCommand(text: String) {
            if (youtubeMode) {
                youtubeMode = false
                searchYoutube(text)
            } else {
                say(text)
            }
        }
        override fun onNothingHeard() {
            showAssistant(OrbView.Mode.ERROR, "Não ouvi nada", "Toque em Falar e fale perto do celular")
            hideLater()
        }
        override fun onState(listening: Boolean) {
            if (jarvis.continuous) robotGlow.alpha = if (listening) 1f else 0.5f
        }
    }

    // O "símbolo de IA" no topo da tela: Ouvindo → Fazendo → Concluído.
    private fun showAssistant(mode: OrbView.Mode, state: String, text: String) {
        ui.removeCallbacks(hideAssistant)
        orb.mode = mode
        assistantState.text = state
        assistantState.setTextColor(
            when (mode) {
                OrbView.Mode.LISTENING -> 0xFFB26BFF.toInt()
                OrbView.Mode.WORKING -> 0xFF5CC8FF.toInt()
                OrbView.Mode.DONE -> 0xFF7CFFB2.toInt()
                OrbView.Mode.ERROR -> 0xFFFF8FB8.toInt()
            }
        )
        assistantText.text = text
        animateAssistant(true)
    }

    private fun animateAssistant(show: Boolean) {
        if (show && assistant.visibility == View.VISIBLE && assistant.alpha == 1f) return
        if (show) {
            assistant.visibility = View.VISIBLE
            assistant.alpha = 0f
            assistant.scaleX = 0.85f
            assistant.scaleY = 0.85f
            assistant.translationY = -30f
            assistant.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(220)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).withEndAction(null).start()
        } else {
            assistant.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).translationY(-30f).setDuration(200)
                .withEndAction { assistant.visibility = View.GONE }.start()
        }
    }

    private fun hideLater(delay: Long = 3500) {
        ui.removeCallbacks(hideAssistant)
        ui.postDelayed(hideAssistant, delay)
    }

    private fun failAssistant(message: String) {
        showAssistant(OrbView.Mode.ERROR, "Não consegui", message)
        voiceReply.text = message
        hideLater(5000)
        jarvis.resume()
    }

    private fun micAllowed(request: Int): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), request)
        return false
    }

    private fun talk(youtube: Boolean = false) {
        youtubeMode = youtube
        if (!micAllowed(REQUEST_MIC_TALK)) return
        if (!jarvis.available) {
            toast("Reconhecimento de voz indisponível (instale ou atualize o app Google)")
            return
        }
        withProjector {
            showAssistant(OrbView.Mode.LISTENING, if (youtube) "YouTube: ouvindo…" else "Ouvindo…",
                if (youtube) "Fale o que quer ver" else "Fale agora")
            jarvis.listenOnce()
        }
    }

    private fun toggleJarvis() {
        if (jarvis.continuous) {
            jarvis.stop()
            updateJarvisButton()
            voiceReply.text = ""
            return
        }
        if (!micAllowed(REQUEST_MIC)) return
        if (!jarvis.available) {
            toast("Reconhecimento de voz indisponível (instale ou atualize o app Google)")
            return
        }
        withProjector {
            jarvis.startContinuous()
            updateJarvisButton()
            voiceReply.text = "Diga \"${jarvis.name}, abrir YouTube\""
        }
    }

    /** Robô aceso e pulsando = assistente ouvindo; apagado = desligado. */
    private fun updateJarvisButton() {
        val on = jarvis.continuous
        jarvisButton.setBackgroundResource(if (on) R.drawable.robot_on else R.drawable.robot_off)
        jarvisButton.imageAlpha = if (on) 255 else 150
        jarvisButton.contentDescription = if (on) "${jarvis.name} ouvindo: toque para desligar" else "${jarvis.name} desligado: toque para ligar"
        robotPulse?.cancel()
        robotPulse = null
        if (on) {
            robotGlow.visibility = View.VISIBLE
            robotGlow.alpha = 1f
            robotPulse = android.animation.AnimatorSet().apply {
                val sx = android.animation.ObjectAnimator.ofFloat(robotGlow, View.SCALE_X, 0.8f, 1.18f)
                val sy = android.animation.ObjectAnimator.ofFloat(robotGlow, View.SCALE_Y, 0.8f, 1.18f)
                listOf(sx, sy).forEach {
                    it.repeatCount = android.animation.ValueAnimator.INFINITE
                    it.repeatMode = android.animation.ValueAnimator.REVERSE
                    it.duration = 900
                }
                playTogether(sx, sy)
                start()
            }
            jarvisButton.animate().rotationBy(360f).setDuration(500)
                .setInterpolator(android.view.animation.OvershootInterpolator()).start()
        } else {
            robotGlow.visibility = View.INVISIBLE
        }
    }

    private fun applyWake(name: String) {
        if (name.isBlank()) return
        Net.wake = name
        jarvis.name = name
        updateJarvisButton()
    }

    private fun say(text: String, retried: Boolean = false) {
        if (!retried && localCommand(text)) return
        jarvis.pause()
        showAssistant(OrbView.Mode.WORKING, "Fazendo…", "“$text”")
        voiceReply.text = "“$text”"
        val body = JSONObject().put("text", text)
            .put("alternatives", org.json.JSONArray(jarvis.alternatives.filter { it != text }))
        Net.call("/api/say", body) { code, json ->
            when {
                code == 401 -> {
                    Net.token = null
                    withProjector { say(text, true) }
                }
                code == 0 && !retried -> retryAfterSearch { say(text, true) }
                else -> {
                    val ok = json.optBoolean("ok")
                    val message = json.optString("message").ifBlank { "O projetor não respondeu" }
                    showAssistant(if (ok) OrbView.Mode.DONE else OrbView.Mode.ERROR, if (ok) "Concluído ✓" else "Não consegui", message)
                    voiceReply.text = message
                    hideLater()
                    if (ttsReady) speakReply(message, ok) else jarvis.resume()
                }
            }
        }
    }

    /** O projetor não respondeu: procura de novo no Wi-Fi (sem perguntar nada) e tenta mais uma vez. */
    private fun retryAfterSearch(again: () -> Unit) {
        showAssistant(OrbView.Mode.WORKING, "Procurando o projetor…", "Só um instante")
        Net.find { found ->
            if (found != null) {
                Net.base = found
                again()
            } else {
                failAssistant("O projetor não respondeu. Confira se ele está ligado.")
            }
        }
    }

    /** Garante que o celular achou o projetor e foi liberado (código na tela do projetor). */
    private fun withProjector(then: () -> Unit) {
        if (Net.ready) {
            then()
            return
        }
        if (!Net.known) {
            showAssistant(OrbView.Mode.WORKING, "Procurando o projetor…", "Só um instante")
            Net.find { found ->
                if (found != null) {
                    Net.base = found
                    withProjector(then)
                } else {
                    // Não achou no Wi-Fi (celular no 4G, por exemplo): entra pelo código do controle.
                    animateAssistant(false)
                    askRoom(then)
                }
            }
            return
        }
        val name = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        Net.call("/api/pair/start", JSONObject().put("name", name)) { code, json ->
            if (code != 200) {
                failAssistant(json.optString("message").ifBlank { "O projetor não respondeu. Confira se ele está ligado." })
                return@call
            }
            showAssistant(OrbView.Mode.WORKING, "Liberar este celular", "Digite o código que apareceu no projetor")
            askCode(name, then)
        }
    }

    /** Código do controle: 8 letras/números (aperte OK no "código" no topo da tela do projetor). */
    private fun askRoom(then: () -> Unit) {
        val field = EditText(this).apply {
            hint = "ABCD2345"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            textSize = 24f
            gravity = android.view.Gravity.CENTER
        }
        AlertDialog.Builder(this)
            .setTitle("Código do controle")
            .setMessage("Não achei o projetor no Wi-Fi. Digite o código do controle: na tela inicial do projetor, aperte OK em \"código\" (no topo).")
            .setView(field)
            .setPositiveButton("Conectar") { _, _ ->
                Net.setRoom(field.text.toString())
                if (Net.known) withProjector(then) else toast("O código tem 8 letras e números")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askAddress(then: () -> Unit) {
        val field = EditText(this).apply {
            hint = "Ex.: 192.168.1.12"
            inputType = InputType.TYPE_CLASS_PHONE
        }
        AlertDialog.Builder(this)
            .setTitle("IP do projetor")
            .setMessage("O IP aparece na tela inicial do projetor, ao lado da versão (\"controle: …\").")
            .setView(field)
            .setPositiveButton("Conectar") { _, _ ->
                val ip = field.text.toString().trim().removePrefix("http://").substringBefore(':')
                if (ip.isNotEmpty()) {
                    Net.base = "http://$ip:8320"
                    withProjector(then)
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askCode(name: String, then: () -> Unit) {
        val field = EditText(this).apply {
            hint = "0000"
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 28f
            gravity = android.view.Gravity.CENTER
        }
        AlertDialog.Builder(this)
            .setTitle("Digite o código do projetor")
            .setMessage("Apareceu um código de 4 números na tela do projetor.")
            .setView(field)
            .setPositiveButton("Liberar") { _, _ ->
                Net.call("/api/pair/finish", JSONObject().put("name", name).put("code", field.text.toString().trim())) { code, json ->
                    val token = json.optString("token")
                    if (code == 200 && token.isNotEmpty()) {
                        Net.token = token
                        showAssistant(OrbView.Mode.DONE, "Concluído ✓", "Celular liberado")
                        hideLater()
                        then()
                    } else {
                        failAssistant(json.optString("message", "Código errado"))
                    }
                }
            }
            .setNegativeButton("Cancelar") { _, _ -> animateAssistant(false) }
            .show()
    }

    // ---------- Atualização do app ----------

    /** Igual ao ⟳ do projetor: mostra sempre se está verificando, baixando ou atualizado. */
    private fun checkUpdate(manual: Boolean) {
        val label = findViewById<TextView>(R.id.appVersion)
        val button = findViewById<View>(R.id.btnUpdate)
        val v = BuildConfig.VERSION_CODE
        AppUpdater.check(this, manual) { step ->
            when (step) {
                AppUpdater.Step.Checking -> {
                    label.text = "App v$v · verificando atualização…"
                    button.animate().rotationBy(360f).setDuration(700).start()
                    if (manual) showAssistant(OrbView.Mode.WORKING, "Verificando atualização…", "App v$v")
                }
                AppUpdater.Step.UpToDate -> {
                    label.text = "App v$v · atualizado ✓"
                    if (manual) {
                        showAssistant(OrbView.Mode.DONE, "Concluído ✓", "O app já está na versão mais nova (v$v)")
                        hideLater()
                    }
                }
                is AppUpdater.Step.Downloading -> {
                    label.text = "Baixando a v${step.version}… ${step.percent}%"
                    showAssistant(OrbView.Mode.WORKING, "Atualizando o app…", "Baixando a v${step.version}: ${step.percent}%")
                }
                is AppUpdater.Step.Installing -> {
                    label.text = "Instalando a v${step.version}…"
                    showAssistant(OrbView.Mode.WORKING, "Atualizando o app…", "Instalando a v${step.version}. Se aparecer uma tela do Android, toque em Atualizar.")
                }
                AppUpdater.Step.NeedsPermission -> {
                    label.text = "App v$v · falta permitir atualizar sozinho"
                    showAssistant(OrbView.Mode.ERROR, "Falta uma permissão", "Ative \"Permitir desta fonte\" para o app se atualizar")
                    hideLater(6000)
                }
                is AppUpdater.Step.Failed -> {
                    label.text = "App v$v · não deu para verificar agora"
                    if (manual) failAssistant("Não deu para atualizar: ${step.reason}")
                }
            }
        }
    }

    // ---------- Engrenagem ----------

    private fun showSettings() {
        sheet("Configurações") { list, dialog ->
            section(list, "Assistente")
            row(list, dialog, "🤖", "Nome do assistente", jarvis.name) { renameAssistant() }
            row(list, dialog, "🗣️", "Voz do assistente", "Escolher e ouvir as vozes") { pickVoice() }
            row(list, dialog, "🎩", "Como ele te chama", title().ifEmpty { "Sem tratamento" }) { askTitle() }
            section(list, "Projetor")
            val where = Net.base?.removePrefix("http://")?.substringBefore(':')?.let { "Wi-Fi · $it" }
                ?: if (Net.cloud != null) "Pela internet" else "Ainda não encontrado"
            row(list, dialog, "📡", "Conexão", "$where · toque para testar") { testConnection() }
            row(list, dialog, "🔍", "Procurar o projetor de novo", "No Wi-Fi da casa, sozinho") {
                showAssistant(OrbView.Mode.WORKING, "Procurando o projetor…", "Só um instante")
                Net.find { found ->
                    if (found != null) Net.base = found
                    testConnection()
                }
            }
            row(list, dialog, "🔑", "Liberar este celular de novo", "Pede o código de 4 números") {
                Net.token = null
                withProjector { toast("Celular liberado ✓") }
            }
            row(list, dialog, "🎮", "Parear o Bluetooth de novo", Hid.host?.name ?: "Setas, OK e mouse") { pickDevice() }
            row(list, dialog, "⌨️", "Digitar o código do controle", "Se o celular estiver fora do Wi-Fi") { askRoom { testConnection() } }
            section(list, "App")
            row(list, dialog, "⟳", "Versão do app: v${BuildConfig.VERSION_CODE}", "Procurar atualização agora") { checkUpdate(manual = true) }
            row(list, dialog, "✨", "O que mudou nesta versão", "Novidades") { showWhatsNew(force = true) }
            row(list, dialog, "⬇️", "Baixar a versão nova pelo navegador", "Se a atualização automática falhar") {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                    "https://github.com/${BuildConfig.GITHUB_REPO}/releases/latest/download/HY320-Controle.apk")))
            }
        }
    }

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Painel que sobe de baixo, no visual do app (roxo escuro, cantos arredondados). */
    private fun sheet(title: String, build: (android.widget.LinearLayout, android.app.Dialog) -> Unit) {
        val dialog = android.app.Dialog(this, R.style.Sheet)
        val list = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(px(18), px(10), px(18), px(28))
        }
        list.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = px(3).toFloat()
                setColor(0x40FFFFFF)
            }
        }, android.widget.LinearLayout.LayoutParams(px(44), px(5)).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            bottomMargin = px(16)
        })
        list.addView(TextView(this).apply {
            text = title
            textSize = 22f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(px(4), 0, 0, px(4))
        })
        build(list, dialog)
        val scroll = android.widget.ScrollView(this).apply {
            background = getDrawable(R.drawable.sheet_bg)
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        dialog.setContentView(scroll)
        dialog.window?.apply {
            setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(android.view.Gravity.BOTTOM)
        }
        dialog.show()
    }

    private fun section(list: android.widget.LinearLayout, text: String) {
        list.addView(TextView(this).apply {
            this.text = text.uppercase()
            textSize = 12f
            letterSpacing = 0.1f
            setTextColor(0xFFB9A6FF.toInt())
            setPadding(px(6), px(18), 0, px(8))
        })
    }

    private fun row(list: android.widget.LinearLayout, dialog: android.app.Dialog, icon: String, title: String, subtitle: String, action: () -> Unit) {
        val row = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.row_bg)
            setPadding(px(12), px(12), px(14), px(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                dialog.dismiss()
                ui.postDelayed(action, 180)
            }
        }
        row.addView(TextView(this).apply {
            text = icon
            textSize = 18f
            gravity = android.view.Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                colors = intArrayOf(0x559B4DFF, 0x553D6BFF)
                gradientType = android.graphics.drawable.GradientDrawable.LINEAR_GRADIENT
            }
        }, android.widget.LinearLayout.LayoutParams(px(40), px(40)))
        val texts = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(px(12), 0, px(8), 0)
        }
        texts.addView(TextView(this).apply {
            text = title
            textSize = 15.5f
            setTextColor(0xFFFFFFFF.toInt())
        })
        texts.addView(TextView(this).apply {
            text = subtitle
            textSize = 12.5f
            setTextColor(0x99FFFFFF.toInt())
        })
        row.addView(texts, android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 22f
            setTextColor(0x66FFFFFF.toInt())
        })
        springy(row)
        list.addView(row, android.widget.LinearLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = px(8) })
    }

    private fun renameAssistant() {
        val field = EditText(this).apply {
            setText(jarvis.name)
            setSelection(text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        AlertDialog.Builder(this)
            .setTitle("Nome do assistente")
            .setMessage("Como você quer chamar o assistente? Ex.: Jarvis, Sexta-feira, Luna. Vale também para o site.")
            .setView(field)
            .setPositiveButton("Salvar") { _, _ ->
                val name = field.text.toString().trim().replace(Regex("\\s+"), " ")
                if (name.length !in 2..20 || !name.all { it.isLetter() || it == ' ' }) {
                    toast("Use de 2 a 20 letras, sem números")
                    return@setPositiveButton
                }
                applyWake(name.replaceFirstChar { it.uppercase() })
                if (Net.ready) {
                    Net.call("/api/settings", JSONObject().put("wake", name)) { _, json ->
                        toast(json.optString("message", "Nome salvo"))
                    }
                } else {
                    toast("Nome salvo")
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun testConnection() {
        showAssistant(OrbView.Mode.WORKING, "Testando…", Net.base?.removePrefix("http://") ?: "procurando")
        Net.call("/api/info", null) { code, json ->
            if (code == 200) {
                val paired = json.optBoolean("paired")
                val home = json.optBoolean("isHome")
                showAssistant(
                    OrbView.Mode.DONE, "Conectado ✓",
                    "Projetor v${json.optInt("version")} · " +
                        (if (paired) "celular liberado" else "falta liberar") +
                        (if (home) "" else " · a HY320 Home não é a tela inicial padrão"),
                )
                applyWake(json.optString("wake"))
                hideLater(6000)
            } else {
                failAssistant(json.optString("message", "Sem conexão com o projetor"))
            }
        }
    }

    private val adapterReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
            if (state == BluetoothAdapter.STATE_ON) Hid.start(this@MainActivity)
            if (state == BluetoothAdapter.STATE_OFF) {
                Hid.stop()
                updateStatus()
            }
        }
    }

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = deviceExtra(intent) ?: return
            if (device.address != pendingBond?.address) return
            when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                BluetoothDevice.BOND_BONDED -> {
                    pendingBond = null
                    Hid.connect(device)
                }
                BluetoothDevice.BOND_NONE -> {
                    pendingBond = null
                    toast("Pareamento cancelado. Confirme o código no projetor e no celular.")
                }
            }
        }
    }

    private fun updateStatus() {
        val text = when (Hid.state) {
            Hid.State.OFF -> "Bluetooth desligado ou iniciando…"
            Hid.State.UNSUPPORTED -> "Este celular não permite ser controle Bluetooth"
            Hid.State.READY -> "Bluetooth desconectado · toque aqui para conectar"
            Hid.State.CONNECTING -> "Conectando…"
            Hid.State.CONNECTED -> "● Conectado a ${Hid.host?.name ?: "projetor"}"
        }
        status.text = text
        status.setTextColor(if (Hid.state == Hid.State.CONNECTED) 0xFF7CFFB2.toInt() else 0xB3FFFFFF.toInt())
    }

    // ---------- Escolher o projetor ----------

    private fun pickDevice() {
        if (!ensurePermissions()) return
        val adapter = Hid.adapter(this) ?: return
        if (!adapter.isEnabled) {
            startBluetooth()
            return
        }
        if (Hid.state == Hid.State.UNSUPPORTED) {
            AlertDialog.Builder(this)
                .setTitle("Celular sem modo controle")
                .setMessage("O Android deste celular não deixa ele funcionar como controle Bluetooth. Tente no outro celular.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        Hid.start(this)

        val devices = mutableListOf<BluetoothDevice>()
        val names = mutableListOf<String>()
        val listAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
        fun add(device: BluetoothDevice) {
            if (devices.any { it.address == device.address }) return
            val name = device.name ?: return // aparelhos sem nome costumam ser fones/relógios
            val paired = device.bondState == BluetoothDevice.BOND_BONDED
            val likely = Regex("hy|proj|tv|box|android", RegexOption.IGNORE_CASE).containsMatchIn(name)
            val index = if (likely) 0 else devices.size
            devices.add(index, device)
            names.add(index, name + if (paired) "  (pareado)" else "")
            listAdapter.notifyDataSetChanged()
        }
        adapter.bondedDevices.orEmpty().forEach { add(it) }

        val found = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                deviceExtra(intent)?.let { add(it) }
            }
        }
        registerSystem(found, IntentFilter(BluetoothDevice.ACTION_FOUND))
        adapter.startDiscovery()

        AlertDialog.Builder(this)
            .setTitle("Escolha o projetor")
            .setAdapter(listAdapter) { _, which ->
                val device = devices[which]
                adapter.cancelDiscovery()
                if (device.bondState == BluetoothDevice.BOND_BONDED) {
                    Hid.connect(device)
                } else {
                    pendingBond = device
                    toast("Confirme o pareamento no projetor e no celular")
                    if (!device.createBond()) Hid.connect(device)
                }
            }
            .setNeutralButton("Não aparece?") { _, _ -> showHelp() }
            .setOnDismissListener {
                adapter.cancelDiscovery()
                try {
                    unregisterReceiver(found)
                } catch (e: Exception) {
                }
            }
            .show()
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle("Como encontrar o projetor")
            .setMessage(
                "1. No projetor, abra a HY320 Home › Configurações › Controle pelo celular.\n" +
                    "   Isso deixa o projetor visível por alguns minutos.\n\n" +
                    "2. Aqui no celular, toque no texto embaixo de \"HY320 Controle\" e escolha o projetor.\n\n" +
                    "3. Confirme o código que aparecer nos dois aparelhos.\n\n" +
                    "Depois da primeira vez, o celular se conecta sozinho ao abrir este app."
            )
            .setPositiveButton("Entendi", null)
            .show()
    }

    // ---------- Botões ----------

    /** Manda "apertou" quando o dedo encosta e "soltou" quando sai: resposta imediata. */
    private fun hold(id: Int, down: () -> Unit, up: () -> Unit) {
        val view = findViewById<View>(id)
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    pressAnim(v, true)
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    if (Hid.state == Hid.State.CONNECTED) down() else notConnected()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    pressAnim(v, false)
                    if (Hid.state == Hid.State.CONNECTED) up()
                }
            }
            true
        }
    }

    private fun consumer(id: Int, usage: Int) = hold(id, { Hid.consumerDown(usage) }, { Hid.consumerUp() })

    private fun notConnected() {
        val now = System.currentTimeMillis()
        if (now - warnedAt < 3000) return
        warnedAt = now
        toast("Conecte ao projetor primeiro")
    }

    /** Os botões de volume do próprio celular controlam o volume do projetor. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (Hid.state == Hid.State.CONNECTED && !typeField.hasFocus()) {
            val usage = when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> Hid.VOL_UP
                KeyEvent.KEYCODE_VOLUME_DOWN -> Hid.VOL_DOWN
                else -> 0
            }
            if (usage != 0) {
                Hid.consumerDown(usage)
                Hid.consumerUp()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    /** Animação de toque: o botão afunda e volta com mola. */
    private fun pressAnim(v: View, down: Boolean) {
        if (down) {
            v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(70).setInterpolator(null).start()
        } else {
            v.animate().scaleX(1f).scaleY(1f).setDuration(320)
                .setInterpolator(android.view.animation.OvershootInterpolator(3.2f)).start()
        }
    }

    private fun springy(v: View) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pressAnim(view, true)
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pressAnim(view, false)
            }
            false // deixa o clique normal acontecer
        }
    }

    // ---------- Mouse ----------

    private fun setupMouse() {
        val pad = findViewById<TouchpadView>(R.id.touchpad)
        val bar = findViewById<android.widget.SeekBar>(R.id.dpi)
        val label = findViewById<TextView>(R.id.dpiLabel)
        fun apply(level: Int) {
            pad.speed = 0.6f + level * 0.45f // de 0,6× (preciso) até 4,6× (rápido)
            label.text = "Sensib. ${level + 1}"
        }
        bar.progress = prefs.getInt("dpi", 3)
        apply(bar.progress)
        bar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: android.widget.SeekBar, value: Int, fromUser: Boolean) {
                apply(value)
                if (fromUser) s.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            override fun onStartTrackingTouch(s: android.widget.SeekBar) = Unit
            override fun onStopTrackingTouch(s: android.widget.SeekBar) {
                prefs.edit().putInt("dpi", s.progress).apply()
            }
        })
        hold(R.id.zoomIn, { Hid.zoom(1) }, {})
        hold(R.id.zoomOut, { Hid.zoom(-1) }, {})
    }

    private fun toggleMouse() {
        mouseMode = !mouseMode
        val show = findViewById<View>(if (mouseMode) R.id.mousePanel else R.id.dpad)
        val hide = findViewById<View>(if (mouseMode) R.id.dpad else R.id.mousePanel)
        hide.visibility = View.GONE
        show.visibility = View.VISIBLE
        show.alpha = 0f
        show.scaleX = 0.92f
        show.scaleY = 0.92f
        show.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.5f)).start()
        findViewById<ImageButton>(R.id.mode).setImageResource(if (mouseMode) R.drawable.ic_dpad else R.drawable.ic_mouse)
        findViewById<TextView>(R.id.modeLabel).text = if (mouseMode) "Setas" else "Mouse"
    }

    // ---------- Teclado ----------

    private fun toggleKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        if (typeField.visibility == View.VISIBLE) {
            imm.hideSoftInputFromWindow(typeField.windowToken, 0)
            typeField.visibility = View.GONE
            return
        }
        typeField.visibility = View.VISIBLE
        typeField.requestFocus()
        typeField.post { imm.showSoftInput(typeField, InputMethodManager.SHOW_IMPLICIT) }
    }

    /** Cada letra digitada no celular é enviada na hora; apagar aqui apaga lá. */
    private fun setupTyping() {
        typeField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val now = s?.toString().orEmpty()
                if (Hid.state != Hid.State.CONNECTED) {
                    lastTyped = now
                    return
                }
                val common = now.commonPrefixWith(lastTyped).length
                repeat(lastTyped.length - common) { Hid.tap(Hid.KEY_BACKSPACE) }
                if (now.length > common) Hid.type(now.substring(common))
                lastTyped = now
            }
        })
        typeField.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_ACTION_DONE) {
                Hid.tap(Hid.KEY_ENTER)
                lastTyped = ""
                typeField.text.clear()
                true
            } else {
                false
            }
        }
    }

    // ---------- Dentro dos apps (pelo Bluetooth) ----------

    /**
     * "Assistir mais tarde" no YouTube: segura o OK sobre o vídeo em destaque (abre o menu),
     * desce uma opção ("Salvar em Assistir mais tarde") e aperta OK.
     */
    private fun watchLater() {
        if (Hid.state != Hid.State.CONNECTED) {
            failAssistant("Ligue o Bluetooth do controle (toque no texto do topo) para eu mexer dentro do YouTube")
            return
        }
        if (watchLaterRunning) return
        watchLaterRunning = true
        showAssistant(OrbView.Mode.WORKING, "Fazendo…", "Abrindo o menu do vídeo em destaque")
        /*
         * Por que falhava às vezes: o Bluetooth "cochila" quando fica parado. A primeira tecla
         * chegava atrasada, junto com o "soltar", e o YouTube entendia um toque curto (= reproduzir).
         * Agora: acorda a conexão antes, segura o OK por 2 s repetindo o aviso de "apertado"
         * (mantém o Bluetooth acordado) e solta duas vezes, para garantir.
         */
        val steps = mutableListOf<Pair<Long, () -> Unit>>()
        steps += 0L to { Hid.keyUp(); Unit }                        // acorda o Bluetooth
        steps += 250L to { Hid.keyUp(); Unit }
        steps += 600L to { Hid.keyDown(Hid.KEY_ENTER); Unit }       // segura o OK…
        for (t in 800L..2400L step 200L) steps += t to { Hid.keyDown(Hid.KEY_ENTER); Unit }
        steps += 2600L to { Hid.keyUp(); Unit }                     // …e solta: abre o menu do vídeo
        steps += 2700L to { Hid.keyUp(); Unit }
        steps += 3800L to {                                   // desce até "Salvar em Assistir mais tarde"
            showAssistant(OrbView.Mode.WORKING, "Fazendo…", "Escolhendo \"Salvar em Assistir mais tarde\"")
            Hid.tap(Hid.KEY_DOWN)
        }
        steps += 4500L to { Hid.tap(Hid.KEY_ENTER) }          // confirma
        steps.forEach { (at, action) -> ui.postDelayed(action, at) }
        ui.postDelayed({
            watchLaterRunning = false
            // O celular não consegue ver a tela do YouTube; quem confirma é o aviso do próprio YouTube.
            showAssistant(OrbView.Mode.DONE, "Pedido enviado", "Se aparecer \"Salvo em Assistir mais tarde\" na tela, deu certo")
            hideLater(6000)
            if (ttsReady) speakReply("Pedi para salvar em assistir mais tarde. Confira o aviso na tela.", true)
        }, 4900)
    }

    private fun plain(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    /**
     * Comandos que mexem no que está NA TELA (dentro do YouTube, Netflix…): só pelo Bluetooth,
     * porque o Android não deixa o projetor apertar teclas dentro de outros apps.
     */
    private fun localCommand(original: String): Boolean {
        val name = plain(jarvis.name)
        var t = plain(original)
        listOf(name, "jarvis", "jarves", "jarbas", "javis").forEach { t = t.replace(Regex("\\b$it\\b"), " ") }
        t = t.replace(Regex("\\b(por favor|ai|pra mim|para mim)\\b"), " ").replace(Regex("\\s+"), " ").trim()

        if (Regex("mais tarde|mas tarde|ver depois|assistir depois|assisti depois|watch later|salv\\w* (o |esse |este )?video").containsMatchIn(t)) {
            watchLater()
            return true
        }
        val numbers = listOf("uma", "duas", "tres", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez")
        val times = Regex("\\s*\\b(\\d+|${numbers.joinToString("|")}) vez(es)?$").find(t)
        val count = times?.groupValues?.get(1)?.let { it.toIntOrNull() ?: (numbers.indexOf(it) + 1) }?.coerceIn(1, 15) ?: 1
        if (times != null) t = t.substring(0, times.range.first).trim()
        // Só frases que são SÓ a direção (assim "sobe o volume" continua indo para o projetor).
        val dir = t.replace(Regex("^(vai |seta )?(pra |para )?(a |o )?"), "")
        val key = when (dir) {
            "cima", "sobe", "subir" -> Hid.KEY_UP
            "baixo", "desce", "descer" -> Hid.KEY_DOWN
            "esquerda" -> Hid.KEY_LEFT
            "direita" -> Hid.KEY_RIGHT
            "ok", "okay", "selecionar", "seleciona", "confirmar", "confirma", "clicar", "clica", "entrar", "enter" -> Hid.KEY_ENTER
            else -> 0
        }
        val back = Regex("^(voltar|volta|retornar)$").matches(t)
        if (key == 0 && !back) return false
        if (Hid.state != Hid.State.CONNECTED) {
            failAssistant("Para mexer dentro do app, ligue o Bluetooth do controle (toque no texto do topo)")
            return true
        }
        if (back) {
            Hid.consumerDown(Hid.BACK)
            Hid.consumerUp()
        } else {
            repeat(count) { i -> ui.postDelayed({ Hid.tap(key) }, i * 180L) }
        }
        showAssistant(OrbView.Mode.DONE, "Concluído ✓", "“$original”")
        hideLater(1800)
        return true
    }

    /** Microfone do YouTube: fale o que quer ver e o primeiro vídeo já começa a tocar no projetor. */
    private fun searchYoutube(text: String, retried: Boolean = false) {
        showAssistant(OrbView.Mode.WORKING, "Procurando no YouTube…", "“$text”")
        // Toca o primeiro vídeo: o YouTube da TV obedece bem a "abrir vídeo" (a pesquisa ele costuma ignorar).
        Net.call("/api/cmd", JSONObject().put("action", "play_youtube").put("value", text)) { code, json ->
            when {
                code == 401 && !retried -> { Net.token = null; withProjector { searchYoutube(text, true) } }
                code == 0 && !retried -> retryAfterSearch { searchYoutube(text, true) }
                else -> {
                    val ok = json.optBoolean("ok")
                    val message = json.optString("message").ifBlank { "O projetor não respondeu" }
                    showAssistant(if (ok) OrbView.Mode.DONE else OrbView.Mode.ERROR, if (ok) "Concluído ✓" else "Não consegui", message)
                    voiceReply.text = message
                    hideLater()
                }
            }
        }
    }

    /** Ensina ao reconhecimento de voz os nomes dos apps do projetor (entende melhor "abrir Spotify"). */
    private fun loadVoiceHints() {
        if (!Net.ready) return
        Net.call("/api/apps", null) { code, json ->
            if (code != 200) return@call
            val arr = json.optJSONArray("apps") ?: return@call
            jarvis.hints = (0 until arr.length()).map { arr.optJSONObject(it)?.optString("label").orEmpty() }.filter { it.isNotBlank() }
        }
    }

    // ---------- Voz do assistente ----------

    private fun ptVoices(): List<android.speech.tts.Voice> = try {
        tts?.voices.orEmpty().filter { it.locale.language == "pt" }
            .sortedByDescending { voiceScore(it) }
    } catch (e: Exception) {
        emptyList()
    }

    /** Nota da voz: brasileira, alta qualidade, masculina e calma (estilo Jarvis) vem primeiro. */
    private fun voiceScore(v: android.speech.tts.Voice): Int {
        var n = 0
        if (v.locale.country.equals("BR", true)) n += 50
        n += v.quality / 10 // QUALITY_VERY_HIGH = 500
        if (v.features?.contains("notInstalled") == true) n -= 60
        if (Regex("ptd|male|masc", RegexOption.IGNORE_CASE).containsMatchIn(v.name)) n += 15
        if (v.isNetworkConnectionRequired) n += 5
        return n
    }

    private fun chooseVoice() {
        val list = ptVoices()
        val saved = prefs.getString("voice", null)
        val voice = list.firstOrNull { it.name == saved } ?: list.firstOrNull() ?: return
        try {
            tts?.voice = voice
            tts?.setPitch(if (Regex("ptd|male|masc", RegexOption.IGNORE_CASE).containsMatchIn(voice.name)) 0.92f else 1f)
            tts?.setSpeechRate(1.03f)
        } catch (e: Exception) {
        }
    }

    private fun title() = prefs.getString("title", "senhor").orEmpty().trim()

    /** Resposta falada no estilo do Jarvis: "Pois não, senhor. Abrindo a Netflix". */
    private fun speakReply(message: String, ok: Boolean) {
        val t = title().let { if (it.isEmpty()) "" else ", $it" }
        val start = (if (ok) listOf("Pois não$t.", "Certo$t.", "Feito$t.", "Agora mesmo$t.") else listOf("Desculpe$t.", "Perdão$t.")).random()
        tts?.speak("$start ${message.replace("✓", "").trim()}", TextToSpeech.QUEUE_FLUSH, null, "r")
    }

    private fun pickVoice() {
        val list = ptVoices()
        if (list.isEmpty()) {
            toast("Nenhuma voz em português instalada. Instale em Ajustes › Idioma › Conversão de texto em voz.")
            return
        }
        val names = list.mapIndexed { i, v ->
            val kind = when {
                v.isNetworkConnectionRequired -> "online"
                else -> "no celular"
            }
            "Voz ${i + 1} · ${v.locale.country} · $kind" + if (i == 0) " (recomendada)" else ""
        }.toTypedArray()
        val current = list.indexOfFirst { it.name == (prefs.getString("voice", null) ?: list.first().name) }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Voz do assistente")
            .setSingleChoiceItems(names, current) { _, which ->
                prefs.edit().putString("voice", list[which].name).apply()
                chooseVoice()
                speakReply("Esta é a minha nova voz.", true)
            }
            .setPositiveButton("Pronto", null)
            .show()
    }

    private fun askTitle() {
        val field = EditText(this).apply {
            setText(title())
            hint = "senhor"
        }
        AlertDialog.Builder(this)
            .setTitle("Como o assistente te chama")
            .setMessage("Ex.: senhor, senhora, Wesley. Deixe vazio para nenhum.")
            .setView(field)
            .setPositiveButton("Salvar") { _, _ ->
                prefs.edit().putString("title", field.text.toString().trim()).apply()
                speakReply("Combinado.", true)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------- Novidades ----------

    /** Depois de atualizar, mostra uma vez o que mudou (texto gravado no app na hora da publicação). */
    private fun showWhatsNew(force: Boolean = false) {
        val v = BuildConfig.VERSION_CODE
        val seen = prefs.getInt("seenVersion", 0)
        prefs.edit().putInt("seenVersion", v).apply()
        if (!force && (seen == 0 || seen >= v)) return
        val notes = try {
            assets.open("notes.txt").bufferedReader().use { it.readText() }.trim()
        } catch (e: Exception) {
            ""
        }.ifBlank { "Melhorias e correções." }
        AlertDialog.Builder(this)
            .setTitle("🎉 App atualizado para a v$v")
            .setMessage(notes)
            .setPositiveButton("Legal!", null)
            .show()
    }

    // ---------- Utilidades ----------

    private fun registerSystem(receiver: BroadcastReceiver, filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
    }

    private fun deviceExtra(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val REQUEST_PERMS = 1
        const val REQUEST_ENABLE = 2
        const val REQUEST_MIC = 4
        const val REQUEST_MIC_TALK = 5
    }
}
