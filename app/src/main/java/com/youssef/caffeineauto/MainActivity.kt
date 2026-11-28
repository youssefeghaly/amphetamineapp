package com.youssef.caffeineauto

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.youssef.caffeineauto.databinding.ActivityMainBinding
import com.youssef.caffeineauto.databinding.DialogAdvancedBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs
    private lateinit var adapter: AppAdapter

    private val allApps = mutableListOf<AppEntry>()
    private var query = ""
    private var receiverRegistered = false
    private var rootSetupRunning = false
    private var rootError: String? = null

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            renderStatus()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = Prefs(this)
        adapter = AppAdapter { entry -> toggle(entry.packageName) }

        binding.appList.layoutManager = LinearLayoutManager(this)
        binding.appList.adapter = adapter
        binding.appList.itemAnimator = null

        binding.automationSwitch.isChecked = prefs.automationEnabled
        binding.automationSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.automationEnabled = checked
            sendRefresh()
            if (checked && !isAccessibilityEnabled()) startRootSetup()
            renderStatus()
        }

        binding.setupButton.setOnClickListener { startRootSetup() }
        binding.advancedButton.setOnClickListener { showAdvanced() }

        binding.searchInput.doAfterTextChanged { text ->
            query = text?.toString().orEmpty()
            renderList()
        }

        renderStatus()
        updateCount()
        loadApps()
        maybeAutoRootSetup()
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                stateReceiver,
                IntentFilter(AmphetamineState.ACTION_STATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
    }

    override fun onStop() {
        if (receiverRegistered) {
            try {
                unregisterReceiver(stateReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            }
            receiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (isAccessibilityEnabled()) rootError = null
        renderStatus()
        updateCount()
    }

    // ------------------------------------------------------------ app list

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val seen = HashSet<String>()
            val entries = mutableListOf<AppEntry>()

            @Suppress("DEPRECATION")
            val resolved = pm.queryIntentActivities(intent, 0)
            for (info in resolved) {
                val pkg = info.activityInfo.packageName
                if (pkg == packageName || !seen.add(pkg)) continue
                val entry = runCatching {
                    AppEntry(
                        packageName = pkg,
                        label = info.loadLabel(pm).toString(),
                        icon = info.loadIcon(pm)
                    )
                }.getOrNull() ?: continue
                entries.add(entry)
            }

            entries.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                allApps.clear()
                allApps.addAll(entries)
                renderList()
            }
        }.start()
    }

    private fun renderList() {
        val selected = prefs.selected()
        val needle = query.trim()

        val visible = allApps.asSequence()
            .filter {
                needle.isEmpty() ||
                    it.label.contains(needle, ignoreCase = true) ||
                    it.packageName.contains(needle, ignoreCase = true)
            }
            .map { it.copy(selected = it.packageName in selected) }
            .toList()

        adapter.submitList(visible)
        updateCount()
    }

    private fun updateCount() {
        binding.countLabel.text = getString(R.string.selected_count, prefs.selected().size)
    }

    private fun toggle(pkg: String) {
        val updated = prefs.selected().toMutableSet()
        if (!updated.add(pkg)) updated.remove(pkg)
        prefs.setSelected(updated)

        renderList()
        sendRefresh()
    }

    // -------------------------------------------------------------- status

    private fun renderStatus() {
        val accessibilityOn = isAccessibilityEnabled()
        binding.setupButton.isVisible = !accessibilityOn && !rootSetupRunning
        binding.setupButton.setText(
            if (rootError != null) R.string.retry_root else R.string.grant_root
        )
        binding.automationSwitch.isChecked = prefs.automationEnabled

        val titleRes: Int
        val detailText: String
        val dotColor: Int

        when {
            rootSetupRunning -> {
                titleRes = R.string.status_root_setup
                detailText = getString(R.string.status_root_setup_detail)
                dotColor = R.color.status_warn
            }
            !accessibilityOn -> {
                titleRes = R.string.status_root_needed
                detailText = rootError ?: getString(R.string.status_root_needed_detail)
                dotColor = R.color.status_warn
            }
            !prefs.automationEnabled -> {
                titleRes = R.string.status_paused
                detailText = getString(R.string.status_paused_detail)
                dotColor = R.color.status_idle
            }
            AmphetamineState.active -> {
                titleRes = R.string.status_active
                detailText = AmphetamineState.activePackage?.let {
                    getString(R.string.status_active_detail, labelFor(it))
                } ?: getString(R.string.status_active_unknown)
                dotColor = R.color.status_active
            }
            else -> {
                titleRes = R.string.status_watching
                detailText = getString(R.string.status_watching_detail)
                dotColor = R.color.status_idle
            }
        }

        binding.statusTitle.setText(titleRes)
        binding.statusDetail.text = detailText
        binding.statusDot.backgroundTintList =
            ContextCompat.getColorStateList(this, dotColor)
    }

    private fun labelFor(pkg: String): String = runCatching {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(pkg)

    private fun isAccessibilityEnabled(): Boolean {
        val manager = getSystemService(AccessibilityManager::class.java)
        return manager
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { info ->
                val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
                serviceInfo.packageName == packageName &&
                    serviceInfo.name == WatchService::class.java.name
            }
    }

    // ---------------------------------------------------------------- root

    private fun maybeAutoRootSetup() {
        if (prefs.autoRootTried || isAccessibilityEnabled()) return
        prefs.autoRootTried = true
        binding.root.postDelayed({
            if (!isFinishing && !isDestroyed && !isAccessibilityEnabled() && !rootSetupRunning) {
                startRootSetup()
            }
        }, 600L)
    }

    private fun startRootSetup() {
        if (rootSetupRunning) return
        rootSetupRunning = true
        rootError = null
        renderStatus()

        Thread {
            val result = RootManager.run(rootSetupScript(), 90_000L)
            val enabled = result.success && awaitAccessibility(5_000L)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                rootSetupRunning = false
                if (!enabled) {
                    rootError = if (result.success) {
                        getString(R.string.status_root_failed_detail)
                    } else {
                        getString(R.string.status_root_denied_detail)
                    }
                    Toast.makeText(this, rootError, Toast.LENGTH_LONG).show()
                }
                renderStatus()
            }
        }.start()
    }

    private fun awaitAccessibility(timeoutMs: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isAccessibilityEnabled()) return true
            try {
                Thread.sleep(200L)
            } catch (_: InterruptedException) {
                return false
            }
        }
        return isAccessibilityEnabled()
    }

    private fun rootSetupScript(): String {
        val component = ComponentName(this, WatchService::class.java).flattenToString()
        return """
            appops set $packageName ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null
            appops set $packageName WRITE_SETTINGS allow 2>/dev/null
            existing=${'$'}(settings get secure enabled_accessibility_services)
            case ":${'$'}existing:" in
              *":$component:"*) ;;
              *)
                if [ -z "${'$'}existing" ] || [ "${'$'}existing" = "null" ]; then
                  settings put secure enabled_accessibility_services "$component"
                else
                  settings put secure enabled_accessibility_services "${'$'}existing:$component"
                fi
                ;;
            esac
            settings put secure accessibility_enabled 1
            dumpsys deviceidle whitelist +$packageName >/dev/null 2>&1
            id
        """.trimIndent()
    }

    // ------------------------------------------------------------- dialogs

    private fun showAdvanced() {
        val dialogBinding = DialogAdvancedBinding.inflate(layoutInflater)
        dialogBinding.fallbackCheck.isChecked = prefs.fallbackTimeout

        fun updatePermissionHint() {
            dialogBinding.permissionHint.isVisible =
                dialogBinding.fallbackCheck.isChecked && !Settings.System.canWrite(this)
        }
        updatePermissionHint()

        dialogBinding.fallbackCheck.setOnCheckedChangeListener { _, _ ->
            updatePermissionHint()
        }
        dialogBinding.batteryButton.setOnClickListener {
            openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        dialogBinding.howButton.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.how_it_works)
                .setMessage(R.string.how_it_works_body)
                .setPositiveButton(R.string.close, null)
                .show()
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.advanced_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val wantsFallback = dialogBinding.fallbackCheck.isChecked
                prefs.fallbackTimeout = wantsFallback
                sendRefresh()
                renderStatus()
                dialog.dismiss()

                if (wantsFallback && !Settings.System.canWrite(this)) {
                    Toast.makeText(
                        this,
                        R.string.fallback_needs_permission,
                        Toast.LENGTH_LONG
                    ).show()
                    openSettings(
                        Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
            }
        }
        dialog.show()
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun sendRefresh() {
        sendBroadcast(Intent(AmphetamineState.ACTION_REFRESH).setPackage(packageName))
    }
}
