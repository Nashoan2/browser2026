package com.safar.browser.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.URLUtil
import java.net.InetAddress
import java.net.URISyntaxException
import java.util.Locale

object BrowserSecurityHelper {

    private val ALLOWED_EXTERNAL_SCHEMES = setOf(
        "mailto",
        "tel",
        "sms",
        "smsto",
        "geo",
        "market"
    )

    private val DANGEROUS_SCHEMES = setOf(
        "javascript",
        "vbscript",
        "data",
        "file",
        "content",
        "android-app"
    )

    private val BLOCKED_AD_AND_TRACKER_HOSTS = hashSetOf(
        // Ad networks & exchanges
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "ads.yahoo.com",
        "adnxs.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "amazon-adsystem.com",
        "moatads.com",
        "openx.net",
        "casalemedia.com",
        "indexexchange.com",
        "adform.net",
        "advertising.com",
        "bidswitch.net",
        "contextweb.com",
        "dotomi.com",
        "everesttech.net",
        "lijit.com",
        "media.net",
        "sharethrough.com",
        "smartadserver.com",
        "sovrn.com",
        "spotxchange.com",
        "teads.tv",
        "yieldmo.com",
        "zedo.com",
        "adcolony.com",
        "applovin.com",
        "chartboost.com",
        "inmobi.com",
        "ironsrc.com",
        "mopub.com",
        "unityads.unity3d.com",
        "vungle.com",
        "flurry.com",
        // Trackers, pixels & heavy telemetry
        "scorecardresearch.com",
        "quantserve.com",
        "imrworldwide.com",
        "comscore.com",
        "hotjar.com",
        "fullstory.com",
        "mouseflow.com",
        "crazyegg.com",
        "mixpanel.com",
        "heapanalytics.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "omtrdc.net",
        "demdex.net",
        "2o7.net",
        "bluekai.com",
        "krxd.net",
        "rlcdn.com",
        "exelator.com",
        "mathtag.com",
        "turn.com",
        "tapad.com",
        "branch.io",
        "app.link",
        "adjust.com",
        "appsflyer.com",
        "chartbeat.com",
        "parsely.com",
        "newrelic.com",
        "nr-data.net",
        "clarity.ms",
        "ads-twitter.com",
        "analytics.twitter.com",
        "pixel.facebook.com",
        "an.facebook.com",
        "ads.tiktok.com",
        "analytics.tiktok.com",
        "tr.snapchat.com",
        "sc-static.net",
        // Common heavy analytics & ad scripts that slow page loads
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "analytics.google.com",
        "connect.facebook.net",
        "bat.bing.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "serving-sys.com",
        "adroll.com",
        "revcontent.com",
        "mgid.com",
        "propellerads.com",
        "popads.net",
        "mc.yandex.ru",
        "ads.pinterest.com",
        "adsystem.com",
        "2mdn.net",
        "admob.com",
        "unityads.com",
        "pangle.io",
        "byteoversea.com"
    )

    fun isAdOrTrackerHost(host: String): Boolean {
        if (host.isEmpty()) return false
        var current = host.lowercase(Locale.ROOT)
        while (true) {
            if (BLOCKED_AD_AND_TRACKER_HOSTS.contains(current)) return true
            val dot = current.indexOf('.')
            if (dot == -1 || dot + 1 >= current.length) return false
            current = current.substring(dot + 1)
        }
    }

    fun isHttpOrHttps(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://", ignoreCase = true)
    }

    fun isDangerousScheme(input: String): Boolean {
        val colonIdx = input.indexOf(':')
        if (colonIdx <= 0) return false
        val scheme = input.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
        return scheme in DANGEROUS_SCHEMES
    }

