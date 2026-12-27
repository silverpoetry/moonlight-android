package com.limelight.ui.compose.hosts

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.computers.model.HostConnectionState
import com.limelight.computers.model.HostConnectionState.PairingStatus
import com.limelight.computers.model.HostConnectionState.Reachability
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.ui.compose.components.MiOverflowButton
import com.limelight.ui.compose.theme.useMiuix
import top.yukonga.miuix.kmp.basic.Button as MiButton
import top.yukonga.miuix.kmp.basic.Card as MiCard
import top.yukonga.miuix.kmp.basic.Icon as MiIcon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

private enum class HostAction(@get:StringRes val label: Int) {
    CHECKING(R.string.host_checking),
    RETRY(R.string.host_check_again),
    PAIR(R.string.pcview_menu_pair_pc),
    START(R.string.host_action_stream),
    RESUME(R.string.applist_menu_resume),
    APPS(R.string.host_action_apps),
}

private fun HostConnectionState.primaryAction(hasRecentStream: Boolean): HostAction = when {
    reachability == Reachability.UNKNOWN -> HostAction.CHECKING
    reachability == Reachability.OFFLINE -> HostAction.RETRY
    pairingStatus != PairingStatus.PAIRED -> HostAction.PAIR
    runningAppId > 0 || hasRecentStream -> HostAction.RESUME
    else -> HostAction.START
}

/** One content tree for both styles. Only the surfaces, text styles and glyphs vary. */
@Composable
internal fun HostCard(
    host: HostRuntimeSnapshot,
    hasRecentStream: Boolean,
    listener: HostScreenRenderer.Listener?,
    compact: Boolean,
) {
    val id = host.record.identity.id.value
    val state = host.connectionState
    val primary = state.primaryAction(hasRecentStream)
    val (status, dot) = when (state.reachability) {
        Reachability.ONLINE -> R.string.pcview_menu_header_online to Color(0xFF43A047)
        Reachability.OFFLINE -> R.string.pcview_menu_header_offline to Color(0xFF757575)
        Reachability.UNKNOWN -> R.string.pcview_menu_header_unknown to Color(0xFF9E9E9E)
    }
    val endpoint = state.activeEndpoint?.takeIf { state.reachability == Reachability.ONLINE }
    val connect = { listener?.onStreamRequested(host); Unit }
    val menu = { listener?.onHostMenuRequested(host); Unit }
    val mi = useMiuix
    val type = MaterialTheme.typography
    val styles = MiuixTheme.textStyles
    // Keep the full line box so Latin and CJK names align across the tablet grid.
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    val title = if (mi) styles.title4.copy(lineHeight = 24.sp, lineHeightStyle = lines) else type.titleLarge
    val body = if (mi) styles.body2.copy(lineHeight = 20.sp, lineHeightStyle = lines) else type.bodyMedium
    val caption = if (mi) styles.footnote1.copy(lineHeight = 20.sp, lineHeightStyle = lines) else type.labelSmall
    val secondary = if (mi) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant
    val content: @Composable ColumnScope.() -> Unit = {
        val inset = if (compact) 16.dp else 20.dp
        val side = if (mi) inset else 0.dp
        Column(
            Modifier.fillMaxWidth().padding(
                if (mi) PaddingValues(vertical = inset) else PaddingValues(inset),
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 18.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = side, end = if (mi) side - 12.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (mi) 10.dp else 14.dp)) {
                if (mi) {
                    MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.ScreenMirroring, weight = SymbolWeights.Regular),
                        null, Modifier.size(34.dp), tint = MiuixTheme.colorScheme.onSurfaceSecondary)
                } else {
                    Icon(painterResource(R.drawable.ic_m3_computer), null, Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.weight(1f)) {
                    Text(host.record.identity.displayName, style = title,
                        fontWeight = if (mi) FontWeight.Medium else FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (mi) 5.dp else 8.dp)) {
                        Box(Modifier.size(if (mi) 6.dp else 8.dp).background(dot, CircleShape))
                        Text(stringResource(status).trim(), color = secondary, style = if (mi) caption else body)
                    }
                }
                val more = stringResource(R.string.host_options)
                val tag = Modifier.testTag("host.menu.$id")
                if (mi) {
                    MiOverflowButton(more, menu, tag)
                } else {
                    IconButton(onClick = menu, modifier = tag) {
                        Icon(painterResource(R.drawable.ic_m3_more_vert), more)
                    }
                }
            }
            // Use the full address line on tablets. On a compact phone, allow short addresses
            // to share the label's baseline and wrap longer ones onto their own line.
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = side),
                maxItemsInEachRow = if (compact) 2 else 1,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(stringResource(R.string.host_active_endpoint), modifier = Modifier.alignByBaseline(),
                    style = caption, color = secondary)
                Text(
                    endpoint?.let(HostScreenRenderer::formatEndpoint) ?: stringResource(R.string.host_active_endpoint_pending),
                    modifier = Modifier.alignByBaseline(),
                    style = if (endpoint != null) body.copy(textDirection = TextDirection.Ltr) else body,
                    color = if (mi && endpoint == null) secondary else Color.Unspecified,
                    maxLines = if (mi) 2 else 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = side).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)) {
                val primaryWeight = if (mi && LocalDensity.current.fontScale > 1.15f) 1.2f else 1f
                ActionButton(primary, Modifier.weight(primaryWeight).testTag("host.primary.$id"), connect)
                ActionButton(HostAction.APPS, Modifier.weight(1f).testTag("host.apps.$id")) {
                    listener?.onAppsRequested(host)
                }
            }
        }
    }
    val modifier = Modifier.fillMaxWidth().testTag("host.row.$id")
    if (mi) {
        MiCard(modifier, cornerRadius = 20.dp, onClick = connect, showIndication = true,
            pressFeedbackType = PressFeedbackType.Sink, content = content)
    } else {
        Card(modifier.clickable(onClick = connect), shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            content = content)
    }
}

