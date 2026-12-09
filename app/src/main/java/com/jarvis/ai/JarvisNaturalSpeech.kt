package com.jarvis.ai

import java.util.Locale

/**
 * Marathi speech normalization adapted from the supplied phrase map.
 * This prepares text for Android TTS; the selected Android voice still
 * determines the actual speaker sound.
 */
object JarvisNaturalSpeech {
    private val exact = listOf(
        Regex("^Namaskar!\\s*Mi Jarvis boltey\\.\\s*Tumcha sampurn phone control karayla mi tayar ahe\\..*$", RegexOption.IGNORE_CASE) to "नमस्कार Sir! मी जार्विस बोलतेय. तुमचा संपूर्ण फोन कंट्रोल करायला मी तयार आहे. कॉल, एसएमएस, व्हॉट्सॲप, नंबर सेव्ह, लॉक किंवा टायपिंगसाठी मला सांगा.",
        Regex("^Namaskar,\\s*mi Jarvis boltey\\.\\s*Majha avaj aata ekdam normal bai mansa sarkha natural ahe\\.?$", RegexOption.IGNORE_CASE) to "नमस्कार, मी जार्विस बोलतेय. आता माझा आवाज अगदी साध्या बाईमाणसासारखा नैसर्गिक वाटतोय का?",
        Regex("^Namaskar,\\s*mi Jarvis boltey\\.\\s*Sanga,\\s*aaj tumchya phone madhe kay madat karu\\??$", RegexOption.IGNORE_CASE) to "नमस्कार Sir! मी जार्विस बोलतेय. सांगा, आज तुमच्या फोनमध्ये काय मदत करू?",
        Regex("^Majha avaj aata ekdam normal bai mansa sarkha natural set kela ahe\\.?$", RegexOption.IGNORE_CASE) to "माझा आवाज आता अगदी साध्या बाईमाणसासारखा नैसर्गिक सेट केला आहे.",
        Regex("^Phone lock kela ahe\\.?$", RegexOption.IGNORE_CASE) to "फोन लॉक केला आहे.",
        Regex("^Phone cha lock open kela ahe\\.?$", RegexOption.IGNORE_CASE) to "फोनचा लॉक उघडला आहे.",
        Regex("^PIN chukicha ahe\\.\\s*Punha prayatna kara\\.?$", RegexOption.IGNORE_CASE) to "पिन चुकीचा आहे. कृपया पुन्हा प्रयत्न करा.",
        Regex("^Sadhya kontahi incoming call nahiye\\.?$", RegexOption.IGNORE_CASE) to "सध्या कोणताही इनकमिंग कॉल नाहीये.",
        Regex("^Sadhya kontahi call chalu nahiye\\.?$", RegexOption.IGNORE_CASE) to "सध्या कोणताही कॉल चालू नाहीये.",
        Regex("^Krupaya yogya mobile number kinva contact nav sanga\\.?$", RegexOption.IGNORE_CASE) to "कृपया योग्य मोबाईल नंबर किंवा कॉन्टॅक्टचं नाव सांगा.",
        Regex("^Number save karnyasathi nav ani yogya mobile number sanga\\.?$", RegexOption.IGNORE_CASE) to "नंबर सेव्ह करण्यासाठी नाव आणि योग्य मोबाईल नंबर सांगा.",
        Regex("^Tumchya SMS inbox madhe kontahi message nahiye\\.?$", RegexOption.IGNORE_CASE) to "तुमच्या एसएमएस इनबॉक्समध्ये सध्या कोणताही मेसेज नाहीये.",
        Regex("^WhatsApp madhe kontahi navin message nahiye\\.?$", RegexOption.IGNORE_CASE) to "व्हॉट्सॲपमध्ये सध्या कोणताही नवीन मेसेज नाहीये.",
        Regex("^Krupaya pathavnyasathi message text sanga\\.?$", RegexOption.IGNORE_CASE) to "कृपया पाठवण्यासाठी मेसेज काय लिहायचा ते सांगा.",
        Regex("^Typing pad clear kela ahe\\.?$", RegexOption.IGNORE_CASE) to "टायपिंग पॅड रिकामा केला आहे.",
        Regex("^Tumhi sangitalele shabda type kele ahet\\.?$", RegexOption.IGNORE_CASE) to "तुम्ही सांगितलेले शब्द मी टाईप केले आहेत.",
        Regex("^Speaker chalu kela ahe\\.?$", RegexOption.IGNORE_CASE) to "स्पीकर चालू केला आहे.",
        Regex("^Speaker band kela ahe\\.?$", RegexOption.IGNORE_CASE) to "स्पीकर बंद केला आहे.",
        Regex("^Command poorna keli ahe\\.?$", RegexOption.IGNORE_CASE) to "तुमची आज्ञा पूर्ण केली आहे."
    )
    private val words = mapOf(
        "namaskar" to "नमस्कार", "saheb" to "Sir", "sir" to "Sir", "ho" to "हो", "haan" to "हो", "nahi" to "नाही",
        "nahiye" to "नाहीये", "mi" to "मी", "me" to "मी", "maza" to "माझा",
        "majha" to "माझा", "majhi" to "माझी", "maze" to "माझे", "tu" to "तू",
        "tujha" to "तुझा", "tumcha" to "तुमचा", "tumchi" to "तुमची",
        "tumchya" to "तुमच्या", "tumhi" to "तुम्ही", "tumhala" to "तुम्हाला",
        "jarvis" to "जार्विस", "boltey" to "बोलतेय", "bolte" to "बोलते",
        "boltoy" to "बोलतोय", "sangte" to "सांगते", "sangtey" to "सांगतेय",
        "sang" to "सांग", "sanga" to "सांगा", "sangitle" to "सांगितले",
        "sangitalele" to "सांगितलेले", "avaj" to "आवाज", "aavaj" to "आवाज",
        "aata" to "आता", "atta" to "आत्ता", "ekdam" to "अगदी", "yekdam" to "अगदी",
        "normal" to "नॉर्मल", "natural" to "नैसर्गिक", "bai" to "बाई",
        "mansa" to "माणसा", "sarkha" to "सारखा", "ahe" to "आहे", "aahe" to "आहे",
        "ahet" to "आहेत", "ani" to "आणि", "aani" to "आणि", "kinva" to "किंवा",
        "kiva" to "किंवा", "pan" to "पण", "tar" to "तर", "kay" to "काय",
        "sanga" to "सांगा", "phone" to "फोन", "call" to "कॉल", "sms" to "एसएमएस",
        "whatsapp" to "व्हॉट्सॲप", "message" to "मेसेज", "number" to "नंबर",
        "mobile" to "मोबाईल", "contact" to "कॉन्टॅक्ट", "contacts" to "कॉन्टॅक्ट्स",
        "lock" to "लॉक", "open" to "ओपन", "ughadla" to "उघडला", "band" to "बंद",
        "chalu" to "चालू", "uchalla" to "उचलला", "cut" to "कट", "kela" to "केला",
        "keli" to "केली", "kele" to "केले", "karte" to "करते", "karतेy" to "करतेय",
        "karaycha" to "करायचा", "karayla" to "करायला", "karu" to "करू",
        "lavte" to "लावते", "lavtey" to "लावतेय", "save" to "सेव्ह",
        "type" to "टाईप", "typing" to "टायपिंग", "shabd" to "शब्द",
        "shabda" to "शब्द", "nav" to "नाव", "navane" to "नावाने",
        "navin" to "नवीन", "badal" to "बदल", "lagu" to "लागू", "madat" to "मदत",
        "madhe" to "मध्ये", "var" to "वर", "varun" to "वरून", "kadun" to "कडून",
        "sathi" to "साठी", "aaj" to "आज", "udya" to "उद्या", "krupaya" to "कृपया",
        "dhanyawad" to "धन्यवाद", "barobar" to "बरोबर", "chukicha" to "चुकीचा",
        "punha" to "पुन्हा", "prayatna" to "प्रयत्न", "pathavla" to "पाठवला",
        "vach" to "वाच", "ala" to "आला", "ali" to "आली", "ale" to "आले",
        "alay" to "आलाय", "tayar" to "तयार", "sampurn" to "संपूर्ण",
        "sarva" to "सर्व", "sagale" to "सगळे", "ajun" to "अजून", "yancha" to "यांचा",
        "yanchya" to "यांच्या", "yana" to "यांना", "tyat" to "त्यात",
        "lihile" to "लिहिलं", "mhantat" to "म्हणतात", "aai" to "आई"
    )
    fun prepare(input: String, language: String = "mr-IN"): String {
        val clean = input.replace(Regex("\\s+"), " ").trim()
            .replace("साहेब", "Sir", ignoreCase = true)
            .replace(Regex("(?i)\\bsaheb\\b"), "Sir")
            // Treat the standalone Devanagari honorific as the requested English form.
            // Do not alter ordinary words such as "सरळ".
            .replace(Regex("सर(?=\\s|[,!.?।]|$)"), "Sir")
        if (clean.isEmpty() || language == "en-IN") return clean
        exact.firstOrNull { it.first.matches(clean) }?.let { return it.second }
        if (Regex("[\\u0900-\\u097F]").containsMatchIn(clean)) return clean
        return Regex("[A-Za-z-]+").replace(clean) { m ->
            words[m.value.lowercase(Locale.ROOT)] ?: m.value
        }
    }
}
