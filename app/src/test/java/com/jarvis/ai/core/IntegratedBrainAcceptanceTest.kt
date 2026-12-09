package com.jarvis.ai.core

import org.junit.Assert.assertEquals\nimport org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cross-capability acceptance checks for the shared chat/voice brain router.
 * These tests verify routing decisions only; device actions remain behind
 * their dedicated permission and confirmation gates.
 */
class IntegratedBrainAcceptanceTest {

    @Test
    fun oneMarathiRequestCanCombineMemoryPlanningAndFreshSearch() {
        val route = BrainRequestRouter.route(
            "मागच्या वेळी ठरवलेली योजना आठवून आजची नवीन माहिती शोध आणि पुढचे काम सुरू कर"
        )

        assertTrue(route.needsMemoryRecall)
        assertTrue(route.needsMultiStepPlan)
        assertTrue(route.needsLiveSearch)
        assertEquals("Marathi", route.language)
        assertTrue(route.relevantDomains.isNotEmpty())
        assertFalse(route.financialOrCredentialRisk)
    }

    @Test
    fun voiceAndChatImageQuestionsKeepImageContext() {
        val route = BrainRequestRouter.route(
            "या फोटोमध्ये काय आहे ते समजावून सांग",
            hasImage = true
        )

        assertTrue(route.hasImageContext)
        assertFalse(route.financialOrCredentialRisk)
    }

    @Test
    fun sensitivePaymentAndCredentialRequestsAreFlaggedNotExecuted() {
        val payment = BrainRequestRouter.route("माझे UPI payment करून दे")
        val credential = BrainRequestRouter.route("माझा OTP आणि PIN वापरून login कर")

        assertTrue(payment.financialOrCredentialRisk)
        assertTrue(credential.financialOrCredentialRisk)
    }

    @Test
    fun routineKnowledgeQuestionDoesNotTriggerPlanningOrMemory() {
        val route = BrainRequestRouter.route("Explain how photosynthesis works")

        assertFalse(route.needsMultiStepPlan)
        assertFalse(route.needsMemoryRecall)
        assertFalse(route.financialOrCredentialRisk)
    }
}
