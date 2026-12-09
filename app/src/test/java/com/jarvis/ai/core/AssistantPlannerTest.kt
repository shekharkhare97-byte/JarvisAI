package com.jarvis.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPlannerTest {

    @Test
    fun taskResponseNeedsVerifiedEvidenceBeforeCompletion() {
        val planned = AssistantPlanner.assessTaskResponse(
            planStepCount = 3,
            hasVerifiedExecutorEvidence = false
        )
        assertEquals("planned", planned.status)
        assertTrue(planned.detail.contains("no verified execution result"))

        val noPlan = AssistantPlanner.assessTaskResponse(
            planStepCount = 0,
            hasVerifiedExecutorEvidence = false
        )
        assertEquals("awaiting_execution", noPlan.status)

        val verified = AssistantPlanner.assessTaskResponse(
            planStepCount = 0,
            hasVerifiedExecutorEvidence = true
        )
        assertEquals("completed", verified.status)
        assertTrue(verified.detail.contains("trusted executor"))
    }

    @Test
    fun casualQuestionsAreNotLoggedAsOpenTasks() {
        assertFalse(AssistantPlanner.isActionableRequest("What can you do?"))
        assertFalse(AssistantPlanner.isActionableRequest("How does JARVIS work?"))
        assertFalse(AssistantPlanner.isActionableRequest("तू कशी आहेस?"))
        assertFalse(AssistantPlanner.isActionableRequest("Mala ek prashna vicharaycha ahe"))
    }

    @Test
    fun englishActionRequestsAreRecognized() {
        assertTrue(AssistantPlanner.isActionableRequest("Please improve the memory system"))
        assertTrue(AssistantPlanner.isActionableRequest("Build the next brain feature"))
        assertTrue(AssistantPlanner.isActionableRequest("Continue the unfinished task"))
    }

    @Test
    fun romanizedMarathiActionRequestsAreRecognized() {
        assertTrue(AssistantPlanner.isActionableRequest("Thik ahe mg kar lagech pudhche Kam chalu"))
        assertTrue(AssistantPlanner.isActionableRequest("Jarvis che memory sudhar"))
        assertTrue(AssistantPlanner.isActionableRequest("Pudhche kaam suru kar"))
    }

    @Test
    fun devanagariActionRequestsAreRecognized() {
        assertTrue(AssistantPlanner.isActionableRequest("माझे काम सुरू कर"))
        assertTrue(AssistantPlanner.isActionableRequest("मेमरीमध्ये बदल करा"))
        assertTrue(AssistantPlanner.isActionableRequest("पुढचे काम चालू करा"))
    }

    @Test
    fun broadKnowledgeRequestsRouteToRelevantDomains() {
        assertTrue(AssistantPlanner.knowledgeDomainHints("Help me code an Android app").contains("CODING_AND_APP_DEVELOPMENT"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Explain physics and electric circuits").contains("PHYSICS_AND_ENGINEERING"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("मला गणित आणि रसायनशास्त्र शिकव").contains("MATHEMATICS"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Explain biology and DNA").contains("BIOLOGY_AND_HEALTH_SCIENCE"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Teach ethical hacking and cybersecurity").contains("CYBERSECURITY"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Tell me a comedy joke about mood").contains("EMOTIONS_AND_ENTERTAINMENT"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("history and geography facts").contains("GENERAL_KNOWLEDGE"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("phisics, chemestry and bayology").containsAll(
            listOf("PHYSICS_AND_ENGINEERING", "CHEMISTRY", "BIOLOGY_AND_HEALTH_SCIENCE")
        ))
        assertTrue(AssistantPlanner.knowledgeDomainHints("electric components and reyakshan").contains("PHYSICS_AND_ENGINEERING"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Explain ayurveda and panchkarma").contains("AYURVEDA_AND_PANCHAKARMA"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Make me a fitness workout plan").contains("FITNESS_AND_WELLNESS"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Compare skincare and beauty products").contains("BEAUTY_AND_PERSONAL_CARE"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("आज मी कसा दिसतो? camera photo").contains("CAMERA_AND_VISUAL_ASSISTANCE"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Calculate my work hours and overtime").contains("WORK_TIME_AND_PRODUCTIVITY"))
    }

    @Test
    fun clinicalHealthQuestionsRouteSeparatelyFromBiologyAndAyurveda() {
        assertTrue(AssistantPlanner.knowledgeDomainHints("I have a fever and sore throat").contains("MEDICINE_AND_CLINICAL_HEALTH"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("मला ताप आणि डोकेदुखी आहे").contains("MEDICINE_AND_CLINICAL_HEALTH"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Explain diabetes medicine safely").contains("MEDICINE_AND_CLINICAL_HEALTH"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Explain ayurveda and panchkarma").contains("AYURVEDA_AND_PANCHAKARMA"))
        assertFalse(AssistantPlanner.knowledgeDomainHints("Explain photosynthesis").contains("MEDICINE_AND_CLINICAL_HEALTH"))
    }

    @Test
    fun practicalKnowledgeDomainsRouteAcrossMarathiAndEnglish() {
        assertTrue(AssistantPlanner.knowledgeDomainHints("Teach me for my exam").contains("EDUCATION_AND_LEARNING"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Help me grow my small business").contains("BUSINESS_AND_ENTREPRENEURSHIP"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("शेतीसाठी माती आणि पीक मार्गदर्शन").contains("AGRICULTURE_AND_GARDENING"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("माझे कायदेशीर हक्क काय आहेत?").contains("LAW_AND_CIVIC_INFORMATION"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Explain savings, tax and insurance").contains("FINANCIAL_LITERACY"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Give me a cooking recipe").contains("FOOD_AND_COOKING"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Plan a travel trip").contains("TRAVEL_AND_GEOGRAPHY"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("My bike engine needs maintenance").contains("AUTOMOTIVE_AND_MAINTENANCE"))
    }

    @Test
    fun searchRequestsAreParsedAsFirstClassBrainActions() {
        val image = AssistantPlanner.parseSearchAction("Jarvis mala moracha photo download karun gallery madhe save kar")
        assertEquals("images", image?.mode)
        assertTrue(image?.downloadRequested == true)
        assertTrue(image?.saveToGallery == true)
        assertTrue(image?.query?.contains("moracha", ignoreCase = true) == true)

        val video = AssistantPlanner.parseSearchAction("search educational videos")
        assertEquals("videos", video?.mode)
        assertFalse(video?.downloadRequested == true)

        val web = AssistantPlanner.parseSearchAction("search information about organic farming")
        assertEquals("web", web?.mode)
        assertTrue(web?.query?.contains("organic farming", ignoreCase = true) == true)
    }

    @Test
    fun naturalInternetSearchCommandsKeepOnlyTheActualTopic() {
        val roman = AssistantPlanner.parseSearchAction("Google var shodh ghe ani mala organic farming chi mahiti sang")
        assertEquals("web", roman?.mode)
        assertTrue(roman?.query?.contains("organic farming", ignoreCase = true) == true)
        assertFalse(roman?.query?.contains("google", ignoreCase = true) == true)
        assertFalse(roman?.query?.contains("sang", ignoreCase = true) == true)

        val hindi = AssistantPlanner.parseSearchAction("Internet par search karo organic farming ke baare mein")
        assertEquals("web", hindi?.mode)
        assertTrue(hindi?.query?.contains("organic farming", ignoreCase = true) == true)

        assertEquals(null, AssistantPlanner.parseSearchAction("What is Google?"))
        assertEquals(null, AssistantPlanner.parseSearchAction("Explain how Google Search works"))
    }

    @Test
    fun webResearchIsIncludedInBrainDomainRouting() {
        assertTrue(AssistantPlanner.knowledgeDomainHints("Find reliable sources about solar energy").contains("WEB_SEARCH_AND_RESEARCH"))
        val roman = AssistantPlanner.parseSearchAction("mala moracha photo shodh")
        assertEquals("images", roman?.mode)
        assertTrue(roman?.query?.contains("shodh", ignoreCase = true) == false)
    }

    @Test
    fun currentSearchDetectionDoesNotTreatEveryMentionOfTodayAsLiveResearch() {
        assertFalse(AssistantPlanner.requiresGroundedSearch("Today I want to learn photosynthesis"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("आज मला गाणं ऐकायचं आहे"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("What is today's weather?"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("आजचे हवामान कसे आहे?"))
    }

    @Test
    fun spokenCurrentInformationRoutesToWebSearch() {
        val weather = AssistantPlanner.parseSearchAction("Aajcha weather kasa aahe?")
        assertEquals("web", weather?.mode)
        assertTrue(weather?.query?.contains("weather", ignoreCase = true) == true)

        val gold = AssistantPlanner.parseSearchAction("Atta cha gold rate sang")
        assertEquals("web", gold?.mode)
        assertTrue(gold?.query?.contains("gold", ignoreCase = true) == true)

        assertEquals(null, AssistantPlanner.parseSearchAction("What is a search engine?"))
    }

    @Test
    fun ordinaryPlanningSchedulesDoNotTriggerLiveSearch() {
        assertFalse(AssistantPlanner.requiresGroundedSearch("Make me a daily study schedule"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("माझे उद्याचे अभ्यासाचे वेळापत्रक बनव"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("What is the train schedule today?"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("Find the latest bus schedule"))
    }

    @Test
    fun groundedSearchIsEnabledForExplicitResearchAndCurrentFactsOnly() {
        assertTrue(AssistantPlanner.requiresGroundedSearch("Find sources about organic farming"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("What is the latest Android security update?"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("आजची बातमी काय आहे?"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("तू कशी आहेस?"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("Explain photosynthesis"))
        assertFalse(AssistantPlanner.requiresGroundedSearch(""))
    }

    @Test
    fun groundedSearchRecognizesRomanizedMarathiAndHindiCurrentInformation() {
        assertTrue(AssistantPlanner.requiresGroundedSearch("Aajcha weather kasa aahe?"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("Atta cha gold rate sang"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("Mala latest Android update shodhun sang"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("Abhi ki taaza khabar batao"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("आजचा सोन्याचा दर काय आहे?"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("Mala ek goshta samjavun sang"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("मला एक गोष्ट समजावून सांग"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("Maajhi daily routine kasa thevu?"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("I am happy with my current habit"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("Aajchi news sang"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("What is today's weather?"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("What is the current weather?"))
        assertFalse(AssistantPlanner.requiresGroundedSearch("I am happy with my current habit"))
    }


    @Test
    fun memoryRecallRecognizesNaturalMarathiAndEnglishFollowUps() {
        assertTrue(BrainRequestRouter.route("What did we decide last time?").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("We discussed this earlier").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("Aapan kay tharavla hota?").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("Kal apan kay tharavla?").needsMemoryRecall)
        assertTrue(BrainRequestRouter.route("मागच्या संभाषणात आपण काय ठरवले?").needsMemoryRecall)
        assertFalse(BrainRequestRouter.route("Explain how memory works").needsMemoryRecall)
    }

    @Test
    fun romanHindiAndMarathiSharedWordsDoNotOverrideDistinctiveLanguageMarkers() {
        assertEquals("Hindi", BrainRequestRouter.route("Mujhe nahi pata, batao").language)
        assertEquals("Hindi", BrainRequestRouter.route("Aap mujhe kaise bataoge?").language)
        assertEquals("Marathi", BrainRequestRouter.route("Mala he mahit nahi, sang").language)
        assertEquals("Marathi", BrainRequestRouter.route("Tumhi mala kay sangal?").language)
    }

    @Test
    fun capabilityInventoryIsOnlyAddedWhenTheUserAsksAboutCapabilities() {
        assertTrue(AssistantPlanner.shouldIncludeCapabilityReview("What can you do?"))
        assertTrue(AssistantPlanner.shouldIncludeCapabilityReview("किती काम बाकी आहे?"))
        assertTrue(AssistantPlanner.shouldIncludeCapabilityReview("Which features are working?"))
        assertFalse(AssistantPlanner.shouldIncludeCapabilityReview("Explain photosynthesis"))
        assertFalse(AssistantPlanner.shouldIncludeCapabilityReview("Mala udya cha plan sang"))
        assertFalse(AssistantPlanner.shouldIncludeCapabilityReview(""))
    }

    @Test
    fun voiceBrainContextRoutesInterdisciplinaryQuestionsAndAddsHealthSafety() {
        val context = AssistantPlanner.voiceBrainContext("Ayurveda ani fitness workout plan sang")
        assertTrue(context.contains("AYURVEDA_AND_PANCHAKARMA"))
        assertTrue(context.contains("FITNESS_AND_WELLNESS"))
        assertTrue(context.contains("traditional claims"))
        assertTrue(context.contains("natural Marathi using Devanagari"))
    }


    @Test
    fun voiceBrainContextSetsNativeScriptAndFastConversationalReplies() {
        val marathi = AssistantPlanner.voiceBrainContext("Mala udya cha plan sang")
        assertTrue(marathi.contains("natural Marathi using Devanagari"))
        assertTrue(marathi.contains("Do not write Romanized Marathi"))
        assertTrue(marathi.contains("useful answer in the first sentence"))
        assertTrue(marathi.contains("avoid repeated greetings"))

        val english = AssistantPlanner.voiceBrainContext("Explain gravity")
        assertTrue(english.contains("if English, use English"))
    }

    @Test
    fun voiceBrainContextAddsCrossDomainReasoningAndSafetyGuidance() {
        val legal = AssistantPlanner.voiceBrainContext("Explain my legal rights")
        assertTrue(legal.contains("LEGAL CONTEXT"))
        assertTrue(legal.contains("jurisdiction"))

        val farming = AssistantPlanner.voiceBrainContext("Sheti sathi fertilizer guide")
        assertTrue(farming.contains("AGRICULTURE"))
        assertTrue(farming.contains("Do not invent pesticide or fertilizer dosages"))

        val travel = AssistantPlanner.voiceBrainContext("Plan my travel route")
        assertTrue(travel.contains("TRAVEL"))
        assertTrue(travel.contains("live lookup"))

        val general = AssistantPlanner.voiceBrainContext("Compare two ways to learn Kotlin")
        assertTrue(general.contains("REASONING QUALITY"))
        assertTrue(general.contains("FOLLOW-UP RESOLUTION"))
        assertTrue(general.contains("CAPABILITY HONESTY"))
    }

    @Test
    fun knowledgeDomainHintsCoverMoreEverydayAndCreativeTopics() {
        assertTrue(AssistantPlanner.knowledgeDomainHints("Gharachi durusti ani nal galto").contains("HOME_AND_EVERYDAY_REPAIR"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Kutryachi kalji kashi ghyavi").contains("PETS_AND_ANIMAL_CARE"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Marathi bhashantar ani vyakaran").contains("LANGUAGE_AND_WRITING"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Havaman badal ani pollution").contains("ENVIRONMENT_AND_CLIMATE"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("mobile phone battery issue").contains("ELECTRONICS_AND_GADGETS"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("bal sangopan").contains("PARENTING_AND_CHILD_LEARNING"))
    }

    @Test
    fun voiceBrainContextAddsRepairAndAnimalSafety() {
        val repair = AssistantPlanner.voiceBrainContext("Gharachi durusti ani wiring")
        assertTrue(repair.contains("REPAIR SAFETY"))
        val pet = AssistantPlanner.voiceBrainContext("My dog is sick, pet care")
        assertTrue(pet.contains("ANIMAL CARE"))
    }

    @Test
    fun voiceBrainContextRequiresHonestLiveLookupForCurrentFacts() {
        val current = AssistantPlanner.voiceBrainContext("Aajcha gold rate kay aahe?")
        assertTrue(current.contains("LIVE LOOKUP REQUIRED"))
        assertTrue(current.contains("SEARCH AND VOICE INTEGRATION"))
        assertTrue(current.contains("Google Search grounding"))
        assertTrue(current.contains("If the tool is unavailable or returns no sources"))
        assertTrue(current.contains("never pretend to have searched"))

        val ordinary = AssistantPlanner.voiceBrainContext("Explain photosynthesis")
        assertFalse(ordinary.contains("LIVE LOOKUP REQUIRED"))
    }

    @Test
    fun explicitRomanMarathiInternetSearchRequestsRequireGrounding() {
        assertTrue(AssistantPlanner.requiresGroundedSearch("Internet var shodh ghe ani mala mahiti sang"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("Google var shodh ghe"))
        assertTrue(AssistantPlanner.requiresGroundedSearch("मला वेबवर शोधून सांग"))
    }

    @Test
    fun voiceBrainContextAddsDefensiveCyberAndFinancialBoundaries() {
        val cyber = AssistantPlanner.voiceBrainContext("Teach me cybersecurity")
        assertTrue(cyber.contains("CYBER SAFETY"))
        val finance = AssistantPlanner.voiceBrainContext("Explain savings and tax")
        assertTrue(finance.contains("FINANCIAL SAFETY"))
        assertTrue(finance.contains("never perform payments"))
    }

    @Test
    fun romanizedMarathiSearchCommandsRouteToImagesAndVideos() {
        val photo = AssistantPlanner.parseSearchAction("Jarvis mala moracha photo shodhun de")
        assertEquals("images", photo?.mode)
        assertTrue(photo?.query?.contains("moracha", ignoreCase = true) == true)
        assertFalse(photo?.downloadRequested == true)

        val savePhoto = AssistantPlanner.parseSearchAction("mala moracha photo download karun gallery madhe save kar")
        assertEquals("images", savePhoto?.mode)
        assertTrue(savePhoto?.downloadRequested == true)
        assertTrue(savePhoto?.saveToGallery == true)
        assertTrue(savePhoto?.query?.contains("moracha", ignoreCase = true) == true)

        val video = AssistantPlanner.parseSearchAction("mala educational videos dakhav")
        assertEquals("videos", video?.mode)
    }

    @Test
    fun romanizedHindiAndDevanagariSearchCommandsRouteToMedia() {
        val hindiPhoto = AssistantPlanner.parseSearchAction("Mujhe mor ki tasveer dikhao")
        assertEquals("images", hindiPhoto?.mode)
        assertTrue(hindiPhoto?.query?.contains("mor", ignoreCase = true) == true)

        val hindiVideo = AssistantPlanner.parseSearchAction("Mujhe educational video dikhao")
        assertEquals("videos", hindiVideo?.mode)
        assertTrue(hindiVideo?.query?.contains("educational", ignoreCase = true) == true)

        val devanagariPhoto = AssistantPlanner.parseSearchAction("मुझे मोर की तस्वीर दिखाओ")
        assertEquals("images", devanagariPhoto?.mode)
        assertTrue(devanagariPhoto?.query?.contains("मोर") == true)

        val devanagariVideo = AssistantPlanner.parseSearchAction("मुझे शैक्षणिक वीडियो दिखाओ")
        assertEquals("videos", devanagariVideo?.mode)
        assertTrue(devanagariVideo?.query?.contains("शैक्षणिक") == true)

        val marathiPhoto = AssistantPlanner.parseSearchAction("मला मोराचा फोटो दाखव")
        assertEquals("images", marathiPhoto?.mode)
        assertTrue(marathiPhoto?.query?.contains("मोराचा") == true)
        assertFalse(marathiPhoto?.query?.contains("मला") == true)

        val marathiVideo = AssistantPlanner.parseSearchAction("मला शैक्षणिक व्हिडिओ दाखव")
        assertEquals("videos", marathiVideo?.mode)
        assertTrue(marathiVideo?.query?.contains("शैक्षणिक") == true)
        assertFalse(marathiVideo?.query?.contains("मला") == true)
    }

    @Test
    fun ordinaryQuestionsDoNotTriggerSearchExecutor() {
        assertEquals(null, AssistantPlanner.parseSearchAction("Mujhe samjhao ki search engine kaise kaam karta hai"))
        assertEquals(null, AssistantPlanner.parseSearchAction("मुझे समझाओ कि यह कैसे काम करता है"))
        assertEquals(null, AssistantPlanner.parseSearchAction("What is a search engine?"))
        assertEquals(null, AssistantPlanner.parseSearchAction("तू कशी आहेस?"))
        assertEquals(null, AssistantPlanner.parseSearchAction("take a photo with the camera"))
    }

    @Test
    fun codingEngineRequiresInspectionTestsAndVerifiedResults() {
        val rules = AssistantPlanner.operatingRules()
        assertTrue(rules.contains("CODING ENGINE"))
        assertTrue(rules.contains("Inspect the relevant files and call sites before editing"))
        assertTrue(rules.contains("add or update focused tests"))
    }

    @Test
    fun capabilityReviewSeparatesSourcePresenceFromRuntimeStatus() {
        val review = AssistantPlanner.capabilityReview()
        assertTrue(review.contains("SOURCE PRESENCE, NOT LIVE DEVICE STATUS"))
        assertTrue(review.contains("REQUIRES PHONE / ACCOUNT / NETWORK VERIFICATION"))
        assertTrue(review.contains("cannot edit its own source repository"))
        assertTrue(review.contains("Payment, banking, UPI"))
    }


    @Test
    fun taskRecallQueriesAreRecognizedAndCleanedAcrossMarathiHindiAndEnglish() {
        assertEquals("Annapurna", AssistantPlanner.parseTaskRecallQuery("Annapurna बद्दल मागचे काम शोध"))
        assertEquals("voice", AssistantPlanner.parseTaskRecallQuery("Jarvis voice var apan kay tharavla"))
        assertEquals("Android update", AssistantPlanner.parseTaskRecallQuery("Android update ke baare mein pichhla kaam"))
        assertEquals("payment integration", AssistantPlanner.parseTaskRecallQuery("payment integration पर पिछला काम"))
        assertEquals("camera", AssistantPlanner.parseTaskRecallQuery("camera ke baare mein humne kya tay kiya"))
        assertEquals("", AssistantPlanner.parseTaskRecallQuery("आपण कुठे थांबलो होतो?"))
        assertEquals("", AssistantPlanner.parseTaskRecallQuery("apan kuthe thamblo hoto?"))
        assertEquals(null, AssistantPlanner.parseTaskRecallQuery("तू कशी आहेस?"))
        assertEquals(null, AssistantPlanner.parseTaskRecallQuery("How does memory work?"))
    }

    @Test
    fun continuationRequestsAreRecognizedAcrossLanguages() {
        assertTrue(AssistantPlanner.isContinuationRequest("Continue the unfinished task"))
        assertTrue(AssistantPlanner.isContinuationRequest("Resume where we left off"))
        assertTrue(AssistantPlanner.isContinuationRequest("Thik ahe mg pudhche kaam chalu kar"))
        assertTrue(AssistantPlanner.isContinuationRequest("पुढचे काम सुरू करा"))
        assertTrue(AssistantPlanner.isContinuationRequest("तेच काम पुढे चालू करा"))
        assertTrue(AssistantPlanner.isContinuationRequest("मागचे काम पुढे चालू ठेवा"))
        assertTrue(AssistantPlanner.isContinuationRequest("जिथे थांबलो तिथून पुढे सुरू करा"))
        assertTrue(AssistantPlanner.isContinuationRequest("magcha task pudhe chalu kar"))
        assertTrue(AssistantPlanner.isContinuationRequest("apan jithe thamblo tithun pudhe suru kar"))
        assertTrue(AssistantPlanner.isContinuationRequest("apan jithe thamblo hoto tithepasun pudhe suru kar"))
        assertTrue(AssistantPlanner.isContinuationRequest("aapan jithe thamblo hoto tithun suru kara"))
        assertTrue(AssistantPlanner.isContinuationRequest("आपण जिथे थांबलो होतो तिथून पुढे सुरू करा"))
    }

    @Test
    fun ordinaryQuestionsAreNotContinuationRequests() {
        assertFalse(AssistantPlanner.isContinuationRequest("What can you do?"))
        assertFalse(AssistantPlanner.isContinuationRequest("How does JARVIS work?"))
        assertFalse(AssistantPlanner.isContinuationRequest("मला एक प्रश्न विचारायचा आहे"))
    }

    @Test
    fun explicitStepProgressIsParsedAcrossLanguages() {
        assertEquals(PlanProgressUpdate(1, "completed"),
            AssistantPlanner.parsePlanProgress("Step 1 completed"))
        assertEquals(PlanProgressUpdate(2, "completed"),
            AssistantPlanner.parsePlanProgress("dusra step purna zala"))
        assertEquals(PlanProgressUpdate(3, "blocked"),
            AssistantPlanner.parsePlanProgress("तिसरा टप्पा अडचणीत अडकला"))
        assertEquals(PlanProgressUpdate(1, "in_progress"),
            AssistantPlanner.parsePlanProgress("पहिला टप्पा सुरू आहे"))
    }

    @Test
    fun ordinaryConversationIsNotMistakenForPlanProgress() {
        assertEquals(null, AssistantPlanner.parsePlanProgress("This is the first time we talked"))
        assertEquals(null, AssistantPlanner.parsePlanProgress("I started learning Kotlin"))
        assertEquals(null, AssistantPlanner.parsePlanProgress("How are you?"))
        assertEquals(null, AssistantPlanner.parsePlanProgress("Step 1"))
    }

    @Test
    fun outOfRangeAndAmbiguousStepUpdatesAreRejected() {
        assertEquals(null, AssistantPlanner.parsePlanProgress("Step 11 completed"))
        assertEquals(null, AssistantPlanner.parsePlanProgress("second thought, done"))
    }


    @Test
    fun negatedProgressIsNeverMarkedAsCompleted() {
        assertEquals(null, AssistantPlanner.parsePlanProgress("Step 1 not done"))
        assertEquals(null, AssistantPlanner.parsePlanProgress("dusra step ajun purna nahi"))
        assertEquals(null, AssistantPlanner.parsePlanProgress("पहिला टप्पा पूर्ण नाही"))
        assertEquals(null, AssistantPlanner.parsePlanProgress("Step 2 not started"))
    }

    @Test
    fun planStepsAreExtractedAndNormalizedForSavedContinuity() {
        val steps = AssistantPlanner.extractPlanSteps(
            """
            Here is the plan:
            1. Inspect the current brain
            2) Fix the plan parser
            - Add regression tests
            * Verify the Android build
            2. Fix the plan parser
            """.trimIndent()
        )
        assertEquals(
            listOf(
                "Inspect the current brain",
                "Fix the plan parser",
                "Add regression tests",
                "Verify the Android build"
            ),
            steps
        )
    }

    @Test
    fun planStepExtractionIgnoresShortAndUnnumberedText() {
        assertTrue(AssistantPlanner.extractPlanSteps("A normal answer without a list.").isEmpty())
        assertTrue(AssistantPlanner.extractPlanSteps("1. No\n2. OK").isEmpty())
    }

    @Test
    fun blankInputIsNotActionable() {
        assertFalse(AssistantPlanner.isActionableRequest(""))
        assertFalse(AssistantPlanner.isActionableRequest("   "))
    }

    @Test
    fun knowledgeEvidenceDoesNotTreatOfficialDomainAsProof() {
        val official = AssistantPlanner.assessKnowledgeEvidence(
            sourceUrl = "https://www.example.gov.in/report",
            independentSourceCount = 1,
            ageDays = 4,
            timeSensitive = true
        )
        assertEquals("official_domain_candidate", official.sourceClass)
        assertTrue(official.needsCrossCheck)
        assertFalse(official.isPotentiallyStale)
        assertTrue(official.notes.any { it.contains("Domain appears official") })

        val unverified = AssistantPlanner.assessKnowledgeEvidence(
            sourceUrl = "https://unknown-example.test/article",
            independentSourceCount = 2,
            ageDays = 500,
            timeSensitive = true
        )
        assertEquals("unverified_domain", unverified.sourceClass)
        assertFalse(unverified.needsCrossCheck)
        assertTrue(unverified.isPotentiallyStale)
    }

    @Test
    fun missingSourcesAndUnknownDatesAreExplicitlyFlagged() {
        val missing = AssistantPlanner.assessKnowledgeEvidence(
            sourceUrl = null,
            independentSourceCount = 0,
            ageDays = null,
            timeSensitive = true
        )
        assertEquals("missing_or_invalid_source", missing.sourceClass)
        assertTrue(missing.needsCrossCheck)
        assertTrue(missing.isPotentiallyStale)
        assertTrue(missing.notes.any { it.contains("No valid source URL") })
    }


    @Test
    fun sourceIndependenceGroupsSubdomainsAndWwwAliases() {
        val count = AssistantPlanner.countIndependentPublishers(
            listOf(
                "https://www.example.gov.in/report",
                "https://data.example.gov.in/statistics",
                "https://example.gov.in/another-page",
                "https://research.university.edu.in/paper",
                "https://www.independent-news.test/story"
            )
        )
        assertEquals(3, count)
    }

    @Test
    fun invalidAndDuplicateSourceUrlsDoNotInflatePublisherCount() {
        val count = AssistantPlanner.countIndependentPublishers(
            listOf(
                "https://www.publisher.test/a",
                "https://publisher.test/b",
                "not a valid url",
                "",
                "https://publisher.test/c"
            )
        )
        assertEquals(1, count)
    }

    @Test
    fun sourceAssessmentRequiresIndependentPublishersAndFlagsUnknownAge() {
        val assessment = AssistantPlanner.assessKnowledgeSources(
            sourceUrls = listOf(
                "https://www.example.gov.in/a",
                "https://news.example.gov.in/b"
            ),
            ageDays = null,
            timeSensitive = true
        )
        assertTrue(assessment.needsCrossCheck)
        assertTrue(assessment.isPotentiallyStale)
    }



    @Test
    fun knowledgeConflictIsNotSilentlyResolvedWhenEvidenceIsTied() {
        val result = AssistantPlanner.assessKnowledgeConflict(
            listOf(
                KnowledgeClaimEvidence("Claim A", 2, hasPrimarySource = false, ageDays = 3),
                KnowledgeClaimEvidence("Claim B", 2, hasPrimarySource = false, ageDays = 4)
            ),
            timeSensitive = true
        )
        assertEquals("conflicting_claims", result.status)
        assertEquals(null, result.bestSupportedClaimIndex)
        assertTrue(result.explanation.contains("does not establish a clear leader"))
    }

    @Test
    fun knowledgeConflictCanIdentifyStrongerEvidenceWithoutCallingItTruth() {
        val result = AssistantPlanner.assessKnowledgeConflict(
            listOf(
                KnowledgeClaimEvidence("Claim A", 1),
                KnowledgeClaimEvidence("Claim B", 3, hasPrimarySource = true)
            ),
            timeSensitive = false
        )
        assertEquals("conflicting_claims", result.status)
        assertEquals(1, result.bestSupportedClaimIndex)
        assertTrue(result.explanation.contains("not established as true"))
    }

    @Test
    fun knowledgeEvidenceDistinguishesCorroborationFromLimitedEvidence() {
        val corroborated = AssistantPlanner.assessKnowledgeConflict(
            listOf(KnowledgeClaimEvidence("Same claim", 2)),
            timeSensitive = false
        )
        assertEquals("corroborated", corroborated.status)
        assertEquals(0, corroborated.bestSupportedClaimIndex)

        val limited = AssistantPlanner.assessKnowledgeConflict(
            listOf(KnowledgeClaimEvidence("Same claim", 1)),
            timeSensitive = false
        )
        assertEquals("limited_evidence", limited.status)
        assertEquals(null, limited.bestSupportedClaimIndex)
    }

    @Test
    fun emptyOrBlankKnowledgeClaimsRemainInsufficient() {
        assertEquals(
            "insufficient_evidence",
            AssistantPlanner.assessKnowledgeConflict(emptyList(), false).status
        )
        assertEquals(
            "insufficient_evidence",
            AssistantPlanner.assessKnowledgeConflict(
                listOf(KnowledgeClaimEvidence("   ", 5)),
                false
            ).status
        )
    }

    @Test
    fun invalidNegativeAgeClaimsAreIgnoredAndStaleEvidenceIsPenalized() {
        val staleLeader = AssistantPlanner.assessKnowledgeConflict(
            listOf(
                KnowledgeClaimEvidence("Fresh claim", 2, ageDays = 5),
                KnowledgeClaimEvidence("Stale claim", 3, hasPrimarySource = false, ageDays = 500),
                KnowledgeClaimEvidence("Invalid claim", 99, hasPrimarySource = true, ageDays = -1)
            ),
            timeSensitive = true
        )
        assertEquals("conflicting_claims", staleLeader.status)
        assertEquals(0, staleLeader.bestSupportedClaimIndex)
    }

    @Test
    fun unknownDatesDoNotGainFreshnessAdvantage() {
        val result = AssistantPlanner.assessKnowledgeConflict(
            listOf(
                KnowledgeClaimEvidence("Known recent", 2, ageDays = 10),
                KnowledgeClaimEvidence("Unknown date", 2, ageDays = null)
            ),
            timeSensitive = true
        )
        assertEquals("conflicting_claims", result.status)
        assertEquals(0, result.bestSupportedClaimIndex)
    }

    @Test
    fun duplicateClaimWordingDoesNotCreateArtificialConflict() {
        val result = AssistantPlanner.assessKnowledgeConflict(
            listOf(
                KnowledgeClaimEvidence("The result is 42", 1),
                KnowledgeClaimEvidence("  THE   RESULT IS 42 ", 1)
            ),
            timeSensitive = false
        )
        assertEquals("limited_evidence", result.status)
    }


    @Test
    fun romanizedMarathiHealthAndPracticalDomainsRouteCorrectly() {
        assertTrue(AssistantPlanner.knowledgeDomainHints("Mala tap ani khokla aahe").contains("MEDICINE_AND_CLINICAL_HEALTH"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Ayurved ani panchakarm samjav").contains("AYURVEDA_AND_PANCHAKARMA"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Mala vyayamacha plan de").contains("FITNESS_AND_WELLNESS"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Majhya shetit pikala khate kadhi dyave").contains("AGRICULTURE_AND_GARDENING"))
    }



    @Test
    fun domainRoutingDoesNotMatchEnglishWordsByAccidentalSubstrings() {
        assertFalse(AssistantPlanner.knowledgeDomainHints("I am happy and I care about my appearance").contains("CODING_AND_APP_DEVELOPMENT"))
        assertFalse(AssistantPlanner.knowledgeDomainHints("I care about my daily routine").contains("AUTOMOTIVE_AND_MAINTENANCE"))
        assertFalse(AssistantPlanner.knowledgeDomainHints("The laptop is working").contains("MEDICINE_AND_CLINICAL_HEALTH"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Mala tap ani khokla aahe").contains("MEDICINE_AND_CLINICAL_HEALTH"))
        assertTrue(AssistantPlanner.knowledgeDomainHints("Help me build an app").contains("CODING_AND_APP_DEVELOPMENT"))
    }

    @Test
    fun unifiedBrainContextCoordinatesAllTenCapabilityAreasAndStatesBoundaries() {
        val context = AssistantPlanner.voiceBrainContext("Mala photo baghun aajchi mahiti shodhun sang ani mag call kar")
        listOf(
            "INTENT AND REASONING", "KNOWLEDGE AND SEARCH", "IMAGE AND CAMERA",
            "MEMORY", "MULTILINGUAL UNDERSTANDING", "VOICE CONVERSATION",
            "PHONE AND APP CONTROL", "TASK EXECUTION", "SAFETY AND PRIVACY",
            "VERIFICATION AND CONTINUITY", "do not create missing tools"
        ).forEach { expected -> assertTrue("Missing brain rule: $expected", context.contains(expected, ignoreCase = true)) }
    }


    @Test
    fun deterministicBrainRouterCoordinatesSearchMemoryPlanningAndImageRoutes() {
        val route = BrainRequestRouter.route(
            "Mala aajchi mahiti shodhun sang, magchya veli tharavlela plan pudhe chalu kar",
            hasImage = true
        )
        assertEquals("Marathi", route.language)
        assertTrue(route.needsLiveSearch)
        assertTrue(route.needsMemoryRecall)
        assertTrue(route.needsMultiStepPlan)
        assertTrue(route.hasImageContext)
    }

    @Test
    fun deterministicBrainRouterFlagsFinancialCredentialRiskBeforeExecution() {
        val route = BrainRequestRouter.route("UPI payment sathi PIN enter kar")
        assertTrue(route.financialOrCredentialRisk)
    }

    @Test
    fun deterministicBrainRouterDetectsHindiAndMarathiAcrossScripts() {
        assertEquals("Hindi", BrainRequestRouter.route("मुझे बताओ यह कैसे काम करता है").language)
        assertEquals("Hindi", BrainRequestRouter.route("Mujhe batao yeh kaise kaam karta hai").language)
        assertEquals("Marathi", BrainRequestRouter.route("मला हे कसे काम करते ते सांग").language)
        assertEquals("Marathi", BrainRequestRouter.route("Mala he kasa kaam karte te sang").language)
    }

    fun deterministicBrainRouterDoesNotForceSearchForStableQuestions() {
        val route = BrainRequestRouter.route("Explain photosynthesis")
        assertFalse(route.needsLiveSearch)
        assertFalse(route.financialOrCredentialRisk)
    }

}
