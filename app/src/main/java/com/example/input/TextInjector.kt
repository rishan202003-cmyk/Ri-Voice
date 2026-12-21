package com.example.input

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

data class InjectionResult(
    val injected: Boolean,
    val copiedToClipboard: Boolean,
    val message: String
)

object TextInjector {

    fun copyToClipboard(context: Context, text: String, label: String = "Ri Voice"): Boolean {
        if (text.isEmpty()) return false
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun injectIntoFocusedNode(
        context: Context,
        root: AccessibilityNodeInfo?,
        text: String
    ): InjectionResult {
        if (text.isBlank()) {
            return InjectionResult(
                injected = false,
                copiedToClipboard = false,
                message = "Nothing to paste."
            )
        }

        val targetNode = findFocusedEditableNode(root)
        if (targetNode != null) {
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    text
                )
            }
            val success = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (success) {
                return InjectionResult(
                    injected = true,
                    copiedToClipboard = false,
                    message = "Text pasted into focused input box."
                )
            }
        }

        val copied = copyToClipboard(context, text)
        return if (copied) {
            InjectionResult(
                injected = false,
                copiedToClipboard = true,
                message = "No editable box accepted direct paste — copied to clipboard (কপি হয়েছে)."
            )
        } else {
            InjectionResult(
                injected = false,
                copiedToClipboard = false,
                message = "Could not inject text or access clipboard."
            )
        }
    }

    private fun findFocusedEditableNode(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null

        val inputFocused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (inputFocused != null && inputFocused.isEditable) {
            return inputFocused
        }

        val accessFocused = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        if (accessFocused != null && accessFocused.isEditable) {
            return accessFocused
        }

        return findFirstEditableRecursive(root)
    }

    private fun findFirstEditableRecursive(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val match = findFirstEditableRecursive(child)
            if (match != null) return match
        }
        return null
    }
}
