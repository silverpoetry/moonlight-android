package com.limelight.ui.compose.hosts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.limelight.computers.model.HostConnectionState
import com.limelight.computers.model.HostConnectionState.Reachability
import com.limelight.computers.model.HostEndpoint
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.R
import com.limelight.stream.launch.RecentStreamSession
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.windowSizeDp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback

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
        val width = windowSizeDp().width
        val columns = when {
            width >= 1120.dp -> 3
            width >= 720.dp -> 2
            else -> 1
        }
        val count = stringResource(R.string.host_count_online, hosts.count { it.online }, hosts.size)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = list,
            modifier = modifier.testTag("hosts.list"),
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            if (featured == null || columns > 1) {
                item(key = "count", span = { GridItemSpan(maxLineSpan) }) { HostHeading(count) }
            }
            if (featured != null) {
                if (columns == 1) item(key = "last") { HostHeading(stringResource(R.string.hosts_last_used), count) }
                item(key = "host:" + featured.id) {
                    DeviceCard(featured, sessions[featured.id], true, status(featured.connectionState), listener,
                        showRecentLabel = columns > 1)
                }
                if (others.isNotEmpty() && columns == 1) {
                    item(key = "others") { HostHeading(stringResource(R.string.hosts_other)) }
                }
            }
            items(others, key = { "host:" + it.id }) { host ->
                DeviceCard(host, sessions[host.id], false, status(host.connectionState), listener)
            }
        }
    }
}

@Composable
private fun HostHeading(title: String, summary: String? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        SmallTitle(title, Modifier.weight(1f, fill = false), insideMargin = PaddingValues(0.dp))
        if (summary != null) {
            SmallTitle(summary, insideMargin = PaddingValues(start = 8.dp))
        }
    }
}

