package com.jarvis.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class JarvisNaturalSpeechTest {
    @Test
    fun replacesSahebInDevanagariRepliesWithSir() {
        assertEquals("नमस्कार Sir! कसे आहात?", JarvisNaturalSpeech.prepare("नमस्कार साहेब! कसे आहात?"))
    }

    @Test
    fun replacesRomanMarathiSahebWithSir() {
        assertEquals("नमस्कार Sir, मी मदत करते.", JarvisNaturalSpeech.prepare("Namaskar saheb, mi madat karte."))
    }

    @Test
    fun replacesStandaloneSarHonorificButNotOrdinaryWords() {
        assertEquals("नमस्कार Sir, तुम्ही कसे आहात? सरळ जा.", JarvisNaturalSpeech.prepare("नमस्कार सर, तुम्ही कसे आहात? सरळ जा."))
    }

    @Test
    fun greetingUsesSir() {
        val reply = "Namaskar, mi Jarvis boltey. Sanga, aaj tumchya phone madhe kay madat karu?"
        assertEquals("नमस्कार Sir! मी जार्विस बोलतेय. सांगा, आज तुमच्या फोनमध्ये काय मदत करू?", JarvisNaturalSpeech.prepare(reply))
    }
}
