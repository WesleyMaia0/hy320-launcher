package com.hy320.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Um item da grade: um app, ou o atalho para os apps ocultos. */
sealed class GridItem {
    data class App(val entry: AppEntry) : GridItem()
    data class Hidden(val count: Int) : GridItem()
}

class AppsAdapter(
    private val onClick: (GridItem, View) -> Unit,
    private val onLongClick: (GridItem, View) -> Unit = { _, _ -> },
) : RecyclerView.Adapter<AppsAdapter.Holder>() {

    private var items: List<GridItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submit(list: List<GridItem>) {
        items = list
        notifyDataSetChanged()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val label: TextView = view.findViewById(R.id.appLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        FocusAnim.attach(view, SCALE)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        when (item) {
            is GridItem.App -> {
                holder.icon.setImageDrawable(item.entry.image)
                holder.label.text = item.entry.label
            }
            is GridItem.Hidden -> {
                holder.icon.setImageResource(R.drawable.ic_hidden)
                holder.label.text = "Apps ocultos (${item.count})"
            }
        }
        holder.itemView.setOnClickListener { onClick(item, it) }
        holder.itemView.setOnLongClickListener {
            onLongClick(item, it)
            true
        }
        FocusAnim.snap(holder.itemView, SCALE)
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = when (val item = items[position]) {
        is GridItem.App -> item.entry.packageName.hashCode().toLong()
        is GridItem.Hidden -> -1L
    }

    private companion object {
        const val SCALE = 1.12f
    }
}
