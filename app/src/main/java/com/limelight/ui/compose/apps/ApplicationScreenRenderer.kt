package com.limelight.ui.compose.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.limelight.AppView
import com.limelight.R
import com.limelight.grid.AppGridAdapter
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.MiSearch
import com.limelight.ui.compose.components.MoonlightScreen
import com.limelight.ui.compose.components.windowSizeDp
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.compose.theme.useMiuix
import top.yukonga.miuix.kmp.basic.Button as MiButton
import top.yukonga.miuix.kmp.basic.Card as MiCard
import top.yukonga.miuix.kmp.basic.Icon as MiIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.NoNetwork1
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/** Adaptive app browser backed by the existing app-list and artwork pipeline. */
class ApplicationScreenRenderer(
    private val context: Context,
    private var listener: Listener?,
) {
    interface Listener {
        fun onRefreshRequested()
        fun onBackRequested()
        fun onAppRequested(app: AppView.AppObject)
        fun onAppMenuRequested(app: AppView.AppObject, artwork: Bitmap?)
    }

    private data class State(
        val title: String,
        val apps: List<AppView.AppObject>,
        val adapter: AppGridAdapter?,
        val loading: Boolean,
        val revision: Int,
        val offline: Boolean = false,
    )

    private var state: State by mutableStateOf(
        State("", emptyList(), null, true, 0),
    )
    private var composeView: ComposeView? = null

    fun createRootView(): View {
        composeView?.let { return it }
        return ComposeView(context).also { view ->
            composeView = view
            view.setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
            )
            view.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot { ApplicationScreen(state) }
                }
            }
        }
    }

    fun updateTitle(title: CharSequence?) {
        state = state.copy(title = title?.toString().orEmpty())
    }

    fun updateApps(adapter: AppGridAdapter?, apps: List<AppView.AppObject>) {
        state = state.copy(
            adapter = adapter,
            apps = apps.toList(),
            loading = false,
            revision = state.revision + 1,
        )
    }

    fun showLoading() {
        state = state.copy(loading = true)
    }

    fun setOffline(offline: Boolean) {
        state = state.copy(offline = offline)
    }

    fun destroy() {
        listener = null
        composeView?.disposeComposition()
        composeView = null
    }

    @Composable
    private fun ApplicationScreen(state: State) {
        if (useMiuix) {
            MiApplications(state)
            return
        }
        val grid = rememberLazyGridState()
        val content: @Composable (Modifier, PaddingValues) -> Unit = { modifier, padding ->
            when {
                state.offline -> Column(
                    modifier = modifier.padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.error_pc_offline))
                    TextButton(onClick = { listener?.onRefreshRequested() }) {
                        Text(stringResource(R.string.host_check_again))
                    }
                }
                state.loading -> Box(
                    modifier = modifier.padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.apps.isEmpty() -> Box(
                    modifier = modifier.padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.applist_refresh_msg),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(156.dp), state = grid,
                    modifier = modifier, contentPadding = padding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = state.apps,
                        key = { it.app.appId },
                    ) { app ->
                        Box(Modifier.animateItem()) { ApplicationCard(app, state.adapter) }
                    }
                }
            }
        }
        MoonlightScreen(
            title = state.title,
            onBack = { listener?.onBackRequested() },
            actions = {
                IconButton(onClick = { listener?.onRefreshRequested() }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_m3_restart),
                        contentDescription = stringResource(R.string.applist_refresh_msg),
                    )
                }
            },
        ) { padding ->
            content(Modifier.fillMaxSize().padding(padding), PaddingValues(16.dp))
        }
    }

    @Composable
    private fun ApplicationCard(
        app: AppView.AppObject,
        adapter: AppGridAdapter?,
    ) {
        var artworkView: ImageView? by remember(app.app.appId) { mutableStateOf(null) }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (app.isHidden) 0.5f else 1f)
                .clickable { listener?.onAppRequested(app) },
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                    contentAlignment = Alignment.Center,
                ) {
                    Artwork(app, adapter, compact = false) { artworkView = it }
                    if (app.isRunning) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_m3_play_arrow),
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = stringResource(R.string.applist_menu_status_running),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.app.appName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (app.isRunning || app.isHidden) {
                            Text(
                                text = stringResource(
                                    if (app.isRunning) {
                                        R.string.applist_menu_status_running
                                    } else {
                                        R.string.applist_menu_hide_app
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            val artwork = (artworkView?.drawable as? BitmapDrawable)?.bitmap
                            listener?.onAppMenuRequested(app, artwork)
                        },
                    ) {
                        Text("⋮", style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        }
    }

    @Composable
    private fun Artwork(app: AppView.AppObject, adapter: AppGridAdapter?, compact: Boolean, onView: (ImageView) -> Unit) {
        AndroidView(
            factory = { viewContext ->
                FrameLayout(viewContext).apply {
                    val image = ImageView(viewContext).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setImageResource(R.drawable.no_app_image)
                    }
                    val fallback = TextView(viewContext).apply {
                        gravity = Gravity.CENTER
                        text = app.app.appName
                        if (compact) alpha = 0f
                    }
                    addView(
                        image,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                        ),
                    )
                    addView(
                        fallback,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                        ),
                    )
                }
            },
            update = { frame ->
                val image = frame.getChildAt(0) as ImageView
                val fallback = frame.getChildAt(1) as TextView
                onView(image)
                adapter?.populateArtwork(image, fallback, app)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }

    @Composable
    private fun MiApplications(state: State) {
        val grid = rememberLazyGridState()
        var query by rememberSaveable { mutableStateOf("") }
        val search = state.apps.size > 6 || query.isNotEmpty()
        val matches = state.apps.filter { it.app.appName.contains(query.trim(), ignoreCase = true) }
        val columns = if (windowSizeDp().width >= 720.dp) GridCells.Adaptive(318.dp) else GridCells.Fixed(1)
        val showGrid = !state.offline && !state.loading && state.apps.isNotEmpty()
        MiPage(state.title, grid.takeIf { showGrid }, { listener?.onBackRequested() }, actions = {
            GlassIconButton(onClick = { listener?.onRefreshRequested() }) {
                MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.Refresh, defaultSize = 24.dp),
                    stringResource(R.string.applist_refresh_msg))
            }
        }) { modifier, padding ->
            when {
                !showGrid -> {
                    Column(modifier.padding(padding), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                        if (state.loading && !state.offline) InfiniteProgressIndicator()
                        else {
                            if (state.offline) MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.NoNetwork1, defaultSize = 46.dp),
                                null, tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
                            MiText(stringResource(if (state.offline) R.string.error_pc_offline else R.string.app_empty),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            MiButton(onClick = { listener?.onRefreshRequested() }) {
                                MiText(stringResource(R.string.host_check_again))
                            }
                        }
                    }
                }
                else -> LazyVerticalGrid(
                    columns = columns, state = grid, modifier = modifier.imePadding(), contentPadding = padding,
                    overscrollEffect = null, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (search) item(span = { GridItemSpan(maxLineSpan) }) {
                        MiSearch(query, stringResource(R.string.apps_search)) { query = it }
                    }
                    if (matches.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            MiText(stringResource(R.string.apps_no_match), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    items(matches, key = { it.app.appId }) { app ->
                        // AppView updates flags in place. Pass snapshots so stable item keys still recompose.
                        MiApplication(app, app.app.appName, state.adapter, app.isRunning, app.isHidden, Modifier.animateItem())
                    }
                }
            }
        }
    }

    @Composable
    private fun MiApplication(
        app: AppView.AppObject, name: String, adapter: AppGridAdapter?, running: Boolean, hidden: Boolean, modifier: Modifier,
    ) {
        var artwork by remember(app.app.appId) { mutableStateOf<ImageView?>(null) }
        val menu = {
            listener?.onAppMenuRequested(app, (artwork?.drawable as? BitmapDrawable)?.bitmap)
            Unit
        }
        val colors = MiuixTheme.colorScheme
        MiCard(modifier.fillMaxWidth().testTag("app." + app.app.appId),
            onClick = { listener?.onAppRequested(app) }, onLongPress = menu,
            pressFeedbackType = PressFeedbackType.Sink) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(colors.surfaceContainerHigh)
                    .alpha(if (hidden) .45f else 1f)) {
                    Artwork(app, adapter, compact = true) { artwork = it }
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MiText(name, style = MiuixTheme.textStyles.headline1, fontWeight = FontWeight.Medium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (running || hidden) {
                        MiText(stringResource(if (running) R.string.applist_menu_status_running else R.string.app_hidden_label),
                            style = MiuixTheme.textStyles.body2, color = if (running) colors.primary else colors.onSurfaceVariantSummary)
                    }
                }
                if (running) MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.Play, defaultSize = 20.dp),
                    null, tint = colors.primary)
                MiIconButton(onClick = menu, modifier = Modifier.size(44.dp)) {
                    MiIcon(rememberSymbolPainter(MiuixIcons.Symbol.More, defaultSize = 24.dp), stringResource(R.string.host_options))
                }
            }
        }
    }
}
