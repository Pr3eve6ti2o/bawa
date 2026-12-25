package com.bawa.wallet.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.res.stringResource
import com.bawa.wallet.R
import com.bawa.wallet.SettingsPrefs
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.dapp.DappApprovalSheet
import com.bawa.wallet.dapp.DappError
import com.bawa.wallet.dapp.DappMethodPolicy
import com.bawa.wallet.dapp.DappOrigin
import com.bawa.wallet.dapp.DappSession
import com.bawa.wallet.dapp.LocalWalletViewModel
import com.bawa.wallet.dapp.PrefsDappStore
import com.bawa.wallet.dapp.ProviderScript
import com.bawa.wallet.dapp.WalletDappHost
import com.bawa.wallet.ui.Gate
import com.bawa.wallet.ui.icons.AppIcons
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import com.bawa.wallet.ui.theme.SizeTokens
import com.bawa.wallet.ui.theme.Spacing

/**
 * RECHECK2 (Bawa phone verdict): Browser links load
 * INSIDE the wallet. DApp and Learn links open here, never
 * kicked out to an external browser app; leaving is an
 * explicit user choice ("Open outside" button).
 *
 * Safety: https only; no keys/seed ever exposed to the
 * page. CONNECT3H: when [InAppBrowserScreen.enableProvider]
 * is set (Discover DApp links only — never Learn/article or
 * explorer pages), an EIP-1193 provider is injected into
 * the main frame, bound to the natively observed origin by
 * a per-document secret token (see ProviderScript). Every
 * connect/sign/transaction needs a native approval sheet;
 * WalletConnect stays removed and wc: links stay refused.
 * Navigation stays in the WebView; non-https schemes are
 * refused, never handed to other apps.
 *
 * DEEPTEST fix A3: a site's Connect button used to dead-end
 * silently (its wc:/wallet-connect deep link was refused with
 * no message). Connect attempts now get a clean, honest
 * dialog; Back walks WebView history before leaving; load
 * errors clear on the next load and offer Retry; "Open
 * outside" opens the page actually on screen. No raw error
 * text ever reaches the user.
 */
object InAppBrowserPolicy {
    // RETEST10H SA-01: parse as a URI, never string-slice.
    // The old parse accepted userinfo phishing
    // (https://uniswap.org@evil.example/ displayed the
    // trusted name first) and loopback/LAN hosts, and
    // rejected uppercase HTTPS. Rules: https scheme
    // (case-insensitive), real host, no userInfo, host is
    // not localhost / an IP literal / a private name.
    private fun parse(url: String): java.net.URI? =
        runCatching { java.net.URI(url.trim()) }.getOrNull()

    private fun hostAllowed(host: String?): Boolean =
        // Batch 9: one shared public-host rule. The local
        // check missed Chromium's other IP spellings —
        // 127.1 and 0x7f.0.0.1 canonicalise to loopback in
        // the WebView while reading as ordinary names here.
        // IP literals (any spelling) never load: a DApp/Learn
        // link has no business pointing the JS-enabled
        // WebView at a raw address.
        com.bawa.wallet.net.PublicHostPolicy
            .isPublicHost(host, allowIpLiteral = false)

    fun allowed(url: String): Boolean {
        val uri = parse(url) ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        return hostAllowed(uri.host)
    }

    fun hostOf(url: String): String =
        parse(url)?.host?.lowercase()?.ifBlank { url } ?: url

    /**
     * SA-04: the bundled phishing check, applied to in-page
     * navigation exactly as at Discover launch — a flagged
     * host is refused with this warning line, never loaded
     * silently. Null = not listed (never a safety claim).
     */
    fun phishingWarning(url: String): String? =
        com.bawa.wallet.send.PhishingDomains.warningLine(
            com.bawa.wallet.send.PhishingDomains.check(url),
        )

    /** Why a main-frame load that reached onPageStarted
     *  (a server redirect — shouldOverrideUrlLoading never
     *  sees those) must be stopped. */
    enum class RedirectBlock { PHISHING, INSECURE }

