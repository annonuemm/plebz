package com.edde746.plezy.livetv.reminders

import com.edde746.plezy.app.NotificationPermission
import com.edde746.plezy.format.clockTime
import com.edde746.plezy.launcher.CARD_REMINDER
import com.edde746.plezy.launcher.launcherCardLink
import com.edde746.plezy.strings.T
import com.edde746.plezy.log.Log
import kotlinx.coroutines.CancellationException

/**
 * Plebz: one reminder as the system shows it: posted at [atMillis], taken away again at [endsAtMillis]; a tap and the
 * [action] both open [link].
 */
data class ReminderNotice(
    val id: String,
    val atMillis: Long,
    val endsAtMillis: Long,
    val title: String,
    val text: String,
    val action: String,
    val link: String,
)

/**
 * Plebz: the reminders as system notifications on phones and tablets (Plebz 2.x's `ProgramReminderNotifications`), so one
 * comes when the app is closed too. A TV keeps them inside the app: Google TV hardly shows another app's notifications.
 */
interface ReminderNotifications {
    /** Whether the device writes times as "18:00". */
    val use24HourClock: Boolean

    /** The whole list, soonest first: what is new is scheduled, what is gone no longer comes. */
    fun replaceAll(notices: List<ReminderNotice>, channelName: String)

    /** The reminders ([ProgramReminder.key]) posted while the app was away; asking forgets them. */
    fun takeFired(): Set<String>
}

/** Plebz: hands every change of [reminders] to [notifications]; the first one asks for the [permission]. */
internal suspend fun keepReminderNotices(reminders: ProgramReminders, notifications: ReminderNotifications, permission: NotificationPermission) {
    reminders.awaitLoaded()
    reminders.entries.collect { entries ->
        try {
            notifications.replaceAll(entries.map { reminderNotice(it, notifications.use24HourClock) }, T.plebzLiveTv.reminderNotifications)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ProgramReminders", e) { "the reminders' notifications were not scheduled" }
        }
        if (entries.isNotEmpty()) permission.ensure()
    }
}

internal fun reminderNotice(reminder: ProgramReminder, use24HourClock: Boolean) = ReminderNotice(
    id = reminder.key,
    atMillis = (reminder.beginsAt - ProgramReminders.LEAD_SECONDS) * 1000,
    endsAtMillis = reminder.over * 1000,
    title = reminder.title.ifBlank { reminder.channelTitle },
    text = listOf(T.plebzLiveTv.reminderSoon, reminder.channelTitle, clockTime(reminder.beginsAt, use24HourClock)).filter(String::isNotBlank).joinToString(" · "),
    action = T.plebzLiveTv.reminderTune,
    link = launcherCardLink(CARD_REMINDER, reminder.key),
)