@Composable
private fun DeviceCard(
    host: HostRuntimeSnapshot,
    session: RecentStreamSession?,
    featured: Boolean,
    status: Int,
    listener: HostScreenRenderer.Listener?,
    showRecentLabel: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    val menu = { listener?.onHostMenuRequested(host); Unit }
    val connect = { listener?.onStreamRequested(host); Unit }
    val apps = { listener?.onAppsRequested(host); Unit }
    val ready = host.online && host.paired
    val checking = host.connectionState.reachability == Reachability.UNKNOWN
    val running = host.connectionState.runningAppId.takeIf { ready && it > 0 }
    val resume = ready && (session != null || running != null)
    val action = when {
        checking -> R.string.host_checking
        !host.online -> R.string.host_check_again
        !host.paired -> R.string.host_pair_short
        resume -> R.string.applist_menu_resume
        else -> R.string.host_action_apps
    }
    val label = stringResource(action).trim()
    val more = stringResource(R.string.host_options)
    val active = host.connectionState.activeEndpoint.takeIf { host.online }
    val endpoint = active ?: host.record.getEndpoint(HostEndpoint.Kind.MANUAL)
        ?: host.record.endpoints.firstOrNull()
    val recentName = session?.appName?.trim()?.takeUnless { it.isBlank() || it == "app" || (host.online && !host.paired) }
    val currentName = if (running != null) {
        runningAppTitle(host, running) ?: recentName.takeIf { session?.appId == running }
    } else null
    val pairedState = when {
        !host.online -> null
        host.paired -> R.string.host_paired
        host.connectionState.pairingStatus == HostConnectionState.PairingStatus.NOT_PAIRED -> R.string.host_unpaired
        else -> null
    }
    val network = stringResource(if (checking) R.string.host_checking else status).trim()
    val pair = pairedState?.let { stringResource(it) }
    val lastUsed = if (showRecentLabel) stringResource(R.string.hosts_last_used) else null
    val summary = listOfNotNull(network, pair, lastUsed).joinToString(" · ")
    val recent = recentName.takeIf { running == null }
    val appLabel = stringResource(R.string.host_action_apps).trim()
    val compact = LocalDensity.current.fontScale > 1.15f || windowSizeDp().width < 355.dp
    val fallback = if (running != null) R.string.host_running else R.string.host_last_session
    val interaction = remember { MutableInteractionSource() }
    Card(Modifier.fillMaxWidth().indication(interaction, remember { SinkFeedback(sinkAmount = .975f) })) {
        Column(
            Modifier.fillMaxWidth().testTag((if (featured) "host.featured." else "host.row.") + host.id)
                .padding(bottom = if (resume) 8.dp else 6.dp),
        ) {
            Row(Modifier.fillMaxWidth().testTag("host.header." + host.id)
                .combinedClickable(interactionSource = interaction, indication = LocalIndication.current,
                    onClick = connect, onClickLabel = label, onLongClick = menu, onLongClickLabel = more)
                .padding(start = 16.dp, top = 12.dp, end = 5.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                HostGlyph(host.online, checking)
                Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(host.record.identity.displayName, style = styles.headline1, fontWeight = FontWeight.SemiBold, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Crossfade(summary, animationSpec = tween(150), label = "host status") {
                        Text(it, style = styles.footnote1, color = colors.onSurfaceVariantSummary)
                    }
                }
                when {
                    ready -> HostShortcut(appLabel, apps, grid = true, iconOnly = compact || appLabel.length > 9)
                    checking -> Unit
                    !host.online -> IconButton(onClick = connect, modifier = Modifier.size(44.dp)) {
                        Icon(rememberSymbolPainter(MiuixIcons.Symbol.Refresh, defaultSize = 21.dp), label,
                            tint = colors.onSurfaceSecondary)
                    }
                    else -> HostShortcut(label, connect)
                }
                IconButton(onClick = menu, modifier = Modifier.size(44.dp)) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.More, defaultSize = 21.dp), more,
                        tint = colors.onSurfaceVariantSummary)
                }
            }
            if (endpoint != null) {
                RouteDisclosure(host, endpoint, active != null, menu)
            }
            if (resume || recent != null) {
                HorizontalDivider(Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp),
                    color = colors.dividerLine.copy(alpha = .55f))
                val title = currentName ?: recent
                val caption = if (running != null) R.string.host_running_title else R.string.host_last_app
                val sessionModifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)
                    .testTag("host.session." + host.id)
                val resumeText = stringResource(R.string.host_resume_short)
                Row(
                    sessionModifier.then(if (resume) Modifier.clip(RoundedCornerShape(12.dp))
                        .combinedClickable(onClickLabel = label, role = Role.Button, onClick = connect,
                            onLongClick = menu, onLongClickLabel = more) else Modifier)
                        .padding(start = 6.dp, end = 4.dp, top = 6.dp).heightIn(min = if (resume) 44.dp else 30.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        if (title != null) {
                            Text(stringResource(caption), style = styles.footnote2, color = colors.onSurfaceVariantSummary)
                        }
                        Text(title ?: stringResource(fallback), style = styles.body2,
                            fontWeight = FontWeight.Medium, color = colors.onSurfaceSecondary,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (resume) {
                        val short = if (compact || label.length > 11) resumeText else label
                        Row(Modifier.clip(CircleShape).background(colors.secondaryVariant)
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Play, defaultSize = 15.dp), null, tint = colors.primary)
                            Text(short, style = styles.subtitle, color = colors.onSecondaryVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HostGlyph(online: Boolean, checking: Boolean) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        Icon(rememberSymbolPainter(MiuixIcons.Symbol.Computer, weight = SymbolWeights.Medium, defaultSize = 34.dp),
            null, tint = if (online) colors.onSurfaceSecondary else colors.onSurfaceVariantActions)
        Box(Modifier.align(Alignment.BottomEnd).background(colors.surfaceVariant, CircleShape).padding(2.dp)) {
            if (checking) InfiniteProgressIndicator(size = 11.dp, color = colors.onSurfaceVariantSummary)
            else Box(Modifier.size(9.dp).background(
                if (online) Color(0xFF32B56B) else colors.onSurfaceVariantActions, CircleShape))
        }
    }
}

@Composable
private fun HostShortcut(label: String, onClick: () -> Unit, grid: Boolean = false, iconOnly: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    val tint = if (grid) colors.onSurfaceSecondary else colors.primary
    Button(onClick, minWidth = 44.dp, minHeight = 44.dp, cornerRadius = 18.dp,
        colors = ButtonDefaults.buttonColors(color = Color.Transparent),
        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        if (grid) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.GridView, defaultSize = 19.dp),
                if (iconOnly) label else null, tint = tint)
            if (!iconOnly) Spacer(Modifier.width(5.dp))
        }
        if (!iconOnly) Text(label, style = MiuixTheme.textStyles.subtitle, color = tint,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RouteDisclosure(host: HostRuntimeSnapshot, endpoint: HostEndpoint, active: Boolean, menu: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    val haptics = LocalHapticFeedback.current
    var expanded by rememberSaveable(host.id) { mutableStateOf(false) }
    val toggle = stringResource(if (expanded) R.string.host_hide_routes else R.string.host_show_routes)
    val rotation by animateFloatAsState(if (expanded) -90f else 90f, tween(180), label = "connection details")
    val address = HostScreenRenderer.formatEndpoint(endpoint)
    val caption = stringResource(if (active) R.string.host_active_endpoint else R.string.host_saved_endpoint)
    val addressStyle = styles.footnote1.copy(textDirection = TextDirection.Ltr)
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp)
        .clip(RoundedCornerShape(12.dp))
        .testTag("host.address." + host.id)
        .combinedClickable(onClickLabel = toggle, role = Role.Button,
            onLongClick = menu, onLongClickLabel = stringResource(R.string.host_options)) {
            expanded = !expanded
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }.padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                if (maxWidth / LocalDensity.current.fontScale < 255.dp || address.length > 24) {
                    Column(Modifier.padding(vertical = 5.dp)) {
                        Text(caption, style = styles.footnote2, color = colors.onSurfaceVariantSummary)
                        Text(address, style = addressStyle, color = colors.onSurfaceSecondary,
                            maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(caption, Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * .46f),
                            style = styles.footnote2, color = colors.onSurfaceVariantSummary)
                        Text(address, Modifier.weight(1f), style = addressStyle, textAlign = TextAlign.End, color = colors.onSurfaceSecondary,
                            maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward, defaultSize = 16.dp), null,
                modifier = Modifier.graphicsLayer { rotationZ = rotation }, tint = colors.onSurfaceVariantActions)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(190), expandFrom = Alignment.Top) + fadeIn(tween(140)),
            exit = shrinkVertically(tween(160), shrinkTowards = Alignment.Top) + fadeOut(tween(100)),
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RouteDetail(R.string.host_http_port, endpoint.port.toString())
                if (active && host.connectionState.httpsPort > 0) {
                    RouteDetail(R.string.host_https_port, host.connectionState.httpsPort.toString())
                }
                host.record.endpoints.distinctBy { it.address to it.port }.forEach { saved ->
                    if (saved.address == endpoint.address && saved.port == endpoint.port) return@forEach
                    val route = when (saved.kind) {
                        HostEndpoint.Kind.MANUAL -> R.string.host_manual_route
                        HostEndpoint.Kind.REMOTE -> R.string.host_remote_route
                        else -> R.string.host_local_route
                    }
                    RouteDetail(route, HostScreenRenderer.formatEndpoint(saved))
                }
            }
        }
    }
}

@Composable
private fun RouteDetail(label: Int, value: String) {
    val styles = MiuixTheme.textStyles
    Row(Modifier.fillMaxWidth().padding(end = 24.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(label), Modifier.weight(1f), style = styles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(value, Modifier.weight(1.6f), style = styles.footnote1.copy(textDirection = TextDirection.Ltr),
            color = MiuixTheme.colorScheme.onSurfaceSecondary, textAlign = TextAlign.End)
    }
}
