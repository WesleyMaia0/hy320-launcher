package com.hy320.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var repo: AppRepository
    private lateinit var updater: Updater
    private lateinit var featuredAdapter: FeaturedAdapter
    private lateinit var gridAdapter: AppsAdapter
    private lateinit var featuredList: RecyclerView
    private lateinit var statusPill: TextView
    private lateinit var makeDefaultButton: View

    private var apps: List<AppEntry> = emptyList()
    private var askedThisSession = false
    private var resumed = false
    private var pendingRelease: Updater.Release? = null

    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val versionText = "v${BuildConfig.VERSION_CODE}"

    private val periodicCheck = object : Runnable {
        override fun run() {
            updater.check(manual = false)
            syncPhotos()
            handler.postDelayed(this, UPDATE_INTERVAL_MS)
        }
    }

    private val hideStatus = Runnable {
        statusPill.animate().alpha(0f).translationY(-16f * resources.displayMetrics.density)
            .setDuration(260L).withEndAction { statusPill.visibility = View.INVISIBLE }.start()
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            reloadApps()
            com.hy320.launcher.remote.RemoteService.start(context, com.hy320.launcher.remote.RemoteService.ACTION_APPS_CHANGED)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = AppRepository(this)
        statusPill = findViewById(R.id.statusPill)
        findViewById<TextView>(R.id.versionLabel).text = versionText
        updater = Updater(this, ::showStatus, ::onUpdateAvailable)

        setupFeatured()
        setupGrid()
        setupTopBar()

        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })

        reloadApps()
        // Controle pela rede (site para iPhone/computador e voz).
        com.hy320.launcher.remote.RemoteService.start(this)
        playIntro()
        announceUpdate()
        // Primeira verificação depois que o projetor terminou de ligar.
        handler.postDelayed(periodicCheck, FIRST_CHECK_DELAY_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        unregisterReceiver(packageReceiver)
        io.shutdown()
        super.onDestroy()
    }

    /** A tela inicial não fecha com o botão Voltar. */
    @Deprecated("Tela inicial ignora o Voltar")
    override fun onBackPressed() = Unit

    /** Botão Menu do controle (se houver) abre o mesmo menu do "segurar OK". */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            currentFocus?.performLongClick()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    // ---------- Montagem da tela ----------

    private fun setupFeatured() {
        featuredList = findViewById(R.id.featuredList)
        featuredAdapter = FeaturedAdapter(::openFeatured, ::showFeaturedMenu)
        featuredList.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        featuredList.adapter = featuredAdapter
        featuredList.itemAnimator = null
    }

    private fun setupGrid() {
        val grid = findViewById<RecyclerView>(R.id.appsGrid)
        gridAdapter = AppsAdapter(::openGridItem, ::showGridMenu)
        grid.layoutManager = GridLayoutManager(this, GRID_COLUMNS)
        grid.adapter = gridAdapter
        grid.itemAnimator = null
    }

    private fun setupTopBar() {
        val search = findViewById<View>(R.id.searchButton)
        val optimize = findViewById<View>(R.id.btnOptimize)
        val update = findViewById<View>(R.id.btnUpdate)
        val settings = findViewById<View>(R.id.btnSettings)
        makeDefaultButton = findViewById(R.id.btnMakeDefault)

        search.setOnClickListener {
            startActivity(Intent(this, SearchActivity::class.java))
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.fade_in, R.anim.stay)
        }
        optimize.setOnClickListener { startActivity(Intent(this, OptimizeActivity::class.java)) }
        findViewById<View>(R.id.versionLabel).setOnClickListener { showControlCode() }
        update.setOnClickListener { updater.check(manual = true) }
        settings.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        val calendar = findViewById<View>(R.id.btnCalendar)
        calendar.setOnClickListener { startActivity(Intent(this, CalendarActivity::class.java)) }
        FocusAnim.attach(calendar, 1.15f)
        makeDefaultButton.setOnClickListener { askToBeDefault() }

        FocusAnim.attach(search, 1.03f)
        FocusAnim.attach(optimize, 1.15f)
        FocusAnim.attach(update, 1.15f)
        FocusAnim.attach(settings, 1.15f)
        FocusAnim.attach(makeDefaultButton, 1.1f)
    }

    /** Entrada suave: cada bloco sobe e aparece em sequência. */
    private fun playIntro() {
        val offset = 36f * resources.displayMetrics.density
        val views = listOf<View>(
            findViewById(R.id.topBar), featuredList,
            findViewById(R.id.gridTitle), findViewById(R.id.appsGrid),
        )
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = offset
            v.animate()
                .alpha(1f).translationY(0f)
                .setStartDelay(90L * i).setDuration(480L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
    }

    // ---------- Dados ----------

    /** Baixa as fotos novas do protetor de tela (pasta "protetor" do GitHub). */
    private fun syncPhotos() {
        if (io.isShutdown) return
        io.execute {
            try {
                PhotoSource.syncOnline(this)
            } catch (e: Exception) {
                // sem internet agora; tenta de novo mais tarde
            }
        }
    }

    private fun reloadApps() {
        if (io.isShutdown) return
        io.execute {
            val list = repo.loadApps()
            handler.post {
                val firstLoad = apps.isEmpty()
                apps = list
                refreshHome()
                if (firstLoad) featuredList.post { featuredList.getChildAt(0)?.requestFocus() }
            }
        }
    }

    /** Monta destaques e grade a partir dos apps e das escolhas salvas. */
    private fun refreshHome() {
        hideSystemSettingsOnce()
        val featured = resolveFeatured()
        featuredAdapter.submit(featured)

        // Some da grade: o que já está nos destaques, o app de HDMI do fabricante e os ocultos.
        val exclude = featured.mapNotNull { it.app?.packageName }.toMutableSet()
        if (featured.any { it.key == KEY_HDMI }) {
            HdmiLauncher.findVendorApp(apps)?.let { exclude += it.packageName }
        }
        val hidden = HomePrefs.hidden(this).filter { pkg -> apps.any { it.packageName == pkg } }
        exclude += hidden

        val items = apps.filterNot { it.packageName in exclude }.map<AppEntry, GridItem> { GridItem.App(it) }
        gridAdapter.submit(if (hidden.isEmpty()) items else items + GridItem.Hidden(hidden.size))
    }

    /**
     * Os apps "Configurações" do fabricante abrem telas que voltam para a tela antiga. As nossas
     * configurações (botão no canto superior direito) já cobrem tudo, então eles vão uma única vez
     * para "Apps ocultos". Não dá para desinstalar: são apps do sistema. A pessoa pode reexibir.
     */
    /** App instalado nos destaques: só a logo, com o cartão na cor dela. */
    private fun featuredApp(key: String, title: String, app: AppEntry): FeaturedItem {
        val logo = LogoArt.forApp(this, app)
        return if (logo != null) FeaturedItem(key, title, logo.drawable, "", app, logoBg = logo.background)
        else FeaturedItem(key, title, app.image, "", app, logoBg = Color.BLACK)
    }

    private fun hideSystemSettingsOnce() {
        val prefs = getSharedPreferences("hy320", MODE_PRIVATE)
        if (prefs.getBoolean("settingsHidden", false) || apps.isEmpty()) return
        val settingsApps = apps.filter { app ->
            app.packageName != packageName &&
                Actions.isSystemApp(this, app.packageName) &&
                (SETTINGS_LABEL.containsMatchIn(app.label) || app.packageName.endsWith(".settings"))
        }.map { it.packageName }
        if (settingsApps.isNotEmpty()) HomePrefs.setHidden(this, HomePrefs.hidden(this) + settingsApps)
        prefs.edit().putBoolean("settingsHidden", true).apply()
    }

    private fun resolveFeatured(): List<FeaturedItem> = HomePrefs.pinned(this).mapNotNull { key ->
        when (key) {
            KEY_HDMI -> FeaturedItem(
                KEY_HDMI, getString(R.string.hdmi), getDrawable(R.drawable.ic_hdmi),
                HdmiLauncher.describe(this, apps), null,
            )
            KEY_YOUTUBE -> alias(key, getString(R.string.youtube), Actions.YOUTUBE_PACKAGES)
            KEY_NETFLIX -> alias(key, getString(R.string.netflix), Actions.NETFLIX_PACKAGES)
            else -> apps.firstOrNull { it.packageName == key }?.let { featuredApp(key, it.label, it) }
        }
    }

    private fun alias(key: String, title: String, packages: List<String>): FeaturedItem {
        val app = packages.firstNotNullOfOrNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
        return if (app != null) {
            featuredApp(key, title, app)
        } else {
            FeaturedItem(key, title, getDrawable(R.drawable.ic_launcher), "Toque para instalar", null, packages.first())
        }
    }

    // ---------- Abrir ----------

    private fun openFeatured(item: FeaturedItem, view: View) {
        val app = item.app
        val store = item.storePackage
        when {
            item.key == KEY_HDMI -> {
                val ok = HdmiLauncher.launch(this, apps) { Actions.launch(this, it, view) }
                if (!ok) Actions.toast(this, "Entrada HDMI não encontrada neste aparelho")
            }
            app != null -> Actions.launch(this, app, view)
            store != null -> Actions.openStore(this, item.title, store)
        }
    }

    private fun openGridItem(item: GridItem, view: View) {
        when (item) {
            is GridItem.App -> Actions.launch(this, item.entry, view)
            is GridItem.Hidden -> startActivity(Intent(this, HiddenAppsActivity::class.java))
        }
    }

    // ---------- Menu "segurar OK" ----------

    private fun showGridMenu(item: GridItem, view: View) {
        if (item !is GridItem.App) return
        val app = item.entry
        AppMenu.show(this, app.label, app.image, listOf(
            AppMenu.Option("Abrir") { Actions.launch(this, app, view) },
            AppMenu.Option("Fixar nos destaques") { pin(app.packageName) },
            AppMenu.Option("Ocultar da tela inicial") { hide(app.packageName) },
            AppMenu.Option("Desinstalar") { Actions.uninstall(this, app) { hide(app.packageName) } },
            AppMenu.Option("Informações do app") { SystemScreens.openAppDetails(this, app.packageName) },
        ))
    }

    private fun showFeaturedMenu(item: FeaturedItem, view: View) {
        val options = mutableListOf(
            AppMenu.Option("Abrir") { openFeatured(item, view) },
            AppMenu.Option("Mover para a esquerda") { move(item.key, -1) },
            AppMenu.Option("Mover para a direita") { move(item.key, +1) },
            AppMenu.Option("Remover dos destaques") { unpin(item.key) },
        )
        item.app?.let { app ->
            options += AppMenu.Option("Desinstalar") {
                Actions.uninstall(this, app) {
                    unpin(item.key)
                    hide(app.packageName)
                }
            }
            options += AppMenu.Option("Informações do app") { SystemScreens.openAppDetails(this, app.packageName) }
        }
        AppMenu.show(this, item.title, item.image, options)
    }

    private fun pin(pkg: String) {
        if (resolveFeatured().any { it.app?.packageName == pkg }) {
            showStatus("Esse app já está nos destaques")
            return
        }
        val keys = HomePrefs.pinned(this)
        keys += pkg
        HomePrefs.setPinned(this, keys)
        refreshHome()
        showStatus("Fixado nos destaques ✓")
        featuredList.post { featuredList.smoothScrollToPosition(keys.size - 1) }
    }

    private fun unpin(key: String) {
        val keys = HomePrefs.pinned(this)
        keys.remove(key)
        HomePrefs.setPinned(this, keys)
        refreshHome()
        showStatus("Removido dos destaques")
        featuredList.post { featuredList.getChildAt(0)?.requestFocus() }
    }

    private fun move(key: String, delta: Int) {
        val keys = HomePrefs.pinned(this)
        val from = keys.indexOf(key)
        val to = from + delta
        if (from < 0 || to !in keys.indices) return
        keys.removeAt(from)
        keys.add(to, key)
        HomePrefs.setPinned(this, keys)
        refreshHome()
        featuredList.post { featuredList.findViewHolderForAdapterPosition(to)?.itemView?.requestFocus() }
    }

    private fun hide(pkg: String) {
        val hidden = HomePrefs.hidden(this)
        hidden += pkg
        HomePrefs.setHidden(this, hidden)
        refreshHome()
        showStatus("Movido para Apps ocultos")
    }

    // ---------- Código do controle em tamanho grande ----------

    /** Mostra o código do site de controle bem grande no meio da tela (o rótulo do topo é pequeno). */
    private fun showControlCode() {
        val d = resources.displayMetrics.density
        val room = com.hy320.launcher.remote.RelayClient.room(this)
        val dialog = android.app.Dialog(this)
        fun text(value: String, size: Float, color: Int, bold: Boolean = false, top: Int = 0) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                gravity = android.view.Gravity.CENTER
                if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(0, (top * d).toInt(), 0, 0)
            }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setBackgroundResource(R.drawable.update_card_bg)
            setPadding((48 * d).toInt(), (32 * d).toInt(), (48 * d).toInt(), (32 * d).toInt())
            isFocusable = true
            setOnClickListener { dialog.dismiss() }
        }
        box.addView(text("Código do controle", 24f, getColor(R.color.branco), bold = true))
        box.addView(text(room.chunked(4).joinToString("  "), 72f, getColor(R.color.branco), bold = true, top = 12).apply {
            letterSpacing = 0.12f
        })
        box.addView(text("Abra no celular ou computador:", 18f, getColor(R.color.branco_70), top = 12))
        box.addView(text(com.hy320.launcher.remote.RelayClient.HOST, 26f, getColor(R.color.branco), bold = true, top = 4))
        box.addView(text("e digite o código acima · aperte OK ou Voltar para fechar", 15f, getColor(R.color.branco_70), top = 16))
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setContentView(box)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.show()
        box.requestFocus()
    }

    // ---------- Tela inicial padrão ----------

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // Endereço do site de controle (iPhone/computador) ao lado da versão.
        val room = com.hy320.launcher.remote.RelayClient.room(this)
        findViewById<TextView>(R.id.versionLabel).text = "$versionText · código: $room"
        com.hy320.launcher.remote.RemoteService.start(this)
        if (apps.isNotEmpty()) refreshHome() // pode ter mudado em "Apps ocultos"
        pendingRelease?.let {
            pendingRelease = null
            onUpdateAvailable(it, manual = false)
        }
        // Ao voltar para a tela inicial, verifica se já passou meia hora desde a última consulta.
        if (updater.lastCheckAt != 0L &&
            System.currentTimeMillis() - updater.lastCheckAt > RECHECK_AFTER_MS
        ) {
            updater.check(manual = false)
        }
        val isDefault = DefaultHome.isDefault(this)
        makeDefaultButton.visibility = if (isDefault) View.GONE else View.VISIBLE
        // Pergunta sozinha uma vez por abertura; depois fica o botão na barra de cima.
        if (!isDefault && !askedThisSession) {
            askedThisSession = true
            handler.postDelayed({ askToBeDefault() }, 1_200L)
        }
    }

    private fun askToBeDefault() {
        if (!DefaultHome.request(this)) {
            showStatus("Este projetor não permite trocar a tela inicial por aqui")
        }
    }

    @Deprecated("Usado pelo pedido de tela inicial padrão")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == DefaultHome.REQUEST_CODE && DefaultHome.isDefault(this)) {
            makeDefaultButton.visibility = View.GONE
            showStatus("Pronto! HY320 Home agora é a tela inicial")
        }
    }

    // ---------- Atualização ----------

    private fun onUpdateAvailable(release: Updater.Release, manual: Boolean) {
        if (!resumed) {
            pendingRelease = release // não interrompe o filme/HDMI; mostra ao voltar
            return
        }
        val prefs = getSharedPreferences("hy320", MODE_PRIVATE)
        val postponedAt = prefs.getLong("postponed_${release.versionCode}", 0L)
        // Se a pessoa escolheu "Depois", só pergunta de novo em 6 horas (ou pelo botão ⟳).
        if (!manual && System.currentTimeMillis() - postponedAt < UPDATE_INTERVAL_MS) return
        prefs.edit().putLong("postponed_${release.versionCode}", System.currentTimeMillis()).apply()
        startActivity(UpdateActivity.intent(this, release))
    }

    /** Depois de uma atualização, avisa na tela qual versão acabou de chegar. */
    private fun announceUpdate() {
        val prefs = getSharedPreferences("hy320", MODE_PRIVATE)
        val previous = prefs.getInt("lastVersion", 0)
        if (previous != 0 && previous < BuildConfig.VERSION_CODE) {
            // Diz se a volta foi automática (pelo aviso do Android) ou se a pessoa abriu a mão.
            val how = if (intent?.getBooleanExtra(EXTRA_JUST_UPDATED, false) == true) " · voltou sozinho" else ""
            handler.postDelayed({ showStatus("Atualizado: v$previous → $versionText ✓$how") }, 1_000L)
        }
        prefs.edit().putInt("lastVersion", BuildConfig.VERSION_CODE).apply()
    }

    /** Aviso que desliza por cima da tela e some sozinho (não mexe na barra de cima). */
    private fun showStatus(message: String) {
        handler.removeCallbacks(hideStatus)
        statusPill.text = message
        if (statusPill.visibility != View.VISIBLE) {
            statusPill.translationY = -16f * resources.displayMetrics.density
            statusPill.alpha = 0f
            statusPill.visibility = View.VISIBLE
        }
        statusPill.animate().alpha(1f).translationY(0f)
            .setDuration(300L).setInterpolator(DecelerateInterpolator(2f)).start()
        handler.postDelayed(hideStatus, STATUS_TIMEOUT_MS)
    }

    companion object {
        const val EXTRA_JUST_UPDATED = "justUpdated"
        private const val KEY_HDMI = "hdmi"
        private const val KEY_YOUTUBE = "youtube"
        private const val KEY_NETFLIX = "netflix"
        const val GRID_COLUMNS = 6
        val SETTINGS_LABEL = Regex("configura|settings|defini", RegexOption.IGNORE_CASE)
        const val FIRST_CHECK_DELAY_MS = 20_000L
        const val UPDATE_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val RECHECK_AFTER_MS = 30 * 60 * 1000L
        const val STATUS_TIMEOUT_MS = 5_000L
    }
}
