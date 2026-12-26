package com.limelight

import android.os.Bundle
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.limelight.ui.compose.components.MiGlyph
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.MoonlightActionRow
import com.limelight.ui.compose.components.MoonlightGroup
import com.limelight.ui.compose.components.MoonlightScreen
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.compose.theme.useMiuix
import com.limelight.utils.HelpLauncher
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Displays product identity and durable project resources. */
class AboutActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot { MoonlightAboutPage(::finish) }
            }
        }
    }

    internal companion object {
        const val PROJECT_URL =
            "https://github.com/silverpoetry/moonlight-android"
        const val DOCUMENTATION_URL =
            "https://github.com/moonlight-stream/moonlight-docs/wiki/Setup-Guide"
        const val LICENSE_URL = "$PROJECT_URL/blob/master/LICENSE.txt"
    }
}

@Composable
internal fun MoonlightAboutPage(onBack: (() -> Unit)? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val onProject = { HelpLauncher.launchUrl(context, AboutActivity.PROJECT_URL) }
    val onDocumentation = { HelpLauncher.launchUrl(context, AboutActivity.DOCUMENTATION_URL) }
    val onLicense = { HelpLauncher.launchUrl(context, AboutActivity.LICENSE_URL) }
    if (useMiuix) {
        val list = rememberLazyListState()
        MiPage(stringResource(R.string.nav_about), list.canScrollBackward, onBack) { modifier, padding ->
            LazyColumn(state = list, modifier = modifier, contentPadding = padding, overscrollEffect = null,
                horizontalAlignment = Alignment.CenterHorizontally) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        ProductIcon()
                        Spacer(Modifier.height(14.dp))
                        MiText(stringResource(R.string.app_label), style = MiuixTheme.textStyles.title2,
                            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                        MiText(stringResource(R.string.about_version_format, BuildConfig.VERSION_NAME),
                            style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 5.dp))
                    }
                }
                item {
                    Card(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
                        ArrowPreference(title = stringResource(R.string.about_project),
                            startAction = { MiGlyph(R.drawable.ic_github, Modifier.padding(end = 4.dp)) }, onClick = onProject)
                        ArrowPreference(title = stringResource(R.string.about_documentation),
                            startAction = { MiGlyph(R.drawable.ic_app_about, Modifier.padding(end = 4.dp)) }, onClick = onDocumentation)
                        ArrowPreference(title = stringResource(R.string.about_license),
                            startAction = { MiGlyph(R.drawable.ic_lock_screen, Modifier.padding(end = 4.dp)) }, onClick = onLicense)
                    }
                }
            }
        }
        return
    }
    MoonlightScreen(
        title = stringResource(R.string.category_about_settings),
        onBack = onBack,
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top,
        ) {
            AboutIdentity()
            MoonlightGroup(modifier = Modifier.fillMaxWidth()) {
                MoonlightActionRow(
                    title = stringResource(R.string.about_project),
                    iconRes = R.drawable.ic_github,
                    onClick = onProject,
                )
                MoonlightActionRow(
                    title = stringResource(R.string.about_documentation),
                    iconRes = R.drawable.ic_app_about,
                    onClick = onDocumentation,
                )
                MoonlightActionRow(
                    title = stringResource(R.string.about_license),
                    iconRes = R.drawable.ic_lock_screen,
                    onClick = onLicense,
                    showDivider = false,
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ProductIcon() {
    AndroidView(
        factory = { viewContext ->
            ImageView(viewContext).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageDrawable(
                    viewContext.applicationInfo.loadIcon(
                        viewContext.packageManager,
                    ),
                )
                importantForAccessibility =
                    android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        },
        modifier = Modifier.size(88.dp),
    )
}

@Composable
private fun AboutIdentity() {
    ProductIcon()
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.app_label),
        style = MaterialTheme.typography.headlineLarge,
    )
    Text(
        text = stringResource(R.string.about_tagline),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        text = stringResource(
            R.string.about_version_format,
            BuildConfig.VERSION_NAME,
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(28.dp))
}
