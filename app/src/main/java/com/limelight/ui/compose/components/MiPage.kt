package com.limelight.ui.compose.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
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

/** Only the list draws into a detail page's glass layer. Home tabs share the pager layer. */
@Composable
internal fun MiPage(
    title: String,
    scrolled: Boolean,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier, PaddingValues) -> Unit,
) {
    val scroll = MiuixScrollBehavior()
    val onStretch: (Float) -> Unit = remember(scroll) { { scroll.state.overscrollOffset = it } }
    val bottom = LocalBarInset.current
    val parent = LocalBackdrop.current
    val layer = rememberPageBackdrop(parent == null && LocalInterfaceStore.current?.current?.blur == true)
    val surface = MiuixTheme.colorScheme.surface
    val band = remember(surface) {
        Brush.verticalGradient(
            0f to surface, .48f to surface.copy(alpha = .97f),
            .77f to surface.copy(alpha = .74f), 1f to surface.copy(alpha = 0f),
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
                bandBrush = band,
                bandOverhang = 22.dp,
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
        CompositionLocalProvider(LocalBackdrop provides (layer ?: parent)) {
            content(
                Modifier.fillMaxSize()
                    .then(if (layer != null) Modifier.layerBackdrop(layer) else Modifier)
                    .overScrollVertical(onOffsetChanged = onStretch)
                    .nestedScroll(scroll.nestedScrollConnection),
                padding + PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = bottom + 16.dp),
            )
        }
    }
}
