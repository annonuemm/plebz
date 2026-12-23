package com.edde746.plezy.presentation.settings

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.hardware.PlebzHardwareProbe
import com.edde746.plezy.log.Log
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * Plebz: Settings → Advanced → Hardware test (Plebz 2.x's): what the device says it can do, read afresh as the page
 * opens and on Check again (an AV receiver switched on since, a TV woken from standby, a changed system setting all
 * change the answer; a remembered report would be a confident lie). Copy puts the whole report on the clipboard. Every
 * fact is a row that takes focus, so a remote walks the report and the page scrolls with it.
 */
internal class PlebzHardwarePage(
    settings: DeviceSettingsRepository,
    private val probe: PlebzHardwareProbe,
    private val copyText: (String) -> Unit,
    private val appVersion: String,
    parentScope: CoroutineScope,
    private val background: CoroutineContext = Dispatchers.Default,
) : RowPageStore(settings, parentScope, { T.plebzHardware.title }) {
    private var sections: List<HardwareSection>? = null
    private var reading: Job? = null
    private var failed = false

    init {
        start(emptyList())
        read()
    }

    override val loading: Boolean get() = sections == null && !failed

    override fun empty(): SettingsEmptyState? =
        if (failed && sections == null) SettingsEmptyState(T.plebzHardware.unavailable, null, SettingIcon.HARDWARE, T.common.retry) else null

    override fun activate(id: String) {
        if (id == SettingsEmptyState.RETRY_ID) {
            if (failed) read()
            return
        }
        super.activate(id)
    }

    override fun build(rows: Rows): List<SettingsGroup> {
        val sections = sections ?: return emptyList()
        val actions = SettingsGroup(
            ACTIONS,
            null,
            listOf(
                rows.link(COPY, T.plebzHardware.copy, T.plebzHardware.copyDescription, SettingIcon.COPY, trailing = LinkTrailing.NONE) { copy() },
                rows.link(
                    REFRESH, T.plebzHardware.refresh, T.plebzHardware.refreshDescription, SettingIcon.REFRESH,
                    trailing = LinkTrailing.NONE, busy = reading?.isActive == true,
                ) { read() },
            ),
        )
        return listOf(actions) + sections.map { section ->
            SettingsGroup(
                section.id,
                section.title,
                section.facts.map { fact ->
                    // A fact, not a control: it takes focus so a remote can walk the report, and does nothing.
                    rows.link(fact.id, fact.name, null, fact.rowIcon, trailing = LinkTrailing.NONE, subtitleLines = 2, valueLabel = fact.value) {}
                },
            )
        }
    }

    private fun read() {
        if (reading?.isActive == true) return
        failed = false
        reading = scope.launch {
            try {
                val report = withContext(background) { probe.read() }
                sections = PlebzHardwareSections.of(report)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e) { "reading the hardware report failed" }
                failed = true
                // Check again failed: the last report stays, and says so.
                if (sections != null) message(T.plebzHardware.unavailable, error = true)
            }
            reading = null
            publish()
        }
        // Check again shows its spinner while it reads.
        publish()
    }

    private fun copy() {
        val sections = sections ?: return
        copyText(PlebzHardwareSections.asText(sections, "${T.app.title} $appVersion · ${T.plebzHardware.title}"))
        message(T.plebzHardware.copied)
    }

    companion object {
        const val ACTIONS = "actions"
        const val COPY = "hardware_copy"
        const val REFRESH = "hardware_refresh"
        private const val TAG = "hardware"
    }
}
