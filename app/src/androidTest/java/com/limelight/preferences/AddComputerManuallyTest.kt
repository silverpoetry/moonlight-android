package com.limelight.preferences

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class AddComputerManuallyTest {
    @get:Rule
    val rule = createAndroidComposeRule<AddComputerManually>()

    @Test
    fun keepsAddressInOrderAcrossHardwareAndImeInput() {
        val field = rule.onNode(hasSetTextAction())
        field.performClick()
        rule.waitForIdle()
        // A single semantics replacement doesn't exercise rapid physical key events.
        for (address in listOf("10.0.2.2", "192.168.3.79", "office.example.org")) {
            InstrumentationRegistry.getInstrumentation().sendStringSync(address)
            field.assertTextEquals(address)
            field.performTextClearance()
        }
        field.performTextInput("192。168．1。2：47989")
        field.assertTextEquals("192.168.1.2:47989")
        field.performTextClearance()
        field.performTextInput("[2001:db8::1]:47989")
        field.assertTextEquals("[2001:db8::1]:47989")
    }
}
