package com.limelight.ui.compose.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.limelight.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The domain catalogs use drawable ids. Resolve them at the renderer boundary only. */
internal fun miSymbol(@DrawableRes id: Int): VariableSymbol = with(MiuixIcons.Symbol) {
    when (id) {
        R.drawable.ic_m3_display -> Tv
        R.drawable.ic_host_computer -> ScreenMirroring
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
        R.drawable.ic_m3_backup -> BackupData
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
        R.drawable.ic_m3_remove_circle -> Remove1
        else -> Info
    }
}

@Composable
internal fun MiOverflowButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.More, weight = SymbolWeights.Demibold, defaultSize = 26.dp),
            contentDescription = description,
            tint = MiuixTheme.colorScheme.onSurfaceSecondary,
        )
    }
}

/** Top-level settings use category symbols. Keep the action glyphs in the detail pages. */
@Composable
internal fun MiCategoryIcon(@DrawableRes id: Int, shortcut: Boolean = false) {
    val symbol = with(MiuixIcons.Symbol) {
        when (id) {
            R.drawable.ic_m3_display -> if (shortcut) Tv else Video
            R.drawable.ic_m3_volume_up -> SoundVibration
            R.drawable.ic_m3_mouse -> if (shortcut) Mouse else KeyboardMouseSharing
            R.drawable.ic_m3_download -> File
            R.drawable.ic_m3_cast -> ScreenMirroring
            R.drawable.ic_m3_palette -> SystemPersonalization
            else -> miSymbol(id)
        }
    }
    // HyperOS uses fixed category colours in both themes. Only the settings index gets a tile.
    val tile = when (id) {
        R.drawable.ic_m3_display -> if (shortcut) Color(0xFF8F9FB6) else Color(0xFFFFAB1A)
        R.drawable.ic_m3_fps, R.drawable.ic_m3_download -> Color(0xFFFFAB1A)
        R.drawable.ic_m3_volume_up -> Color(0xFFFF505D)
        R.drawable.ic_m3_grid_view, R.drawable.ic_m3_palette, R.drawable.ic_m3_content_copy -> Color(0xFF7964FA)
        R.drawable.ic_m3_speed, R.drawable.ic_m3_gamepad, R.drawable.ic_m3_security -> Color(0xFF31C57B)
        R.drawable.ic_m3_mouse, R.drawable.ic_m3_cast, R.drawable.ic_m3_backup -> Color(0xFF3482FF)
        else -> Color(0xFF8F9FB6)
    }
    Box(
        Modifier.padding(end = 6.dp).size(28.dp).squircleSurface(color = tile, cornerRadius = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(symbol, weight = SymbolWeights.Medium),
            contentDescription = null, modifier = Modifier.size(20.dp), tint = Color.White,
        )
    }
}

@Composable
internal fun MiGlyph(@DrawableRes id: Int, modifier: Modifier = Modifier,
                     size: Dp = 24.dp, tint: Color = MiuixTheme.colorScheme.onSurface,
                     description: String? = null) {
    Icon(rememberSymbolPainter(miSymbol(id)), description, modifier.size(size), tint)
}
