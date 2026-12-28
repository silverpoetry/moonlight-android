# Android layout and interaction rules

## Home and launch

Both renderers expose the same host state and commands. The grid uses the available width after insets, a 300 dp minimum cell and 16 dp gaps. A tablet uses 20 dp outer gutters in both styles. Miuix keeps 12 dp gutters on compact windows. Keep the same column calculation for one or many hosts. Miuix starts the grid at the measured header plus the page's 12 dp inset. Keep spare height below the rows so cards stay put as hosts appear. A scrolling list needs clearance for its last action above the floating bar.

Place all glass title actions in the measured action slot in `MiPage`. Use the library control spacing between independent buttons. A press gets the built-in response. Reserve continuous animation for pending work.

Use `MiProgressPanel` for stream launch and recovery. The title stays stable across phase changes and the detail announces each phase. An indeterminate line signals an active attempt. Paused recovery stops the animation and keeps the available actions. Use `MiLoadingIndicator` for small loading slots on pages and in fields.

## In-stream menus

Use `GameMenuWindowFragment` for the main menu and all subpages. Recalculate from the activity bounds when the window opens or changes configuration. The system handles cutouts and the keyboard once. An overlay must not reapply the display's top inset when the window is already below the cutout.

| Area | Rule |
| --- | --- |
| Landscape | Anchor at the end. Use half the activity width clamped to 280–320 dp, within available bounds. |
| Portrait | Anchor at the bottom center. Limit width to 480 dp and height to the smaller of 368 dp and two thirds of the activity. |
| Hierarchy | Use `MenuType` for text and measurement. The main menu uses a 16 sp title, 14 sp group headings and navigation, 12 sp battery text and 11 sp icon captions. Subpages keep 18 sp titles, 16 sp choices, 14 sp groups, presets and compact controls, and 13 sp summaries. Preserve system and interface scaling. |
| Layout | Use 12 dp gutters, 6 dp group spacing, 14 dp card corners and a 48 dp minimum for ordinary action rows. Keep text free to wrap. |
| Controls | Choose Miuix or Material primitives from the active theme. Keep slider steps, endpoints, switch drags and haptics. Give a selectable row a single accessible action. |
| Sliders | Measure translated labels and the widest value with units per group. Align both columns. Stack the whole group if less than 128 dp remains for the track. |
| Grids | Measure translated labels at the available cell width. Let long labels use a second line. Drag reorder and drawing share the same column count and row height. Treat the icon and label as one action. Use one vertical scroll owner for editor fields and keys. |
| Shortcuts | Keep purpose, chord and stable command ID separate. A preset applies immediately. Editing a chord keeps the draft across category changes. |

Both styles share window bounds and typography roles. Use subdued group headings and mark them as headings for screen readers. Use a neutral glyph and a native chevron for each Miuix menu link. Keep quick action backgrounds neutral in both states. Use the accent only to indicate state or an interactive command. Colour-coded categories belong to the main settings index. Mark the current mode with a check and accent its title while keeping its explanation neutral. Keep the menu's layout independent of the size and coordinates of actual on-screen game controls.

## Regression coverage

- `HomeNavigationTest` checks the title gap, first-row position for 1, 3 and 12 hosts, host widths, action spacing and clearance above floating navigation.
- `StreamPreparationRecoveryTest` checks launch phases, cancellation, pause and retry.
- `GameMenuDialogTest` opens all eight windows through real fragments against an isolated session. It exercises text hierarchy, tile taps, long press, drag reorder, selection, keyboard drafts, shortcuts, live controls and field visibility.
- `MiuixFeedbackTest` checks slider step and edge feedback. `GameMenuComposeRendererTest` checks the main menu sections.

Inspect both orientations on phone and tablet, including an English dark-mode run with enlarged text. Check the first and last keyboard rows with the IME open. Verify the grid layout with a single host and with several rows in both styles.
