package com.hy320.launcher

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Menu roxo que aparece ao segurar o OK do controle sobre um app. */
object AppMenu {

    class Option(val label: String, val action: () -> Unit)

    fun show(activity: Activity, title: String, icon: Drawable?, options: List<Option>) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_menu)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        dialog.findViewById<TextView>(R.id.menuTitle).text = title
        dialog.findViewById<ImageView>(R.id.menuIcon).setImageDrawable(icon)
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)
        val inflater = LayoutInflater.from(activity)

        options.forEachIndexed { index, option ->
            val button = inflater.inflate(R.layout.item_menu_option, container, false) as TextView
            button.text = option.label
            button.setOnClickListener {
                dialog.dismiss()
                option.action()
            }
            FocusAnim.attach(button, 1.05f)
            container.addView(button)
            if (index == 0) button.post { button.requestFocus() }
        }
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
