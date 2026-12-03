package com.bawa.wallet.ui.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Survey follow-through, Lane 4 — JVM unit tests for the Kotlin
 * port of the web's parsePaymentUri. Pure Kotlin, no Android
 * classes, no Robolectric. Cases mirror the web's
 * payment-links.test.ts "parsePaymentUri — round-trips and
 * rejection" block, plus the two places the port deliberately
 * differs from the web: BIP-21 label/message are kept, and an
 * unknown req-* parameter fails the parse.
 *
 * The fakes use real registry values (chain ids from chains.json,
 * contracts from tokens.json) so a drift between the port's
 * expectations and the shipped data fails here, not on a phone.
 */
class PaymentUriTest {

    private val ethAddress = "0x742d35Cc6634C0532925a3b844Bc454e4438f44e"
    private val baseRecipient = "0x4e2CA414541B24df8761959A5Cd02c27B71bb092"
    private val btcAddress = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"
    private val solAddress = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    private val tonAddress = "EQD8TJ8mLxYlE2kF6aJ8qS2LhGqKqJ1mN3pR4tS5uU6vV7wW8xX9yYzZ"

    /** EVM chain ids from the shipped registry (chains.json). */
    private val evmChains: (Int) -> String? = { chainId ->
        when (chainId) {
            1 -> "eth"
            56 -> "bsc"
            137 -> "matic"
            250 -> "fantom"
            8453 -> "base"
            else -> null
        }
    }

    /** Known tokens from the shipped registry (tokens.json). */
    private val tokens: (String, String) -> PaymentTokenInfo? = { chainId, contract ->
        val key = "${chainId.lowercase()}:${contract.lowercase()}"
        when (key) {
            "eth:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48" ->
                PaymentTokenInfo("0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", 6)
            "eth:0xdac17f958d2ee523a2206206994597c13d831ec7" ->
                PaymentTokenInfo("0xdAC17F958D2ee523a2206206994597C13D831ec7", 6)
            "base:0x833589fcd6edb6e08f4c7c32d4f71b54bda02913" ->
                PaymentTokenInfo("0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913", 6)
            "sol:epjfwdd5aufqssqem2qn1xzybapc8g4weggkzwytdt1v" ->
                PaymentTokenInfo("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", 6)
            "ton:eqcxe6mutqjkfngfarotkot1lzbdiix1kcixrv7nw2id_sds" ->
                PaymentTokenInfo("EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs", 6)
            else -> null
        }
    }

    private fun parse(uri: String): ParsePaymentUriResult =
        parsePaymentUri(uri, evmChains, tokens)

    private fun ok(uri: String): PaymentRequest {
        val result = parse(uri)
        assertTrue("expected Ok for $uri, got $result", result is ParsePaymentUriResult.Ok)
        return (result as ParsePaymentUriResult.Ok).request
    }

    private fun failReason(uri: String): String {
        val result = parse(uri)
        assertTrue("expected Fail for $uri, got $result", result is ParsePaymentUriResult.Fail)
        return (result as ParsePaymentUriResult.Fail).reason
    }

    // --- exact decimal helpers ----------------------------------------

    @Test
    fun decimalToBaseUnitsExact() {
        assertEquals("1000000000000000000", decimalToBaseUnits("1", 18))
        assertEquals("50000000", decimalToBaseUnits("0.5", 8))
        assertEquals("1", decimalToBaseUnits("0.00000001", 8))
        assertEquals("0", decimalToBaseUnits("0", 18))
        assertEquals("0", decimalToBaseUnits("0.000", 6))
        assertNull(decimalToBaseUnits("0.000000001", 8))
        assertNull(decimalToBaseUnits("1.5e3", 18))
        assertNull(decimalToBaseUnits("abc", 18))
        assertNull(decimalToBaseUnits("", 18))
        // 1D-F19: the shared helper accepts a leading '-', but
        // user-entered amounts here must be non-negative.
        assertNull(decimalToBaseUnits("-1", 18))
        assertNull(decimalToBaseUnits(" -1 ", 18))
    }

