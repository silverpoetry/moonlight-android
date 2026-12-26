package com.limelight.ui.compose.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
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

/** Every scrolling pane owns its header. The bottom bar samples the pager separately. */
@Composable
internal fun MiPage(
    title: String,
    scrolled: Boolean,
    onBack: (() -> Unit)? = null,
    fixedTitle: Boolean = false,
    gutter: Dp = 12.dp,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier, PaddingValues) -> Unit,
) {
    val scroll = MiuixScrollBehavior()
    val onStretch: (Float) -> Unit = remember(scroll) { { scroll.state.overscrollOffset = it } }
    val bottom = LocalBarInset.current
    // Buttons and menus sample the list. The header itself fades it using the surface band.
    val blur = LocalInterfaceStore.current?.current?.blur == true
    val compact = fixedTitle || windowSizeDp().height < 480.dp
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
        contentWindowInsets = WindowInsets.safeDrawing.only(sides),
        popupHost = {},
        topBar = {
            GlassTopAppBar(
                title = title.trim(),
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
                actions = actions,
            )
        },
    ) { padding ->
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
