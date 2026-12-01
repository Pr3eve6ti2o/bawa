package com.myAllVideoBrowser.util

import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import com.myAllVideoBrowser.ui.main.home.browser.BrowserFragment
import com.yausername.youtubedl_android.YoutubeDLRequest
import okhttp3.Headers
import okhttp3.Headers.Companion.toHeaders
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// DA-159: this file used to mix cookies across domains and read the
// WebView cookie database directly. Both are gone:
// - webResourceRequestToOkHttpRequest sent the target URL's cookies
//   UNIONED with the referer URL's, the referer host's, and the
//   registrable top domain's cookies in one Cookie header — session
//   cookies from one site were sent to another. It now sends only
//   the cookies CookieManager returns for the request URL itself
//   (CookieManager already applies the cookie domain, path, and
//   secure rules for that URL).
// - readCookiesForUrlFromDb opened the WebView's Cookies SQLite file
//   directly, copied it, and read/decrypted rows itself (the Cookie /
//   Browser / ChromeBrowser classes below). It is replaced by
//   readCookiesForUrl, which asks CookieManager for the URL's
//   cookies and formats them as Netscape lines. The whole direct-DB
//   stack (Cookie, DecryptedCookie, EncryptedCookie, Browser,
//   ChromeBrowser) was deleted — nothing else in the app used it.
// The SDK > 32 branch of addCookiesToRequest still passes the
// profile path to yt-dlp (--cookies-from-browser); that is yt-dlp's
// own extraction, which only attaches cookies matching the request
// domain at send time, and is out of scope for this item.

object CookieUtils {
    val chromeDefaultPathApi29More =
        "${ContextUtils.getApplicationContext().filesDir.parentFile}/app_webview/Default/"
    val chromeDefaultPathApi28Less =
        "${ContextUtils.getApplicationContext().filesDir.parentFile}/app_webview/"

    fun webResourceRequestToOkHttpRequest(
        webResourceRequest: WebResourceRequest,
        pageUrl: String? = null,
        pageUserAgent: String? = null
    ): Request? {
        val url = webResourceRequest.url.toString().toHttpUrlOrNull() ?: return null
        val method = webResourceRequest.method
        val requestHeaders = webResourceRequest.requestHeaders.toMutableMap()

        val cookieManager = CookieManager.getInstance()
        val targetUrlStr = url.toString()
        // DA-159: only the cookies the WebView would send for THIS
        // request URL. CookieManager applies the cookie domain, path,
        // and secure rules for the URL, so nothing belonging to
        // another domain can leak into the request. The referer, the
        // referer host, and the registrable top domain used to be
        // unioned in here as well — that cross-domain mixing is gone.
        val cookies = cookieManager.getCookie(targetUrlStr) ?: ""

        val referer = pageUrl ?: requestHeaders.entries.firstOrNull {
            it.key.equals(
                "Referer",
                ignoreCase = true
            )
        }?.value

        val requestBuilder = Request.Builder()
            .url(url)
            .headers(requestHeaders.toHeaders())

        if (cookies.isNotEmpty()) {
            requestBuilder.header("Cookie", cookies)
        }

        val existingUa = requestHeaders.entries.firstOrNull {
            it.key.equals(
                "User-Agent",
                ignoreCase = true
            )
        }?.value
        if (existingUa.isNullOrBlank()) {
            val uaToUse = if (!pageUserAgent.isNullOrBlank()) {
                pageUserAgent
            } else {
                BrowserFragment.MOBILE_USER_AGENT
            }
            requestBuilder.header("User-Agent", uaToUse)
        }

        if (requestBuilder.build().header("Referer") == null) {
            val refererToUse = when {
                !pageUrl.isNullOrBlank() -> pageUrl
                referer != null -> referer
                else -> "https://${url.host}/"
            }
            requestBuilder.header("Referer", refererToUse)
        }

        if (requestBuilder.build().header("Origin") == null) {
            val originHost =
                pageUrl?.toHttpUrlOrNull()?.host ?: referer?.toHttpUrlOrNull()?.host ?: url.host
            val originScheme =
                pageUrl?.toHttpUrlOrNull()?.scheme ?: referer?.toHttpUrlOrNull()?.scheme
                ?: url.scheme
            requestBuilder.header("Origin", "$originScheme://$originHost")
        }

        if (requestHeaders.entries.none { it.key.equals("Sec-Fetch-Site", ignoreCase = true) }) {
            requestBuilder.header("Sec-Fetch-Site", "cross-site")
        }
        if (requestHeaders.entries.none { it.key.equals("Sec-Fetch-Mode", ignoreCase = true) }) {
            requestBuilder.header("Sec-Fetch-Mode", "cors")
        }
        if (requestHeaders.entries.none { it.key.equals("Sec-Fetch-Dest", ignoreCase = true) }) {
            requestBuilder.header("Sec-Fetch-Dest", "empty")
        }
        if (requestHeaders.entries.none { it.key.equals("Accept-Language", ignoreCase = true) }) {
            requestBuilder.header("Accept-Language", "en-US,en;q=0.9")
        }

        requestBuilder.method(method, null)

        return requestBuilder.build()
    }

