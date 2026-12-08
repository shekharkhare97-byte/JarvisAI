package com.jarvis.ai

import java.net.URLEncoder

/**
 * Search backend contract. The current backend opens Google result pages;
 * alternate legal/free providers can be added without changing the Activity.
 */
internal interface JarvisSearchProvider {
    fun buildSearchUrl(query: String, mode: String): String
}

internal class GoogleWebSearchProvider : JarvisSearchProvider {
    override fun buildSearchUrl(query: String, mode: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val vertical = when (mode.lowercase()) {
            "images" -> "&tbm=isch"
            "videos" -> "&tbm=vid"
            else -> ""
        }
        return "https://www.google.com/search?q=$encoded&safe=active$vertical"
    }
}

internal object JarvisSearchProviders {
    // Keep backend selection in one place for future provider/API integration.
    fun current(): JarvisSearchProvider = GoogleWebSearchProvider()
}
