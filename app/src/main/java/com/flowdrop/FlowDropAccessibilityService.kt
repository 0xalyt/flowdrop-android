package com.flowdrop

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Optional accessibility hook. It is off unless the user enables it in system settings.
 *
 * It requests no window content and reads no text. Its only job is to report that it is connected.
 * The dock pill and the shelf fallbacks do not depend on it, so the app works without it.
 */
class FlowDropAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: window content is not requested or read.
    }

    override fun onInterrupt() {
        // Nothing to cancel.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isConnected = false
        return super.onUnbind(intent)
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set
    }
}
