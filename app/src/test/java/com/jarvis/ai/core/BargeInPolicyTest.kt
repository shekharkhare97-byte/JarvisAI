package com.jarvis.ai.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BargeInPolicyTest {
    @Test
    fun partialSpeechInterruptsWithoutNeedingStopKeyword() {
        assertTrue(BargeInPolicy.shouldInterruptPartial("मला एक प्रश्न"))
        assertTrue(BargeInPolicy.shouldInterruptPartial("open WhatsApp"))
    }

    @Test
    fun explicitInterruptWordsWorkInMarathiHindiAndEnglish() {
        listOf("थांब", "ऐका", "रुको", "सुनो", "stop", "wait", "jarvis").forEach {
            assertTrue("Expected interruption for $it", BargeInPolicy.shouldInterruptPartial(it))
        }
    }

    @Test
    fun blankOrSingleOrdinaryWordDoesNotTriggerInterruption() {
        assertFalse(BargeInPolicy.shouldInterruptPartial(""))
        assertFalse(BargeInPolicy.shouldInterruptPartial("नमस्कार"))
    }

    @Test
    fun echoDetectionIgnoresPunctuationAndCase() {
        assertTrue(BargeInPolicy.isReplyEcho("नमस्कार सर! कसे आहात?", "नमस्कार सर"))
        assertFalse(BargeInPolicy.isReplyEcho("नमस्कार सर", "मला मदत हवी"))
    }
}
