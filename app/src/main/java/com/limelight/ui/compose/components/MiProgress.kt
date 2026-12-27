package com.limelight.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Small, neutral activity glyph for a field or a list that has no content yet. */
@Composable
internal fun MiLoadingIndicator(modifier: Modifier = Modifier) {
    CircularProgressIndicator(
        modifier = modifier,
        size = ProgressIndicatorDefaults.DefaultInfiniteProgressIndicatorSize,
        strokeWidth = ProgressIndicatorDefaults.DefaultInfiniteProgressIndicatorStrokeWidth,
        colors = ProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            backgroundColor = MiuixTheme.colorScheme.onSurface.copy(alpha = .08f),
        ),
    )
}

/** A launch has named phases but no measurable percentage. Keep the indicator
 * outside the changing message so phase updates don't restart the motion. */
@Composable
internal fun MiProgressPanel(
    title: String,
    detail: String,
    active: Boolean = true,
    actions: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center)
            if (detail.isNotBlank()) {
                Text(detail, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center)
            }
        }
        if (active) LinearProgressIndicator(height = 4.dp)
        actions()
    }
}
