package com.youssef.caffeineauto

import android.graphics.drawable.Drawable

data class AppEntry(
    val packageName: String,
    val label: String,
    val icon: Drawable,
    val selected: Boolean = false
)
