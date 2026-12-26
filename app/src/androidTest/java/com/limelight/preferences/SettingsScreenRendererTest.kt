package com.limelight.preferences

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Tests the real Compose presentation and its listener lifecycle. */
class SettingsScreenRendererTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun switchViewEmitsIntentAndDestroyDetachesListener() {
        val item = SettingsItem().apply {
            key = "test.renderer.switch"
            type = SettingsItem.Type.SWITCH
            title = "Renderer switch"
        }
        // Wide navigation also renders the section's catalog summary and icon.
        val sections = arrayListOf(SettingsRegistry.load(composeRule.activity).first().apply {
            items.clear()
            items.add(item)
        })
        val changes = mutableListOf<Pair<String, Boolean>>()
        val renderer = SettingsScreenRenderer(composeRule.activity, object : SettingsScreenRenderer.Listener {
            override fun onBackRequested() = Unit
            override fun onSectionRequested(sectionIndex: Int) = Unit
            override fun onItemRequested(itemId: String) = Unit
            override fun onSwitchChanged(itemId: String, checked: Boolean) {
                changes.add(itemId to checked)
            }
            override fun onInlineChoiceChanged(itemId: String, value: String) = Unit
            override fun onInlineSliderChanged(itemId: String, value: Int) = Unit
        })
        fun state(checked: Boolean) = SettingsScreenStateFactory.create(sections, object : SettingsValueReader {
            override fun getBoolean(item: SettingsItem) = checked
            override fun getInt(item: SettingsItem) = 0
            override fun getString(item: SettingsItem) = ""
            override fun getText(item: SettingsItem) = ""
        }, "Open")

        composeRule.runOnUiThread {
            composeRule.activity.setContentView(renderer.createRootView())
            renderer.setContent(state(false), 0, "Test profile")
        }
        val rowTag = SettingsScreenRenderer.ROW_TEST_TAG_PREFIX + item.key
        val row = composeRule.onNodeWithTag(rowTag)
        val toggle = composeRule.onNode(
            isToggleable() and hasAnyAncestor(hasTestTag(rowTag)),
            useUnmergedTree = true,
        )
        try {
            toggle.assertIsOff()
            row.performClick()
            composeRule.runOnIdle { assertEquals(listOf(item.key to true), changes) }

            // A new state updates the control without emitting a user intent.
            composeRule.runOnUiThread { renderer.updateState(state(true), "Updated profile") }
            toggle.assertIsOn()
            composeRule.runOnUiThread { renderer.updateState(state(false), "Updated profile") }
            toggle.assertIsOff()
            composeRule.runOnIdle { assertEquals(1, changes.size) }

            // Even a click already queued before teardown cannot reach the listener.
            // Capture the same callback as the switch. Compose's OnClick semantics also play
            // a sound and require a still-attached modifier node.
            val queuedClick = renderer.switchAction(item.key)
            composeRule.runOnUiThread {
                renderer.destroy()
                queuedClick(true)
                assertEquals(1, changes.size)
            }
            row.assertDoesNotExist()
        } finally {
            composeRule.runOnUiThread { renderer.destroy() }
        }
    }
}
