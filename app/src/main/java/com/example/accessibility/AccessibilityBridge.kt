package com.example.accessibility

import com.example.parser.GlobalActionType
import com.example.parser.ScrollDirection
import java.lang.ref.WeakReference

object AccessibilityBridge {

    @Volatile
    private var serviceRef: WeakReference<VoiceOperatorAccessibilityService>? = null

    fun attach(service: VoiceOperatorAccessibilityService) {
        serviceRef = WeakReference(service)
    }

    fun detach(service: VoiceOperatorAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
        }
    }

    fun isConnected(): Boolean = serviceRef?.get() != null

    fun clickByLabel(label: String): Pair<Boolean, String> {
        val service = serviceRef?.get()
            ?: return false to "Accessibility Service is disabled. Enable Ri Voice Operator in Settings."
        return service.clickNodeByText(label)
    }

    fun scroll(direction: ScrollDirection): Pair<Boolean, String> {
        val service = serviceRef?.get()
            ?: return false to "Accessibility Service is disabled. Enable Ri Voice Operator in Settings."
        return service.performScroll(direction)
    }

    fun performGlobal(type: GlobalActionType): Pair<Boolean, String> {
        val service = serviceRef?.get()
            ?: return false to "Accessibility Service is disabled. Enable Ri Voice Operator in Settings."
        return service.performNavigationAction(type)
    }

    fun injectText(text: String): Pair<Boolean, String> {
        val service = serviceRef?.get()
            ?: return false to "Accessibility Service is disabled — text copied for manual paste."
        return service.injectTextIntoFocusedBox(text)
    }
}