    /**
     * BATCH12 (batch11 audit, Low): onPageStarted re-checked
     * phishing on redirects but not [allowed], so an
     * https -> http (or userinfo/IP-literal) redirect was
     * stopped only by the cleartext network config, and the
     * chrome still adopted the redirect target as the page
     * host / "Open outside" URL. Both checks now run on
     * every main-frame start; phishing is named first (the
     * more specific warning). Null/blank/about:blank is the
     * WebView's own empty document, not a navigation — it
     * neither blocks nor becomes the current page.
     */
    fun redirectBlock(url: String?): RedirectBlock? {
        val target = url?.trim().orEmpty()
        if (target.isEmpty() || target.equals("about:blank", ignoreCase = true)) {
            return null
        }
        if (phishingWarning(target) != null) return RedirectBlock.PHISHING
        if (!allowed(target)) return RedirectBlock.INSECURE
        return null
    }

    /** True when [url] may become the chrome's current page
     *  (host line + Open outside target). */
    fun adoptableAsCurrent(url: String?): Boolean {
        val target = url?.trim().orEmpty()
        return target.isNotEmpty() &&
            !target.equals("about:blank", ignoreCase = true) &&
            redirectBlock(target) == null
    }

    /**
     * A wallet-connect attempt: a wc:/walletconnect: deep link,
     * or an https universal link carrying one (uri=wc:… /
     * uri=wc%3A…). These are intercepted for the honest
     * connect dialog instead of being silently refused.
     */
    fun isConnectAttempt(url: String): Boolean {
        val scheme = url.substringBefore(':', "").lowercase()
        if (scheme == "wc" || scheme == "walletconnect") return true
        val lower = url.lowercase()
        return lower.contains("uri=wc:") || lower.contains("uri=wc%3a")
    }

    // SA-01: connect/error copy lives in EN/ES resources
    // (browser_connect_*, browser_load_error,
    // browser_http_error, browser_ssl_error,
    // browser_insecure_link) — clean copy only, never the
    // raw WebView error, status code or SSL detail.

    /**
     * RETEST10H SA-06: WebView text zoom follows the system
     * font scale (the old fixed 100 ignored large-font
     * users). Clamped to the platform's sane band; a
     * missing/NaN scale falls back to 100.
     */
    fun textZoomFor(fontScale: Float): Int {
        if (fontScale.isNaN() || fontScale <= 0f) return 100
        return (fontScale * 100f).toInt().coerceIn(85, 200)
    }

    /**
     * RETEST10H VA-27: the connect note is a dismissible
     * chip, shown once per browser visit until dismissed —
     * never a permanent two-line warning eating the page.
     */
    fun showViewOnlyChip(note: String?, dismissed: Boolean): Boolean =
        !note.isNullOrBlank() && !dismissed
}

/**
 * CONNECT3H bridge state for one browser visit. The token
 * is a 128-bit per-document secret: generated natively on
 * every main-frame document start, embedded only in the
 * injected script's closure, invalidated on navigation,
 * lock and release. Android exposes the JavascriptInterface
 * to every frame, so the token is the frame proof: a
 * cross-origin iframe cannot read the main frame's closure
 * and cannot forge a message (auditor C C1/C3).
 */
private class DappBridgeHolder {
    @Volatile var token: String? = null
    @Volatile var generation: Long = 0
    @Volatile var origin: DappOrigin? = null
    @Volatile var webView: WebView? = null
    @Volatile var session: DappSession? = null
    @Volatile var scope: kotlinx.coroutines.CoroutineScope? = null

    fun rotate(origin: DappOrigin?) {
        generation += 1
        this.origin = origin
        token = if (origin == null) {
            null
        } else {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            bytes.joinToString("") { "%02x".format(it) }
        }
    }

    fun invalidate() {
        generation += 1
        origin = null
        token = null
    }
}

