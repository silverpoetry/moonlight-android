package com.limelight.ui.gamemenu

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.shortcuts.GameMenuShortcutIds
import com.limelight.ui.compose.theme.useMiuix
import com.limelight.ui.gamemenu.bean.GameMenuQuickBean
import com.limelight.utils.UiToast
import com.limelight.virtualcontrols.layout.VirtualControlElementIds
import top.yukonga.miuix.kmp.glass.GlassTextField

/** Compose shortcut and virtual-control element editor. */
class GameKeyboardUpdateFragment : ComposeGameMenuDialogFragment() {
    fun interface SelectionListener {
        fun onSelected(item: GameMenuQuickBean)
    }

    private data class KeyEntry(val code: Int, val label: String)

    @StringRes
    private var titleRes = R.string.keyboard_chord_title
    private var keyFrom = KEY_FROM_BUTTON_LIST
    private var selectionListener: SelectionListener? = null
    private val chordSelection = KeyChordSelection(MAX_CHORD_KEYS)

    fun setTitle(@StringRes value: Int) {
        titleRes = value
    }

    fun setKeyFrom(value: Int) {
        keyFrom = value
    }

    fun setSelectionListener(listener: SelectionListener?) {
        selectionListener = listener
    }

    @Composable
    override fun DialogContent() {
        val name = rememberTextFieldState()
        val nameLimit = remember { InputTransformation.maxLengthReject(24) }
        var chordLabel by remember { mutableStateOf(chordSelection.displayName) }
        var selectedTab by remember { mutableIntStateOf(0) }
        val tabs = if (keyFrom == KEY_FROM_BUTTON_LIST) {
            listOf(
                R.string.game_menu_keys,
                R.string.game_menu_numpad,
                R.string.keyboard_mouse_and_wheel,
                R.string.keyboard_function_keys,
            )
        } else {
            listOf(R.string.keyboard_full_pc, R.string.keyboard_numeric)
        }

        val presets = selectedTab >= 2
        GameMenuComposePage(
            title = getString(titleRes),
            onBack = ::dismiss,
            action = {
                if (!presets) {
                    MenuHeaderAction(getString(R.string.keyboard_clear)) {
                        chordSelection.clear()
                        chordLabel = ""
                        name.clearText()
                    }
                    MenuHeaderAction(getString(R.string.keyboard_save)) { saveChord(name.text.toString()) }
                }
            },
        ) {
            val keySize = menuTextStyle(MenuType.Control).fontSize
            val keyWidth = with(LocalDensity.current) { maxOf(52.dp, keySize.toDp() * 3.5f + 6.dp) }
            val keys = remember(selectedTab) {
                when (selectedTab) {
                    0 -> fullKeyboardKeys()
                    1 -> numericKeyboardKeys()
                    else -> emptyList()
                }
            }
            val entries = remember(selectedTab) {
                when (selectedTab) {
                    2 -> KeyboardPresetFactory.createMouseAndTouchItems(requireContext())
                    3 -> KeyboardPresetFactory.createFunctionItems(requireContext())
                    else -> emptyList()
                }
            }
            // One grid owns the form and keys, including while the IME reduces its viewport.
            key(selectedTab) {
                val grid = rememberLazyGridState()
                val focus = LocalFocusManager.current
                val done = KeyboardActionHandler {
                    focus.clearFocus()
                    grid.requestScrollToItem(0)
                }
                val shortViewport = with(LocalDensity.current) { 130.dp.roundToPx() }
                var editingName by remember { mutableStateOf(false) }
                var viewport by remember { mutableIntStateOf(0) }
                LaunchedEffect(editingName, viewport) {
                    // When a landscape IME leaves room for just one row, show the focused
                    // field instead of the category strip. Keep the rest of the grid scrollable.
                    if (editingName && viewport in 1 until shortViewport) grid.scrollToItem(1)
                }
                LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Adaptive(if (presets) 108.dp else keyWidth),
                    modifier = Modifier.fillMaxSize().onSizeChanged { viewport = it.height },
                    contentPadding = MenuLayout.listPadding,
                    horizontalArrangement = Arrangement.spacedBy(MenuLayout.gap),
                    verticalArrangement = Arrangement.spacedBy(MenuLayout.gap),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        GameMenuTabs(tabs.map { getString(it) }, selectedTab) { selectedTab = it }
                    }
                    if (!presets) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            val field = Modifier.fillMaxWidth().testTag("shortcut.name")
                                .onFocusChanged { editingName = it.hasFocus }
                            if (useMiuix) GlassTextField(
                                state = name, inputTransformation = nameLimit, modifier = field,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                onKeyboardAction = done,
                                label = if (name.text.isEmpty()) getString(R.string.keyboard_key_name) else "",
                                useLabelAsPlaceholder = true,
                                insideMargin = DpSize(12.dp, 12.dp), cornerRadius = 12.dp,
                            ) else OutlinedTextField(
                                state = name, inputTransformation = nameLimit, modifier = field,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                onKeyboardAction = done,
                                label = { MenuText(getString(R.string.keyboard_key_name)) },
                            )
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            MenuText(
                                chordLabel.ifEmpty { getString(R.string.keyboard_chord_value_hint) },
                                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                                type = if (chordLabel.isEmpty()) MenuType.Summary else MenuType.Control,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (presets) {
                        menuPresets(entries, ::selectPreset)
                    } else {
                        items(keys, key = { it.code }) { item ->
                            MenuTile({
                                focus.clearFocus()
                                if (chordSelection.add(item.code.toString(), item.label)) {
                                    chordLabel = chordSelection.displayName
                                } else {
                                    showToast(R.string.keyboard_maximum_keys)
                                }
                            }) {
                                MenuText(item.label, type = MenuType.Control, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun saveChord(rawName: String) {
        val name = rawName.trim()
        if (name.isEmpty()) {
            showToast(R.string.keyboard_name_required)
            return
        }
        if (chordSelection.isEmpty) {
            showToast(R.string.keyboard_chord_required)
            return
        }
        val item = GameMenuQuickBean().apply {
            this.name = name
            id = if (keyFrom == KEY_FROM_SHORTCUT_LIST) {
                GameMenuShortcutIds.newCustom()
            } else {
                VirtualControlElementIds.newId()
            }
            btnType = BUTTON_TYPE_KEYBOARD
            codes = chordSelection.encodedKeyCodes
            desc = chordSelection.displayName
        }
        selectionListener?.onSelected(item)
        dismiss()
    }

    private fun selectPreset(item: GameMenuQuickBean) {
        item.id = VirtualControlElementIds.newId()
        selectionListener?.onSelected(item)
        dismiss()
    }

    private fun showToast(@StringRes messageRes: Int) {
        UiToast.makeText(requireActivity(), messageRes, UiToast.LENGTH_SHORT).show()
    }

    private fun fullKeyboardKeys(): List<KeyEntry> = buildList {
        add(KeyEntry(KeyEvent.KEYCODE_ESCAPE, "Esc"))
        repeat(12) { index ->
            add(KeyEntry(KeyEvent.KEYCODE_F1 + index, "F${index + 1}"))
        }
        add(KeyEntry(KeyEvent.KEYCODE_INSERT, "Ins"))
        add(KeyEntry(KeyEvent.KEYCODE_FORWARD_DEL, "Del"))
        add(KeyEntry(KeyEvent.KEYCODE_GRAVE, "`"))
        listOf(
            KeyEvent.KEYCODE_1 to "1", KeyEvent.KEYCODE_2 to "2",
            KeyEvent.KEYCODE_3 to "3", KeyEvent.KEYCODE_4 to "4",
            KeyEvent.KEYCODE_5 to "5", KeyEvent.KEYCODE_6 to "6",
            KeyEvent.KEYCODE_7 to "7", KeyEvent.KEYCODE_8 to "8",
            KeyEvent.KEYCODE_9 to "9", KeyEvent.KEYCODE_0 to "0",
            KeyEvent.KEYCODE_MINUS to "-", KeyEvent.KEYCODE_EQUALS to "=",
            KeyEvent.KEYCODE_DEL to "⌫", KeyEvent.KEYCODE_TAB to "Tab",
        ).forEach { add(KeyEntry(it.first, it.second)) }
        "QWERTYUIOP".forEach { add(KeyEntry(KeyEvent.keyCodeFromString("KEYCODE_$it"), it.toString())) }
        add(KeyEntry(KeyEvent.KEYCODE_LEFT_BRACKET, "["))
        add(KeyEntry(KeyEvent.KEYCODE_RIGHT_BRACKET, "]"))
        add(KeyEntry(KeyEvent.KEYCODE_BACKSLASH, "\\"))
        add(KeyEntry(KeyEvent.KEYCODE_CAPS_LOCK, "Caps"))
        "ASDFGHJKL".forEach { add(KeyEntry(KeyEvent.keyCodeFromString("KEYCODE_$it"), it.toString())) }
        add(KeyEntry(KeyEvent.KEYCODE_SEMICOLON, ";"))
        add(KeyEntry(KeyEvent.KEYCODE_APOSTROPHE, "'"))
        add(KeyEntry(KeyEvent.KEYCODE_ENTER, "Enter"))
        add(KeyEntry(KeyEvent.KEYCODE_SHIFT_LEFT, "Shift"))
        "ZXCVBNM".forEach { add(KeyEntry(KeyEvent.keyCodeFromString("KEYCODE_$it"), it.toString())) }
        add(KeyEntry(KeyEvent.KEYCODE_COMMA, ","))
        add(KeyEntry(KeyEvent.KEYCODE_PERIOD, "."))
        add(KeyEntry(KeyEvent.KEYCODE_SLASH, "/"))
        add(KeyEntry(KeyEvent.KEYCODE_SHIFT_RIGHT, "RShift"))
        add(KeyEntry(KeyEvent.KEYCODE_CTRL_LEFT, "Ctrl"))
        add(KeyEntry(KeyEvent.KEYCODE_META_LEFT, "Win"))
        add(KeyEntry(KeyEvent.KEYCODE_ALT_LEFT, "Alt"))
        add(KeyEntry(KeyEvent.KEYCODE_SPACE, "Space"))
        add(KeyEntry(KeyEvent.KEYCODE_ALT_RIGHT, "RAlt"))
        add(KeyEntry(KeyEvent.KEYCODE_META_RIGHT, "RWin"))
        add(KeyEntry(KeyEvent.KEYCODE_CTRL_RIGHT, "RCtrl"))
        add(KeyEntry(KeyEvent.KEYCODE_DPAD_UP, "↑"))
        add(KeyEntry(KeyEvent.KEYCODE_DPAD_LEFT, "←"))
        add(KeyEntry(KeyEvent.KEYCODE_DPAD_DOWN, "↓"))
        add(KeyEntry(KeyEvent.KEYCODE_DPAD_RIGHT, "→"))
    }

    private fun numericKeyboardKeys(): List<KeyEntry> = listOf(
        KeyEntry(KeyEvent.KEYCODE_NUM_LOCK, "Num"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_7, "7"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_8, "8"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_9, "9"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_DIVIDE, "÷"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_4, "4"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_5, "5"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_6, "6"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_MULTIPLY, "×"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_1, "1"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_2, "2"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_3, "3"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_SUBTRACT, "-"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_0, "0"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_DOT, "."),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_ENTER, "Enter"),
        KeyEntry(KeyEvent.KEYCODE_NUMPAD_ADD, "+"),
        KeyEntry(KeyEvent.KEYCODE_PAGE_UP, "PgUp"),
        KeyEntry(KeyEvent.KEYCODE_PAGE_DOWN, "PgDn"),
    )

    private companion object {
        const val MAX_CHORD_KEYS = 5
        const val KEY_FROM_BUTTON_LIST = 0
        const val KEY_FROM_SHORTCUT_LIST = 1
        const val BUTTON_TYPE_KEYBOARD = 4
    }
}
