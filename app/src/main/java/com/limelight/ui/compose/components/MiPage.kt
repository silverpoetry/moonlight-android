package com.limelight.ui.compose.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.compose.theme.LocalInterfaceStore
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun windowSizeDp(): DpSize = with(LocalDensity.current) {
    val size = LocalWindowInfo.current.containerSize
    DpSize(size.width.toDp(), size.height.toDp())
}

/** Every scrolling pane owns its header. The bottom bar samples the pager separately. */
@Composable
internal fun MiPage(
    title: String,
    scrolled: Boolean,
    onBack: (() -> Unit)? = null,
    fixedTitle: Boolean = false,
    gutter: Dp = 14.dp,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier, PaddingValues) -> Unit,
) {
    val scroll = MiuixScrollBehavior()
    val onStretch: (Float) -> Unit = remember(scroll) { { scroll.state.overscrollOffset = it } }
    val bottom = LocalBarInset.current
    // Header blur must sample the list below it, never the pager containing the header itself.
    val blur = LocalInterfaceStore.current?.current?.blur == true
    val compact = fixedTitle || windowSizeDp().height < 480.dp
    val layer = rememberPageBackdrop(blur && LocalPageActive.current)
    val surface = MiuixTheme.colorScheme.surface
    // Keep glyphs behind the title out of focus and out of the text contrast range.
    // The mask sits above the sampled texture, below the title and its touch targets.
    val mask = remember(surface) {
        Brush.verticalGradient(0f to surface, .48f to surface, .76f to surface.copy(alpha = .94f),
            .9f to surface.copy(alpha = .77f), 1f to Color.Transparent)
    }
    val sides = if (bottom > 0.dp) WindowInsetsSides.Horizontal
        else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(sides),
        popupHost = {},
        topBar = {
            GlassTopAppBar(
                title = title.trim(),
                isContentScrolled = scrolled,
                scrollBehavior = scroll,
                backdrop = layer,
                progressiveBlur = layer != null,
                expandable = !compact,
                contentModifier = Modifier.drawBehind {
                    val progress = if (compact) (if (scrolled) 1f else 0f) else scroll.state.collapsedFraction
                    if (progress > 0f) drawRect(mask, alpha = progress.coerceIn(0f, 1f))
                },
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
                actions = actions,
            )
        },
    ) { padding ->
        CompositionLocalProvider(LocalBackdrop provides layer) {
            content(
                Modifier.fillMaxSize()
                    .then(if (layer != null) Modifier.layerBackdrop(layer) else Modifier)
                    .overScrollVertical(onOffsetChanged = onStretch)
                    .nestedScroll(scroll.nestedScrollConnection),
                padding + PaddingValues(start = gutter, end = gutter, top = 8.dp, bottom = bottom + 16.dp),
            )
        }
    }
}
