package com.limelight.ui.compose.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.compose.theme.LocalInterfaceStore
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.NavigationBar as MiBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem as MiItem
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage

internal val LocalPageActive = compositionLocalOf { true }
internal val LocalBarInset = compositionLocalOf { 0.dp }
internal val LocalBackdrop = compositionLocalOf<LayerBackdrop?> { null }

@Composable
internal fun rememberPageBackdrop(enabled: Boolean): LayerBackdrop? =
    if (enabled && isRuntimeShaderSupported()) {
        rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    } else null

@Composable
internal fun HomeNavigation(
    hosts: @Composable () -> Unit,
    settings: @Composable () -> Unit,
    about: @Composable () -> Unit,
) {
    val style = checkNotNull(LocalInterfaceStore.current).current
    val icons = if (style.miuix) remember {
        listOf(MiuixIcons.Symbol.Computer, MiuixIcons.Symbol.Settings, MiuixIcons.Symbol.Info)
            .map { it.toImageVector() }
    } else listOf(R.drawable.ic_nav_hosts, R.drawable.ic_nav_settings, R.drawable.ic_nav_about)
        .map { ImageVector.vectorResource(it) }
    val titles = listOf(R.string.nav_hosts, R.string.settings_title, R.string.nav_about)
        .map { stringResource(it).trim() }
    val items = remember(icons, titles) {
        titles.mapIndexed { i, label -> GlassNavigationItem(icon = icons[i], label = label) }
    }
    val pager = rememberPagerState(pageCount = { items.size })
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val navigate: (Int) -> Unit = { index ->
        if (index != pager.targetPage) {
            focus.clearFocus()
            scope.launch {
                if (style.miuix) pager.springAnimateToPage(index)
                else pager.animateScrollToPage(index)
            }
        }
    }
    BackHandler(enabled = pager.targetPage != 0) { navigate(0) }
    LaunchedEffect(pager.targetPage) { focus.clearFocus() }
    val floating = style.miuix && style.floating
    val backdrop = rememberPageBackdrop(style.miuix && style.blur)
    val density = LocalDensity.current
    val bottomSafe = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
        .union(WindowInsets.captionBar).only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
        .union(WindowInsets(bottom = 24.dp))
    var measured by remember(density, floating) { mutableIntStateOf(0) }
    val inset = if (measured > 0) with(density) { measured.toDp() }
        else if (floating) GlassNavigationBarDefaults.Height + bottomSafe.asPaddingValues().calculateBottomPadding()
        else 80.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(pager) {
        withFrameNanos { }
        ready = true
    }
    val fling = PagerDefaults.flingBehavior(pager, snapAnimationSpec = PagerNavigationSpringSpec)
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBackdrop provides backdrop, LocalBarInset provides inset) {
            HorizontalPager(
                state = pager,
                beyondViewportPageCount = if (ready) 1 else 0,
                userScrollEnabled = false,
                pageNestedScrollConnection = PagerGestureNestedScrollConnection,
                overscrollEffect = null,
                flingBehavior = fling,
                modifier = Modifier.fillMaxSize().testTag("home.pager")
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                    .pagerGestureOverride(pager, fling),
            ) { page ->
                CompositionLocalProvider(LocalPageActive provides (page == pager.currentPage)) {
                    when (page) {
                        0 -> hosts()
                        1 -> settings()
                        2 -> about()
                    }
                }
            }
        }
        // Blend scrolling rows into the bottom safe area. The glass capsule samples the
        // original pager, so this band never re-blurs the capsule or its labels.
        if (floating) {
            val surface = MiuixTheme.colorScheme.surface
            val fade = remember(surface) {
                Brush.verticalGradient(0f to Color.Transparent, .45f to surface.copy(alpha = .24f),
                    .76f to surface.copy(alpha = .70f), 1f to surface)
            }
            val band = if (backdrop != null) Modifier.progressiveTextureBlur(
                backdrop = backdrop, shape = RectangleShape, gradient = ProgressiveBlur.Bottom, blurRadius = 24f,
            ) else Modifier
            Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(inset + 8.dp)
                .then(band).drawBehind { drawRect(fade) })
        }
        val selection = pager.targetPage
        AnimatedContent(
            targetState = when {
                floating -> 0
                style.miuix -> 1
                else -> 2
            },
            modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { measured = it.height },
            contentAlignment = Alignment.BottomCenter,
            transitionSpec = {
                (fadeIn(GlassMotion.navShowHide()) togetherWith fadeOut(GlassMotion.barCollapse())).using(null)
            },
            label = "navigation style",
        ) { mode ->
            when (mode) {
                0 -> GlassNavigationBar(
                    items = items, selectedIndex = selection, onSelect = navigate, backdrop = backdrop,
                    defaultWindowInsetsPadding = false,
                    modifier = Modifier.testTag("home.glass").windowInsetsPadding(bottomSafe).padding(horizontal = 16.dp)
                        .widthIn(max = 84.dp * items.size).fillMaxWidth(),
                )
                1 -> MiBar(modifier = Modifier.testTag("home.fixed")) {
                    items.indices.forEach { index ->
                        MiItem(selected = selection == index, onClick = { navigate(index) },
                            icon = icons[index], label = titles[index])
                    }
                }
                else -> NavigationBar(modifier = Modifier.testTag("home.material")) {
                    items.indices.forEach { index ->
                        NavigationBarItem(
                            selected = selection == index, onClick = { navigate(index) },
                            icon = { Icon(icons[index], contentDescription = null) },
                            label = { Text(titles[index]) },
                        )
                    }
                }
            }
        }
    }
}
