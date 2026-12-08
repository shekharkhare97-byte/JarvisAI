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
    fun providerSelectionDefaultsSafelyToGoogle() {
        assertEquals("https://www.google.com/search?q=test&safe=active", JarvisSearchProviders.current().buildSearchUrl("test", "web"))
        assertEquals("https://duckduckgo.com/?q=test&kp=1", JarvisSearchProviders.current("duckduckgo").buildSearchUrl("test", "web"))
        assertEquals("https://www.google.com/search?q=test&safe=active", JarvisSearchProviders.current("unknown").buildSearchUrl("test", "web"))
    }
}
