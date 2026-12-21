package com.example.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.OperatorStateBus
import com.example.input.TextInjector
import com.example.parser.BengaliCommandParser
import com.example.parser.GlobalActionType
import com.example.parser.ScrollDirection

class VoiceOperatorAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.attach(this)
        OperatorStateBus.ensureInitialized(this)
        OperatorStateBus.setAccessibilityConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Lightweight event hook: intentionally avoids retaining node references in memory.
    }

    override fun onInterrupt() {
        // No continuous TTS feedback to interrupt.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        AccessibilityBridge.detach(this)
        OperatorStateBus.setAccessibilityConnected(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityBridge.detach(this)
        OperatorStateBus.setAccessibilityConnected(false)
        super.onDestroy()
    }

    fun clickNodeByText(rawLabel: String): Pair<Boolean, String> {
        val root = rootInActiveWindow
            ?: return false to "No active window content available to inspect."

        val target = BengaliCommandParser.normalize(rawLabel).lowercase()
        if (target.isEmpty()) {
            return false to "Target label is empty."
        }

        val matchingNode = findNodeByNormalizedLabel(root, target)
            ?: return false to "Could not find visible button/text matching '$rawLabel'."

        var current: AccessibilityNodeInfo? = matchingNode
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable) {
                val clicked = current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    return true to "Clicked '$rawLabel'."
                }
            }
            current = current.parent
            depth++
        }

        // Fallback: dispatch tap gesture at the node's center bounds if view isn't marked clickable.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val rect = android.graphics.Rect()
            matchingNode.getBoundsInScreen(rect)
            if (!rect.isEmpty) {
                val cx = rect.exactCenterX()
                val cy = rect.exactCenterY()
                val path = Path().apply { moveTo(cx, cy) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
                    .build()
                val dispatched = dispatchGesture(gesture, null, null)
                if (dispatched) {
                    return true to "Tapped '$rawLabel' via gesture."
                }
            }
        }

        return false to "Found '$rawLabel', but it could not be clicked."
    }

    fun performScroll(direction: ScrollDirection): Pair<Boolean, String> {
        val root = rootInActiveWindow
        val action = if (direction == ScrollDirection.DOWN) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }

        if (root != null) {
            val scrollable = findScrollableNode(root)
            if (scrollable != null && scrollable.performAction(action)) {
                return true to "Scrolled ${direction.name.lowercase()}."
            }
        }

        // Gesture fallback for Compose/WebView surfaces without standard scrollable actions.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val metrics = resources.displayMetrics
            val x = metrics.widthPixels * 0.5f
            val startY = if (direction == ScrollDirection.DOWN) metrics.heightPixels * 0.72f else metrics.heightPixels * 0.30f
            val endY = if (direction == ScrollDirection.DOWN) metrics.heightPixels * 0.28f else metrics.heightPixels * 0.74f
            val swipe = Path().apply {
                moveTo(x, startY)
                lineTo(x, endY)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(swipe, 0L, 280L))
                .build()
            if (dispatchGesture(gesture, null, null)) {
                return true to "Swiped ${direction.name.lowercase()}."
            }
        }

        return false to "No scrollable view found on the current screen."
    }

    fun performNavigationAction(type: GlobalActionType): Pair<Boolean, String> {
        val code = when (type) {
            GlobalActionType.BACK -> GLOBAL_ACTION_BACK
            GlobalActionType.HOME -> GLOBAL_ACTION_HOME
        }
        val ok = performGlobalAction(code)
        return if (ok) {
            true to "Executed ${type.name}."
        } else {
            false to "System rejected ${type.name} action."
        }
    }

    fun injectTextIntoFocusedBox(text: String): Pair<Boolean, String> {
        val result = TextInjector.injectIntoFocusedNode(this, rootInActiveWindow, text)
        return result.injected to result.message
    }

    private fun findNodeByNormalizedLabel(
        node: AccessibilityNodeInfo?,
        normalizedTarget: String
    ): AccessibilityNodeInfo? {
        if (node == null) return null

        val nodeText = node.text?.toString()?.let { BengaliCommandParser.normalize(it).lowercase() }.orEmpty()
        val nodeDesc = node.contentDescription?.toString()?.let { BengaliCommandParser.normalize(it).lowercase() }.orEmpty()

        val exactMatch = (nodeText.isNotEmpty() && nodeText == normalizedTarget) ||
            (nodeDesc.isNotEmpty() && nodeDesc == normalizedTarget)
        if (exactMatch) return node

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = findNodeByNormalizedLabel(child, normalizedTarget)
            if (match != null) return match
        }

        val partialMatch = (nodeText.isNotEmpty() && nodeText.contains(normalizedTarget)) ||
            (nodeDesc.isNotEmpty() && nodeDesc.contains(normalizedTarget))
        if (partialMatch) return node

        return null
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findScrollableNode(child)
            if (found != null) return found
        }
        return null
    }
}
