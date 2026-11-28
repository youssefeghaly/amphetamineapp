package com.youssef.caffeineauto

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat

/**
 * Watches the foreground app through window-state events and holds a screen wake lock while a
 * selected app is in front. The lock is released 5 seconds after leaving the app.
 *
 * It does not read window content.
 */
class WatchService : AccessibilityService() {

    private lateinit var prefs: Prefs
    private lateinit var powerManager: PowerManager
    private lateinit var keyguardManager: KeyguardManager

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var releaseRunnable: Runnable? = null
    private var timeoutWritten = false
    private var screenOn = true
    private var lastForeground: String? = null
    private var transientPackages: Set<String> = emptySet()
    private var receiversRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    deactivate("screen off")
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = powerManager.isInteractive
                    maybeReactivate()
                }
                Intent.ACTION_USER_PRESENT -> {
                    screenOn = powerManager.isInteractive
                    maybeReactivate()
                }
            }
        }
    }

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            onSettingsChanged()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = Prefs(this)
        powerManager = getSystemService(PowerManager::class.java)
        keyguardManager = getSystemService(KeyguardManager::class.java)
        screenOn = powerManager.isInteractive
        transientPackages = buildTransientPackages()

        // If a previous process died while the fallback timeout was written, restore it now.
        if (!AmphetamineState.active) restoreStaleTimeout()
        registerReceivers()

        AmphetamineState.serviceConnected = true
        broadcastState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isEmpty()) return
        if (pkg in transientPackages) return

        lastForeground = pkg
        if (!prefs.automationEnabled) return

        if (prefs.isSelected(pkg)) {
            if (screenOn) activate(pkg)
        } else if (AmphetamineState.active) {
            scheduleRelease()
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        deactivate("service stopped")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        deactivate("service stopped")
        unregisterReceivers()
        AmphetamineState.serviceConnected = false
        AmphetamineState.active = false
        AmphetamineState.activePackage = null
        broadcastState()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- state

    private fun activate(pkg: String) {
        cancelRelease()
        if (!screenOn) return

        val useTimeout = prefs.fallbackTimeout && Settings.System.canWrite(this)
        if (useTimeout && writeTimeout()) {
            releaseWakeLock()
        } else {
            restoreTimeout()
            acquireWakeLock()
        }

        if (!AmphetamineState.active || AmphetamineState.activePackage != pkg) {
            AmphetamineState.active = true
            AmphetamineState.activePackage = pkg
            AmphetamineState.reason = "active"
            broadcastState()
        }
    }

    private fun deactivate(reason: String) {
        cancelRelease()
        releaseWakeLock()
        restoreTimeout()
        if (AmphetamineState.active) {
            AmphetamineState.active = false
            AmphetamineState.activePackage = null
            AmphetamineState.reason = reason
            broadcastState()
        }
    }

    private fun scheduleRelease() {
        if (!AmphetamineState.active || releaseRunnable != null) return
        val action = Runnable {
            releaseRunnable = null
            deactivate("left foreground")
        }
        releaseRunnable = action
        handler.postDelayed(action, GRACE_MS)
    }

    private fun cancelRelease() {
        releaseRunnable?.let { handler.removeCallbacks(it) }
        releaseRunnable = null
    }

    private fun maybeReactivate() {
        if (!prefs.automationEnabled) return
        if (keyguardManager.isKeyguardLocked) return
        val pkg = lastForeground ?: return
        if (prefs.isSelected(pkg)) activate(pkg)
    }

    private fun onSettingsChanged() {
        if (!prefs.automationEnabled) {
            deactivate("paused")
            return
        }
        val activePkg = AmphetamineState.activePackage
        val foreground = lastForeground
        when {
            activePkg != null && prefs.isSelected(activePkg) -> activate(activePkg)
            foreground != null && prefs.isSelected(foreground) && screenOn -> activate(foreground)
            AmphetamineState.active -> deactivate("selection changed")
        }
    }

    // ------------------------------------------------------------ wake lock

    @SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    private fun acquireWakeLock() {
        val lock = wakeLock ?: powerManager.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK,
            "Amphetamine:screen"
        ).apply { setReferenceCounted(false) }.also { wakeLock = it }

        if (!lock.isHeld) lock.acquire()
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    // ------------------------------------------------- timeout fallback

    private fun writeTimeout(): Boolean {
        if (timeoutWritten && prefs.timeoutManaged) return true
        if (!Settings.System.canWrite(this)) return false
        return try {
            val current = Settings.System.getInt(
                contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                DEFAULT_TIMEOUT_MS
            )
            prefs.savedScreenTimeout = current
            Settings.System.putInt(
                contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                Int.MAX_VALUE
            )
            timeoutWritten = true
            prefs.timeoutManaged = true
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun restoreTimeout() {
        if (!timeoutWritten && !prefs.timeoutManaged) return
        val saved = prefs.savedScreenTimeout
        try {
            val current = Settings.System.getInt(
                contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                -1
            )
            if (saved > 0 && current == Int.MAX_VALUE) {
                Settings.System.putInt(
                    contentResolver,
                    Settings.System.SCREEN_OFF_TIMEOUT,
                    saved
                )
            }
        } catch (_: Exception) {
            // Permission revoked or setting unavailable; nothing else to do.
        } finally {
            timeoutWritten = false
            prefs.timeoutManaged = false
            prefs.savedScreenTimeout = -1
        }
    }

    private fun restoreStaleTimeout() {
        if (prefs.timeoutManaged) restoreTimeout()
    }

    // ------------------------------------------------------- system plumbing

    private fun buildTransientPackages(): Set<String> {
        val packages = mutableSetOf(
            "android",
            "com.android.systemui",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.intentresolver",
            "com.google.android.intentresolver"
        )

        val imm = getSystemService(InputMethodManager::class.java)
        imm.enabledInputMethodList.forEach { packages.add(it.packageName) }

        Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        )?.substringBefore('/')?.let { packages.add(it) }

        return packages
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            screenFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            this,
            refreshReceiver,
            IntentFilter(AmphetamineState.ACTION_REFRESH),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiversRegistered = true
    }

    private fun unregisterReceivers() {
        if (!receiversRegistered) return
        try {
            unregisterReceiver(screenReceiver)
            unregisterReceiver(refreshReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        receiversRegistered = false
    }

    private fun broadcastState() {
        sendBroadcast(Intent(AmphetamineState.ACTION_STATE).setPackage(packageName))
    }

    private companion object {
        const val GRACE_MS = 5_000L
        const val DEFAULT_TIMEOUT_MS = 30_000
    }
}
