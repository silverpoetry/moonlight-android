package com.limelight.ui.compose.components

import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toDrawable
import com.limelight.R
import com.limelight.settings.android.InterfaceStyleStore
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Keep the Activity-owned dialog lifecycle and use a bottom sheet on compact displays. */
internal fun ComponentDialog.showWithMoonlightStyle() {
    val style = InterfaceStyleStore(context).current
    val compact = context.resources.configuration.screenWidthDp < 720
    window?.apply {
        if (style.miuix && compact) {
            setGravity(Gravity.BOTTOM)
            setWindowAnimations(R.style.MoonlightActionMenuAnimation)
        }
        setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        setDimAmount(if (style.miuix) 0.30f else 0.45f)
    }
    show()
    window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}

@Composable
internal fun MiDialogButtons(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmText: String = stringResource(R.string.settings_ok),
    enabled: Boolean = true,
    canCancel: Boolean = true,
    cancelText: String = stringResource(R.string.settings_cancel),
    destructive: Boolean = false,
) {
    val inset = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassDialogButton(onClick = onCancel, enabled = canCancel, modifier = Modifier.weight(1f), insideMargin = inset) {
            Text(cancelText, style = MiuixTheme.textStyles.button, textAlign = TextAlign.Center)
        }
        GlassDialogButton(onClick = onConfirm, enabled = enabled, modifier = Modifier.weight(1f),
            insideMargin = inset, role = if (destructive) GlassDialogButtonRole.Destructive else GlassDialogButtonRole.Normal) {
            Text(confirmText, style = MiuixTheme.textStyles.button, textAlign = TextAlign.Center,
                color = if (enabled && !destructive) MiuixTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified)
        }
    }
}
