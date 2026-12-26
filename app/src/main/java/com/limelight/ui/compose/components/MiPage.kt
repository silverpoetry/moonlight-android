package com.limelight.ui.compose.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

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
                progressiveBlur = layer != null,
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
                padding + PaddingValues(start = gutter, end = gutter, top = 8.dp, bottom = bottom + 16.dp),
            )
        }
    }
}
