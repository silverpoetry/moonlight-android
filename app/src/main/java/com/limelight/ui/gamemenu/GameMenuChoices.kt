package com.limelight.ui.gamemenu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.ui.compose.theme.useMiuix
import com.limelight.ui.gamemenu.bean.GameMenuQuickBean
import top.yukonga.miuix.kmp.basic.Card as MiCard
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Let the native tab strip scroll when labels no longer fit at the user's font scale. */
@Composable
internal fun GameMenuTabs(labels: List<String>, selected: Int, onSelected: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val change: (Int) -> Unit = {
        if (it != selected) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelected(it)
        }
    }
    val style = if (useMiuix) MiuixTheme.textStyles.body2 else MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val textWidth = labels.maxOf {
        measure.measure(it, style.copy(fontWeight = FontWeight.Bold), softWrap = false).size.width
    }
    val minWidth = with(density) { textWidth.toDp() } + 16.dp
    if (useMiuix) {
        TabRowWithContour(
            tabs = labels, selectedTabIndex = selected.coerceAtLeast(0), onTabSelected = change,
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            minWidth = minWidth,
            height = with(density) { maxOf(44.dp, 20.sp.toDp() + 16.dp) },
            itemSpacing = 4.dp,
        )
    } else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxOf(maxWidth, minWidth * labels.size)
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                SingleChoiceSegmentedButtonRow(Modifier.width(width)) {
                    labels.forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = selected == index, onClick = { change(index) },
                            shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                            icon = {}, contentPadding = PaddingValues(4.dp),
                        ) {
                            Text(label, style = style)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MenuTile(onClick: () -> Unit, content: @Composable () -> Unit) {
    val body: @Composable () -> Unit = {
        Box(
            Modifier.fillMaxWidth().heightIn(min = MenuLayout.target).padding(4.dp),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
    if (useMiuix) {
        MiCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp, showIndication = true, onClick = onClick) {
            body()
        }
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            content = body,
        )
    }
}

internal fun LazyGridScope.menuPresets(entries: List<GameMenuQuickBean>, select: (GameMenuQuickBean) -> Unit) {
    items(entries, key = { "${it.name}:${it.desc}" }) { entry ->
        MenuTile({ select(entry) }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp)) {
                MenuText(entry.name, type = MenuType.Tile)
                if (!entry.desc.isNullOrBlank() && entry.desc != entry.name) MenuText(entry.desc, type = MenuType.Summary)
            }
        }
    }
}
