package com.local.cardlauncher

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Counts waiting notifications per app. Message text is never read; from a missed call only its number of calls is taken. Nothing is saved or sent. */
class NoticeService : NotificationListenerService() {
    override fun onListenerConnected() { isConnected = true; count() }
    override fun onListenerDisconnected() { isConnected = false; counts = emptyMap(); missedCalls = 0; onChange?.invoke() }
    override fun onNotificationPosted(notice: StatusBarNotification?) = count()
    override fun onNotificationRemoved(notice: StatusBarNotification?) = count()

    private fun count() {
        val active = try { activeNotifications ?: return } catch (error: RuntimeException) { return }
        val waiting = active.filter { it.isClearable && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        val fresh = waiting.groupingBy { it.packageName + "#" + it.user.hashCode() }.eachCount()
        // Two phone apps can report the same call, so the highest count is used, not the sum.
        val missed = active.filter { isMissedCall(it.notification) }.groupBy { it.packageName }.values.maxOfOrNull { notices ->
            val single = notices.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            single.ifEmpty { notices }.sumOf { callsIn(it.notification) }
        } ?: 0
        if (fresh == counts && missed == missedCalls) return
        counts = fresh
        missedCalls = missed
        onChange?.invoke()
    }

    /** The OnePlus phone app sets no category; its channel is "phone_missed_call". */
    private fun isMissedCall(notice: Notification) =
        notice.category == Notification.CATEGORY_MISSED_CALL || notice.channelId == "phone_missed_call"

    /** Several calls can share one notification: "(3 missed calls)". */
    private fun callsIn(notice: Notification): Int {
        val words = listOf(Notification.EXTRA_TEXT, Notification.EXTRA_TITLE).mapNotNull { notice.extras.getCharSequence(it) }
        val written = words.firstNotNullOfOrNull { CALL_COUNT.find(it)?.groupValues?.get(1)?.toIntOrNull() }
        return maxOf(1, written ?: notice.number)
    }

    companion object {
        private val CALL_COUNT = Regex("(\\d{1,3}) missed", RegexOption.IGNORE_CASE)
        var isConnected = false
        var missedCalls = 0
        var onChange: (() -> Unit)? = null
        private var counts: Map<String, Int> = emptyMap()
        fun countFor(app: App) = counts[app.packageId + "#" + app.user.hashCode()] ?: 0
    }
}
