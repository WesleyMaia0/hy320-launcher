package com.hy320.launcher

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.Normalizer
import java.util.concurrent.Executors

/** Tela de pesquisa com teclado próprio (estilo YouTube), nas cores do sistema. */
class SearchActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var queryText: TextView
    private lateinit var queryHint: TextView
    private lateinit var resultsTitle: TextView
    private lateinit var searchActions: View
    private lateinit var adapter: AppsAdapter

    private var apps: List<AppEntry> = emptyList()
    private var query = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)

        queryText = findViewById(R.id.queryText)
        queryHint = findViewById(R.id.queryHint)
        resultsTitle = findViewById(R.id.resultsTitle)
        searchActions = findViewById(R.id.searchActions)

        // Cursor piscando.
        ObjectAnimator.ofFloat(findViewById(R.id.cursor), View.ALPHA, 1f, 0f).apply {
            duration = 550
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }

        val results = findViewById<RecyclerView>(R.id.results)
        adapter = AppsAdapter({ item, view ->
            if (item is GridItem.App) Actions.launch(this, item.entry, view)
        })
        results.layoutManager = GridLayoutManager(this, 4)
        results.adapter = adapter
        results.itemAnimator = null

        val youtube = findViewById<TextView>(R.id.searchYoutube)
        val web = findViewById<TextView>(R.id.searchWeb)
        val store = findViewById<TextView>(R.id.searchStore)
        youtube.setOnClickListener { Actions.searchYoutube(this, query.toString(), youtubePackage()) }
        web.setOnClickListener { Actions.searchWeb(this, query.toString()) }
        store.setOnClickListener { Actions.searchStore(this, query.toString()) }
        listOf(youtube, web, store).forEach { FocusAnim.attach(it, 1.08f) }

        buildKeyboard()
        refresh()

        io.execute {
            val hidden = HomePrefs.hidden(this)
            val list = AppRepository(this).loadApps().filterNot { it.packageName in hidden }
            handler.post {
                apps = list
                refresh()
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        io.shutdown()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.stay, R.anim.fade_out)
    }

    // ---------- Teclado ----------

    private fun buildKeyboard() {
        val grid = findViewById<GridLayout>(R.id.keyboard)
        val keys = ('a'..'z').map { it.toString() } + ('1'..'9').map { it.toString() } + "0"
        var first: View? = null
        for (k in keys) {
            val key = addKey(grid, k, 1) { type(k) }
            if (first == null) first = key
        }
        addKey(grid, "Espaço", 4) { type(" ") }
        addKey(grid, "Apagar", 2) { backspace() }
        addKey(grid, "Limpar", 3) { clear() }
        addKey(grid, "Pesquisar", 3) { focusResults() }
        first?.requestFocus()
    }

    private fun addKey(grid: GridLayout, label: String, span: Int, onPress: () -> Unit): View {
        val density = resources.displayMetrics.density
        val keyW = (56 * density).toInt()
        val keyH = (44 * density).toInt()
        val margin = (3 * density).toInt()
        val key = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = if (label.length > 1) 14f else 19f
            setTextColor(getColor(R.color.branco))
            setBackgroundResource(R.drawable.key_bg)
            isFocusable = true
            isClickable = true
            setOnClickListener { onPress() }
        }
        val params = GridLayout.LayoutParams(
            GridLayout.spec(GridLayout.UNDEFINED, 1),
            GridLayout.spec(GridLayout.UNDEFINED, span),
        ).apply {
            width = keyW * span + margin * 2 * (span - 1)
            height = keyH
            setMargins(margin, margin, margin, margin)
        }
        grid.addView(key, params)
        FocusAnim.attach(key, 1.12f)
        return key
    }

    /** Também aceita teclado físico/controle com teclas. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DEL) {
            backspace()
            return true
        }
        val ch = event.unicodeChar
        if (ch != 0 && !event.isCtrlPressed) {
            val c = ch.toChar()
            if (c.isLetterOrDigit() || c == ' ') {
                type(c.lowercaseChar().toString())
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun type(text: String) {
        if (query.length >= 40) return
        if (text == " " && (query.isEmpty() || query.endsWith(" "))) return
        query.append(text)
        refresh()
    }

    private fun backspace() {
        if (query.isNotEmpty()) {
            query.deleteCharAt(query.length - 1)
            refresh()
        }
    }

    private fun clear() {
        query.clear()
        refresh()
    }

    private fun focusResults() {
        val results = findViewById<RecyclerView>(R.id.results)
        when {
            results.childCount > 0 -> results.getChildAt(0).requestFocus()
            searchActions.visibility == View.VISIBLE -> findViewById<View>(R.id.searchYoutube).requestFocus()
        }
    }

    // ---------- Resultados ----------

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

    private fun youtubePackage(): String? =
        Actions.YOUTUBE_PACKAGES.firstOrNull { pkg -> apps.any { it.packageName == pkg } }

    private fun refresh() {
        val q = query.toString().trim()
        queryText.text = query
        queryHint.visibility = if (query.isEmpty()) View.VISIBLE else View.GONE

        if (q.isEmpty()) {
            resultsTitle.text = "Todos os apps"
            searchActions.visibility = View.GONE
            adapter.submit(apps.map { GridItem.App(it) })
            return
        }
        val nq = normalize(q)
        val found = apps.filter { normalize(it.label).contains(nq) }
        resultsTitle.text = if (found.isEmpty()) "Nenhum app com “$q”" else "Apps encontrados: ${found.size}"
        findViewById<TextView>(R.id.searchYoutube).text = "YouTube: “$q”"
        findViewById<TextView>(R.id.searchWeb).text = "Web: “$q”"
        findViewById<TextView>(R.id.searchStore).text = "Loja: “$q”"
        searchActions.visibility = View.VISIBLE
        adapter.submit(found.map { GridItem.App(it) })
    }
}
