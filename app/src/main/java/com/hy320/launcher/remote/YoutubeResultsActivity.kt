package com.hy320.launcher.remote

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.hy320.launcher.Actions
import com.hy320.launcher.FocusAnim
import com.hy320.launcher.R
import org.json.JSONTokener
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * Pesquisa do YouTube feita pela própria HY320 Home: o YouTube da TV não aceita receber uma
 * pesquisa de fora (só abre a tela inicial dele). Aqui aparecem os vídeos com miniatura e número;
 * escolha com o controle, com as setas do site ou falando "toca o segundo". O vídeo escolhido
 * abre direto no YouTube (isso o YouTube da TV sempre aceita).
 */
class YoutubeResultsActivity : Activity() {

    data class Video(val id: String, val title: String, val channel: String, val length: String)

    private val main = Handler(Looper.getMainLooper())
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var grid: RecyclerView
    private var videos: List<Video> = emptyList()
    private var searchId = 0

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_main)
            setPadding(dp(48), dp(30), dp(48), dp(20))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(TextView(this).apply {
            text = "▶"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xFFFF0033.toInt())
            }
        }, LinearLayout.LayoutParams(dp(52), dp(36)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, 0, 0)
        }
        title = TextView(this).apply {
            textSize = 24f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        status = TextView(this).apply {
            textSize = 14f
            setTextColor(0xB3FFFFFF.toInt())
        }
        texts.addView(title)
        texts.addView(status)
        head.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(head)

        grid = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@YoutubeResultsActivity, 4)
            clipToPadding = false
            clipChildren = false
            setPadding(dp(8), dp(22), dp(8), dp(22))
            adapter = Adapter()
            itemAnimator = null
        }
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    private fun handle(intent: Intent) {
        val query = intent.getStringExtra(EXTRA_QUERY).orEmpty().trim()
        if (query.isEmpty()) {
            finish()
            return
        }
        val id = ++searchId
        title.text = "YouTube: “$query”"
        status.text = "Pesquisando…"
        videos = emptyList()
        grid.adapter?.notifyDataSetChanged()
        io.execute {
            val found = try {
                search(query)
            } catch (e: Exception) {
                null
            }
            main.post {
                if (id != searchId || isFinishing) return@post
                when {
                    found == null -> status.text = "Não consegui pesquisar agora. Confira a internet do projetor."
                    found.isEmpty() -> status.text = "Nenhum vídeo encontrado."
                    else -> {
                        videos = found
                        status.text = "${found.size} vídeos · escolha com o controle ou diga \"toca o primeiro\", \"toca o 3\"…"
                        grid.adapter?.notifyDataSetChanged()
                        grid.post { grid.getChildAt(0)?.requestFocus() }
                    }
                }
            }
        }
    }

    /** Toca o vídeo de número [n] (1 = o primeiro). Usado pela voz. */
    private fun play(n: Int): Video? {
        val v = videos.getOrNull(n - 1) ?: return null
        playVideo(this, v.id)
        return v
    }

    private inner class Holder(val card: LinearLayout, val thumb: ImageView, val number: TextView, val length: TextView,
                               val name: TextView, val channel: TextView) : RecyclerView.ViewHolder(card)

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = videos.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val card = LinearLayout(this@YoutubeResultsActivity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.card_app_bg)
                setPadding(dp(8), dp(8), dp(8), dp(10))
                isFocusable = true
                isClickable = true
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(10), dp(10), dp(10), dp(10))
                }
            }
            FocusAnim.attach(card, 1.07f)
            val frame = FrameLayout(this@YoutubeResultsActivity)
            val thumb = ImageView(this@YoutubeResultsActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(0xFF1C0842.toInt())
                }
            }
            frame.addView(thumb, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(118)))
            fun badge(gravity: Int) = TextView(this@YoutubeResultsActivity).apply {
                textSize = 13f
                setTextColor(0xFFFFFFFF.toInt())
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(0xCC000000.toInt())
                }
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity).apply {
                    setMargins(dp(6), dp(6), dp(6), dp(6))
                }
            }
            val number = badge(Gravity.TOP or Gravity.START).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    colors = intArrayOf(0xFF9B4DFF.toInt(), 0xFF3D6BFF.toInt())
                    orientation = GradientDrawable.Orientation.LEFT_RIGHT
                }
            }
            val length = badge(Gravity.BOTTOM or Gravity.END)
            frame.addView(number)
            frame.addView(length)
            card.addView(frame)
            val name = TextView(this@YoutubeResultsActivity).apply {
                textSize = 14f
                setTextColor(0xFFFFFFFF.toInt())
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(2), dp(8), dp(2), 0)
                minLines = 2
            }
            val channel = TextView(this@YoutubeResultsActivity).apply {
                textSize = 12f
                setTextColor(0xB3FFFFFF.toInt())
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(2), dp(2), dp(2), 0)
            }
            card.addView(name)
            card.addView(channel)
            return Holder(card, thumb, number, length, name, channel)
        }

        override fun onBindViewHolder(h: Holder, position: Int) {
            val v = videos[position]
            h.number.text = "${position + 1}"
            h.length.text = v.length
            h.length.visibility = if (v.length.isEmpty()) View.GONE else View.VISIBLE
            h.name.text = v.title
            h.channel.text = v.channel
            h.card.setOnClickListener { playVideo(this@YoutubeResultsActivity, v.id) }
            FocusAnim.snap(h.card, 1.07f)
            h.thumb.tag = v.id
            val cached = thumbs.get(v.id)
            if (cached != null) {
                h.thumb.setImageBitmap(cached)
            } else {
                h.thumb.setImageDrawable(null)
                io.execute {
                    val bmp = try {
                        val c = URL("https://i.ytimg.com/vi/${v.id}/mqdefault.jpg").openConnection() as HttpURLConnection
                        c.connectTimeout = 5000
                        c.readTimeout = 8000
                        c.inputStream.use { BitmapFactory.decodeStream(it) }.also { c.disconnect() }
                    } catch (e: Exception) {
                        null
                    } ?: return@execute
                    thumbs.put(v.id, bmp)
                    main.post { if (h.thumb.tag == v.id) h.thumb.setImageBitmap(bmp) }
                }
            }
        }
    }

    companion object {
        const val EXTRA_QUERY = "query"
        private val io = Executors.newFixedThreadPool(4)
        private val thumbs = LruCache<String, Bitmap>(40)
        @Volatile private var current: WeakReference<YoutubeResultsActivity>? = null

        val isShowing get() = current?.get()?.let { !it.isFinishing } == true

        fun show(context: Context, query: String): Boolean = try {
            context.startActivity(
                Intent(context, YoutubeResultsActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_QUERY, query)
            )
            true
        } catch (e: Exception) {
            false
        }

        /** Toca o vídeo de número [n] da tela aberta (precisa rodar na thread principal). */
        fun playNumber(n: Int): Video? = current?.get()?.play(n)

        /** Abre um vídeo direto no YouTube da TV. */
        fun playVideo(context: Context, id: String): Boolean {
            val url = Uri.parse("https://www.youtube.com/watch?v=$id")
            val pkg = Actions.YOUTUBE_PACKAGES.firstOrNull {
                try {
                    context.packageManager.getPackageInfo(it, 0)
                    true
                } catch (e: Exception) {
                    false
                }
            }
            val attempts = buildList {
                if (pkg != null) add(Intent(Intent.ACTION_VIEW, url).setPackage(pkg))
                add(Intent(Intent.ACTION_VIEW, url))
            }
            return attempts.any {
                try {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                } catch (e: Exception) {
                    false
                }
            }
        }

        /** Lê a página de resultados do YouTube e pega os vídeos (sem anúncios e playlists). */
        fun search(query: String, limit: Int = 16): List<Video> {
            val address = "https://www.youtube.com/results?search_query=${URLEncoder.encode(query, "UTF-8")}&hl=pt-BR&gl=BR"
            val c = URL(address).openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 10000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
            c.setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9")
            c.setRequestProperty("Cookie", "CONSENT=YES+1")
            val html = try {
                c.inputStream.bufferedReader().use { it.readText() }
            } finally {
                c.disconnect()
            }
            val str = "\"((?:[^\"\\\\]|\\\\.)*)\""
            val titleRe = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":$str")
            val channelRe = Regex("\"(?:ownerText|longBylineText)\":\\{\"runs\":\\[\\{\"text\":$str")
            val lengthRe = Regex("\"lengthText\":\\{.{0,300}?\"simpleText\":\"([^\"]*)\"", RegexOption.DOT_MATCHES_ALL)
            val out = mutableListOf<Video>()
            val seen = HashSet<String>()
            for (m in Regex("\"videoRenderer\":\\{\"videoId\":\"([\\w-]{11})\"").findAll(html)) {
                val id = m.groupValues[1]
                if (!seen.add(id)) continue
                var block = html.substring(m.range.last + 1, minOf(html.length, m.range.last + 7000))
                val next = block.indexOf("\"videoRenderer\":{")
                if (next > 0) block = block.substring(0, next)
                val title = titleRe.find(block)?.groupValues?.get(1)?.let(::unescape) ?: continue
                val channel = channelRe.find(block)?.groupValues?.get(1)?.let(::unescape).orEmpty()
                val length = lengthRe.find(block)?.groupValues?.get(1).orEmpty()
                out += Video(id, title, channel, length)
                if (out.size >= limit) break
            }
            return out
        }

        private fun unescape(raw: String): String = try {
            JSONTokener("\"$raw\"").nextValue() as String
        } catch (e: Exception) {
            raw
        }
    }
}
