package com.limelight.preferences

import android.app.Activity
import android.app.Instrumentation.ActivityMonitor
import android.util.TypedValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.limelight.R
import com.limelight.settings.stream.StreamResolutionSettingKeys
import com.limelight.settings.transfer.TransferSettingKeys
import com.limelight.ui.compose.components.ActionMenuPresenter
import com.limelight.ui.compose.components.PageOverlays
import com.limelight.ui.compose.settings.SettingsValueEditors
import com.limelight.ui.gamemenu.GameKeyboardUpdateFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Instrumentation contracts for the Compose settings presentation. */
class StreamSettingsRenderingTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<StreamSettings>()

    @Test
    fun recreatedSettingsRestoresScrolledContentBelowCompactTitle() {
        val wide = hasSectionRail()
        val paneTag = if (wide) SettingsScreenRenderer.RAIL_TEST_TAG else SettingsScreenRenderer.ROOT_TEST_TAG
        val list = composeRule.onNodeWithTag(paneTag)
        fun headerHeight() = composeRule.onAllNodesWithTag("mi.topBar")
            .fetchSemanticsNodes().minBy { it.boundsInRoot.left }.boundsInRoot.height
        val anchor = composeRule.onNodeWithTag(SettingsScreenRenderer.SECTION_CARD_TEST_TAG_PREFIX +
            if (wide) "section_gamepad" else "section_video_display")
        fun position() = anchor.fetchSemanticsNode().positionInRoot.y
        val expanded = headerHeight()
        list.performScrollToIndex(if (wide) 3 else 2)
        val indexBefore = position()
        val compact = headerHeight()
        assertTrue("the test must have scrolled",
            list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > 0f)
        assertTrue("content moved but the title stayed expanded", compact < expanded)
        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        assertEquals(compact, headerHeight(), 1f)
        assertEquals("the same category must return to the same Y", indexBefore, position(), 1f)
    }

    @Test
    fun settingsActivityRendersThemedContent() {
        composeRule.onNodeWithTag(SettingsScreenRenderer.FEATURED_TEST_TAG)
            .assertExists()
        composeRule.onNodeWithText(
            composeRule.activity.getString(R.string.settings_featured_stream),
        ).assertExists()

        val windowBackground = TypedValue()
        check(
            composeRule.activity.theme.resolveAttribute(
                android.R.attr.windowBackground,
                windowBackground,
                true,
            ),
        )
        assertEquals(R.color.moonlight_window_background, windowBackground.resourceId)
        assertEquals(
            R.style.SettingsActivityAnimation,
            composeRule.activity.window.attributes.windowAnimations,
        )
    }

    @Test
    fun switchMutationUpdatesInPlace() {
        val rowTag = SettingsScreenRenderer.ROW_TEST_TAG_PREFIX +
            TransferSettingKeys.CLIPBOARD_SYNC.name
        composeRule.onNodeWithTag(SettingsScreenRenderer.ROOT_TEST_TAG)
            .performScrollToNode(hasTestTag(rowTag))
        val toggle = composeRule.onNode(
            isToggleable() and hasAnyAncestor(hasTestTag(rowTag)),
            useUnmergedTree = true,
        )
        val before = toggle.fetchSemanticsNode()
            .config[SemanticsProperties.ToggleableState]

        try {
            composeRule.onNodeWithTag(rowTag).performClick()
            composeRule.waitUntil(timeoutMillis = 2_000) {
                toggle.fetchSemanticsNode().config[SemanticsProperties.ToggleableState] != before
            }
            val after = toggle.fetchSemanticsNode()
                .config[SemanticsProperties.ToggleableState]
            assertNotSame(before, after)
        } finally {
            // Restore the persisted setting even when an assertion fails.
            if (toggle.fetchSemanticsNode().config[SemanticsProperties.ToggleableState] != before) {
                composeRule.onNodeWithTag(rowTag).performClick()
                composeRule.waitUntil(timeoutMillis = 2_000) {
                    toggle.fetchSemanticsNode().config[SemanticsProperties.ToggleableState] == before
                }
            }
        }
        assertEquals(
            before,
            toggle.fetchSemanticsNode()
                .config[SemanticsProperties.ToggleableState],
        )
    }

    @Test
    fun sectionNavigationUsesAdaptiveDestination() {
        val section = SettingsRegistry.load(composeRule.activity).first()
        val sectionTag = SettingsScreenRenderer.SECTION_CARD_TEST_TAG_PREFIX + section.key

        if (hasSectionRail()) {
            composeRule.onNodeWithTag(sectionTag)
                .performScrollTo()
                .performClick()
            composeRule.onNodeWithTag(
                SettingsScreenRenderer.SECTION_TEST_TAG_PREFIX + section.key,
            ).assertExists()
            return
        }

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor: ActivityMonitor = instrumentation.addMonitor(
            StreamSettings::class.java.name,
            null,
            false,
        )
        composeRule.onNodeWithTag(SettingsScreenRenderer.ROOT_TEST_TAG)
            .performScrollToNode(hasTestTag(sectionTag))
        composeRule.onNodeWithTag(sectionTag).performClick()
        val detail = instrumentation.waitForMonitorWithTimeout(monitor, 2_000)
            as StreamSettings?
        instrumentation.removeMonitor(monitor)

        assertNotNull(detail)
        assertNotSame(composeRule.activity, detail)
        instrumentation.runOnMainSync { detail?.finish() }
    }

    @Test
    fun canceledDocumentResultKeepsActivityAlive() {
        composeRule.activity.runOnUiThread {
            composeRule.activity.handleDocumentActivityResult(
                Activity.RESULT_CANCELED,
                null,
            )
        }
        composeRule.waitForIdle()
        assertFalse(composeRule.activity.isFinishing)
    }

    private fun hasSectionRail() =
        composeRule.onAllNodesWithTag(SettingsScreenRenderer.RAIL_TEST_TAG).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun cancelCustomResolutionReturnsToPresetsAndClosesWithoutLeavingSettings() {
        val tag = SettingsScreenRenderer.ROW_TEST_TAG_PREFIX + StreamResolutionSettingKeys.RESOLUTION.name
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.onNodeWithTag("settings.editor").assertExists()
        composeRule.onNodeWithTag("resolution.custom").performClick()
        composeRule.onNodeWithTag("resolution.width", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("resolution.height", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.settings_cancel)).performClick()
        composeRule.onNodeWithTag("resolution.custom").assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntil(4000) {
            composeRule.onAllNodesWithTag("settings.editor").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag(tag).assertIsDisplayed()
        assertFalse(composeRule.activity.isFinishing)
    }

    @Test
    fun resolutionEditorFiltersDigitsAndMovesToHeight() {
        val tag = SettingsScreenRenderer.ROW_TEST_TAG_PREFIX + StreamResolutionSettingKeys.RESOLUTION.name
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.onNodeWithTag("resolution.custom").performClick()
        val width = composeRule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("resolution.width")))
        val height = composeRule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("resolution.height")))
        width.performTextInput("2560")
        width.performTextInput("x")
        width.performTextInput("00")
        width.assertTextEquals("2560")
        width.performImeAction()
        height.assertIsFocused()
        height.performTextInput("1440")
        height.assertTextEquals("1440")
        width.assertTextEquals("2560")
    }

    @Test
    fun textEditorSubmitsLatestValidValueAndRejectsOversizeEdits() {
        var saved = ""
        composeRule.runOnUiThread {
            SettingsValueEditors(composeRule.activity).showText("Rate", null, "60", true, 5) {
                saved = it
                null
            }
        }
        val field = composeRule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("settings.editor")))
        field.performTextReplacement("119.9")
        field.performTextInput("9")
        field.assertTextEquals("119.9")
        field.performImeAction()
        composeRule.runOnIdle { assertEquals("119.9", saved) }
    }

    @Test
    fun shortcutNameEnforcesLimitAndCanBeCleared() {
        val dialog = GameKeyboardUpdateFragment()
        composeRule.runOnUiThread { dialog.showNow(composeRule.activity.supportFragmentManager, "shortcut") }
        val field = composeRule.onNodeWithTag("shortcut.name")
        val name = "abcdefghijklmnopqrstuvwx"
        field.performTextInput(name)
        field.performTextInput("y")
        assertEquals(name, field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.keyboard_clear)).performClick()
        field.performTextInput("新快捷键")
        assertEquals("新快捷键", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun searchFindsInterfaceControlsAndCanBeCanceled() {
        val title = composeRule.activity.getString(R.string.interface_style)
        composeRule.onNode(hasSetTextAction()).performTextInput("Miuix")
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.settings_cancel)).performClick()
        composeRule.onAllNodesWithText(title).assertCountEquals(0)
        composeRule.onNodeWithTag(SettingsScreenRenderer.FEATURED_TEST_TAG).assertExists()
    }

    @Test
    fun replacingActionSheetWithConfirmationReleasesMenuOnlyOnce() {
        var releases = 0
        var approvals = 0
        val activity = composeRule.activity
        val menu = ActionMenuPresenter(activity)
        composeRule.runOnUiThread {
            menu.show("Studio", null, listOf(ActionMenuPresenter.Action("Remove", R.drawable.ic_m3_delete) {
                check(PageOverlays.confirm(activity, "Studio", "Confirm?", "Remove host", { approvals++ }, null))
            }), { releases++ })
        }
        composeRule.onNodeWithTag("menu.actions").assertIsDisplayed()
        composeRule.onNodeWithText("Remove").performClick()
        composeRule.onNodeWithText("Confirm?").assertIsDisplayed()
        composeRule.onNodeWithText("Remove host").performClick()
        composeRule.runOnIdle {
            assertEquals(1, approvals)
            assertEquals(1, releases)
        }
    }
}
