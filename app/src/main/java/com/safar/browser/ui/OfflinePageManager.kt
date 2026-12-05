package com.safar.browser.ui

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebView
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

object OfflinePageManager {

    private const val SAVED_PAGES_DIR = "saved_pages"
    private const val CONNECT_TIMEOUT_MS = 2200
    private const val READ_TIMEOUT_MS = 2500
    private const val ASSET_FETCH_BUDGET_MS = 6500L
    private const val MAX_CSS_FILES = 16
    private const val MAX_CSS_BYTES = 512 * 1024
    private const val MAX_IMAGES = 60
    private const val MAX_IMAGE_BYTES = 768 * 1024
    private const val MAX_TOTAL_IMAGE_BYTES = 8 * 1024 * 1024
    private const val MAX_REDIRECTS = 3

    private val assetExecutor: ExecutorService = Executors.newFixedThreadPool(6) { runnable ->
        Thread(runnable, "safar-offline-asset").apply { isDaemon = true }
    }

    private val CSS_URL_PATTERN = Pattern.compile(
        """url\(\s*(['"]?)([^'")]+)\1\s*\)""",
        Pattern.CASE_INSENSITIVE
    )
    private val SCRIPT_TAG_PATTERN = Pattern.compile(
        """<script\b[^>]*>[\s\S]*?</script>|<script\b[^>]*/>""",
        Pattern.CASE_INSENSITIVE
    )

    fun captureAndSavePage(
        context: Context,
        webView: WebView,
        pageUrl: String,
        pageTitle: String,
        executor: ExecutorService,
        onSaved: (url: String, title: String, canonicalPath: String) -> Unit,
        onFailed: () -> Unit
    ) {
        val appContext = context.applicationContext
        val fallbackUserAgent = runCatching { webView.settings.userAgentString }.getOrNull()
        try {
            webView.evaluateJavascript(CAPTURE_DOM_SNAPSHOT_JS) { rawResult ->
                executor.execute {
                    val htmlResult = buildSelfContainedHtmlFromJs(rawResult, fallbackUserAgent)
                    if (htmlResult != null) {
                        val savedFile = writeHtmlFile(appContext, htmlResult.first)
                        if (savedFile != null) {
                            val resolvedTitle = htmlResult.second.ifBlank { pageTitle.ifBlank { pageUrl } }
                            onSaved(pageUrl, resolvedTitle, savedFile.canonicalPath)
                            return@execute
                        }
                    }
                    // Fallback to WebView saveWebArchive only if DOM snapshot failed
                    webView.post {
                        saveFallbackWebArchive(appContext, webView, pageUrl, pageTitle, onSaved, onFailed)
                    }
                }
            }
        } catch (_: Exception) {
            saveFallbackWebArchive(appContext, webView, pageUrl, pageTitle, onSaved, onFailed)
        }
    }

    private fun saveFallbackWebArchive(
        appContext: Context,
        webView: WebView,
        pageUrl: String,
        pageTitle: String,
        onSaved: (url: String, title: String, canonicalPath: String) -> Unit,
        onFailed: () -> Unit
    ) {
        val savedDir = File(appContext.filesDir, SAVED_PAGES_DIR)
        if (!savedDir.exists()) savedDir.mkdirs()
        val targetFile = File(savedDir, "page_${UUID.randomUUID()}.mht")
        try {
            webView.saveWebArchive(targetFile.absolutePath, false) { savedPath ->
                val file = savedPath?.let(::File)
                if (file != null && file.exists() && file.length() > 256L) {
                    onSaved(
                        pageUrl,
                        pageTitle.ifBlank { webView.title ?: pageUrl },
                        file.canonicalPath
                    )
                } else {
                    runCatching { file?.delete() }
                    onFailed()
                }
            }
        } catch (_: Exception) {
            onFailed()
        }
    }

