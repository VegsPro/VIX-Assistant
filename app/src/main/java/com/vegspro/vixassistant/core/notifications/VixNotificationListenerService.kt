package com.vegspro.vixassistant.core.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class VixNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        current = this
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isNotBlank() || text.isNotBlank()) {
            NotificationHistoryStore(this).append(NotificationEntry(sbn.packageName, title, text, sbn.postTime))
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
    }
}
