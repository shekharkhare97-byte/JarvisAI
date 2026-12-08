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
    fun blocksExecutableAndNonHttpDownloads() {
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("https://example.com/app.apk", "app.apk", "application/vnd.android.package-archive"))
        assertFalse(JarvisDownloadPolicy.isAllowedDownload("file:///sdcard/private.jpg", "private.jpg", "image/jpeg"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/photo.jpg", "photo.jpg", "image/jpeg"))
        assertTrue(JarvisDownloadPolicy.isAllowedDownload("https://example.com/guide.pdf", "guide.pdf", "application/pdf"))
    }
}
