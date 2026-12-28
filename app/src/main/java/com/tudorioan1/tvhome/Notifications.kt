package com.tudorioan1.tvhome

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

class Note(val key: String, val app: String, val title: String, val text: String)

/** Remembers the last four notifications, on this TV only. Needs notification access. */
class Notifications : NotificationListenerService() {
    override fun onListenerConnected() {
        runCatching { activeNotifications?.sortedBy { it.postTime }?.forEach(::save) }
    }

    override fun onNotificationPosted(notification: StatusBarNotification) = save(notification)

    private fun save(posted: StatusBarNotification) {
        val skipped = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY
        if (posted.packageName == packageName || posted.notification.flags and skipped != 0) return
        val extras = posted.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val intent = posted.notification.contentIntent
        if (intent != null) intents[posted.key] = intent else intents.remove(posted.key)
        val note = Note(posted.key, posted.packageName, title, text)
        write(this, (listOf(note) + read(this).filter { it.key != note.key }).take(4))
    }

    companion object {
        const val KEY = "list"

        /** Tap actions can't be saved to disk, so they last as long as the process. */
        val intents = mutableMapOf<String, PendingIntent>()

        fun store(context: Context) = context.getSharedPreferences("notifications", Context.MODE_PRIVATE)

        fun read(context: Context): List<Note> = runCatching {
            val array = JSONArray(store(context).getString(KEY, "[]"))
            (0 until array.length()).map {
                val item = array.getJSONObject(it)
                Note(item.getString("key"), item.getString("app"), item.getString("title"), item.getString("text"))
            }
        }.getOrDefault(emptyList())

        fun write(context: Context, notes: List<Note>) {
            // Drop tap actions of notifications that left the history.
            intents.keys.retainAll(notes.map { it.key }.toSet())
            val array = JSONArray()
            notes.forEach {
                array.put(JSONObject().put("key", it.key).put("app", it.app).put("title", it.title).put("text", it.text))
            }
            store(context).edit().putString(KEY, array.toString()).apply()
        }
    }
}
