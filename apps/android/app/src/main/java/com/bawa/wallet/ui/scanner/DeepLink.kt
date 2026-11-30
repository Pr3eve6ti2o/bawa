package com.bawa.wallet.ui.scanner

/**
 * OS-level deep links (still-open §75 (9), Lane 4 follow-up).
 *
 * Until this change the app had no intent-filter handling: tapping a
 * payment link (bitcoin:, ethereum:, ...) in another app did nothing
 * useful. The manifest now declares VIEW intent-filters for exactly
 * the URI families [parsePaymentUri] handles — BIP-21 (bitcoin: /
 * litecoin: / dogecoin:), EIP-681 (ethereum:), Solana Pay (solana:)
 * and the TON deep link (ton://transfer/<address>) — and
 * MainActivity routes the incoming intent into
 * WalletViewModel.onDeepLink, which reuses the existing
 * [WalletViewModel.onScanned] parsing. TRON is refused on the web
 * (no bare payment-request URI standard), so no tron: scheme is
 * declared here either — never invented.
 *
 * Pure Kotlin, no Android imports, so the scheme gate is
 * unit-testable on the JVM like [parsePaymentUri]. The manifest
 * filters are the first gate (Android only delivers matching
 * intents); this function is the second — MainActivity must not
 * trust the intent's data string on its own, and the ViewModel
 * must not navigate on an unrecognised link.
 *
 * A deep link never sends anything: it only prefills the Send
 * screen exactly as a QR scan of the same text would, and sending
 * is not implemented on Android.
 */

/** Payment-URI schemes the app answers to at the OS level. */
val PAYMENT_DEEP_LINK_SCHEMES: Set<String> = setOf(
    "bitcoin",
    "litecoin",
    "dogecoin",
    "ethereum",
    "solana",
    "ton",
)

/**
 * Returns the deep-link URI to handle, or null when the intent data
 * is not a payment link this app handles. The scheme match is
 * case-insensitive (Android normalises the scheme, but a pasted or
 * crafted string may not be). TON only counts as ton://transfer/ —
 * [parsePaymentUri] handles no other TON form, so a bare ton: link
 * must not reach the Send screen as a verbatim recipient.
 */
fun extractPaymentDeepLinkUri(dataString: String?): String? {
    val trimmed = dataString?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val schemeEnd = trimmed.indexOf(':')
    if (schemeEnd <= 0) return null
    val scheme = trimmed.substring(0, schemeEnd).lowercase()
    if (scheme !in PAYMENT_DEEP_LINK_SCHEMES) return null
    if (scheme == "ton" && !trimmed.startsWith("ton://transfer/", ignoreCase = true)) {
        return null
    }
    return trimmed
}
