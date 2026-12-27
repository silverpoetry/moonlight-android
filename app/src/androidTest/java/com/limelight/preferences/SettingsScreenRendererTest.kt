package com.limelight.preferences

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.limelight.settings.android.InterfaceStyle
import com.limelight.settings.android.InterfaceStyleStore
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Tests the real Compose presentation and its listener lifecycle. */
class SettingsScreenRendererTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun returningFromWideLayoutAndMaterialKeepsTheCompactListAndTitleTogether() {
        val renderer = SettingsScreenRenderer(composeRule.activity, null)
        val store = InterfaceStyleStore(composeRule.activity)
        val original = store.current
        val wide = mutableStateOf(false)
        val settings = SettingsScreenStateFactory.create(
            SettingsRegistry.load(composeRule.activity).also { SettingsScreenModel(it).linkDependencyDefaults() },
            object : SettingsValueReader {
                override fun getBoolean(item: SettingsItem) = false
                override fun getInt(item: SettingsItem) = 0
                override fun getString(item: SettingsItem) = ""
                override fun getText(item: SettingsItem) = ""
            }, "Open",
        )
        try {
            composeRule.runOnUiThread {
                store.update(InterfaceStyle())
                renderer.setContent(settings, SettingsScreenRenderer.FEATURED_SECTION_INDEX, "720p")
            }
            composeRule.setContent {
                val window = LocalWindowInfo.current
                val width = with(LocalDensity.current) { (if (wide.value) 960.dp else 390.dp).roundToPx() }
                val size = IntSize(width, window.containerSize.height)
                val resized = object : WindowInfo by window {
                    override val containerSize = size
                }
                CompositionLocalProvider(LocalWindowInfo provides resized) {
                    MoonlightThemeFromSettings { MoonlightPageRoot { renderer.EmbeddedSettings() } }
                }
            }
            val root = composeRule.onNodeWithTag(SettingsScreenRenderer.ROOT_TEST_TAG)
            val rail = composeRule.onNodeWithTag(SettingsScreenRenderer.RAIL_TEST_TAG)
            val category = composeRule.onNodeWithTag(SettingsScreenRenderer.SECTION_CARD_TEST_TAG_PREFIX + "section_video_display")
            fun barHeight() = composeRule.onNodeWithTag("mi.topBar").fetchSemanticsNode().boundsInRoot.height
            val expanded = barHeight()
            root.performScrollToIndex(2)
            val compact = barHeight()
            val position = category.fetchSemanticsNode().positionInRoot.y
            assertTrue(compact < expanded)
            composeRule.runOnIdle { wide.value = true }
            val featured = composeRule.onNodeWithTag(SettingsScreenRenderer.SECTION_CARD_TEST_TAG_PREFIX + "featured")
            assertEquals(
                featured.fetchSemanticsNode().boundsInRoot.bottom,
                category.fetchSemanticsNode().boundsInRoot.top,
                1f,
            )
            fun checkRailColors(featuredSelected: Boolean) {
                val selected = if (featuredSelected) featured else category
                val inactive = if (featuredSelected) category else featured
                val current = selected.assertIsSelected().captureToImage().toPixelMap()
                val other = inactive.assertIsNotSelected().captureToImage().toPixelMap()
                val fill = current[3, current.height / 2]
                val card = other[3, other.height / 2]
                val expected = if (card.green > .5f) 235f / 255f else 63f / 255f
                assertEquals(expected, fill.red, .01f)
                assertEquals(expected, fill.green, .01f)
                assertEquals(expected, fill.blue, .01f)
            }
            checkRailColors(featuredSelected = true)
            composeRule.runOnIdle {
                renderer.setContent(settings, settings.sections.indexOfFirst { it.id == "section_video_display" }, "720p", false)
            }
            checkRailColors(featuredSelected = false)
            rail.performScrollToIndex(2)
            composeRule.runOnIdle { wide.value = false }
            rail.assertDoesNotExist()
            assertEquals(compact, barHeight(), 1f)
            assertEquals(position, category.fetchSemanticsNode().positionInRoot.y, 1f)
            composeRule.runOnIdle { store.update(InterfaceStyle(miuix = false)) }
            composeRule.onNodeWithTag("mi.topBar").assertDoesNotExist()
            root.performScrollToIndex(0)
            composeRule.runOnIdle { store.update(InterfaceStyle()) }
            assertEquals(compact, barHeight(), 1f)
            assertEquals(position, category.fetchSemanticsNode().positionInRoot.y, 1f)
        } finally {
            composeRule.runOnUiThread {
                renderer.destroy()
                store.update(original)
            }
        }
    }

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
            override fun onSectionRequested(sectionIndex: Int, inRail: Boolean) = Unit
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
