package com.limelight.ui.gamemenu

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.ui.compose.theme.useMiuix
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Use the same roles to lay out and render the overlay. Keep native controls on their own theme. */
internal enum class MenuType {
    PanelTitle, PanelCaption, PanelInfo, PanelLink,
    PageTitle, Section, Action, Tile, Control, Summary,
}

@Composable
internal fun menuTextStyle(type: MenuType): TextStyle {
    val style = if (useMiuix) {
        val fonts = MiuixTheme.textStyles
        when (type) {
            MenuType.PanelTitle -> fonts.headline2
            MenuType.PanelCaption -> fonts.footnote2
            MenuType.PanelInfo -> fonts.footnote1.copy(fontSize = 12.sp)
            MenuType.PanelLink -> fonts.body2
            MenuType.PageTitle -> fonts.title4
            MenuType.Section -> fonts.subtitle
            MenuType.Action -> fonts.headline2
            MenuType.Tile, MenuType.Control -> fonts.body2
            MenuType.Summary -> fonts.footnote1
        }
    } else {
        val fonts = MaterialTheme.typography
        when (type) {
            MenuType.PanelTitle -> fonts.titleMedium
            MenuType.PanelCaption -> fonts.labelSmall
            MenuType.PanelInfo -> fonts.bodySmall
            MenuType.PanelLink -> fonts.bodyMedium
            MenuType.PageTitle -> fonts.titleMedium.copy(fontSize = 18.sp)
            MenuType.Section, MenuType.Tile -> fonts.labelLarge
            MenuType.Action -> fonts.titleMedium
            MenuType.Control -> fonts.bodyMedium
            MenuType.Summary -> fonts.bodySmall.copy(fontSize = 13.sp)
        }
    }
    val weight = when (type) {
        MenuType.PanelTitle -> if (useMiuix) FontWeight.Medium else style.fontWeight
        MenuType.PanelCaption, MenuType.PageTitle, MenuType.Action, MenuType.Tile -> FontWeight.Medium
        else -> style.fontWeight
    }
    val leading = when (type) {
        MenuType.PageTitle -> 7
        MenuType.PanelTitle, MenuType.PanelLink, MenuType.Action, MenuType.Control, MenuType.Section -> 6
        MenuType.PanelCaption, MenuType.Tile, MenuType.Summary -> 5
        MenuType.PanelInfo -> 4
    }
    return style.copy(fontWeight = weight, lineHeight = (style.fontSize.value + leading).sp)
}

@Composable
internal fun MenuText(
    text: String,
    modifier: Modifier = Modifier,
    type: MenuType = MenuType.Action,
    color: Color = Color.Unspecified,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) {
    val secondary = type == MenuType.Summary || type == MenuType.Section || type == MenuType.PanelInfo
    val tint = when {
        color != Color.Unspecified -> color
        useMiuix -> if (secondary) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface
        else -> if (secondary) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    }
    val semantics = when (type) {
        MenuType.PanelTitle, MenuType.PageTitle, MenuType.Section -> modifier.semantics { heading() }
        else -> modifier
    }
    val style = menuTextStyle(type)
    if (useMiuix) {
        MiText(text, semantics, tint, style = style, textAlign = textAlign,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    } else {
        Text(text, semantics, tint, style = style, textAlign = textAlign,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun GameMenuSectionLabel(text: String, modifier: Modifier = Modifier) {
    MenuText(text, modifier.padding(horizontal = MenuLayout.inset, vertical = 6.dp), MenuType.Section)
}

@Composable
internal fun GameMenuHint(text: String) {
    MenuText(text, Modifier.padding(horizontal = MenuLayout.inset, vertical = 6.dp), MenuType.Summary)
}
