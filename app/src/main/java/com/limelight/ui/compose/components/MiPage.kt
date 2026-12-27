package com.limelight.ui.compose.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.compose.theme.LocalInterfaceStore
import com.limelight.ui.compose.theme.miuixGlassStyle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.TopAppBarState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun windowSizeDp(): DpSize = with(LocalDensity.current) {
    val size = LocalWindowInfo.current.containerSize
    DpSize(size.width.toDp(), size.height.toDp())
}

/** Match the text inset of a preference inside the card below. */
@Composable
internal fun MiSectionTitle(text: String, modifier: Modifier = Modifier) {
    SmallTitle(text, modifier, insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 2.dp))
}

/**
 * Nested scroll drives the Miuix gesture, but a restored list, scrollToItem, focus
 * navigation and content remeasurement can all move the viewport without a gesture.
 * The viewport is authoritative once content has passed the start. At the start we
 * leave the full collapse range to Miuix, including its drag, snap and spring.
 */
@Composable
private fun rememberPageScrollBehavior(viewport: ScrollableState?, compact: Boolean) =
    key(viewport, compact) {
        // Pixel offsets belong to this particular measurement, never to saved state.
        // A zero range is safe until Miuix measures the actual large title.
        val bar = remember { TopAppBarState(0f, 0f, 0f) }
        val behavior = MiuixScrollBehavior(state = bar)
        if (viewport != null && !compact) {
            LaunchedEffect(viewport, bar) {
                var overlapped = false
                snapshotFlow {
                    // Track the invariant, not every pixel of a normal scroll.
                    when {
                        !viewport.canScrollBackward -> HeaderPosition.AtStart
                        bar.heightOffset == bar.heightOffsetLimit -> HeaderPosition.Collapsed
                        else -> HeaderPosition.NeedsCollapse
                    }
                }.collect { position ->
                    if (position == HeaderPosition.NeedsCollapse) {
                        bar.heightOffset = bar.heightOffsetLimit
                    } else if (position == HeaderPosition.AtStart && overlapped && !viewport.isScrollInProgress) {
                        // A direct jump to the beginning bypasses onPostScroll. A drag
                        // reaching the same position still owns its unconsumed distance.
                        bar.contentOffset = 0f
                        bar.heightOffset = 0f
                    }
                    overlapped = position != HeaderPosition.AtStart
                }
            }
        }
        behavior
    }

private enum class HeaderPosition { AtStart, Collapsed, NeedsCollapse }

private fun ScrollableState?.hasSavedOffset() = when (this) {
    is LazyListState -> firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0
    is LazyGridState -> firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0
    is ScrollState -> value != 0
    else -> false
}

/** Use one symbol weight and the library's glass touch target across the top bar. */
@Composable
internal fun MiPageAction(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    GlassIconButton(onClick = onClick) {
        Icon(
            painter = rememberSymbolPainter(miSymbol(icon), weight = SymbolWeights.Medium, defaultSize = 24.dp),
            contentDescription = stringResource(label).trim(),
        )
    }
}

/** Every scrolling pane owns its header. The bottom bar samples the pager separately. */
@Composable
internal fun MiPage(
    title: String,
    viewport: ScrollableState?,
    onBack: (() -> Unit)? = null,
    fixedTitle: Boolean = false,
    gutter: Dp = 12.dp,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier, PaddingValues) -> Unit,
) {
    val compact = fixedTitle || windowSizeDp().height < 480.dp
    val scroll = rememberPageScrollBehavior(viewport, compact)
    // On Activity recreation a provisional measure can precede the first window
    // insets. Measuring a restored list then can permanently clamp its saved offset.
    // Lay out the scaffold (including the real title and insets) before that list.
    val view = LocalView.current
    var awaitingLayout by remember(view, viewport) {
        mutableStateOf(!view.isLaidOut && viewport.hasSavedOffset())
    }
    val scrolled = viewport?.canScrollBackward == true
    val onStretch: (Float) -> Unit = remember(scroll) { { scroll.state.overscrollOffset = it } }
    val bottom = LocalBarInset.current
    // Buttons and menus sample the list. The header itself fades it using the surface band.
    val blur = LocalInterfaceStore.current?.current?.blur == true
    val layer = rememberPageBackdrop(blur && LocalPageActive.current)
    val surface = MiuixTheme.colorScheme.surface
    val headerBand = remember(surface) {
        Brush.verticalGradient(
            0f to surface.copy(alpha = .98f),
            .46f to surface.copy(alpha = .97f),
            .60f to surface.copy(alpha = .95f),
            .72f to surface.copy(alpha = .89f),
            .80f to surface.copy(alpha = .74f),
            .92f to surface.copy(alpha = .25f),
            1f to surface.copy(alpha = 0f),
        )
    }
    val sides = if (bottom > 0.dp) WindowInsetsSides.Horizontal
        else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    Scaffold(
        modifier = if (awaitingLayout) Modifier.onGloballyPositioned { awaitingLayout = false } else Modifier,
        contentWindowInsets = WindowInsets.safeDrawing.only(sides),
        popupHost = {},
        topBar = {
            // A replacement viewport needs a fresh title measurement even at the same size.
            key(scroll.state) {
                GlassTopAppBar(
                    title = title.trim(),
                    modifier = Modifier.testTag("mi.topBar"),
                    isContentScrolled = scrolled,
                    scrollBehavior = scroll,
                    backdrop = layer,
                    style = miuixGlassStyle,
                    progressiveBlur = false,
                    bandBrush = headerBand,
                    bandOverhang = 22.dp,
                    expandable = !compact,
                    navigationIcon = {
                        if (onBack != null) {
                            GlassIconButton(onClick = onBack) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronBackward, defaultSize = 28.dp),
                                    contentDescription = stringResource(R.string.nav_back),
                                )
                            }
                        }
                    },
                    actions = {
                        // Measure the spacing with the controls so the collapsed title can move aside.
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(TopAppBarDefaults.TitleControlSpacing),
                            verticalAlignment = Alignment.CenterVertically,
                            content = actions,
                        )
                    },
                )
            }
        },
    ) { padding ->
        if (awaitingLayout) return@Scaffold
        CompositionLocalProvider(LocalBackdrop provides layer) {
            content(
                Modifier.fillMaxSize()
                    .then(if (layer != null) Modifier.layerBackdrop(layer) else Modifier)
                    .overScrollVertical(onOffsetChanged = onStretch)
                    .nestedScroll(scroll.nestedScrollConnection)
                    .scrollEndHaptic(),
                padding + PaddingValues(start = gutter, end = gutter, top = 12.dp, bottom = bottom + 12.dp),
            )
        }
    }
}
