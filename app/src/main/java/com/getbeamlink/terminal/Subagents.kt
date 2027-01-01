package com.getbeamlink.terminal

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.getbeamlink.R
import org.json.JSONObject

/*
 * 서브에이전트 보기
 *
 * 변경 전 정책 - 에이전트가 띄운 서브에이전트는 Mac 앱의 Agents 섹션에만 보였다. 폰의 터미널 화면 상단 화살표는 다른
 *   탭을 고르는 시트를 열었다.
 * 변경 후 정책 - 워크스페이스가 보이는 동안 Mac 마다 5초 간격으로 목록을 묻는다(Claude Code·XITA 세션이 있을 때만).
 *   목록에서는 그 세션 줄 밑에 접고 펴는 줄로, 터미널 화면에서는 상단 화살표의 시트로 보인다. 탭은 탭 줄과 목록에서
 *   고른다. 이 질문을 모르는 Mac 앱에는 그 연결에서 다시 묻지 않고, 시트에 업데이트 안내를 보인다.
 * 변경 이유 - 에이전트가 일을 나눠 맡긴 상태를 폰에서도 확인한다.
 * 영향 범위 - 세션 줄 밑의 추가 줄과 상단 화살표 시트. 세션 줄 자체와 알림은 그대로다.
 */

/** One subagent an agent session started. It has no terminal of its own. */
data class Subagent(
    val id: String,
    val description: String,
    /** What sort of agent it is (explore, general, …); may be empty. */
    val kind: String,
    /** WORKING, IDLE (waiting) or DONE. */
    val status: AgentStatus,
)

/** Only these agents record their subagents where the Mac app can read them. */
internal val TerminalInfo.mayHaveSubagents: Boolean
    get() = agent?.lowercase() in setOf("claude", "xita")

object SubagentWire {
    /** `{"method":"agent.subagents"}` for `app.call`. */
    fun request(): JSONObject = JSONObject().put("method", "agent.subagents")

    /** The answer by terminal id, in the Mac's order. */
    fun parse(data: JSONObject): Map<String, List<Subagent>> {
        val list = data.optJSONArray("subagents") ?: return emptyMap()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { it.optString("terminalId").isNotEmpty() && it.optString("id").isNotEmpty() }
            .groupBy({ it.optString("terminalId") }) { item ->
                Subagent(
                    id = item.optString("id"),
                    description = item.optString("description"),
                    kind = item.optString("kind"),
                    status = when (item.optString("state")) {
                        "working" -> AgentStatus.WORKING
                        "done" -> AgentStatus.DONE
                        else -> AgentStatus.IDLE
                    },
                )
            }
    }
}

/** 세션 줄 밑의 서브에이전트: 수를 보이는 줄을 누르면 접고 편다. 하나를 누르면 그 세션을 연다. */
@Composable
internal fun SubagentsUnderRow(
    subagents: List<Subagent>,
    /** Of the session row above. */
    indent: Dp,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
) {
    if (subagents.isEmpty()) return
    // Under the session's name: the row's own padding, its dot and the gap after it.
    Column(Modifier.fillMaxWidth().padding(start = indent + 26.dp)) {
        val working = subagents.count { it.status == AgentStatus.WORKING }
        Row(
            Modifier.fillMaxWidth().clickableCard(onToggle).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                contentDescription = stringResource(if (expanded) R.string.collapse else R.string.expand),
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                listOfNotNull(
                    stringResource(R.string.subagents_count, subagents.size),
                    if (working > 0) stringResource(R.string.subagents_working, working) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            subagents.forEach { SubagentRow(it, lines = 1, Modifier.clickableCard(onOpen).padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)) }
        }
    }
}

@Composable
private fun SubagentRow(subagent: Subagent, lines: Int, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(subagent.status)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                subagent.description.ifBlank { subagent.id },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
            if (subagent.kind.isNotBlank()) {
                Text(
                    subagent.kind,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            subagent.status.label(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 터미널 화면 상단 화살표로 여는, 보고 있는 세션의 서브에이전트. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubagentsSheet(subagents: List<Subagent>, supported: Boolean, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) { SubagentsSheetContent(subagents, supported) }
}

@Composable
internal fun SubagentsSheetContent(
    subagents: List<Subagent>,
    /** False: this Mac's app is too old to tell. */
    supported: Boolean,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
            if (subagents.isEmpty()) stringResource(R.string.subagents) else stringResource(R.string.subagents_count, subagents.size),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
        )
        if (subagents.isEmpty()) {
            Text(
                stringResource(if (supported) R.string.subagents_none else R.string.subagents_update_mac),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        LazyColumn(Modifier.heightIn(max = 380.dp).fillMaxWidth()) {
            items(subagents, key = { it.id }) { SubagentRow(it, lines = 3, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
        }
    }
}