    @Test
    fun baseUnitsToDecimalExact() {
        assertEquals("1", baseUnitsToDecimal("1000000000000000000", 18))
        assertEquals("0.5", baseUnitsToDecimal("50000000", 8))
        assertEquals("25", baseUnitsToDecimal("25000000", 6))
        assertEquals("0.00000001", baseUnitsToDecimal("1", 8))
        assertEquals("0", baseUnitsToDecimal("0", 18))
        assertNull(baseUnitsToDecimal("1.5", 18))
        assertNull(baseUnitsToDecimal("-5", 18))
    }

    // --- BIP-21 --------------------------------------------------------

    @Test
    fun bip21ParsesAmountLabelAndMessage() {
        // The port keeps label/message; the web parser drops them.
        val request = ok(
            "bitcoin:$btcAddress?amount=0.5&label=My%20Shop&message=Thanks%20for%20the%20coffee",
        )

        assertEquals("btc", request.chain)
        assertEquals(btcAddress, request.address)
        assertEquals("0.5", request.amount)
        assertEquals("My Shop", request.label)
        assertEquals("Thanks for the coffee", request.message)
        assertNull(request.tokenContract)
    }

    @Test
    fun bip21LitecoinAndDogecoinSchemes() {
        assertEquals("ltc", ok("litecoin:LTg7Qd2b6m8Q9wE1rT2yU3iO4pA5sD6fG7h?amount=2").chain)
        assertEquals("doge", ok("dogecoin:DH5yaieqoZN36fDVciNyRueRG4G6y3oEyaa?amount=10").chain)
    }

    @Test
    fun bip21WithoutAmountIsAnyAmount() {
        val request = ok("bitcoin:$btcAddress")

        assertEquals("btc", request.chain)
        assertNull(request.amount)
    }

    @Test
    fun bip21RejectsBadAmount() {
        // Nine decimal places: finer than BTC's 8.
        failReason("bitcoin:$btcAddress?amount=0.000000001")
        failReason("bitcoin:$btcAddress?amount=abc")
        failReason("bitcoin:$btcAddress?amount=1.5e3")
    }

    @Test
    fun bip21RejectsMissingAddress() {
        failReason("bitcoin:?amount=0.5")
        failReason("bitcoin:")
    }

    @Test
    fun bip21RejectsUnknownRequiredParameter() {
        // BIP-21: a req-* parameter the client does not understand
        // must fail, never be silently ignored.
        failReason("bitcoin:$btcAddress?amount=0.5&req-unknown=1")
    }

    @Test
    fun bip21IgnoresUnknownPlainParameter() {
        val request = ok("bitcoin:$btcAddress?amount=0.5&other=ignored")

        assertEquals("0.5", request.amount)
    }

    @Test
    fun bip21SchemeIsCaseInsensitive() {
        assertEquals("btc", ok("BITCOIN:$btcAddress?amount=0.5").chain)
    }

    @Test
    fun bip21ParsesWithoutAnyRegistry() {
        // BIP-21 needs no chain or token lookup: the default lambdas
        // (resolving nothing) still parse it.
        val result = parsePaymentUri("bitcoin:$btcAddress?amount=0.5")

        assertTrue(result is ParsePaymentUriResult.Ok)
        assertEquals("btc", (result as ParsePaymentUriResult.Ok).request.chain)
    }

    // --- EIP-681 -------------------------------------------------------

    @Test
    fun eip681NativeValueInWei() {
        val request = ok("ethereum:$ethAddress@1?value=1000000000000000000")

        assertEquals("eth", request.chain)
        assertEquals(ethAddress, request.address)
        assertEquals("1", request.amount)
        assertNull(request.tokenContract)
    }

    @Test
    fun eip681UsesChainIdForOtherChains() {
        assertEquals("base", ok("ethereum:$ethAddress@8453?value=1000000000000000000").chain)
        assertEquals("fantom", ok("ethereum:$ethAddress@250?value=1000000000000000000").chain)
    }

    @Test
    fun eip681WithoutChainIdDefaultsToEthereum() {
        val request = ok("ethereum:$ethAddress?value=500000000000000000")

        assertEquals("eth", request.chain)
        assertEquals("0.5", request.amount)
    }

    @Test
    fun eip681WithoutValueIsAnyAmount() {
        val request = ok("ethereum:$ethAddress@1")

        assertEquals("eth", request.chain)
        assertNull(request.amount)
    }

