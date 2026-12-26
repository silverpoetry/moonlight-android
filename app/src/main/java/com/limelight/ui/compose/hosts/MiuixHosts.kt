package com.limelight.ui.compose.hosts

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.computers.model.HostConnectionState
import com.limelight.computers.model.HostConnectionState.Reachability
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.stream.launch.RecentStreamSession
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.windowSizeDp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.SymbolWeights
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
    sessions: Map<String, RecentStreamSession>,
    listener: HostScreenRenderer.Listener?,
    status: (HostConnectionState) -> Int,
    lastHostId: String? = null,
    initializationFailed: Boolean = false,
) {
    val list = rememberLazyGridState()
    val add = { listener?.onAddComputerRequested(); Unit }
    // A discovery result is never a recent session. Do not reorder devices as probes finish.
    val featured = hosts.find { it.id == lastHostId && it.id in sessions }
    val others = if (featured == null) hosts else hosts.filterNot { it.id == featured.id }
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
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Add, defaultSize = 24.dp), stringResource(R.string.host_add))
        }
    }) { modifier, padding ->
        if (initializationFailed || hosts.isEmpty()) {
            Box(modifier.padding(padding), contentAlignment = Alignment.Center) {
                if (!initializationFailed && !empty) InfiniteProgressIndicator() else Column(
                    Modifier.padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Computer, defaultSize = 64.dp), null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
                    Text(stringResource(if (initializationFailed) R.string.host_initialization_failed else R.string.host_empty_state),
                        style = MiuixTheme.textStyles.body1,
                        textAlign = TextAlign.Center, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Button(onClick = { if (initializationFailed) listener?.onRefreshRequested() else add() }) {
                        Text(stringResource(if (initializationFailed) R.string.host_retry else R.string.host_add))
                    }
                }
            }
            return@MiPage
        }
        val compact = windowSizeDp().width < 720.dp
        val split = !compact && featured != null
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (compact) 1 else 2),
            state = list,
            modifier = modifier,
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            if (featured != null) {
                groupTitle("last", R.string.hosts_last_used, split && others.isEmpty())
                if (split && others.isNotEmpty()) groupTitle("others", R.string.hosts_other)
                item(key = "host:" + featured.id) {
                    Card(Modifier.fillMaxWidth()) {
                        DeviceRow(featured, sessions[featured.id], true, status(featured.connectionState), listener)
                    }
                }
            }
            if (others.isEmpty()) return@LazyVerticalGrid
            if (featured != null && !split) groupTitle("others", R.string.hosts_other)
            if (featured == null) {
                item(key = "count", span = { GridItemSpan(maxLineSpan) }) {
                    SmallTitle(stringResource(R.string.host_count_online, hosts.count { it.online }, hosts.size),
                        insideMargin = PaddingValues(start = 16.dp, top = 2.dp))
                }
            }
            if (compact || split) {
                // Keep the remaining devices in the right pane, even when the list spans multiple groups.
                others.chunked(8).forEachIndexed { index, group ->
                    if (split && index > 0) item(key = "spacer:$index") { Spacer(Modifier) }
                    item(key = "group:" + group.first().id) {
                        Card(Modifier.fillMaxWidth()) {
                            group.forEach { host ->
                                key(host.id) {
                                    DeviceRow(host, sessions[host.id], false, status(host.connectionState), listener)
                                }
                            }
                        }
                    }
                }
            } else {
                items(others, key = { "host:" + it.id }) { host ->
                    Card(Modifier.fillMaxWidth()) {
                        DeviceRow(host, sessions[host.id], false, status(host.connectionState), listener)
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.groupTitle(key: String, label: Int, fullWidth: Boolean = false) {
    item(key = key, span = { GridItemSpan(if (fullWidth) maxLineSpan else 1) }) {
        SmallTitle(stringResource(label), insideMargin = PaddingValues(start = 16.dp, top = 2.dp))
    }
}

@Composable
private fun DeviceRow(
    host: HostRuntimeSnapshot,
    session: RecentStreamSession?,
    featured: Boolean,
    status: Int,
    listener: HostScreenRenderer.Listener?,
) {
    val colors = MiuixTheme.colorScheme
    val menu = { listener?.onHostMenuRequested(host); Unit }
    val connect = { listener?.onStreamRequested(host); Unit }
    val apps = { listener?.onAppsRequested(host); Unit }
    val running = host.connectionState.runningAppId
    val ready = host.online && host.paired
    val resume = ready && (session != null || running != 0)
    val action = when {
        host.connectionState.reachability == Reachability.UNKNOWN -> R.string.host_checking
        !host.online -> R.string.host_check_again
        !host.paired -> R.string.host_pair_short
        resume -> R.string.applist_menu_resume
        else -> R.string.host_action_apps
    }
    val label = stringResource(action).trim()
    // Never label a different running app with a stale session name.
    val app = session?.takeIf { resume && (running == 0 || it.appId == running) }
        ?.appName?.trim()?.takeUnless { it.isBlank() || it == "app" }
    val state = when {
        host.online && !host.paired -> R.string.host_unpaired
        ready && running != 0 -> R.string.host_running
        else -> status
    }
    val narrow = windowSizeDp().width < 370.dp || LocalDensity.current.fontScale > 1.1f
    val summary = when {
        app == null -> stringResource(state).trim()
        narrow -> app
        running != 0 -> stringResource(R.string.host_app_running, app)
        else -> stringResource(state).trim() + " · " + app
    }
    val more = stringResource(R.string.host_options)
    BasicComponent(
        modifier = Modifier.fillMaxWidth()
            .testTag((if (featured) "host.featured." else "host.row.") + host.id)
            .combinedClickable(onClick = connect, onClickLabel = label, onLongClick = menu, onLongClickLabel = more),
        insideMargin = PaddingValues(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
        startAction = {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Computer, weight = SymbolWeights.Medium, defaultSize = 30.dp), null,
                modifier = Modifier.padding(end = 4.dp),
                tint = if (host.online) colors.onSurfaceSecondary else colors.onSurfaceVariantActions)
        },
        endActions = {
            if (host.connectionState.reachability == Reachability.UNKNOWN) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    InfiniteProgressIndicator(size = 18.dp, color = colors.onSurfaceVariantActions)
                }
            } else if (!host.online || (resume && (narrow || !featured))) {
                IconButton(onClick = connect, modifier = Modifier.weight(1f, fill = false).size(44.dp)) {
                    val symbol = if (resume) MiuixIcons.Symbol.Play else MiuixIcons.Symbol.Refresh
                    Icon(rememberSymbolPainter(symbol, defaultSize = 24.dp), label,
                        tint = if (resume) colors.primary else colors.onSurfaceSecondary)
                }
            } else if (resume || !ready) {
                TextButton(if (resume) stringResource(R.string.host_resume_short) else label,
                    onClick = connect, modifier = Modifier.weight(1f, fill = false), minWidth = 56.dp, minHeight = 38.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.textButtonColors(textColor = colors.primary),
                    textStyle = MiuixTheme.textStyles.body2)
            }
            if (ready) {
                IconButton(onClick = apps, modifier = Modifier.size(44.dp)) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.GridView, defaultSize = 24.dp),
                        stringResource(R.string.host_action_apps).trim(), tint = colors.onSurfaceSecondary)
                }
            }
            IconButton(onClick = menu, modifier = Modifier.size(44.dp)) {
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.More, defaultSize = 24.dp), more,
                    tint = colors.onSurfaceSecondary)
            }
        },
    ) {
        Text(host.record.identity.displayName, style = MiuixTheme.textStyles.headline1,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Crossfade(summary, label = "host state") {
            Text(it, style = MiuixTheme.textStyles.body2, color = colors.onSurfaceVariantSummary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
