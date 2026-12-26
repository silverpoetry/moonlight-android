package com.limelight.ui.compose.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.limelight.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The domain catalogs use drawable ids. Resolve them at the renderer boundary only. */
internal fun miSymbol(@DrawableRes id: Int): VariableSymbol = with(MiuixIcons.Symbol) {
    when (id) {
        R.drawable.ic_m3_display, R.drawable.ic_host_computer -> Computer
        R.drawable.ic_m3_mouse -> Mouse
        R.drawable.ic_m3_keyboard, R.drawable.ic_m3_keyboard_alt -> Keyboard
        R.drawable.ic_m3_touch -> XiaomiOneFingerLink
        R.drawable.ic_m3_touchpad -> PadDevice
        R.drawable.ic_m3_gamepad -> GameConsole
        R.drawable.ic_m3_fps -> Stopwatch
        R.drawable.ic_m3_volume_up -> VolumeUp
        R.drawable.ic_m3_volume_off -> VolumeOff
        R.drawable.ic_m3_vibration -> HapticIntensity
        R.drawable.ic_m3_mic -> Microphone
        R.drawable.ic_m3_cast -> ScreenCasting
        R.drawable.ic_m3_grid_view, R.drawable.ic_m3_apps -> GridView
        R.drawable.ic_m3_content_copy -> Copy
        R.drawable.ic_m3_content_paste -> Paste
        R.drawable.ic_m3_palette -> Theme
        R.drawable.ic_m3_backup -> ComputerBackupRestore
        R.drawable.ic_m3_brightness -> DisplayBrightness
        R.drawable.ic_m3_security -> PrivacySecurity
        R.drawable.ic_m3_download -> Download
        R.drawable.ic_m3_speed -> ConnectionSpeed
        R.drawable.ic_m3_tune -> Tune
        R.drawable.ic_m3_power, R.drawable.ic_m3_logout -> Power
        R.drawable.ic_m3_key -> Key
        R.drawable.ic_m3_restart -> Refresh
        R.drawable.ic_m3_link_off -> NoNetwork1
        R.drawable.ic_m3_folder -> Folder
        R.drawable.ic_m3_notifications_off -> NotificationMuted
        R.drawable.ic_m3_language -> Translate
        R.drawable.ic_m3_settings -> Settings
        R.drawable.ic_m3_visibility -> Show
        R.drawable.ic_m3_visibility_off -> Hide
        R.drawable.ic_m3_bedtime -> Sleep
        R.drawable.ic_m3_edit -> Edit
        R.drawable.ic_m3_check -> Ok
        R.drawable.ic_m3_delete -> Delete
        R.drawable.ic_m3_add -> Add
        R.drawable.ic_m3_play_arrow -> Play
        R.drawable.ic_m3_rotate -> RotateLeft
        R.drawable.ic_m3_hdr -> Hd
        R.drawable.ic_m3_movie -> Movie
        R.drawable.ic_m3_zoom_out_map -> FullScreen
        R.drawable.ic_m3_terminal -> SmallWindow
        R.drawable.ic_m3_task_manager -> RecentTasks
        R.drawable.ic_clipboard_send -> Send
        R.drawable.ic_github -> Link
        R.drawable.ic_app_about -> Book
        R.drawable.ic_lock_screen -> Document
        else -> Info
    }
}

@Composable
internal fun MiGlyph(@DrawableRes id: Int, modifier: Modifier = Modifier,
                     size: Dp = 22.dp, tint: Color = MiuixTheme.colorScheme.onSurface,
                     description: String? = null) {
    Icon(rememberSymbolPainter(miSymbol(id), defaultSize = size), description, modifier.size(size), tint)
}
