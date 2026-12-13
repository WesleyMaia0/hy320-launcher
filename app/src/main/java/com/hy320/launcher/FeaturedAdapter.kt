package com.hy320.launcher

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Um cartão grande dos destaques. [app] é nulo para o HDMI e para apps ainda não instalados. */
class FeaturedItem(
    val key: String,
    val title: String,
    val image: Drawable?,
    val sub: String,
    val app: AppEntry?,
    val storePackage: String? = null,
    /** Cor do cartão quando ele mostra só a logo (apps instalados). Nulo: cartão com nome (ex.: HDMI). */
    val logoBg: Int? = null,
) {
    val logoOnly: Boolean get() = logoBg != null
}

class FeaturedAdapter(
    private val onClick: (FeaturedItem, View) -> Unit,
    private val onLongClick: (FeaturedItem, View) -> Unit,
) : RecyclerView.Adapter<FeaturedAdapter.Holder>() {

    private var items: List<FeaturedItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submit(list: List<FeaturedItem>) {
        items = list
        notifyDataSetChanged()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.featIcon)
        val title: TextView = view.findViewById(R.id.featTitle)
        val sub: TextView = view.findViewById(R.id.featSub)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.card_featured, parent, false)
        // Três cartões cabem na largura; se houver mais, a fileira rola para o lado.
        val gap = (24 * parent.resources.displayMetrics.density).toInt()
        val width = if (parent.width > 0) (parent.width - 2 * gap) / 3 else (300 * parent.resources.displayMetrics.density).toInt()
        view.layoutParams = RecyclerView.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT).apply {
            marginEnd = gap
        }
        FocusAnim.attach(view, SCALE)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.icon.setImageDrawable(item.image)
        holder.title.text = item.title
        holder.sub.text = item.sub
        val logoOnly = item.logoOnly
        holder.title.visibility = if (logoOnly) View.GONE else View.VISIBLE
        holder.sub.visibility = if (logoOnly) View.GONE else View.VISIBLE
        holder.itemView.contentDescription = item.title
        if (item.logoBg != null) {
            holder.itemView.background = LogoArt.cardBackground(holder.itemView.context, item.logoBg)
        } else {
            holder.itemView.setBackgroundResource(R.drawable.card_featured_bg)
        }
        holder.itemView.clipToOutline = true
        val density = holder.itemView.resources.displayMetrics.density
        (holder.icon.layoutParams as ViewGroup.MarginLayoutParams).apply {
            // Só a logo: ocupa o cartão inteiro. Com texto: 100dp acima do nome.
            height = if (logoOnly) ViewGroup.LayoutParams.MATCH_PARENT else (100 * density).toInt()
            bottomMargin = if (logoOnly) 0 else (18 * density).toInt()
            holder.icon.layoutParams = this
        }
        holder.itemView.setOnClickListener { onClick(item, it) }
        holder.itemView.setOnLongClickListener {
            onLongClick(item, it)
            true
        }
        FocusAnim.snap(holder.itemView, SCALE)
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].key.hashCode().toLong()

    private companion object {
        const val SCALE = 1.06f
    }
}
