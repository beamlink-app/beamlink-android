package com.getbeamlink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.R
import com.getbeamlink.terminal.AgentPopups
import com.getbeamlink.terminal.AgentStatus
import com.getbeamlink.terminal.AlertInbox
import com.getbeamlink.terminal.StatusDot
import com.getbeamlink.terminal.relativeTime
import java.time.Instant

/** 워크스페이스 상단의 알림 단추. 안 읽은 수를 배지로 보인다. */
@Composable
internal fun AlertInboxButton(onClick: () -> Unit) {
    val context = LocalContext.current
    val entries by remember { AlertInbox.entries(context) }.collectAsState()
    val unread = entries.count { it.unread }
    val label = stringResource(R.string.alerts)
    val news = if (unread > 0) stringResource(R.string.alerts_unread, unread) else null
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else "$unread") } }) {
            Icon(
                Icons.Filled.Notifications,
                contentDescription = null,
                modifier = Modifier.semantics { contentDescription = listOfNotNull(label, news).joinToString(", ") },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 지난 에이전트 알림([AlertInbox]). 누르면 그 세션을 열고, 옆으로 밀면 그 알림만 지운다. 여는 순간 모두 읽은 것이 된다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlertInboxSheet(
    /** Name of a Mac to put on its alerts; null while only one is listed. */
    macName: (fingerprint: String?) -> String?,
    onOpen: (AlertInbox.Entry) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        AlertInboxContent(macName, onOpen)
    }
}

@Composable
internal fun AlertInboxContent(macName: (String?) -> String?, onOpen: (AlertInbox.Entry) -> Unit) {
    val context = LocalContext.current
    val entries by remember { AlertInbox.entries(context) }.collectAsState()
    // What was news when the list opened, or came while it is open, stays marked until it closes.
    var fresh by remember { mutableStateOf(emptySet<Long>()) }
    LaunchedEffect(entries) {
        val unread = entries.filter { it.unread }.map { it.id }
        if (unread.isEmpty()) return@LaunchedEffect
        fresh = fresh + unread
        AlertInbox.markAllRead(context)
    }
    DisposableEffect(Unit) {
        AgentPopups.listOpen = true
        onDispose { AgentPopups.listOpen = false }
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.alerts),
                modifier = Modifier.weight(1f),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (entries.isNotEmpty()) TextButton(onClick = { AlertInbox.clear(context) }) { Text(stringResource(R.string.alerts_clear)) }
        }
        if (entries.isEmpty()) {
            Text(
                stringResource(R.string.alerts_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            items(entries, key = { it.id }) { entry ->
                AlertRow(
                    entry = entry,
                    isNew = entry.unread || entry.id in fresh,
                    macName = macName(entry.macFingerprint),
                    onOpen = { onOpen(entry) },
                    onRemove = { AlertInbox.remove(context, entry.id) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlertRow(entry: AlertInbox.Entry, isNew: Boolean, macName: String?, onOpen: () -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) { if (swipe.currentValue != SwipeToDismissBoxValue.Settled) onRemove() }
    SwipeToDismissBox(
        state = swipe,
        modifier = Modifier.semantics {
            dismiss {
                onRemove()
                true
            }
        },
        backgroundContent = {
            val toEnd = swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier.fillMaxSize().background(colors.errorContainer).padding(horizontal = 20.dp),
                contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) { Icon(Icons.Filled.Delete, contentDescription = null, tint = colors.onErrorContainer) }
        },
    ) {
        val status = stringResource(
            if (entry.status == AgentStatus.BLOCKED) R.string.agent_status_blocked else R.string.agent_alert_finished,
        )
        // Opaque: what is under the row shows only where it was pushed away.
        val sheet = colors.surfaceContainerLow
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (isNew) colors.primary.copy(alpha = 0.12f).compositeOver(sheet) else sheet)
                .clickable(onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(entry.status)
            Column(Modifier.weight(1f)) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(status, entry.agent, macName).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                relativeTime(Instant.ofEpochMilli(entry.time).toString()),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
