package com.hy320.launcher

import android.app.Activity
import android.app.ActivityOptions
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
import android.provider.Settings
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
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
        updater = Updater(this, ::showStatus)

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
        val grid = findViewById<RecyclerView>(R.id.appsGrid)
        adapter = AppsAdapter { app, view -> launch(app, view) }
        grid.layoutManager = GridLayoutManager(this, GRID_COLUMNS)
        grid.adapter = adapter
        grid.itemAnimator = null // evita "piscar" quando a lista de apps muda
    }

    private fun setupTopBar() {
        val update = findViewById<View>(R.id.btnUpdate)
        val settings = findViewById<View>(R.id.btnSettings)
        makeDefaultButton = findViewById(R.id.btnMakeDefault)
        update.setOnClickListener { updater.check(manual = true) }
        settings.setOnClickListener { openSettings() }
        makeDefaultButton.setOnClickListener { askToBeDefault() }
        FocusAnim.attach(update, 1.15f)
        FocusAnim.attach(settings, 1.15f)
        FocusAnim.attach(makeDefaultButton, 1.1f)
    }

    // ---------- Tela inicial padrão ----------

    override fun onResume() {
        super.onResume()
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
                adapter.submit(list.filterNot { it.packageName in featuredPackages })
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

    /** Abre o menu Android completo (escondido pelo fabricante). */
    private fun openSettings() {
        val tvSettings = Intent().setComponent(
            ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(tvSettings)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: Exception) {
                toast("Configurações indisponíveis")
            }
        }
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
    }
}