    @Test
    fun eip681AcceptsPayPrefix() {
        val request = ok("ethereum:pay-$ethAddress@1?value=1000000000000000000")

        assertEquals(ethAddress, request.address)
        assertEquals("1", request.amount)
    }

    @Test
    fun eip681RejectsHexAndScientificChainIds() {
        // Number() would accept both; the strict-decimal rule refuses.
        failReason("ethereum:$ethAddress@0x89?value=1")
        failReason("ethereum:$ethAddress@1e2?value=1")
    }

    @Test
    fun eip681RejectsUnsupportedChainId() {
        failReason("ethereum:$ethAddress@999999?value=1")
    }

    @Test
    fun eip681RejectsNonTransferFunction() {
        failReason("ethereum:$ethAddress@1/approve?address=$baseRecipient&uint256=100")
    }

    @Test
    fun eip681RejectsExtraPathSegments() {
        failReason("ethereum:$ethAddress@1/transfer/extra?address=$baseRecipient&uint256=100")
        failReason("ethereum:$ethAddress@1/transfer/extra/more?address=$baseRecipient&uint256=100")
    }

    @Test
    fun eip681TransferResolvesTokenAndAmount() {
        val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
        val request = ok(
            "ethereum:$usdc@1/transfer?address=$baseRecipient&uint256=25000000",
        )

        assertEquals("eth", request.chain)
        assertEquals(baseRecipient, request.address)
        assertEquals("25", request.amount)
        assertEquals(usdc, request.tokenContract)
        assertEquals(6, request.tokenDecimals)
    }

    @Test
    fun eip681TransferIsCaseInsensitiveOnContract() {
        val request = ok(
            "ethereum:0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48@1/transfer" +
                "?address=$baseRecipient&uint256=1000000",
        )

        assertEquals("1", request.amount)
        assertEquals(6, request.tokenDecimals)
    }

    @Test
    fun eip681TransferRejectsUnknownToken() {
        failReason(
            "ethereum:0x0000000000000000000000000000000000000001@1/transfer" +
                "?address=$baseRecipient&uint256=100",
        )
    }

    @Test
    fun eip681TransferNeedsAddressAndUint256() {
        val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
        failReason("ethereum:$usdc@1/transfer?address=$baseRecipient")
        failReason("ethereum:$usdc@1/transfer?uint256=100")
    }

    @Test
    fun eip681RejectsNonIntegerValue() {
        failReason("ethereum:$ethAddress@1?value=1.5")
        failReason("ethereum:$ethAddress@1?value=abc")
    }

    @Test
    fun eip681RejectsMissingTarget() {
        failReason("ethereum:@1?value=1")
    }

    // --- Solana Pay ----------------------------------------------------

    @Test
    fun solanaNativeAmountInSol() {
        val request = ok("solana:$solAddress?amount=1.5")

        assertEquals("sol", request.chain)
        assertEquals(solAddress, request.address)
        assertEquals("1.5", request.amount)
        assertNull(request.tokenContract)
    }

    @Test
    fun solanaSplKnownMintResolvesToken() {
        val request = ok("solana:$solAddress?amount=25&spl-token=$solAddress")

        assertEquals("sol", request.chain)
        assertEquals("25", request.amount)
        assertEquals(solAddress, request.tokenContract)
        assertEquals(6, request.tokenDecimals)
    }

    @Test
    fun solanaSplWithoutAmountIsAnyAmount() {
        val request = ok("solana:$solAddress?spl-token=$solAddress")

        assertNull(request.amount)
        assertEquals(solAddress, request.tokenContract)
    }

    @Test
    fun solanaSplAcceptsWellFormedUnknownMint() {
        // A real mint that is not in the curated list: accepted, with
        // no decimals (the send flow resolves them on-chain).
        val unknownMint = "So11111111111111111111111111111111111111112"
        val request = ok("solana:$solAddress?amount=1&spl-token=$unknownMint")

        assertEquals(unknownMint, request.tokenContract)
        assertNull(request.tokenDecimals)
    }

    @Test
    fun solanaSplRejectsMalformedMint() {
        failReason("solana:$solAddress?amount=1&spl-token=not-a-mint")
        failReason("solana:$solAddress?amount=1&spl-token=abc")
    }

