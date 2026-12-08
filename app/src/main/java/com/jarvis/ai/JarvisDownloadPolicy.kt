package com.jarvis.ai

import java.net.URI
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
        "sh", "bash", "dex", "so", "jar", "class", "appx", "dmg", "pkg",
        "html", "htm", "svg", "mhtml", "js", "jse", "vbs", "wsf", "hta"
    )
    private val allowedExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif",
        "mp4", "webm", "mov", "m4v", "mp3", "m4a", "wav", "ogg",
        "pdf", "txt", "csv", "rtf", "doc", "docx", "xls", "xlsx",
        "ppt", "pptx", "odt", "ods", "odp"
    )
    private val allowedMimeTypes = setOf(
        "application/pdf", "text/plain", "text/csv", "text/rtf",
        "application/rtf", "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    )

    fun isAllowedSearch(query: String): Boolean {
        val normalized = query.lowercase(Locale.ROOT)
        return blockedSearchTerms.none { normalized.contains(it) }
    }

    fun isAllowedDownload(url: String, fileName: String, mimeType: String): Boolean {
        val uri = try { URI(url) } catch (_: Exception) { return false }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") return false
        if (uri.host.isNullOrBlank() || !uri.userInfo.isNullOrBlank()) return false

        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension.isBlank() || extension in blockedExtensions || extension !in allowedExtensions) return false

        val mime = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
        if (mime in setOf(
                "application/x-msdownload", "application/x-executable",
                "application/x-dosexec", "application/vnd.android.package-archive",
                "application/java-archive", "application/x-sh", "text/html",
                "image/svg+xml", "application/octet-stream"
            )) return false

        val expectedMimeTypes = when (extension) {
            "jpg", "jpeg" -> setOf("image/jpeg")
            "png" -> setOf("image/png")
            "gif" -> setOf("image/gif")
            "webp" -> setOf("image/webp")
            "bmp" -> setOf("image/bmp", "image/x-ms-bmp")
            "heic" -> setOf("image/heic", "image/heif")
            "avif" -> setOf("image/avif")
            "mp4", "m4v" -> setOf("video/mp4", "video/x-m4v")
            "webm" -> setOf("video/webm")
            "mov" -> setOf("video/quicktime")
            "mp3" -> setOf("audio/mpeg")
            "m4a" -> setOf("audio/mp4", "audio/x-m4a")
            "wav" -> setOf("audio/wav", "audio/x-wav")
            "ogg" -> setOf("audio/ogg", "application/ogg")
            "pdf" -> setOf("application/pdf")
            "txt" -> setOf("text/plain")
            "csv" -> setOf("text/csv", "application/csv")
            "rtf" -> setOf("text/rtf", "application/rtf")
            "doc" -> setOf("application/msword")
            "docx" -> setOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document")
            "xls" -> setOf("application/vnd.ms-excel")
            "xlsx" -> setOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            "ppt" -> setOf("application/vnd.ms-powerpoint")
            "pptx" -> setOf("application/vnd.openxmlformats-officedocument.presentationml.presentation")
            "odt" -> setOf("application/vnd.oasis.opendocument.text")
            "ods" -> setOf("application/vnd.oasis.opendocument.spreadsheet")
            "odp" -> setOf("application/vnd.oasis.opendocument.presentation")
            else -> emptySet()
        }
        return mime in expectedMimeTypes
    }
}
