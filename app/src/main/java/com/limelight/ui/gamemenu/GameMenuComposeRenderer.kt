package com.limelight.ui.gamemenu

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.limelight.R
import com.limelight.settings.ui.GameMenuCardLayout
import com.limelight.ui.compose.components.MiGlyph
import com.limelight.ui.compose.theme.useMiuix
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** Compose presentation shell for the in-stream command menu. */
internal class GameMenuComposeRenderer(
    private val composeView: ComposeView,
    private var listener: Listener?,
) {
    interface Listener {
        fun onActionRequested(
            viewId: Int,
            shortcutEntry: Any?,
            dismissMenuBeforeExecution: Boolean,
        )
        fun onActionLongPressed(viewId: Int)
        fun onCardLayoutChanged(layout: GameMenuCardLayout)
        fun onDismissRequested()
    }

    private data class MenuCard(
        val viewId: Int,
        val label: String,
        val contentDescription: String,
        val iconRes: Int,
        val shortcutEntry: Any?,
        val source: GameMenuCardCatalog.Card,
        val available: Boolean,
        val dismissesMenuBeforeExecution: Boolean,
    )

    private data class RenderState(
        val menuState: GameMenuState,
        val cards: List<MenuCard>,
        val hiddenCards: List<MenuCard>,
    )

    private data class CardDragState(
        val cardId: String,
        val offset: Offset,
    )

    private data class GridReorder(
        val targetIndex: Int,
        val rebasedOffset: Offset,
    )

    private var state: RenderState? by mutableStateOf(null)
    private var editing by mutableStateOf(false)

    init {
        composeView.setContent {
            GameMenuTheme {
                state?.let { currentState ->
                    GameMenuSurface(currentState)
                }
            }
        }
    }

    fun update(
        menuState: GameMenuState,
        configuration: GameMenuCardConfiguration.State,
    ) {
        if (editing) {
            state = state?.copy(menuState = menuState)
            return
        }
        state = RenderState(
            menuState = menuState,
            cards = mapCards(menuState, configuration.visible),
            hiddenCards = mapCards(menuState, configuration.hidden),
        )
    }

    private fun mapCards(
        menuState: GameMenuState,
        sourceCards: List<GameMenuCardCatalog.Card>,
    ): List<MenuCard> = sourceCards.map { card ->
        MenuCard(
            viewId = card.action?.viewId ?: 0,
            label = card.label,
            contentDescription = card.contentDescription,
            iconRes = card.iconRes,
            shortcutEntry = card.shortcut,
            source = card,
            available = !card.requiresGamepad() ||
                menuState.isMouseEmulationAvailable,
            dismissesMenuBeforeExecution =
                card.dismissesMenuBeforeExecution(),
        )
    }

    fun destroy() {
        listener = null
        editing = false
        state = null
        composeView.disposeComposition()
    }

    @Composable
    private fun GameMenuSurface(state: RenderState) {
        DraggableGameMenuPanel(
            onDismiss = { listener?.onDismissRequested() },
            dragEnabled = !editing,
        ) { contentModifier ->
            MenuContent(state = state, modifier = contentModifier)
        }
    }

    @Composable
    private fun MenuContent(state: RenderState, modifier: Modifier) {
        val haptics = LocalHapticFeedback.current
        Column(
            modifier = modifier
                .then(if (useMiuix) Modifier.scrollEndHaptic() else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MenuLayout.inset, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(MenuLayout.gap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MenuText(
                    stringResource(R.string.game_menu_title),
                    Modifier.weight(1f).padding(start = MenuLayout.inset),
                    MenuType.PanelTitle,
                )
                MenuText(
                    text = if (state.menuState.batteryPercent ==
                        GameMenuState.UNKNOWN_BATTERY_PERCENT
                    ) {
                        stringResource(R.string.game_menu_battery_unknown)
                    } else {
                        stringResource(
                            R.string.game_menu_battery_percent,
                            state.menuState.batteryPercent,
                        )
                    },
                    modifier = Modifier.padding(end = MenuLayout.inset),
                    type = MenuType.PanelInfo,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameMenuSectionLabel(
                    text = stringResource(R.string.game_menu_quick_actions_title),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(
                            HapticFeedbackType.VirtualKey,
                        )
                        if (editing) {
                            listener?.onCardLayoutChanged(
                                GameMenuCardConfiguration.toLayout(
                                    state.cards.map { it.source },
                                    state.hiddenCards.map { it.source },
                                ),
                            )
                        }
                        editing = !editing
                    },
                    modifier = Modifier.size(MenuLayout.target),
                ) {
                    if (useMiuix) MiGlyph(if (editing) R.drawable.ic_m3_check else R.drawable.ic_m3_edit,
                        size = MenuLayout.icon, description = stringResource(R.string.game_menu_customize))
                    else Icon(
                        painter = painterResource(
                            if (editing) R.drawable.ic_m3_check
                            else R.drawable.ic_m3_edit,
                        ),
                        contentDescription = stringResource(R.string.game_menu_customize),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            ActionGrid(
                state = state,
                cards = if (editing) {
                    state.cards
                } else {
                    state.cards.filter { it.available }
                },
                visible = true,
            )
            if (editing) {
                GameMenuSectionLabel(
                    stringResource(R.string.game_menu_customize_hidden),
                )
                ActionGrid(
                    state = state,
                    cards = state.hiddenCards,
                    visible = false,
                )
            }

            GameMenuSectionLabel(stringResource(R.string.game_menu_input_controls_title))
            NavigationGroup(
                entries = listOf(
                    NavigationEntry(R.id.bt_touch_list, R.string.game_menu_section_mouse_touch, R.drawable.ic_m3_mouse),
                    NavigationEntry(R.id.bt_touch_sensitivity, R.string.game_menu_section_touch_sensitivity, R.drawable.ic_m3_tune),
                    NavigationEntry(R.id.bt_quick_list, R.string.game_menu_section_shortcuts, R.drawable.ic_m3_keyboard),
                    NavigationEntry(R.id.bt_virtual_view, R.string.game_menu_section_virtual_controls, R.drawable.ic_m3_gamepad),
                ),
            )
        }
    }

    @Composable
    private fun ActionGrid(
        state: RenderState,
        cards: List<MenuCard>,
        visible: Boolean,
    ) {
        if (cards.isEmpty()) {
            GameMenuHint(
                stringResource(
                    if (visible) R.string.game_menu_customize_visible_empty
                    else R.string.game_menu_customize_hidden_empty,
                ),
            )
            return
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val style = menuTextStyle(MenuType.PanelCaption)
            val minTile = with(density) { maxOf(62.dp, style.fontSize.toDp() * 4.5f) }
            val columns = ((maxWidth + ACTION_GRID_HORIZONTAL_SPACING) /
                (minTile + ACTION_GRID_HORIZONTAL_SPACING)).toInt().coerceIn(1, 4)
            // A single shared row pitch keeps long-press reorder aligned with the drawn grid.
            // Reserve a second line only if a label actually wraps at the narrowest cell width.
            val gap = with(density) { ACTION_GRID_HORIZONTAL_SPACING.roundToPx() }
            val cellWidth = ((constraints.maxWidth - gap * (columns - 1)) / columns).coerceAtLeast(1)
            val measurer = rememberTextMeasurer(cacheSize = 32)
            val labelHeight = cards.maxOf { card ->
                measurer.measure(
                    card.label, style, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = cellWidth),
                ).size.height
            }
            val tileHeight = with(density) {
                (MenuLayout.target.roundToPx() + TILE_LABEL_GAP.roundToPx() + labelHeight).toDp()
            }
            ActionCells(state, cards, visible, columns, tileHeight)
        }
    }

    @Composable
    private fun ActionCells(
        state: RenderState,
        cards: List<MenuCard>,
        visible: Boolean,
        columns: Int,
        tileHeight: Dp,
    ) {
        var dragState by remember(visible, columns) {
            mutableStateOf<CardDragState?>(null)
        }
        val haptics = LocalHapticFeedback.current
        val density = LocalDensity.current
        val rowCount = (cards.size + columns - 1) / columns
        val gridHeight = with(density) {
            (tileHeight.roundToPx() * rowCount + ACTION_GRID_VERTICAL_SPACING.roundToPx() * (rowCount - 1)).toDp()
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier
                .fillMaxWidth()
                .height(gridHeight),
            userScrollEnabled = false,
            horizontalArrangement = Arrangement.spacedBy(
                ACTION_GRID_HORIZONTAL_SPACING,
            ),
            verticalArrangement = Arrangement.spacedBy(
                ACTION_GRID_VERTICAL_SPACING,
            ),
        ) {
            itemsIndexed(
                items = cards,
                key = { _, card -> card.source.id },
            ) { _, card ->
                val activeDrag = dragState
                ActionTile(
                    state = state,
                    card = card,
                    visible = visible,
                    isDragging = activeDrag?.cardId == card.source.id,
                    dragOffset = if (activeDrag?.cardId == card.source.id) {
                        activeDrag.offset
                    } else {
                        Offset.Zero
                    },
                    onDragStarted = { cardId ->
                        dragState = CardDragState(cardId, Offset.Zero)
                        haptics.performHapticFeedback(
                            HapticFeedbackType.LongPress,
                        )
                    },
                    onDragBy = { cardId, amount, itemSize ->
                        val active = dragState
                        if (active == null || active.cardId != cardId) {
                            return@ActionTile
                        }
                        val nextOffset = active.offset + amount
                        val currentCards = this@GameMenuComposeRenderer
                            .state
                            ?.cards
                            ?: return@ActionTile
                        val currentIndex = currentCards.indexOfFirst {
                            it.source.id == cardId
                        }
                        val reorder = resolveGridReorder(
                            currentIndex = currentIndex,
                            itemCount = currentCards.size,
                            dragOffset = nextOffset,
                            itemSize = itemSize,
                            density = density,
                            columns = columns,
                        )
                        if (reorder == null) {
                            dragState = active.copy(offset = nextOffset)
                        } else {
                            moveVisibleCard(currentIndex, reorder.targetIndex)
                            dragState = active.copy(
                                offset = reorder.rebasedOffset,
                            )
                            haptics.performHapticFeedback(
                                HapticFeedbackType.TextHandleMove,
                            )
                        }
                    },
                    onDragFinished = { cardId ->
                        if (dragState?.cardId == cardId) {
                            dragState = null
                        }
                    },
                    modifier = (if (activeDrag?.cardId == card.source.id) {
                        Modifier
                    } else {
                        Modifier.animateItem()
                    }).fillMaxWidth().height(tileHeight),
                )
            }
        }
    }

    @Composable
    private fun ActionTile(
        state: RenderState,
        card: MenuCard,
        visible: Boolean,
        isDragging: Boolean,
        dragOffset: Offset,
        onDragStarted: (String) -> Unit,
        onDragBy: (String, Offset, IntSize) -> Unit,
        onDragFinished: (String) -> Unit,
        modifier: Modifier,
    ) {
        val currentOnDragStarted by rememberUpdatedState(onDragStarted)
        val currentOnDragBy by rememberUpdatedState(onDragBy)
        val currentOnDragFinished by rememberUpdatedState(onDragFinished)
        val haptics = LocalHapticFeedback.current
        val editGesture = if (editing && visible) {
            Modifier.pointerInput(card.source.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        currentOnDragStarted(card.source.id)
                    },
                    onDragEnd = {
                        currentOnDragFinished(card.source.id)
                    },
                    onDragCancel = {
                        currentOnDragFinished(card.source.id)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        currentOnDragBy(card.source.id, amount, size)
                    },
                )
            }
        } else {
            Modifier
        }
        val press = remember { MutableInteractionSource() }
        val active = isCardActive(state.menuState, card.viewId)
        Column(
            modifier = modifier
                .zIndex(if (isDragging) 1f else 0f)
                .graphicsLayer {
                    translationX = dragOffset.x
                    translationY = dragOffset.y
                }
                .then(editGesture)
                .combinedClickable(
                    interactionSource = press,
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        if (editing) {
                            haptics.performHapticFeedback(
                                HapticFeedbackType.SegmentTick,
                            )
                            toggleCardVisibility(card, visible)
                        } else {
                            haptics.performHapticFeedback(
                                HapticFeedbackType.VirtualKey,
                            )
                            listener?.onActionRequested(
                                card.viewId,
                                card.shortcutEntry,
                                card.dismissesMenuBeforeExecution,
                            )
                        }
                    },
                    onLongClick = if (!editing && card.viewId == R.id.btn_performance) {
                        { listener?.onActionLongPressed(card.viewId) }
                    } else null,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TILE_LABEL_GAP),
        ) {
            Box {
                Surface(
                    modifier = Modifier
                        .size(MenuLayout.target)
                        .clip(CircleShape)
                        .indication(press, LocalIndication.current),
                    shape = CircleShape,
                    color = if (useMiuix) {
                        MiuixTheme.colorScheme.surfaceContainer
                    } else if (active && !editing) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (useMiuix) MiGlyph(card.iconRes, description = card.contentDescription,
                            tint = if (active && !editing) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface)
                        else Icon(
                            painter = painterResource(card.iconRes),
                            contentDescription = card.contentDescription,
                            tint = if (active && !editing) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (editing) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).size(18.dp),
                        shape = CircleShape,
                        color = if (useMiuix) MiuixTheme.colorScheme.surfaceContainerHighest
                            else MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (visible) R.drawable.ic_m3_remove_circle
                                else R.drawable.ic_m3_add,
                            ),
                            contentDescription = null,
                            tint = if (useMiuix) MiuixTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(2.dp),
                        )
                    }
                }
            }
            MenuText(
                text = card.label,
                type = MenuType.PanelCaption,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }

    private fun toggleCardVisibility(card: MenuCard, visible: Boolean) {
        val current = state ?: return
        state = if (visible) {
            current.copy(
                cards = current.cards - card,
                hiddenCards = current.hiddenCards + card,
            )
        } else {
            current.copy(
                cards = current.cards + card,
                hiddenCards = current.hiddenCards - card,
            )
        }
    }

    private fun moveVisibleCard(from: Int, to: Int) {
        val current = state ?: return
        if (from !in current.cards.indices || to !in current.cards.indices) return
        val reordered = current.cards.toMutableList()
        reordered.add(to, reordered.removeAt(from))
        state = current.copy(cards = reordered)
    }

    private fun resolveGridReorder(
        currentIndex: Int,
        itemCount: Int,
        dragOffset: Offset,
        itemSize: IntSize,
        density: androidx.compose.ui.unit.Density,
        columns: Int,
    ): GridReorder? {
        if (currentIndex !in 0 until itemCount) return null

        val cellWidth = itemSize.width + with(density) {
            ACTION_GRID_HORIZONTAL_SPACING.roundToPx()
        }
        val cellHeight = itemSize.height + with(density) {
            ACTION_GRID_VERTICAL_SPACING.roundToPx()
        }
        val columnDelta = (dragOffset.x / cellWidth.coerceAtLeast(1))
            .roundToInt()
        val rowDelta = (dragOffset.y / cellHeight.coerceAtLeast(1))
            .roundToInt()
        val targetIndex = (currentIndex + columnDelta +
            rowDelta * columns)
            .coerceIn(0, itemCount - 1)
        if (targetIndex == currentIndex) return null

        val fromColumn = currentIndex % columns
        val toColumn = targetIndex % columns
        val fromRow = currentIndex / columns
        val toRow = targetIndex / columns
        return GridReorder(
            targetIndex = targetIndex,
            rebasedOffset = dragOffset - Offset(
                x = (toColumn - fromColumn) * cellWidth.toFloat(),
                y = (toRow - fromRow) * cellHeight.toFloat(),
            ),
        )
    }

    private data class NavigationEntry(
        val viewId: Int,
        val titleRes: Int,
        val iconRes: Int,
    )

    @Composable
    private fun NavigationGroup(entries: List<NavigationEntry>) {
        fun open(entry: NavigationEntry) {
            listener?.onActionRequested(entry.viewId, null, false)
        }
        GameMenuListCard {
            if (useMiuix) {
                // ArrowPreference reads headline1 internally. Scope the compact size to these links.
                val links = MiuixTheme.textStyles.copy(headline1 = menuTextStyle(MenuType.PanelLink))
                MiuixTheme(textStyles = links) {
                    entries.forEach { entry ->
                        ArrowPreference(
                            title = stringResource(entry.titleRes),
                            startAction = {
                                MiGlyph(entry.iconRes, Modifier.padding(end = 4.dp),
                                    size = 22.dp, tint = MiuixTheme.colorScheme.onSurfaceSecondary)
                            },
                            insideMargin = PaddingValues(horizontal = MenuLayout.inset, vertical = 8.dp),
                            onClick = { open(entry) },
                        )
                    }
                }
            } else {
                entries.forEach { entry ->
                    GameMenuActionRow(
                        title = stringResource(entry.titleRes),
                        iconRes = entry.iconRes,
                        onClick = { open(entry) },
                        type = MenuType.PanelLink,
                    ) {
                        Icon(painterResource(R.drawable.ic_m3_chevron_right), null,
                            Modifier.size(MenuLayout.icon), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    private fun isCardActive(state: GameMenuState, viewId: Int): Boolean = when (viewId) {
        R.id.btn_performance -> state.uiSettings.isPerformanceOverlayEnabled
        R.id.btn_game_pad -> state.isVirtualControllerVisible
        R.id.btn_v_keyboard -> state.isVirtualKeysVisible
        R.id.btn_screen_move -> state.isScreenMoveZoom
        R.id.btn_mic -> state.isMicrophoneActive
        R.id.btn_audio_mute -> state.audioSettings.isMuted
        R.id.btn_video_visibility -> state.isVideoHidden
        else -> false
    }

    private companion object {
        val ACTION_GRID_HORIZONTAL_SPACING = 6.dp
        val ACTION_GRID_VERTICAL_SPACING = 12.dp
        val TILE_LABEL_GAP = 5.dp
    }
}
