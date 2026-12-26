package com.limelight.ui.compose.components

import android.content.Context
import android.view.Window
import androidx.activity.ComponentDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** Lifecycle-bound action dialog used by host and app menus. */
class ActionMenuPresenter(private val context: Context) {
    data class Action(
        val label: CharSequence,
        val iconRes: Int,
        val command: Runnable?,
    )

    private var activeDialog: PageModal? = null

    fun show(
        title: CharSequence,
        status: CharSequence?,
        actions: List<Action>,
        onDismiss: Runnable? = null,
    ) {
        dismiss()
        val page = PageOverlays.forPage(context)
        if (page != null) {
            val modal = page.present { panel, backdrop ->
                GlassBottomSheet(
                    show = panel.visible, title = title.toString().trim(),
                    backdrop = backdrop, onDismissRequest = panel::dismiss, onDismissFinished = panel::finish,
                    sheetMaxWidth = 480.dp,
                ) { padding ->
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(padding)
                        .padding(bottom = 12.dp).testTag("menu.actions"),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        status?.let {
                            MiText(it.toString().trim(), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary, style = MiuixTheme.textStyles.body2)
                        }
                        val destructive = actions.filter { it.iconRes == R.drawable.ic_m3_delete || it.iconRes == R.drawable.ic_m3_logout }
                        Column(Modifier.weight(1f, fill = false).heightIn(max = 480.dp).scrollEndHaptic().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (group in listOf(actions - destructive.toSet(), destructive)) {
                                if (group.isEmpty()) continue
                                GlassCard(Modifier.fillMaxWidth()) {
                                    group.forEach { action ->
                                        val color = if (action in destructive) MiuixTheme.colorScheme.error
                                            else MiuixTheme.colorScheme.onBackground
                                        BasicComponent(
                                            title = action.label.toString().trim(),
                                            titleColor = BasicComponentDefaults.titleColor(color),
                                            startAction = if (action.iconRes == 0) null else {
                                                { MiGlyph(action.iconRes, modifier = Modifier.padding(end = 6.dp), tint = color) }
                                            },
                                            insideMargin = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                                            onClick = {
                                                if (panel.isShowing()) {
                                                    panel.dismiss()
                                                    action.command?.run()
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        GlassDialogButton(onClick = panel::dismiss, modifier = Modifier.fillMaxWidth()) {
                            MiText(context.getString(R.string.settings_cancel))
                        }
                    }
                }
            }
            track(modal, onDismiss)
            return
        }
        val dialog = ComponentDialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val content = ComposeView(context).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow,
            )
            setContent {
                MoonlightThemeFromSettings {
                    ActionMenu(
                        title = title,
                        status = status,
                        actions = actions,
                        onAction = { action ->
                            dialog.dismiss()
                            action.command?.run()
                        },
                        onDismiss = dialog::dismiss,
                    )
                }
            }
        }
        dialog.setContentView(content)
        track(PageModal(dialog), onDismiss)
        dialog.showWithMoonlightStyle()
    }

    private fun track(modal: PageModal, onDismiss: Runnable?) {
        activeDialog = modal
        modal.setOnDismissListener {
            if (activeDialog === modal) activeDialog = null
            onDismiss?.run()
        }
    }

    fun dismiss() {
        activeDialog?.dismiss()
        activeDialog = null
    }

    fun destroy() = dismiss()

    @Composable
    private fun ActionMenu(
        title: CharSequence,
        status: CharSequence?,
        actions: List<Action>,
        onAction: (Action) -> Unit,
        onDismiss: () -> Unit,
    ) {
        MoonlightDialogSurface(maxWidth = 480.dp) {
            Column(
                modifier = Modifier.padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title.toString(),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                status?.let {
                    Text(
                        text = it.toString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                }
                Column(
                    modifier = Modifier
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    actions.forEachIndexed { index, action ->
                        ListItem(
                            headlineContent = { Text(action.label.toString()) },
                            leadingContent = if (action.iconRes != 0) {
                                {
                                    Icon(
                                        painter = painterResource(action.iconRes),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            colors = ListItemDefaults.colors(
                                containerColor = ComposeColor.Transparent,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAction(action) }
                                .padding(horizontal = 8.dp),
                        )
                        if (index != actions.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 24.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Text(context.getString(R.string.settings_cancel))
                }
            }
        }
    }
}