@Composable
private fun ActionButton(action: HostAction, modifier: Modifier, onClick: () -> Unit) {
    val mi = useMiuix
    val enabled = action != HostAction.CHECKING
    val labelColor = when {
        !mi -> Color.Unspecified
        !enabled -> MiuixTheme.colorScheme.disabledOnSecondaryVariant
        action == HostAction.APPS -> MiuixTheme.colorScheme.onSecondaryVariant
        else -> MiuixTheme.colorScheme.onSurface
    }
    val content: @Composable RowScope.() -> Unit = {
        if (mi) {
            val symbol = when (action) {
                HostAction.CHECKING, HostAction.RETRY -> MiuixIcons.Symbol.Refresh
                HostAction.PAIR -> MiuixIcons.Symbol.Link
                HostAction.START, HostAction.RESUME -> MiuixIcons.Symbol.Play
                HostAction.APPS -> MiuixIcons.Symbol.GridView
            }
            MiIcon(rememberSymbolPainter(symbol, weight = SymbolWeights.Medium, defaultSize = 18.dp),
                null, tint = if (enabled && action != HostAction.APPS) MiuixTheme.colorScheme.primary else labelColor)
        } else {
            val icon = when (action) {
                HostAction.CHECKING, HostAction.RETRY -> R.drawable.ic_m3_restart
                HostAction.PAIR -> R.drawable.ic_m3_key
                HostAction.START, HostAction.RESUME -> R.drawable.ic_m3_play_arrow
                HostAction.APPS -> R.drawable.ic_m3_more_vert
            }
            Icon(painterResource(icon), null, Modifier.size(18.dp))
        }
        Text(stringResource(action.label).trim(), Modifier.padding(start = if (mi) 6.dp else 8.dp),
            style = if (mi) MiuixTheme.textStyles.body2.copy(lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                else MaterialTheme.typography.labelLarge,
            color = labelColor,
            textAlign = TextAlign.Center)
    }
    val button = modifier.fillMaxHeight()
    when {
        mi -> MiButton(onClick, button, enabled = enabled, minHeight = 44.dp,
            insideMargin = PaddingValues(horizontal = 6.dp, vertical = 10.dp), content = content)
        action == HostAction.APPS -> OutlinedButton(onClick, button, content = content)
        else -> Button(onClick, button, enabled = enabled, content = content)
    }
}
