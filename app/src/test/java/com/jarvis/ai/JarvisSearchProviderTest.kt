package com.jarvis.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class JarvisSearchProviderTest {
    private val provider: JarvisSearchProvider = GoogleWebSearchProvider()

    @Test
    fun webSearchUsesSafeSearchAndEncodedQuery() {
        assertEquals("https://www.google.com/search?q=solar+system&safe=active", provider.buildSearchUrl("solar system", "web"))
    }

    @Test
    fun imageAndVideoModesUseTheirOwnSearchVerticals() {
        assertEquals("https://www.google.com/search?q=peacock&safe=active&tbm=isch", provider.buildSearchUrl("peacock", "images"))
        assertEquals("https://www.google.com/search?q=space+documentary&safe=active&tbm=vid", provider.buildSearchUrl("space documentary", "videos"))
    }

    @Test
    fun unknownModeFallsBackToWeb() {
        assertEquals("https://www.google.com/search?q=weather&safe=active", provider.buildSearchUrl("weather", "other"))
    }
}
