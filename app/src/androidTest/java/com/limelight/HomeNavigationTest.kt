package com.limelight

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import com.limelight.computers.model.*
import com.limelight.nvstream.http.NvApp
import com.limelight.preferences.InterfaceOptions
import com.limelight.settings.android.InterfaceStyle
import com.limelight.settings.android.InterfaceStyleStore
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
                    MiuixHosts("Moonlight", listOf(host), false, emptySet(), listener,
                        { _, _ -> R.string.applist_menu_resume }, { R.string.pcview_menu_header_online })
                }
            }
        }
        fun tap(id: Int) = rule.onNodeWithContentDescription(rule.activity.getString(id)).performClick()
        tap(R.string.host_refresh)
        tap(R.string.host_add)
        rule.onNodeWithText("192.0.2.1").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.applist_menu_resume).trim()).performClick()
        rule.onNodeWithText(rule.activity.getString(R.string.host_action_apps).trim()).performClick()
        tap(R.string.host_options)
        rule.runOnIdle { assertEquals(listOf("refresh", "add", "stream host-test", "apps host-test", "menu host-test"), events) }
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
                    MiuixHosts("Moonlight", devices, false, setOf("home"), null,
                        { _, _ -> R.string.applist_menu_resume }, { R.string.pcview_menu_header_online }, last.value)
                }
            }
        }
        rule.onNodeWithTag("host.row.office").assertExists()
        rule.onNodeWithTag("host.row.home").assertExists()
        rule.runOnIdle { last.value = "home" }
        rule.onNodeWithTag("host.featured.home").assertIsDisplayed()
        rule.onNodeWithTag("host.row.home").assertDoesNotExist()
        rule.onNodeWithTag("host.row.office").assertExists()
        rule.runOnIdle { last.value = "office" }
        rule.onNodeWithTag("host.featured.office").assertDoesNotExist()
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
