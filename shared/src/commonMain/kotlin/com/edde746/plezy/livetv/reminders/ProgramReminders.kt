package com.edde746.plezy.livetv.reminders

import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvProgram
import com.edde746.plezy.livetv.scopeKey
import com.edde746.plezy.log.Log
import com.edde746.plezy.servers.childScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Plebz: a programme the viewer wants to be told about as it starts (Plebz 2.x's `ProgramReminder`): enough to name it
 * and to tune the channel it is on. Stored under 2.x's field names.
 */
@Serializable
data class ProgramReminder(
    @SerialName("channel") val channelScopeKey: String,
    val channelTitle: String = "",
    val title: String = "",
    /** Epoch seconds, as the guide gives them. */
    val beginsAt: Long,
    val endsAt: Long? = null,
) {
    val key: String get() = programReminderKey(channelScopeKey, beginsAt)

    /** When it is over; an hour after the start where the guide did not say. */
    val over: Long get() = endsAt ?: (beginsAt + 3600)
}

fun programReminderKey(channelScopeKey: String, beginsAt: Long): String = "$channelScopeKey|$beginsAt"

/**
 * Plebz: the reminders set in the guide, on this device (Plebz 2.x's `ProgramReminders`): soonest first, at most
 * [MAX_ENTRIES], those over dropped as they load. [read] and [write] keep them as JSON.
 */
class ProgramReminders(
    private val read: suspend () -> String?,
    private val write: suspend (String?) -> Unit,
    parentScope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val scope = parentScope.childScope()
    private val mutableEntries = MutableStateFlow<List<ProgramReminder>>(emptyList())
    private val loaded = CompletableDeferred<Unit>()
    private val saving = Mutex()

    /** Every reminder still to come or running, soonest first. */
    val entries: StateFlow<List<ProgramReminder>> = mutableEntries.asStateFlow()

    init {
        scope.launch { load() }
    }

    private suspend fun load() {
        val stored = try {
            read()?.takeIf { it.isNotBlank() }?.let { JSON.decodeFromString(LIST, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "the stored reminders didn't read" }
            null
        }.orEmpty()
        val kept = sorted(stored.filter { it.over > now().epochSeconds })
        mutableEntries.value = kept
        loaded.complete(Unit)
        // What ended while the app was closed is gone for good.
        if (kept.size != stored.size) save()
    }

    /** Waits for the stored reminders to be read. */
    suspend fun awaitLoaded() = loaded.await()

    fun isSet(channel: LiveTvChannel, program: LiveTvProgram): Boolean {
        val beginsAt = program.beginsAt ?: return false
        val key = programReminderKey(channel.scopeKey, beginsAt)
        return entries.value.any { it.key == key }
    }

    /** Sets a reminder for [program] on [channel]; one with no start, or a start behind it, is left. */
    fun add(channel: LiveTvChannel, program: LiveTvProgram) {
        val beginsAt = program.beginsAt?.takeIf { canRemind(program, now()) } ?: return
        val reminder = ProgramReminder(
            channelScopeKey = channel.scopeKey,
            channelTitle = channel.displayName,
            title = program.grandparentTitle ?: program.title,
            beginsAt = beginsAt,
            endsAt = program.endsAt,
        )
        change { entries -> (entries.filter { it.key != reminder.key } + reminder).filter { it.over > now().epochSeconds }.let(::sorted).take(MAX_ENTRIES) }
    }

    fun remove(key: String) = change { entries -> entries.filter { it.key != key } }

    /** Those the system has shown ([ReminderNotifications.takeFired]), gone, but still found by a tap on one ([find]). */
    private val notified = mutableListOf<ProgramReminder>()

    /** The reminders [keys] were shown outside the app: they do not come up again. */
    fun notified(keys: Set<String>) {
        if (keys.isEmpty()) return
        notified += entries.value.filter { it.key in keys }
        change { entries -> entries.filter { it.key !in keys } }
    }

    /** The reminder [matches] names, one the system has shown included; waits for the stored ones. */
    suspend fun find(matches: (ProgramReminder) -> Boolean): ProgramReminder? {
        awaitLoaded()
        return entries.value.firstOrNull(matches) ?: notified.firstOrNull(matches)
    }

    private fun change(edit: (List<ProgramReminder>) -> List<ProgramReminder>) {
        // Applied at once when they are read, so the sheet and the guide follow straight away; else once they are.
        if (loaded.isCompleted) {
            mutableEntries.value = edit(mutableEntries.value)
            scope.launch { save() }
        } else {
            scope.launch {
                loaded.await()
                mutableEntries.value = edit(mutableEntries.value)
                save()
            }
        }
    }

    private suspend fun save() = saving.withLock {
        val entries = mutableEntries.value
        try {
            write(if (entries.isEmpty()) null else JSON.encodeToString(LIST, entries))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e) { "the reminders didn't save" }
        }
    }

    /**
     * The reminders whose moment has come: within [LEAD_SECONDS] of their start and not over. A start missed while the
     * app was closed still counts while the programme runs.
     */
    fun due(): List<ProgramReminder> {
        val at = now().epochSeconds
        return entries.value.filter { it.beginsAt - LEAD_SECONDS <= at && it.over > at }
    }

    /** When the next reminder comes due (epoch seconds), or null with none to come. */
    fun nextDueAt(): Long? {
        val at = now().epochSeconds
        return entries.value.filter { it.over > at }.minOfOrNull { it.beginsAt - LEAD_SECONDS }
    }

    companion object {
        /** How long before the start a reminder comes up. */
        const val LEAD_SECONDS = 60L
        const val MAX_ENTRIES = 200

        /** Whether [program] can still be reminded of: it has a start, and that start is still ahead. */
        fun canRemind(program: LiveTvProgram, now: Instant): Boolean = program.beginsAt?.let { it > now.epochSeconds } == true

        private fun sorted(entries: List<ProgramReminder>) = entries.sortedBy { it.beginsAt }

        private val LIST = ListSerializer(ProgramReminder.serializer())
        private val JSON = Json { ignoreUnknownKeys = true }
        private const val TAG = "ProgramReminders"
    }
}

/**
 * Plebz: brings a reminder up as its programme is about to start (Plebz 2.x's `ProgramReminderHost`), over whatever is
 * on screen, the player included: [shown] while it is up, one at a time, gone after [SHOW_FOR_SECONDS] unanswered. Only
 * while the app is [visible]: a reminder due behind the viewer's back waits for their return, unless the system has
 * shown it ([takeFired]). A reminder shown is gone.
 */
class ProgramReminderHost(
    private val reminders: ProgramReminders,
    private val visible: StateFlow<Boolean>,
    parentScope: CoroutineScope,
    private val now: () -> Instant = { Clock.System.now() },
    private val takeFired: () -> Set<String> = { emptySet() },
) {
    private val scope = parentScope.childScope()
    private val mutableShown = MutableStateFlow<ProgramReminder?>(null)
    private var expiry: Job? = null

    /** The reminder on screen, or null. */
    val shown: StateFlow<ProgramReminder?> = mutableShown.asStateFlow()

    init {
        scope.launch {
            reminders.awaitLoaded()
            combine(reminders.entries, mutableShown, visible) { _, shown, visible -> shown == null && visible }.collectLatest { free ->
                if (!free) return@collectLatest
                reminders.notified(takeFired())
                val next = reminders.nextDueAt() ?: return@collectLatest
                val wait = next - now().epochSeconds
                if (wait > 0) delay(wait.seconds)
                val due = reminders.due().firstOrNull() ?: return@collectLatest
                show(due)
            }
        }
    }

    private fun show(reminder: ProgramReminder) {
        mutableShown.value = reminder
        reminders.remove(reminder.key)
        expiry?.cancel()
        expiry = scope.launch {
            delay(SHOW_FOR_SECONDS.seconds)
            if (mutableShown.value === reminder) mutableShown.value = null
        }
    }

    /** The reminder was answered: closed, or the channel tuned. */
    fun dismiss() {
        expiry?.cancel()
        mutableShown.value = null
    }

    /** Whether [reminder]'s programme has started by now: "On now" rather than "Starting soon". */
    fun started(reminder: ProgramReminder): Boolean = reminder.beginsAt <= now().epochSeconds

    companion object {
        /** How long an unanswered reminder stays up. */
        const val SHOW_FOR_SECONDS = 120L
    }
}
