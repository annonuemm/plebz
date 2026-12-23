package com.edde746.plezy.ui.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.edde746.plezy.data.DataRepairResult
import com.edde746.plezy.data.Salvaged
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.probe.layoutProbe

/**
 * Plebz: what the platform does for the startup failure screen's "Speicher reparieren" ([StartupFailureScreen]), over
 * [com.edde746.plezy.app.AppBootstrap.repairData].
 */
interface PlebzStorageRepair {
    /** [repair] closed the app's database: only [restart] starts it again, this process's Retry can't. */
    val closed: Boolean

    /** Repairs the saved data; a throw changed nothing. */
    suspend fun repair(): DataRepairResult

    /** Starts the app anew. */
    fun restart()
}

/** What [result] kept and lost, one sentence each; servers and profiles always, the rest only where some is gone. */
internal fun repairReport(result: DataRepairResult): List<String> = listOfNotNull(
    when (result.accounts) {
        Salvaged.ALL -> T.startup.repairedAccounts
        Salvaged.PART -> T.startup.repairedAccountsPart
        Salvaged.NONE -> T.startup.repairedAccountsLost
    },
    T.startup.repairedSettingsLost.takeIf { result.settings != Salvaged.ALL },
    T.startup.repairedDownloadsLost.takeIf { result.downloads != Salvaged.ALL },
)

/** The storage was repaired: what was kept, and the start (focused). */
@Composable
internal fun StorageRepaired(result: DataRepairResult, onStart: () -> Unit) {
    val start = remember { FocusRequester() }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // The button takes the focus only once it follows it: Android hands it over as the repair's button goes, a
        // moment too early, and the cursor stood on it undrawn.
        withFrameNanos { }
        ready = true
        withFrameNanos { }
        start.requestFocus()
    }
    Column(Modifier.widthIn(max = 560.dp).padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(PlezyIcons.CheckCircle, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(T.startup.repairedTitle, Modifier.layoutProbe("startup.title"), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        for (line in repairReport(result)) {
            Spacer(Modifier.height(8.dp))
            Text(line, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        PlezyButton(T.startup.repairedStart, onStart, Modifier.focusRequester(start).focusProperties { canFocus = ready }.layoutProbe("startup.repairedStart"), style = ButtonStyle.PRIMARY, icon = PlezyIcons.PlayArrow)
    }
}
