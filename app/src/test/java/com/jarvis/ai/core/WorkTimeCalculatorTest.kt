package com.jarvis.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class WorkTimeCalculatorTest {
    @Test
    fun calculatesNetShiftAndOvertime() {
        val result = WorkTimeCalculator.calculate("09:00", "18:30", 60)!!
        assertEquals(570, result.grossMinutes)
        assertEquals(60, result.breakMinutes)
        assertEquals(510, result.netMinutes)
        assertEquals(30, result.overtimeMinutes)
    }

    @Test
    fun supportsAmPmAndOvernightShifts() {
        val day = WorkTimeCalculator.calculate("9:00 am", "5:30 pm", 30)!!
        assertEquals(480, day.netMinutes)
        assertEquals(0, day.overtimeMinutes)
        val night = WorkTimeCalculator.calculate("22:00", "06:00", 30)!!
        assertEquals(450, night.netMinutes)
        assertEquals(0, night.overtimeMinutes)
    }

    @Test
    fun extractsOnlyClearWorkTimeQuestions() {
        val result = WorkTimeCalculator.calculateFromMessage("Calculate my work hours from 9:00 am to 6:00 pm break 45 minutes")!!
        assertEquals(495, result.netMinutes)
        assertEquals(15, result.overtimeMinutes)
        assertNull(WorkTimeCalculator.calculateFromMessage("What time is it?"))
        assertNull(WorkTimeCalculator.calculateFromMessage("My shift starts at 9:00"))
    }

    @Test
    fun rejectsInvalidOrImpossibleBreaks() {
        assertNull(WorkTimeCalculator.calculate("25:00", "26:00"))
        assertNull(WorkTimeCalculator.calculate("09:00", "10:00", 61))
        assertNull(WorkTimeCalculator.calculate("09:00", "18:00", -5))
    }
}
