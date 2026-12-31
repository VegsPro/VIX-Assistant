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

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.isOngoing || sbn.packageName == packageName) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isNotBlank() || text.isNotBlank()) {
            NotificationHistoryStore(this).append(NotificationEntry(sbn.packageName, title, text, sbn.postTime, sbn.key))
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