    fun isAllowedSavedFile(context: Context, path: String?): File? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            val savedRoot = File(context.filesDir, SAVED_PAGES_DIR).canonicalPath
            val candidate = File(path)
            val canonical = candidate.canonicalPath
            if (canonical.startsWith("$savedRoot${File.separator}") &&
                candidate.exists() &&
                candidate.isFile &&
                candidate.length() > 0L
            ) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    }

    fun loadOfflineHtmlContent(file: File): String? {
        val raw = runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull()
        if (raw.isNullOrBlank()) return null
        return stripScriptsFromHtml(raw)
    }

    /**
     * Defense-in-depth sanitizer when loading saved HTML: strips any `<script>` blocks
     * so offline pages cannot execute untrusted scripts.
     */
    internal fun stripScriptsFromHtml(html: String): String =
        SCRIPT_TAG_PATTERN.matcher(html).replaceAll("")

    /**
     * Extracts readable HTML from legacy `.mht` archives if WebView MHTML rendering would fail or appear blank.
     */
    internal fun extractHtmlFromMht(mhtContent: String): String? {
        val boundaryMatch = Regex("""boundary\s*=\s*"?([^"\r\n;]+)"?""", RegexOption.IGNORE_CASE)
            .find(mhtContent) ?: return null
        val boundary = boundaryMatch.groupValues[1].trim()
        if (boundary.isEmpty()) return null
        val parts = mhtContent.split("--$boundary")
        for (part in parts) {
            val splitIdx = part.indexOf("\r\n\r\n").takeIf { it != -1 } ?: part.indexOf("\n\n")
            if (splitIdx == -1) continue
            val headers = part.substring(0, splitIdx).lowercase(Locale.ROOT)
            if (!headers.contains("text/html")) continue
            val bodyStart = if (part.startsWith("\r\n\r\n", splitIdx)) splitIdx + 4 else splitIdx + 2
            var body = part.substring(bodyStart)
            if (headers.contains("quoted-printable")) {
                body = decodeQuotedPrintable(body)
            } else if (headers.contains("base64")) {
                val decoded = runCatching {
                    String(Base64.decode(body.replace("\\s".toRegex(), ""), Base64.DEFAULT), StandardCharsets.UTF_8)
                }.getOrNull()
                if (decoded != null) body = decoded
            }
            if (body.isNotBlank()) {
                return stripScriptsFromHtml(body)
            }
        }
        return null
    }

    internal fun looksLikeHtmlPayload(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        var idx = 0
        while (idx < bytes.size && idx < 64) {
            val b = bytes[idx].toInt() and 0xFF
            if (b != ' '.code && b != '\n'.code && b != '\r'.code && b != '\t'.code) break
            idx++
        }
        val remaining = minOf(bytes.size - idx, 32)
        if (remaining <= 0) return false
        val head = String(bytes, idx, remaining, StandardCharsets.US_ASCII).lowercase(Locale.ROOT)
        return head.startsWith("<!doctype html") || head.startsWith("<html") || head.startsWith("<head")
    }

    private fun decodeQuotedPrintable(input: String): String {
        val cleaned = input.replace("=\r\n", "").replace("=\n", "")
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            if (ch == '=' && i + 2 < cleaned.length) {
                val hex = cleaned.substring(i + 1, i + 3)
                val byteVal = hex.toIntOrNull(16)
                if (byteVal != null) {
                    out.write(byteVal)
                    i += 3
                    continue
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun buildSelfContainedHtmlFromJs(
        rawResult: String?,
        userAgent: String?
    ): Pair<String, String>? {
        if (rawResult.isNullOrBlank() || rawResult == "null") return null
        val decodedJsonString = runCatching {
            val tok = JSONTokener(rawResult).nextValue()
            tok as? String
        }.getOrNull() ?: return null

        val payload = runCatching { JSONObject(decodedJsonString) }.getOrNull() ?: return null
        if (payload.optBoolean("empty", true)) return null

        var html = payload.optString("html", "")
        if (html.isBlank()) return null

        val title = payload.optString("title", "")
        val deadlineMs = System.currentTimeMillis() + ASSET_FETCH_BUDGET_MS

        // 1. Inline external stylesheets in parallel (preserving media queries)
        val extCssArr = payload.optJSONArray("externalCssUrls")
        val cssBuilder = StringBuilder()
        if (extCssArr != null && extCssArr.length() > 0) {
            data class CssSpec(val index: Int, val url: String, val media: String)
            val specs = ArrayList<CssSpec>(minOf(extCssArr.length(), MAX_CSS_FILES))
            val seenCss = HashSet<String>()
            for (i in 0 until extCssArr.length()) {
                if (specs.size >= MAX_CSS_FILES) break
                val rawEntry = extCssArr.opt(i)
                val (cssUrl, media) = when (rawEntry) {
                    is JSONObject -> rawEntry.optString("url", "") to rawEntry.optString("media", "")
                    is String -> rawEntry to ""
                    else -> "" to ""
                }
                if (cssUrl.isBlank() || !shouldFetchAssetUrl(cssUrl) || !seenCss.add(cssUrl)) continue
                specs.add(CssSpec(specs.size, cssUrl, media.trim()))
            }

            if (specs.isNotEmpty()) {
                val downloadedMap = downloadAssetsInParallel(
                    urls = specs.map { it.url },
                    maxBytes = MAX_CSS_BYTES,
                    userAgent = userAgent,
                    deadlineMs = minOf(deadlineMs, System.currentTimeMillis() + 4000L)
                )
                for (spec in specs) {
                    val downloaded = downloadedMap[spec.url] ?: continue
                    val ct = downloaded.second?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
                    if (ct != null && ct.startsWith("text/html")) continue
                    if (looksLikeHtmlPayload(downloaded.first)) continue
                    val rawCss = String(downloaded.first, StandardCharsets.UTF_8)
                    var rewritten = rewriteCssUrls(rawCss, spec.url)
                        .replace("</style", "<\\/style", ignoreCase = true)
                    if (spec.media.isNotEmpty() &&
                        !spec.media.equals("all", ignoreCase = true) &&
                        !spec.media.equals("screen", ignoreCase = true)
                    ) {
                        rewritten = "@media ${spec.media} {\n$rewritten\n}"
                    }
                    cssBuilder.append('\n').append(rewritten).append('\n')
                }
            }
        }
        html = html.replace("/*__SAFAR_EXT_CSS__*/", cssBuilder.toString())

        // 2. Inline external images in parallel as base64 data URIs (deduplicated & single-pass)
        val extImages = payload.optJSONArray("externalImages")
        if (extImages != null && extImages.length() > 0) {
            val count = minOf(extImages.length(), MAX_IMAGES)
            val tokenToUrl = ArrayList<Pair<String, String>>(count)
            val uniqueUrls = LinkedHashSet<String>(count)
            for (i in 0 until count) {
                val item = extImages.optJSONObject(i) ?: continue
                val token = item.optString("token", "")
                val imgUrl = item.optString("url", "")
                if (token.isEmpty() || imgUrl.isEmpty()) continue
                tokenToUrl.add(token to imgUrl)
                if (shouldFetchAssetUrl(imgUrl)) {
                    uniqueUrls.add(imgUrl)
                }
            }

            val downloadedImages = if (uniqueUrls.isNotEmpty() && System.currentTimeMillis() < deadlineMs) {
                downloadAssetsInParallel(
                    urls = uniqueUrls.toList(),
                    maxBytes = MAX_IMAGE_BYTES,
                    userAgent = userAgent,
                    deadlineMs = deadlineMs
                )
            } else {
                emptyMap()
            }

            var totalImageBytes = 0
            val urlToReplacement = HashMap<String, String>(uniqueUrls.size)
            for (imgUrl in uniqueUrls) {
                var replacement = imgUrl
                val downloaded = downloadedImages[imgUrl]
                if (downloaded != null && downloaded.first.isNotEmpty() && !looksLikeHtmlPayload(downloaded.first)) {
                    val ct = downloaded.second?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
                    val mime = when {
                        ct != null && ct.startsWith("image/") -> ct
                        ct == null || ct == "application/octet-stream" -> guessImageMime(imgUrl)
                        else -> null
                    }
                    if (mime != null && totalImageBytes + downloaded.first.size <= MAX_TOTAL_IMAGE_BYTES) {
                        totalImageBytes += downloaded.first.size
                        val b64 = Base64.encodeToString(downloaded.first, Base64.NO_WRAP)
                        replacement = "data:$mime;base64,$b64"
                    }
                }
                urlToReplacement[imgUrl] = escapeHtmlAttr(replacement)
            }

            if (tokenToUrl.isNotEmpty()) {
                val tokenToReplacement = HashMap<String, String>(tokenToUrl.size)
                for ((token, imgUrl) in tokenToUrl) {
                    tokenToReplacement[token] = urlToReplacement[imgUrl] ?: escapeHtmlAttr(imgUrl)
                }
                val tokenRegex = Regex("__SAFAR_IMG_\\d+__")
                html = tokenRegex.replace(html) { match ->
                    tokenToReplacement[match.value] ?: match.value
                }
            }
        }

        html = stripScriptsFromHtml(html)
        return html to title
    }

    private fun downloadAssetsInParallel(
        urls: List<String>,
        maxBytes: Int,
        userAgent: String?,
        deadlineMs: Long
    ): Map<String, Pair<ByteArray, String?>> {
        if (urls.isEmpty()) return emptyMap()
        val completionService = ExecutorCompletionService<Pair<String, Pair<ByteArray, String?>?>>(assetExecutor)
        val futures = ArrayList<Future<Pair<String, Pair<ByteArray, String?>?>>>(urls.size)
        for (url in urls) {
            futures.add(
                completionService.submit(
                    Callable { url to downloadPublicAsset(url, maxBytes, userAgent) }
                )
            )
        }

        val results = HashMap<String, Pair<ByteArray, String?>>(urls.size)
        for (i in urls.indices) {
            val remainingMs = deadlineMs - System.currentTimeMillis()
            if (remainingMs <= 0L) break
            val completed = runCatching {
                completionService.poll(remainingMs, TimeUnit.MILLISECONDS)
            }.getOrNull() ?: break
            val pair = runCatching { completed.get() }.getOrNull() ?: continue
            val payload = pair.second
            if (payload != null) {
                results[pair.first] = payload
            }
        }

        for (future in futures) {
            if (!future.isDone) {
                future.cancel(true)
            }
        }
        return results
    }

    private fun shouldFetchAssetUrl(url: String): Boolean {
        if (!BrowserSecurityHelper.isHttpOrHttps(url)) return false
        val host = runCatching { Uri.parse(url).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        if (host.isNotEmpty() && BrowserSecurityHelper.isAdOrTrackerHost(host)) return false
        return true
    }

    private fun writeHtmlFile(appContext: Context, html: String): File? = runCatching {
        val savedDir = File(appContext.filesDir, SAVED_PAGES_DIR)
        if (!savedDir.exists()) savedDir.mkdirs()
        val file = File(savedDir, "page_${UUID.randomUUID()}.html")
        file.writeText(html, StandardCharsets.UTF_8)
        if (file.exists() && file.length() > 0L) file else null
    }.getOrNull()

    private fun downloadPublicAsset(
        startUrl: String,
        maxBytes: Int,
        userAgent: String?
    ): Pair<ByteArray, String?>? {
        var currentUrl = startUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (Thread.currentThread().isInterrupted) return null
            if (!BrowserSecurityHelper.isPublicHttpUrl(currentUrl)) return null
            val result = runCatching {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    if (!userAgent.isNullOrBlank()) {
                        setRequestProperty("User-Agent", userAgent)
                    }
                    runCatching { CookieManager.getInstance().getCookie(currentUrl) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.let { setRequestProperty("Cookie", it) }
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val loc = conn.getHeaderField("Location")?.takeIf { it.isNotBlank() }
                        return@runCatching Triple(loc, null as ByteArray?, null as String?)
                    }
                    if (code !in 200..299) return@runCatching null
                    val contentType = conn.contentType
                    val bytes = conn.inputStream.use { input ->
                        val buffer = ByteArray(8192)
                        val out = ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            if (Thread.currentThread().isInterrupted) return@use null
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) return@use null
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    } ?: return@runCatching null
                    Triple(null, bytes, contentType)
                } finally {
                    conn.disconnect()
                }
            }.getOrNull() ?: return null

            val nextLoc = result.first
            val data = result.second
            if (data != null) return data to result.third
            if (nextLoc.isNullOrBlank()) return null
            currentUrl = runCatching { URL(URL(currentUrl), nextLoc.trim()).toString() }.getOrNull()
                ?: return null
        }
        return null
    }

    private fun rewriteCssUrls(css: String, baseCssUrl: String): String {
        val base = runCatching { URL(baseCssUrl) }.getOrNull() ?: return css
        val matcher = CSS_URL_PATTERN.matcher(css)
        val sb = StringBuffer()
        while (matcher.find()) {
            val quote = matcher.group(1) ?: ""
            val ref = matcher.group(2)?.trim().orEmpty()
            if (ref.isEmpty() ||
                ref.startsWith("data:", ignoreCase = true) ||
                ref.startsWith("#") ||
                BrowserSecurityHelper.isDangerousScheme(ref)
            ) {
                continue
            }
            val resolved = runCatching { URL(base, ref).toString() }.getOrNull()
            if (resolved != null && BrowserSecurityHelper.isHttpOrHttps(resolved)) {
                val safe = resolved.replace("$", "\\$")
                matcher.appendReplacement(sb, "url($quote$safe$quote)")
            }
        }
        matcher.appendTail(sb)
        return sb.toString()
    }

    private fun guessImageMime(url: String): String {
        val path = runCatching { Uri.parse(url).path?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        return when {
            path.endsWith(".png") -> "image/png"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".avif") -> "image/avif"
            path.endsWith(".gif") -> "image/gif"
            path.endsWith(".svg") -> "image/svg+xml"
            path.endsWith(".ico") -> "image/x-icon"
            path.endsWith(".bmp") -> "image/bmp"
            else -> "image/jpeg"
        }
    }

    private fun escapeHtmlAttr(value: String): String = value
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private val CAPTURE_DOM_SNAPSHOT_JS: String = """
        (function() {
            try {
                if (!document || !document.documentElement || !document.body) {
                    return JSON.stringify({ empty: true });
                }
                var textLen = (document.body.innerText || '').trim().length;
                var liveImgs = document.querySelectorAll('img');
                if (textLen === 0 && liveImgs.length === 0 && document.body.children.length === 0) {
                    return JSON.stringify({ empty: true });
                }

                function resolveAbsUrl(candidate) {
                    if (!candidate) return '';
                    var c = candidate.trim();
                    if (!c) return '';
                    if (/^(data|https?):/i.test(c)) return c;
                    try {
                        return new URL(c, window.location.href).href;
                    } catch (e) {
                        return '';
                    }
                }

                function firstSrcsetUrl(val) {
                    if (!val) return '';
                    var parts = val.split(',');
                    for (var p = 0; p < parts.length; p++) {
                        var tok = parts[p].trim().split(/\s+/)[0];
                        if (tok) return tok;
                    }
                    return '';
                }

                // 1. Capture live canvas pixels before cloning
                var liveCanvases = document.querySelectorAll('canvas');
                var canvasUrls = [];
                var totalJsDataChars = 0;
                var MAX_JS_DATA_CHARS = 7 * 1024 * 1024;
                for (var c = 0; c < liveCanvases.length; c++) {
                    var cv = liveCanvases[c];
                    try {
                        if (cv.width > 0 && cv.height > 0 && cv.width <= 1200 && cv.height <= 1200 && totalJsDataChars < MAX_JS_DATA_CHARS) {
                            var cData = cv.toDataURL('image/png');
                            totalJsDataChars += cData.length;
                            canvasUrls.push(cData);
                        } else {
                            canvasUrls.push('');
                        }
                    } catch (e) {
                        canvasUrls.push('');
                    }
                }

                // 2. Capture live image data URLs where CORS permits & resolve lazy images
                var imgCaptures = [];
                for (var i = 0; i < liveImgs.length; i++) {
                    var img = liveImgs[i];
                    var lazyCandidate = img.getAttribute('data-src') ||
                        img.getAttribute('data-lazy-src') ||
                        img.getAttribute('data-original') ||
                        img.getAttribute('data-url') ||
                        img.getAttribute('data-echo') ||
                        firstSrcsetUrl(img.getAttribute('data-srcset')) ||
                        '';
                    var lazyAbs = resolveAbsUrl(lazyCandidate);
                    var rawSrc = img.currentSrc || img.src || lazyAbs || resolveAbsUrl(firstSrcsetUrl(img.getAttribute('srcset'))) || '';
                    if (lazyAbs && (
                        !rawSrc ||
                        rawSrc === window.location.href ||
                        /^data:image\/(gif|svg\+xml)/i.test(rawSrc) ||
                        !img.complete ||
                        img.naturalWidth <= 2
                    )) {
                        rawSrc = lazyAbs;
                    }
                    var dataUrl = '';
                    try {
                        if (img.complete &&
                            img.naturalWidth > 2 &&
                            img.naturalWidth <= 1200 &&
                            img.naturalHeight <= 1200 &&
                            totalJsDataChars < MAX_JS_DATA_CHARS
                        ) {
                            var tc = document.createElement('canvas');
                            tc.width = img.naturalWidth;
                            tc.height = img.naturalHeight;
                            var ctx = tc.getContext('2d');
                            if (ctx) {
                                ctx.drawImage(img, 0, 0);
                                var candidate = tc.toDataURL('image/png');
                                if (candidate && candidate.length <= 420000) {
                                    dataUrl = candidate;
                                    totalJsDataChars += candidate.length;
                                } else {
                                    candidate = tc.toDataURL('image/jpeg', 0.82);
                                    if (candidate && candidate.length <= 420000) {
                                        dataUrl = candidate;
                                        totalJsDataChars += candidate.length;
                                    }
                                }
                            }
                        }
                    } catch (e) {}
                    imgCaptures.push({ src: rawSrc, dataUrl: dataUrl });
                }

                // 3. Collect all readable stylesheet rules (respecting media/disabled) + cross-origin URLs
                var inlineCssParts = [];
                var externalCssUrls = [];
                for (var s = 0; s < document.styleSheets.length; s++) {
                    var sheet = document.styleSheets[s];
                    if (sheet.disabled) continue;
                    var mediaText = (sheet.media && sheet.media.mediaText) ? sheet.media.mediaText.trim() : '';
                    if (mediaText && mediaText.toLowerCase() === 'print') continue;
                    try {
                        var rules = sheet.cssRules;
                        if (rules && rules.length > 0) {
                            var buf = [];
                            for (var r = 0; r < rules.length; r++) {
                                buf.push(rules[r].cssText);
                            }
                            var cssBlock = buf.join('\n').replace(/<\/style/gi, '<\\/style');
                            if (mediaText && mediaText.toLowerCase() !== 'all' && mediaText.toLowerCase() !== 'screen') {
                                cssBlock = '@media ' + mediaText + ' {\n' + cssBlock + '\n}';
                            }
                            inlineCssParts.push(cssBlock);
                        }
                    } catch (e) {
                        if (sheet.href && /^https?:\/\//i.test(sheet.href)) {
                            externalCssUrls.push({ url: sheet.href, media: mediaText });
                        }
                    }
                }

                // 4. Clone DOM and strip dangerous/external runtime dependencies
                var clone = document.documentElement.cloneNode(true);

                // Replace cloned canvases with captured images
                var cloneCanvases = clone.querySelectorAll('canvas');
                for (var cc = 0; cc < cloneCanvases.length && cc < canvasUrls.length; cc++) {
                    if (canvasUrls[cc]) {
                        var repImg = document.createElement('img');
                        repImg.src = canvasUrls[cc];
                        repImg.className = cloneCanvases[cc].className || '';
                        repImg.setAttribute('style', cloneCanvases[cc].getAttribute('style') || '');
                        if (cloneCanvases[cc].parentNode) {
                            cloneCanvases[cc].parentNode.replaceChild(repImg, cloneCanvases[cc]);
                        }
                    }
                }

                // Inline captured images or tag external ones for Kotlin IO fetch
                var cloneImgs = clone.querySelectorAll('img');
                var externalImages = [];
                var extIdx = 0;
                for (var ci = 0; ci < cloneImgs.length && ci < imgCaptures.length; ci++) {
                    var cImg = cloneImgs[ci];
                    cImg.removeAttribute('loading');
                    cImg.removeAttribute('srcset');
                    cImg.removeAttribute('imagesrcset');
                    var cap = imgCaptures[ci];
                    if (cap.dataUrl) {
                        cImg.setAttribute('src', cap.dataUrl);
                    } else if (/^https?:\/\//i.test(cap.src)) {
                        var tok = '__SAFAR_IMG_' + (extIdx++) + '__';
                        cImg.setAttribute('src', tok);
                        externalImages.push({ token: tok, url: cap.src });
                    } else if (cap.src && !/^(javascript|vbscript):/i.test(cap.src)) {
                        cImg.setAttribute('src', cap.src);
                    }
                }

                // Remove scripts, noscript, iframes, CSP/base tags, picture sources, and external stylesheet links
                var toRemove = clone.querySelectorAll(
                    'script, noscript, iframe, object, embed, base, ' +
                    'picture source, ' +
                    'link[rel="stylesheet"], link[rel="preload"], link[rel="prefetch"], link[rel="modulepreload"], link[rel="preconnect"], link[rel="dns-prefetch"], ' +
                    'meta[http-equiv="refresh"], meta[http-equiv="Content-Security-Policy" i], meta[http-equiv="X-Frame-Options" i]'
                );
                for (var tr = 0; tr < toRemove.length; tr++) {
                    if (toRemove[tr].parentNode) {
                        toRemove[tr].parentNode.removeChild(toRemove[tr]);
                    }
                }

                // Preserve in-page #anchor links for offline scrolling, resolve external links, strip javascript:
                var pageBaseNoHash = (window.location.href || '').split('#')[0];
                var liveLinks = document.querySelectorAll('a[href]');
                var cloneLinks = clone.querySelectorAll('a[href]');
                for (var lk = 0; lk < cloneLinks.length && lk < liveLinks.length; lk++) {
                    var rawAttr = (liveLinks[lk].getAttribute('href') || '').trim();
                    if (rawAttr.indexOf('#') === 0) {
                        cloneLinks[lk].setAttribute('href', rawAttr);
                        continue;
                    }
                    var resolvedHref = liveLinks[lk].href || '';
                    if (pageBaseNoHash && resolvedHref.indexOf(pageBaseNoHash + '#') === 0) {
                        cloneLinks[lk].setAttribute('href', '#' + resolvedHref.substring(pageBaseNoHash.length + 1));
                    } else if (/^(https?|mailto|tel):/i.test(resolvedHref)) {
                        cloneLinks[lk].setAttribute('href', resolvedHref);
                    } else if (/^(javascript|vbscript):/i.test(resolvedHref)) {
                        cloneLinks[lk].setAttribute('href', '#');
                    }
                }

                var allEls = clone.querySelectorAll('*');
                for (var ae = 0; ae < allEls.length; ae++) {
                    var el = allEls[ae];
                    if (!el.attributes) continue;
                    for (var at = el.attributes.length - 1; at >= 0; at--) {
                        var attr = el.attributes[at];
                        var aName = (attr.name || '').toLowerCase();
                        var aVal = (attr.value || '').trim();
                        if (aName.indexOf('on') === 0) {
                            el.removeAttribute(attr.name);
                        } else if ((aName === 'href' || aName === 'src' || aName === 'action' || aName === 'formaction') && /^(javascript|vbscript):/i.test(aVal)) {
                            el.setAttribute(attr.name, '#');
                        }
                    }
                }

                var head = clone.querySelector('head');
                if (!head) {
                    head = document.createElement('head');
                    clone.insertBefore(head, clone.firstChild);
                }

                var metaCharset = document.createElement('meta');
                metaCharset.setAttribute('charset', 'utf-8');
                head.insertBefore(metaCharset, head.firstChild);

                if (!head.querySelector('meta[name="viewport"]')) {
                    var vp = document.createElement('meta');
                    vp.setAttribute('name', 'viewport');
                    vp.setAttribute('content', 'width=device-width, initial-scale=1.0');
                    head.appendChild(vp);
                }

                var inlineStyleEl = document.createElement('style');
                inlineStyleEl.setAttribute('id', 'safar-offline-css');
                inlineStyleEl.textContent = inlineCssParts.join('\n') +
                    '\nhtml, body { visibility: visible !important; opacity: 1 !important; }' +
                    '\n[data-aos], .aos-init { opacity: 1 !important; transform: none !important; }';
                head.appendChild(inlineStyleEl);

                var extStyleEl = document.createElement('style');
                extStyleEl.setAttribute('id', 'safar-offline-ext-css');
                extStyleEl.textContent = '/*__SAFAR_EXT_CSS__*/';
                head.appendChild(extStyleEl);

                return JSON.stringify({
                    empty: false,
                    title: document.title || '',
                    html: '<!DOCTYPE html>\n' + clone.outerHTML,
                    externalCssUrls: externalCssUrls,
                    externalImages: externalImages
                });
            } catch (e) {
                return JSON.stringify({ empty: true });
            }
        })();
    """.trimIndent()
}
