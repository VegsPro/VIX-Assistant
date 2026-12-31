package com.vegspro.vixassistant.core.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class VixAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            val packageName = event.packageName?.toString()
            if (!packageName.isNullOrBlank()) {
                com.vegspro.vixassistant.core.voice.ListeningSuppression
                    .updateForegroundPackage(this, packageName)
            }
        }
    }
    override fun onInterrupt() {}

    fun launchPackage(packageName: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return runCatching {
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun leaveCurrentApp(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun readVisibleText(): String {
        val root = rootInActiveWindow ?: error("Нет доступного активного экрана.")
        val values = mutableListOf<String>()
        collectText(root, values)
        return values.distinct().take(80).joinToString("\n").ifBlank { "На экране не найден текст." }
    }

    fun clickText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return findAndClick(root, query.trim().lowercase())
    }

    private fun collectText(node: AccessibilityNodeInfo, output: MutableList<String>) {
        val text = node.text?.toString()?.trim().orEmpty()
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        if (text.isNotBlank()) output += text
        if (description.isNotBlank() && description != text) output += description
        for (index in 0 until node.childCount) node.getChild(index)?.let { collectText(it, output) }
    }

    fun setText(query: String, value: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return findAndSetText(root, query.trim().lowercase(), value)
    }

    fun scroll(direction: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val action = when (direction.lowercase()) {
            "down" -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            "up" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> return false
        }
        return findScrollable(root, action)
    }

    private fun findScrollable(node: AccessibilityNodeInfo, action: Int): Boolean {
        if (node.isScrollable && node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (findScrollable(child, action)) return true
        }
        return false
    }

    private fun findAndSetText(node: AccessibilityNodeInfo, query: String, value: String): Boolean {
        val text = node.text?.toString()?.lowercase().orEmpty()
        val hint = node.hintText?.toString()?.lowercase().orEmpty()
        val description = node.contentDescription?.toString()?.lowercase().orEmpty()
        if (node.isEditable && (query.isBlank() || text.contains(query) || hint.contains(query) || description.contains(query))) {
            val args = android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
            return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (findAndSetText(child, query, value)) return true
        }
        return false
    }

    private fun findAndClick(node: AccessibilityNodeInfo, query: String): Boolean {
        val text = node.text?.toString()?.lowercase().orEmpty()
        val description = node.contentDescription?.toString()?.lowercase().orEmpty()
        if (query.isNotBlank() && (text.contains(query) || description.contains(query))) {
            var candidate: AccessibilityNodeInfo? = node
            while (candidate != null) {
                if (candidate.isClickable) return candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                candidate = candidate.parent
            }
        }
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            if (findAndClick(child, query)) return true
        }
        return false
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var current: VixAccessibilityService? = null
        fun instance(): VixAccessibilityService? = current
    }
}
