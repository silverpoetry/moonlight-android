package com.limelight.ui.compose.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.limelight.R
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiSearch(query: String, hint: String, onChange: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val reset = { focus.clearFocus(); onChange("") }
    val expanded = LocalPageActive.current && (focused || query.isNotEmpty())
    SearchBar(
        expanded = expanded,
        onExpandedChange = { if (!it) reset() },
        insideMargin = DpSize.Zero,
        inputField = {
            InputField(
                query = query, onQueryChange = onChange, onSearch = { keyboard?.hide() },
                expanded = expanded, onExpandedChange = { if (!it) reset() },
                label = hint, interactionSource = interaction,
                color = MiuixTheme.colorScheme.run {
                    if (surface.luminance() < .5f) surfaceContainerHigh else secondary
                },
                leadingIcon = {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Search, defaultSize = 20.dp),
                        null, Modifier.padding(start = 16.dp, end = 8.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) SearchClearButton(
                        onClick = { onChange("") }, modifier = Modifier.padding(horizontal = 12.dp),
                        contentDescription = stringResource(R.string.settings_search_clear),
                    )
                },
            )
        },
        outsideEndAction = {
            IconButton(onClick = reset, modifier = Modifier.padding(start = 6.dp)) {
                Text(stringResource(R.string.settings_cancel), modifier = Modifier.padding(horizontal = 6.dp),
                    color = MiuixTheme.colorScheme.primary, style = MiuixTheme.textStyles.body1)
            }
        },
    ) {}
}