    @Test
    fun solanaRejectsBadAmount() {
        failReason("solana:$solAddress?amount=0.0000000001")
    }

    @Test
    fun solanaKeepsLabelMessageAndMemo() {
        val request = ok(
            "solana:$solAddress?amount=1&label=Shop&message=Order%201&memo=ref-42",
        )

        assertEquals("Shop", request.label)
        assertEquals("Order 1", request.message)
        assertEquals("ref-42", request.memo)
    }

    // --- TON -----------------------------------------------------------

    @Test
    fun tonNativeAmountInNanotons() {
        val request = ok("ton://transfer/$tonAddress?amount=1000000000")

        assertEquals("ton", request.chain)
        assertEquals(tonAddress, request.address)
        assertEquals("1", request.amount)
        assertNull(request.tokenContract)
    }

    @Test
    fun tonWithoutAmountIsAnyAmount() {
        assertNull(ok("ton://transfer/$tonAddress").amount)
    }

    @Test
    fun tonJettonResolvesMasterAndAmount() {
        val master = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs"
        val request = ok(
            "ton://transfer/$tonAddress?jetton=$master&amount=25000000",
        )

        assertEquals("ton", request.chain)
        assertEquals("25", request.amount)
        assertEquals(master, request.tokenContract)
        assertEquals(6, request.tokenDecimals)
    }

    @Test
    fun tonJettonWithoutAmountIsAnyAmount() {
        val master = "EQCxE6mUtQJKFnGfaROTKOt1lZbDiiX1kCixRv7Nw2Id_sDs"
        val request = ok("ton://transfer/$tonAddress?jetton=$master")

        assertNull(request.amount)
        assertEquals(master, request.tokenContract)
    }

    @Test
    fun tonRejectsUnknownJettonMaster() {
        failReason(
            "ton://transfer/$tonAddress" +
                "?jetton=EQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAM9c&amount=100",
        )
    }

    @Test
    fun tonRejectsBadAmount() {
        failReason("ton://transfer/$tonAddress?amount=1.5")
    }

    // --- rejection -----------------------------------------------------

    @Test
    fun rejectsUnknownScheme() {
        val reason = failReason("tron:TR7NHqjeKQxGTCi8q8ZY4pL8otSzgjLj6t?amount=10")

        assertTrue(reason.contains("tron"))
    }

    @Test
    fun rejectsNonUriText() {
        failReason("just some text")
        failReason("")
        failReason("   ")
    }

    @Test
    fun rejectsMalformedPercentEscape() {
        failReason("bitcoin:$btcAddress?amount=0.5&label=%ZZ")
    }

    @Test
    fun bip21DoubleSlashAddressIsStripped() {
        val request = ok("bitcoin://$btcAddress?amount=0.5")

        assertEquals("btc", request.chain)
        assertEquals(btcAddress, request.address)
        assertEquals("0.5", request.amount)
    }

    @Test
    fun solanaDoubleSlashAddressIsStripped() {
        val request = ok("solana://$solAddress?amount=1.5")

        assertEquals("sol", request.chain)
        assertEquals(solAddress, request.address)
    }

    @Test
    fun solanaSplRejectsBadAmountForUnknownMint() {
        val unknownMint = "So11111111111111111111111111111111111111112"
        assertEquals(
            "Invalid SPL token amount.",
            failReason("solana:$solAddress?amount=abc&spl-token=$unknownMint")
        )
        assertEquals(
            "Invalid SPL token amount.",
            failReason("solana:$solAddress?amount=1.2.3&spl-token=$unknownMint")
        )
    }

    // --- base58 --------------------------------------------------------

    @Test
    fun base58DecodeRoundTripShape() {
        // WSOL mint: 32 decoded bytes. Short strings and bad
        // characters are not mints.
        assertEquals(
            32,
            decodeBase58ToBytes("So11111111111111111111111111111111111111112")?.size,
        )
        assertEquals(32, decodeBase58ToBytes(solAddress)?.size)
        assertNull(decodeBase58ToBytes("0OIl"))
        assertNull(decodeBase58ToBytes(""))
        assertTrue(isValidSolMintAddress(solAddress))
    }
}
