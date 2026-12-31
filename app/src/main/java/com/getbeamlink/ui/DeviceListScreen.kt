package com.getbeamlink.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.getbeamlink.DeviceConnectedGreen
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.R
import com.getbeamlink.model.PairedDevice
import com.getbeamlink.terminal.MachineOffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    devices: List<PairedDevice>,
    /** 연결된 세션의 호스트(연결됨일 때만 non-null). 카드 아이콘 테두리용. */
    connectedHost: String? = null,
    onBack: () -> Unit,
    onAddDevice: () -> Unit,
    onDownloadMac: () -> Unit,
    onConnectDevice: (PairedDevice, String) -> Unit,
    onOpenTerminal: (PairedDevice) -> Unit,
    onAliasChange: (PairedDevice, String?) -> Unit,
    onRemoveDevice: (PairedDevice) -> Unit,
    modifier: Modifier = Modifier,
    /** 주소·Tailscale 주소·포트 저장. 값이 잘못돼 저장하지 않았으면 false. */
    onEndpointChange: (PairedDevice, String, String?, Int) -> Boolean = { _, _, _, _ -> false },
    /** 터미널 요청 경로가 붙은 지금 연결의 Mac 인증서 지문. 없으면 '내 머신 목록 보내기'를 숨긴다. */
    connectedFingerprint: String? = null,
    /** 지금 연결된 Mac(첫 인자)에 보낼 다른 기기들을 보낸다. */
    onSendMachines: (PairedDevice, List<PairedDevice>) -> Unit = { _, _ -> },
    /** 이 지문의 기기로 스크롤한다(홈 기기 행에서 들어왔을 때). 스크롤하면 [onFocusConsumed]. */
    focusFingerprint: String? = null,
    onFocusConsumed: () -> Unit = {},
    /** 목록 맨 아래에 붙는 직접 입력 카드. */
    manualEntry: @Composable () -> Unit = {},
) {
    val listState = rememberLazyListState()
    /*
     * 홈 기기 행에서 연 기기로 스크롤
     *
     * 변경 전 정책 - 기기 관리는 상단 막대 아이콘으로만 열렸고 늘 목록 맨 위에서 시작했다.
     * 변경 후 정책 - 홈의 기기 행을 눌러 열면 그 기기 카드까지 스크롤하고, 한 번 스크롤하면 대상을 비운다
     *   (다시 열거나 목록이 바뀌어도 또 움직이지 않게).
     * 변경 이유 - 홈에서 고른 Mac 의 관리 항목(웹 접속 주소 등)을 바로 보게(2026-12-15).
     * 영향 범위 - 기기 관리의 처음 스크롤 위치만. 상단 막대로 열면 전과 같다.
     */
    LaunchedEffect(focusFingerprint) {
        val target = focusFingerprint ?: return@LaunchedEffect
        val index = devices.indexOfFirst { it.fingerprint.equals(target, ignoreCase = true) }
        if (index >= 0) listState.animateScrollToItem(index)
        onFocusConsumed()
    }
    var pendingRemoval by remember { mutableStateOf<PairedDevice?>(null) }
    var pendingAliasEdit by remember { mutableStateOf<PairedDevice?>(null) }
    var pendingEndpointEdit by remember { mutableStateOf<PairedDevice?>(null) }
    var pendingMachineOffer by remember { mutableStateOf<PairedDevice?>(null) }

    pendingMachineOffer?.let { target ->
        val machines = MachineOffer.machinesFor(devices, target.fingerprint)
        SendMachinesDialog(
            target = target,
            machines = machines,
            onConfirm = {
                pendingMachineOffer = null
                onSendMachines(target, machines)
            },
            onDismiss = { pendingMachineOffer = null },
        )
    }

    pendingEndpointEdit?.let { device ->
        EditEndpointDialog(
            device = device,
            onConfirm = { host, tailscaleHost, port ->
                if (onEndpointChange(device, host, tailscaleHost, port)) pendingEndpointEdit = null
            },
            onDismiss = { pendingEndpointEdit = null },
        )
    }

    pendingRemoval?.let { device ->
        RemoveDeviceDialog(
            device = device,
            onConfirm = {
                pendingRemoval = null
                onRemoveDevice(device)
            },
            onDismiss = { pendingRemoval = null },
        )
    }

    pendingAliasEdit?.let { device ->
        EditAliasDialog(
            device = device,
            onConfirm = { alias ->
                pendingAliasEdit = null
                onAliasChange(device, alias)
            },
            onDismiss = { pendingAliasEdit = null },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.device_list_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
    Column(
        modifier = modifier
            .padding(padding)
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.device_count_format, devices.size),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
            onClick = onAddDevice,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.add_device))
        }

        if (devices.isEmpty()) {
            EmptyDeviceList(onDownloadMac = onDownloadMac)
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(
                    items = devices,
                    key = { device -> "${device.macAddress}:${device.fingerprint}" },
                ) { device ->
                    DeviceCard(
                        device = device,
                        connectedHost = connectedHost,
                        onConnect = { host -> onConnectDevice(device, host) },
                        onOpenTerminal = { onOpenTerminal(device) },
                        onEditAlias = { pendingAliasEdit = device },
                        onEditEndpoint = { pendingEndpointEdit = device },
                        onRemove = { pendingRemoval = device },
                        // 지금 연결된 Mac 카드에서만 보인다. 보낼 다른 기기가 없으면 꺼진다.
                        sendMachinesEnabled = connectedFingerprint
                            ?.takeIf { it.equals(device.fingerprint, ignoreCase = true) }
                            ?.let { MachineOffer.machinesFor(devices, it).isNotEmpty() },
                        onSendMachines = { pendingMachineOffer = device },
                    )
                }
                item(key = "manual-entry") {
                    Box(Modifier.padding(bottom = 24.dp)) { manualEntry() }
                }
            }
        }
    }
    }
}

