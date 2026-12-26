package com.limelight.preferences

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.compose.components.LocalBackdrop
import com.limelight.ui.compose.components.MiSwitchRow
import com.limelight.ui.compose.theme.LocalInterfaceStore
import com.limelight.ui.compose.theme.miuixGlassStyle
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults

@Composable
internal fun InterfaceOptions() {
    val store = LocalInterfaceStore.current ?: return
    val style = store.current
    val names = listOf("Miuix", "Material 3")
    val title = stringResource(R.string.interface_style)
    val choose: (Int) -> Unit = { store.update(style.copy(miuix = it == 0)) }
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
        }
    }
}
