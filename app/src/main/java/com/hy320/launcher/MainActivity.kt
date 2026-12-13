package com.hy320.launcher

import android.app.Activity
import android.app.ActivityOptions
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.Executors

class MainActivity : Activity() {

    /** Um cartão de destaque e os pacotes que podem atendê-lo (versão TV primeiro). */
    private class Featured(
        val card: View,
        val title: String,
        val packages: List<String>,
        var app: AppEntry? = null,
    )

    private lateinit var repo: AppRepository
    private lateinit var updater: Updater
    private lateinit var adapter: AppsAdapter
    private lateinit var status: TextView
    private lateinit var hdmiCard: View
    private lateinit var featured: List<Featured>
    private lateinit var makeDefaultButton: View
    private var askedThisSession = false
    private var resumed = false
    private var pendingRelease: Updater.Release? = null
    private lateinit var search: EditText
    private lateinit var gridTitle: TextView
    private lateinit var grid: RecyclerView
    private lateinit var searchActions: View
    private var gridApps: List<AppEntry> = emptyList()
    private var results: List<AppEntry> = emptyList()
    private var query = ""

    private var apps: List<AppEntry> = emptyList()
    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val versionText = "v${BuildConfig.VERSION_CODE}"

    private val periodicCheck = object : Runnable {
        override fun run() {
            updater.check(manual = false)
            handler.postDelayed(this, UPDATE_INTERVAL_MS)
        }
    }

    private val resetStatus = Runnable { status.text = versionText }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = reloadApps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = AppRepository(this)
        status = findViewById(R.id.status)
        status.text = versionText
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
        hdmiCard.requestFocus()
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

    /** A tela inicial não fecha com o Voltar; se houver pesquisa, ele limpa a pesquisa. */
    @Deprecated("Tela inicial ignora o Voltar")
    override fun onBackPressed() {
        if (query.isNotEmpty()) {
            search.setText("")
            hdmiCard.requestFocus()
        }
    }

    // ---------- Montagem da tela ----------

    private fun setupFeatured() {
        hdmiCard = findViewById(R.id.cardHdmi)
        bindCard(hdmiCard, getString(R.string.hdmi), getDrawable(R.drawable.ic_hdmi), "")
        hdmiCard.setOnClickListener { openHdmi(it) }
        FocusAnim.attach(hdmiCard, FEATURED_SCALE)

        featured = listOf(
            Featured(
                findViewById(R.id.cardYoutube), getString(R.string.youtube),
                listOf("com.google.android.youtube.tv", "com.google.android.youtube", "com.liskovsoft.smarttubetv.beta"),
            ),
            Featured(
                findViewById(R.id.cardNetflix), getString(R.string.netflix),
                listOf("com.netflix.ninja", "com.netflix.mediaclient"),
            ),
        )
        for (item in featured) {
            bindCard(item.card, item.title, null, "")
            item.card.setOnClickListener { view ->
                val app = item.app
                if (app != null) launch(app, view) else openStore(item.title, item.packages.first())
            }
            FocusAnim.attach(item.card, FEATURED_SCALE)
        }
    }

    private fun bindCard(card: View, title: String, image: android.graphics.drawable.Drawable?, sub: String) {
        card.findViewById<TextView>(R.id.featTitle).text = title
        card.findViewById<TextView>(R.id.featSub).text = sub
        card.findViewById<ImageView>(R.id.featIcon).setImageDrawable(image)
    }

    private fun setupGrid() {
        grid = findViewById(R.id.appsGrid)
        gridTitle = findViewById(R.id.gridTitle)
        adapter = AppsAdapter { app, view -> launch(app, view) }
        grid.layoutManager = GridLayoutManager(this, GRID_COLUMNS)
        grid.adapter = adapter
        grid.itemAnimator = null // evita "piscar" quando a lista de apps muda
    }

    private fun setupTopBar() {
        val update = findViewById<View>(R.id.btnUpdate)
        val settings = findViewById<View>(R.id.btnSettings)
        val optimize = findViewById<View>(R.id.btnOptimize)
        makeDefaultButton = findViewById(R.id.btnMakeDefault)
        update.setOnClickListener { updater.check(manual = true) }
        settings.setOnClickListener { SystemScreens.openTvSettings(this) }
        optimize.setOnClickListener { startActivity(Intent(this, OptimizeActivity::class.java)) }
        makeDefaultButton.setOnClickListener { askToBeDefault() }
        FocusAnim.attach(update, 1.15f)
        FocusAnim.attach(settings, 1.15f)
        FocusAnim.attach(optimize, 1.15f)
        FocusAnim.attach(makeDefaultButton, 1.1f)
        setupSearch()
    }

    // ---------- Pesquisa ----------

