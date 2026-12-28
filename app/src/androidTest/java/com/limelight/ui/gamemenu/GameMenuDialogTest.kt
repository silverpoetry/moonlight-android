package com.limelight.ui.gamemenu

import android.content.res.Configuration
import android.view.WindowManager
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.limelight.R
import com.limelight.settings.android.InterfaceStyle
import com.limelight.settings.android.InterfaceStyleStore
import com.limelight.shortcuts.GameMenuShortcutIds
import com.limelight.testing.GameMenuTestActivity
import com.limelight.ui.gamemenu.bean.GameMenuQuickBean
import java.lang.reflect.Proxy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class GameMenuDialogTest {
    @get:Rule val rule = createAndroidComposeRule<GameMenuTestActivity>()
    private lateinit var original: InterfaceStyle
    private val events = mutableListOf<String>()

    @Before
    fun setUp() {
        val state = defaultMenuState()
        rule.runOnUiThread {
            val store = InterfaceStyleStore(rule.activity)
            original = store.current
            store.update(InterfaceStyle())
            rule.activity.session = Proxy.newProxyInstance(
                GameMenuHost::class.java.classLoader, arrayOf(GameMenuHost::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getState" -> state
                    else -> {
                        events.add(method.name)
                        if (method.returnType == Boolean::class.javaPrimitiveType) false else null
                    }
                }
            } as GameMenuHost
        }
    }

    @After
    fun restore() {
        rule.runOnUiThread { InterfaceStyleStore(rule.activity).update(original) }
    }

    private fun show(fragment: GameMenuWindowFragment) {
        rule.runOnUiThread {
            fragment.showNow(rule.activity.supportFragmentManager, fragment.javaClass.name)
        }
        rule.waitForIdle()
    }

    @Test
    fun everyEntryPointUsesTheSameBoundedWindow() {
        val activity = rule.activity
        val density = activity.resources.displayMetrics.density
        val landscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        var expected: Pair<Int, Int>? = null
        listOf(
            GameMenuFragment(), GameMouseTouchFragment(), GameTouchSensitivityFragment(),
            GameMenuVirtualViewFragment(), GameListQuickFragment(), GameFunctionFragment(),
            GameKeyboardUpdateFragment(), GamePadAddFragment(),
        ).forEach { panel ->
            show(panel)
            rule.runOnIdle {
                val window = panel.requireDialog().window!!
                val size = window.attributes.width to window.attributes.height
                if (expected == null) expected = size
                assertEquals(panel.javaClass.name, expected, size)
                assertTrue(size.first in 1..((if (landscape) 320 else 480) * density + 1).toInt())
                if (landscape) assertEquals(WindowManager.LayoutParams.MATCH_PARENT, size.second)
                else assertTrue(size.second in 1..(368 * density + 1).toInt())
                panel.dismissNow()
            }
        }
    }

    private fun textSize(id: Int, heading: Boolean = false, vararg args: Any): Float {
        val label = hasText(rule.activity.getString(id, *args))
        val results = mutableListOf<TextLayoutResult>()
        val matcher = if (heading) label and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) else label
        rule.onNode(matcher, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().layoutInput.style.fontSize.value
    }

    private fun assertCompactMenuText() {
        assertEquals(16f, textSize(R.string.game_menu_title, heading = true), 0f)
        assertEquals(14f, textSize(R.string.game_menu_quick_actions_title, heading = true), 0f)
        assertEquals(14f, textSize(R.string.game_menu_input_controls_title, heading = true), 0f)
        assertEquals(14f, textSize(R.string.game_menu_section_mouse_touch), 0f)
        assertEquals(12f, textSize(R.string.game_menu_battery_percent, false, 75), 0f)
        assertEquals(11f, textSize(R.string.game_menu_action_performance), 0f)
    }

    @Test
    fun materialUsesTheCompactMenuSizes() {
        rule.runOnUiThread { InterfaceStyleStore(rule.activity).update(InterfaceStyle(miuix = false)) }
        show(GameMenuFragment())
        assertCompactMenuText()
    }

    @Test
    fun menuLabelsRespectHierarchyAndTriggerTheirTileAction() {
        show(GameMenuFragment())
        assertCompactMenuText()
        val stats = rule.activity.getString(R.string.game_menu_action_performance)
        rule.onNodeWithText(stats).assertHasClickAction().performScrollTo()
        rule.onNodeWithText(stats, useUnmergedTree = true).performTouchInput { click() }
        rule.onNodeWithText(stats).performTouchInput { longClick() }
        rule.runOnIdle {
            assertEquals(1, events.count { it == "showHUD" })
            assertEquals(1, events.count { it == "switchHUD" })
        }
        val mouse = rule.onNodeWithText(rule.activity.getString(R.string.game_menu_section_mouse_touch))
            .performScrollTo().assertIsDisplayed()
        // The stream overlay uses neutral glyphs even though the settings index has coloured tiles.
        val pixels = mouse.captureToImage().toPixelMap()
        var coloured = 0
        for (y in 0 until pixels.height step 2) {
            for (x in 0 until pixels.width step 2) {
                val c = pixels[x, y]
                if (maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue) > .12f) coloured++
            }
        }
        assertTrue("Unexpected category colour in the shortcut menu", coloured < 5)
        mouse.performClick()
        assertEquals(18f, textSize(R.string.game_menu_pointer_title, heading = true), 0f)
        assertEquals(16f, textSize(R.string.mouse_mode_multitouch), 0f)
        assertEquals(13f, textSize(R.string.game_menu_pointer_direct_touch_summary), 0f)
    }

    @Test
    fun editingMovesTheWholeTileByOneColumnAndSavesWithoutLaunchingIt() {
        show(GameMenuFragment())
        val edit = rule.onNodeWithContentDescription(rule.activity.getString(R.string.game_menu_customize))
        edit.performClick()
        fun tile(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
        val first = tile(R.string.game_menu_action_disconnect)
        val next = tile(R.string.game_menu_action_quit_stream)
        val old = first.fetchSemanticsNode().boundsInRoot.center
        val target = next.fetchSemanticsNode().boundsInRoot.center
        first.performTouchInput {
            down(center)
            advanceEventTime(750)
            moveBy(target - old)
            up()
        }
        rule.waitForIdle()
        assertTrue((first.fetchSemanticsNode().boundsInRoot.center - target).getDistance() <= 2f)
        edit.performClick()
        rule.runOnIdle { assertEquals(1, events.count { it == "saveGameMenuCardLayout" }) }
    }

    @Test
    fun inputModeChangesFromTheWholeRow() {
        show(GameMouseTouchFragment())
        val mode = rule.onNodeWithText(rule.activity.getString(R.string.mouse_mode_disabled))
        mode.performScrollTo().assertIsDisplayed().performClick().assertIsSelected()
        assertTrue(mode.getUnclippedBoundsInRoot().let { it.bottom - it.top } >= 47.dp)
        rule.runOnIdle { assertEquals(1, events.count { it == "switchMouseModel" }) }
    }

    @Test
    fun shortcutShowsPurposeAndKeysAndSendsTheOriginalChord() {
        var sent: String? = null
        show(GameListQuickFragment().apply {
            setOnShortcutSelectedListener { sent = it.id }
        })
        val purpose = rule.activity.getString(R.string.shortcut_alt_f4)
        rule.onNodeWithText(purpose).assertIsDisplayed()
        rule.onNodeWithText("Alt + F4").performClick()
        rule.runOnIdle { assertEquals(GameMenuShortcutIds.builtIn("alt_f4"), sent) }
    }

    @Test
    fun keyboardPreservesTheDraftAcrossPresetsAndSavesTheSelectedKeys() {
        var saved: GameMenuQuickBean? = null
        show(GameKeyboardUpdateFragment().apply { setSelectionListener { saved = it } })
        fun label(res: Int) = rule.onNodeWithText(rule.activity.getString(res))
        val field = rule.onNodeWithTag("shortcut.name")
        field.performClick().performTextInput("Test")
        field.performImeAction()
        // The category strip can be recycled while the IME is visible. Scroll its parent
        // grid first and resolve a new tab node only once the strip is on screen.
        val grid = rule.onAllNodes(hasScrollToIndexAction())[0]
        grid.performScrollToNode(hasText("F1"))
        rule.onNodeWithText("F1").performClick()
        grid.performScrollToIndex(0)
        label(R.string.keyboard_function_keys).performClick()
        field.assertDoesNotExist()
        label(R.string.keyboard_save).assertDoesNotExist()
        label(R.string.game_menu_keys).performClick()
        rule.onNodeWithText("Test").assertIsDisplayed()
        label(R.string.keyboard_save).performClick()
        rule.runOnIdle {
            assertEquals("Test", saved?.name)
            assertEquals("F1", saved?.desc)
        }
    }

    @Test
    fun focusedNameAndLastKeyRemainReachableInTheSameEditor() {
        show(GameKeyboardUpdateFragment())
        val field = rule.onNodeWithTag("shortcut.name")
        field.performClick().performTextInput("Desktop")
        rule.waitForIdle()
        field.assertIsDisplayed()
        val grid = rule.onAllNodes(hasScrollToIndexAction())[0]
        grid.performScrollToNode(hasText("→"))
        rule.onNodeWithText("→").assertIsDisplayed().performClick()
        rule.onNodeWithText(rule.activity.getString(R.string.keyboard_save)).assertIsDisplayed()
    }

    @Test
    fun virtualControlsRespondToRowAndDrag() {
        show(GameMenuVirtualViewFragment())
        rule.onAllNodesWithText(rule.activity.getString(R.string.game_menu_button_haptics))[0].performClick()
        val sliders = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        sliders[0].performScrollTo().performTouchInput { swipeRight() }
        rule.runOnIdle {
            assertEquals(1, events.count { it == "setOnscreenControllerRumbleEnabled" })
            assertTrue("The slider must remain draggable", "applyVirtualControlSettingsUpdate" in events)
        }
    }

    @Test
    fun sensitivityChangesAreImmediateAndResettable() {
        show(GameTouchSensitivityFragment())
        val sliders = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        val first = sliders[0].getUnclippedBoundsInRoot()
        val second = sliders[1].getUnclippedBoundsInRoot()
        assertEquals(first.left.value, second.left.value, 1f)
        assertEquals(first.right.value, second.right.value, 1f)
        sliders[0].performSemanticsAction(SemanticsActions.SetProgress) { it(154f) }
        rule.onNodeWithText("154").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.game_menu_reset)).performClick()
        rule.runOnIdle {
            assertEquals(2, events.count { it == "applyInputSettingsUpdate" })
            assertEquals(1, events.count { it == "applyControllerSettingsUpdate" })
        }
    }
}
