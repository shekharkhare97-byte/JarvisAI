package com.jarvis.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyPlanCommandTest {
    @Test fun parsesMarathiDailyTasks() {
        val result = DailyPlanCommand.parse("आजची कामे: भाजी आणणे, बिल भरणे आणि व्यायाम")
        assertTrue(result is DailyPlanCommand.Request.Add)
        assertEquals(listOf("भाजी आणणे", "बिल भरणे", "व्यायाम"),
            (result as DailyPlanCommand.Request.Add).tasks)
    }

    @Test fun parsesEnglishDailyTasks() {
        val result = DailyPlanCommand.parse("plan my day: call supplier; check stock")
        assertEquals(listOf("call supplier", "check stock"),
            (result as DailyPlanCommand.Request.Add).tasks)
    }

    @Test fun parsesListAndCompletion() {
        assertTrue(DailyPlanCommand.parse("आजची कामे दाखव") is DailyPlanCommand.Request.ListToday)
        assertEquals("बिल भरणे",
            (DailyPlanCommand.parse("काम पूर्ण झाले: बिल भरणे") as DailyPlanCommand.Request.Complete).task)
    }

    @Test fun ignoresOrdinaryConversation() {
        assertEquals(null, DailyPlanCommand.parse("आज हवामान कसे आहे?"))
    }
}
