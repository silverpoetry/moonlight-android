package com.limelight.ui.compose.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.limelight.BaseActivity
import com.limelight.settings.android.AndroidAppPresentationSettingsLoader
import com.limelight.settings.android.InterfaceStyleStore
import com.limelight.settings.app.AppPresentationSettingKeys
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColors

private val miuixDark: Boolean
    @Composable get() = MiuixTheme.colorScheme.background.luminance() < .5f

// HyperOS applies miuix_preference_navigation_item_selected_color over the whole row.
internal val miuixRailSelectionOverlay: Color
    @Composable get() = if (miuixDark) Color(0x1FFFFFFF) else Color(0x14000000)

// miuix_navigator_bottom_tab and miuix_navigator_bottom_tab_unchecked.
internal val miuixSelectedTab: Color
    @Composable get() = if (miuixDark) Color(0xF2FFFFFF) else Color.Black

internal val miuixUnselectedTab: Color
    @Composable get() = if (miuixDark) Color(0x80FFFFFF) else Color(0x66000000)

internal val miuixHostActionContent: Color
    @Composable get() = with(MiuixTheme.colorScheme) {
        lerp(primary, onSurface, if (miuixDark) .56f else .32f)
    }

private val MoonlightLightColors = lightColorScheme(
    primary = Color(0xFF5C5FDE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2E0FF),
    onPrimaryContainer = Color(0xFF15164F),
    secondary = Color(0xFF5E5D72),
    secondaryContainer = Color(0xFFE4E1F3),
    onSecondaryContainer = Color(0xFF1B1A2C),
    background = Color(0xFFFCF8FF),
    onBackground = Color(0xFF1C1B20),
    surface = Color(0xFFFCF8FF),
    onSurface = Color(0xFF1C1B20),
    surfaceVariant = Color(0xFFE6E1EC),
    onSurfaceVariant = Color(0xFF48454E),
    outline = Color(0xFF79747E),
    outlineVariant = Color(0xFFCAC4D0),
)

private val MoonlightDarkColors = darkColorScheme(
    primary = Color(0xFFC2C1FF),
    onPrimary = Color(0xFF292A8A),
    primaryContainer = Color(0xFF4143A5),
    onPrimaryContainer = Color(0xFFE2E0FF),
    secondary = Color(0xFFC7C4DC),
    secondaryContainer = Color(0xFF464559),
    onSecondaryContainer = Color(0xFFE4E1F3),
    background = Color(0xFF131318),
    onBackground = Color(0xFFE5E1E9),
    surface = Color(0xFF131318),
    onSurface = Color(0xFFE5E1E9),
    surfaceVariant = Color(0xFF49454F),
    onSurfaceVariant = Color(0xFFCAC4D0),
    outline = Color(0xFF938F99),
    outlineVariant = Color(0xFF49454F),
)

private val MoonlightTypography
    @Composable get() = MaterialTheme.typography.copy(
        displaySmall = TextStyle(
            fontSize = 36.sp,
            lineHeight = 44.sp,
            fontWeight = FontWeight.Normal,
        ),
        headlineLarge = TextStyle(
            fontSize = 32.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Normal,
        ),
        titleLarge = TextStyle(
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        titleMedium = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        bodyLarge = TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Normal,
        ),
        bodyMedium = TextStyle(
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Normal,
        ),
    )

internal val LocalInterfaceStore = staticCompositionLocalOf<InterfaceStyleStore?> { null }

internal val useMiuix: Boolean
    @Composable get() = LocalInterfaceStore.current?.current?.miuix == true

// GlassDefaults.Style is always the light preset, even when the app is forced dark.
internal val miuixGlassStyle: GlassStyle
    @Composable get() = GlassDefaults.style(isDark = miuixDark)

/** Keep Material colors available for shared value editors and streaming overlays. */
@Composable
fun MoonlightTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = remember(context, darkTheme, dynamicColor) {
        when {
            dynamicColor -> {
                if (darkTheme) {
                    dynamicDarkColorScheme(context)
                } else {
                    dynamicLightColorScheme(context)
                }
            }
            darkTheme -> MoonlightDarkColors
            else -> MoonlightLightColors
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MoonlightTypography,
        content = content,
    )
}

/** Applies the existing app appearance preference to Compose screens. */
@Composable
fun MoonlightThemeFromSettings(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val themeMode = remember(context) {
        AndroidAppPresentationSettingsLoader.load(context).themeMode
    }
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        AppPresentationSettingKeys.THEME_MODE_LIGHT -> false
        AppPresentationSettingKeys.THEME_MODE_DARK -> true
        else -> systemDarkTheme
    }
    val store = remember(context) { InterfaceStyleStore(context) }
    store.Observe()
    val controller = remember(darkTheme) {
        ThemeController(
            colorSchemeMode = if (darkTheme) ColorSchemeMode.Dark else ColorSchemeMode.Light,
            lightColors = miuixLightColors(surface = Color(0xFFF3F3F3)),
            isDark = darkTheme,
        )
    }
    val system = LocalDensity.current
    val percent = store.current.scalePercent
    // Scale text and controls as one unit. Never replace the system's accessibility font scale.
    val density = remember(system, percent) {
        if (percent == 100) system else Density(system.density * (percent / 100f), system.fontScale)
    }
    CompositionLocalProvider(LocalInterfaceStore provides store, LocalDensity provides density) {
        MiuixTheme(controller = controller) {
            val colors = MiuixTheme.colorScheme
            MoonlightTheme(darkTheme = darkTheme, dynamicColor = !store.current.miuix) {
                val palette = if (store.current.miuix) {
                    MaterialTheme.colorScheme.copy(
                        primary = colors.primary,
                        onPrimary = colors.onPrimary,
                        primaryContainer = colors.primary.copy(alpha = 0.13f),
                        onPrimaryContainer = colors.primary,
                        background = colors.surface,
                        surface = colors.surface,
                        surfaceContainer = colors.surfaceContainer,
                        surfaceContainerHigh = colors.surfaceContainer,
                        surfaceContainerHighest = colors.surfaceContainerHighest,
                        secondaryContainer = colors.surfaceContainer,
                        onSecondaryContainer = colors.onSurfaceSecondary,
                        surfaceVariant = colors.surface,
                        onBackground = colors.onBackground,
                        onSurface = colors.onSurface,
                        onSurfaceVariant = colors.onSurfaceVariantSummary,
                        outlineVariant = colors.onSurface.copy(alpha = 0.08f),
                    )
                } else MaterialTheme.colorScheme
                MaterialTheme(colorScheme = palette) {
                    CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides palette.onSurface,
                        content = content,
                    )
                }
            }
        }
    }
}

/** Place overlay menus outside the recorded page so glass never samples its own pixels. */
@Composable
internal fun MoonlightPageRoot(content: @Composable () -> Unit) {
    MiuixScaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        val overlays = (LocalActivity.current as? BaseActivity)?.pageOverlays
        if (overlays == null) content()
        else overlays.Host(useMiuix && LocalInterfaceStore.current?.current?.blur == true, content)
    }
}
