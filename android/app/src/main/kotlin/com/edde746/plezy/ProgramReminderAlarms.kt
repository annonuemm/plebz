package com.edde746.plezy

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.edde746.plezy.links.isAppLink
import com.edde746.plezy.livetv.reminders.ReminderNotice
import com.edde746.plezy.livetv.reminders.ReminderNotifications
import com.edde746.plezy.log.Log
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Plebz: the guide's reminders as system notifications on phones and tablets (Plebz 2.x's `ProgramReminderAlarms`).
 *
 * The app hands over the full list whenever it changes ([replaceAll]); it is kept here, so an alarm still posts once the
 * process has gone, and is set again after a reboot or an update. While the app is on screen a firing alarm posts nothing:
 * the app shows its own reminder. A posted one is remembered as fired, so the app does not show it a second time
 * ([takeFired]); a tap on it opens its link.
 *
 * The receiver, its action, the file and its fields are 2.x's: reminders set there still come after the move, before the
 * app was opened once (theirs name no link and open the app alone).
 */
internal object ProgramReminderAlarms {
    private const val TAG = "ProgramReminders"
    private const val PREFS = "plebz_program_reminders"
    private const val KEY_SCHEDULED = "scheduled"
    private const val KEY_FIRED = "fired"
    private const val KEY_CHANNEL_NAME = "channel_name"
    const val CHANNEL_ID = "program_reminders"
    const val ACTION_FIRE = "app.plebz.action.PROGRAM_REMINDER"
    const val EXTRA_ID = "plebz.program_reminder_id"

    /** Set by [PlezyActivity] between onStart and onStop. */
    @Volatile
    var appInForeground = false

    /** Alarms for what [notices] holds, none any more for what it lacks. */
    fun replaceAll(context: Context, notices: List<ReminderNotice>, channelName: String, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putString(KEY_CHANNEL_NAME, channelName).apply()
        val wanted = notices.filter { it.endsAtMillis > now }
        val ids = wanted.mapTo(HashSet()) { it.id }
        for (old in stored(context)) if (old.id !in ids) cancelAlarm(context, old.id)
        store(context, wanted)
        // One the system has shown already is the app's to take back ([takeFired]), not to post again.
        val fired = fired(context)
        for (notice in wanted) if (notice.id !in fired) schedule(context, notice, now)
    }

    /** After a reboot or an update: Android has dropped every alarm. */
    fun rescheduleStored(context: Context, now: Long = System.currentTimeMillis()) {
        val kept = stored(context).filter { it.endsAtMillis > now }
        store(context, kept)
        for (notice in kept) schedule(context, notice, now)
    }

    fun onAlarm(context: Context, id: String) {
        val stored = stored(context)
        val notice = stored.firstOrNull { it.id == id } ?: return
        // On screen the app shows the reminder itself, in its own window.
        if (appInForeground) return
        store(context, stored - notice)
        if (post(context, notice)) prefs(context).edit().putString(KEY_FIRED, JSONArray(fired(context) + id).toString()).apply()
    }

    /** The app leaves the screen: what came due there but was not shown yet (another reminder was up) is posted now. */
    fun onLeft(context: Context, now: Long = System.currentTimeMillis()) {
        val fired = fired(context)
        for (notice in stored(context)) if (notice.atMillis <= now && notice.endsAtMillis > now && notice.id !in fired) schedule(context, notice, now)
    }

    fun takeFired(context: Context): Set<String> {
        val fired = fired(context)
        if (fired.isNotEmpty()) prefs(context).edit().remove(KEY_FIRED).apply()
        return fired
    }

    /** The notification [intent] was opened from goes: its button does not take it away by itself. */
    fun onOpened(context: Context, intent: Intent) {
        intent.getStringExtra(EXTRA_ID)?.let { NotificationManagerCompat.from(context).cancel(TAG, it.hashCode()) }
    }

    internal fun stored(context: Context): List<ReminderNotice> {
        val raw = prefs(context).getString(KEY_SCHEDULED, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { read(array.getJSONObject(it)) }
        } catch (e: JSONException) {
            Log.w(TAG, e) { "the stored notifications didn't read" }
            emptyList()
        }
    }

