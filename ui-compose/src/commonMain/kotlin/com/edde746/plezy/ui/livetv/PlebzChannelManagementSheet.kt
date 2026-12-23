package com.edde746.plezy.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edde746.plezy.livetv.LiveTvChannel
import com.edde746.plezy.livetv.LiveTvChannelLayout
import com.edde746.plezy.livetv.LiveTvManagedGroup
import com.edde746.plezy.livetv.liveTvGroupLabel
import com.edde746.plezy.livetv.liveTvLayoutChannelKey
import com.edde746.plezy.livetv.liveTvManagedChannelsInGroup
import com.edde746.plezy.livetv.liveTvManagedGroups
import com.edde746.plezy.strings.T
import com.edde746.plezy.ui.components.ButtonStyle
import com.edde746.plezy.ui.components.IconButtonStyle
import com.edde746.plezy.ui.components.PlezyButton
import com.edde746.plezy.ui.components.PlezyIconButton
import com.edde746.plezy.ui.components.PlezySheet
import com.edde746.plezy.ui.components.TextFieldDialog
import com.edde746.plezy.ui.icons.PlezyIcons
import com.edde746.plezy.ui.theme.LocalPlezyColors

/**
 * Plebz: Clean Material 3 Expressive rename dialog for a channel or group, with optional "Restore original name" button.
 */
@Composable
internal fun PlebzRenameDialog(
    title: String,
    label: String,
    initialValue: String,
    canRestore: Boolean,
    probe: String,
    onSave: (String) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberTextFieldState(initialText = initialValue)
    TextFieldDialog(
        title = title,
        state = state,
        label = label,
        probe = probe,
        onSubmit = { value ->
            onSave(value)
            onDismiss()
        },
        onCancel = onDismiss,
        leading = if (canRestore) {
            {
                PlezyButton(
                    T.liveTv.restoreOriginalName,
                    {
                        onRestore()
                        onDismiss()
                    },
                    style = ButtonStyle.TEXT,
                )
            }
        } else {
            null
        },
    )
}

private sealed interface RenameTarget {
    data class Group(val key: String, val currentLabel: String, val isRenamed: Boolean) : RenameTarget
    data class Channel(val key: String, val currentName: String, val isRenamed: Boolean) : RenameTarget
}

/**
 * Plebz: Full Channel & Group Management sheet (ported from Plebz 2.x's `showChannelManagementSheet`):
 * lists ALL groups (including hidden ones) in custom order with move up/down, rename/restore, show/hide, and
 * drill-down into each group's channels (or opens straight into channels when only one group exists).
 */
