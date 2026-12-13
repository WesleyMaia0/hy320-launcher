package com.hy320.launcher

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppsAdapter(
    private val onClick: (AppEntry, View) -> Unit,
) : RecyclerView.Adapter<AppsAdapter.Holder>() {

    private var items: List<AppEntry> = emptyList()

    init {
        setHasStableIds(true)
    }

    fun submit(list: List<AppEntry>) {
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
        val app = items[position]
        holder.icon.setImageDrawable(app.image)
        holder.label.text = app.label
        holder.itemView.setOnClickListener { onClick(app, it) }
        FocusAnim.snap(holder.itemView, SCALE)
    }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = items[position].packageName.hashCode().toLong()

    private companion object {
        const val SCALE = 1.12f
    }
}