    fun addCookiesToRequest(
        url: String,
        request: YoutubeDLRequest,
        additionalUrl: String? = null
    ): File {
        // TODO: May be should remove this If
        if (Build.VERSION.SDK_INT > 32) {
            val cookieFile =
                File(chromeDefaultPathApi29More)
            if (cookieFile.exists() && !cookieFile.isFile) {
                request.addOption("--cookies-from-browser", "chrome:${cookieFile.path}")
            }

            return cookieFile
        }

        val cookieFile = createTmpCookieFile(url.hashCode().toString())
        var cookies = readCookiesForUrl(url)

        if (additionalUrl != null && cookies.split("\n").size <= 3) {
            cookies = readCookiesForUrl(additionalUrl)
        }
        if (cookieFile.exists() && cookieFile.isFile) {
            cookieFile.writeText(cookies)
            request.addOption("--cookies", cookieFile.path)
        }

        return cookieFile
    }

    fun getCookiesForUrlNetScape(url: String, additionalUrl: String? = null): String {
        var cookies = readCookiesForUrl(url)

        if (additionalUrl != null && cookies.split("\n").size <= 3) {
            cookies = readCookiesForUrl(additionalUrl)
        }
        return cookies
    }

    fun getFinalRedirectURL(url: URL, headers: Map<String, String>): Pair<URL, Headers>? {
        val currentHeaders = headers.toMutableMap()

        try {
            val con = url.openConnection() as HttpURLConnection
            con.instanceFollowRedirects = false
            for (header in currentHeaders) con.setRequestProperty(header.key, header.value)
            try {
                con.connect()
            } catch (_: Throwable) {

            }
            val resCode = con.responseCode
            if (resCode == HttpURLConnection.HTTP_SEE_OTHER || resCode == HttpURLConnection.HTTP_MOVED_PERM || resCode == HttpURLConnection.HTTP_MOVED_TEMP) {
                // DA-180: Location may be absent even on a 3xx — the
                // old code dereferenced it and the NPE was swallowed by
                // the outer catch, so a redirect failure was
                // indistinguishable from 'no redirect'. A missing
                // Location now returns the original URL, honestly.
                val locationHeader = con.getHeaderField("Location")
                    ?: return Pair(url, currentHeaders.toHeaders())
                var location = locationHeader

                val origin = con.getHeaderField("Access-Control-Allow-Origin")

                if (location.startsWith("/")) {
                    location = if (location.startsWith("//")) {
                        url.protocol + "://" + location.replace("//", "")
                    } else {
                        url.protocol + "://" + url.host + location
                    }
                }
                if (origin != null) {
                    currentHeaders["Referer"] = origin
                }
                return getFinalRedirectURL(URL(location), currentHeaders)
            }
        } catch (_: Throwable) {

        }

        return Pair(url, currentHeaders.toHeaders())
    }

    /**
     * DA-159: cookies for one URL, from CookieManager — never from the
     * WebView Cookies database file. CookieManager returns exactly the
     * cookies the WebView would send for this URL (domain, path, and
     * secure rules already applied), formatted here as Netscape lines
     * for yt-dlp. The subdomain flag is TRUE: the export covers the
     * URL's host and its subdomains (one registrable domain family),
     * which is what the old database export did for dot-prefixed
     * domains — cookies from any other domain are gone, because the
     * source is scoped to this one URL.
     */
    private fun readCookiesForUrl(url: String): String {
        val header = CookieManager.getInstance().getCookie(url).orEmpty()
        val uri = Uri.parse(url)
        val host = uri.host.orEmpty()
        val secure = uri.scheme.equals("https", ignoreCase = true)

        val lines = StringBuilder()
        lines.appendLine("# Netscape HTTP Cookie File")
        lines.appendLine("# https://curl.haxx.se/rfc/cookie_spec.html")
        lines.appendLine("# This is a generated file! Do not edit.\n")

        if (host.isNotEmpty()) {
            header.split(";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { pair ->
                    val eq = pair.indexOf('=')
                    if (eq > 0) {
                        val name = pair.substring(0, eq).trim()
                        val value = pair.substring(eq + 1).trim()
                        if (name.isNotEmpty()) {
                            lines.appendLine(
                                "$host\tTRUE\t/\t${if (secure) "TRUE" else "FALSE"}\t0\t$name\t$value"
                            )
                        }
                    }
                }
        }

        return lines.toString().trim()
    }

    private fun createTmpCookieFile(name: String): File {
        val file = File("${ContextUtils.getApplicationContext().cacheDir}/$name")
        if (file.exists()) {
            file.delete()
        }
        file.createNewFile()

        return file
    }
}