@Composable
internal fun PlebzChannelManagementSheet(
    rawChannels: List<LiveTvChannel>,
    layout: LiveTvChannelLayout,
    hideCountryPrefix: Boolean,
    onToggleGroupHidden: (String, Boolean) -> Unit,
    onToggleChannelHidden: (String, Boolean) -> Unit,
    onRenameGroup: (String, String?) -> Unit,
    onRenameChannel: (String, String?) -> Unit,
    onReorderGroups: (List<String>) -> Unit,
    onReorderChannels: (String, List<String>) -> Unit,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPlezyColors.current
    val groups = remember(rawChannels, layout, hideCountryPrefix) {
        liveTvManagedGroups(rawChannels, layout, stripCountryPrefix = hideCountryPrefix)
    }
    val singleGroupMode = groups.size <= 1
    var activeGroupKey by remember(singleGroupMode) {
        mutableStateOf<String?>(if (singleGroupMode) groups.singleOrNull()?.key ?: "" else null)
    }
    var renameTarget by remember { mutableStateOf<RenameTarget?>(null) }
    // Plebz: where the focus goes when the groups list shows again (the group left, or the first after a reset).
    var returnKey by remember { mutableStateOf<String?>(null) }
    var returnTurn by remember { mutableStateOf(0) }
    val backToGroups = {
        returnKey = activeGroupKey
        returnTurn++
        activeGroupKey = null
    }

    val sheetTitle = activeGroupKey?.let { key ->
        if (key.isEmpty()) {
            T.liveTv.manageChannels
        } else {
            layout.groupNames[key]?.takeIf { it.isNotBlank() } ?: liveTvGroupLabel(key, stripCountryPrefix = hideCountryPrefix)
        }
    } ?: T.liveTv.manageChannels

    PlezySheet(
        onDismiss = {
            if (activeGroupKey != null && !singleGroupMode) {
                backToGroups()
            } else {
                onDismiss()
            }
        },
        label = sheetTitle,
        probe = "liveTv.manageChannels",
        contentTitle = activeGroupKey != null,
        header = {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (activeGroupKey != null && !singleGroupMode) {
                    PlezyIconButton(
                        PlezyIcons.ArrowBack,
                        T.common.back,
                        { backToGroups() },
                        style = IconButtonStyle.PLAIN,
                    )
                }
                Text(
                    sheetTitle,
                    Modifier.weight(1f).testTag("plebz.manageChannels.title"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (activeGroupKey == null && !layout.isEmpty) {
                    PlezyButton(
                        T.liveTv.resetChannelLayout,
                        {
                            onResetAll()
                            // Plebz: the button goes with the layout it reset; the first group takes the focus.
                            returnKey = null
                            returnTurn++
                        },
                        style = ButtonStyle.TEXT,
                    )
                }
            }
        },
    ) {
        val currentGroup = activeGroupKey
        if (currentGroup == null) {
            ManagedGroupsList(
                groups = groups,
                onMove = { from, to ->
                    val keys = groups.map { it.key }.toMutableList()
                    if (from in keys.indices && to in keys.indices && from != to) {
                        keys.add(to, keys.removeAt(from))
                        onReorderGroups(keys)
                    }
                },
                onRename = { group ->
                    renameTarget = RenameTarget.Group(group.key, group.label, group.isRenamed)
                },
                onToggleHidden = { group ->
                    onToggleGroupHidden(group.key, !group.isHidden)
                },
                onOpenChannels = { group ->
                    activeGroupKey = group.key
                },
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                focusKey = returnKey,
                focusTurn = returnTurn,
            )
        } else {
            val channels = remember(rawChannels, currentGroup, layout) {
                liveTvManagedChannelsInGroup(rawChannels, currentGroup, layout)
            }
            ManagedChannelsList(
                channels = channels,
                layout = layout,
                onMove = { from, to ->
                    val keys = channels.map(::liveTvLayoutChannelKey).toMutableList()
                    if (from in keys.indices && to in keys.indices && from != to) {
                        keys.add(to, keys.removeAt(from))
                        onReorderChannels(currentGroup, keys)
                    }
                },
                onRename = { channel ->
                    val key = liveTvLayoutChannelKey(channel)
                    val custom = layout.channelNames[key]
                    renameTarget = RenameTarget.Channel(key, custom ?: channel.displayName, custom != null)
                },
                onToggleHidden = { channel ->
                    val key = liveTvLayoutChannelKey(channel)
                    onToggleChannelHidden(key, !layout.isChannelHidden(key))
                },
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            )
        }
    }

    when (val target = renameTarget) {
        is RenameTarget.Group -> PlebzRenameDialog(
            title = T.liveTv.renameGroup,
            label = T.liveTv.groupNameLabel,
            initialValue = target.currentLabel,
            canRestore = target.isRenamed,
            probe = "liveTv.renameGroup",
            onSave = { onRenameGroup(target.key, it) },
            onRestore = { onRenameGroup(target.key, null) },
            onDismiss = { renameTarget = null },
        )
        is RenameTarget.Channel -> PlebzRenameDialog(
            title = T.liveTv.renameChannel,
            label = T.liveTv.channelNameLabel,
            initialValue = target.currentName,
            canRestore = target.isRenamed,
            probe = "liveTv.renameChannel",
            onSave = { onRenameChannel(target.key, it) },
            onRestore = { onRenameChannel(target.key, null) },
            onDismiss = { renameTarget = null },
        )
        null -> Unit
    }
}

/**
 * Keeps the row [moved] in [list]'s view once [order] has it at its new place: a lazy list stays with its first shown
 * row, so a row moved over that one would leave the screen with the cursor on it.
 */
@Composable
private fun KeepMovedInView(list: LazyListState, order: List<String>, moved: String?) {
    LaunchedEffect(order) {
        val index = order.indexOf(moved ?: return@LaunchedEffect)
        if (index < 0) return@LaunchedEffect
        withFrameNanos {}
        val view = list.layoutInfo
        val row = view.visibleItemsInfo.firstOrNull { it.index == index }
        when {
            row == null || row.offset < 0 -> list.scrollToItem(index)
            row.offset + row.size > view.viewportEndOffset - view.afterContentPadding ->
                list.scrollBy((row.offset + row.size - view.viewportEndOffset + view.afterContentPadding).toFloat())
        }
    }
}

@Composable
private fun ManagedGroupsList(
    groups: List<LiveTvManagedGroup>,
    onMove: (Int, Int) -> Unit,
    onRename: (LiveTvManagedGroup) -> Unit,
    onToggleHidden: (LiveTvManagedGroup) -> Unit,
    onOpenChannels: (LiveTvManagedGroup) -> Unit,
    modifier: Modifier = Modifier,
    // Plebz: the group whose chevron takes the focus as the list shows (back from its channels, after a reset).
    focusKey: String? = null,
    focusTurn: Int = 0,
) {
    val colors = LocalPlezyColors.current
    val chevrons = remember { mutableMapOf<String, FocusRequester>() }
    val chevronOf = { key: String -> chevrons.getOrPut(key) { FocusRequester() } }
    LaunchedEffect(focusTurn) {
        if (focusTurn == 0) return@LaunchedEffect
        val key = focusKey?.takeIf { wanted -> groups.any { it.key == wanted } } ?: groups.firstOrNull()?.key ?: return@LaunchedEffect
        withFrameNanos {}
        runCatching { chevronOf(key).requestFocus() }
    }
    val list = rememberLazyListState()
    var moved by remember { mutableStateOf<String?>(null) }
    KeepMovedInView(list, groups.map { it.key }, moved)
    LazyColumn(
        modifier = modifier,
        state = list,
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(groups, key = { _, g -> g.key }) { index, group ->
            val subtitle = if (group.hiddenCount == 0) {
                T.liveTv.channelCount(group.count.toString())
            } else {
                T.liveTv.channelCountWithHidden(group.count.toString(), group.hiddenCount.toString())
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceHigh.copy(alpha = if (group.isHidden) 0.42f else 0.72f))
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    if (group.key.isEmpty()) PlezyIcons.LiveTv else PlezyIcons.Folder,
                    contentDescription = null,
                    Modifier.size(18.dp).alpha(if (group.isHidden) 0.40f else 0.78f),
                    tint = colors.text,
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .alpha(if (group.isHidden) 0.48f else 1f),
                ) {
                    Text(
                        group.label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Plebz: never disabled at the list's end (a disabled button drops the focus to the sheet's top): it does
                // nothing there and stands back.
                PlezyIconButton(
                    PlezyIcons.KeyboardArrowUp,
                    T.liveTv.moveUp,
                    {
                        if (index > 0) {
                            moved = group.key
                            onMove(index, index - 1)
                        }
                    },
                    Modifier.alpha(if (index > 0) 1f else 0.35f),
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
                // Plebz: never disabled at the list's end (a disabled button drops the focus to the sheet's top): it does
                // nothing there and stands back.
                PlezyIconButton(
                    PlezyIcons.KeyboardArrowDown,
                    T.liveTv.moveDown,
                    {
                        if (index < groups.lastIndex) {
                            moved = group.key
                            onMove(index, index + 1)
                        }
                    },
                    Modifier.alpha(if (index < groups.lastIndex) 1f else 0.35f),
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
                if (group.key.isNotEmpty()) {
                    PlezyIconButton(
                        PlezyIcons.Edit,
                        T.liveTv.renameGroup,
                        { onRename(group) },
                        style = IconButtonStyle.PLAIN,
                        size = 32.dp,
                    )
                }
                PlezyIconButton(
                    if (group.isHidden) PlezyIcons.VisibilityOff else PlezyIcons.Visibility,
                    if (group.isHidden) T.liveTv.showInGuide else T.liveTv.hideFromGuide,
                    { onToggleHidden(group) },
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
                PlezyIconButton(
                    PlezyIcons.ChevronRight,
                    T.liveTv.manageChannels,
                    { onOpenChannels(group) },
                    Modifier.focusRequester(chevronOf(group.key)),
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
            }
        }
    }
}

@Composable
private fun ManagedChannelsList(
    channels: List<LiveTvChannel>,
    layout: LiveTvChannelLayout,
    onMove: (Int, Int) -> Unit,
    onRename: (LiveTvChannel) -> Unit,
    onToggleHidden: (LiveTvChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Plebz: opening a group puts the focus on its first channel, not on the sheet's header.
    val firstChannel = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { firstChannel.requestFocus() }
    }
    val colors = LocalPlezyColors.current
    val list = rememberLazyListState()
    var moved by remember { mutableStateOf<String?>(null) }
    KeepMovedInView(list, channels.map(::liveTvLayoutChannelKey), moved)
    LazyColumn(
        modifier = modifier,
        state = list,
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(channels, key = { _, ch -> liveTvLayoutChannelKey(ch) }) { index, channel ->
            val key = liveTvLayoutChannelKey(channel)
            val hidden = layout.isChannelHidden(key)
            val customName = layout.channelNames[key]
            val title = customName ?: channel.displayName
            val subtitle = listOfNotNull(
                channel.number,
                channel.displayName.takeIf { customName != null && customName != it },
            ).joinToString(" · ").ifEmpty { null }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceHigh.copy(alpha = if (hidden) 0.42f else 0.72f))
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(18.dp).alpha(if (hidden) 0.40f else 0.78f), contentAlignment = Alignment.Center) {
                    Icon(PlezyIcons.LiveTv, contentDescription = null, Modifier.size(16.dp), tint = colors.text)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .alpha(if (hidden) 0.48f else 1f),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Plebz: never disabled at the list's end (a disabled button drops the focus to the sheet's top): it does
                // nothing there and stands back.
                PlezyIconButton(
                    PlezyIcons.KeyboardArrowUp,
                    T.liveTv.moveUp,
                    {
                        if (index > 0) {
                            moved = key
                            onMove(index, index - 1)
                        }
                    },
                    Modifier.alpha(if (index > 0) 1f else 0.35f),
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
                // Plebz: never disabled at the list's end (a disabled button drops the focus to the sheet's top): it does
                // nothing there and stands back.
                PlezyIconButton(
                    PlezyIcons.KeyboardArrowDown,
                    T.liveTv.moveDown,
                    {
                        if (index < channels.lastIndex) {
                            moved = key
                            onMove(index, index + 1)
                        }
                    },
                    Modifier.alpha(if (index < channels.lastIndex) 1f else 0.35f),
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
                PlezyIconButton(
                    PlezyIcons.Edit,
                    T.liveTv.renameChannel,
                    { onRename(channel) },
                    if (index == 0) Modifier.focusRequester(firstChannel) else Modifier,
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
                PlezyIconButton(
                    if (hidden) PlezyIcons.VisibilityOff else PlezyIcons.Visibility,
                    if (hidden) T.liveTv.showInGuide else T.liveTv.hideFromGuide,
                    { onToggleHidden(channel) },
                    style = IconButtonStyle.PLAIN,
                    size = 32.dp,
                )
            }
        }
    }
}
