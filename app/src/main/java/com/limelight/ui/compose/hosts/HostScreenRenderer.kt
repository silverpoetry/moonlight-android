package com.limelight.ui.compose.hosts

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.limelight.MoonlightAboutPage
import com.limelight.R
import com.limelight.computers.model.HostEndpoint
import com.limelight.computers.model.HostRuntimeSnapshot
import com.limelight.nvstream.http.NvHTTP
import com.limelight.preferences.SettingsCoordinator
import com.limelight.ui.compose.components.HomeNavigation
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.MoonlightScreen
import com.limelight.ui.compose.components.windowSizeDp
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.compose.theme.useMiuix
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button as MiButton
import top.yukonga.miuix.kmp.basic.Icon as MiIcon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ScreenMirroring
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Host browser. Host discovery and operations stay in PcView. */
class HostScreenRenderer(
    private val context: Context,
    private val settings: SettingsCoordinator,
    private var listener: Listener?,
) {
    interface Listener {
        fun onRefreshRequested()
        fun onAddComputerRequested()
        fun onStreamRequested(host: HostRuntimeSnapshot)
        fun onAppsRequested(host: HostRuntimeSnapshot)
        fun onHostMenuRequested(host: HostRuntimeSnapshot)
    }

    private var state by mutableStateOf(HostListState(context.getString(R.string.app_label)))
    private var composeView: ComposeView? = null

    fun createRootView(): View {
        composeView?.let { return it }
        return ComposeView(context).also { view ->
            composeView = view
            view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            view.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot {
                        HomeNavigation(
                            hosts = { HostScreen(state, listener) },
                            settings = { remember(settings) { settings.renderer() }.EmbeddedSettings() },
                            about = { MoonlightAboutPage() },
                        )
                    }
                }
            }
        }
    }

    fun updateTitle(title: CharSequence) {
        state = state.copy(title = title.toString())
    }

    fun updateHosts(
        hosts: List<HostRuntimeSnapshot>,
        showEmptyState: Boolean,
        resumableHosts: Set<String>,
        initializationFailed: Boolean,
    ) {
        state = state.copy(
            hosts = hosts.toList(),
            showEmptyState = showEmptyState,
            resumableHosts = resumableHosts.toSet(),
            initializationFailed = initializationFailed,
        )
    }

    fun destroy() {
        listener = null
        composeView?.disposeComposition()
        composeView = null
    }

    companion object {
        @JvmStatic
        fun formatEndpoint(endpoint: HostEndpoint): String {
            val address = endpoint.address
            if (endpoint.port == NvHTTP.DEFAULT_HTTP_PORT) return address
            val host = if (':' in address) "[$address]" else address
            return "$host:${endpoint.port}"
        }
    }
}

internal data class HostListState(
    val title: String,
    val hosts: List<HostRuntimeSnapshot> = emptyList(),
    val showEmptyState: Boolean = false,
    val resumableHosts: Set<String> = emptySet(),
    val initializationFailed: Boolean = false,
)

