package com.safar.browser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.security.KeyChain
import android.view.ViewGroup
import android.webkit.ClientCertRequest
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.safar.browser.R
import com.safar.browser.data.SavedCredential
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.roundToInt

data class SslPromptRequest(
    val tabId: String,
    val url: String,
    val host: String,
    val fingerprint: String,
    val reasonResId: Int,
    val handler: SslErrorHandler
)

class WebViewPool(
    private val context: Context,
    private val isAdBlockEnabled: () -> Boolean,
    private val isDesktopMode: () -> Boolean,
    private val currentTextZoom: () -> Int,
    private val isPrivateTab: (tabId: String) -> Boolean,
    private val isSavePasswordsEnabled: () -> Boolean,
    private val getCredentialForUrl: (tabId: String, url: String) -> Pair<SavedCredential, Boolean>?,
    private val onCredentialPopulated: (credentialId: String) -> Unit,
    private val onProgressChanged: (tabId: String, progress: Int) -> Unit,
    private val onPageStarted: (tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean, isOffline: Boolean) -> Unit,
    private val onPageFinished: (tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onTitleReceived: (tabId: String, title: String?) -> Unit,
    private val onHistoryUpdated: (tabId: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onCannotGoBack: (tabId: String) -> Unit,
    private val onMainFrameError: (tabId: String) -> Unit,
    private val onOpenLinkError: () -> Unit,
    private val onMessageRes: (Int) -> Unit,
    private val onSslError: (SslPromptRequest) -> Unit,
    private val onLinkLongPress: (String) -> Unit,
    private val onCreateNewTabForWindow: () -> String,
    private val onCredentialsSubmitted: (tabId: String, url: String, title: String?, username: String, password: String) -> Unit,
    private val onThumbnailUpdated: (tabId: String, bitmap: ImageBitmap) -> Unit,
    private val onThumbnailRemoved: (tabId: String) -> Unit,
    private val onWebArchiveSaved: (url: String, title: String, archivePath: String) -> Unit
) {
    private val webViews = mutableMapOf<String, WebView>()
    private val pendingNavUrls = mutableMapOf<String, String>()
    private val lastTopLevelUrls = mutableMapOf<String, String>()
    private val offlineTabs = mutableSetOf<String>()
    private val loadingOfflineTabs = mutableSetOf<String>()
    private val offlineTabDisplay = mutableMapOf<String, Pair<String, String>>()
    private val offlineArchiveInfo = mutableMapOf<String, Triple<String, String, String>>()
    private val offlineMhtTokenMap = ConcurrentHashMap<String, File>()
    private val homeTabs = mutableSetOf<String>()
    private val pausedTabs = mutableSetOf<String>()
    private val appliedDesktopMode = mutableMapOf<String, Boolean>()
    private val appliedTextZoom = mutableMapOf<String, Int>()
    private val lastInjectedUrls = mutableMapOf<String, String>()
    private val lastFindQuery = mutableMapOf<String, String>()
    private val sessionApprovedCerts = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val ioExecutor = Executors.newFixedThreadPool(4)
    private val mainHandler = Handler(Looper.getMainLooper())

    init {
        runCatching { CookieManager.getInstance().setAcceptCookie(true) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            runCatching { WebView.startSafeBrowsing(context.applicationContext, null) }
        }
        ioExecutor.execute {
            runCatching { TlsChainVerifier.preloadAnchors(context) }
        }
    }

    fun approveSslPrompt(prompt: SslPromptRequest) {
        if (prompt.host.isNotEmpty() && prompt.fingerprint.isNotEmpty()) {
            sessionApprovedCerts.add("${prompt.host}|${prompt.fingerprint}")
        }
        prompt.handler.proceed()
    }

    fun isTabOffline(tabId: String): Boolean = tabId in offlineTabs

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun getOrCreate(tabId: String, desktopMode: Boolean): WebView {
        webViews[tabId]?.let { existing ->
            if (appliedDesktopMode[tabId] != desktopMode) {
                applyDesktopSetting(tabId, existing, desktopMode)
            }
            val targetZoom = currentTextZoom()
            if (appliedTextZoom[tabId] != targetZoom) {
                existing.settings.textZoom = targetZoom
                appliedTextZoom[tabId] = targetZoom
            }
            return existing
        }

        val privateMode = isPrivateTab(tabId)
        val webView = WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }

            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = !privateMode
                databaseEnabled = !privateMode
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                saveFormData = false
                setGeolocationEnabled(false)
                setNeedInitialFocus(false)
                cacheMode = if (privateMode) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                loadsImagesAutomatically = true
                mediaPlaybackRequiresUserGesture = false
                offscreenPreRaster = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }
                val initialZoom = currentTextZoom()
                textZoom = initialZoom
                appliedTextZoom[tabId] = initialZoom
            }
            applyDesktopSetting(tabId, this, desktopMode)

            val selfWebView = this
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onLoginFormReady(reportedUrl: String?) {
                        mainHandler.post {
                            if (tabId in offlineTabs || tabId in homeTabs || isPrivateTab(tabId)) return@post
                            val currentUrl = selfWebView.url ?: reportedUrl ?: return@post
                            if (!BrowserSecurityHelper.isHttpOrHttps(currentUrl)) return@post
                            val effectiveUrl = resolveTrustedOriginUrl(tabId, currentUrl, reportedUrl)
                            syncAndPopulateSavedCredentials(tabId, selfWebView, effectiveUrl, includeFlagSync = false)
                        }
                    }

                    @JavascriptInterface
                    fun onCredentialSubmitted(
                        username: String?,
                        password: String?,
                        reportedUrl: String?
                    ) {
                        val cleanPass = password ?: return
                        if (cleanPass.isBlank() || cleanPass.length > 1024) return
                        val cleanUser = username?.trim().orEmpty()
                        if (cleanUser.length > 512) return
                        mainHandler.post {
                            if (tabId in offlineTabs || isPrivateTab(tabId) || !isSavePasswordsEnabled()) {
                                return@post
                            }
                            val currentUrl = selfWebView.url ?: reportedUrl ?: return@post
                            if (!BrowserSecurityHelper.isHttpOrHttps(currentUrl)) return@post
                            val effectiveUrl = resolveTrustedOriginUrl(tabId, currentUrl, reportedUrl)
                            onCredentialsSubmitted(
                                tabId,
                                effectiveUrl,
                                selfWebView.title,
                                cleanUser,
                                cleanPass
                            )
                        }
                    }
                },
                "SafarAuthBridge"
            )

            setOnLongClickListener { view ->
                val wv = view as? WebView ?: return@setOnLongClickListener false
                val result = wv.hitTestResult
                if (result.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                ) {
                    val fallbackUrl = result.extra
                    val handler = Handler(Looper.getMainLooper()) { message ->
                        val resolved = message.data.getString("url") ?: fallbackUrl
                        if (!resolved.isNullOrBlank() && BrowserSecurityHelper.isHttpOrHttps(resolved)) {
                            onLinkLongPress(resolved)
                        }
                        true
                    }
                    wv.requestFocusNodeHref(handler.obtainMessage())
                    true
                } else {
                    false
                }
            }

            setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                if (!BrowserSecurityHelper.isHttpOrHttps(url)) {
                    onMessageRes(R.string.msg_downloads_unavailable)
                    return@setDownloadListener
                }
                try {
                    val filename = BrowserSecurityHelper.sanitizeDownloadFilename(
                        url,
                        contentDisposition,
                        mimetype
                    )
                    val request = DownloadManager.Request(Uri.parse(url)).apply {
                        setMimeType(mimetype)
                        addRequestHeader("User-Agent", userAgent)
                        runCatching { CookieManager.getInstance().getCookie(url) }
                            .getOrNull()
                            ?.takeIf { it.isNotBlank() }
                            ?.let { addRequestHeader("Cookie", it) }
                        setTitle(filename)
                        setNotificationVisibility(
                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )
                        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                    }
                    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                    dm?.enqueue(request)
                    onMessageRes(R.string.msg_download_started)
                } catch (_: Exception) {
                    onMessageRes(R.string.msg_downloads_unavailable)
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    val reqUri = request.url ?: return null
                    val reqUrlStr = reqUri.toString()

                    // Serve legacy MHT archive safely without file:// access
                    if (reqUrlStr.startsWith(OFFLINE_MHT_PREFIX)) {
                        val token = reqUrlStr.removePrefix(OFFLINE_MHT_PREFIX)
                        val file = offlineMhtTokenMap[token]
                        if (file != null && file.exists() && file.isFile) {
                            return runCatching {
                                WebResourceResponse(
                                    "multipart/related",
                                    "utf-8",
                                    FileInputStream(file)
                                )
                            }.getOrNull()
                        }
                        return emptyBlockedResponse()
                    }

                    // Block non-offline subresource requests when viewing an offline snapshot
                    if (tabId in offlineTabs && !request.isForMainFrame &&
                        !reqUrlStr.startsWith(OFFLINE_BASE_URL)
                    ) {
                        return emptyBlockedResponse()
                    }

                    if (isAdBlockEnabled() && !request.isForMainFrame) {
                        val host = reqUri.host?.lowercase().orEmpty()
                        if (BrowserSecurityHelper.isAdOrTrackerHost(host)) {
                            return emptyBlockedResponse()
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (tabId in homeTabs || url.isNullOrBlank()) return
                    if (url.equals("about:blank", ignoreCase = true) && tabId !in offlineTabs) return

                    if (url.startsWith(OFFLINE_BASE_URL, ignoreCase = true)) {
                        if (tabId !in offlineTabs && offlineArchiveInfo.containsKey(tabId)) {
                            offlineTabs.add(tabId)
                            view.settings.javaScriptEnabled = false
                            view.settings.cacheMode = WebSettings.LOAD_CACHE_ONLY
                        }
                    } else {
                        exitOfflineModeIfNeeded(tabId, view)
                    }

                    val (displayUrl, _) = resolveDisplayInfo(tabId, url)
                    pendingNavUrls[tabId] = displayUrl
                    if (tabId !in offlineTabs && BrowserSecurityHelper.isHttpOrHttps(url)) {
                        lastTopLevelUrls[tabId] = url
                    }
                    lastInjectedUrls.remove(tabId)
                    lastFindQuery.remove(tabId)
                    onPageStarted(tabId, displayUrl, view.canGoBack(), view.canGoForward(), tabId in offlineTabs)
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    loadingOfflineTabs.remove(tabId)
                    if (tabId in homeTabs || url.isNullOrBlank()) return
                    if (url.equals("about:blank", ignoreCase = true) && tabId !in offlineTabs) return

                    val (displayUrl, savedTitle) = resolveDisplayInfo(tabId, url)
                    val resolvedTitle = view.title?.takeIf {
                        it.isNotBlank() &&
                            !it.startsWith("file://", ignoreCase = true) &&
                            !it.startsWith(OFFLINE_BASE_URL, ignoreCase = true)
                    } ?: savedTitle

                    pendingNavUrls[tabId] = displayUrl
                    if (tabId !in offlineTabs && BrowserSecurityHelper.isHttpOrHttps(url)) {
                        lastTopLevelUrls[tabId] = url
                    }
                    onPageFinished(tabId, displayUrl, resolvedTitle, view.canGoBack(), view.canGoForward())

                    if (tabId !in offlineTabs && BrowserSecurityHelper.isHttpOrHttps(url)) {
                        val hasSavedForSite = !isPrivateTab(tabId) && getCredentialForUrl(tabId, url) != null
                        if (isSavePasswordsEnabled() || hasSavedForSite) {
                            injectLoginDetectionJs(tabId, view, url, forceRescan = true)
                        }
                        syncAndPopulateSavedCredentials(tabId, view, url, includeFlagSync = true)
                    }
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (tabId in homeTabs) return
                    onHistoryUpdated(tabId, view.canGoBack(), view.canGoForward())
                    if (tabId !in offlineTabs &&
                        !url.isNullOrBlank() &&
                        BrowserSecurityHelper.isHttpOrHttps(url)
                    ) {
                        lastTopLevelUrls[tabId] = url
                        val hasSavedForSite = !isPrivateTab(tabId) && getCredentialForUrl(tabId, url) != null
                        if (lastInjectedUrls[tabId] != url && (isSavePasswordsEnabled() || hasSavedForSite)) {
                            injectLoginDetectionJs(tabId, view, url, forceRescan = false)
                        }
                        syncAndPopulateSavedCredentials(tabId, view, url, includeFlagSync = true)
                    }
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    super.onReceivedError(view, request, error)
                    if (tabId in homeTabs) return
                    if (request.isForMainFrame && tabId !in offlineTabs) {
                        onMainFrameError(tabId)
                    }
                }

                override fun onSafeBrowsingHit(
                    view: WebView,
                    request: WebResourceRequest,
                    threatType: Int,
                    callback: SafeBrowsingResponse
                ) {
                    callback.backToSafety(true)
                    onMainFrameError(tabId)
                }

                override fun onReceivedSslError(
                    view: WebView,
                    handler: SslErrorHandler,
                    error: SslError
                ) {
                    val errorUrl = error.url ?: view.url.orEmpty()
                    val parsedErrorUri = runCatching { Uri.parse(errorUrl) }.getOrNull()
                    val rawErrorHost = parsedErrorUri?.host?.lowercase()
                    val errorPort = parsedErrorUri?.port?.takeIf { it in 1..65535 } ?: 443
                    val errorHost = normalizeHost(errorUrl)
                    val leafCert = TlsChainVerifier.extractX509Certificate(error.certificate)
                    val fingerprint = TlsChainVerifier.fingerprintSha256(leafCert)

                    if (errorHost != null &&
                        fingerprint.isNotEmpty() &&
                        sessionApprovedCerts.contains("$errorHost|$fingerprint")
                    ) {
                        handler.proceed()
                        return
                    }

                    val activeHost = normalizeHost(view.url)
                    val pendingHost = normalizeHost(pendingNavUrls[tabId])
                    val isActiveHost = errorHost != null && (
                        (activeHost == null && pendingHost == null) ||
                            errorHost == activeHost ||
                            errorHost == pendingHost
                        )

                    val reasonRes = when (error.primaryError) {
                        SslError.SSL_UNTRUSTED -> R.string.ssl_reason_untrusted
                        SslError.SSL_EXPIRED -> R.string.ssl_reason_expired
                        SslError.SSL_IDMISMATCH -> R.string.ssl_reason_id_mismatch
                        SslError.SSL_NOTYETVALID -> R.string.ssl_reason_not_yet_valid
                        SslError.SSL_DATE_INVALID -> R.string.ssl_reason_date_invalid
                        else -> R.string.ssl_reason_invalid
                    }

                    val resolveResult: (Boolean) -> Unit = { verifiedViaAia ->
                        if (!webViews.containsKey(tabId)) {
                            handler.cancel()
                        } else if (verifiedViaAia) {
                            handler.proceed()
                        } else if (errorHost != null &&
                            fingerprint.isNotEmpty() &&
                            sessionApprovedCerts.contains("$errorHost|$fingerprint")
                        ) {
                            handler.proceed()
                        } else if (!isActiveHost) {
                            handler.cancel()
                        } else {
                            onSslError(
                                SslPromptRequest(
                                    tabId = tabId,
                                    url = errorUrl,
                                    host = errorHost.orEmpty(),
                                    fingerprint = fingerprint,
                                    reasonResId = reasonRes,
                                    handler = handler
                                )
                            )
                        }
                    }

                    if (error.primaryError == SslError.SSL_UNTRUSTED) {
                        val sslCert = error.certificate
                        ioExecutor.execute {
                            val verifiedViaAia = TlsChainVerifier.verifyWithAia(
                                host = rawErrorHost ?: errorHost,
                                sslCert = sslCert,
                                port = errorPort,
                                context = context
                            )
                            mainHandler.post { resolveResult(verifiedViaAia) }
                        }
                    } else {
                        resolveResult(false)
                    }
                }

                override fun onReceivedClientCertRequest(
                    view: WebView,
                    request: ClientCertRequest
                ) {
                    val activity = context.findActivity()
                    if (activity == null) {
                        request.cancel()
                        return
                    }
                    KeyChain.choosePrivateKeyAlias(
                        activity,
                        { alias ->
                            if (alias == null) {
                                request.cancel()
                            } else {
                                ioExecutor.execute {
                                    try {
                                        val privateKey = KeyChain.getPrivateKey(context, alias)
                                        val chain = KeyChain.getCertificateChain(context, alias)
                                        if (privateKey != null && chain != null) {
                                            request.proceed(privateKey, chain)
                                        } else {
                                            request.cancel()
                                        }
                                    } catch (_: Exception) {
                                        request.cancel()
                                    }
                                }
                            }
                        },
                        request.keyTypes,
                        request.principals,
                        request.host,
                        request.port,
                        null
                    )
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val uri = request.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return true

                    if (scheme == "http" || scheme == "https") {
                        val urlStr = uri.toString()
                        if (urlStr.startsWith(OFFLINE_BASE_URL)) {
                            return false
                        }
                        if (request.isForMainFrame) {
                            exitOfflineModeIfNeeded(tabId, view)
                            homeTabs.remove(tabId)
                            pendingNavUrls[tabId] = urlStr
                        }
                        return false
                    }

                    if (scheme == "about" || scheme == "blob") {
                        return false
                    }

                    if (scheme == "data") {
                        // Block top-level data: navigation to prevent phishing
                        return request.isForMainFrame
                    }

                    if (scheme == "file" || scheme == "javascript" || scheme == "vbscript" || scheme == "content") {
                        return true
                    }

                    BrowserSecurityHelper.tryLaunchSafeExternalUri(
                        context = context,
                        uri = uri,
                        isForMainFrame = request.isForMainFrame,
                        hasUserGesture = request.hasGesture()
                    )
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    if (tabId in homeTabs) return
                    onProgressChanged(tabId, newProgress)
                }

                override fun onReceivedTitle(view: WebView, title: String?) {
                    super.onReceivedTitle(view, title)
                    if (tabId in homeTabs || tabId in offlineTabs) return
                    if (!title.isNullOrBlank() &&
                        !title.startsWith(OFFLINE_BASE_URL, ignoreCase = true) &&
                        title != "about:blank"
                    ) {
                        onTitleReceived(tabId, title)
                    }
                }

                override fun onCreateWindow(
                    view: WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    if (!isUserGesture) return false
                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                    val newTabId = onCreateNewTabForWindow()
                    val newWebView = getOrCreate(newTabId, isDesktopMode())
                    transport.webView = newWebView
                    resultMsg.sendToTarget()
                    return true
                }
            }
        }

        webViews[tabId] = webView
        return webView
    }

    fun attachToContainer(
        container: FrameLayout,
        tabId: String,
        desktopMode: Boolean,
        urlToRestore: String? = null,
        offlineArchivePath: String? = null,
        titleToRestore: String? = null
    ) {
        val target = getOrCreate(tabId, desktopMode)
        val alreadyAttached = container.childCount == 1 && container.getChildAt(0) === target
        if (!alreadyAttached) {
            for (i in 0 until container.childCount) {
                val child = container.getChildAt(i) as? WebView
                if (child != null && child !== target) {
                    child.onPause()
                    webViews.entries.firstOrNull { it.value === child }?.key?.let { pausedTabs.add(it) }
                }
            }
            container.removeAllViews()
            (target.parent as? ViewGroup)?.removeView(target)
            container.addView(target)
            target.onResume()
            pausedTabs.remove(tabId)
        } else if (pausedTabs.remove(tabId)) {
            target.onResume()
        }

        if (!offlineArchivePath.isNullOrBlank()) {
            if (target.url.isNullOrEmpty() &&
                tabId !in offlineTabs &&
                tabId !in loadingOfflineTabs &&
                tabId !in homeTabs
            ) {
                loadSavedArchiveInternal(
                    tabId = tabId,
                    desktopMode = desktopMode,
                    archivePath = offlineArchivePath,
                    displayUrl = urlToRestore.orEmpty(),
                    title = titleToRestore.orEmpty(),
                    forceReload = false
                )
            }
            return
        }

        if (target.url.isNullOrEmpty() &&
            tabId !in offlineTabs &&
            tabId !in homeTabs &&
            pendingNavUrls[tabId] == null &&
            !urlToRestore.isNullOrBlank() &&
            BrowserSecurityHelper.isHttpOrHttps(urlToRestore)
        ) {
            pendingNavUrls[tabId] = urlToRestore
            target.loadUrl(urlToRestore)
        }
    }

    fun pauseContainer(container: FrameLayout) {
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i) as? WebView ?: continue
            child.onPause()
            webViews.entries.firstOrNull { it.value === child }?.key?.let { pausedTabs.add(it) }
        }
        container.removeAllViews()
    }

    fun flushCookiesAsync() {
        ioExecutor.execute {
            runCatching { CookieManager.getInstance().flush() }
        }
    }

    fun handleAction(action: WebViewAction, desktopMode: Boolean) {
        when (action) {
            is WebViewAction.LoadUrl -> {
                val webView = getOrCreate(action.tabId, desktopMode)
                try {
                    val parsed = Uri.parse(action.url)
                    val scheme = parsed.scheme?.lowercase()
                    if (scheme != "http" && scheme != "https") {
                        onOpenLinkError()
                    } else {
                        homeTabs.remove(action.tabId)
                        exitOfflineModeIfNeeded(action.tabId, webView)
                        if (pausedTabs.remove(action.tabId)) webView.onResume()
                        pendingNavUrls[action.tabId] = action.url
                        webView.loadUrl(action.url)
                    }
                } catch (_: Exception) {
                    onOpenLinkError()
                }
            }
            is WebViewAction.PauseHome -> {
                homeTabs.add(action.tabId)
                exitOfflineModeIfNeeded(action.tabId, webViews[action.tabId])
                webViews[action.tabId]?.let { wv ->
                    wv.stopLoading()
                    wv.clearMatches()
                    wv.onPause()
                    pausedTabs.add(action.tabId)
                }
            }
            is WebViewAction.GoBack -> {
                homeTabs.remove(action.tabId)
                val wv = webViews[action.tabId]
                if (wv == null || !wv.canGoBack()) {
                    onCannotGoBack(action.tabId)
                } else {
                    if (pausedTabs.remove(action.tabId)) wv.onResume()
                    wv.goBack()
                }
            }
            is WebViewAction.GoForward -> {
                homeTabs.remove(action.tabId)
                webViews[action.tabId]?.let { wv ->
                    if (pausedTabs.remove(action.tabId)) wv.onResume()
                    if (wv.canGoForward()) wv.goForward()
                }
            }
            is WebViewAction.Reload -> {
                val wv = webViews[action.tabId] ?: return
                if (action.tabId in offlineTabs) {
                    val archive = offlineArchiveInfo[action.tabId]
                    if (archive != null) {
                        loadSavedArchiveInternal(
                            tabId = action.tabId,
                            desktopMode = desktopMode,
                            archivePath = archive.first,
                            displayUrl = archive.second,
                            title = archive.third,
                            forceReload = true
                        )
                    }
                } else {
                    homeTabs.remove(action.tabId)
                    if (pausedTabs.remove(action.tabId)) wv.onResume()
                    wv.reload()
                }
            }
            is WebViewAction.StopLoading -> {
                webViews[action.tabId]?.stopLoading()
            }
            is WebViewAction.FindInPage -> {
                webViews[action.tabId]?.let { wv ->
                    if (lastFindQuery[action.tabId] != action.query) {
                        lastFindQuery[action.tabId] = action.query
                        wv.findAllAsync(action.query)
                    } else {
                        wv.findNext(action.forward)
                    }
                }
            }
            is WebViewAction.ClearFind -> {
                lastFindQuery.remove(action.tabId)
                webViews[action.tabId]?.clearMatches()
            }
            is WebViewAction.SetDesktopMode -> {
                webViews.forEach { (id, wv) ->
                    applyDesktopSetting(id, wv, action.enabled)
                }
                if (action.reload && action.tabId !in offlineTabs) {
                    webViews[action.tabId]?.reload()
                }
            }
            is WebViewAction.SetTextZoom -> {
                webViews.forEach { (id, wv) ->
                    if (appliedTextZoom[id] != action.percent) {
                        wv.settings.textZoom = action.percent
                        appliedTextZoom[id] = action.percent
                    }
                }
            }
            is WebViewAction.ZoomStep -> {
                webViews[action.tabId]?.let { wv ->
                    if (action.zoomIn) wv.zoomIn() else wv.zoomOut()
                }
            }
            is WebViewAction.PrintPage -> {
                val wv = webViews[action.tabId] ?: return
                try {
                    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    if (printManager == null) {
                        onMessageRes(R.string.msg_print_unavailable)
                        return
                    }
                    val jobName = action.title.ifBlank { context.getString(R.string.app_name) }
                    val adapter = wv.createPrintDocumentAdapter(jobName)
                    printManager.print(jobName, adapter, PrintAttributes.Builder().build())
                } catch (_: Exception) {
                    onMessageRes(R.string.msg_print_unavailable)
                }
            }
            is WebViewAction.SaveWebArchive -> {
                val wv = webViews[action.tabId]
                if (wv == null || action.tabId in offlineTabs || action.tabId in homeTabs) {
                    onMessageRes(R.string.msg_save_failed)
                    return
                }
                OfflinePageManager.captureAndSavePage(
                    context = context,
                    webView = wv,
                    pageUrl = action.url,
                    pageTitle = action.title,
                    executor = ioExecutor,
                    onSaved = { url, title, canonicalPath ->
                        mainHandler.post {
                            onWebArchiveSaved(url, title, canonicalPath)
                        }
                    },
                    onFailed = {
                        mainHandler.post {
                            onMessageRes(R.string.msg_save_failed)
                        }
                    }
                )
            }
            is WebViewAction.LoadSavedArchive -> {
                loadSavedArchiveInternal(
                    tabId = action.tabId,
                    desktopMode = desktopMode,
                    archivePath = action.archivePath,
                    displayUrl = action.displayUrl,
                    title = action.title,
                    forceReload = action.forceReload
                )
            }
            is WebViewAction.DestroyTab -> destroyTab(action.tabId)
            is WebViewAction.DestroyTabs -> action.tabIds.forEach(::destroyTab)
        }
    }

    private fun loadSavedArchiveInternal(
        tabId: String,
        desktopMode: Boolean,
        archivePath: String,
        displayUrl: String,
        title: String,
        forceReload: Boolean
    ) {
        val webView = getOrCreate(tabId, desktopMode)
        if (!forceReload &&
            offlineArchiveInfo[tabId]?.first == archivePath &&
            (tabId in loadingOfflineTabs ||
                (tabId in offlineTabs && webView.url?.startsWith(OFFLINE_BASE_URL, ignoreCase = true) == true))
        ) {
            return
        }
        val allowedFile = OfflinePageManager.isAllowedSavedFile(context, archivePath)
        if (allowedFile == null) {
            onMessageRes(R.string.msg_open_link_error)
            return
        }
        homeTabs.remove(tabId)
        offlineTabs.add(tabId)
        loadingOfflineTabs.add(tabId)
        offlineTabDisplay[tabId] = displayUrl to title
        offlineArchiveInfo[tabId] = Triple(archivePath, displayUrl, title)
        pendingNavUrls[tabId] = displayUrl
        if (pausedTabs.remove(tabId)) webView.onResume()
        webView.stopLoading()

        ioExecutor.execute {
            val isHtml = allowedFile.extension.equals("html", ignoreCase = true) ||
                allowedFile.extension.equals("htm", ignoreCase = true)
            val htmlContent = if (isHtml) {
                OfflinePageManager.loadOfflineHtmlContent(allowedFile)
            } else {
                // Extract HTML part from legacy .mht so previously blank MHTs render reliably
                val rawMht = runCatching {
                    allowedFile.readText(StandardCharsets.UTF_8)
                }.getOrNull()
                rawMht?.let { OfflinePageManager.extractHtmlFromMht(it) }
            }

            mainHandler.post {
                if (!webViews.containsKey(tabId)) {
                    loadingOfflineTabs.remove(tabId)
                    return@post
                }
                webView.settings.javaScriptEnabled = false
                webView.settings.cacheMode = WebSettings.LOAD_CACHE_ONLY
                if (!htmlContent.isNullOrBlank()) {
                    webView.loadDataWithBaseURL(
                        OFFLINE_BASE_URL,
                        htmlContent,
                        "text/html",
                        "UTF-8",
                        null
                    )
                } else {
                    // Legacy MHT fallback served via shouldInterceptRequest
                    val token = allowedFile.name
                    offlineMhtTokenMap[token] = allowedFile
                    webView.loadUrl("$OFFLINE_MHT_PREFIX$token")
                }
            }
        }
    }

    private fun exitOfflineModeIfNeeded(tabId: String, webView: WebView?) {
        loadingOfflineTabs.remove(tabId)
        if (offlineTabs.remove(tabId)) {
            webView?.settings?.javaScriptEnabled = true
            webView?.settings?.cacheMode = if (isPrivateTab(tabId)) {
                WebSettings.LOAD_NO_CACHE
            } else {
                WebSettings.LOAD_DEFAULT
            }
        }
    }

    private fun resolveDisplayInfo(tabId: String, rawUrl: String): Pair<String, String?> {
        if (tabId in offlineTabs) {
            offlineTabDisplay[tabId]?.let { return it.first to it.second }
        }
        return rawUrl to null
    }

    private fun emptyBlockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    fun warmUp(tabId: String, desktopMode: Boolean) {
        getOrCreate(tabId, desktopMode)
    }

    fun captureThumbnail(tabId: String) {
        val wv = webViews[tabId] ?: return
        if (tabId in homeTabs) return
        val w = wv.width
        val h = wv.height
        if (w <= 0 || h <= 0) return
        val targetWidth = 480
        val scale = (targetWidth.toFloat() / w.toFloat()).coerceIn(0.15f, 0.6f)
        val bmpWidth = (w * scale).roundToInt().coerceAtLeast(1)
        val bmpHeight = (h * scale).roundToInt().coerceIn(1, (targetWidth * 1.45f).roundToInt())
        runCatching {
            val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.scale(scale, scale)
            canvas.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
            wv.draw(canvas)
            onThumbnailUpdated(tabId, bitmap.asImageBitmap())
        }
    }

    private fun injectLoginDetectionJs(
        tabId: String,
        webView: WebView,
        url: String?,
        forceRescan: Boolean
    ) {
        if (url.isNullOrBlank() || !BrowserSecurityHelper.isHttpOrHttps(url)) return
        if (!forceRescan && lastInjectedUrls[tabId] == url) return
        lastInjectedUrls[tabId] = url
        webView.evaluateJavascript(BrowserSecurityHelper.LOGIN_DETECTION_JS, null)
    }

    private fun applyDesktopSetting(tabId: String, webView: WebView, enabled: Boolean) {
        val targetUa = if (enabled) DESKTOP_USER_AGENT else null
        if (webView.settings.userAgentString != targetUa) {
            webView.settings.userAgentString = targetUa
        }
        appliedDesktopMode[tabId] = enabled
    }

    private fun destroyTab(tabId: String) {
        pendingNavUrls.remove(tabId)
        lastTopLevelUrls.remove(tabId)
        offlineTabs.remove(tabId)
        loadingOfflineTabs.remove(tabId)
        offlineTabDisplay.remove(tabId)
        offlineArchiveInfo.remove(tabId)
        homeTabs.remove(tabId)
        pausedTabs.remove(tabId)
        appliedDesktopMode.remove(tabId)
        appliedTextZoom.remove(tabId)
        lastInjectedUrls.remove(tabId)
        lastFindQuery.remove(tabId)
        onThumbnailRemoved(tabId)
        val privateTab = isPrivateTab(tabId)
        val webView = webViews.remove(tabId) ?: return
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        if (privateTab) {
            runCatching {
                webView.clearHistory()
                @Suppress("DEPRECATION")
                webView.clearFormData()
                webView.clearSslPreferences()
            }
        }
        webView.destroy()
    }

    fun destroyAll() {
        ioExecutor.execute {
            runCatching { CookieManager.getInstance().flush() }
        }
        val keys = webViews.keys.toList()
        keys.forEach(::destroyTab)
        ioExecutor.shutdown()
    }

    private fun normalizeHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull()
    }

    private fun resolveTrustedOriginUrl(
        tabId: String,
        currentUrl: String,
        reportedUrl: String?
    ): String {
        if (reportedUrl.isNullOrBlank() || !BrowserSecurityHelper.isHttpOrHttps(reportedUrl)) {
            return currentUrl
        }
        val currentHost = normalizeHost(currentUrl)
        val reportedHost = normalizeHost(reportedUrl)
        val lastTopHost = normalizeHost(lastTopLevelUrls[tabId])
        return if (reportedHost != null && (reportedHost == currentHost || reportedHost == lastTopHost)) {
            reportedUrl
        } else {
            currentUrl
        }
    }

    private fun syncAndPopulateSavedCredentials(
        tabId: String,
        webView: WebView,
        url: String,
        includeFlagSync: Boolean
    ) {
        if (tabId in offlineTabs || tabId in homeTabs || isPrivateTab(tabId)) return
        val match = getCredentialForUrl(tabId, url)
        if (includeFlagSync) {
            val enabledLiteral = if (match != null) "true" else "false"
            webView.evaluateJavascript(
                "if(window.__safarSetHasSavedCreds)window.__safarSetHasSavedCreds($enabledLiteral);",
                null
            )
        }
        if (match == null) return
        val (credential, forceOverwrite) = match
        val script = buildPopulateLoginFieldsScript(
            pageUrl = url,
            username = credential.username,
            password = credential.password,
            onlyIfEmpty = !forceOverwrite
        )
        webView.evaluateJavascript(script) { raw ->
            if (raw?.trim('"') == "filled") {
                onCredentialPopulated(credential.id)
            }
        }
    }

    private fun buildPopulateLoginFieldsScript(
        pageUrl: String,
        username: String,
        password: String,
        onlyIfEmpty: Boolean
    ): String {
        val quotedUser = JSONObject.quote(username)
        val quotedPass = JSONObject.quote(password)
        val onlyIfEmptyLiteral = if (onlyIfEmpty) "true" else "false"
        val isExplicitLoginUrlLiteral = if (
            Regex("login|signin|sign-in|auth|account|دخول", RegexOption.IGNORE_CASE).containsMatchIn(pageUrl)
        ) {
            "true"
        } else {
            "false"
        }
        return """
            (function(u, p, onlyIfEmpty, isLoginUrl) {
                function collectDirectInputs(root, out) {
                    if (!root || !root.querySelectorAll) return;
                    try {
                        var direct = root.querySelectorAll('input');
                        for (var i = 0; i < direct.length; i++) out.push(direct[i]);
                    } catch (e) {}
                }
                function collectShadowInputs(root, out, visited) {
                    if (!root || !root.querySelectorAll) return;
                    if (visited.indexOf(root) !== -1) return;
                    visited.push(root);
                    try {
                        var all = root.querySelectorAll('*');
                        for (var j = 0; j < all.length; j++) {
                            if (all[j].shadowRoot) {
                                collectDirectInputs(all[j].shadowRoot, out);
                                collectShadowInputs(all[j].shadowRoot, out, visited);
                            }
                        }
                    } catch (e) {}
                }
                function collectDocs(rootDoc, outDocs) {
                    if (!rootDoc || outDocs.indexOf(rootDoc) !== -1) return;
                    outDocs.push(rootDoc);
                    try {
                        var frames = rootDoc.querySelectorAll('iframe');
                        for (var f = 0; f < frames.length; f++) {
                            try {
                                if (frames[f].contentDocument) collectDocs(frames[f].contentDocument, outDocs);
                            } catch (e) {}
                        }
                    } catch (e) {}
                }
                function isVisible(el) {
                    if (!el || el.disabled || el.readOnly) return false;
                    var style = window.getComputedStyle(el);
                    if (!style || style.display === 'none' || style.visibility === 'hidden') return false;
                    var rect = el.getBoundingClientRect();
                    return (rect.width > 0 || el.offsetWidth > 0) && (rect.height > 0 || el.offsetHeight > 0);
                }
                function setNativeValue(el, val) {
                    if (!el) return false;
                    try {
                        var lastVal = el.value;
                        var proto = window.HTMLInputElement && window.HTMLInputElement.prototype;
                        var desc = proto ? Object.getOwnPropertyDescriptor(proto, 'value') : null;
                        if (desc && desc.set) {
                            desc.set.call(el, val);
                        } else {
                            el.value = val;
                        }
                        if (el._valueTracker && typeof el._valueTracker.setValue === 'function') {
                            el._valueTracker.setValue(lastVal);
                        }
                        el.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
                        return true;
                    } catch (e) {
                        return false;
                    }
                }
                var docs = [];
                collectDocs(document, docs);
                var inputs = [];
                for (var d = 0; d < docs.length; d++) {
                    collectDirectInputs(docs[d], inputs);
                }
                var passField = null;
                var passIndex = -1;
                for (var i = 0; i < inputs.length; i++) {
                    var el = inputs[i];
                    var t = (el.type || '').toLowerCase();
                    var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                    if ((t === 'password' || ac.indexOf('password') !== -1 || (el.dataset && el.dataset.safarWasPassword === '1')) && isVisible(el)) {
                        passField = el;
                        passIndex = i;
                        break;
                    }
                }
                if (!passField) {
                    var visitedRoots = [];
                    for (var s = 0; s < docs.length; s++) {
                        collectShadowInputs(docs[s], inputs, visitedRoots);
                    }
                    for (var si = 0; si < inputs.length; si++) {
                        var sel = inputs[si];
                        var st = (sel.type || '').toLowerCase();
                        var sac = (sel.getAttribute('autocomplete') || '').toLowerCase();
                        if ((st === 'password' || sac.indexOf('password') !== -1 || (sel.dataset && sel.dataset.safarWasPassword === '1')) && isVisible(sel)) {
                            passField = sel;
                            passIndex = si;
                            break;
                        }
                    }
                }
                var scopeInputs = inputs;
                if (passField && passField.form) {
                    var formInputs = [];
                    collectDirectInputs(passField.form, formInputs);
                    if (formInputs.length > 1) scopeInputs = formInputs;
                }
                var userField = null;
                var bestScore = -100;
                var EXCLUDE_RE = /search|find|query|captcha|otp|pin|code|verify|token|csrf|2fa|cvv|newsletter|subscribe|بحث|رمز|تحقق|كود/;
                var USER_RE = /user|email|mail|login|account|phone|mobile|id|name|مستخدم|بريد|ايميل|إيميل|هاتف|جوال|رقم|دخول|حساب/;
                for (var k = 0; k < scopeInputs.length; k++) {
                    var ue = scopeInputs[k];
                    var ut = (ue.type || 'text').toLowerCase();
                    if (ut !== 'text' && ut !== 'email' && ut !== 'tel' && ut !== 'number' && ut !== '') continue;
                    if (!isVisible(ue)) continue;
                    var score = 1;
                    var uac = (ue.getAttribute('autocomplete') || '').toLowerCase();
                    var hint = ((ue.name || '') + ' ' + (ue.id || '') + ' ' + (ue.placeholder || '') + ' ' + (ue.getAttribute('aria-label') || '')).toLowerCase();
                    if (EXCLUDE_RE.test(hint)) score -= 20;
                    if (uac.indexOf('username') !== -1 || uac.indexOf('email') !== -1) score += 12;
                    if (ut === 'email') score += 7;
                    if (USER_RE.test(hint)) score += 6;
                    if (passIndex !== -1 && inputs.indexOf(ue) < passIndex) score += 3;
                    if (score > bestScore) {
                        bestScore = score;
                        userField = ue;
                    }
                }
                if (bestScore < 0) userField = null;
                if (!passField && !isLoginUrl && bestScore < 8) {
                    userField = null;
                }
                if (!passField && !userField) return 'none';

                var userVal = userField ? (userField.value || '').trim() : '';
                var passVal = passField ? (passField.value || '') : '';
                var userClearedByHuman = !!(userField && userField.dataset && userField.dataset.safarUserCleared === '1');
                var passClearedByHuman = !!(passField && passField.dataset && passField.dataset.safarUserCleared === '1');

                var shouldFillUser = !!(userField && u && (!onlyIfEmpty || (!userVal && !userClearedByHuman)));
                var shouldFillPass = !!(passField && p && (!onlyIfEmpty || (!passVal && !passClearedByHuman)));

                var filledAny = false;
                if (shouldFillUser && setNativeValue(userField, u)) {
                    filledAny = true;
                    if (userField.dataset) userField.dataset.safarAutoFilled = '1';
                }
                if (shouldFillPass && setNativeValue(passField, p)) {
                    filledAny = true;
                    if (passField.dataset) passField.dataset.safarAutoFilled = '1';
                }
                if (filledAny && window.__safarSyncPopulated) {
                    window.__safarSyncPopulated(u, p);
                }
                return filledAny ? 'filled' : 'unchanged';
            })($quotedUser, $quotedPass, $onlyIfEmptyLiteral, $isExplicitLoginUrlLiteral);
        """.trimIndent()
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    companion object {
        private const val OFFLINE_BASE_URL = "https://safar.offline/"
        private const val OFFLINE_MHT_PREFIX = "https://safar.offline/__mht__/"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
