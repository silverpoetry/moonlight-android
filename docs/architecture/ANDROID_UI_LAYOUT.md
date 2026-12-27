# Android layout and interaction rules

## Home and launch

Both renderers expose the same host state and commands. The grid uses the available width after insets, a 300 dp minimum cell and 16 dp gaps. A tablet uses 20 dp outer gutters in both styles. Miuix keeps 12 dp gutters on compact windows. Keep the same column calculation for one or many hosts. For short lists Miuix can put a third of spare height above the rows, capped at 12 percent of the window. A scrolling list needs clearance for its last action above the floating bar.

Place all glass title actions in the measured action slot in `MiPage`. Use the library control spacing between independent buttons. A press gets the built-in response. Reserve continuous animation for pending work.

Use `MiProgressPanel` for stream launch and recovery. The title stays stable across phase changes and the detail announces each phase. An indeterminate line signals an active attempt. Paused recovery stops the animation and keeps the available actions. Use `MiLoadingIndicator` for small loading slots on pages and in fields.

## In-stream menus

Use `GameMenuWindowFragment` for the main menu and all subpages. Recalculate from the activity bounds when the window opens or changes configuration. The system handles cutouts and the keyboard once. An overlay must not reapply the display's top inset when the window is already below the cutout.

| Area | Rule |
| --- | --- |
| Landscape | Anchor at the end. Use half the activity width clamped to 280–320 dp, within available bounds. |
| Portrait | Anchor at the bottom center. Limit width to 480 dp and height to the smaller of 368 dp and two thirds of the activity. |
| Hierarchy | Use 16 sp for panel titles, 14 sp for actions and 12 sp for supporting text. Preserve system font scaling and the user's interface scale. |
| Layout | Use 12 dp gutters, 6 dp group spacing, 14 dp card corners and a 48 dp minimum for ordinary action rows. Keep text free to wrap. |
| Controls | Choose Miuix or Material primitives from the active theme. Keep slider steps, endpoints, switch drags and haptics. Give a selectable row a single accessible action. |
| Sliders | Measure translated labels and the widest value with units per group. Align both columns. Stack the whole group if less than 128 dp remains for the track. |
| Grids | Adapt columns to window and font size. Drag reorder and drawing use the same column count. Use one vertical scroll owner for editor fields and keys. |
| Shortcuts | Keep purpose, chord and stable command ID separate. A preset applies immediately. Editing a chord keeps the draft across category changes. |

The window and metrics are shared by both styles. Keep the settings screen's full-size preference rows out of this overlay. Keep the menu's layout independent of the size and coordinates of actual on-screen game controls.

## Regression coverage

- `HomeNavigationTest` checks host widths, action spacing and clearance above floating navigation.
- `StreamPreparationRecoveryTest` checks launch phases, cancellation, pause and retry.
- `GameMenuDialogTest` opens all eight windows through real fragments against an isolated session. It exercises selection, keyboard drafts, shortcuts, live controls and field visibility.
- `MiuixFeedbackTest` checks slider step and edge feedback. `GameMenuComposeRendererTest` checks the main menu sections.

Inspect both orientations on phone and tablet, including an English dark-mode run with enlarged text. Check the first and last keyboard rows with the IME open. Verify the grid layout with a single host and with several rows in both styles.
