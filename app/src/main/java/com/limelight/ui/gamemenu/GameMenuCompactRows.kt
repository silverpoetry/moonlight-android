package com.limelight.ui.gamemenu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.limelight.ui.compose.components.MiGlyph
import com.limelight.ui.compose.components.MiSwitchRow
import com.limelight.ui.compose.components.MoonlightStepSlider
import com.limelight.ui.compose.components.MoonlightSwitch
import com.limelight.ui.compose.theme.useMiuix
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiCard
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SliderPreference

/** Shared compact information hierarchy for in-stream secondary pages. */
@Composable
internal fun GameMenuSectionLabel(text: String) {
    if (useMiuix) {
        SmallTitle(text, insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp))
        return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
internal fun GameMenuSelectableRow(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    if (useMiuix) {
        RadioButtonPreference(title, selected, onClick, summary = summary.takeIf { it.isNotBlank() },
            radioButtonLocation = RadioButtonLocation.End, insideMargin = PanelInsets)
        return
    }
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable {
                if (!selected) {
                    haptics.performHapticFeedback(
                        HapticFeedbackType.SegmentTick,
                    )
                }
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = Modifier.size(40.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun GameMenuActionRow(
    title: String,
    iconRes: Int,
    onClick: () -> Unit,
    summary: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    if (useMiuix) {
        BasicComponent(title = title, summary = summary, onClick = onClick, insideMargin = PanelInsets,
            startAction = { MiGlyph(iconRes, modifier = Modifier.padding(end = 4.dp)) }, endActions = trailing)
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            summary?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke(this)
    }
}

private val PanelInsets = PaddingValues(horizontal = 14.dp, vertical = 10.dp)

@Composable
internal fun GameMenuListCard(content: @Composable ColumnScope.() -> Unit) {
    if (useMiuix) {
        MiCard(Modifier.fillMaxWidth(), content = content)
    } else {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            content = content)
    }
}

/** Shared compact card hierarchy for live controls in the stream side panel. */
@Composable
internal fun GameMenuControlGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        GameMenuSectionLabel(title)
        GameMenuListCard {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                content = content,
            )
        }
    }
}

/** One compact live slider row with a single, aligned value label. */
@Composable
internal fun GameMenuSliderRow(
    label: String,
    value: Int,
    minimum: Int,
    maximum: Int,
    suffix: String = "",
    onValueChange: (Int) -> Unit,
) {
    if (useMiuix) {
        SliderPreference(
            value = value.toFloat(), valueRange = minimum.toFloat()..maximum.toFloat(),
            steps = (maximum - minimum - 1).coerceAtLeast(0),
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            title = label, valueText = "$value$suffix", insideMargin = PaddingValues(vertical = 10.dp),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(minimum, maximum)
                if (next != value) onValueChange(next)
            },
        )
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$value$suffix",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoonlightStepSlider(
            value = value.toFloat(),
            onValueChange = {
                it.roundToInt().coerceIn(minimum, maximum).toFloat()
            },
            valueRange = minimum.toFloat()..maximum.toFloat(),
            modifier = Modifier.fillMaxWidth().height(34.dp),
            onEffectiveValueChanged = { onValueChange(it.roundToInt()) },
        )
    }
}

/** Compact switch row for settings that apply immediately to this stream. */
@Composable
internal fun GameMenuSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    if (useMiuix) {
        MiSwitchRow(title = label, checked = checked, onCheckedChange = onCheckedChange,
            insideMargin = PaddingValues(vertical = 10.dp))
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        MoonlightSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
