package com.limelight

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.limelight.stream.launch.RecentStreamSession
import com.limelight.ui.compose.apps.ApplicationScreenRenderer
import com.limelight.ui.compose.components.HomeNavigation
import com.limelight.ui.compose.hosts.HostScreenRenderer
import com.limelight.ui.compose.hosts.MiuixHosts
import com.limelight.ui.compose.theme.MoonlightPageRoot
import com.limelight.ui.compose.theme.MoonlightThemeFromSettings
import org.junit.Assert.assertEquals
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

    @Test
    fun hostActionsUseTheBoundHost() {
        val id = HostId.of("host-test")
        val address = HostEndpoint(HostEndpoint.Kind.MANUAL, "192.0.2.1", 47989)
        val host = HostRuntimeSnapshot(
            PersistedHost(HostRecord(HostIdentity(id, "Studio", null), listOf(address), null), null),
            HostConnectionState(id, HostConnectionState.Reachability.ONLINE,
                HostConnectionState.PairingStatus.PAIRED, address, 47984, 7), null, false,
        )
        val events = mutableListOf<String>()
        val failed = androidx.compose.runtime.mutableStateOf(true)
        val listener = object : HostScreenRenderer.Listener {
            override fun onRefreshRequested() { events += "refresh" }
            override fun onAddComputerRequested() { events += "add" }
            override fun onStreamRequested(host: HostRuntimeSnapshot) { events += "stream " + host.record.identity.id.value }
            override fun onAppsRequested(host: HostRuntimeSnapshot) { events += "apps " + host.record.identity.id.value }
            override fun onHostMenuRequested(host: HostRuntimeSnapshot) { events += "menu " + host.record.identity.id.value }
        }
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot {
                    MiuixHosts("Moonlight", listOf(host), false,
                        mapOf("host-test" to RecentStreamSession("Previous", 8, false)),
                        listener, { R.string.pcview_menu_header_online }, initializationFailed = failed.value)
                }
            }
        }
        fun tap(id: Int) = rule.onNodeWithContentDescription(rule.activity.getString(id)).performClick()
        rule.onNodeWithTag("host.row.host-test").assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.host_initialization_failed)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.host_retry)).performClick()
        rule.runOnIdle {
            assertEquals(listOf("refresh"), events)
            events.clear()
            failed.value = false
        }
        tap(R.string.host_refresh)
        tap(R.string.host_add)
        rule.onNodeWithText("192.0.2.1").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.host_active_endpoint)).assertIsDisplayed()
        rule.onNodeWithText("Previous", substring = true).assertDoesNotExist()
        val route = rule.onNodeWithTag("host.address.host-test")
        route.performTouchInput { click() }
        rule.onNodeWithText("47989").assertIsDisplayed()
        rule.onNodeWithText("47984").assertIsDisplayed()
        route.performClick()
        rule.onNodeWithText("47989").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf("refresh", "add"), events) }
        rule.onNodeWithTag("host.session.host-test").assertHasClickAction().performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("refresh", "add", "stream host-test"), events) }
        rule.onNodeWithText("Studio", useUnmergedTree = true).performTouchInput { click() }
        rule.runOnIdle { assertEquals(listOf("refresh", "add", "stream host-test", "stream host-test"), events) }
        rule.onNodeWithText(rule.activity.getString(R.string.host_action_apps).trim()).performClick()
        tap(R.string.host_options)
        rule.onNodeWithText("Studio", useUnmergedTree = true).performTouchInput { longClick() }
        rule.runOnIdle { assertEquals(listOf("refresh", "add", "stream host-test", "stream host-test",
            "apps host-test", "menu host-test", "menu host-test"), events) }
    }

    @Test
    fun onlyARecordedSessionMovesToTheFront() {
        fun host(key: String): HostRuntimeSnapshot {
            val id = HostId.of(key)
            val address = HostEndpoint(HostEndpoint.Kind.MANUAL, "192.0.2.1", 47989)
            return HostRuntimeSnapshot(
                PersistedHost(HostRecord(HostIdentity(id, key, null), listOf(address), null), null),
                HostConnectionState(id, HostConnectionState.Reachability.ONLINE,
                    HostConnectionState.PairingStatus.PAIRED, address, 47984, 0), null, false,
            )
        }
        val devices = listOf(host("office"), host("home"))
        val last = androidx.compose.runtime.mutableStateOf<String?>(null)
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot {
                    MiuixHosts("Moonlight", devices, false, mapOf("home" to RecentStreamSession("Desktop", 1, false)),
                        null, { R.string.pcview_menu_header_online }, last.value)
                }
            }
        }
        rule.onNodeWithTag("host.row.office").assertExists()
        rule.onNodeWithTag("host.row.home").assertExists()
        rule.runOnIdle { last.value = "home" }
        rule.onNodeWithTag("host.featured.home").assertIsDisplayed()
        rule.onNodeWithText("Desktop", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("host.row.home").assertDoesNotExist()
        rule.onNodeWithTag("host.row.office").assertExists()
        rule.runOnIdle { last.value = "office" }
        rule.onNodeWithTag("host.featured.office").assertDoesNotExist()
    }

    @Test
    fun lastSessionAndOtherDevicesShowIndependentActions() {
        fun host(key: String, name: String, online: Boolean = true, paired: Boolean = true, app: Int = 0): HostRuntimeSnapshot {
            val id = HostId.of(key)
            val address = when (key) {
                "work" -> HostEndpoint(HostEndpoint.Kind.MANUAL, "work.example.com", 17989)
                "home" -> HostEndpoint(HostEndpoint.Kind.LOCAL_IPV4, "192.168.1.35", 47989)
                "laptop" -> HostEndpoint(HostEndpoint.Kind.LOCAL_IPV4, "192.168.1.58", 47989)
                else -> HostEndpoint(HostEndpoint.Kind.MANUAL, "mini.example.com", 47989)
            }
            return HostRuntimeSnapshot(
                PersistedHost(HostRecord(HostIdentity(id, name, null), listOf(address), null), null),
                HostConnectionState(id, if (online) Reachability.ONLINE else Reachability.OFFLINE,
                    if (paired) PairingStatus.PAIRED else PairingStatus.NOT_PAIRED,
                    address.takeIf { online }, 47984, app), null, false,
            )
        }
        val devices = listOf(
            host("home", "客厅电脑"), host("work", "工作站", app = 7),
            host("laptop", "Notebook Pro", paired = false), host("mini", "Mini PC", online = false),
        )
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot {
                    HomeNavigation({
                        MiuixHosts("Moonlight", devices, false, mapOf("work" to RecentStreamSession("桌面", 7, false)),
                            null, { if (it.reachability == Reachability.OFFLINE) R.string.pcview_menu_header_offline
                                else R.string.pcview_menu_header_online }, "work")
                    }, {}, {})
                }
            }
        }
        rule.onNodeWithTag("host.featured.work").assertIsDisplayed()
        rule.onNodeWithText("桌面", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("host.row.work").assertDoesNotExist()
        rule.onNodeWithText("work.example.com:17989").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.host_running_title)).assertIsDisplayed()
        val appsLabel = rule.activity.getString(R.string.host_action_apps).trim()
        val apps = hasText(appsLabel) or hasContentDescription(appsLabel)
        rule.onNode(apps and hasAnyAncestor(hasTestTag("host.featured.work"))).assertExists()
        rule.onNodeWithTag("hosts.list").performScrollToKey("host:home")
        rule.onNodeWithTag("host.row.home").assertIsDisplayed()
        rule.onNodeWithText("192.168.1.35").assertIsDisplayed()
        rule.onNode(apps and hasAnyAncestor(hasTestTag("host.row.home"))).assertExists()
        rule.onNodeWithTag("hosts.list").performScrollToKey("host:laptop")
        rule.onNodeWithText(rule.activity.getString(R.string.host_unpaired), substring = true).assertExists()
        rule.onNodeWithTag("hosts.list").performScrollToKey("host:mini")
        rule.onNodeWithText(rule.activity.getString(R.string.pcview_menu_header_offline)).assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.host_saved_endpoint)).assertIsDisplayed()
        rule.onNodeWithText("mini.example.com").assertIsDisplayed()
        val retry = hasContentDescription(rule.activity.getString(R.string.host_check_again))
        rule.onNode(retry and hasAnyAncestor(hasTestTag("host.row.mini"))).assertExists()
    }

    @Test
    fun activeRouteAndRunningAppReplaceStoredDetailsWithoutLeakingStaleNames() {
        val id = HostId.of("routes")
        val saved = HostEndpoint(HostEndpoint.Kind.MANUAL, "studio.example.com", 47989)
        val route = HostEndpoint(HostEndpoint.Kind.LOCAL_IPV6, "2001:db8:31:25:eeff:142:0:2", 17989)
        val snapshot = HostRuntimeSnapshot(
            PersistedHost(HostRecord(HostIdentity(id, "Studio", null), listOf(saved, route), null), null),
            HostConnectionState(id, Reachability.ONLINE, PairingStatus.PAIRED, route, 17984, 18),
            """<root status_code="200"><App><AppTitle>Editor</AppTitle><ID>18</ID></App></root>""", false,
        )
        val state = androidx.compose.runtime.mutableStateOf(snapshot)
        rule.setContent {
            MoonlightThemeFromSettings {
                MoonlightPageRoot {
                    MiuixHosts("Moonlight", listOf(state.value), false,
                        mapOf(id.value to RecentStreamSession("Desktop", 17, false)), null,
                        { if (it.reachability == Reachability.ONLINE) R.string.pcview_menu_header_online
                            else R.string.pcview_menu_header_offline })
                }
            }
        }
        rule.waitUntil(4_000) { rule.onAllNodesWithText("Editor").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("[2001:db8:31:25:eeff:142:0:2]:17989").assertIsDisplayed()
        rule.onNodeWithText("studio.example.com").assertDoesNotExist()
        rule.onNodeWithTag("host.address.routes").performClick()
        rule.onNodeWithText("studio.example.com").assertIsDisplayed()
        rule.onNodeWithTag("host.address.routes").performClick()
        rule.onNodeWithText("studio.example.com").assertDoesNotExist()
        rule.onNodeWithText("Desktop").assertDoesNotExist()
        rule.runOnIdle { state.value = snapshot.withReachability(Reachability.OFFLINE) }
        rule.onNodeWithText("Editor").assertDoesNotExist()
        rule.onNodeWithText("studio.example.com").assertIsDisplayed()
        rule.onNodeWithText("Desktop").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.host_last_app)).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.host_active_endpoint)).assertDoesNotExist()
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
