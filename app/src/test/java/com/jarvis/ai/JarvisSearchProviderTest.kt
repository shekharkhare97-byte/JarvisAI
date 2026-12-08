package com.jarvis.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class JarvisSearchProviderTest {
    private val google: JarvisSearchProvider = GoogleWebSearchProvider()
    private val duckDuckGo: JarvisSearchProvider = DuckDuckGoSearchProvider()

    @Test
    fun webSearchUsesSafeSearchAndEncodedQuery() {
        assertEquals("https://www.google.com/search?q=solar+system&safe=active", google.buildSearchUrl("solar system", "web"))
    }

    @Test
    fun imageAndVideoModesUseTheirOwnSearchVerticals() {
        assertEquals("https://www.google.com/search?q=peacock&safe=active&tbm=isch", google.buildSearchUrl("peacock", "images"))
        assertEquals("https://www.google.com/search?q=space+documentary&safe=active&tbm=vid", google.buildSearchUrl("space documentary", "videos"))
    }

    @Test
    fun unknownModeFallsBackToWeb() {
        assertEquals("https://www.google.com/search?q=weather&safe=active", google.buildSearchUrl("weather", "other"))
    }

    @Test
    fun duckDuckGoProvidesSafeAlternateWebSearch() {
        assertEquals("https://html.duckduckgo.com/html/?q=solar+system&kp=1", duckDuckGo.buildSearchUrl("solar system", "web"))
    }

    @Test
    fun duckDuckGoUsesGoogleForImageAndVideoVerticals() {
        assertEquals("https://www.google.com/search?q=peacock&safe=active&tbm=isch", duckDuckGo.buildSearchUrl("peacock", "images"))
        assertEquals("https://www.google.com/search?q=space+documentary&safe=active&tbm=vid", duckDuckGo.buildSearchUrl("space documentary", "videos"))
    }

    @Test
    fun providerSelectionDefaultsSafelyToGoogle() {
        assertEquals("https://www.google.com/search?q=test&safe=active", JarvisSearchProviders.current().buildSearchUrl("test", "web"))
        assertEquals("https://html.duckduckgo.com/html/?q=test&kp=1", JarvisSearchProviders.current("duckduckgo").buildSearchUrl("test", "web"))
        assertEquals("https://www.google.com/search?q=test&safe=active", JarvisSearchProviders.current("unknown").buildSearchUrl("test", "web"))
    }
}
