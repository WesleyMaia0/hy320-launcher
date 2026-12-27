package com.hy320.controle

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.text.Normalizer

/**
 * O celular se apresenta ao projetor como um teclado + controle (Home, Voltar, volume) + mouse
 * Bluetooth. Para o projetor é um acessório de verdade: as teclas chegam na hora, em qualquer app.
 */
@SuppressLint("MissingPermission") // a MainActivity só chama depois de ter a permissão
object Hid {

    enum class State { OFF, UNSUPPORTED, READY, CONNECTING, CONNECTED }

    var state = State.OFF
        private set
    var host: BluetoothDevice? = null
        private set

    /** Avisado (na thread principal) sempre que o estado muda. */
    var onChange: (() -> Unit)? = null

    private var hid: BluetoothHidDevice? = null
    private var registered = false
    private var pendingConnect: BluetoothDevice? = null
    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context

    private const val ID_KEYBOARD = 1
    private const val ID_CONSUMER = 2
    private const val ID_MOUSE = 3

    // Consumer (controle): códigos que o Android entende como estas teclas.
    const val HOME = 0x0223
    const val BACK = 0x0224
    const val MENU = 0x0040
    const val VOL_UP = 0x00E9
    const val VOL_DOWN = 0x00EA
    const val MUTE = 0x00E2
    const val PLAY_PAUSE = 0x00CD
    const val POWER = 0x0030

    // Teclado
    const val KEY_ENTER = 0x28
    const val KEY_BACKSPACE = 0x2A
    const val KEY_RIGHT = 0x4F
    const val KEY_LEFT = 0x50
    const val KEY_DOWN = 0x51
    const val KEY_UP = 0x52
    private const val SHIFT = 0x02
    private const val CTRL = 0x01

    private val DESCRIPTOR = bytes(
        // Teclado (ID 1): modificadores + 6 teclas
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, ID_KEYBOARD,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
        0xC0,
        // Controle (ID 2): uma tecla "consumer" de 16 bits
        0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, ID_CONSUMER,
        0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00, 0x2A, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00,
        0xC0,
        // Mouse (ID 3): 3 botões, X, Y e rolagem
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, ID_MOUSE, 0x09, 0x01, 0xA1, 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
        0xC0, 0xC0,
    )

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    fun adapter(context: Context): BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter

    /** Registra o celular como controle Bluetooth. Pode ser chamado várias vezes. */
    fun start(context: Context) {
        app = context.applicationContext
        if (hid != null) {
            if (!registered) register()
            return
        }
        val adapter = adapter(app)
        if (adapter == null || !adapter.isEnabled) {
            set(State.OFF)
            return
        }
        val ok = adapter.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                register()
            }

