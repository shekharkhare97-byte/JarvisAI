package com.jarvis.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainRequestRouterTest {

    @Test
    fun distinguishesRomanMarathiFromHindiUsingDistinctiveWords() {
        assertEquals("Marathi", BrainRequestRouter.route("Mala he mahit nahi, sang").language)
        assertEquals("Marathi", BrainRequestRouter.route("Tumhi mala kay sangal?").language)
        assertEquals("Hindi", BrainRequestRouter.route("Mujhe nahi pata, batao").language)
        assertEquals("Hindi", BrainRequestRouter.route("Aap mujhe kaise bataoge?").language)
    }

    @Test
    fun recognizesDevanagariMarathiAndHindi() {
        assertEquals("Marathi", BrainRequestRouter.route("मला हे समजावून सांग").language)
        assertEquals("Hindi", BrainRequestRouter.route("मुझे यह समझाओ").language)
    }

    @Test
    fun doesNotForceLanguageForPlainEnglish() {
        assertEquals("English-or-mixed", BrainRequestRouter.route("Please explain this clearly").language)
    }

    @Test
    fun routesCurrentInformationToLiveSearch() {
        assertTrue(BrainRequestRouter.route("आजचे हवामान सांग").needsLiveSearch)
        assertTrue(BrainRequestRouter.route("Search the latest Android version").needsLiveSearch)
        assertFalse(BrainRequestRouter.route("Explain how rain forms").needsLiveSearch)
    }

    @Test
    fun distinguishesPersonalSchedulesFromLiveTransitSchedules() {
        assertFalse(BrainRequestRouter.route("Make me a daily study schedule").needsLiveSearch)
        assertFalse(BrainRequestRouter.route("माझे उद्याचे अभ्यासाचे वेळापत्रक बनव").needsLiveSearch)
        assertTrue(BrainRequestRouter.route("What is the train schedule today?").needsLiveSearch)
        assertTrue(BrainRequestRouter.route("Find the latest bus schedule").needsLiveSearch)
    }

    @Test
    fun routesMemoryAndPlanningRequests() {
        assertTrue(BrainRequestRouter.route("Kal apan kay tharavla").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("Apan adhi kay bollo hota?").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("Magchya veli kay tharavla hota?").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("Kal apan kay bollo").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("मागच्या संभाषणात आपण काय ठरवले").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("Please make a plan").needsMultiStepPlan)
    }

    @Test
    fun recognizesMarathiContinueWorkCommandsAsPlanningRequests() {
        assertTrue(BrainRequestRouter.route("ठीक आहे मग लगेच पुढचे काम चालू कर").needsMultiStepPlan)
        assertTrue(BrainRequestRouter.route("pudhche kam chalu thev").needsMultiStepPlan)
        assertTrue(BrainRequestRouter.route("पुढचं काम सुरू कर").needsMultiStepPlan)
        assertTrue(BrainRequestRouter.route("Thik ahe mg kar lagech kame chalu").needsMultiStepPlan)
        assertTrue(BrainRequestRouter.route("kame chalu thev").needsMultiStepPlan)
        assertTrue(BrainRequestRouter.route("kar na mg pudhche kam").needsMultiStepPlan)
        assertEquals("Marathi", BrainRequestRouter.route("Kar na mg lagech kam chalu").language)
        assertEquals("Marathi", BrainRequestRouter.route("Thik ahe mg pudhche kam chalu thev").language)
        assertEquals("Marathi", BrainRequestRouter.route("Thik ahe, kar na").language)
        assertEquals("Marathi", BrainRequestRouter.route("Lagech pudhche kam chalu").language)
        assertEquals("Marathi", BrainRequestRouter.route("Barobar ahe, atta sang").language)
    }

    @Test
    fun flagsFinancialAndCredentialRequestsWithoutExecutingThem() {
        assertTrue(BrainRequestRouter.route("माझा UPI payment करा").financialOrCredentialRisk)
        assertTrue(BrainRequestRouter.route("Tell me today's weather").financialOrCredentialRisk.not())
    }

    @Test
    fun preservesImageContext() {
        assertTrue(BrainRequestRouter.route("What is in this picture?", hasImage = true).hasImageContext)
        assertFalse(BrainRequestRouter.route("What is in this picture?").hasImageContext)
    }
}
