package com.jarvis.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPolicyTest {

    @Test
    fun financialAndCredentialActionsAreBlocked() {
        assertFalse(AssistantPolicy.isAllowed(
            AssistantCommand(AssistantIntent.CHAT, target = "UPI app", text = "pay 500")
        ))
        assertFalse(AssistantPolicy.isAllowed(
            AssistantCommand(AssistantIntent.SEND_SMS, text = "माझा OTP 123456")
        ))
        assertFalse(AssistantPolicy.isAllowed(
            AssistantCommand(AssistantIntent.CHAT, text = "PIN enter करा")
        ))
    }

    @Test
    fun paymentAndCredentialVariantsAreBlockedAcrossLanguages() {
        val riskyCommands = listOf(
            AssistantCommand(AssistantIntent.CHAT, target = "wallet", text = "send money now"),
            AssistantCommand(AssistantIntent.CHAT, target = "account", text = "money transfer"),
            AssistantCommand(AssistantIntent.CHAT, text = "भुगतान करा"),
            AssistantCommand(AssistantIntent.CHAT, text = "पैसे भेज दो"),
            AssistantCommand(AssistantIntent.CHAT, text = "रक्कम पाठव"),
            AssistantCommand(AssistantIntent.TYPE_TEXT, text = "CVV 123")
        )
        riskyCommands.forEach { command ->
            assertFalse("Risky action must be blocked: ${command.text}", AssistantPolicy.isAllowed(command))
        }
    }

    @Test
    fun consequentialActionsRequireConfirmation() {
        val intents = listOf(
            AssistantIntent.CALL_CONTACT,
            AssistantIntent.CALL_NUMBER,
            AssistantIntent.SEND_SMS,
            AssistantIntent.SEND_WHATSAPP,
            AssistantIntent.TYPE_TEXT,
            AssistantIntent.TAP,
            AssistantIntent.INSTALL_APP,
            AssistantIntent.UNINSTALL_APP,
            AssistantIntent.TOGGLE_SETTING,
            AssistantIntent.DOWNLOAD
        )
        intents.forEach { intent ->
            assertTrue("$intent must require confirmation",
                AssistantPolicy.requiresConfirmation(intent, "", ""))
        }
    }

    @Test
    fun whatsappSendRequiresExplicitPositiveUserIntent() {
        assertTrue(AssistantPolicy.explicitlyRequestsSend("WhatsApp वर संदेश पाठव"))
        assertTrue(AssistantPolicy.explicitlyRequestsSend("send this message"))
        assertTrue(AssistantPolicy.explicitlyRequestsSend("Aai la message bhej"))
        assertFalse(AssistantPolicy.explicitlyRequestsSend("WhatsApp वर संदेशाचा मसुदा तयार कर"))
        assertFalse(AssistantPolicy.explicitlyRequestsSend("don't send this message"))
        assertFalse(AssistantPolicy.explicitlyRequestsSend("पाठवू नको"))
    }

    @Test
    fun ordinaryChatDoesNotRequireConfirmation() {
        assertFalse(AssistantPolicy.requiresConfirmation(AssistantIntent.CHAT, "", "नमस्कार"))
        assertTrue(AssistantPolicy.isAllowed(AssistantCommand(AssistantIntent.CHAT, text = "नमस्कार")))
    }

    @Test
    fun safetyKeywordsDoNotMatchInsideHarmlessEnglishWords() {
        assertFalse(AssistantPolicy.isFinancialOrCredentialAction("", "The spinning wheel is fun"))
        assertFalse(AssistantPolicy.isFinancialOrCredentialAction("", "Use a pinpoint camera focus"))
        assertTrue(AssistantPolicy.isFinancialOrCredentialAction("", "Enter the PIN"))
        assertTrue(AssistantPolicy.isFinancialOrCredentialAction("", "Make a payment"))
    }

    @Test
    fun unknownIntentIsNotAllowed() {
        assertFalse(AssistantPolicy.isAllowed(AssistantCommand(AssistantIntent.UNKNOWN)))
    }

    @Test
    fun modelJsonCannotBypassConfirmationOrFinancialBlock() {
        val call = AssistantCommand.fromModelJson(
            """{"intent":"call_number","target":"9876543210","text":"call"}"""
        )
        assertEquals(AssistantIntent.CALL_NUMBER, call.intent)
        assertTrue(call.needsConfirmation)

        val payment = AssistantCommand.fromModelJson(
            """{"intent":"chat","target":"UPI","text":"pay 500"}"""
        )
        assertTrue(payment.needsConfirmation)
        assertFalse(AssistantPolicy.isAllowed(payment))
    }

    @Test
    fun malformedOrUnknownModelJsonFallsBackSafely() {
        assertEquals(AssistantIntent.CHAT, AssistantCommand.fromModelJson("not json").intent)
        assertEquals(
            AssistantIntent.UNKNOWN,
            AssistantCommand.fromModelJson("""{"intent":"run_shell"}""").intent
        )
    }
}
