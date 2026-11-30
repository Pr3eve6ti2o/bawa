package com.bawa.wallet.ui.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Still-open §75 (9) — JVM unit tests for the OS-level deep-link
 * gate: extractPaymentDeepLinkUri accepts exactly the payment-URI
 * schemes parsePaymentUri handles (BIP-21 bitcoin:/litecoin:/
 * dogecoin:, EIP-681 ethereum:, Solana Pay solana:, TON
 * ton://transfer/) and refuses everything else, so MainActivity
 * never routes an unrelated intent into the Send prefill.
 */
class DeepLinkTest {

    private val btc = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"
    private val eth = "0x742d35Cc6634C0532925a3b844Bc454e4438f44e"

    @Test
    fun bip21SchemesAccepted() {
        assertEquals("bitcoin:$btc?amount=0.5", extractPaymentDeepLinkUri("bitcoin:$btc?amount=0.5"))
        assertEquals(
            "litecoin:LT1qexample?amount=1",
            extractPaymentDeepLinkUri("litecoin:LT1qexample?amount=1"),
        )
        assertEquals(
            "dogecoin:DExample?amount=10",
            extractPaymentDeepLinkUri("dogecoin:DExample?amount=10"),
        )
    }

    @Test
    fun eip681AndSolanaPayAccepted() {
        assertEquals("ethereum:$eth", extractPaymentDeepLinkUri("ethereum:$eth"))
        assertEquals(
            "ethereum:$eth@1?value=1000000000000000000",
            extractPaymentDeepLinkUri("ethereum:$eth@1?value=1000000000000000000"),
        )
        assertEquals(
            "solana:DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK?amount=1.5",
            extractPaymentDeepLinkUri("solana:DYw8jCTfwHNRJhhmFcbXvVDTqWMEVFBX6ZKUmG5CNSKK?amount=1.5"),
        )
    }

    @Test
    fun tonTransferAccepted() {
        val uri = "ton://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ?amount=1000000000"
        assertEquals(uri, extractPaymentDeepLinkUri(uri))
    }

    @Test
    fun schemeMatchIsCaseInsensitiveAndTrimsWhitespace() {
        // The scheme match is case-insensitive, but the returned URI
        // is the input unchanged (only trimmed) — the parser downstream
        // handles the case, exactly as onScanned does with scanned text.
        assertEquals("BITCOIN:$btc", extractPaymentDeepLinkUri("BITCOIN:$btc"))
        assertEquals("bitcoin:$btc", extractPaymentDeepLinkUri("  bitcoin:$btc  "))
        assertEquals(
            "TON://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ",
            extractPaymentDeepLinkUri("TON://transfer/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ"),
        )
    }

    @Test
    fun nonPaymentLinksRejected() {
        assertNull(extractPaymentDeepLinkUri(null))
        assertNull(extractPaymentDeepLinkUri(""))
        assertNull(extractPaymentDeepLinkUri("   "))
        assertNull(extractPaymentDeepLinkUri("not a uri"))
        assertNull(extractPaymentDeepLinkUri("bitcoin"))
        assertNull(extractPaymentDeepLinkUri("https://example.com/pay?amount=1"))
        assertNull(extractPaymentDeepLinkUri("bawa://send?address=$eth"))
    }

    @Test
    fun tronRefusedLikeOnTheWeb() {
        // TRON has no bare payment-request URI standard; no tron:
        // scheme is recognised, never invented.
        assertNull(extractPaymentDeepLinkUri("tron:TXrL8D8yP8yP8yP8yP8yP8yP8yP8yP8yP8yP8y"))
        assertNull(extractPaymentDeepLinkUri("tron://transfer/TXrL8D8yP8yP8yP8yP8yP8yP8yP8yP8yP8yP8y"))
    }

    @Test
    fun bareTonLinksRejected() {
        // Only ton://transfer/ is a payment link; a bare ton:
        // address or any other ton:// host must not reach Send as a
        // verbatim recipient.
        assertNull(extractPaymentDeepLinkUri("ton:EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ"))
        assertNull(extractPaymentDeepLinkUri("ton://send/EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ"))
        assertNull(extractPaymentDeepLinkUri("ton://EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAJKZ"))
    }
}
