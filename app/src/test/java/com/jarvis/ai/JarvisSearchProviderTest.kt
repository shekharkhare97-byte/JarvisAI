package com.jarvis.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class JarvisSearchProviderTest {
    private val google: JarvisSearchProvider = GoogleWebSearchProvider()
    private val duckDuckGo: JarvisSearchProvider = DuckDuckGoSearchProvider()

    @Test
    fun googleWebSearchUsesSafeSearchAndEncodedQuery() {
        assertEquals("https://www.google.com/search?q=solar+system&safe=active", google.buildSearchUrl("solar system", "web"))
    }

    @Test
    fun googleImageAndVideoModesUseTheirSearchVerticals() {
        assertEquals("https://www.google.com/search?q=peacock&safe=active&tbm=isch", google.buildSearchUrl("peacock", "images"))
        assertEquals("https://www.google.com/search?q=space+documentary&safe=active&tbm=vid", google.buildSearchUrl("space documentary", "videos"))
    }

    @Test
    fun unknownGoogleModeFallsBackToWeb() {
        assertEquals("https://www.google.com/search?q=weather&safe=active", google.buildSearchUrl("weather", "other"))
    }

    @Test
    fun duckDuckGoWebSearchUsesSafeSearch() {
        assertEquals("https://duckduckgo.com/?q=solar+system&kp=1", duckDuckGo.buildSearchUrl("solar system", "web"))
    }

    @Test
    fun duckDuckGoImageAndVideoModesStayOnDuckDuckGo() {
        assertEquals("https://duckduckgo.com/?q=peacock&kp=1&iax=images&ia=images", duckDuckGo.buildSearchUrl("peacock", "images"))
        assertEquals("https://duckduckgo.com/?q=space+documentary&kp=1&iax=videos&ia=videos", duckDuckGo.buildSearchUrl("space documentary", "videos"))
    }

    @Test
    fun bothProvidersEncodeMarathiQueriesAndReservedCharacters() {
        val query = "मोराचा फोटो & व्हिडिओ"
        assertEquals(
            "https://www.google.com/search?q=%E0%A4%AE%E0%A5%8B%E0%A4%B0%E0%A4%BE%E0%A4%9A%E0%A4%BE+%E0%A4%AB%E0%A5%8B%E0%A4%9F%E0%A5%8B+%26+%E0%A4%B5%E0%A5%8D%E0%A4%B9%E0%A4%BF%E0%A4%A1%E0%A4%BF%E0%A4%93&safe=active",
            google.buildSearchUrl(query, "web")
        )
        assertEquals(
            "https://duckduckgo.com/?q=%E0%A4%AE%E0%A5%8B%E0%A4%B0%E0%A4%BE%E0%A4%9A%E0%A4%BE+%E0%A4%AB%E0%A5%8B%E0%A4%9F%E0%A5%8B+%26+%E0%A4%B5%E0%A5%8D%E0%A4%B9%E0%A4%BF%E0%A4%A1%E0%A4%BF%E0%A4%93&kp=1",
            duckDuckGo.buildSearchUrl(query, "web")
        )
    }

    @Test
    fun sourceLabelShowsHostAndDoesNotTreatHttpsAsProofOfTrust() {
        assertEquals(
            "स्रोत: example.com • HTTPS • साइटची सत्यता वेगळी तपासा",
            JarvisSearchSourceLabel.fromUrl("https://www.example.com/article")
        )
        assertEquals(
            "स्रोत: example.com • असुरक्षित HTTP",
            JarvisSearchSourceLabel.fromUrl("http://example.com")
        )
    }

    @Test
    fun sourceLabelRejectsInvalidAndNonWebSchemes() {
        assertEquals("स्रोत: ओळखता आला नाही", JarvisSearchSourceLabel.fromUrl("javascript:alert(1)"))
        assertEquals("स्रोत: ओळखता आला नाही", JarvisSearchSourceLabel.fromUrl("not a url"))
        assertEquals("स्रोत: ओळखता आला नाही", JarvisSearchSourceLabel.fromUrl(null))
    }

    @Test
    fun providerSelectionDefaultsSafelyToGoogle() {
        assertEquals("https://www.google.com/search?q=test&safe=active", JarvisSearchProviders.current().buildSearchUrl("test", "web"))
        assertEquals("https://duckduckgo.com/?q=test&kp=1", JarvisSearchProviders.current("duckduckgo").buildSearchUrl("test", "web"))
        assertEquals("https://www.google.com/search?q=test&safe=active", JarvisSearchProviders.current("unknown").buildSearchUrl("test", "web"))
    }
}
