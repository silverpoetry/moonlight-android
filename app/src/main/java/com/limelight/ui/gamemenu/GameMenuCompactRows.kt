package com.limelight.ui.gamemenu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.limelight.ui.compose.components.MiGlyph
import com.limelight.ui.compose.components.MoonlightStepSlider
import com.limelight.ui.compose.components.MoonlightSwitch
import com.limelight.ui.compose.components.performToggleHapticFeedback
import com.limelight.ui.compose.theme.useMiuix
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card as MiCard
import top.yukonga.miuix.kmp.basic.RadioButton as MiRadio
import top.yukonga.miuix.kmp.basic.Slider as MiSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun menuTextStyle(detail: Boolean) = when {
    useMiuix -> MiuixTheme.textStyles.main
    detail -> MaterialTheme.typography.bodySmall
    else -> MaterialTheme.typography.bodyMedium
}.copy(
    fontSize = if (detail) 12.sp else 14.sp,
    lineHeight = if (detail) 16.sp else 20.sp,
)

@Composable
internal fun MenuText(
    text: String,
    modifier: Modifier = Modifier,
    detail: Boolean = false,
    color: Color = Color.Unspecified,
    textAlign: TextAlign = TextAlign.Start,
) {
    val tint = when {
        color != Color.Unspecified -> color
        useMiuix -> if (detail) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface
        else -> if (detail) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    }
    val style = menuTextStyle(detail)
    if (useMiuix) MiText(text, modifier, tint, style = style, textAlign = textAlign)
    else Text(text, modifier, tint, style = style, textAlign = textAlign)
}

@Composable
internal fun GameMenuSectionLabel(text: String) {
    MenuText(text, Modifier.padding(horizontal = MenuLayout.inset, vertical = 5.dp), detail = true)
}

@Composable
private fun RowScope.RowLabel(title: String, summary: String?) {
    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
        MenuText(title)
        if (!summary.isNullOrBlank()) MenuText(summary, detail = true)
    }
}

@Composable
internal fun GameMenuSelectableRow(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = MenuLayout.target)
            .selectable(selected, role = Role.RadioButton) {
                if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            }.padding(horizontal = MenuLayout.inset),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!useMiuix) RadioButton(selected, onClick = null)
        RowLabel(title, summary)
        if (useMiuix) MiRadio(selected, onClick = null, modifier = Modifier.clearAndSetSemantics {})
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
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = MenuLayout.target)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = MenuLayout.inset),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (useMiuix) MiGlyph(iconRes, size = MenuLayout.icon)
        else Icon(painterResource(iconRes), null, Modifier.size(MenuLayout.icon), MaterialTheme.colorScheme.primary)
        RowLabel(title, summary)
        trailing?.invoke(this)
    }
}

@Composable
internal fun GameMenuListCard(content: @Composable ColumnScope.() -> Unit) {
    if (useMiuix) {
        MiCard(Modifier.fillMaxWidth(), cornerRadius = MenuLayout.corner, content = content)
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(MenuLayout.corner),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            content = content,
        )
    }
}

internal class SliderColumns(val label: Dp, val value: Dp)

/** All sliders in one card share text columns and switch to the stacked layout together. */
@Composable
internal fun GameMenuControlGroup(
    title: String,
    vararg labelIds: Int,
    largestValue: String = "300",
    content: @Composable SliderColumns.() -> Unit,
) {
    val style = menuTextStyle(false)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun width(text: String): Dp = with(density) {
        measurer.measure(text, style, softWrap = false).size.width.toDp() + 2.dp
    }
    var labelWidth = 48.dp
    for (id in labelIds) labelWidth = maxOf(labelWidth, width(stringResource(id)))
    val columns = SliderColumns(labelWidth, maxOf(34.dp, width(largestValue)))
    Column {
        GameMenuSectionLabel(title)
        GameMenuListCard {
            Column(Modifier.padding(horizontal = MenuLayout.inset, vertical = 2.dp)) { columns.content() }
        }
    }
}

@Composable
internal fun SliderColumns.GameMenuSliderRow(
    label: String,
    value: Int,
    minimum: Int,
    maximum: Int,
    suffix: String = "",
    onValueChange: (Int) -> Unit,
) {
    val labelWidth = this.label
    val valueWidth = this.value
    val range = minimum.toFloat()..maximum.toFloat()
    val readout = "$value$suffix"
    val slider: @Composable (Modifier) -> Unit = { modifier ->
        val target = modifier.heightIn(min = MenuLayout.target).semantics { contentDescription = label }
        if (useMiuix) {
            MiSlider(
                value = value.toFloat(), valueRange = range, steps = (maximum - minimum - 1).coerceAtLeast(0),
                modifier = target, height = 18.dp, hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(minimum, maximum)
                    if (next != value) onValueChange(next)
                },
            )
        } else {
            MoonlightStepSlider(
                value = value.toFloat(), valueRange = range, modifier = target,
                onValueChange = { it.roundToInt().coerceIn(minimum, maximum).toFloat() },
                onEffectiveValueChanged = { onValueChange(it.roundToInt()) },
            )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val inline = maxWidth >= labelWidth + valueWidth + gap * 2 + 128.dp
        Column {
            Row(
                Modifier.fillMaxWidth().then(if (inline) Modifier else Modifier.padding(top = 6.dp)),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MenuText(label, if (inline) Modifier.width(labelWidth) else Modifier.weight(1f))
                if (inline) slider(Modifier.weight(1f))
                MenuText(readout, if (inline) Modifier.width(valueWidth) else Modifier, textAlign = TextAlign.End)
            }
            if (!inline) slider(Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun GameMenuSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = MenuLayout.target)
            .toggleable(checked, role = Role.Switch) {
                haptics.performToggleHapticFeedback(it)
                onCheckedChange(it)
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuText(label, Modifier.weight(1f))
        // Let the switch handle direct drags. Expose one accessible action on the whole row.
        MoonlightSwitch(checked, onCheckedChange, Modifier.clearAndSetSemantics {})
    }
}
