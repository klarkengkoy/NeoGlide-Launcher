package com.smyddevstudio.neoglidelauncher.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NeoGlideNotificationListener : NotificationListenerService() {

    companion object {
        private val _activeNotifications = MutableStateFlow<Map<String, Int>>(emptyMap())
        val activeNotifications: StateFlow<Map<String, Int>> = _activeNotifications.asStateFlow()

        private val _notificationPreviews = MutableStateFlow<Map<String, String>>(emptyMap())
        val notificationPreviews: StateFlow<Map<String, String>> = _notificationPreviews.asStateFlow()

        private var instance: NeoGlideNotificationListener? = null
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        updateNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
        _activeNotifications.value = emptyMap()
        _notificationPreviews.value = emptyMap()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        updateNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        updateNotifications()
    }

    private fun updateNotifications() {
        try {
            val notifications = activeNotifications
                ?.filter { sbn ->
                    !sbn.isOngoing &&
                        ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0)
                }
                ?: emptyList()

            val counts = notifications
                .groupBy { it.packageName }
                .mapValues { it.value.size }
            _activeNotifications.value = counts

            val previews = mutableMapOf<String, String>()
            notifications
                .sortedByDescending { it.postTime }
                .forEach { sbn ->
                    if (sbn.packageName !in previews) {
                        val extras = sbn.notification.extras
                        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                        val snippet = when {
                            title.isNotEmpty() && text.isNotEmpty() -> "$title: $text"
                            text.isNotEmpty() -> text
                            title.isNotEmpty() -> title
                            else -> ""
                        }.take(60)
                        if (snippet.isNotEmpty()) {
                            previews[sbn.packageName] = snippet
                        }
                    }
                }
            _notificationPreviews.value = previews
        } catch (_: Exception) {
            // Service might be disconnected
        }
    }
}
