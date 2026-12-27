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
    private lateinit var connectButton: TextView
    private lateinit var typeField: EditText
    private var mouseMode = false
    private var lastTyped = ""
    private var warnedAt = 0L
    private var pendingBond: BluetoothDevice? = null
    private lateinit var voiceReply: TextView
    private lateinit var jarvisButton: TextView
    private lateinit var jarvis: Jarvis
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        connectButton = findViewById(R.id.btnConnect)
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
        connectButton.setOnClickListener { pickDevice() }
        status.setOnClickListener { pickDevice() }
        setupTyping()
        setupVoice()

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
                showAssistant(if (ok) OrbView.Mode.DONE else OrbView.Mode.ERROR, if (ok) "Concluído ✓" else "Não consegui", message)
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
        findViewById<View>(R.id.btnTalk).setOnClickListener { talk() }
        jarvisButton.setOnClickListener { toggleJarvis() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<View>(R.id.btnUpdate).setOnClickListener { checkUpdate(manual = true) }
        findViewById<TextView>(R.id.appVersion).text = "App v${BuildConfig.VERSION_CODE}"
        tts = TextToSpeech(this) { st ->
            ttsReady = st == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale("pt", "BR")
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
        if (Net.ready) Net.call("/api/info", null) { code, json -> if (code == 200) applyWake(json.optString("wake")) }
    }

    private val voiceEvents = object : Jarvis.Events {
        override fun onHearing(text: String) = showAssistant(OrbView.Mode.LISTENING, "Ouvindo…", text)
        override fun onLevel(rmsDb: Float) = orb.setLevel(rmsDb)
        override fun onCommand(text: String) = say(text)
        override fun onNothingHeard() {
            showAssistant(OrbView.Mode.ERROR, "Não ouvi nada", "Toque em Falar e fale perto do celular")
            hideLater()
        }
        override fun onState(listening: Boolean) {
            if (jarvis.continuous) jarvisButton.alpha = if (listening) 1f else 0.8f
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

    private fun talk() {
        if (!micAllowed(REQUEST_MIC_TALK)) return
        if (!jarvis.available) {
            toast("Reconhecimento de voz indisponível (instale ou atualize o app Google)")
            return
        }
        withProjector {
            showAssistant(OrbView.Mode.LISTENING, "Ouvindo…", "Fale agora")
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

    private fun updateJarvisButton() {
        jarvisButton.text = if (jarvis.continuous) "${jarvis.name}: ouvindo ●" else "${jarvis.name}: desligado"
        jarvisButton.setTextColor(if (jarvis.continuous) 0xFF7CFFB2.toInt() else 0xFFFFFFFF.toInt())
    }

    private fun applyWake(name: String) {
        if (name.isBlank()) return
        Net.wake = name
        jarvis.name = name
        updateJarvisButton()
    }

    private fun say(text: String, retried: Boolean = false) {
        jarvis.pause()
        showAssistant(OrbView.Mode.WORKING, "Fazendo…", "“$text”")
        voiceReply.text = "“$text”"
        Net.call("/api/say", JSONObject().put("text", text)) { code, json ->
            when {
                code == 401 -> {
                    Net.token = null
                    withProjector { say(text, true) }
                }
                code == 0 && !retried -> {
                    // O projetor pode ter mudado de IP: procura de novo e tenta mais uma vez.
                    Net.base = null
                    withProjector { say(text, true) }
                }
                else -> {
                    val ok = json.optBoolean("ok")
                    val message = json.optString("message").ifBlank { "O projetor não respondeu" }
                    showAssistant(if (ok) OrbView.Mode.DONE else OrbView.Mode.ERROR, if (ok) "Concluído ✓" else "Não consegui", message)
                    voiceReply.text = message
                    hideLater()
                    if (ttsReady) tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "r") else jarvis.resume()
                }
            }
        }
    }

    /** Garante que o celular achou o projetor no Wi-Fi e foi liberado (código na tela do projetor). */
    private fun withProjector(then: () -> Unit) {
        if (Net.ready) {
            then()
            return
        }
        if (Net.base == null) {
            showAssistant(OrbView.Mode.WORKING, "Procurando o projetor…", "Testando o Wi-Fi da casa")
            Net.find { found ->
                if (found != null) {
                    Net.base = found
                    withProjector(then)
                } else {
                    failAssistant("Não achei o projetor. Ele está ligado, na v16 ou mais nova, e no mesmo Wi-Fi?")
                    askAddress(then)
                }
            }
            return
        }
        val name = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        Net.call("/api/pair/start", JSONObject().put("name", name)) { code, json ->
            if (code != 200) {
                Net.base = null // talvez o IP tenha mudado: procura de novo na próxima
                failAssistant(json.optString("message", "O projetor não respondeu"))
                return@call
            }
            showAssistant(OrbView.Mode.WORKING, "Liberar este celular", "Digite o código que apareceu no projetor")
            askCode(name, then)
        }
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
                    showAssistant(OrbView.Mode.WORKING, "Atualizando o app…", "Instalando a v${step.version}. O app vai reabrir sozinho.")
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
        val items = arrayOf(
            "Nome do assistente: ${jarvis.name}",
            "Projetor: ${Net.base?.removePrefix("http://") ?: "ainda não encontrado"}",
            "Procurar o projetor de novo",
            "Digitar o IP do projetor",
            "Testar a conexão",
            "Versão do app: v${BuildConfig.VERSION_CODE} · procurar atualização",
            "Liberar este celular de novo",
        )
        AlertDialog.Builder(this)
            .setTitle("Configurações")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> renameAssistant()
                    1, 4 -> testConnection()
                    2 -> {
                        Net.base = null
                        withProjector { testConnection() }
                    }
                    3 -> askAddress { testConnection() }
                    5 -> checkUpdate(manual = true)
                    6 -> {
                        Net.token = null
                        withProjector { toast("Celular liberado ✓") }
                    }
                }
            }
            .setNegativeButton("Fechar", null)
            .show()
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
            Hid.State.READY -> "Pronto · toque em Conectar"
            Hid.State.CONNECTING -> "Conectando…"
            Hid.State.CONNECTED -> "● Conectado a ${Hid.host?.name ?: "projetor"}"
        }
        status.text = text
        status.setTextColor(if (Hid.state == Hid.State.CONNECTED) 0xFF7CFFB2.toInt() else 0xB3FFFFFF.toInt())
        connectButton.text = if (Hid.state == Hid.State.CONNECTED) "Trocar" else "Conectar"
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
                    "2. Aqui no celular, toque em Conectar de novo e escolha o projetor.\n\n" +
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
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    if (Hid.state == Hid.State.CONNECTED) down() else notConnected()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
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

    private fun toggleMouse() {
        mouseMode = !mouseMode
        findViewById<View>(R.id.dpad).visibility = if (mouseMode) View.GONE else View.VISIBLE
        findViewById<View>(R.id.touchpad).visibility = if (mouseMode) View.VISIBLE else View.GONE
        findViewById<View>(R.id.padHint).visibility = if (mouseMode) View.VISIBLE else View.GONE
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
