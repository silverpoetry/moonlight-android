package com.limelight.ui.gamemenu

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.binding.input.virtual_controller.keyboard.VirtualControlEditMode
import com.limelight.settings.virtualcontrols.VirtualControlSettings
import com.limelight.settings.virtualcontrols.VirtualControlSettingsUpdate
import com.limelight.ui.compose.theme.useMiuix
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference

/** Live editor for virtual gamepad and virtual-key presentation. */
class GameMenuVirtualViewFragment : ComposeGameMenuDialogFragment() {
    private val host: GameMenuHost
        get() = (requireActivity() as GameMenuHostProvider).gameMenuHost

    @Composable
    override fun DialogContent() {
        var settings by remember { mutableStateOf(host.state.virtualControlSettings) }
        var gamepadMode by remember { mutableStateOf(host.state.virtualGamepadEditMode) }
        var keyMode by remember { mutableStateOf(host.state.virtualKeysEditMode) }
        var gamepadHaptics by remember {
            mutableStateOf(host.state.controllerSettings.isOnscreenRumbleEnabled)
        }

        fun update(update: VirtualControlSettingsUpdate<*>) {
            settings = update.applyTo(settings)
            host.applyVirtualControlSettingsUpdate(update)
        }

        GameMenuComposePage(
            title = stringResource(R.string.game_menu_virtual_controls_title),
            onBack = ::dismiss,
            action = {
                MenuHeaderAction(stringResource(R.string.game_menu_refresh_layout)) { host.updateVirtualView() }
            },
        ) {
            GameMenuList {
                item {
                    GameMenuControlGroup(
                        stringResource(R.string.game_menu_virtual_gamepad),
                        R.string.game_menu_control_opacity, R.string.game_menu_control_scale, largestValue = "180%",
                    ) {
                        ModeSelector(
                            selected = gamepadMode,
                            onSelected = {
                                gamepadMode = it
                                host.setVirtualGamepadEditMode(it)
                            },
                        )
                        LayoutSelector(
                            names = resources.getStringArray(R.array.gamepad_layout_names),
                            values = resources.getStringArray(R.array.gamepad_layout_values),
                            selected = settings.gamepadLayoutId,
                            onSelected = {
                                update(VirtualControlSettingsUpdate.gamepadLayoutId(it))
                            },
                        )
                        GameMenuSwitchRow(stringResource(R.string.game_menu_button_haptics), gamepadHaptics) {
                            gamepadHaptics = it
                            host.setOnscreenControllerRumbleEnabled(it)
                        }
                        GameMenuSliderRow(stringResource(R.string.game_menu_control_opacity), settings.controlOpacityPercent, 0, 100, "%") {
                            update(VirtualControlSettingsUpdate.controlOpacityPercent(it))
                        }
                        GameMenuSliderRow(stringResource(R.string.game_menu_control_scale), settings.gamepadScalePercent, 20, 180, "%") {
                            update(VirtualControlSettingsUpdate.gamepadScalePercent(it))
                        }
                    }
                }
                item {
                    GameMenuControlGroup(
                        stringResource(R.string.game_menu_virtual_keys),
                        R.string.game_menu_keyboard_opacity, R.string.game_menu_keyboard_height, largestValue = "400 dp",
                    ) {
                        ModeSelector(
                            selected = keyMode,
                            onSelected = {
                                keyMode = it
                                host.setVirtualKeysEditMode(it)
                            },
                        )
                        LayoutSelector(
                            names = resources.getStringArray(R.array.keyboard_layout_names),
                            values = resources.getStringArray(R.array.keyboard_layout_values),
                            selected = settings.keyboardLayoutId,
                            onSelected = {
                                update(VirtualControlSettingsUpdate.keyboardLayoutId(it))
                            },
                        )
                        GameMenuSwitchRow(stringResource(R.string.game_menu_button_haptics), settings.isKeyboardHapticsEnabled) {
                            update(VirtualControlSettingsUpdate.keyboardHapticsEnabled(it))
                        }
                        GameMenuSliderRow(stringResource(R.string.game_menu_keyboard_opacity), settings.keyboardOpacityPercent, 0, 100, "%") {
                            update(VirtualControlSettingsUpdate.keyboardOpacityPercent(it))
                        }
                        GameMenuSliderRow(stringResource(R.string.game_menu_keyboard_height), settings.keyboardHeightDp, 100, 400, " dp") {
                            update(VirtualControlSettingsUpdate.keyboardHeightDp(it))
                        }
                    }
                }
                item {
                    GameMenuControlGroup(stringResource(R.string.game_menu_button_color)) {
                        ColorSelector(settings) {
                            update(VirtualControlSettingsUpdate.normalColor(it))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ModeSelector(
        selected: VirtualControlEditMode,
        onSelected: (VirtualControlEditMode) -> Unit,
    ) {
        val options = listOf(
            stringResource(R.string.game_menu_edit_mode_default) to VirtualControlEditMode.ACTIVE,
            stringResource(R.string.game_menu_edit_mode_layout) to VirtualControlEditMode.MOVE_BUTTONS,
        )
        GameMenuTabs(options.map { it.first }, options.indexOfFirst { it.second == selected }) {
            onSelected(options[it].second)
        }
    }

    @Composable
    private fun LayoutSelector(
        names: Array<String>,
        values: Array<String>,
        selected: String,
        onSelected: (String) -> Unit,
    ) {
        val haptics = LocalHapticFeedback.current
        if (useMiuix && values.isNotEmpty()) {
            GlassDropdownPreference(
                title = stringResource(R.string.game_menu_layout_scheme),
                items = values.mapIndexed { i, value -> names.getOrElse(i) { value } },
                selectedIndex = values.indexOf(selected).coerceAtLeast(0),
                onSelectedIndexChange = { if (selected != values[it]) onSelected(values[it]) },
                insideMargin = PaddingValues(vertical = 4.dp), backdrop = null,
            )
            return
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.game_menu_layout_scheme), style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                values.forEachIndexed { index, value ->
                    FilterChip(
                        selected = selected == value,
                        onClick = {
                            if (selected != value) {
                                haptics.performHapticFeedback(
                                    HapticFeedbackType.SegmentTick,
                                )
                                onSelected(value)
                            }
                        },
                        label = {
                            Text(
                                names.getOrElse(index) { value },
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
                }
            }
        }
    }

    @Composable
    private fun ColorSelector(
        settings: VirtualControlSettings,
        onSelected: (Int) -> Unit,
    ) {
        val options = listOf(
            stringResource(R.string.game_menu_color_black) to 0xF0000000.toInt(),
            stringResource(R.string.game_menu_color_white) to 0xF0FFFFFF.toInt(),
            stringResource(R.string.game_menu_color_gray) to 0xFF888888.toInt(),
        )
        GameMenuTabs(options.map { it.first }, options.indexOfFirst { it.second == settings.normalColor }) {
            onSelected(options[it].second)
        }
    }
}