private class DappBridge(private val holder: DappBridgeHolder) {
    @JavascriptInterface
    fun postMessage(json: String) {
        // Bounded, token-checked, origin-bound. Anything else
        // is dropped silently — a subframe or stale document
        // learns nothing, not even an error shape.
        if (json.length > DappMethodPolicy.MAX_PARAMS_BYTES + 4096) return
        val envelope = runCatching { Json.parseToJsonElement(json).jsonObject }
            .getOrNull() ?: return
        val presented = (envelope["token"] as? JsonPrimitive)?.contentOrNull ?: return
        val expected = holder.token ?: return
        if (!MessageDigest.isEqual(
                presented.toByteArray(Charsets.UTF_8),
                expected.toByteArray(Charsets.UTF_8),
            )
        ) {
            return
        }
        val origin = holder.origin ?: return
        val generation = holder.generation
        val session = holder.session ?: return
        val scope = holder.scope ?: return
        val id = (envelope["id"] as? JsonPrimitive)?.longOrNull ?: return
        val method = (envelope["method"] as? JsonPrimitive)?.contentOrNull ?: return
        if (method.length > 64) return
        val params = envelope["params"]
        scope.launch {
            val response: JsonObject = try {
                val result = session.handle(method, params, origin, generation)
                buildJsonObject {
                    put("id", id)
                    put("method", method)
                    put("result", result)
                }
            } catch (e: DappError) {
                buildJsonObject {
                    put("id", id)
                    put("error", buildJsonObject {
                        put("code", e.code)
                        put("message", e.message ?: "Request failed.")
                    })
                }
            } catch (e: Exception) {
                buildJsonObject {
                    put("id", id)
                    put("error", buildJsonObject {
                        put("code", -32603)
                        put("message", "The request could not be completed.")
                    })
                }
            }
            // Deliver only to the document that asked: if the
            // page navigated, reloaded or locked meanwhile,
            // the response is dropped, never handed to the
            // new document (auditor C C10).
            val view = holder.webView ?: return@launch
            if (holder.generation != generation || holder.token != expected) {
                return@launch
            }
            view.post {
                if (holder.generation == generation && holder.token == expected) {
                    view.evaluateJavascript(
                        ProviderScript.deliver(response.toString()), null,
                    )
                }
            }
        }
    }
}

/**
 * RETEST10H SA-06 cookie/storage decision (documented):
 * cookies + DOM storage are NOT cleared on every browser
 * close — DApps legitimately remember preferences, and this
 * browser session is disconnected on lock (CONNECT3H).
 * They ARE cleared when the wallet locks, so a locked
 * wallet leaves no DApp state behind. No lock hook exists
 * in this file's scope: the coordinator must call this
 * from the lock path (AppRoot gate transition to locked /
 * WalletViewModel.lock(), whichever owns it) — one call,
 * no arguments.
 */
