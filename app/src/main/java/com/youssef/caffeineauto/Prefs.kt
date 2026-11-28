package com.youssef.caffeineauto

import android.content.Context

/**
 * Small typed wrapper around SharedPreferences. All state lives on-device.
 */
class Prefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var automationEnabled: Boolean
        get() = sp.getBoolean(KEY_AUTOMATION, true)
        set(value) = sp.edit().putBoolean(KEY_AUTOMATION, value).apply()

    /** Fallback for ROMs that ignore screen wake locks: pin the system timeout to "never". */
    var fallbackTimeout: Boolean
        get() = sp.getBoolean(KEY_FALLBACK, false)
        set(value) = sp.edit().putBoolean(KEY_FALLBACK, value).apply()

    var savedScreenTimeout: Int
        get() = sp.getInt(KEY_SAVED_TIMEOUT, -1)
        set(value) = sp.edit().putInt(KEY_SAVED_TIMEOUT, value).apply()

    var timeoutManaged: Boolean
        get() = sp.getBoolean(KEY_TIMEOUT_MANAGED, false)
        set(value) = sp.edit().putBoolean(KEY_TIMEOUT_MANAGED, value).apply()

    /** Avoid re-prompting Magisk on every launch after the first automatic attempt. */
    var autoRootTried: Boolean
        get() = sp.getBoolean(KEY_AUTO_ROOT_TRIED, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_ROOT_TRIED, value).apply()

    fun selected(): Set<String> =
        sp.getStringSet(KEY_SELECTED, emptySet())?.toSet() ?: emptySet()

    fun setSelected(packages: Set<String>) {
        sp.edit().putStringSet(KEY_SELECTED, HashSet(packages)).apply()
    }

    fun isSelected(packageName: String): Boolean = selected().contains(packageName)

    private companion object {
        const val NAME = "settings"
        const val KEY_AUTOMATION = "automation_enabled"
        const val KEY_FALLBACK = "fallback_timeout"
        const val KEY_SELECTED = "selected_packages"
        const val KEY_SAVED_TIMEOUT = "saved_screen_timeout"
        const val KEY_TIMEOUT_MANAGED = "timeout_managed"
        const val KEY_AUTO_ROOT_TRIED = "auto_root_tried"
    }
}