@Composable
private fun EmptyDeviceList(onDownloadMac: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Devices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(64.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                        .padding(14.dp),
                )
                Text(
                    text = stringResource(R.string.empty_devices_title),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                OnboardingStep(
                    number = 1,
                    title = stringResource(R.string.empty_step1_title),
                    body = stringResource(R.string.empty_step1_body),
                )
                OnboardingStep(
                    number = 2,
                    title = stringResource(R.string.empty_step2_title),
                    body = stringResource(R.string.empty_step2_body),
                )

                Button(
                    onClick = onDownloadMac,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.install_download), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun OnboardingStep(
    number: Int,
    title: String,
    body: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = body,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
                textAlign = TextAlign.Start,
            )
        }
    }
}

/*
 * 기기 카드의 웹 접속 주소
 *
 * 변경 전 정책 - 웹 접속 주소는 Mac 설정 화면에서만 볼 수 있었다.
 * 변경 후 정책 - Mac 이 알려 준 주소를 카드에 한 줄씩 보이고, 줄마다 복사 단추를 둔다. 아직 모르면(그 Mac 에
 *   새 버전으로 연결한 적이 없음) 연결하면 보인다고, 빈 목록이면 웹 접속이 꺼져 있다고 알린다.
 * 변경 이유 - 폰에서 Mac 마다 웹 접속 주소를 확인·복사하게(2026-12-15).
 * 영향 범위 - 기기 관리 카드 표시만. 주소를 바꾸거나 여는 동작은 없다.
 */
