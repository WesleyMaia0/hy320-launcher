package com.hy320.launcher

import android.content.ComponentName
import android.graphics.drawable.Drawable

/** Um app instalado que pode ser aberto pela tela inicial. */
data class AppEntry(
    val label: String,
    val packageName: String,
    val component: ComponentName,
    val image: Drawable,
    val isBanner: Boolean,
)
