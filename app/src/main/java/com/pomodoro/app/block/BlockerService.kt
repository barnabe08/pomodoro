package com.pomodoro.app.block

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.pomodoro.app.data.Store
import com.pomodoro.app.engine.Timeline

/**
 * Service d'accessibilité : détecte l'appli au premier plan et, pendant une phase de travail,
 * la recouvre avec l'écran de blocage si elle fait partie des applis sélectionnées.
 */
class BlockerService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var foreground: String? = null
    private var lastBlockAt = 0L

    // Vérification périodique : couvre le cas où l'utilisateur est déjà dans une appli
    // bloquée au moment où la phase de travail commence (aucun événement n'est émis).
    private val poll = object : Runnable {
        override fun run() {
            val pkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull() ?: foreground
            check(pkg)
            handler.postDelayed(this, 2_000)
        }
    }

    override fun onServiceConnected() {
        Store.init(this)
        handler.post(poll)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        foreground = pkg
        check(pkg)
    }

    private fun check(pkg: String?) {
        if (pkg == null || pkg == packageName) return
        if (pkg !in Store.blocked.value) return
        val now = System.currentTimeMillis()
        if (!Timeline.snapshot(Store.run.value, now).isBlocking) return
        if (now - lastBlockAt < 700) return // anti-rafale
        lastBlockAt = now
        startActivity(Intent(this, BlockActivity::class.java)
            .putExtra(BlockActivity.EXTRA_PKG, pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
