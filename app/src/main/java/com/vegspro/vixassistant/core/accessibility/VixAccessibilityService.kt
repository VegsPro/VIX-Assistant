package com.vegspro.vixassistant.core.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class VixAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun readVisibleText(): String {
        val root = rootInActiveWindow ?: return "Нет доступного активного экрана."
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
