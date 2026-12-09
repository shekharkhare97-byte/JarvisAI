package com.jarvis.ai.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPolicySendIntentTest {
    @Test fun clearEnglishSendCommandsAreAccepted() {
        assertTrue(AssistantPolicy.explicitlyRequestsSend("Send this WhatsApp message"))
        assertTrue(AssistantPolicy.explicitlyRequestsSend("send it"))
    }

    @Test fun MarathiAndRomanMarathiSendCommandsAreAccepted() {
        assertTrue(AssistantPolicy.explicitlyRequestsSend("हा मेसेज पाठव"))
        assertTrue(AssistantPolicy.explicitlyRequestsSend("हा message pathav na"))
        assertTrue(AssistantPolicy.explicitlyRequestsSend("हा मेसेज पाठवून टाक"))
    }

    @Test fun HindiSendCommandsAreAccepted() {
        assertTrue(AssistantPolicy.explicitlyRequestsSend("यह संदेश भेज दो"))
        assertTrue(AssistantPolicy.explicitlyRequestsSend("यह मैसेज भेजो"))
    }

    @Test fun draftingAndTypingNeverCountAsSendConsent() {
        assertFalse(AssistantPolicy.explicitlyRequestsSend("WhatsApp message type kar"))
        assertFalse(AssistantPolicy.explicitlyRequestsSend("मसुदा तयार कर"))
        assertFalse(AssistantPolicy.explicitlyRequestsSend("फक्त लिहून ठेव"))
    }

    @Test fun explicitNegativeAlwaysOverridesPositiveWords() {
        assertFalse(AssistantPolicy.explicitlyRequestsSend("send करू नको"))
        assertFalse(AssistantPolicy.explicitlyRequestsSend("हा मेसेज पाठवू नकोस"))
        assertFalse(AssistantPolicy.explicitlyRequestsSend("मत भेजो"))
    }
}