fun clearInAppBrowserStorage() {
    android.webkit.CookieManager.getInstance()
        .removeAllCookies(null)
    android.webkit.CookieManager.getInstance().flush()
    android.webkit.WebStorage.getInstance().deleteAllData()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserScreen(
    title: String,
    url: String,
    viewOnlyNote: String?,
    onBack: () -> Unit,
    // CONNECT3H: only Discover DApp links and NFT
    // marketplace buy pages (OpenSea/Rarible) enable the
    // EIP-1193 provider. Learn/article, explorer and token
    // pages stay view-only (auditor C C5).
    enableProvider: Boolean = false,
    // Wave3 NFT buy: listing chain seeds the session
    // (connect sheet approves), expected listing binds
    // the site's buy transaction in the signing sheet.
    seedChainId: Long? = null,
    expectedListing: com.bawa.wallet.dapp.Seaport.ExpectedListing? = null,
) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var currentUrl by remember { mutableStateOf(url) }
    var currentHost by remember { mutableStateOf(InAppBrowserPolicy.hostOf(url)) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // SA-04: set when an in-page navigation is refused by
    // the phishing check; cleared by the next clean load.
    var phishingWarning by remember { mutableStateOf<String?>(null) }
    var showConnectDialog by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    // VA-27: per-visit chip dismissal (re-arms next open).
    var noteDismissed by remember(url) { mutableStateOf(false) }
    // SA-01: hoisted — semantics lambda is not composable.
    val dismissLabel = stringResource(R.string.browser_dismiss)
    // SA-06: page text follows the system font scale.
    val fontScale = LocalDensity.current.fontScale

    // CONNECT3H session: created once per browser visit.
    // No view model (preview/isolated test) = no provider.
    val vm = LocalWalletViewModel.current
    val providerEnabled = enableProvider && vm != null
    val scope = rememberCoroutineScope()
    val bridgeHolder = remember { DappBridgeHolder() }
    val session = remember(providerEnabled, seedChainId, expectedListing) {
        if (!providerEnabled || vm == null) {
            null
        } else {
            DappSession(
                seedChainId = seedChainId,
                expectedListing = expectedListing,
                host = WalletDappHost(
                    vm,
                    context.getSharedPreferences(
                        SettingsPrefs.NAME, android.content.Context.MODE_PRIVATE,
                    ),
                ),
                store = PrefsDappStore(context),
                scope = scope,
            )
        }
    }
    val sessionState by (session?.state?.collectAsState()
        ?: remember { mutableStateOf<DappSession.State?>(null) })
    // Account switch / watch / lock under an open page.
    val gate = vm?.gate?.collectAsState()?.value
    val accountIndex = vm?.accountIndex?.collectAsState()?.value
    val watching = vm?.watchAccount?.collectAsState()?.value
    LaunchedEffect(session, gate, accountIndex, watching) {
        val active = session ?: return@LaunchedEffect
        if (gate != null && gate != Gate.UNLOCKED && gate != Gate.WATCH) {
            bridgeHolder.invalidate()
            active.onDisconnectAll()
        } else {
            active.onAccountChanged()
        }
    }
    LaunchedEffect(session) {
        bridgeHolder.session = session
        bridgeHolder.scope = scope
        session?.eventSink = { json ->
            val view = bridgeHolder.webView
            val token = bridgeHolder.token
            if (view != null && token != null) {
                view.post {
                    if (bridgeHolder.token == token) {
                        view.evaluateJavascript(ProviderScript.deliver(json), null)
                    }
                }
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(session) {
        onDispose {
            bridgeHolder.invalidate()
            session?.onDisconnectAll()
            session?.eventSink = null
        }
    }

    // DEEPTEST fix A3: Back walks the page history first;
    // only at the first page does it leave the browser (the
    // caller's own BackHandler, registered earlier, then
    // takes over because this one disables itself).
    androidx.activity.compose.BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }

    // SA-06: pause page timers/JS with the app; resume on
    // return. Destruction happens in AndroidView onRelease.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE ->
                    webView?.onPause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME ->
                    webView?.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showConnectDialog) {
        HouseDialog(
            onDismissRequest = { showConnectDialog = false },
            title = stringResource(R.string.browser_connect_title),
            text = {
                Text(
                    stringResource(R.string.browser_connect_body),
// Wave25: explicit full ink.
                    color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("inapp-browser-connect-body"),
                )
            },
            confirmButton = {
                HousePrimaryButton(
                    label = stringResource(R.string.browser_got_it),
                    fillWidth = false,
                    testTag = "inapp-browser-connect-ok",
                    onClick = { showConnectDialog = false },
                )
            },
        )
    }

    // RETEST8H: chrome is padded, the WebView is edge-to-edge —
    // 20dp padding around the page cropped DApp text on both
    // sides and read as "text not fully displayed".
    // RETEST10H VA-27: compact chrome — ONE host bar
    // (close + secure mark + host + secondary Open outside)
    // instead of title row + host row + warning paragraph;
    // the connect note is a dismissible one-line chip.
    // The DApp name ([title]) rides in the host semantics.
    Column(modifier = Modifier.fillMaxSize()) {
      Column(
          modifier = Modifier.padding(
              horizontal = Spacing.lg, vertical = Spacing.xs,
          ),
          verticalArrangement = Arrangement.spacedBy(Spacing.xs),
      ) {
        // Wave37 capture: at font2.0/320dp Open outside
        // squeezed the host to a 1-2 char tower; at
        // large font it stacks under the host row.
        val largeChrome = LocalDensity.current.fontScale > 1.15f
        val openOutside: () -> Unit = {
            // Explicit user choice only — and the page
            // actually on screen, not the catalogue URL
            // the browser was opened with.
            val target = currentUrl.takeIf {
                InAppBrowserPolicy.allowed(it) &&
                    InAppBrowserPolicy.phishingWarning(it) == null
            } ?: url
            if (InAppBrowserPolicy.allowed(target) &&
                InAppBrowserPolicy.phishingWarning(target) == null
            ) {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(target)),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = SizeTokens.TouchTarget),
            // Wave37: close/shield align with the
            // first host line when it wraps tall.
            verticalAlignment = if (largeChrome) {
                Alignment.Top
            } else {
                Alignment.CenterVertically
            },
        ) {
            HouseIconButton(
                icon = AppIcons.CloseOutline,
                contentDescription = stringResource(R.string.browser_close),
                testTag = "inapp-browser-close",
                onClick = onBack,
            )
            Spacer(Modifier.width(Spacing.sm))
            // HTTPS-only gate mark. (AppIcons has no lock
            // glyph yet — coordinator: add LockOutline and
            // swap; shield-check must not read as a safety
            // verdict on the site itself.)
            Icon(
                AppIcons.ShieldCheck,
                contentDescription = stringResource(R.string.browser_secure_connection),
                // Wave17: HTTPS trust mark full ink, full glyph.
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(SizeTokens.IconGlyph),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                currentHost,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                // VA-03: the host is the one trust fact on
                // screen — it wraps in full instead of
                // ellipsising (semantics keep title + host
                // for TalkBack). B13-04: uncapped — a long
                // host at fontScale 2.0 in the width left
                // by close + shield + Open outside still
                // ellipsised at two lines.
                maxLines = Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
                    .testTag("inapp-browser-host")
                    .semantics {
                        contentDescription = "$title, $currentHost"
                    },
            )
            // VA-27: kept, but secondary — a quiet text
            // action, not a peer of the page.
            if (!largeChrome) {
                HouseTextButton(
                    label = stringResource(R.string.browser_open_outside),
                    testTag = "inapp-browser-external",
                    edgeAligned = true,
                    edgeAlignEnd = true,
                    onClick = openOutside,
                )
            }
        }
        if (largeChrome) {
            // Wave37: Open outside stacks under the
            // host row whole at large font.
            HouseTextButton(
                label = stringResource(R.string.browser_open_outside),
                testTag = "inapp-browser-external",
                edgeAligned = true,
                edgeAlignEnd = true,
                modifier = Modifier.align(Alignment.End),
                onClick = openOutside,
            )
        }
        val chipNote = viewOnlyNote
        if (chipNote != null && sessionState?.connectedAddress == null &&
            InAppBrowserPolicy.showViewOnlyChip(chipNote, noteDismissed)
        ) {
            Surface(
                shape = RoundedCornerShape(Spacing.lg),
                color = MaterialTheme.colorScheme.secondaryContainer,
                // Wave29: browser note surface content ink explicit.
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = Spacing.md,
                        // Wave37: text clears the pill
                        // edge when top-aligned tall.
                        top = if (
                            LocalDensity.current.fontScale > 1.15f
                        ) Spacing.sm else Spacing.xs,
                        bottom = Spacing.xs,
                    ),
                    // Wave37: dismiss/disconnect align
                    // with the first text line tall.
                    verticalAlignment = if (
                        LocalDensity.current.fontScale > 1.15f
                    ) Alignment.Top else Alignment.CenterVertically,
                ) {
                    Text(
                        chipNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme
                            .onSecondaryContainer,
                        // VA-03: the connect note wraps in
                        // full, never ellipsised. B13-04:
                        // uncapped, as the host above.
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f)
                            .testTag("inapp-browser-note")
                            .semantics {
                                contentDescription = chipNote
                            },
                    )
                    Box(
                        modifier = Modifier.size(SizeTokens.TouchTarget)
                            .testTag("inapp-browser-note-dismiss")
                            // Wave31: dismiss ripple clipped to
                            // pill + paired container ink.
                            .clip(MaterialTheme.shapes.extraLarge)
                            .clickable(
                                interactionSource = null,
                                indication = androidx.compose.material3.ripple(
                                    color = MaterialTheme.colorScheme
                                        .onSecondaryContainer,
                                ),
                                role = Role.Button,
                            ) {
                                noteDismissed = true
                            }
                            .semantics {
                                contentDescription = dismissLabel
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            AppIcons.CloseOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme
                                .onSecondaryContainer,
                            modifier = Modifier.size(SizeTokens.GlyphSmall),
                        )
                    }
                }
            }
        }
      }
        if (progress in 1..99) {
            // Wave28: browser progress explicit house
            // colours, not library defaults.
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme
                    .surfaceVariant,
                // Wave33: browser progress round cap
                // (pill grammar), not library butt end.
                strokeCap = androidx.compose.ui.graphics
                    .StrokeCap.Round,
            )
        }
        phishingWarning?.let { warning ->
            HouseBanner(
                text = warning,
                tone = HouseBannerTone.DANGER,
                testTag = "inapp-browser-phishing",
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        }
        // CONNECT3H: connected state is always visible in the
        // chrome with a disconnect action (auditor C C13);
        // session notices (watch refusal, SIWE block, failed
        // send) are plain banners, never raw errors.
        val activeSession = session
        val activeState = sessionState
        if (activeSession != null && activeState != null &&
            activeState.connectedAddress != null
        ) {
            Surface(
                shape = RoundedCornerShape(Spacing.lg),
                color = MaterialTheme.colorScheme.secondaryContainer,
                // Wave29: connected surface content ink explicit.
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = Spacing.lg),
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = Spacing.md,
                        // Wave37: text clears the pill
                        // edge when top-aligned tall.
                        top = if (
                            LocalDensity.current.fontScale > 1.15f
                        ) Spacing.sm else Spacing.xs,
                        bottom = Spacing.xs,
                    ),
                    // Wave37: dismiss/disconnect align
                    // with the first text line tall.
                    verticalAlignment = if (
                        LocalDensity.current.fontScale > 1.15f
                    ) Alignment.Top else Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(
                            R.string.browser_connected,
                            activeState.chain.name,
                            activeState.connectedAddress?.let {
                                it.take(6) + "…" + it.takeLast(4)
                            } ?: "",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = Int.MAX_VALUE,
                        modifier = Modifier.weight(1f)
                            .testTag("dapp-connected-chip"),
                    )
                    HouseTextButton(
                        label = stringResource(R.string.browser_disconnect),
                        testTag = "dapp-disconnect",
                        onClick = { activeSession.disconnectCurrent() },
                    )
                }
            }
        }
        if (activeSession != null && activeState?.notice != null) {
            HouseBanner(
                text = activeState.notice.orEmpty(),
                tone = HouseBannerTone.CAUTION,
                testTag = "dapp-notice",
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
            HouseTextButton(
                label = stringResource(R.string.browser_dismiss),
                testTag = "dapp-notice-dismiss",
                onClick = { activeSession.clearNotice() },
            )
        }
        loadError?.let { error ->
            HouseBanner(text = error, tone = HouseBannerTone.CAUTION, modifier = Modifier.padding(horizontal = Spacing.lg))
            HouseTextButton(
                label = stringResource(R.string.common_retry),
                testTag = "inapp-browser-retry",
                onClick = {
                    loadError = null
                    val target = currentUrl.takeIf {
                        InAppBrowserPolicy.allowed(it) &&
                            InAppBrowserPolicy.phishingWarning(it) == null
                    } ?: url
                    if (InAppBrowserPolicy.allowed(target) &&
                        InAppBrowserPolicy.phishingWarning(target) == null
                    ) {
                        webView?.loadUrl(target)
                    } else {
                        loadError = context.getString(R.string.browser_insecure_link)
                    }
                },
            )
        }
        AndroidView(
            // BH-103: weight(1f), not fillMaxSize — as an
            // unweighted Column child fillMaxSize measured
            // the WebView taller than the visible remainder
            // (chrome above it), so fixed-bottom page UI
            // (Uniswap's connect modal) sat below the fold
            // as a 5px sliver and every tap dismissed it.
            modifier = Modifier.weight(1f).fillMaxWidth()
                .testTag("inapp-browser-webview"),
            factory = { ctx ->
                WebView(ctx).apply {
                    webView = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // RETEST8H root cause: without a wide viewport
                    // DApp pages laid out at desktop width inside a
                    // phone WebView — text cropped at both edges,
                    // "not fully displayed" on Bawa's phone.
                    settings.useWideViewPort = true
                    // BH-103: overview mode zooms out to fit
                    // and lets the layout viewport diverge
                    // from the visual viewport, pushing
                    // bottom-anchored modals off-screen.
                    // Responsive DApps declare device-width;
                    // pinch zoom stays available below.
                    settings.loadWithOverviewMode = false
                    // SA-06: follow the system font scale
                    // instead of pinning 100 (large-font
                    // users got unscaled page text).
                    settings.textZoom =
                        InAppBrowserPolicy.textZoomFor(fontScale)
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    // No file/content access, no mixed content.
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    // Batch 9: explicit, not platform-default —
                    // no pop-up windows, no JS window-open, no
                    // geolocation, no file-URL origin access.
                    // A DApp page needs none of these.
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setGeolocationEnabled(false)
                    @Suppress("DEPRECATION")
                    settings.allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.mixedContentMode =
                        android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    // CONNECT3H: the bridge object exists only
                    // when the provider is enabled for this
                    // visit, and every method on it demands
                    // the per-document token (see DappBridge).
                    if (providerEnabled) {
                        bridgeHolder.webView = this
                        addJavascriptInterface(
                            DappBridge(bridgeHolder), ProviderScript.BRIDGE_NAME,
                        )
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(
                            view: WebView?,
                            newProgress: Int,
                        ) {
                            progress = newProgress
                        }

                        // Batch 9: geolocation is refused
                        // outright, never prompted for.
                        override fun onGeolocationPermissionsShowPrompt(
                            origin: String?,
                            callback: android.webkit
                                .GeolocationPermissions.Callback?,
                        ) {
                            callback?.invoke(origin, false, false)
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val target = request?.url?.toString() ?: return true
                            // Error-fix 2026-12-25: subframe
                            // navigations reach this callback too.
                            // A hostile iframe must not raise the
                            // connect dialog, the phishing warning
                            // or the link error over the main page:
                            // subframes are allowed/blocked
                            // silently by the same scheme +
                            // phishing rules, with no UI state.
                            if (request?.isForMainFrame != true) {
                                return !InAppBrowserPolicy.allowed(target) ||
                                    InAppBrowserPolicy.phishingWarning(target) != null
                            }
                            // DEEPTEST fix A3: a Connect tap's
                            // wc:/wallet-connect link gets the
                            // honest connect dialog, never a
                            // silent dead end.
                            if (InAppBrowserPolicy.isConnectAttempt(target)) {
                                showConnectDialog = true
                                return true
                            }
                            if (!InAppBrowserPolicy.allowed(target)) {
                                // Refuse every non-https scheme
                                // instead of handing the user to
                                // another app — named, not silent.
                                loadError = context.getString(
                                    R.string.browser_link_not_opened,
                                )
                                return true
                            }
                            // SA-04: in-page navigation gets the
                            // same phishing check as Discover
                            // launch — flagged = blocked + named.
                            val warning =
                                InAppBrowserPolicy.phishingWarning(target)
                            if (warning != null) {
                                phishingWarning = warning
                                return true
                            }
                            return false
                        }

                        override fun onPageStarted(
                            view: WebView?,
                            pageUrl: String?,
                            favicon: android.graphics.Bitmap?,
                        ) {
                            // SA-04 + BATCH12: server redirects
                            // bypass shouldOverrideUrlLoading,
                            // so the main-frame start is checked
                            // too — a flagged host is stopped +
                            // named, and a redirect off https
                            // (or to userinfo / an IP literal)
                            // is stopped with the insecure-link
                            // line. Neither is ever presented
                            // as the page: currentUrl/currentHost
                            // keep naming the last allowed page.
                            when (InAppBrowserPolicy.redirectBlock(pageUrl)) {
                                InAppBrowserPolicy.RedirectBlock.PHISHING -> {
                                    phishingWarning = pageUrl?.let {
                                        InAppBrowserPolicy.phishingWarning(it)
                                    }
                                    view?.stopLoading()
                                    return
                                }
                                InAppBrowserPolicy.RedirectBlock.INSECURE -> {
                                    loadError = context.getString(
                                        R.string.browser_insecure_link,
                                    )
                                    view?.stopLoading()
                                    return
                                }
                                null -> Unit
                            }
                            // CONNECT3H: a new main-frame
                            // document rotates the bridge token
                            // and generation, rejects approvals
                            // from the old document, rebinds the
                            // session to the natively observed
                            // origin and injects the provider.
                            // Blocked pages get no provider.
                            if (providerEnabled) {
                                val origin = if (
                                    InAppBrowserPolicy.adoptableAsCurrent(pageUrl)
                                ) {
                                    DappOrigin.fromUrl(pageUrl)
                                } else {
                                    null
                                }
                                bridgeHolder.rotate(origin)
                                session?.onNavigation(origin, bridgeHolder.generation)
                                if (origin != null) {
                                    injectProvider(view, bridgeHolder, session)
                                }
                            }
                            // A new load supersedes the last
                            // error — the banner never sits above
                            // a page that is loading fine.
                            loadError = null
                            phishingWarning = null
                            if (InAppBrowserPolicy.adoptableAsCurrent(pageUrl)) {
                                currentUrl = pageUrl.orEmpty()
                                currentHost =
                                    InAppBrowserPolicy.hostOf(pageUrl.orEmpty())
                            }
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onPageFinished(view: WebView?, pageUrl: String?) {
                            // CONNECT3H: re-announce on finish
                            // for pages whose scripts ran before
                            // the start injection (same token;
                            // the script is idempotent per
                            // document).
                            if (providerEnabled &&
                                InAppBrowserPolicy.adoptableAsCurrent(pageUrl) &&
                                DappOrigin.fromUrl(pageUrl) == bridgeHolder.origin &&
                                bridgeHolder.origin != null
                            ) {
                                injectProvider(view, bridgeHolder, session)
                            }
                            // BATCH12: a stopped redirect can
                            // still finish — only an allowed
                            // page becomes the chrome's current.
                            if (InAppBrowserPolicy.adoptableAsCurrent(pageUrl)) {
                                currentUrl = pageUrl.orEmpty()
                                currentHost =
                                    InAppBrowserPolicy.hostOf(pageUrl.orEmpty())
                            }
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView?,
                            pageUrl: String?,
                            isReload: Boolean,
                        ) {
                            if (InAppBrowserPolicy.adoptableAsCurrent(pageUrl)) {
                                currentUrl = pageUrl.orEmpty()
                                currentHost =
                                    InAppBrowserPolicy.hostOf(pageUrl.orEmpty())
                            }
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            if (request?.isForMainFrame == true) {
                                loadError = context.getString(
                                    R.string.browser_load_error, currentHost,
                                )
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: WebResourceResponse?,
                        ) {
                            // Bot-wall / 404 / 500 on the main
                            // frame: clean copy + Retry, never a
                            // blank page or a raw status.
                            if (request?.isForMainFrame == true) {
                                loadError = context.getString(
                                    R.string.browser_http_error, currentHost,
                                )
                            }
                        }

                        override fun onReceivedSslError(
                            view: WebView?,
                            handler: SslErrorHandler?,
                            error: SslError?,
                        ) {
                            // Never proceed past a bad
                            // certificate; say so plainly.
                            handler?.cancel()
                            loadError = context.getString(
                                R.string.browser_ssl_error, currentHost,
                            )
                        }
                    }
                    val initialWarning =
                        InAppBrowserPolicy.phishingWarning(url)
                    if (!InAppBrowserPolicy.allowed(url)) {
                        loadError = context.getString(R.string.browser_insecure_link)
                    } else if (initialWarning != null) {
                        // SA-04: launch-consistent — flagged
                        // hosts never load, whoever opened us.
                        phishingWarning = initialWarning
                    } else {
                        loadUrl(url)
                    }
                }
            },
            update = { view ->
                // SA-06: a font-scale change while the page
                // is open re-zooms it live.
                val zoom = InAppBrowserPolicy.textZoomFor(fontScale)
                if (view.settings.textZoom != zoom) {
                    view.settings.textZoom = zoom
                }
            },
            onRelease = { view ->
                // SA-06: leaving the browser stops and
                // destroys the WebView — no leaked page, JS
                // timers or history surviving the visit.
                // Cookies/DOM storage follow the documented
                // decision above (cleared on wallet lock via
                // clearInAppBrowserStorage, not per close).
                bridgeHolder.invalidate()
                session?.onDisconnectAll()
                if (bridgeHolder.webView === view) bridgeHolder.webView = null
                view.stopLoading()
                view.removeJavascriptInterface(ProviderScript.BRIDGE_NAME)
                view.webChromeClient = null
                view.webViewClient = WebViewClient()
                view.clearHistory()
                view.removeAllViews()
                view.destroy()
                if (webView === view) webView = null
            },
        )
    }
    // CONNECT3H: the approval sheet overlays the page; the
    // page cannot dismiss it except by the user's reject.
    val activeSession = session
    val pending = sessionState?.pending
    if (activeSession != null && pending != null) {
        DappApprovalSheet(
            session = activeSession,
            pending = pending,
            queuedCount = sessionState?.queuedCount ?: 0,
        )
    }
}

/** Injects the provider into the main frame of [view]. */
private fun injectProvider(
    view: WebView?,
    holder: DappBridgeHolder,
    session: DappSession?,
) {
    val target = view ?: return
    val token = holder.token ?: return
    val state = session?.state?.value
    val chainIdHex = Hex.toQuantity(
        BigInteger.valueOf(state?.chainId ?: 1L),
    )
    val script = ProviderScript.build(
        token = token,
        chainIdHex = chainIdHex,
        account = state?.connectedAddress,
    )
    target.evaluateJavascript(script, null)
}
