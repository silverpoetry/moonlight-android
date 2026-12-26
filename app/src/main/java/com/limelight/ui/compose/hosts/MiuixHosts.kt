package com.limelight.ui.compose.hosts

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.computers.model.HostConnectionState
import com.limelight.computers.model.HostConnectionState.Reachability
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.ui.compose.components.MiPage
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val HostRuntimeSnapshot.id get() = record.identity.id.value
private val HostRuntimeSnapshot.online get() = connectionState.reachability == Reachability.ONLINE
private val HostRuntimeSnapshot.paired get() = connectionState.pairingStatus == HostConnectionState.PairingStatus.PAIRED

@Composable
internal fun MiuixHosts(
    title: String,
    hosts: List<HostRuntimeSnapshot>,
    empty: Boolean,
    recent: Set<String>,
    listener: HostScreenRenderer.Listener?,
    primary: (HostConnectionState, Boolean) -> Int,
    status: (HostConnectionState) -> Int,
    lastHostId: String? = null,
) {
    val list = rememberLazyGridState()
    val add = { listener?.onAddComputerRequested(); Unit }
    // A discovery result is never a recent session. Do not reorder devices as probes finish.
    val featured = hosts.find { it.id == lastHostId && it.id in recent }
    val ordered = if (featured == null) hosts else listOf(featured) + hosts.filterNot { it.id == featured.id }
    val angle = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    MiPage(title, list.canScrollBackward, actions = {
        GlassIconButton(onClick = {
            listener?.onRefreshRequested()
            scope.launch { angle.animateTo(angle.value + 360f, tween(490)) }
        }) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Refresh, defaultSize = 24.dp),
                stringResource(R.string.host_refresh), Modifier.graphicsLayer { rotationZ = angle.value })
        }
        GlassIconButton(onClick = add) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Add, defaultSize = 25.dp), stringResource(R.string.host_add))
        }
    }) { modifier, padding ->
        if (hosts.isEmpty()) {
            Box(modifier.padding(padding), contentAlignment = Alignment.Center) {
                if (!empty) InfiniteProgressIndicator() else Column(
                    Modifier.padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Computer, defaultSize = 64.dp), null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
                    Text(stringResource(R.string.host_empty_state), style = MiuixTheme.textStyles.body1,
                        textAlign = TextAlign.Center, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Button(onClick = add) {
                        Text(stringResource(R.string.host_add))
                    }
                }
            }
            return@MiPage
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 336.dp),
            state = list,
            modifier = modifier,
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
                SmallTitle(stringResource(R.string.host_count_online, hosts.count { it.online }, hosts.size),
                    insideMargin = PaddingValues(start = 16.dp, top = 2.dp))
            }
            items(ordered, key = { "host:" + it.id }) { host ->
                DeviceCard(host, host == featured, primary(host.connectionState, host.id in recent),
                    status(host.connectionState), listener)
            }
        }
    }
}

@Composable
private fun DeviceCard(
    host: HostRuntimeSnapshot, recent: Boolean, action: Int, status: Int,
    listener: HostScreenRenderer.Listener?,
) {
    val colors = MiuixTheme.colorScheme
    val menu = { listener?.onHostMenuRequested(host); Unit }
    val connect = { listener?.onStreamRequested(host); Unit }
    val ready = host.online && host.paired
    val label = when {
        host.online && !host.paired -> R.string.host_unpaired
        host.online && host.connectionState.runningAppId != 0 -> R.string.host_running
        else -> status
    }
    val address = if (host.online) host.connectionState.activeEndpoint?.address?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.host_no_route) else null
    Card(
        modifier = Modifier.fillMaxWidth().testTag((if (recent) "host.featured." else "host.row.") + host.id),
        onClick = connect, onLongPress = menu, showIndication = true,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 18.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Computer, defaultSize = 30.dp), null,
                tint = if (host.online) colors.onSurfaceSecondary else colors.onSurfaceVariantActions)
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(host.record.identity.displayName, style = MiuixTheme.textStyles.headline1,
                    fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Crossfade(label, label = "host state") { state ->
                    val last = if (recent) "  ·  " + stringResource(R.string.hosts_last_used) else ""
                    Text(stringResource(state).trim() + last, style = MiuixTheme.textStyles.body2,
                        color = colors.onSurfaceVariantSummary)
                }
                if (address != null) {
                    Text(address, style = MiuixTheme.textStyles.footnote1, color = colors.onSurfaceVariantSummary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!ready) {
                if (host.online) {
                    TextButton(stringResource(R.string.host_pair_short), onClick = connect,
                        minWidth = 56.dp, minHeight = 38.dp,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.textButtonColors(textColor = colors.primary),
                        textStyle = MiuixTheme.textStyles.body2)
                } else if (host.connectionState.reachability == Reachability.UNKNOWN) {
                    InfiniteProgressIndicator(size = 18.dp, color = colors.onSurfaceVariantActions)
                } else {
                    IconButton(onClick = connect, modifier = Modifier.size(44.dp)) {
                        Icon(rememberSymbolPainter(MiuixIcons.Symbol.Refresh, defaultSize = 20.dp),
                            stringResource(action).trim(), tint = colors.onSurfaceSecondary)
                    }
                }
            }
            IconButton(onClick = menu, modifier = Modifier.size(44.dp)) {
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.More, defaultSize = 21.dp),
                    stringResource(R.string.host_options), tint = colors.onSurfaceSecondary)
            }
        }
        if (ready) {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.onSurface.copy(alpha = .08f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                HostAction(stringResource(action).trim(), connect, Modifier.weight(1f), play = true)
                VerticalDivider(Modifier.height(18.dp), color = colors.onSurface.copy(alpha = .10f))
                HostAction(stringResource(R.string.host_action_apps).trim(),
                    { listener?.onAppsRequested(host) }, Modifier.weight(1f), play = false)
            }
        }
    }
}

@Composable
private fun HostAction(label: String, onClick: () -> Unit, modifier: Modifier, play: Boolean) {
    val colors = MiuixTheme.colorScheme
    val tint = if (play) colors.primary else colors.onSurfaceSecondary
    Button(onClick, modifier, colors = ButtonDefaults.buttonColors(color = Color.Transparent),
        minWidth = 0.dp, minHeight = 46.dp, insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
        val symbol = if (play) MiuixIcons.Symbol.Play else MiuixIcons.Symbol.GridView
        Icon(rememberSymbolPainter(symbol, defaultSize = 17.dp), null, tint = tint)
        Text(label, Modifier.padding(start = 6.dp), style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium, color = tint, textAlign = TextAlign.Center)
    }
}
