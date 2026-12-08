package com.jarvis.ai

import java.util.Locale

/** Conservative policy for in-app search and user-confirmed downloads. */
object JarvisDownloadPolicy {
    private val blockedSearchTerms = listOf(
        "porn", "porno", "xxx", "hentai", "sex video", "adult video",
        "explicit video", "nude video", "नग्न व्हिडिओ", "अश्लील व्हिडिओ",
        "पोर्न", "सेक्स व्हिडिओ", "अश्लील चित्रफीत"
    )
    private val blockedExtensions = setOf(
        "apk", "aab", "exe", "msi", "bat", "cmd", "com", "scr", "ps1",
        "sh", "bash", "dex", "so", "jar", "class", "appx", "dmg", "pkg", "html", "htm", "svg", "mhtml"
    )

    fun isAllowedSearch(query: String): Boolean {
        val normalized = query.lowercase(Locale.ROOT)
        return blockedSearchTerms.none { normalized.contains(it) }
    }

    fun isAllowedDownload(url: String, fileName: String, mimeType: String): Boolean {
        val normalizedUrl = url.lowercase(Locale.ROOT)
        if (!normalizedUrl.startsWith("https://") && !normalizedUrl.startsWith("http://")) return false
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension in blockedExtensions) return false
        val mime = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
        if (mime in setOf("application/x-msdownload", "application/x-executable", "application/x-dosexec")) return false
        return true
    }
}