@Composable
internal fun HostScreen(state: HostListState, listener: HostScreenRenderer.Listener?) {
    val list = rememberLazyGridState()
    val mi = useMiuix
    val showList = !state.initializationFailed && state.hosts.isNotEmpty()
    val window = windowSizeDp()
    val tall = mi && window.height >= 540.dp
    val roomy = tall && window.width >= 600.dp
    val singleColumn = window.width < 720.dp || (window.width < window.height && window.width < 960.dp)
    val gutter = when {
        roomy && state.hosts.size == 1 -> maxOf(24.dp, (window.width - 640.dp) / 2)
        window.width >= 600.dp -> 24.dp
        else -> 12.dp
    }
    val gap = if (roomy) 20.dp else 16.dp
    val columns = when {
        !tall -> GridCells.Adaptive(300.dp)
        singleColumn || state.hosts.size == 1 -> GridCells.Fixed(1)
        window.width < 1280.dp || state.hosts.size == 2 -> GridCells.Fixed(2)
        else -> GridCells.Adaptive(380.dp)
    }
    // Share free space with the title only if all rows fit above the bottom bar.
    val rows = if (tall) {
        val maxOffset = with(LocalDensity.current) {
            (window.height * .12f).roundToPx()
        }
        remember(gap, maxOffset) {
            Arrangement.spacedBy(gap, Alignment.Vertical { size, space ->
                ((space - size) / 3).coerceIn(0, maxOffset)
            })
        }
    } else Arrangement.spacedBy(gap)
    val refresh = { listener?.onRefreshRequested(); Unit }
    val add = { listener?.onAddComputerRequested(); Unit }
    val content: @Composable (Modifier, PaddingValues) -> Unit = { modifier, padding ->
        if (!showList) {
            HostPlaceholder(modifier.padding(padding), state, refresh)
        } else {
            LazyVerticalGrid(
                columns = columns,
                modifier = modifier.testTag("hosts.list"),
                state = list,
                contentPadding = padding,
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = rows,
                overscrollEffect = if (mi) null else androidx.compose.foundation.rememberOverscrollEffect(),
            ) {
                items(state.hosts, key = { it.record.identity.id.value }) { host ->
                    HostCard(host, host.record.identity.id.value in state.resumableHosts, listener, roomy)
                }
            }
        }
    }
    if (mi) {
        val angle = remember { androidx.compose.animation.core.Animatable(0f) }
        val scope = rememberCoroutineScope()
        MiPage(state.title, list.takeIf { showList }, gutter = gutter, actions = {
            GlassIconButton(onClick = {
                refresh()
                scope.launch { angle.animateTo(angle.value + 360f, androidx.compose.animation.core.tween(490)) }
            }) {
                MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.Refresh, weight = SymbolWeights.Medium, defaultSize = 24.dp),
                    stringResource(R.string.host_refresh), Modifier.graphicsLayer { rotationZ = angle.value })
            }
            GlassIconButton(onClick = add) {
                MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.Add, weight = SymbolWeights.Medium, defaultSize = 24.dp),
                    stringResource(R.string.title_add_pc).trim())
            }
        }, content = content)
    } else {
        MoonlightScreen(
            title = state.title,
            actions = {
                IconButton(onClick = refresh) {
                    Icon(painterResource(R.drawable.ic_m3_restart), stringResource(R.string.host_refresh))
                }
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = add,
                    icon = { Icon(painterResource(R.drawable.ic_m3_add), null) },
                    text = { Text(stringResource(R.string.title_add_pc).trim()) },
                )
            },
        ) { padding ->
            content(Modifier.fillMaxSize().padding(padding), PaddingValues(20.dp))
        }
    }
}

@Composable
private fun HostPlaceholder(modifier: Modifier, state: HostListState, refresh: () -> Unit) {
    val mi = useMiuix
    Box(modifier, contentAlignment = Alignment.Center) {
        if (!state.initializationFailed && !state.showEmptyState) {
            if (mi) InfiniteProgressIndicator() else androidx.compose.material3.CircularProgressIndicator()
            return@Box
        }
        Column(
            Modifier.padding(24.dp).widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!state.initializationFailed) {
                if (mi) MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.ScreenMirroring, defaultSize = 64.dp),
                    null, tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
                else Icon(painterResource(R.drawable.ic_m3_computer), null, Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
            Text(
                stringResource(if (state.initializationFailed) R.string.host_initialization_failed else R.string.host_empty_state),
                style = if (mi) MiuixTheme.textStyles.body1 else MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            if (state.initializationFailed) {
                val retry = stringResource(R.string.host_retry)
                if (mi) MiButton(onClick = refresh) { MiText(retry) }
                else OutlinedButton(onClick = refresh) { Text(retry) }
            }
        }
    }
}
