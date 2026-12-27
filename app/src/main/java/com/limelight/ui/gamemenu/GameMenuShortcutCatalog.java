package com.limelight.ui.gamemenu;

import android.content.Context;
import android.content.res.Resources;

import com.limelight.R;

import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.shortcuts.GameMenuShortcut;
import com.limelight.shortcuts.GameMenuShortcutIds;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure catalog policy that combines fixed shortcuts with one persisted
 * shortcut snapshot. Storage and migration belong to the Activity-owned
 * repository adapter.
 */
final class GameMenuShortcutCatalog {
    static final class Entry {
        final String id;
        final GameMenuShortcut shortcut;

        Entry(GameMenuShortcut shortcut) {
            this.id = shortcut.getId();
            this.shortcut = shortcut;
        }
    }

    private GameMenuShortcutCatalog() {
    }

    static List<Entry> load(
            List<GameMenuShortcut> persistedShortcuts,
            boolean includeBuiltInShortcuts) {
        return load(
                persistedShortcuts,
                includeBuiltInShortcuts,
                null);
    }

    static List<Entry> load(
            List<GameMenuShortcut> persistedShortcuts,
            boolean includeBuiltInShortcuts,
            Context context) {
        android.content.res.Resources resources = context == null ?
                null : context.getResources();
        LinkedHashMap<String, Entry> entries =
                new LinkedHashMap<>();
        if (includeBuiltInShortcuts) {
            addBuiltInShortcuts(entries, resources);
        }
        for (GameMenuShortcut shortcut :
                persistedShortcuts) {
            add(entries, new Entry(shortcut));
        }
        return new ArrayList<>(entries.values());
    }

    static List<GameMenuShortcut> loadShortcuts(
            List<GameMenuShortcut> persistedShortcuts,
            boolean includeBuiltInShortcuts) {
        return loadShortcuts(
                persistedShortcuts,
                includeBuiltInShortcuts,
                null);
    }

    static List<GameMenuShortcut> loadShortcuts(
            List<GameMenuShortcut> persistedShortcuts,
            boolean includeBuiltInShortcuts,
            Context context) {
        android.content.res.Resources resources = context == null ?
                null : context.getResources();
        List<GameMenuShortcut> shortcuts =
                new ArrayList<>();
        for (Entry entry : load(
                persistedShortcuts,
                includeBuiltInShortcuts,
                context)) {
            shortcuts.add(entry.shortcut);
        }
        return shortcuts;
    }

    private static void addBuiltInShortcuts(
            Map<String, Entry> destination,
            Resources resources) {
        addBuiltIn(
                destination,
                "escape",
                "Esc",
                label(resources, R.string.shortcut_escape, "Exit or menu"),
                KeyboardTranslator.VK_ESCAPE);
        addBuiltIn(
                destination,
                "f11",
                "F11",
                label(resources, R.string.shortcut_f11, "Browser full screen"),
                KeyboardTranslator.VK_F11);
        addBuiltIn(
                destination,
                "alt_f4",
                "Alt + F4",
                label(resources, R.string.shortcut_alt_f4, "Close app"),
                KeyboardTranslator.VK_LMENU,
                KeyboardTranslator.VK_F4);
        addBuiltIn(
                destination,
                "alt_enter",
                "Alt + Enter",
                label(resources, R.string.shortcut_alt_enter, "Toggle full screen"),
                KeyboardTranslator.VK_LMENU,
                KeyboardTranslator.VK_RETURN);
        addBuiltIn(
                destination,
                "windows",
                "Win",
                label(resources, R.string.shortcut_windows, "Start menu"),
                KeyboardTranslator.VK_LWIN);
        addBuiltIn(
                destination,
                "task_manager",
                "Ctrl + Shift + Esc",
                label(resources, R.string.shortcut_task_manager, "Task Manager"),
                KeyboardTranslator.VK_LCONTROL,
                KeyboardTranslator.VK_LSHIFT,
                KeyboardTranslator.VK_ESCAPE);
        addBuiltIn(
                destination,
                "show_desktop",
                "Win + D",
                label(resources, R.string.shortcut_show_desktop, "Show desktop"),
                KeyboardTranslator.VK_LWIN,
                KeyboardTranslator.VK_D);
        addBuiltIn(
                destination,
                "project",
                "Win + P",
                label(resources, R.string.shortcut_project, "Display mode"),
                KeyboardTranslator.VK_LWIN,
                KeyboardTranslator.VK_P);
        addBuiltIn(
                destination,
                "game_bar",
                "Win + G",
                label(resources, R.string.shortcut_game_bar, "Xbox Game Bar"),
                KeyboardTranslator.VK_LWIN,
                KeyboardTranslator.VK_G);
        addBuiltIn(
                destination,
                "steam_overlay",
                "Shift + Tab",
                label(resources, R.string.shortcut_steam_overlay, "Steam overlay"),
                KeyboardTranslator.VK_LSHIFT,
                KeyboardTranslator.VK_TAB);
        addBuiltIn(
                destination,
                "move_window_left",
                "Win + Shift + ←",
                label(resources, R.string.shortcut_move_window_left, "Move window left"),
                KeyboardTranslator.VK_LWIN,
                KeyboardTranslator.VK_LSHIFT,
                KeyboardTranslator.VK_LEFT);
    }

    private static String label(
            Resources resources,
            int resourceId,
            String fallback) {
        return resources == null ? fallback :
                resources.getString(resourceId);
    }

    private static void addBuiltIn(
            Map<String, Entry> destination,
            String id,
            String chord,
            String purpose,
            int... keyCodes) {
        short[] keys = new short[keyCodes.length];
        for (int index = 0; index < keyCodes.length; index++) {
            keys[index] = (short) keyCodes[index];
        }
        GameMenuShortcut shortcut =
                GameMenuShortcut.moonlightChord(
                        GameMenuShortcutIds.builtIn(id),
                        chord,
                        purpose,
                        keys,
                        false);
        add(destination, new Entry(shortcut));
    }

    private static void add(
            Map<String, Entry> destination, Entry entry) {
        destination.put(entry.id, entry);
    }
}
