package com.getbeamlink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.ConnectionState
import com.getbeamlink.DeviceConnectedGreen
import com.getbeamlink.R
import com.getbeamlink.model.PairedDevice

/** 얇은 연결 줄에서 누른 것. 연결을 맡은 화면(MainContent)이 처리한다. */
enum class WorkspaceRequest { SCREEN, RECONNECT, WAKE, MANAGE }

/**
 * 워크스페이스가 지금 보여 주는 Mac 의 지문. 붙어 있으면 붙은 Mac, 아니면 걸고 있거나 다시 걸 Mac,
 * 아직 아무 데도 걸지 않았으면 마지막에 쓴 Mac 이다.
 */
fun currentMacFingerprint(
    devices: List<PairedDevice>,
    connected: Boolean,
    attachedFingerprint: String?,
    lastConnectedFingerprint: String,
): String? = attachedFingerprint?.takeIf { connected }
    ?: lastConnectedFingerprint.takeIf { it.isNotEmpty() }
    ?: devices.filter { it.authToken != null }.maxByOrNull { it.lastConnectedAt }?.fingerprint

/**
 * 워크스페이스 상단 막대 바로 밑의 얇은 연결 줄: 지금 Mac, 연결 상태, 주소. 누르면 기기 관리를 연다.
 * 붙어 있으면 화면 연결 단추, 끊겼으면 재연결(깨우기 주소를 아는 Mac 은 깨우기도)을 둔다.
 */
@Composable
fun ConnectionStrip(
    name: String,
    address: String,
    state: ConnectionState,
    /** 못 붙은 이유나 Mac 에서 할 일. 있을 때만 줄 밑에 작게 보인다. */
    detail: String?,
    canWake: Boolean,
    onRequest: (WorkspaceRequest) -> Unit,
) {
    val down = state == ConnectionState.ERROR || state == ConnectionState.IDLE
    val dot = when (state) {
        ConnectionState.CONNECTED -> DeviceConnectedGreen
        ConnectionState.CONNECTING -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.error
    }
    val label = stringResource(
        when (state) {
            ConnectionState.CONNECTED -> R.string.status_connected
            ConnectionState.CONNECTING -> R.string.status_connecting
            else -> R.string.status_disconnected
        },
    )
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(onClickLabel = stringResource(R.string.device_list_title)) { onRequest(WorkspaceRequest.MANAGE) }
                    .padding(start = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(dot, CircleShape))
                // Only the name and the address give way: the state must stay readable next to a long name.
                Text(
                    text = name,
                    modifier = Modifier.weight(2f, fill = false),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                // The buttons need the room while the link is down; an unnamed Mac already shows its address.
                if (!down && !address.startsWith("$name:")) {
                    Text(
                        text = address,
                        modifier = Modifier.weight(3f, fill = false),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (state == ConnectionState.CONNECTED) {
                IconButton(onClick = { onRequest(WorkspaceRequest.SCREEN) }, modifier = Modifier.size(width = 48.dp, height = 40.dp)) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.connect_screen),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            // Keeps the play button's place while dialling: a second tap there must not open device management.
            if (state == ConnectionState.CONNECTING) Spacer(Modifier.width(48.dp))
            if (down) {
                if (canWake) StripButton(stringResource(R.string.wake_mac_action)) { onRequest(WorkspaceRequest.WAKE) }
                StripButton(stringResource(R.string.reconnect)) { onRequest(WorkspaceRequest.RECONNECT) }
            }
        }
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                modifier = Modifier.padding(start = 32.dp, end = 16.dp, bottom = 8.dp),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = if (down) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StripButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(40.dp)) {
        Text(text, fontSize = 13.sp, maxLines = 1, color = Color.Unspecified)
    }
}
