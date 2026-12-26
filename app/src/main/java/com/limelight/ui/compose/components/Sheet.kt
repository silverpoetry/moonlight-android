package com.limelight.ui.compose.components

import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toDrawable
import com.limelight.R
import com.limelight.settings.android.InterfaceStyleStore
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults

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
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onCancel, enabled = canCancel, modifier = Modifier.weight(1f), minWidth = 0.dp) {
            Text(stringResource(R.string.settings_cancel), color = MaterialTheme.colorScheme.onSurface)
        }
        Button(onClick = onConfirm, enabled = enabled, modifier = Modifier.weight(1f), minWidth = 0.dp,
            colors = ButtonDefaults.buttonColorsPrimary()) {
            Text(confirmText, color = MaterialTheme.colorScheme.onPrimary)
        }
    }
}
