package com.jarvis.ai

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.URLUtil
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.net.URLEncoder
import java.util.Locale

/** In-app web/image/video search with explicit confirmation before saving files. */
class JarvisSearchActivity : Activity() {
    private lateinit var searchInput: EditText
    private lateinit var webView: WebView
    private lateinit var sourceStatus: TextView
    private var searchMode = "web"
    private var searchProvider = "google"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        searchProvider = getSharedPreferences("jarvis_search", MODE_PRIVATE).getString("provider", "google") ?: "google"
        buildScreen()
        searchMode = intent.getStringExtra(EXTRA_MODE)?.takeIf { it in setOf("web", "images", "videos") } ?: "web"
        val initial = intent.getStringExtra(EXTRA_QUERY).orEmpty()
        if (initial.isNotBlank()) {
            searchInput.setText(initial)
            performSearch(initial)
        } else {
            performSearch("popular science and useful information")
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(10, 14, 18))
            setPadding(12, 12, 12, 8)
        }
        val heading = TextView(this).apply {
            text = "J.A.R.V.I.S  •  SEARCH"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(4, 8, 4, 12)
        }
        root.addView(heading, LinearLayout.LayoutParams(-1, -2))

        val searchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        searchInput = EditText(this).apply {
            hint = "काय शोधायचे आहे?"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setBackgroundColor(Color.rgb(35, 43, 50))
            setPadding(12, 4, 12, 4)
            setSelectAllOnFocus(false)
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) {
                    performSearch(searchInput.text.toString())
                    true
                } else false
            }
        }
        searchRow.addView(searchInput, LinearLayout.LayoutParams(0, 52, 1f))
        val go = Button(this).apply {
            text = "शोधा"
            setOnClickListener { performSearch(searchInput.text.toString()) }
        }
        searchRow.addView(go, LinearLayout.LayoutParams(-2, 52))
        root.addView(searchRow)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf("वेब" to "web", "फोटो" to "images", "व्हिडिओ" to "videos").forEach { (label, mode) ->
            tabs.addView(Button(this).apply {
                text = label
                setOnClickListener {
                    searchMode = mode
                    performSearch(searchInput.text.toString())
                }
            }, LinearLayout.LayoutParams(0, 48, 1f))
        }
        root.addView(tabs)

        val providerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf("Google" to "google", "DuckDuckGo" to "duckduckgo").forEach { (label, provider) ->
            providerRow.addView(Button(this).apply {
                text = if (searchProvider == provider) "✓ " + label else label
                setOnClickListener {
                    searchProvider = provider
                    getSharedPreferences("jarvis_search", MODE_PRIVATE).edit().putString("provider", provider).apply()
                    val selectedIndex = if (provider == "google") 0 else 1
                    for (index in 0 until providerRow.childCount) {
                        val button = providerRow.getChildAt(index) as? Button ?: continue
                        val name = if (index == 0) "Google" else "DuckDuckGo"
                        button.text = if (index == selectedIndex) "✓ " + name else name
                    }
                    performSearch(searchInput.text.toString())
                }
            }, LinearLayout.LayoutParams(0, 44, 1f))
        }
        root.addView(providerRow)

        val hint = TextView(this).apply {
            text = "फोटोवर थोडा वेळ दाबून ठेवा → Gallery मध्ये सेव्ह करा. इतर फाइल्स Downloads मध्ये जातील."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(4, 6, 4, 8)
        }
        root.addView(hint)

        sourceStatus = TextView(this).apply {
            text = "स्रोत: शोध सुरू झाल्यावर येथे दिसेल"
            textSize = 11f
            setTextColor(Color.LTGRAY)
            setPadding(4, 2, 4, 8)
        }
        root.addView(sourceStatus, LinearLayout.LayoutParams(-1, -2))

        webView = WebView(this).apply {
            // Search pages need JavaScript, but must not gain access to local app files.
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.safeBrowsingEnabled = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    sourceStatus.text = JarvisSearchSourceLabel.fromUrl(url)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    sourceStatus.text = JarvisSearchSourceLabel.fromUrl(url)
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return true
                    // Search results may navigate only over TLS. Do not hand off
                    // intent:, file:, content:, javascript:, or cleartext HTTP links.
                    // This keeps the search WebView isolated from external app actions.
                    return uri.scheme != "https" || uri.host.isNullOrBlank() || !uri.userInfo.isNullOrBlank()
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: android.webkit.SslErrorHandler?,
                    error: android.net.http.SslError?
                ) {
                    // Never let a certificate warning be bypassed inside JARVIS.
                    handler?.cancel()
                }
            }
            setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
                askToDownload(url, contentDisposition, mimeType)
            })
            setOnLongClickListener {
                val hit = hitTestResult
                val imageUrl = hit.extra
                if ((hit.type == WebView.HitTestResult.IMAGE_TYPE ||
                        hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                    !imageUrl.isNullOrBlank()) {
                    askToDownload(imageUrl, null, "image/*")
                    true
                } else false
            }
        }
        root.addView(webView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun performSearch(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isBlank()) {
            Toast.makeText(this, "काय शोधायचे ते लिहा किंवा सांगा.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!JarvisDownloadPolicy.isAllowedSearch(query)) {
            Toast.makeText(this, "या प्रकारचा अश्लील मजकूर शोधणे JARVIS मध्ये बंद आहे.", Toast.LENGTH_LONG).show()
            return
        }
        webView.loadUrl(JarvisSearchProviders.current(searchProvider).buildSearchUrl(query, searchMode))
    }

    private fun askToDownload(url: String, contentDisposition: String?, mimeType: String?) {
        val safeUri = try { Uri.parse(url) } catch (_: Exception) { null }
        if (safeUri == null || safeUri.scheme != "https") {
            Toast.makeText(this, "हा download link सुरक्षित नाही.", Toast.LENGTH_LONG).show()
            return
        }
        val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val fileName = guessedName.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "jarvis_download" }
        // Some image hosts omit Content-Type on the first response. Infer only from
        // a known filename extension; never promote an unknown file to a safe type.
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val actualMime = mimeType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }
            ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: ""
        if (actualMime.isBlank() || !JarvisDownloadPolicy.isAllowedDownload(url, fileName, actualMime)) {
            Toast.makeText(this, "ही executable किंवा असुरक्षित फाइल JARVIS डाउनलोड करणार नाही.", Toast.LENGTH_LONG).show()
            return
        }
        val isImage = actualMime.startsWith("image/") ||
            fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")
        val isVideo = actualMime.startsWith("video/") ||
            fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("mp4", "webm", "mov", "m4v")
        val directory = when { isImage -> "Pictures/JARVIS (Gallery)"; isVideo -> "Movies/JARVIS (Gallery)"; else -> "Download/JARVIS" }
        AlertDialog.Builder(this)
            .setTitle(if (isImage) "Gallery मध्ये सेव्ह करायचा?" else "फाइल डाउनलोड करायची?")
            .setMessage("फाइल: $fileName\nस्रोत: ${safeUri.host ?: "वेबसाइट"}\nजागा: $directory\n\nफाइल उघडण्यापूर्वी तिचा स्रोत तपासा.")
            .setNegativeButton("रद्द करा", null)
            .setPositiveButton("डाउनलोड") { _, _ -> enqueueDownload(url, fileName, actualMime, isImage, isVideo) }
            .show()
    }

    private fun enqueueDownload(url: String, fileName: String, mimeType: String, isImage: Boolean, isVideo: Boolean) {
        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setDescription("J.A.R.V.I.S • Download")
                setMimeType(mimeType)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
                allowScanningByMediaScanner()
                val folder = when { isImage -> Environment.DIRECTORY_PICTURES; isVideo -> Environment.DIRECTORY_MOVIES; else -> Environment.DIRECTORY_DOWNLOADS }
                setDestinationInExternalPublicDir(folder, "JARVIS/$fileName")
            }
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            val message = when { isImage -> "डाउनलोड सुरू. पूर्ण झाल्यावर फोटो Gallery मध्ये दिसेल."; isVideo -> "डाउनलोड सुरू. पूर्ण झाल्यावर व्हिडिओ Gallery मध्ये दिसेल."; else -> "डाउनलोड सुरू केले आहे. पूर्ण झाल्यावर Downloads मध्ये दिसेल." }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "डाउनलोड सुरू करता आले नाही: ${e.message ?: "त्रुटी"}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_QUERY = "com.jarvis.ai.extra.SEARCH_QUERY"
        const val EXTRA_MODE = "com.jarvis.ai.extra.SEARCH_MODE"
    }
}
