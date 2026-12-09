package com.jarvis.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisDownloadPolicyTest {
    @Test
    fun blocksExplicitAdultVideoSearches() {
        assertFalse(JarvisDownloadPolicy.isAllowedSearch("download porn videos"))
        assertFalse(JarvisDownloadPolicy.isAllowedSearch("अश्लील व्हिडिओ शोध"))
        assertTrue(JarvisDownloadPolicy.isAllowedSearch("search educational videos"))
    }

    @Test
    fun allowsCommonMediaAndDocumentsWithMatchingTypes() {
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/photo.jpg", "photo.jpg", "image/jpeg"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/photo.jpg", "photo.jpg", "image/*"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/photo.webp", "photo.webp", "image/*"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/guide.pdf", "guide.pdf", "image/*"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/page.svg", "page.svg", "image/*"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/clip.mp4", "clip.mp4", "video/mp4"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/guide.pdf", "guide.pdf", "application/pdf"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/notes.txt", "notes.txt", "text/plain"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("http://example.com/photo.jpg", "photo.jpg", "image/jpeg"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/guide.docx", "guide.docx", "application/pdf"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/notes.csv", "notes.csv", "application/vnd.android.package-archive"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/report.docx", "report.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
    }

    @Test
    fun acceptsMimeParametersButRejectsMismatchedOrUnknownTypes() {
        assertTrue(JarvisDownloadPolicy.isAllowedDownload(
            "https://example.com/photo.jpg", "photo.jpg", "image/jpeg; charset=binary"
        ))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload(
            "https://example.com/photo.jpg", "photo.jpg", ""
        ))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload(
            "https://example.com/photo.jpg", "photo.jpg", "application/octet-stream"
        ))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload(
            "https://example.com/guide.pdf", "guide.pdf", "text/html"
        ))
    }

    @Test
    fun blocksExecutableSpoofedUnknownAndUnsafeDownloads() {
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/app.apk", "app.apk", "application/vnd.android.package-archive"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/photo.jpg", "photo.jpg", "application/vnd.android.package-archive"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/file.bin", "file.bin", "application/octet-stream"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://user:pass@example.com/photo.jpg", "photo.jpg", "image/jpeg"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("file:///sdcard/private.jpg", "private.jpg", "image/jpeg"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/page.svg", "page.svg", "image/svg+xml"))
    }
}