    fun isPublicAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return false
        }
        val bytes = addr.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 0.0.0.0/8 ("this network")
            if (b0 == 0) return false
            // 100.64.0.0/10 (Carrier-Grade NAT)
            if (b0 == 100 && b1 in 64..127) return false
            // 127.0.0.0/8 loopback
            if (b0 == 127) return false
            // 169.254.0.0/16 link-local / cloud metadata
            if (b0 == 169 && b1 == 254) return false
            // 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16
            if (b0 == 10) return false
            if (b0 == 172 && b1 in 16..31) return false
            if (b0 == 192 && b1 == 168) return false
        } else if (bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            // Unique Local Address fc00::/7 (includes fd00::/8)
            if ((b0 and 0xFE) == 0xFC) return false
            // Link-local fe80::/10
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false
        }
        return true
    }

    fun resolveAllPublicAddresses(host: String): List<InetAddress> = runCatching {
        val addresses = InetAddress.getAllByName(host)
        if (addresses.isNotEmpty() && addresses.all(::isPublicAddress)) {
            addresses.toList()
        } else {
            emptyList()
        }
    }.getOrDefault(emptyList())

    fun resolvePublicAddress(host: String): InetAddress? =
        resolveAllPublicAddresses(host).firstOrNull()

    fun isPublicHttpUrl(rawUrl: String): Boolean {
        val parsed = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = parsed.host?.takeIf { it.isNotBlank() } ?: return false
        return resolvePublicAddress(host) != null
    }

    fun tryLaunchSafeExternalUri(
        context: Context,
        uri: Uri,
        isForMainFrame: Boolean,
        hasUserGesture: Boolean
    ): Boolean {
        if (!isForMainFrame && !hasUserGesture) return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme in DANGEROUS_SCHEMES) return false

        if (scheme == "intent") {
            if (!hasUserGesture) return false
            val parsedIntent = try {
                Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            } catch (_: URISyntaxException) {
                return false
            }
            parsedIntent.addCategory(Intent.CATEGORY_BROWSABLE)
            parsedIntent.component = null
            parsedIntent.selector = null
            parsedIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                context.startActivity(parsedIntent)
                true
            }.getOrDefault(false)
            if (launched) return true

            val fallbackUrl = parsedIntent.getStringExtra("browser_fallback_url")
            if (isHttpOrHttps(fallbackUrl)) {
                return runCatching {
                    val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallbackIntent)
                    true
                }.getOrDefault(false)
            }
            return false
        }

        if (scheme !in ALLOWED_EXTERNAL_SCHEMES && !hasUserGesture) {
            return false
        }

        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun sanitizeDownloadFilename(
        url: String,
        contentDisposition: String?,
        mimetype: String?
    ): String {
        val guessed = URLUtil.guessFileName(url, contentDisposition, mimetype)
        val base = guessed.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        return base.ifBlank { "download_${System.currentTimeMillis()}" }
    }

    val LOGIN_DETECTION_JS: String = """
        (function() {
            if (window.__safarAuthHookInstalled) {
                if (window.__safarAttachAllDocs) window.__safarAttachAllDocs();
                return;
            }
            window.__safarAuthHookInstalled = true;
            window.__safarHasSavedCreds = false;
            var cachedUser = '';
            var cachedPass = '';
            var lastPassEl = null;
            var sentCurrentValues = false;
            var lastSentKey = '';
            var lastSentAt = 0;
            try {
                cachedUser = sessionStorage.getItem('__safar_last_user') || '';
            } catch (e) {}

            function getEventTarget(e) {
                if (e && e.composedPath) {
                    var path = e.composedPath();
                    if (path && path.length > 0) return path[0];
                }
                return e ? e.target : null;
            }

            function isVisibleQuick(el) {
                if (!el || el.disabled) return false;
                return !!(el.offsetWidth || el.offsetHeight || (el.getClientRects && el.getClientRects().length));
            }

            function collectInputsFast(root, out) {
                if (!root || !root.querySelectorAll) return;
                try {
                    var list = root.querySelectorAll('input');
                    for (var i = 0; i < list.length; i++) out.push(list[i]);
                } catch (e) {}
            }

            function isPasswordInput(el) {
                if (!el || el.tagName !== 'INPUT') return false;
                var t = (el.type || '').toLowerCase();
                var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                if (t === 'password' || ac.indexOf('password') !== -1) {
                    if (el.dataset) el.dataset.safarWasPassword = '1';
                    return true;
                }
                return !!(el.dataset && el.dataset.safarWasPassword === '1');
            }

            function isUsernameCandidate(el) {
                if (!el || el.tagName !== 'INPUT') return false;
                if (isPasswordInput(el)) return false;
                var t = (el.type || 'text').toLowerCase();
                return t === 'text' || t === 'email' || t === 'tel' || t === 'number' || t === '';
            }

            function getAllDocs() {
                var docs = [document];
                try {
                    var frames = document.getElementsByTagName('iframe');
                    for (var i = 0; i < frames.length; i++) {
                        try {
                            if (frames[i].contentDocument && docs.indexOf(frames[i].contentDocument) === -1) {
                                docs.push(frames[i].contentDocument);
                            }
                        } catch (e) {}
                    }
                } catch (e) {}
                return docs;
            }

            function findPasswordField(preferredRoot) {
                if (lastPassEl && isPasswordInput(lastPassEl) && lastPassEl.value && lastPassEl.value.length > 0) {
                    return lastPassEl;
                }
                var inputs = [];
                if (preferredRoot) collectInputsFast(preferredRoot, inputs);
                if (inputs.length === 0) {
                    var docs = getAllDocs();
                    for (var d = 0; d < docs.length; d++) collectInputsFast(docs[d], inputs);
                }
                for (var i = 0; i < inputs.length; i++) {
                    if (isPasswordInput(inputs[i]) && inputs[i].value && inputs[i].value.length > 0) {
                        return inputs[i];
                    }
                }
                if (lastPassEl && isPasswordInput(lastPassEl)) {
                    return lastPassEl;
                }
                for (var j = 0; j < inputs.length; j++) {
                    if (isPasswordInput(inputs[j]) && isVisibleQuick(inputs[j])) {
                        return inputs[j];
                    }
                }
                return null;
            }

            function getInputHint(el) {
                return (
                    (el.name || '') + ' ' +
                    (el.id || '') + ' ' +
                    (el.placeholder || '') + ' ' +
                    (el.getAttribute('aria-label') || '')
                ).toLowerCase();
            }

            var EXCLUDE_HINT_RE = /search|find|query|captcha|otp|pin|code|verify|token|csrf|2fa|cvv|بحث|رمز|تحقق|كود/;
            var USER_HINT_RE = /user|email|mail|login|account|phone|mobile|id|name|مستخدم|بريد|ايميل|إيميل|هاتف|جوال|رقم|دخول|حساب/;

            function findUsernameValue(passField, preferredRoot) {
                var inputs = [];
                var scope = (passField && passField.form) ? passField.form : preferredRoot;
                if (scope) collectInputsFast(scope, inputs);
                if (inputs.length === 0) {
                    var docs = getAllDocs();
                    for (var d = 0; d < docs.length; d++) collectInputsFast(docs[d], inputs);
                }
                var best = '';
                var bestScore = -100;
                for (var i = 0; i < inputs.length; i++) {
                    var el = inputs[i];
                    if (!isUsernameCandidate(el)) continue;
                    if (!isVisibleQuick(el) || el.readOnly) continue;
                    var val = (el.value || '').trim();
                    if (!val) continue;
                    var t = (el.type || 'text').toLowerCase();
                    var score = 1;
                    var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                    var hint = getInputHint(el);
                    if (EXCLUDE_HINT_RE.test(hint)) score -= 12;
                    if (ac.indexOf('username') !== -1 || ac.indexOf('email') !== -1) score += 10;
                    if (t === 'email') score += 6;
                    if (USER_HINT_RE.test(hint)) score += 5;
                    if (score > bestScore) {
                        bestScore = score;
                        best = val;
                    }
                }
                if (best) return best;
                if (cachedUser) return cachedUser;

                // Fallback for multi-step login forms carrying readonly or hidden username/email inputs
                for (var k = 0; k < inputs.length; k++) {
                    var ro = inputs[k];
                    if (!ro || ro.tagName !== 'INPUT' || isPasswordInput(ro)) continue;
                    var rt = (ro.type || 'text').toLowerCase();
                    if (rt !== 'text' && rt !== 'email' && rt !== 'hidden') continue;
                    var rVal = (ro.value || '').trim();
                    if (!rVal || rVal.length > 256) continue;
                    var rAc = (ro.getAttribute('autocomplete') || '').toLowerCase();
                    var rHint = getInputHint(ro);
                    if (EXCLUDE_HINT_RE.test(rHint)) continue;
                    if (rAc.indexOf('username') !== -1 || rAc.indexOf('email') !== -1 || rt === 'email' || USER_HINT_RE.test(rHint)) {
                        return rVal;
                    }
                }
                return '';
            }

            function updateCacheFromInput(el) {
                if (!el || el.tagName !== 'INPUT') return;
                if (isPasswordInput(el)) {
                    lastPassEl = el;
                    var newPass = el.value || '';
                    if (newPass !== cachedPass) {
                        sentCurrentValues = false;
                    }
                    cachedPass = newPass;
                    var u = findUsernameValue(el, el.form || el.ownerDocument);
                    if (u) {
                        cachedUser = u;
                        try { sessionStorage.setItem('__safar_last_user', u); } catch (e) {}
                    }
                } else if (isUsernameCandidate(el) && isVisibleQuick(el) && !el.readOnly) {
                    var val = (el.value || '').trim();
                    var hint = getInputHint(el);
                    if (val && !EXCLUDE_HINT_RE.test(hint)) {
                        if (val !== cachedUser) sentCurrentValues = false;
                        cachedUser = val;
                        try { sessionStorage.setItem('__safar_last_user', val); } catch (e) {}
                    }
                }
            }

            window.__safarSyncPopulated = function(u, p) {
                if (u) {
                    cachedUser = ('' + u).trim();
                    try { sessionStorage.setItem('__safar_last_user', cachedUser); } catch (e) {}
                }
                if (p) {
                    cachedPass = '' + p;
                }
                sentCurrentValues = true;
            };

            function sendCredential(username, password) {
                if (!password || password.trim().length === 0) return;
                var cleanUser = (username || '').trim();
                var key = location.origin + '|' + cleanUser + '|' + password.length;
                var now = Date.now();
                if (key === lastSentKey && (now - lastSentAt) < 2500) return;
                lastSentKey = key;
                lastSentAt = now;
                sentCurrentValues = true;
                try {
                    SafarAuthBridge.onCredentialSubmitted(cleanUser, password, location.href);
                } catch (e) {}
            }

            function captureAndReport(preferredRoot, allowCachedPass) {
                var passField = findPasswordField(preferredRoot) || findPasswordField(document);
                var livePass = (passField && passField.value) ? passField.value : '';
                var password = livePass || (allowCachedPass ? cachedPass : '');
                if (!password || password.trim().length === 0) return;
                var username = findUsernameValue(passField, preferredRoot);
                sendCredential(username, password);
            }

            function flushCachedIfUnsent() {
                if (!sentCurrentValues && cachedPass && cachedPass.trim().length > 0) {
                    var u = cachedUser || findUsernameValue(lastPassEl, document);
                    sendCredential(u, cachedPass);
                }
            }

            function isIgnorableButton(el) {
                if (!el) return false;
                var meta = (
                    (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || ''
                ) + ' ' + (el.id || '') + ' ' + (el.className || '') + ' ' + (el.innerText || '');
                return /show.?pass|hide.?pass|toggle.?pass|visibility|reveal|forgot|reset|إظهار|إخفاء|نسيت/i.test(meta);
            }

            function findInteractiveElement(target) {
                if (!target) return null;
                var interactive = target.closest
                    ? target.closest('button, input[type="submit"], input[type="button"], input[type="image"], a, [role="button"], [onclick], [tabindex]')
                    : null;
                if (interactive) return interactive;
                var cur = target;
                for (var depth = 0; depth < 3 && cur && cur.nodeType === 1; depth++) {
                    try {
                        if (window.getComputedStyle(cur).cursor === 'pointer') {
                            return cur;
                        }
                    } catch (e) {}
                    cur = cur.parentElement;
                }
                return null;
            }

            var hookedDocs = [];
            function attachListenersToDoc(doc) {
                if (!doc || hookedDocs.indexOf(doc) !== -1) return;
                hookedDocs.push(doc);

                doc.addEventListener('input', function(e) {
                    var target = getEventTarget(e);
                    if (e.isTrusted && target && target.tagName === 'INPUT' && target.dataset) {
                        if (!target.value) {
                            target.dataset.safarUserCleared = '1';
                            delete target.dataset.safarAutoFilled;
                        } else {
                            delete target.dataset.safarUserCleared;
                        }
                    }
                    updateCacheFromInput(target);
                }, true);

                doc.addEventListener('change', function(e) {
                    updateCacheFromInput(getEventTarget(e));
                }, true);

                doc.addEventListener('submit', function(e) {
                    captureAndReport(getEventTarget(e), true);
                }, true);

                doc.addEventListener('keydown', function(e) {
                    var target = getEventTarget(e);
                    if ((e.key === 'Enter' || e.keyCode === 13) && target && target.tagName === 'INPUT') {
                        updateCacheFromInput(target);
                        captureAndReport(target.form || doc, true);
                    }
                }, true);

                function handleActionPointerOrClick(e, isPreClick) {
                    var hasLivePass = !!(lastPassEl && lastPassEl.value);
                    if (!hasLivePass && !cachedPass && !doc.querySelector('input[type="password"]')) return;
                    var target = getEventTarget(e);
                    if (!target) return;
                    if (target.tagName === 'INPUT') {
                        var it = (target.type || '').toLowerCase();
                        if (it !== 'submit' && it !== 'button' && it !== 'image') {
                            return;
                        }
                    }
                    var interactive = findInteractiveElement(target);
                    if (!interactive || isIgnorableButton(interactive)) return;
                    var root = interactive.form || doc;
                    var passField = findPasswordField(root) || findPasswordField(document);
                    var livePass = (passField && passField.value) ? passField.value : '';
                    var snapPass = livePass || cachedPass;
                    if (!snapPass || snapPass.trim().length === 0) return;
                    var snapUser = findUsernameValue(passField, root);
                    if (isPreClick) {
                        if (snapPass !== cachedPass) sentCurrentValues = false;
                        cachedPass = snapPass;
                        if (snapUser) {
                            cachedUser = snapUser;
                            try { sessionStorage.setItem('__safar_last_user', snapUser); } catch (ex) {}
                        }
                    } else {
                        sendCredential(snapUser, snapPass);
                    }
                }

                doc.addEventListener('pointerdown', function(e) {
                    handleActionPointerOrClick(e, true);
                }, true);

                doc.addEventListener('click', function(e) {
                    handleActionPointerOrClick(e, false);
                }, true);
            }

            window.__safarAttachAllDocs = function() {
                var docs = getAllDocs();
                for (var i = 0; i < docs.length; i++) {
                    attachListenersToDoc(docs[i]);
                }
            };

            if (!window.__safarHistoryHooked && window.history) {
                window.__safarHistoryHooked = true;
                ['pushState', 'replaceState'].forEach(function(fn) {
                    var orig = history[fn];
                    if (typeof orig === 'function') {
                        history[fn] = function() {
                            flushCachedIfUnsent();
                            return orig.apply(this, arguments);
                        };
                    }
                });
            }

            var readyTimer = null;
            var lastReadyAt = 0;
            function scheduleLoginReadyCheck() {
                if (!window.__safarHasSavedCreds) return;
                if (readyTimer) return;
                var now = Date.now();
                var wait = (now - lastReadyAt) < 900 ? 900 - (now - lastReadyAt) : 220;
                readyTimer = setTimeout(function() {
                    readyTimer = null;
                    if (!window.__safarHasSavedCreds) return;
                    lastReadyAt = Date.now();
                    try {
                        SafarAuthBridge.onLoginFormReady(location.href);
                    } catch (e) {}
                }, wait);
            }

            window.__safarSetHasSavedCreds = function(enabled) {
                window.__safarHasSavedCreds = !!enabled;
            };

            window.addEventListener('pageshow', scheduleLoginReadyCheck, true);
            window.addEventListener('popstate', flushCachedIfUnsent, true);
            window.addEventListener('hashchange', flushCachedIfUnsent, true);
            window.addEventListener('pagehide', flushCachedIfUnsent, true);
            window.addEventListener('beforeunload', flushCachedIfUnsent, true);

            window.__safarAttachAllDocs();
            var iframeTimer = null;
            if (window.MutationObserver && document.documentElement) {
                var observer = new MutationObserver(function(mutations) {
                    var hasNewIframe = false;
                    var hasNewInput = false;
                    for (var i = 0; i < mutations.length; i++) {
                        var added = mutations[i].addedNodes;
                        if (!added) continue;
                        for (var j = 0; j < added.length; j++) {
                            var node = added[j];
                            if (!node || node.nodeType !== 1) continue;
                            if (!hasNewIframe && (node.tagName === 'IFRAME' || (node.querySelector && node.querySelector('iframe')))) {
                                hasNewIframe = true;
                            }
                            if (window.__safarHasSavedCreds && !hasNewInput &&
                                (node.tagName === 'INPUT' || node.tagName === 'FORM' ||
                                    (node.querySelector && node.querySelector('input[type="password"], input[autocomplete*="password"], input[type="email"], form')))) {
                                hasNewInput = true;
                            }
                        }
                    }
                    if (hasNewIframe && !iframeTimer) {
                        iframeTimer = setTimeout(function() {
                            iframeTimer = null;
                            window.__safarAttachAllDocs();
                            if (window.__safarHasSavedCreds) scheduleLoginReadyCheck();
                        }, 300);
                    }
                    if (hasNewInput) {
                        scheduleLoginReadyCheck();
                    }
                });
                observer.observe(document.documentElement, { childList: true, subtree: true });
            }
        })();
    """.trimIndent()
}
