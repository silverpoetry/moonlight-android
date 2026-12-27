package com.limelight

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import com.limelight.computers.model.*
import com.limelight.computers.model.HostConnectionState.PairingStatus
import com.limelight.computers.model.HostConnectionState.Reachability
import com.limelight.nvstream.http.NvApp
import com.limelight.preferences.InterfaceOptions
import com.limelight.settings.android.InterfaceStyle
import com.limelight.settings.android.InterfaceStyleStore
import com.limelight.ui.compose.apps.ApplicationScreenRenderer
import com.limelight.ui.compose.components.HomeNavigation
import com.limelight.ui.compose.hosts.HostScreenRenderer
import com.limelight.ui.compose.hosts.HostListState
import com.limelight.ui.compose.hosts.HostScreen
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun navigationAndAppearanceKeepTheSelectedPage() {
        val store = InterfaceStyleStore(rule.activity)
        val before = store.current
        try {
            rule.runOnUiThread { store.update(InterfaceStyle()) }
            rule.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot {
                        HomeNavigation({ Text("Host content") }, { InterfaceOptions() }, { Text("About content") })
                    }
                }
            }
            rule.onNodeWithTag("home.glass").assertIsDisplayed()
            rule.onNodeWithText("Host content").assertIsDisplayed()
            rule.onNodeWithContentDescription(rule.activity.getString(R.string.settings_title)).performClick()
            rule.onNodeWithTag("interface.floating").assertIsDisplayed().performClick()
            rule.onNodeWithTag("home.fixed").assertIsDisplayed()
            rule.onNodeWithTag("interface.blur").performClick()
            rule.runOnIdle {
                assertEquals(InterfaceStyle(floating = false, blur = false), InterfaceStyleStore(rule.activity).current)
            }
            rule.onNodeWithTag("interface.floating").performClick()
            rule.onNodeWithTag("home.glass").assertIsDisplayed()
            rule.onNodeWithTag("interface.style").performClick()
            rule.onNodeWithText("Material 3").performClick()
            rule.onNodeWithTag("home.material").assertIsDisplayed()
            rule.onNodeWithText("Miuix").performClick()
            rule.onNodeWithTag("home.glass").assertIsDisplayed()
            rule.onNodeWithTag("home.pager").performTouchInput { swipeLeft() }
            rule.onNodeWithText("About content").assertIsDisplayed()
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.onNodeWithText("Host content").assertIsDisplayed()
        } finally {
            rule.runOnUiThread { store.update(before) }
        }
    }

    private fun host(
        key: String,
        name: String,
        address: String,
        reachability: Reachability = Reachability.ONLINE,
        pairing: PairingStatus = PairingStatus.PAIRED,
        running: Int = 0,
        port: Int = 47989,
    ): HostRuntimeSnapshot {
        val id = HostId.of(key)
        val route = HostEndpoint(HostEndpoint.Kind.MANUAL, address, port)
        return HostRuntimeSnapshot(
            PersistedHost(HostRecord(HostIdentity(id, name, null), listOf(route), null), null),
            HostConnectionState(id, reachability, pairing, route, 47984, running), null, false,
        )
    }

    private class Events : HostScreenRenderer.Listener {
        val calls = mutableListOf<String>()
        override fun onRefreshRequested() { calls += "refresh" }
        override fun onAddComputerRequested() { calls += "add" }
        override fun onStreamRequested(host: HostRuntimeSnapshot) { calls += "stream " + host.record.identity.id.value }
        override fun onAppsRequested(host: HostRuntimeSnapshot) { calls += "apps " + host.record.identity.id.value }
        override fun onHostMenuRequested(host: HostRuntimeSnapshot) { calls += "menu " + host.record.identity.id.value }
    }

    @Test
    fun hostActionsUseTheBoundHost() {
        val studio = host("studio", "Studio", "192.0.2.1", running = 7)
        val events = Events()
        val state = mutableStateOf(HostListState("Moonlight", listOf(studio), initializationFailed = true))
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot { HostScreen(state.value, events) }
            }
        }
        rule.onNodeWithTag("host.row.studio").assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.host_initialization_failed)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.host_retry)).performClick()
        rule.runOnIdle { state.value = state.value.copy(initializationFailed = false) }
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.host_refresh)).performClick()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.title_add_pc).trim()).performClick()
        rule.onNodeWithText("Studio", useUnmergedTree = true).performTouchInput { click() }
        rule.onNodeWithTag("host.primary.studio").performTouchInput { click() }
        rule.onNodeWithTag("host.apps.studio").performTouchInput { click() }
        rule.onNodeWithTag("host.menu.studio").performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(listOf("refresh", "refresh", "add", "stream studio", "stream studio", "apps studio", "menu studio"),
                events.calls)
        }
    }

    @Test
    fun hostCardHasExactlyTheMaterialFieldsAndActionsInBothStyles() {
        val store = InterfaceStyleStore(rule.activity)
        val before = store.current
        val events = Events()
        val state = mutableStateOf(HostListState("Moonlight"))
        fun text(id: Int) = rule.activity.getString(id).trim()
        val device = host("desk", "Office", "192.0.2.1")
        try {
            rule.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot { HostScreen(state.value, events) }
                }
            }
            fun verify(snapshot: HostRuntimeSnapshot, recent: Boolean, status: Int, action: Int) {
                val online = snapshot.connectionState.reachability == Reachability.ONLINE
                val endpoint = if (online) "192.0.2.1" else text(R.string.host_active_endpoint_pending)
                val expected = listOf("Office", text(status), text(R.string.host_active_endpoint),
                    endpoint, text(action), text(R.string.host_action_apps))
                rule.runOnIdle {
                    state.value = HostListState("Moonlight", listOf(snapshot),
                        resumableHosts = if (recent) setOf("desk") else emptySet())
                }
                for (mi in listOf(true, false)) {
                    rule.runOnUiThread { store.update(before.copy(miuix = mi)) }
                    val row = hasTestTag("host.row.desk")
                    val children = row or hasAnyAncestor(row)
                    val strings = rule.onAllNodes(children and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
                        useUnmergedTree = true).fetchSemanticsNodes()
                        .flatMap { it.config[SemanticsProperties.Text] }.map { it.text }
                    assertEquals("miuix=$mi", expected, strings)
                    rule.onAllNodes(children and hasClickAction(), useUnmergedTree = true).assertCountEquals(4)
                    val primary = rule.onNodeWithTag("host.primary.desk").assertTextEquals(text(action))
                    if (action == R.string.host_checking) primary.assertIsNotEnabled() else primary.assertIsEnabled()
                    rule.onNodeWithTag("host.apps.desk").assertTextEquals(text(R.string.host_action_apps)).assertIsEnabled()
                    rule.onNodeWithTag("host.menu.desk").assertContentDescriptionEquals(text(R.string.host_options))
                    if (mi) {
                        rule.onNodeWithTag("host.menu.desk").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                    }
                    if (snapshot === device && !recent) {
                        rule.onNodeWithText(endpoint, useUnmergedTree = true).performTouchInput { click() }
                        primary.performClick()
                        rule.onNodeWithTag("host.apps.desk").performClick()
                        rule.onNodeWithTag("host.menu.desk").performClick()
                        rule.runOnIdle {
                            assertEquals(listOf("stream desk", "stream desk", "apps desk", "menu desk"), events.calls)
                            events.calls.clear()
                        }
                    }
                }
            }
            verify(device, false, R.string.pcview_menu_header_online, R.string.host_action_stream)
            verify(device, true, R.string.pcview_menu_header_online, R.string.applist_menu_resume)
            verify(host("desk", "Office", "192.0.2.1", running = 9), false,
                R.string.pcview_menu_header_online, R.string.applist_menu_resume)
            verify(host("desk", "Office", "192.0.2.1", pairing = PairingStatus.NOT_PAIRED), true,
                R.string.pcview_menu_header_online, R.string.pcview_menu_pair_pc)
            verify(device.withReachability(Reachability.OFFLINE), true,
                R.string.pcview_menu_header_offline, R.string.host_check_again)
            verify(device.withReachability(Reachability.UNKNOWN), true,
                R.string.pcview_menu_header_unknown, R.string.host_checking)
        } finally {
            rule.runOnUiThread { store.update(before) }
        }
    }

    @Test
    fun recentSessionOnlyChangesTheActionAndNeverReordersHosts() = checkHostOrder(miuix = true)

    @Test
    fun materialUsesTheSameOrderAndSessionActions() = checkHostOrder(miuix = false)

    private fun checkHostOrder(miuix: Boolean) {
        val store = InterfaceStyleStore(rule.activity)
        val before = store.current
        try {
            rule.runOnUiThread { store.update(InterfaceStyle(miuix = miuix)) }
            val devices = listOf(
                host("home", "客厅电脑", "192.168.1.35"),
                host("work", "工作站", "work.example.com", port = 17989),
                host("laptop", "Notebook Pro", "192.168.1.58", pairing = PairingStatus.NOT_PAIRED),
                host("mini", "Mini PC", "mini.example.com", reachability = Reachability.OFFLINE),
            )
            val list = HostListState("Moonlight", devices, resumableHosts = setOf("work"))
            rule.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot { HomeNavigation({ HostScreen(list, null) }, {}, {}) }
                }
            }
            val rows = rule.onAllNodes(SemanticsMatcher("host rows") {
                it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("host.row.")
            }, useUnmergedTree = true)
            rows.onFirst().assert(hasTestTag("host.row.home")).assertIsDisplayed()
            rule.onNodeWithTag("host.primary.home").assertTextEquals(rule.activity.getString(R.string.host_action_stream).trim())
            rule.onNodeWithTag("hosts.list").performScrollToKey("work")
            rule.onNodeWithTag("host.primary.work").assertTextEquals(rule.activity.getString(R.string.applist_menu_resume).trim())
            rule.onNodeWithText("work.example.com:17989", useUnmergedTree = true).assertIsDisplayed()
            rule.onNodeWithTag("hosts.list").performScrollToKey("laptop")
            rule.onNodeWithTag("host.apps.laptop").assertIsDisplayed()
            rule.onNodeWithTag("hosts.list").performScrollToKey("mini")
            rule.onNodeWithTag("host.apps.mini").assertIsDisplayed()
            rule.onNodeWithTag("host.primary.mini").assertTextEquals(rule.activity.getString(R.string.host_check_again).trim())
        } finally {
            rule.runOnUiThread { store.update(before) }
        }
    }

    @Test
    fun activeIpv6AddressIsNeverReplacedByAnOfflineRoute() {
        val device = host("routes", "Studio", "2001:db8:31:25:eeff:142:0:2", port = 17989)
        val state = mutableStateOf(device)
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot { HostScreen(HostListState("Moonlight", listOf(state.value)), null) }
            }
        }
        val address = rule.onNodeWithText("[2001:db8:31:25:eeff:142:0:2]:17989", useUnmergedTree = true)
        address.assertIsDisplayed()
        rule.runOnIdle { state.value = device.withReachability(Reachability.OFFLINE) }
        address.assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.host_active_endpoint_pending),
            useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun interfaceScaleFollowsSystemFontScaleAndPersistsAcrossStyles() {
        val store = InterfaceStyleStore(rule.activity)
        val before = store.current
        var outer = Density(1f)
        var inner = Density(1f)
        try {
            rule.runOnUiThread { store.update(InterfaceStyle()) }
            rule.setContent {
                outer = LocalDensity.current
                MoonlightThemeFromSettings {
                    inner = LocalDensity.current
                    MoonlightPageRoot { InterfaceOptions() }
                }
            }
            fun change(target: Int) {
                rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress), useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.SetProgress) { it(target.toFloat()) }
                rule.runOnIdle {
                    assertEquals(target, InterfaceStyleStore(rule.activity).current.scalePercent)
                    assertEquals(outer.fontScale, inner.fontScale)
                    assertEquals(outer.density * target / 100f, inner.density, .001f)
                }
            }
            change(110)
            rule.onNodeWithTag("interface.style").performClick()
            rule.onNodeWithText("Material 3").performClick()
            rule.onNodeWithText(rule.activity.getString(R.string.interface_scale_value, 110), useUnmergedTree = true)
                .assertExists()
            change(90)
            rule.onNodeWithText("Miuix").performClick()
            rule.runOnIdle { assertEquals(90, InterfaceStyleStore(rule.activity).current.scalePercent) }
            change(100)
        } finally {
            rule.runOnUiThread { store.update(before) }
        }
    }

    @Test
    fun floatingTabsMoveOnlyThePillAndKeepEveryLabelAndSymbolVisible() {
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot { HomeNavigation({}, {}, {}) }
            }
        }
        val hosts = rule.onNodeWithContentDescription(rule.activity.getString(R.string.nav_hosts).trim())
        val settings = rule.onNodeWithContentDescription(rule.activity.getString(R.string.settings_title).trim())
        val about = rule.onNodeWithContentDescription(rule.activity.getString(R.string.nav_about).trim())
        fun checkSelection(active: SemanticsNodeInteraction, inactive: SemanticsNodeInteraction) {
            val current = active.assertIsSelected().captureToImage().toPixelMap()
            val other = inactive.assertIsNotSelected().captureToImage().toPixelMap()
            // Sample beside the glyph, inside the indicator and away from the glass rim.
            val fill = current[current.width / 8, current.height / 3]
            val rest = other[other.width / 8, other.height / 3]
            val light = rest.green > .5f
            val difference = if (light) rest.green - fill.green else fill.green - rest.green
            assertTrue("Indicator must stand out from the glass: $fill / $rest", difference > .035f)
            assertEquals(fill.green, fill.red, .02f)
            assertEquals(fill.green, fill.blue, .02f)
            checkForeground(current, other, light, floating = true)
            checkForeground(current, about.assertIsNotSelected().captureToImage().toPixelMap(), light, floating = true)
        }

        val store = InterfaceStyleStore(rule.activity)
        val original = store.current
        try {
            rule.runOnUiThread { store.update(InterfaceStyle()) }
            checkSelection(hosts, settings)
            settings.performClick()
            checkSelection(settings, hosts)
            rule.runOnUiThread { store.update(InterfaceStyle(blur = false)) }
            checkSelection(settings, hosts)
            rule.runOnUiThread { store.update(InterfaceStyle(floating = false)) }
            val current = rule.onNodeWithText(rule.activity.getString(R.string.settings_title).trim())
                .assertIsSelected().captureToImage().toPixelMap()
            val other = rule.onNodeWithText(rule.activity.getString(R.string.nav_hosts).trim())
                .assertIsNotSelected().captureToImage().toPixelMap()
            checkForeground(current, other, current[2, 2].green > .5f, floating = false)
        } finally {
            rule.runOnUiThread { store.update(original) }
        }
    }

    private fun checkForeground(current: PixelMap, other: PixelMap, light: Boolean, floating: Boolean) {
        // Check the symbol and caption independently, including the no-blur and fixed bars.
        fun ink(map: PixelMap, caption: Boolean): Float {
            val split = map.height * 3 / 5
            val rows = if (caption) split until map.height else 0 until split
            return rows.maxOf { y ->
                (0 until map.width).maxOf { x ->
                    val color = map[x, y]
                    if (light) 1f - maxOf(color.red, color.green, color.blue)
                    else minOf(color.red, color.green, color.blue)
                }
            }
        }
        for (caption in listOf(false, true)) {
            val selected = ink(current, caption)
            val inactive = ink(other, caption)
            assertTrue("Selected tab too faint: $selected, caption=$caption", selected > .78f)
            if (floating) {
                assertEquals("Glass tabs must have equal foreground, caption=$caption", selected, inactive, .09f)
            } else {
                assertTrue("Fixed inactive tab contrast: $inactive", inactive in 0.32f..0.66f)
            }
        }
    }

    @Test
    fun miuixResumeKeepsTheAccentOnTheIconAndTheLabelNeutral() {
        val store = InterfaceStyleStore(rule.activity)
        val original = store.current
        val pc = host("desk", "Desk", "192.0.2.1", running = 9)
        try {
            rule.runOnUiThread { store.update(InterfaceStyle()) }
            rule.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot { HostScreen(HostListState("Moonlight", listOf(pc)), null) }
                }
            }
            val label = rule.activity.getString(R.string.applist_menu_resume).trim()
            val button = rule.onNodeWithTag("host.primary.desk").assertTextEquals(label)
            val text = rule.onNodeWithText(label, useUnmergedTree = true).captureToImage().toPixelMap()
            val pixels = button.captureToImage().toPixelMap()
            fun PixelMap.anyPixel(matches: (Color) -> Boolean) =
                (0 until height).any { y -> (0 until width).any { x -> matches(this[x, y]) } }
            val blue = { color: Color -> color.blue - color.red > .45f }
            assertTrue("Missing blue play icon", pixels.anyPixel(blue))
            assertTrue("The caption must not inherit the icon tint", !text.anyPixel(blue))
            val light = text[0, 0].green > .5f
            assertTrue("Missing high contrast label", text.anyPixel {
                if (light) maxOf(it.red, it.green, it.blue) < .1f else minOf(it.red, it.green, it.blue) > .85f
            })
        } finally {
            rule.runOnUiThread { store.update(original) }
        }
    }

    @Test
    fun wideHostCardsKeepMaterialWidthsRegardlessOfCount() {
        val store = InterfaceStyleStore(rule.activity)
        val before = store.current
        val devices = List(4) { host("pc$it", "Desk $it", "192.0.2.${it + 1}") }
        val state = mutableStateOf(HostListState("Moonlight", devices.take(1)))
        try {
            rule.runOnUiThread { store.update(InterfaceStyle()) }
            rule.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot { HomeNavigation({ HostScreen(state.value, null) }, {}, {}) }
                }
            }
            fun width() = rule.onNodeWithTag("host.row.pc0").getUnclippedBoundsInRoot().let { it.right - it.left }
            val single = width()
            rule.runOnIdle { state.value = state.value.copy(hosts = devices) }
            assertEquals(single, width())
            val viewport = rule.onNodeWithTag("hosts.list").getUnclippedBoundsInRoot()
            if (viewport.right - viewport.left >= 600.dp) {
                rule.runOnIdle { store.update(InterfaceStyle(miuix = false)) }
                rule.onNodeWithTag("mi.topBar").assertDoesNotExist()
                assertEquals(single.value, width().value, 1f)
            }
        } finally {
            rule.runOnUiThread { store.update(before) }
        }
    }

    @Test
    fun miuixFirstRowStaysNearTitleAndLastRowClearsTheFloatingBar() {
        val store = InterfaceStyleStore(rule.activity)
        val original = store.current
        val devices = List(12) { host("pc$it", "Desk $it", "192.0.2.${it + 1}") }
        val list = mutableStateOf(HostListState("Moonlight", devices.take(1)))
        try {
            rule.runOnUiThread { store.update(InterfaceStyle()) }
            rule.setContent {
                MoonlightThemeFromSettings {
                    MoonlightPageRoot { HomeNavigation({ HostScreen(list.value, null) }, {}, {}) }
                }
            }
            fun top() = rule.onNodeWithTag("host.row.pc0").fetchSemanticsNode().boundsInRoot.top
            fun assertTopActions() {
                fun bounds(id: Int) = rule.onNodeWithContentDescription(rule.activity.getString(id).trim())
                    .assertIsDisplayed().getUnclippedBoundsInRoot()
                val refresh = bounds(R.string.host_refresh)
                val add = bounds(R.string.title_add_pc)
                val gap = maxOf(refresh.left - add.right, add.left - refresh.right)
                assertTrue("Independent glass actions should not touch ($gap)", gap >= 11.dp)
                assertEquals(refresh.top.value, add.top.value, 1f)
            }
            assertTopActions()
            val first = top()
            val header = rule.onNodeWithTag("mi.topBar").getUnclippedBoundsInRoot()
            val gap = rule.onNodeWithTag("host.row.pc0").getUnclippedBoundsInRoot().top - header.bottom
            assertTrue("The expanded title owns the gap above the grid ($gap)", gap in 11.dp..13.dp)
            val grid = rule.onNodeWithTag("hosts.list")
            val bottom = rule.onNodeWithTag("home.glass")
            for (count in listOf(3, devices.size)) {
                rule.runOnIdle { list.value = list.value.copy(hosts = devices.take(count)) }
                assertEquals("Host count must not move the first row", first, top(), 1f)
            }
            grid.performScrollToKey("pc11")
            assertTopActions()
            val barTop = bottom.fetchSemanticsNode().boundsInRoot.top
            for (tag in listOf("host.primary.pc11", "host.apps.pc11")) {
                val action = rule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue("Last action must scroll above the floating bar", action.bottom <= barTop)
            }
        } finally {
            rule.runOnUiThread { store.update(original) }
        }
    }

    @Test
    fun floatingNavigationLeavesContentOutsideTheCapsuleUntinted() {
        val background = Color(0xFF6453DD)
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot {
                    HomeNavigation({ Box(Modifier.fillMaxSize().background(background)) }, {}, {})
                }
            }
        }
        val bar = rule.onNodeWithTag("home.glass").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        val y = bar.center.y.toInt()
        assertEquals(background.toArgb(), pixels[4, y].toArgb())
        assertEquals(background.toArgb(), pixels[pixels.width - 5, y].toArgb())
    }

    @Test
    fun appSearchPreservesIdentityWhenTheRunningAppChanges() {
        val apps = (1..8).map { AppView.AppObject(NvApp("Desktop $it", it, false)) }
        val events = mutableListOf<Int>()
        val renderer = ApplicationScreenRenderer(rule.activity, object : ApplicationScreenRenderer.Listener {
            override fun onBackRequested() = Unit
            override fun onRefreshRequested() = Unit
            override fun onAppRequested(app: AppView.AppObject) { events += app.app.appId }
            override fun onAppMenuRequested(app: AppView.AppObject, artwork: android.graphics.Bitmap?) {
                events += -app.app.appId
            }
        })
        rule.setContent {
            AndroidView(factory = {
                renderer.updateTitle("Studio")
                renderer.updateApps(null, apps)
                renderer.createRootView()
            })
        }
        rule.onNode(hasSetTextAction()).performTextInput("Desktop 7")
        rule.onNodeWithTag("app.1").assertDoesNotExist()
        rule.runOnUiThread {
            apps[6].isRunning = true
            renderer.updateApps(null, apps)
        }
        rule.onNodeWithText(rule.activity.getString(R.string.applist_menu_status_running)).assertExists()
        rule.onNodeWithTag("app.7").performClick()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.host_options)).performClick()
        rule.runOnIdle { assertEquals(listOf(7, -7), events) }
    }
}
