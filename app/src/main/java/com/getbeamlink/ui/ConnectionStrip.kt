package com.getbeamlink.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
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
enum class WorkspaceRequest { SCREEN, RECONNECT, WAKE, SWITCH, MANAGE }

/** [kind] pressed on the strip of [mac] (fingerprint), or of the Mac of the main connection when null. */
class MacRequest(val kind: WorkspaceRequest, val mac: String? = null)

/** Folding of the section a strip is the title of. */
class SectionFold(val folded: Boolean, val onToggle: () -> Unit)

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

/*
 * 연결 정보를 눌렀을 때
 *
 * 변경 전 정책 - 누르면 기기 관리에서 지금 Mac 을 열었다.
 * 변경 후 정책 - 누르면 기기 변경 시트, 길게 누르면 기기 관리에서 지금 Mac 을 연다.
 * 변경 이유 - 여기서는 Mac 을 바꾸는 일이 더 잦다. 시트의 기기 카드도 길게 누르면 기기 관리다.
 * 영향 범위 - 연결 줄의 이름·상태·주소 부분. 화면 연결·재연결·깨우기 단추는 그대로다.
 */
/**
 * 워크스페이스에서 Mac 한 대의 섹션 제목이 되는 얇은 연결 줄: 이름, 연결 상태, 주소. 누르면 기기 변경 시트, 길게
 * 누르면 기기 관리를 연다. 붙어 있으면 화면 연결 단추, 끊겼으면 재연결(깨우기 주소를 아는 Mac 은 깨우기도)을 둔다.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConnectionStrip(
    name: String,
    address: String,
    state: ConnectionState,
    /** 못 붙은 이유나 Mac 에서 할 일. 있을 때만 줄 밑에 작게 보인다. */
    detail: String?,
    canWake: Boolean,
    /** 있으면 맨 왼쪽에 섹션을 접고 펴는 단추를 둔다. */
    fold: SectionFold? = null,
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
            if (fold != null) {
                IconButton(onClick = fold.onToggle, modifier = Modifier.size(40.dp)) {
                    Icon(
                        if (fold.folded) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(if (fold.folded) R.string.expand else R.string.collapse),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .combinedClickable(
                        onClickLabel = stringResource(R.string.device_switch_title),
                        onLongClickLabel = stringResource(R.string.device_list_title),
                        onLongClick = { onRequest(WorkspaceRequest.MANAGE) },
                        onClick = { onRequest(WorkspaceRequest.SWITCH) },
                    )
                    .padding(start = if (fold != null) 4.dp else 16.dp),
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
            // Keeps the play button's place while dialling: a second tap there must not open the device switcher.
            if (state == ConnectionState.CONNECTING) Spacer(Modifier.width(48.dp))
            if (down) {
                if (canWake) StripButton(stringResource(R.string.wake_mac_action)) { onRequest(WorkspaceRequest.WAKE) }
                StripButton(stringResource(R.string.reconnect)) { onRequest(WorkspaceRequest.RECONNECT) }
            }
        }
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                // Under the name.
                modifier = Modifier.padding(start = if (fold != null) 60.dp else 32.dp, end = 16.dp, bottom = 8.dp),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = if (down) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
    }
}

@Composable
private fun StripButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(40.dp)) {
        Text(text, fontSize = 13.sp, maxLines = 1, color = Color.Unspecified)
    }
}
