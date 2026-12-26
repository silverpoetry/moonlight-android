package com.limelight

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.limelight.ui.compose.components.MiPage
import com.limelight.ui.compose.components.MiSwitchRow
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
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
            GameMenuSliderRow("Volume", current, 0, 10) { current = it }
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
    fun fastFlingReportsTheListBoundaryOnce() {
        render {
            val list = rememberLazyListState()
            MiPage("Settings", list.canScrollBackward) { modifier, padding ->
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
