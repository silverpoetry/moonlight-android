package com.limelight.stream.launch.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.compose.components.MiDialogButtons
import com.limelight.ui.compose.components.MoonlightDialogSurface
import com.limelight.ui.compose.theme.useMiuix
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class RecoveryScreen(val detail: String = "", val canRetry: Boolean = false, val paused: Boolean = false)

@Composable
internal fun RecoveryPanel(host: String, screen: RecoveryScreen, retry: () -> Unit, exit: () -> Unit) {
    val mi = useMiuix
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        MoonlightDialogSurface(maxWidth = 390.dp) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!screen.paused) {
                    if (mi) InfiniteProgressIndicator() else CircularProgressIndicator(Modifier.size(28.dp))
                }
                Text(
                    if (screen.paused) stringResource(R.string.recovery_paused) else stringResource(R.string.recovery_title, host),
                    style = if (mi) MiuixTheme.textStyles.title3 else MaterialTheme.typography.titleLarge,
                    color = colors.onSurface, textAlign = TextAlign.Center,
                )
                Text(screen.detail, style = if (mi) MiuixTheme.textStyles.body2 else MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
                val cancel = stringResource(R.string.recovery_exit)
                val confirm = stringResource(R.string.recovery_retry_now)
                if (mi) {
                    MiDialogButtons(onCancel = exit, onConfirm = retry, confirmText = confirm,
                        enabled = screen.canRetry, cancelText = cancel)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TextButton(onClick = exit) { Text(cancel) }
                        TextButton(onClick = retry, enabled = screen.canRetry) { Text(confirm) }
                    }
                }
            }
        }
    }
}
