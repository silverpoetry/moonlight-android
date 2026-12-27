package com.limelight.ui.gamemenu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.shortcuts.GameMenuShortcut
import com.limelight.shortcuts.GameMenuShortcutIds
import com.limelight.ui.compose.components.MiDialogButtons
import com.limelight.ui.compose.components.MiGlyph
import com.limelight.ui.compose.theme.useMiuix
import com.limelight.ui.gamemenu.bean.GameMenuQuickBean
import com.limelight.utils.UiToast
import top.yukonga.miuix.kmp.glass.GlassDialog

/** Shortcut browser backed by the current stream session. */
class GameListQuickFragment : ComposeGameMenuDialogFragment() {
    fun interface ShortcutSelectedListener {
        fun onShortcutSelected(shortcut: GameMenuShortcut)
    }

    private val host: GameMenuHost
        get() = (requireActivity() as GameMenuHostProvider).gameMenuHost

    private var title: String? = null
    private var hideBuiltInShortcuts = false
    private var shortcutSelectedListener: ShortcutSelectedListener? = null
    private var shortcutsChangedListener: Runnable? = null

    fun setTitle(value: String) {
        title = value
    }

    fun setHideBuiltInShortcuts(hide: Boolean) {
        hideBuiltInShortcuts = hide
    }

    fun setOnShortcutSelectedListener(listener: ShortcutSelectedListener?) {
        shortcutSelectedListener = listener
    }

    fun setOnShortcutsChangedListener(listener: Runnable?) {
        shortcutsChangedListener = listener
    }

    @Composable
    override fun DialogContent() {
        var shortcuts by remember { mutableStateOf(loadShortcuts()) }
        var pendingDelete by remember { mutableStateOf<GameMenuShortcut?>(null) }

        GameMenuComposePage(
            title = title ?: stringResource(R.string.game_menu_shortcuts_title),
            onBack = ::dismiss,
            action = {
                MenuHeaderAction(stringResource(R.string.game_menu_shortcuts_add), ::showShortcutEditor)
            },
        ) {
            GameMenuList {
                if (shortcuts.isEmpty()) item {
                    GameMenuSectionLabel(stringResource(R.string.game_menu_shortcuts_empty))
                } else item {
                    GameMenuSectionLabel(stringResource(R.string.game_menu_shortcuts_hint))
                    GameMenuListCard {
                        shortcuts.forEach { shortcut ->
                            ShortcutRow(shortcut, onDelete = { pendingDelete = shortcut })
                        }
                    }
                }
            }
        }

        pendingDelete?.let { shortcut ->
            val cancel = { pendingDelete = null }
            val remove = {
                if (host.deleteGameMenuShortcut(shortcut.id)) {
                    shortcuts = loadShortcuts()
                    shortcutsChangedListener?.run()
                } else {
                    showPersistenceFailure()
                }
                pendingDelete = null
            }
            if (useMiuix) {
                GlassDialog(show = true, title = shortcut.name, backdrop = null, onDismissRequest = cancel) {
                    Text(stringResource(R.string.keyboard_delete_confirmation), modifier = Modifier.padding(bottom = 16.dp))
                    MiDialogButtons(cancel, remove, confirmText = stringResource(R.string.keyboard_delete), destructive = true)
                }
            } else AlertDialog(
                onDismissRequest = cancel,
                title = { Text(shortcut.name) },
                text = { Text(stringResource(R.string.keyboard_delete_confirmation)) },
                confirmButton = {
                    TextButton(onClick = remove) { Text(stringResource(R.string.keyboard_delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text(stringResource(R.string.keyboard_cancel))
                    }
                },
            )
        }
    }

    @Composable
    private fun ShortcutRow(shortcut: GameMenuShortcut, onDelete: () -> Unit) {
        val builtIn = shortcut.id.startsWith(GameMenuShortcutIds.BUILT_IN_PREFIX)
        val title = if (builtIn) shortcut.description else shortcut.name
        val keys = if (builtIn) shortcut.name else shortcut.description
        Row(
            Modifier.fillMaxWidth().heightIn(min = MenuLayout.target)
                .clickable(role = Role.Button) { shortcutSelectedListener?.onShortcutSelected(shortcut) }
                .padding(start = MenuLayout.inset, end = if (shortcut.isEditable) 0.dp else MenuLayout.inset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MenuText(title, Modifier.weight(1f).padding(vertical = 6.dp))
            if (keys.isNotBlank()) {
                MenuText(keys, Modifier.weight(1f), detail = true, textAlign = TextAlign.End)
            }
            if (shortcut.isEditable) {
                val label = stringResource(R.string.keyboard_delete)
                IconButton(onClick = onDelete) {
                    if (useMiuix) MiGlyph(R.drawable.ic_m3_delete, size = MenuLayout.icon, description = label)
                    else Icon(painterResource(R.drawable.ic_m3_delete), label, Modifier.size(MenuLayout.icon))
                }
            }
        }
    }

    private fun loadShortcuts(): List<GameMenuShortcut> =
        GameMenuShortcutCatalog.loadShortcuts(
            host.state.shortcuts,
            !hideBuiltInShortcuts,
            requireContext(),
        )

    private fun showShortcutEditor() {
        val fragment = GameKeyboardUpdateFragment().apply {
            setTitle(R.string.keyboard_shortcut_setup_title)
            setKeyFrom(1)
            setSelectionListener(::saveShortcut)
        }
        fragment.show(parentFragmentManager)
    }

    private fun saveShortcut(bean: GameMenuQuickBean) {
        try {
            if (!host.saveGameMenuShortcut(GameMenuShortcutMapper.fromEditor(bean))) {
                showPersistenceFailure()
                return
            }
            shortcutsChangedListener?.run()
            dismiss()
        } catch (_: IllegalArgumentException) {
            showPersistenceFailure()
        }
    }

    private fun showPersistenceFailure() {
        UiToast.makeText(
            requireActivity(),
            R.string.keyboard_shortcut_save_failed,
            UiToast.LENGTH_SHORT,
        ).show()
    }
}