    private fun read(json: JSONObject): ReminderNotice? {
        val id = json.optString("id").ifEmpty { return null }
        return ReminderNotice(
            id = id,
            atMillis = json.optLong("at"),
            endsAtMillis = json.optLong("endsAt"),
            title = json.optString("title"),
            text = json.optString("text"),
            action = json.optString("action"),
            link = json.optString("link"),
        )
    }

    private fun store(context: Context, notices: List<ReminderNotice>) {
        val array = JSONArray()
        for (notice in notices) {
            array.put(
                JSONObject().put("id", notice.id).put("at", notice.atMillis).put("endsAt", notice.endsAtMillis)
                    .put("title", notice.title).put("text", notice.text).put("action", notice.action).put("link", notice.link),
            )
        }
        prefs(context).edit().putString(KEY_SCHEDULED, array.toString()).apply()
    }

    private fun fired(context: Context): Set<String> {
        val raw = prefs(context).getString(KEY_FIRED, null) ?: return emptySet()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapTo(LinkedHashSet()) { array.getString(it) }
        } catch (_: JSONException) {
            emptySet()
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun alarmIntent(context: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        id.hashCode(),
        Intent(context, ProgramReminderReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * To the minute where Android allows it (USE_EXACT_ALARM from Android 13, granted with the install), otherwise as
     * close as it lets the app. One already due fires at once: its programme is still on.
     */
    @SuppressLint("MissingPermission")
    private fun schedule(context: Context, notice: ReminderNotice, now: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val at = maxOf(notice.atMillis, now)
        val pending = alarmIntent(context, notice.id)
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                return
            }
        } catch (e: SecurityException) {
            Log.w(TAG, e) { "an exact alarm was refused" }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    private fun cancelAlarm(context: Context, id: String) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context, id))
    }

    /** False where notifications are off for the app: nothing was shown then, and the app still owes the reminder. */
    @SuppressLint("MissingPermission")
    private fun post(context: Context, notice: ReminderNotice): Boolean {
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return false
        notifications.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(prefs(context).getString(KEY_CHANNEL_NAME, null) ?: "Reminders")
                .build(),
        )
        val open = PendingIntent.getActivity(
            context,
            notice.id.hashCode(),
            Intent(context, PlezyActivity::class.java)
                .apply { if (isAppLink(notice.link)) setAction(Intent.ACTION_VIEW).setData(Uri.parse(notice.link)) else setAction(Intent.ACTION_MAIN) }
                .putExtra(EXTRA_ID, notice.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
        if (notice.action.isNotEmpty()) builder.addAction(0, notice.action, open)
        // Gone once the programme is over: there is nothing left to switch to.
        val remaining = notice.endsAtMillis - System.currentTimeMillis()
        if (remaining > 0) builder.setTimeoutAfter(remaining)
        return try {
            notifications.notify(TAG, notice.id.hashCode(), builder.build())
            true
        } catch (e: SecurityException) {
            Log.w(TAG, e) { "the notification was refused" }
            false
        }
    }
}

/** Plebz: the alarm firing, and Android having dropped every alarm (boot, app update). */
class ProgramReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ProgramReminderAlarms.ACTION_FIRE -> intent.getStringExtra(ProgramReminderAlarms.EXTRA_ID)?.let { ProgramReminderAlarms.onAlarm(context, it) }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> ProgramReminderAlarms.rescheduleStored(context)
        }
    }
}

/** Plebz: the app's side of [ProgramReminderAlarms]. */
internal class AndroidReminderNotifications(private val context: Context) : ReminderNotifications {
    override val use24HourClock: Boolean get() = DateFormat.is24HourFormat(context)

    override fun replaceAll(notices: List<ReminderNotice>, channelName: String) = ProgramReminderAlarms.replaceAll(context, notices, channelName)

    override fun takeFired(): Set<String> = ProgramReminderAlarms.takeFired(context)
}
