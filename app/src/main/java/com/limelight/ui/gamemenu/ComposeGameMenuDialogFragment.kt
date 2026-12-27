package com.limelight.ui.gamemenu

import android.app.Dialog
import android.content.DialogInterface
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets as PlatformInsets
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.limelight.R
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.compose.theme.useMiuix
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.LocalDisplayCutoutFixEnabled

/** Every stream menu is measured against the activity, never the preceding dialog. */
abstract class GameMenuWindowFragment : DialogFragment() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.BottomDialog)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        ComponentDialog(requireContext(), theme)

    final override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        bindContent(this)
    }

    protected abstract fun bindContent(view: ComposeView)

    override fun onStart() {
        super.onStart()
        val window = dialog?.window ?: return
        // Let WindowManager move the entire sheet above the keyboard, without legacy panning.
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        window.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat
                .BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        updateBounds(resources.configuration)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateBounds(newConfig)
    }

    private fun updateBounds(config: Configuration) {
        val window = dialog?.window ?: return
        val bounds = requireActivity().windowManager.currentWindowMetrics.bounds
        val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        val density = resources.displayMetrics.density
        fun pixels(dp: Int) = (dp * density).roundToInt()
        window.attributes = window.attributes.apply {
            setFitInsetsTypes(PlatformInsets.Type.ime() or PlatformInsets.Type.displayCutout())
            setFitInsetsSides(PlatformInsets.Side.all())
            dimAmount = 0.3f
            gravity = if (landscape) Gravity.END else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            width = if (landscape) {
                val side = (bounds.width() / 2).coerceIn(pixels(280), pixels(320))
                minOf(bounds.width(), side)
            } else {
                minOf(bounds.width(), pixels(480))
            }
            height = if (landscape) {
                WindowManager.LayoutParams.MATCH_PARENT
            } else {
                minOf(bounds.height() * 2 / 3, pixels(368))
            }
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
}

@Composable
internal fun GameMenuTheme(content: @Composable () -> Unit) {
    // The window already avoids cutouts. A bottom sheet must not inherit the full display's notch.
    CompositionLocalProvider(LocalDisplayCutoutFixEnabled provides false) {
        MoonlightThemeFromSettings { content() }
    }
}

abstract class ComposeGameMenuDialogFragment : GameMenuWindowFragment() {
    final override fun bindContent(view: ComposeView) {
        view.setContent {
            GameMenuTheme {
                if (useMiuix) {
                    Scaffold(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    ) { DialogContent() }
                } else DialogContent()
            }
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        (activity as? GameMenuHostProvider)
            ?.gameMenuHost
            ?.cancelPendingStreamBackExit()
        super.onDismiss(dialog)
    }

    fun show(fragmentManager: FragmentManager) {
        show(fragmentManager, javaClass.name)
    }

    @Composable
    protected abstract fun DialogContent()
}
