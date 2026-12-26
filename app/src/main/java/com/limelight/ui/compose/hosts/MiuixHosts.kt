package com.limelight.ui.compose.hosts

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.R
import com.limelight.computers.model.HostConnectionState
import com.limelight.computers.model.HostConnectionState.Reachability
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.ui.compose.components.MiPage
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun MiuixHosts(
    title: String,
    hosts: List<HostRuntimeSnapshot>,
    empty: Boolean,
    recent: Set<String>,
    listener: HostScreenRenderer.Listener?,
    primary: (HostConnectionState, Boolean) -> Int,
    status: (HostConnectionState) -> Int,
) {
    val grid = rememberLazyGridState()
    val add = { listener?.onAddComputerRequested(); Unit }
    MiPage(title, grid.canScrollBackward, actions = {
        GlassIconButton(onClick = { listener?.onRefreshRequested() }) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Refresh, defaultSize = 24.dp),
                stringResource(R.string.host_refresh))
        }
        GlassIconButton(onClick = add) {
            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Add, defaultSize = 25.dp),
                stringResource(R.string.host_add))
        }
    }) { modifier, padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(315.dp),
            state = grid, modifier = modifier, contentPadding = padding, overscrollEffect = null,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (hosts.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val count = hosts.count { it.connectionState.reachability == Reachability.ONLINE }
                    SmallTitle(stringResource(R.string.host_count_online, count, hosts.size),
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 2.dp))
                }
            } else if (empty) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Monitor(true, Modifier.width(124.dp))
                        Text(stringResource(R.string.host_empty_state), color = MiuixTheme.colorScheme.onSurfaceVariantActions)
                        Button(onClick = add, colors = ButtonDefaults.buttonColorsPrimary()) {
                            Text(stringResource(R.string.host_add), color = MiuixTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
            items(hosts, key = { it.record.identity.id.value }) { host ->
                val state = host.connectionState
                HostTile(
                    Modifier.animateItem(), host, primary(state, host.record.identity.id.value in recent),
                    status(state), stream = { listener?.onStreamRequested(host) },
                    apps = { listener?.onAppsRequested(host) }, menu = { listener?.onHostMenuRequested(host) },
                )
            }
        }
    }
}

@Composable
private fun HostTile(
    modifier: Modifier, host: HostRuntimeSnapshot, action: Int, status: Int,
    stream: () -> Unit, apps: () -> Unit, menu: () -> Unit,
) {
    val state = host.connectionState
    val online = state.reachability == Reachability.ONLINE
    val colors = MiuixTheme.colorScheme
    val address = state.activeEndpoint?.address?.takeIf { online }
    Card(
        modifier = modifier.fillMaxWidth(), cornerRadius = 22.dp, onClick = stream,
        onLongPress = menu, pressFeedbackType = PressFeedbackType.Sink,
        insideMargin = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Monitor(online, Modifier.width(74.dp))
            Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(host.record.identity.displayName, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Crossfade(status, label = "host status") { label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dot = when (label) {
                            R.string.pcview_menu_header_online -> Color(0xFF23B873)
                            R.string.pcview_menu_header_offline -> Color(0xFF9799A0)
                            else -> Color(0xFFE5A028)
                        }
                        Box(Modifier.size(7.dp).background(dot, CircleShape))
                        Text(stringResource(label).trim(), modifier = Modifier.padding(start = 6.dp),
                            fontSize = 13.sp, color = colors.onSurfaceVariantActions)
                    }
                }
                Text(address ?: stringResource(R.string.host_no_route), fontSize = 13.sp,
                    color = colors.onSurfaceVariantActions, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = menu, modifier = Modifier.size(44.dp)) {
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.More, defaultSize = 24.dp),
                    stringResource(R.string.host_options))
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = stream, modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(), minWidth = 0.dp, minHeight = 44.dp,
                insideMargin = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
                val glyph = when {
                    !online -> MiuixIcons.Symbol.Refresh
                    state.pairingStatus != HostConnectionState.PairingStatus.PAIRED -> MiuixIcons.Symbol.Key
                    else -> MiuixIcons.Symbol.Play
                }
                Icon(rememberSymbolPainter(glyph, defaultSize = 17.dp), null, tint = colors.onPrimary)
                Text(stringResource(action).trim(), color = colors.onPrimary, fontSize = 15.sp,
                    modifier = Modifier.padding(start = 6.dp), fontWeight = FontWeight.Medium)
            }
            Button(onClick = apps, modifier = Modifier.weight(1f), minWidth = 0.dp, minHeight = 44.dp,
                insideMargin = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.GridView, defaultSize = 17.dp), null)
                Text(stringResource(R.string.host_action_apps).trim(), fontSize = 15.sp,
                    modifier = Modifier.padding(start = 6.dp), fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** Draw the bezel, brushed metal foot and wallpaper in a 96 × 76 viewport. */
@Composable
private fun Monitor(online: Boolean, modifier: Modifier) {
    Canvas(modifier.aspectRatio(96f / 76f)) {
        scale(size.width / 96f, size.height / 76f, pivot = Offset.Zero) {
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF656E80), Color(0xFFCCD3DB)), 58f, 73f),
                Offset(40f, 58f), Size(16f, 15f), CornerRadius(2f))
            drawRoundRect(Color(0xFFACB5C2), Offset(27f, 71f), Size(42f, 4f), CornerRadius(2f))
            drawRoundRect(Color(0xFF303542), size = Size(96f, 62f), cornerRadius = CornerRadius(6f))
            val screen = Path().apply { addRoundRect(RoundRect(Rect(3f, 3f, 93f, 59f), CornerRadius(3.5f))) }
            clipPath(screen) {
                drawRect(Brush.linearGradient(listOf(Color(0xFF92EBFF), Color(0xFF3977FF), Color(0xFF4630C8)),
                    Offset.Zero, Offset(84f, 59f)))
                val wave = Path().apply {
                    moveTo(0f, 54f)
                    cubicTo(32f, 54f, 36f, 5f, 96f, 13f)
                    lineTo(96f, 60f); lineTo(0f, 60f); close()
                }
                drawPath(wave, Brush.linearGradient(listOf(Color(0xFFBCFBFF), Color(0xFF3670FD), Color(0xFF372AA9)),
                    Offset(36f, 22f), Offset(68f, 56f)))
                val ridge = Path().apply {
                    moveTo(0f, 27f)
                    cubicTo(31f, 63f, 54f, 8f, 96f, 39f)
                    lineTo(96f, 61f); lineTo(0f, 61f); close()
                }
                drawPath(ridge, Brush.verticalGradient(listOf(Color(0xFF96E4FF), Color(0xFF2868FF),
                    Color(0xFF223FCB)), 24f, 61f))
                if (!online) drawRect(Color(0xCD959FAF))
            }
        }
    }
}
