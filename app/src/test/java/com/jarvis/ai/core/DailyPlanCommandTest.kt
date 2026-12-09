package com.jarvis.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyPlanCommandTest {
    @Test fun parsesMarathiDailyTasks() {
        val result = DailyPlanCommand.parse("आजची कामे: भाजी आणणे, बिल भरणे आणि व्यायाम")
        assertTrue(result is DailyPlanCommand.Request.Add)
        assertEquals(listOf("भाजी आणणे", "बिल भरणे", "व्यायाम"),
            (result as DailyPlanCommand.Request.Add).tasks.map { it.title })
    }

    @Test fun parsesEnglishDailyTasks() {
        val result = DailyPlanCommand.parse("plan my day: call supplier; check stock")
        assertEquals(listOf("call supplier", "check stock"),
            (result as DailyPlanCommand.Request.Add).tasks.map { it.title })
    }

    @Test fun extractsTimeAndPriority() {
        val result = DailyPlanCommand.parse("आजची कामे: 9:30 वाजता supplier ला फोन [high], 2:15 pm stock तपासणे")
            as DailyPlanCommand.Request.Add
        assertEquals("09:30", result.tasks[0].dueTime)
        assertEquals("high", result.tasks[0].priority)
        assertEquals("14:15", result.tasks[1].dueTime)
    }

    @Test fun parsesListAndCompletion() {
        assertTrue(DailyPlanCommand.parse("आजची कामे दाखव") is DailyPlanCommand.Request.ListToday)
        assertEquals("बिल भरणे",
            (DailyPlanCommand.parse("काम पूर्ण झाले: बिल भरणे") as DailyPlanCommand.Request.Complete).task)
    }

    @Test fun parsesExplicitDailyTaskRemoval() {
        val result = DailyPlanCommand.parse("आजच्या यादीतून काढा: supplier ला फोन")
            as DailyPlanCommand.Request.Remove
        assertEquals("supplier ला फोन", result.task)
        assertTrue(DailyPlanCommand.parse("remove task: check stock") is DailyPlanCommand.Request.Remove)
    }

    @Test fun parsesExplicitDailyTaskUpdates() {
        val result = DailyPlanCommand.parse("कामाची वेळ बदला: supplier ला फोन = 10:30 [high]")
            as DailyPlanCommand.Request.Update
        assertEquals("supplier ला फोन", result.task)
        assertEquals("10:30", result.dueTime)
        assertEquals("high", result.priority)
        val priorityOnly = DailyPlanCommand.parse("update task: check stock = [low]")
            as DailyPlanCommand.Request.Update
        assertEquals(null, priorityOnly.dueTime)
        assertEquals("low", priorityOnly.priority)
    }

    @Test fun parsesRomanMarathiDailyTasksAndConjunction() {
        val result = DailyPlanCommand.parse("aajchi kame: bhaji aanane ani bill bharane")
            as DailyPlanCommand.Request.Add
        assertEquals(listOf("bhaji aanane", "bill bharane"), result.tasks.map { it.title })
        assertTrue(DailyPlanCommand.parse("aajchi kaame dakhav") is DailyPlanCommand.Request.ListToday)
    }

    @Test fun parsesRomanMarathiPersonalDailyPlanPrefix() {
        val result = DailyPlanCommand.parse("majhi aajchi kaame: doctor la phone, stock tapasane")
            as DailyPlanCommand.Request.Add
        assertEquals(listOf("doctor la phone", "stock tapasane"), result.tasks.map { it.title })
    }

    @Test fun ignoresOrdinaryConversation() {
        assertEquals(null, DailyPlanCommand.parse("आज हवामान कसे आहे?"))
    }
}