@Composable
private fun WebAccessAddresses(webUrls: List<String>?) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copiedMessage = stringResource(R.string.web_access_copied)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.web_access_title),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        when {
            webUrls == null -> Text(
                text = stringResource(R.string.web_access_unknown),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            webUrls.isEmpty() -> Text(
                text = stringResource(R.string.web_access_off),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> webUrls.forEach { url ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = url,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(url))
                            Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = stringResource(R.string.web_access_copy),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(
    device: PairedDevice,
    connectedHost: String?,
    onConnect: (String) -> Unit,
    onOpenTerminal: () -> Unit,
    onEditAlias: () -> Unit,
    onEditEndpoint: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    /** null 이면 '내 머신 목록 보내기'를 숨기고, false 면 꺼서 보여 준다. */
    sendMachinesEnabled: Boolean? = null,
    onSendMachines: () -> Unit = {},
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 연결된 기기의 아이콘은 초록 테두리로 표시한다(홈과 동일 스펙).
                    val connected = connectedHost != null && (
                        connectedHost.equals(device.tailscaleHost, ignoreCase = true) ||
                            connectedHost.equals(device.macAddress, ignoreCase = true)
                        )
                    Icon(
                        imageVector = Icons.Default.Devices,
                        contentDescription = if (connected) stringResource(R.string.status_connected) else null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (connected) 1.5.dp else 0.dp,
                                color = if (connected) DeviceConnectedGreen else Color.Transparent,
                                shape = CircleShape,
                            )
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(9.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.alias ?: device.deviceName,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (device.alias != null) {
                            Text(
                                text = device.deviceName,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = device.macAddress,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        device.tailscaleHost?.let { tailscaleHost ->
                            Text(
                                text = tailscaleHost,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                IconButton(onClick = onOpenTerminal) {
                    Icon(
                        imageVector = Icons.Default.Terminal,
                        contentDescription = "Terminal Workspace",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.remove_device),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }

            WebAccessAddresses(webUrls = device.webUrls)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onEditAlias,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(if (device.alias == null) stringResource(R.string.alias_set) else stringResource(R.string.alias_edit))
                }
                OutlinedButton(
                    onClick = onEditEndpoint,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.endpoint_edit))
                }
            }

            if (sendMachinesEnabled != null) {
                OutlinedButton(
                    onClick = onSendMachines,
                    enabled = sendMachinesEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.machines_offer_action))
                }
            }

            DeviceInfoRow(label = stringResource(R.string.port_label), value = device.port.toString())
            DeviceInfoRow(label = stringResource(R.string.fingerprint_label), value = device.fingerprint)
            DeviceInfoRow(label = stringResource(R.string.last_connected), value = formatLastConnected(device.lastConnectedAt))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onConnect(device.macAddress) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(stringResource(R.string.connect_host))
                }
                device.tailscaleHost?.let { tailscaleHost ->
                    OutlinedButton(
                        onClick = { onConnect(tailscaleHost) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(stringResource(R.string.tailscale))
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.security),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = stringResource(R.string.verified),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun DeviceInfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RemoveDeviceDialog(
    device: PairedDevice,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_device_confirm, device.deviceName)) },
        text = { Text(stringResource(R.string.remove_device_body)) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** 보낼 머신 이름 목록과 '비밀은 보내지 않는다' 안내를 보여 주고 확인을 받는다(기기 목록·터미널 허브 공용). */
@Composable
internal fun SendMachinesDialog(
    target: PairedDevice,
    machines: List<PairedDevice>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.machines_offer_title, MachineOffer.displayName(target))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                machines.forEach { machine ->
                    Text(
                        text = "• " + MachineOffer.displayName(machine),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.machines_offer_body),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = machines.isNotEmpty()) { Text(stringResource(R.string.machines_offer_send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun EditAliasDialog(
    device: PairedDevice,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var alias by remember(device) { mutableStateOf(device.alias.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.alias_for, device.deviceName)) },
        text = {
            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it },
                singleLine = true,
                label = { Text(stringResource(R.string.alias)) },
                placeholder = { Text(device.deviceName) },
            )
        },
        confirmButton = { Button(onClick = { onConfirm(alias) }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                TextButton(onClick = { onConfirm(null) }) { Text(stringResource(R.string.clear)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** 주소·Tailscale 주소·포트 수정. 주소가 비었거나 포트가 1~65535 밖이면 저장 단추가 꺼진다. */
@Composable
private fun EditEndpointDialog(
    device: PairedDevice,
    onConfirm: (host: String, tailscaleHost: String?, port: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var host by remember(device) { mutableStateOf(device.macAddress) }
    var tailscaleHost by remember(device) { mutableStateOf(device.tailscaleHost.orEmpty()) }
    var portText by remember(device) { mutableStateOf(device.port.toString()) }
    val port = portText.trim().toIntOrNull()?.takeIf { it in 1..65_535 }
    val valid = host.isNotBlank() && port != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.endpoint_for, device.alias ?: device.deviceName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.endpoint_host)) },
                    isError = host.isBlank(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = tailscaleHost,
                    onValueChange = { tailscaleHost = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.endpoint_tailscale)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { next -> portText = next.filter(Char::isDigit).take(5) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.port_label)) },
                    isError = port == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (port != null) onConfirm(host, tailscaleHost.ifBlank { null }, port) },
                enabled = valid,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun formatLastConnected(timestamp: Long): String {
    if (timestamp <= 0L) return stringResource(R.string.never)
    return SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))
}
