package com.example.domain.focus

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow

/** Never offer an app that would prevent disabling a rule or placing a call. */
fun protectedPackages(context: Context): Set<String> = buildSet {
    add(context.packageName)
    addAll(listOf("android", "com.android.systemui", "com.android.phone", "com.android.settings",
        "com.android.dialer", "com.android.emergency", "com.android.permissioncontroller", "com.google.android.permissioncontroller"))
    context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { add(it) }
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    context.packageManager.queryIntentActivities(home, 0).forEach { add(it.activityInfo.packageName) }
}

/** Receives window transitions only. No node access, gesture injection, usage log or network. */
class FocusService : AccessibilityService() {
    companion object { val connected = MutableStateFlow(false) }
    private val handler = Handler(Looper.getMainLooper())
    private var candidate: String? = null
    private var rules = emptyList<FocusRule>()
    private val prefs by lazy { FocusRules.prefs(this) }
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        rules = FocusRules.read(this)
        checkCurrent()
    }

    override fun onServiceConnected() {
        connected.value = true
        FocusRules.reverify(this)
        rules = FocusRules.read(this)
        prefs.registerOnSharedPreferenceChangeListener(changed)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()
        candidate = pkg?.takeIf { name -> rules.any { it.enabled && name in it.packages } }
        checkCurrent()
    }

    private fun checkCurrent() {
        handler.removeCallbacksAndMessages(null)
        val pkg = candidate ?: return
        val matching = rules.filter { it.enabled && pkg in it.packages }
        if (matching.isEmpty()) { candidate = null; return }
        val now = LocalDateTime.now()
        val canLocate = FocusRules.canLocate(this)
        val active = matching.any { rule ->
            val entered = rule.place != null && prefs.getBoolean("inside:${rule.id}", false)
            // Without location an old entry can't be trusted, and no exit event will arrive.
            if (rule.place != null && !canLocate && prefs.contains("fence:${rule.id}")) FocusRules.forget(this, rule.id)
            rule.active(now, entered && canLocate)
        }
        if (active && pkg !in protectedPackages(this)) {
            candidate = null
            if (performGlobalAction(GLOBAL_ACTION_HOME)) {
                Toast.makeText(this, "Paused by Timely Focus", Toast.LENGTH_SHORT).show()
            }
        } else if (matching.any { it.place == null }) {
            // A time window can start while the selected app is already open.
            handler.postDelayed(::checkCurrent, 60_000L - System.currentTimeMillis() % 60_000L)
        }
    }

    override fun onInterrupt() {
        candidate = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun disconnect() {
        onInterrupt()
        prefs.unregisterOnSharedPreferenceChangeListener(changed)
        connected.value = false
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }
}
