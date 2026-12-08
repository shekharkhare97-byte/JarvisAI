package com.jarvis.ai

import java.net.URLEncoder

/** Search backend contract. Downloads still require policy checks and user confirmation. */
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

internal class DuckDuckGoSearchProvider : JarvisSearchProvider {
    override fun buildSearchUrl(query: String, mode: String): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val vertical = when (mode.lowercase()) {
            "images" -> "&iax=images&ia=images"
            "videos" -> "&iax=videos&ia=videos"
            else -> ""
        }
        return "https://duckduckgo.com/?q=$encoded&kp=1$vertical"
    }
}

internal object JarvisSearchProviders {
    fun current(providerId: String = "google"): JarvisSearchProvider =
        when (providerId.lowercase()) {
            "duckduckgo", "ddg" -> DuckDuckGoSearchProvider()
            else -> GoogleWebSearchProvider()
        }
}