            override fun onServiceDisconnected(profile: Int) {
                hid = null
                registered = false
                host = null
                set(State.OFF)
            }
        }, BluetoothProfile.HID_DEVICE)
        if (!ok) set(State.UNSUPPORTED)
        // Se o celular não tiver o modo, o Android nunca responde: avisa depois de um tempo.
        main.postDelayed({ if (hid == null && state == State.OFF) set(State.UNSUPPORTED) }, 4000)
    }

    private fun register() {
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "HY320 Controle", "Controle do projetor", "HY320",
            BluetoothHidDevice.SUBCLASS1_COMBO, DESCRIPTOR,
        )
        val ok = hid?.registerApp(sdp, null, null, app.mainExecutor, callback) ?: false
        if (!ok) set(State.UNSUPPORTED)
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            this@Hid.registered = registered
            if (!registered) {
                host = null
                set(State.OFF)
                return
            }
            set(State.READY)
            val target = pendingConnect ?: pluggedDevice ?: savedHost()
            pendingConnect = null
            if (target != null) connect(target)
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    host = device
                    app.getSharedPreferences("controle", Context.MODE_PRIVATE).edit()
                        .putString("host", device.address).apply()
                    set(State.CONNECTED)
                }
                BluetoothProfile.STATE_CONNECTING -> set(State.CONNECTING)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (host == device || host == null) host = null
                    set(if (registered) State.READY else State.OFF)
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val size = when (id.toInt()) {
                ID_KEYBOARD -> 8
                ID_CONSUMER -> 2
                else -> 4
            }
            hid?.replyReport(device, type, id, ByteArray(size))
        }
    }

    fun savedHost(): BluetoothDevice? {
        val address = app.getSharedPreferences("controle", Context.MODE_PRIVATE).getString("host", null)
            ?: return null
        return try {
            adapter(app)?.getRemoteDevice(address)
        } catch (e: Exception) {
            null
        }
    }

    fun connect(device: BluetoothDevice) {
        val h = hid
        if (h == null || !registered) {
            pendingConnect = device
            start(app)
            return
        }
        host?.let { if (it != device) h.disconnect(it) }
        set(State.CONNECTING)
        if (!h.connect(device)) set(State.READY)
    }

    fun stop() {
        host?.let { hid?.disconnect(it) }
        hid?.unregisterApp()
        hid?.let { adapter(app)?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        hid = null
        registered = false
        host = null
        state = State.OFF
    }

    private fun set(s: State) {
        state = s
        main.post { onChange?.invoke() }
    }

    private fun send(id: Int, data: ByteArray): Boolean {
        val d = host ?: return false
        return hid?.sendReport(d, id, data) ?: false
    }

    // ---------- Teclas ----------

    fun keyDown(code: Int, modifiers: Int = 0) = send(ID_KEYBOARD, byteArrayOf(modifiers.toByte(), 0, code.toByte(), 0, 0, 0, 0, 0))
    fun keyUp() = send(ID_KEYBOARD, ByteArray(8))

    fun tap(code: Int, modifiers: Int = 0) {
        keyDown(code, modifiers)
        keyUp()
    }

    fun consumerDown(usage: Int) = send(ID_CONSUMER, byteArrayOf((usage and 0xFF).toByte(), (usage shr 8).toByte()))
    fun consumerUp() = send(ID_CONSUMER, byteArrayOf(0, 0))

    fun mouse(dx: Int, dy: Int, buttons: Int = 0, wheel: Int = 0) = send(
        ID_MOUSE,
        byteArrayOf(buttons.toByte(), dx.coerceIn(-127, 127).toByte(), dy.coerceIn(-127, 127).toByte(), wheel.coerceIn(-127, 127).toByte()),
    )

    fun click() {
        mouse(0, 0, 1)
        mouse(0, 0, 0)
    }

    /** Botão direito do mouse: no Android funciona como Voltar. */
    fun rightClick() {
        mouse(0, 0, 2)
        mouse(0, 0, 0)
    }

    /** Zoom: segura Ctrl e gira a rodinha (aproxima no navegador e nos apps que aceitam). */
    fun zoom(steps: Int) {
        keyDown(0, CTRL)
        mouse(0, 0, wheel = steps)
        keyUp()
    }

    /** Digita um texto no projetor (teclado americano; acentos viram a letra sem acento). */
    fun type(text: String) {
        val plain = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        for (c in plain) {
            val (code, shift) = keyFor(c) ?: continue
            tap(code, if (shift) SHIFT else 0)
        }
    }

    private const val SHIFTED_DIGITS = ")!@#$%^&*("
    private const val PLAIN_SYMBOLS = "-=[]\\;',./`"
    private const val SHIFT_SYMBOLS = "_+{}|:\"<>?~"
    private val SYMBOL_CODES = intArrayOf(0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x36, 0x37, 0x38, 0x35)

    private fun keyFor(c: Char): Pair<Int, Boolean>? = when (c) {
        in 'a'..'z' -> 0x04 + (c - 'a') to false
        in 'A'..'Z' -> 0x04 + (c - 'A') to true
        '0' -> 0x27 to false
        in '1'..'9' -> 0x1E + (c - '1') to false
        ' ' -> 0x2C to false
        '\n' -> KEY_ENTER to false
        '\t' -> 0x2B to false
        else -> {
            val shiftedDigit = SHIFTED_DIGITS.indexOf(c)
            val plain = PLAIN_SYMBOLS.indexOf(c)
            val shifted = SHIFT_SYMBOLS.indexOf(c)
            when {
                shiftedDigit == 0 -> 0x27 to true
                shiftedDigit > 0 -> 0x1E + shiftedDigit - 1 to true
                plain >= 0 -> SYMBOL_CODES[plain] to false
                shifted >= 0 -> SYMBOL_CODES[shifted] to true
                else -> null
            }
        }
    }
}
