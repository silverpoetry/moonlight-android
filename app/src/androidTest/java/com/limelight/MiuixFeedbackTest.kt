package com.limelight

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.MiSwitchRow
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import com.limelight.ui.gamemenu.GameMenuControlGroup
import com.limelight.ui.gamemenu.GameMenuSliderRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MiuixFeedbackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val feedback = mutableListOf<HapticFeedbackType>()
    private val observer = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            feedback += hapticFeedbackType
        }
    }

    private fun render(content: @Composable () -> Unit) {
        rule.setContent {
            MoonlightThemeFromSettings {
                CompositionLocalProvider(LocalHapticFeedback provides observer) {
                    MoonlightPageRoot(content)
                }
            }
        }
        rule.runOnIdle { assertTrue(feedback.isEmpty()) }
    }

    @Test
    fun draggingSliderEmitsStepAndEdgeFeedback() {
        var current by mutableIntStateOf(0)
        render {
            GameMenuControlGroup("Input", R.string.game_menu_scroll_amount, largestValue = "10") {
                GameMenuSliderRow(stringResource(R.string.game_menu_scroll_amount), current, 0, 10) { current = it }
            }
        }
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .performTouchInput { swipe(Offset(1f, center.y), Offset(width - 1f, center.y), 500L) }
        rule.runOnIdle {
            assertEquals(10, current)
            assertTrue(feedback.toString(), feedback.count { it == HapticFeedbackType.TextHandleMove } in 1..9)
            assertTrue(feedback.toString(), HapticFeedbackType.GestureThresholdActivate in feedback)
        }
    }

    @Test
    fun tappingTheRowOrSwitchEmitsOneToggleEach() {
        var checked by mutableStateOf(false)
        render {
            MiSwitchRow("Audio", checked, { checked = it }, Modifier.testTag("audio"))
        }
        rule.onNodeWithTag("audio").performClick()
        rule.onNode(isToggleable()).assertIsOn().performClick()
        rule.runOnIdle {
            assertEquals(false, checked)
            assertEquals(listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff), feedback)
        }
    }

    @Test
    fun restoredListAndDirectJumpsKeepTheBarInSync() {
        val list = LazyListState(6, 12)
        var pinned by mutableStateOf(false)
        var scale by mutableFloatStateOf(1f)
        render {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) {
                MiPage("Settings", list, fixedTitle = pinned) { modifier, padding ->
                    LazyColumn(modifier.testTag("list"), state = list, contentPadding = padding, overscrollEffect = null) {
                        items(36) { Text("Item $it", Modifier.height(48.dp)) }
                    }
                }
            }
        }
        val restored = barHeight()
        rule.runOnIdle {
            assertEquals(6, list.firstVisibleItemIndex)
            assertEquals(12, list.firstVisibleItemScrollOffset)
            pinned = true
        }
        assertEquals(barHeight(), restored, 1f)
        rule.runOnIdle { pinned = false }
        assertEquals(restored, barHeight(), 1f)
        rule.runOnIdle { scale = 1.1f }
        val resized = barHeight()
        rule.runOnIdle { pinned = true }
        assertEquals(barHeight(), resized, 1f)
        rule.runOnIdle { scale = 1f; pinned = false }
        val lazyList = rule.onNodeWithTag("list")
        lazyList.performScrollToIndex(0)
        lazyList.performTouchInput { swipeDown(startY = height * .35f, endY = height * .82f) }
        val expanded = barHeight()
        assertTrue("after dragging down, expanded=$expanded, compact=$restored", expanded > restored)
        lazyList.performScrollToIndex(9)
        assertEquals(restored, barHeight(), 1f)
        lazyList.performScrollToIndex(0)
        assertEquals("a direct jump back to the start", expanded, barHeight(), 1f)
        lazyList.performTouchInput { swipeUp(startY = height * .8f, endY = height * .4f, durationMillis = 620) }
        assertEquals(restored, barHeight(), 1f)
    }

    @Test
    fun unconsumedChildScrollCannotExpandTheTitleAboveScrolledRows() {
        val list = LazyListState(4, 8)
        val dispatcher = NestedScrollDispatcher()
        val connection = object : NestedScrollConnection {}
        render {
            MiPage("Settings", list) { modifier, padding ->
                LazyColumn(modifier.nestedScroll(connection, dispatcher), state = list,
                    contentPadding = padding, overscrollEffect = null) {
                    items(32) { Text("Item $it", Modifier.height(54.dp)) }
                }
            }
        }
        val collapsed = barHeight()
        rule.runOnIdle {
            dispatcher.dispatchPostScroll(Offset.Zero, Offset(0f, 180f), NestedScrollSource.UserInput)
        }
        assertEquals(collapsed, barHeight(), 1f)
        rule.runOnIdle { assertEquals(4, list.firstVisibleItemIndex) }
    }

    @Test
    fun changingContentWhileScrolledDoesNotLeakThePreviousTitleState() {
        var page by mutableIntStateOf(1)
        render {
            val grid = rememberLazyGridState()
            val document = rememberScrollState(initial = 240)
            when (page) {
                0, 1 -> MiPage("Hosts", grid.takeIf { page == 0 }) { modifier, padding ->
                    if (page == 1) Text("Empty", modifier.padding(padding))
                    else LazyVerticalGrid(GridCells.Fixed(2), modifier.testTag("grid"), state = grid,
                        contentPadding = padding, overscrollEffect = null) {
                        items(80) { Text("Host $it", Modifier.height(64.dp)) }
                    }
                }
                else -> MiPage("Diagnostics", document) { modifier, padding ->
                    Column(modifier.verticalScroll(document).padding(padding)) {
                        repeat(40) { Text("Event $it", Modifier.height(48.dp)) }
                    }
                }
            }
        }
        val expanded = barHeight()
        rule.runOnIdle { page = 0 }
        rule.onNodeWithTag("grid").performScrollToIndex(10)
        val collapsed = barHeight()
        assertTrue(collapsed < expanded)
        rule.runOnIdle { page = 1 }
        assertEquals(expanded, barHeight(), 1f)
        rule.runOnIdle { page = 0 }
        assertEquals(collapsed, barHeight(), 1f)
        rule.runOnIdle { page = 2 }
        assertEquals(collapsed, barHeight(), 1f)
    }

    private fun barHeight() = rule.onNodeWithTag("mi.topBar").fetchSemanticsNode().boundsInRoot.height

    @Test
    fun fastFlingReportsTheListBoundaryOnce() {
        render {
            val list = rememberLazyListState()
            MiPage("Settings", list) { modifier, padding ->
                LazyColumn(modifier.testTag("list"), state = list, contentPadding = padding, overscrollEffect = null) {
                    items(36) { Text("Item $it", Modifier.height(48.dp)) }
                }
            }
        }
        // Release while the list still has room to coast. Miuix only ticks when
        // a real fling reaches the edge, never while dragging the spring.
        rule.onNodeWithTag("list").performTouchInput {
            swipeUp(startY = height * .8f, endY = height * .35f, durationMillis = 90L)
        }
        rule.runOnIdle { assertEquals(listOf(HapticFeedbackType.TextHandleMove), feedback) }
    }
}
