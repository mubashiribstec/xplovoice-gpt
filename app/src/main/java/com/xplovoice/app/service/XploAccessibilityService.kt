package com.xplovoice.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.util.Log

/**
 * Phase 2: Reads and operates other apps on screen.
 * Acts ONLY on explicit owner commands — never autonomously.
 *
 * The owner enables this service once in Settings → Accessibility.
 * The app explains clearly why it is needed.
 */
class XploAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "XploAccessibility"
        var instance: XploAccessibilityService? = null
            private set
        const val MAX_STEPS = 20
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events are handled on-demand by the agent loop, not reactively here.
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility service interrupted")
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /** Read the current screen as a flat text representation for the LLM brain. */
    fun readScreen(): String {
        val root = rootInActiveWindow ?: return "(no screen content)"
        val sb = StringBuilder()
        traverseNode(root, sb, 0)
        return sb.toString().take(4000) // keep it short for the LLM
    }

    private fun traverseNode(node: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int) {
        node ?: return
        val indent = "  ".repeat(depth)
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        val id   = node.viewIdResourceName?.substringAfterLast("/") ?: ""
        val clickable = if (node.isClickable) "[tap]" else ""
        val scrollable = if (node.isScrollable) "[scroll]" else ""
        if (!text.isNullOrBlank() || !desc.isNullOrBlank()) {
            sb.appendLine("$indent$clickable$scrollable ${text ?: desc} [$id]".trim())
        }
        for (i in 0 until node.childCount) {
            traverseNode(node.getChild(i), sb, depth + 1)
        }
    }

    /** Tap a node found by its text or id */
    fun tapNode(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findNodeByText(root, text) ?: return false
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    /** Type text into the focused field */
    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val args = android.os.Bundle().apply {
            putString(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** Scroll the screen down */
    fun scrollDown(): Boolean {
        val root = rootInActiveWindow ?: return false
        val scrollable = findScrollable(root) ?: return false
        return scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    /** Press the back button */
    fun pressBack() = performGlobalAction(GLOBAL_ACTION_BACK)

    private fun findNodeByText(node: AccessibilityNodeInfo?, target: String): AccessibilityNodeInfo? {
        node ?: return null
        if (node.text?.toString()?.contains(target, ignoreCase = true) == true) return node
        if (node.contentDescription?.toString()?.contains(target, ignoreCase = true) == true) return node
        for (i in 0 until node.childCount) {
            val found = findNodeByText(node.getChild(i), target)
            if (found != null) return found
        }
        return null
    }

    private fun findScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        node ?: return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val found = findScrollable(node.getChild(i))
            if (found != null) return found
        }
        return null
    }
}
