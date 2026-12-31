package com.getbeamlink.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.R

/** 주소·포트·지문을 직접 넣어 Mac 을 등록하는 접이식 카드. 기기 화면과 기기 관리가 같이 쓴다. */
@Composable
fun ManualEntryCard(
    initialPort: String,
    /** 연결 중에는 등록 단추를 끈다. */
    connecting: Boolean,
    onSaveManualDevice: (host: String, port: Int, fingerprint: String) -> Unit,
    initialHost: String = "",
    initialFingerprint: String = "",
) {
    var host by rememberSaveable(initialHost) { mutableStateOf(initialHost) }
    var port by rememberSaveable(initialPort) { mutableStateOf(initialPort) }
    var fingerprint by rememberSaveable(initialFingerprint) { mutableStateOf(initialFingerprint) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val canConnect = host.isNotBlank() &&
        fingerprint.isNotBlank() &&
        port.toIntOrNull() in 1..65535 &&
        !connecting

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.manual_entry),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (expanded) "−" else "+",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (expanded) {
                EntryField(
                    value = host,
                    onValueChange = { host = it },
                    label = stringResource(R.string.host_label),
                    hint = stringResource(R.string.host_hint),
                    icon = Icons.Default.Wifi,
                )
                EntryField(
                    value = port,
                    onValueChange = { port = it.filter(Char::isDigit) },
                    label = stringResource(R.string.port_label),
                    hint = stringResource(R.string.port_hint),
                    icon = Icons.Default.Settings,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                EntryField(
                    value = fingerprint,
                    onValueChange = { fingerprint = it },
                    label = stringResource(R.string.fingerprint_label),
                    hint = stringResource(R.string.fingerprint_hint),
                    icon = Icons.Default.CheckCircle,
                )

                Button(
                    onClick = {
                        val trimmedHost = host.trim()
                        val trimmedFingerprint = fingerprint.trim()
                        val parsedPort = port.toIntOrNull() ?: return@Button
                        if (trimmedHost.isBlank() || trimmedFingerprint.isBlank() || parsedPort !in 1..65535) {
                            return@Button
                        }
                        onSaveManualDevice(trimmedHost, parsedPort, trimmedFingerprint)
                        // 다음 추가도 무조건 수동 입력으로 시작한다.
                        host = ""
                        fingerprint = ""
                        port = initialPort
                    },
                    enabled = canConnect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.save_device),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun EntryField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    hint: String,
    icon: ImageVector,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = keyboardOptions,
        label = { Text(label) },
        placeholder = { Text(hint) },
        leadingIcon = {
            Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}
