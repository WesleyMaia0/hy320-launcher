package com.hy320.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import java.net.Inet4Address
import java.util.Locale

/**
 * Configurações dentro da HY320 Home. Cada cartão abre a tela certa do sistema
 * na mesma tarefa: o Voltar sempre retorna para cá.
 */
class SettingsActivity : Activity() {

    private class Tile(val icon: Int, val title: String, val sub: () -> String, val action: () -> Unit)

    private val ptBr = Locale("pt", "BR")
    private val tiles = mutableListOf<Pair<Tile, View>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        buildTiles()
    }

    override fun onResume() {
        super.onResume()
        refreshTiles()
    }

    /** Atualiza os textos (ex.: guardião ligado) ao voltar de uma tela do sistema. */
    private fun refreshTiles() {
        for ((tile, view) in tiles) view.findViewById<TextView>(R.id.setSub).text = tile.sub()
    }

    private fun buildTiles() {
        val list = listOf(
            Tile(R.drawable.ic_shield, "Guardião da tela inicial", {
                if (HomeGuardService.isEnabled(this)) "Ativo ✓ a tela antiga não aparece mais"
                else "Desligado: toque para ativar"
            }) { openGuardSetup() },
            Tile(R.drawable.ic_wifi, "Controle pelo site e voz", {
                val link = com.hy320.launcher.remote.RelayClient.link(this).removePrefix("https://")
                if (com.hy320.launcher.remote.RemoteService.cloudConnected) "$link ✓" else "$link (conectando…)"
            }) { showWebRemote() },
            Tile(R.drawable.ic_bluetooth, "Controle pelo celular", { "App HY320 Controle no celular Android" }) {
                showPhoneRemote()
            },
            Tile(R.drawable.ic_photo, "Protetor de tela", { screensaverSummary() }) { showScreensaverMenu() },
            Tile(R.drawable.ic_wifi, "Wi-Fi", { wifiSummary() }) { open(Settings.ACTION_WIFI_SETTINGS) },
            Tile(R.drawable.ic_bluetooth, "Bluetooth", { "Controles, fones e caixas de som" }) {
                open(Settings.ACTION_BLUETOOTH_SETTINGS)
            },
            Tile(R.drawable.ic_display, "Imagem", { "Ajuste de tela e keystone" }) { openPicture() },
            Tile(R.drawable.ic_volume, "Som", { "Volume e saída de áudio" }) { open(Settings.ACTION_SOUND_SETTINGS) },
            Tile(R.drawable.ic_clock, "Data e hora", { "Fuso horário e relógio" }) { open(Settings.ACTION_DATE_SETTINGS) },
            Tile(R.drawable.ic_apps, "Apps", { "Gerenciar apps instalados" }) {
                open(Settings.ACTION_APPLICATION_SETTINGS)
            },
            Tile(R.drawable.ic_storage, "Armazenamento", { storageSummary() }) {
                open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            },
            Tile(R.drawable.ic_code, "Desenvolvedor", { "Animações e processos em segundo plano" }) {
                SystemScreens.openDeveloperOptions(this)
            },
            Tile(R.drawable.ic_info, "Sobre", {
                "${Build.MODEL} · Android ${Build.VERSION.RELEASE} · HY320 Home v${BuildConfig.VERSION_CODE}"
            }) { open(Settings.ACTION_DEVICE_INFO_SETTINGS) },
            Tile(R.drawable.ic_settings, "Todas as configurações", { "Menu completo do Android" }) {
                SystemScreens.openTvSettings(this)
            },
        )

        val grid = findViewById<GridLayout>(R.id.settingsGrid)
        val density = resources.displayMetrics.density
        val margin = (8 * density).toInt()
        val columns = grid.columnCount
        val available = resources.displayMetrics.widthPixels - (96 * density).toInt()
        val tileWidth = available / columns - margin * 2
        val inflater = LayoutInflater.from(this)

        list.forEachIndexed { index, tile ->
            val view = inflater.inflate(R.layout.item_setting, grid, false)
            view.findViewById<ImageView>(R.id.setIcon).setImageResource(tile.icon)
            view.findViewById<TextView>(R.id.setTitle).text = tile.title
            view.findViewById<TextView>(R.id.setSub).text = tile.sub()
            view.setOnClickListener { tile.action() }
            FocusAnim.attach(view, 1.07f)
            val params = GridLayout.LayoutParams().apply {
                width = tileWidth
                height = (150 * density).toInt()
                setMargins(margin, margin, margin, margin)
            }
            grid.addView(view, params)
            tiles += tile to view
            if (index == 0) view.post { view.requestFocus() }
        }
    }

    private fun open(action: String) = SystemScreens.openSetting(this, action)

    // ---------- Protetor de tela ----------

    private var photoCount = -1

    private fun screensaverSummary(): String {
        if (photoCount < 0) {
            Thread {
                val count = PhotoSource.all(this).size
                runOnUiThread {
                    photoCount = count
                    refreshTiles()
                }
            }.start()
            return "Fotos da pasta HY320 e do GitHub"
        }
        val pen = if (PhotoSource.hasMediaPermission(this)) "" else " · toque para liberar o pendrive"
        return "$photoCount fotos$pen"
    }

    private fun showScreensaverMenu() {
        val options = mutableListOf(
            AppMenu.Option("Usar as fotos da HY320 como protetor") {
                Actions.toast(this, "Escolha \"HY320 Home: fotos\" como protetor de tela")
                open(Settings.ACTION_DREAM_SETTINGS)
            },
            AppMenu.Option("Baixar fotos do GitHub agora") { syncPhotos() },
        )
        if (!PhotoSource.hasMediaPermission(this)) {
            options.add(1, AppMenu.Option("Permitir ler fotos do pendrive") {
                requestPermissions(arrayOf(PhotoSource.mediaPermission), REQUEST_PHOTOS)
            })
        }
        AppMenu.show(this, "Protetor de tela", getDrawable(R.drawable.ic_photo), options)
    }

    private fun syncPhotos() {
        Actions.toast(this, "Baixando fotos do GitHub…")
        Thread {
            val message = try {
                PhotoSource.syncOnline(this)
                "Fotos atualizadas ✓"
            } catch (e: Exception) {
                "Não foi possível baixar: ${e.message ?: e.javaClass.simpleName}"
            }
            runOnUiThread {
                Actions.toast(this, message)
                photoCount = -1
                refreshTiles()
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BT && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            makeVisible()
        }
        if (requestCode == REQUEST_PHOTOS) {
            photoCount = -1
            refreshTiles()
        }
    }

    // ---------- Controle pelo site e voz ----------

    private fun showWebRemote() {
        val access = com.hy320.launcher.remote.RemoteAccess
        val address = com.hy320.launcher.remote.RemoteService.address(this)
        val devices = access.devices(this)
        val options = mutableListOf(
            AppMenu.Option("Como abrir no iPhone ou computador") {
                android.app.AlertDialog.Builder(this)
                    .setTitle("Controle pelo site")
                    .setMessage(
                        if (address == null) "Conecte o projetor ao Wi-Fi primeiro." else
                            "No iPhone, no computador ou no celular, abra (funciona de qualquer lugar):\n\n" +
                                "${com.hy320.launcher.remote.RelayClient.link(this)}\n\n" +
                                "Ou entre em ${com.hy320.launcher.remote.RelayClient.HOST} e digite o código " +
                                "${com.hy320.launcher.remote.RelayClient.room(this)}.\n\n" +
                                "Na primeira vez, toque em \"Mostrar código no projetor\" e digite o código de 4 números que aparecer aqui.\n\n" +
                                "No iPhone: Compartilhar › Adicionar à Tela de Início, para virar um app.\n\n" +
                                "Na mesma rede também funciona: $address"
                    )
                    .setPositiveButton("OK", null)
                    .show()
            },
        )
        devices.forEach { d ->
            options += AppMenu.Option("Remover ${d.name}${if (d.owner) " (dono)" else ""}") {
                access.remove(this, d.id)
                Actions.toast(this, "${d.name} não controla mais o projetor")
            }
        }
        if (devices.size > 1) {
            options += AppMenu.Option("Remover todos os aparelhos") {
                access.removeAll(this)
                Actions.toast(this, "Nenhum aparelho controla mais o projetor")
            }
        }
        AppMenu.show(this, "Site e voz · ${devices.size} aparelho(s)", getDrawable(R.drawable.ic_wifi), options)
    }

    // ---------- Controle pelo celular ----------

    private fun showPhoneRemote() {
        AppMenu.show(
            this, "Controle pelo celular", getDrawable(R.drawable.ic_bluetooth),
            listOf(
                AppMenu.Option("Deixar o projetor visível para parear") { makeVisible() },
                AppMenu.Option("Como instalar no celular") {
                    android.app.AlertDialog.Builder(this)
                        .setTitle("HY320 Controle")
                        .setMessage(
                            "No celular Android, abra o navegador e baixe:\n\n$REMOTE_URL\n\n" +
                                "Instale, abra o app e toque em Conectar. Aqui no projetor, use " +
                                "\"Deixar o projetor visível\" e confirme o código nos dois aparelhos."
                        )
                        .setPositiveButton("OK", null)
                        .show()
                },
                AppMenu.Option("Abrir Bluetooth do projetor") { open(Settings.ACTION_BLUETOOTH_SETTINGS) },
            ),
        )
    }

    /** Deixa o projetor visível por 5 minutos para o celular encontrar e parear. */
    private fun makeVisible() {
        if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.BLUETOOTH_ADVERTISE), REQUEST_BT)
            return
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(android.bluetooth.BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300),
                REQUEST_BT,
            )
            Actions.toast(this, "Agora toque em Conectar no app do celular")
        } catch (e: Exception) {
            Actions.toast(this, "Abra o Bluetooth e deixe na tela de parear")
            open(Settings.ACTION_BLUETOOTH_SETTINGS)
        }
    }

    private fun openGuardSetup() {
        if (HomeGuardService.isEnabled(this)) {
            Actions.toast(this, "O guardião já está ativo")
            return
        }
        Actions.toast(this, "Procurando a tela de Acessibilidade…")
        Thread {
            val screens = SystemScreens.findAccessibilityScreens(this)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (screens.isEmpty()) {
                    Actions.toast(this, "Este projetor não tem a tela de Acessibilidade")
                    return@runOnUiThread
                }
                val options = screens.mapIndexed { i, screen ->
                    AppMenu.Option("${i + 1}. ${screen.label}") {
                        Actions.toast(this, "Procure \"HY320 Home: guardião da tela inicial\" e ative")
                        SystemScreens.openScreen(this, screen)
                    }
                }
                AppMenu.show(this, "Ativar o guardião: teste cada opção", getDrawable(R.drawable.ic_shield), options)
            }
        }.start()
    }

    private fun openOverlaySetup() {
        if (Settings.canDrawOverlays(this)) {
            Actions.toast(this, "Já está ativo")
            return
        }
        Actions.toast(this, "Ative \"HY320 Home\" em Sobrepor a outros apps")
        SystemScreens.openOverlayPermission(this)
    }

    /** Usa o app de imagem/keystone do fabricante, se existir. */
    private fun openPicture() {
        val pictureApp = AppRepository(this).loadApps().firstOrNull {
            PICTURE.containsMatchIn(it.label) || PICTURE.containsMatchIn(it.packageName)
        }
        if (pictureApp != null) Actions.launch(this, pictureApp, null) else open(Settings.ACTION_DISPLAY_SETTINGS)
    }

    private fun wifiSummary(): String {
        val cm = getSystemService(ConnectivityManager::class.java)
        val network = cm.activeNetwork ?: return "Desconectado: toque para conectar"
        val ip = cm.getLinkProperties(network)?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address }
            ?.hostAddress
        return if (ip != null) "Conectado · IP $ip" else "Conectado"
    }

    private fun storageSummary(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val gb = 1024.0 * 1024 * 1024
        return String.format(ptBr, "%.1f GB livres de %.1f GB", stat.availableBytes / gb, stat.totalBytes / gb)
    }

    private companion object {
        const val REQUEST_PHOTOS = 31
        const val REQUEST_BT = 32
        const val REMOTE_URL = "github.com/WesleyMaia0/hy320-launcher/releases/latest/download/HY320-Controle.apk"
        val PICTURE = Regex("keystone|trapez|imagem|picture", RegexOption.IGNORE_CASE)
    }
}
