package com.hy320.launcher

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

/** Apps que a pessoa tirou da tela inicial. Segure OK para trazer de volta. */
class HiddenAppsActivity : Activity() {

    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var adapter: AppsAdapter
    private lateinit var grid: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_hidden)
        findViewById<TextView>(R.id.screenTitle).text = "Apps ocultos"
        findViewById<TextView>(R.id.screenSub).text = "Segure OK sobre um app para mostrá-lo de novo na tela inicial"

        grid = findViewById(R.id.screenGrid)
        adapter = AppsAdapter(
            { item, view -> if (item is GridItem.App) Actions.launch(this, item.entry, view) },
            ::showMenu,
        )
        grid.layoutManager = GridLayoutManager(this, 6)
        grid.adapter = adapter
        grid.itemAnimator = null
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        io.shutdown()
        super.onDestroy()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            currentFocus?.performLongClick()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun load() {
        io.execute {
            val hidden = HomePrefs.hidden(this)
            val list = AppRepository(this).loadApps().filter { it.packageName in hidden }
            handler.post {
                adapter.submit(list.map { GridItem.App(it) })
                if (list.isEmpty()) finish() else grid.post { grid.getChildAt(0)?.requestFocus() }
            }
        }
    }

    private fun showMenu(item: GridItem, view: View) {
        if (item !is GridItem.App) return
        val app = item.entry
        AppMenu.show(this, app.label, app.image, listOf(
            AppMenu.Option("Mostrar na tela inicial") { unhide(app.packageName) },
            AppMenu.Option("Abrir") { Actions.launch(this, app, view) },
            AppMenu.Option("Desinstalar") { Actions.uninstall(this, app) {} },
        ))
    }

    private fun unhide(pkg: String) {
        val hidden = HomePrefs.hidden(this)
        hidden.remove(pkg)
        HomePrefs.setHidden(this, hidden)
        load()
    }
}
