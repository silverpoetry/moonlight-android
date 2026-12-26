package com.limelight.preferences

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.settings.android.InterfaceStyle
import com.limelight.ui.compose.components.LocalBackdrop
import com.limelight.ui.compose.components.MiSwitchRow
import com.limelight.ui.compose.theme.LocalInterfaceStore
import com.limelight.ui.compose.theme.miuixGlassStyle
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.preference.SliderPreference

@Composable
internal fun InterfaceOptions() {
    val store = LocalInterfaceStore.current ?: return
    val style = store.current
    val names = listOf("Miuix", "Material 3")
    val title = stringResource(R.string.interface_style)
    val choose: (Int) -> Unit = { store.update(style.copy(miuix = it == 0)) }
    // Applying a new density mid-drag would move the slider underneath the finger.
    var scale by remember(style.scalePercent) { mutableFloatStateOf(style.scalePercent.toFloat()) }
    val scaleTitle = stringResource(R.string.interface_scale)
    val scaleSummary = stringResource(R.string.interface_scale_summary)
    val scaleText = stringResource(R.string.interface_scale_value, scale.roundToInt())
    val range = InterfaceStyle.MIN_SCALE.toFloat()..InterfaceStyle.MAX_SCALE.toFloat()
    val steps = InterfaceStyle.MAX_SCALE - InterfaceStyle.MIN_SCALE - 1
    val applyScale = { store.update(store.current.copy(scalePercent = scale.roundToInt())) }
    if (style.miuix) {
        Card(Modifier.fillMaxWidth()) {
            GlassDropdownPreference(
                title = title, items = names, selectedIndex = 0, onSelectedIndexChange = choose,
                backdrop = LocalBackdrop.current, modifier = Modifier.testTag("interface.style"),
                visuals = GlassPopupDefaults.visuals(style = miuixGlassStyle),
            )
            MiSwitchRow(
                title = stringResource(R.string.floating_navigation),
                modifier = Modifier.testTag("interface.floating"),
                checked = style.floating, onCheckedChange = { store.update(style.copy(floating = it)) },
            )
            MiSwitchRow(
                title = stringResource(R.string.navigation_blur),
                summary = stringResource(R.string.navigation_blur_summary),
                modifier = Modifier.testTag("interface.blur"),
                checked = style.blur, onCheckedChange = { store.update(style.copy(blur = it)) },
            )
            SliderPreference(
                title = scaleTitle, summary = scaleSummary, modifier = Modifier.testTag("interface.scale"),
                value = scale, valueRange = range, steps = steps, valueText = scaleText,
                showKeyPoints = true, keyPoints = listOf(range.start, 100f, range.endInclusive),
                hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                onValueChange = { scale = it }, onValueChangeFinished = applyScale,
            )
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("interface.style")) {
                names.forEachIndexed { index, name ->
                    SegmentedButton(
                        selected = index == 1, onClick = { choose(index) },
                        shape = SegmentedButtonDefaults.itemShape(index, names.size),
                    ) { Text(name) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(scaleTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(scaleText, style = MaterialTheme.typography.bodyMedium)
            }
            Text(scaleSummary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val slider = remember(style.scalePercent) { SliderState(scale, steps, range) }
            Slider(state = slider, modifier = Modifier.testTag("interface.scale"),
                onValueChange = { slider.value = it; scale = slider.value }, onValueChangeFinished = applyScale)
        }
    }
}
