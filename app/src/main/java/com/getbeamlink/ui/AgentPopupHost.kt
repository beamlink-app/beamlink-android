package com.getbeamlink.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.getbeamlink.R
import com.getbeamlink.terminal.AgentPopups
import com.getbeamlink.terminal.AgentStatus
import com.getbeamlink.terminal.StatusDot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How long a popup stays when nobody touches it. */
private const val POPUP_SHOW_MS = 10_000L

/**
 * 앱 위쪽에 뜨는 에이전트 알림([AgentPopups]). 어느 화면 위에나 뜬다. 누르면 그 세션을 열고, 옆이나 위로 밀면 팝업만
 * 지운다. 그냥 두면 잠시 뒤 사라진다.
 */
@Composable
fun AgentPopupHost(
    onOpen: (AgentPopups.Popup) -> Unit,
    /** Name of the Mac the alert is from, when it is not the one in use. */
    otherMacName: (AgentPopups.Popup) -> String?,
    modifier: Modifier = Modifier,
) {
    val popup by AgentPopups.current.collectAsState()
    AnimatedContent(
        targetState = popup,
        modifier = modifier.fillMaxWidth(),
        contentKey = { it?.id },
        transitionSpec = {
            (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) using null
        },
        label = "agent_popup",
    ) { shown ->
        if (shown != null) {
            AgentPopupCard(
                popup = shown,
                macName = remember(shown.id) { otherMacName(shown) },
                onOpen = {
                    AgentPopups.dismiss(shown)
                    onOpen(shown)
                },
            )
        }
    }
}

/**
 * The popup's own tone. A shadow hardly shows on the dark theme, so there it is a little lighter than the cards
 * under it; half a step keeps the small text readable. The light theme's surface is already the lightest.
 */
@Composable
private fun popupColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (colors.surface.luminance() < 0.5f) lerp(colors.surface, colors.surfaceVariant, 0.5f) else colors.surface
}

@Composable
private fun AgentPopupCard(popup: AgentPopups.Popup, macName: String?, onOpen: () -> Unit) {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(dragging) {
        if (dragging) return@LaunchedEffect
        delay(POPUP_SHOW_MS)
        AgentPopups.dismiss(popup)
    }
    val status = stringResource(
        if (popup.status == AgentStatus.BLOCKED) R.string.agent_status_blocked else R.string.agent_alert_finished,
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .offset { offset.value.round() }
            .pointerInput(popup.id) {
                val away = 40.dp.toPx()
                // Kept apart from the animation: several moves can arrive before it catches up.
                var pulled = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        pulled = offset.value
                        dragging = true
                    },
                    onDragCancel = {
                        scope.launch { offset.animateTo(Offset.Zero) }
                        dragging = false
                    },
                    onDragEnd = {
                        val (x, y) = pulled
                        val sideways = abs(x) >= abs(y)
                        scope.launch {
                            when {
                                sideways && abs(x) > away -> offset.animateTo(Offset(if (x < 0) -size.width * 1.2f else size.width * 1.2f, y))
                                !sideways && -y > away / 2 -> offset.animateTo(Offset(x, -size.height * 2f))
                                else -> {
                                    offset.animateTo(Offset.Zero)
                                    dragging = false
                                    return@launch
                                }
                            }
                            AgentPopups.dismiss(popup)
                        }
                    },
                ) { change, amount ->
                    change.consume()
                    // There is nothing to pull down.
                    pulled = (pulled + amount).let { it.copy(y = it.y.coerceAtMost(0f)) }
                    val target = pulled
                    scope.launch { offset.snapTo(target) }
                }
            }
            .semantics {
                liveRegion = LiveRegionMode.Polite
                dismiss {
                    AgentPopups.dismiss(popup)
                    true
                }
            },
        shape = RoundedCornerShape(14.dp),
        color = popupColor(),
        // Only a hint of an edge: the tone and the shadow set the popup apart.
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        shadowElevation = 16.dp,
    ) {
        Row(
            modifier = Modifier.clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(popup.status)
            Column(Modifier.weight(1f)) {
                Text(
                    popup.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(status, popup.agent, macName).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
