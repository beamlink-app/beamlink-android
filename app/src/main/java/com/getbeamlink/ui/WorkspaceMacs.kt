package com.getbeamlink.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import com.getbeamlink.ConnectionState
import com.getbeamlink.R
import com.getbeamlink.model.PairedDevice
import com.getbeamlink.terminal.MacLinks
import com.getbeamlink.terminal.TerminalRepository
import com.getbeamlink.terminal.WorkspaceMac

/** What the strip of a Mac that is not on the main connection shows. [phase] is null while it has no link. */
internal fun linkState(registered: Boolean, phase: MacLinks.Phase?): ConnectionState = when {
    !registered -> ConnectionState.ERROR
    phase == MacLinks.Phase.CONNECTED -> ConnectionState.CONNECTED
    phase == MacLinks.Phase.UNREACHABLE || phase == MacLinks.Phase.REFUSED -> ConnectionState.ERROR
    else -> ConnectionState.CONNECTING
}

/**
 * 워크스페이스의 섹션들: 기기 목록 순서 그대로. 주 연결의 Mac 은 [mainRepository] 와 [mainStrip], 나머지는 보조
 * 연결([links])의 저장소와 상태를 쓴다. 주 연결이 아직 기록에 없는 Mac(등록하는 중)에 걸려 있으면 그것이 맨 위다.
 */
@Composable
fun workspaceMacs(
    devices: List<PairedDevice>,
    mainMac: String?,
    /** For a main Mac without a record. */
    mainName: String,
    mainRepository: TerminalRepository,
    mainStrip: @Composable (SectionFold?) -> Unit,
    links: Map<String, MacLinks.Link>,
    onRequest: (MacRequest) -> Unit,
): List<WorkspaceMac> {
    val listed = devices.filter { it.fingerprint.isNotBlank() }.distinctBy { it.fingerprint.uppercase() }
    val macs = listed.map { device ->
        key(device.fingerprint) {
            val name = device.alias ?: device.deviceName
            if (device.fingerprint.equals(mainMac, ignoreCase = true)) {
                WorkspaceMac(device.fingerprint, name, mainRepository, strip = mainStrip)
            } else {
                val link = links[device.fingerprint.uppercase()]
                val phase = link?.phase?.collectAsState()?.value
                // A token the Mac just took back is still in this list: the link knows better.
                val registered = device.authToken != null && phase != MacLinks.Phase.REFUSED
                val state = linkState(registered, phase)
                val endpoint = link?.repository?.activeFileTransferClient()?.endpoint
                val host = endpoint?.host ?: device.tailscaleHost?.takeIf { it.isNotBlank() } ?: device.macAddress
                WorkspaceMac(
                    fingerprint = device.fingerprint,
                    name = name,
                    repository = link?.repository,
                    showsSessions = state != ConnectionState.ERROR,
                ) { fold ->
                    ConnectionStrip(
                        name = name,
                        address = "$host:${endpoint?.port ?: device.port}",
                        state = state,
                        detail = if (registered) null else stringResource(R.string.connect_register_again),
                        canWake = !device.wakeMacs.isNullOrEmpty(),
                        fold = fold,
                        onRequest = { onRequest(MacRequest(it, device.fingerprint)) },
                    )
                }
            }
        }
    }
    val mainListed = listed.any { it.fingerprint.equals(mainMac, ignoreCase = true) }
    return if (mainListed) macs else listOf(WorkspaceMac(mainMac, mainName, mainRepository, strip = mainStrip)) + macs
}