    private fun setupSearch() {
        search = findViewById(R.id.search)
        searchActions = findViewById(R.id.searchActions)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
        })
        search.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_SEARCH && actionId != EditorInfo.IME_ACTION_DONE) {
                return@setOnEditorActionListener false
            }
            hideKeyboard()
            when {
                query.isEmpty() -> Unit
                results.size == 1 -> launch(results[0], search)
                results.isNotEmpty() -> grid.post { grid.getChildAt(0)?.requestFocus() }
                else -> findViewById<View>(R.id.searchYoutube).requestFocus()
            }
            true
        }

        val youtube = findViewById<TextView>(R.id.searchYoutube)
        val web = findViewById<TextView>(R.id.searchWeb)
        val store = findViewById<TextView>(R.id.searchStore)
        youtube.setOnClickListener { searchYoutube(query) }
        web.setOnClickListener { searchWeb(query) }
        store.setOnClickListener { searchStore(query) }
        listOf(youtube, web, store).forEach { FocusAnim.attach(it, 1.08f) }
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    private fun applyFilter() {
        if (query.isEmpty()) {
            results = emptyList()
            gridTitle.text = getString(R.string.meus_apps)
            searchActions.visibility = View.GONE
            adapter.submit(gridApps)
            return
        }
        val q = normalize(query)
        results = apps.filter { normalize(it.label).contains(q) || it.packageName.contains(q) }
        gridTitle.text = if (results.isEmpty()) {
            "Nenhum app com “$query”: pesquise fora dos apps"
        } else {
            "Apps encontrados: ${results.size}"
        }
        findViewById<TextView>(R.id.searchYoutube).text = "YouTube: “$query”"
        findViewById<TextView>(R.id.searchWeb).text = "Web: “$query”"
        findViewById<TextView>(R.id.searchStore).text = "Loja: “$query”"
        searchActions.visibility = View.VISIBLE
        adapter.submit(results)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(search.windowToken, 0)
    }

    private fun encoded(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun searchYoutube(text: String) {
        val pkg = featured[0].app?.packageName
        val attempts = buildList {
            if (pkg != null) {
                add(Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(SearchManager.QUERY, text))
                add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${encoded(text)}")).setPackage(pkg))
            }
            add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${encoded(text)}")))
        }
        if (!startFirst(attempts)) toast("Instale o YouTube para pesquisar vídeos")
    }

    private fun searchWeb(text: String) {
        val attempts = listOf(
            Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${encoded(text)}")),
        )
        if (!startFirst(attempts)) toast("Instale um navegador para pesquisar na web")
    }

    private fun searchStore(text: String) {
        val attempts = listOf(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${encoded(text)}")))
        if (!startFirst(attempts)) toast("Instale uma loja (Aurora Store) para buscar apps")
    }

    /** Tenta abrir cada intent na ordem; para no primeiro que funcionar. */
    private fun startFirst(intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: ActivityNotFoundException) {
                continue
            } catch (e: SecurityException) {
                continue
            }
        }
        return false
    }

    // ---------- Tela inicial padrão ----------

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // Atualização encontrada enquanto outro app estava aberto: mostra agora.
        pendingRelease?.let { pendingRelease = null; onUpdateAvailable(it, manual = false) }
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
            toast("Este projetor não permite trocar a tela inicial por aqui")
        }
    }

    @Deprecated("Usado pelo pedido de tela inicial padrão")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == DefaultHome.REQUEST_CODE && DefaultHome.isDefault(this)) {
            makeDefaultButton.visibility = View.GONE
            hdmiCard.requestFocus()
            toast("Pronto! HY320 Home agora é a tela inicial")
        }
    }

    /** Entrada suave: cada bloco sobe e aparece em sequência. */
    private fun playIntro() {
        val offset = 36f * resources.displayMetrics.density
        val views = listOf(
            findViewById<View>(R.id.topBar),
            hdmiCard, featured[0].card, featured[1].card,
            findViewById(R.id.gridTitle), findViewById(R.id.appsGrid),
        )
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = offset
            v.animate()
                .alpha(1f).translationY(0f)
                .setStartDelay(80L * i).setDuration(480L)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
    }

    // ---------- Dados ----------

    private fun reloadApps() {
        if (io.isShutdown) return
        io.execute {
            val list = repo.loadApps()
            handler.post {
                apps = list
                val featuredPackages = mutableSetOf<String>()
                for (item in featured) {
                    item.app = item.packages.firstNotNullOfOrNull { pkg -> list.firstOrNull { it.packageName == pkg } }
                    val app = item.app
                    if (app != null) {
                        featuredPackages += app.packageName
                        bindCard(item.card, item.title, app.image, "")
                    } else {
                        bindCard(item.card, item.title, getDrawable(R.drawable.ic_launcher), "Toque para instalar")
                    }
                }
                hdmiCard.findViewById<TextView>(R.id.featSub).text = HdmiLauncher.describe(this, list)
                gridApps = list.filterNot { it.packageName in featuredPackages }
                applyFilter()
            }
        }
    }

    // ---------- Ações ----------

    private fun launch(app: AppEntry, source: View) {
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        // O app "nasce" do cartão escolhido.
        val options = ActivityOptions.makeScaleUpAnimation(source, 0, 0, source.width, source.height)
        try {
            startActivity(intent, options.toBundle())
        } catch (e: Exception) {
            toast("Não foi possível abrir ${app.label}")
        }
    }

    private fun openHdmi(source: View) {
        val ok = HdmiLauncher.launch(this, apps) { launch(it, source) }
        if (!ok) toast("Entrada HDMI não encontrada neste aparelho")
    }

    private fun openStore(title: String, pkg: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast("Instale uma loja (Aurora Store) para baixar o $title")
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
            handler.postDelayed({
                showStatus("Atualizado: v$previous → $versionText ✓")
                Toast.makeText(this, "HY320 Home atualizada para $versionText", Toast.LENGTH_LONG).show()
            }, 1_000L)
        }
        prefs.edit().putInt("lastVersion", BuildConfig.VERSION_CODE).apply()
    }

    private fun showStatus(message: String) {
        status.text = message
        handler.removeCallbacks(resetStatus)
        handler.postDelayed(resetStatus, STATUS_TIMEOUT_MS)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val GRID_COLUMNS = 6
        const val FEATURED_SCALE = 1.06f
        const val FIRST_CHECK_DELAY_MS = 20_000L
        const val UPDATE_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val STATUS_TIMEOUT_MS = 8_000L
        const val RECHECK_AFTER_MS = 30 * 60 * 1000L
    }
}
