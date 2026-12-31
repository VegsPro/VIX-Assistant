package com.vegspro.vixassistant.core.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSessionManager

class VixNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        current = this
    }

    fun activeMediaControllers(): List<MediaController> = runCatching {
        getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(this, VixNotificationListenerService::class.java))
    }.getOrDefault(emptyList())

    fun activeNotificationsSnapshot(): List<NotificationEntry> = runCatching {
        getActiveNotifications().asSequence()
            .filter { it.packageName != packageName &&
                (it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0 }
            .mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
                val big = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
                val regular = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
                val lines = extras.getCharSequenceArray(android.app.Notification.EXTRA_TEXT_LINES)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotBlank) }
                    ?.distinct()?.takeLast(5)?.joinToString(". ").orEmpty()
                val body = sequenceOf(big, regular, lines).map { it.trim() }
                    .firstOrNull { it.isNotBlank() }.orEmpty()
                    .replace(Regex("[\\r\\n\\t]+"), " ").replace(Regex(" +"), " ").take(1200)
                if (title.isBlank() && body.isBlank()) null
                else NotificationEntry(sbn.packageName, title, body, sbn.postTime, sbn.key)
            }
            .sortedByDescending { it.postedAt }
            .take(100)
            .toList()
    }.getOrDefault(emptyList())

    /** Dismisses notifications currently visible in the system shade. */
    fun dismissAllActiveNotifications(): Int {
        val count = runCatching { activeNotificationsSnapshot().size }.getOrDefault(0)
        cancelAllNotifications()
        return count
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.isOngoing || sbn.packageName == packageName ||
            (sbn.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0
        ) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val regularText = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
        val lines = extras.getCharSequenceArray(android.app.Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotBlank) }
            ?.distinct()
            ?.takeLast(5)
            ?.joinToString(". ")
            .orEmpty()
        // Prefer the human-readable expanded message. Never persist the whole extras
        // bundle or notification dump, which may contain opaque/system metadata.
        val text = sequenceOf(bigText, regularText, lines)
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex(" +"), " ")
            .take(1200)
        if (title.isNotBlank() || text.isNotBlank()) {
            NotificationHistoryStore(this).append(NotificationEntry(sbn.packageName, title.trim().take(300), text, sbn.postTime, sbn.key))
        }
    }

    override fun onListenerDisconnected() {
        if (current === this) current = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var current: VixNotificationListenerService? = null
        fun isConnected(): Boolean = current != null
        fun instanceOrNull(): VixNotificationListenerService? = current
    }
}
