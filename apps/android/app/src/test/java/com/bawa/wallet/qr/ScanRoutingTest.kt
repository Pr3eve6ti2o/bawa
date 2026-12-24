package com.bawa.wallet.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G15: every row of the GPT-03 §6 routing table, plus the
 * capture-discipline caps and rejections, against the pure
 * [ScanRouting] classifier.
 */
class ScanRoutingTest {

    private val evm = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val usdcEth = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val lookup = TokenLookup { chainId, contract ->
        if (chainId == 1L && contract.equals(usdcEth, ignoreCase = true)) 6 else null
    }

    // BIP-173 / well-known structural fixtures (validation here
    // is structural by design — see ScanRouting's header).
    private val btcBech32 = "bc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wlh"
    private val btcTestnet = "tb1qw508d6qejxtdg4y5r3zarvary0c5xw7kxpjzsx"
    private val btcLegacy = "1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa"

    // Real 32-byte Base58 public keys.
    private val solSystem = "11111111111111111111111111111111"
    private val solTokenProgram = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    private val usdcMint = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"

    // ---------- Pairing-code refusal row ----------

    @Test
    fun pairingCodeRefusesByName() {
        // No dapp connection exists in this wallet: a wc:
        // payload refuses explicitly (never falls through to
        // payment parsing), case-insensitively.
        for (uri in listOf(
            "wc:abc123@2?relay-protocol=irn&symKey=deadbeef",
            "WC:abc123@2?relay-protocol=irn&symKey=deadbeef",
            "  wc:abc123@2  ",
        )) {
            val route = ScanRouting.classify(uri)
            assertTrue(route is ScanRoute.Unsupported)
            assertEquals(
                "WalletConnect codes aren't supported in this wallet.",
                (route as ScanRoute.Unsupported).reason,
            )
        }
    }

    // ---------- EVM rows ----------

    @Test
    fun eip681NativeWithAmountLocksRecipientAndAmount() {
        val route = ScanRouting.classify("ethereum:$evm@8453?value=1000000000000000000")
        val request = (route as ScanRoute.Evm).request
        assertEquals(8453L, request.chainId)
        assertEquals(evm, request.recipient)
        assertTrue(request.chainSpecified)
        assertTrue(request.recipientLocked)
        assertTrue(request.amountLocked)
    }

    @Test
    fun eip681WithoutAmountLeavesAmountEditable() {
        val route = ScanRouting.classify("ethereum:$evm@1")
        val request = (route as ScanRoute.Evm).request
        assertTrue(request.recipientLocked)
        assertFalse(request.amountLocked)
        assertNull(request.amountBaseUnits)
    }

    @Test
    fun bareEvmAddressNamesNoChain() {
        val route = ScanRouting.classify(evm)
        val request = (route as ScanRoute.Evm).request
        assertFalse(request.chainSpecified)
        assertTrue(request.recipientLocked)
        assertFalse(request.amountLocked)
    }

    @Test
    fun eip681TokenTransferKeepsContractAsAsset() {
        val route = ScanRouting.classify(
            "ethereum:$usdcEth@1/transfer?address=$evm&uint256=25000000", lookup,
        )
        val request = (route as ScanRoute.Evm).request
        assertEquals(usdcEth, request.tokenContract)
        assertEquals(evm, request.recipient)
        assertTrue(request.amountLocked)
    }

    @Test
    fun eip681OtherFunctionIsUnsupported() {
        val route = ScanRouting.classify("ethereum:$evm@1/approve?address=$evm&uint256=1", lookup)
        assertTrue(route is ScanRoute.Unsupported)
    }

    @Test
    fun unknownSchemeIsUnsupported() {
        val route = ScanRouting.classify("litecoin:ltc1qxy2kgdygjrsqtzq2n0yrf2493p83kkfjhx0wl")
        assertTrue(route is ScanRoute.Unsupported)
    }

    // ---------- Bitcoin rows ----------

    @Test
    fun bip21WithoutAmount() {
        val route = ScanRouting.classify("bitcoin:$btcBech32")
        val bitcoin = route as ScanRoute.Bitcoin
        assertEquals(btcBech32, bitcoin.address)
        assertNull(bitcoin.amountSats)
        assertTrue(bitcoin.recipientLocked)
        assertFalse(bitcoin.amountLocked)
    }

    @Test
    fun bip21AmountIsExactSats() {
        val oneSat = ScanRouting.classify("bitcoin:$btcBech32?amount=0.00000001") as ScanRoute.Bitcoin
        assertEquals(1L, oneSat.amountSats)
        assertTrue(oneSat.amountLocked)
        val oneAndHalf = ScanRouting.classify("bitcoin:$btcLegacy?amount=1.5") as ScanRoute.Bitcoin
        assertEquals(150_000_000L, oneAndHalf.amountSats)
    }

    @Test
    fun bip21SubSatAmountRejected() {
        val route = ScanRouting.classify("bitcoin:$btcBech32?amount=0.000000001")
        assertTrue(route is ScanRoute.Unsupported)
    }

    @Test
    fun bip21UnknownRequiredParameterRejected() {
        val route = ScanRouting.classify("bitcoin:$btcBech32?req-something=1")
        val unsupported = route as ScanRoute.Unsupported
        assertTrue(unsupported.reason.contains("req-something"))
    }

    @Test
    fun bip21KnownOptionalParametersAccepted() {
        val route = ScanRouting.classify("bitcoin:$btcBech32?amount=0.1&label=Donation&message=Thanks")
        assertTrue(route is ScanRoute.Bitcoin)
    }

    @Test
    fun bip21InvalidAddressRejected() {
        assertTrue(ScanRouting.classify("bitcoin:not-an-address") is ScanRoute.Unsupported)
        assertTrue(ScanRouting.classify("bitcoin:bc1qxy2k mixedcase") is ScanRoute.Unsupported)
    }

    @Test
    fun bip21RepeatedAmountRejected() {
        assertTrue(
            ScanRouting.classify("bitcoin:$btcBech32?amount=0.1&amount=0.2") is ScanRoute.Unsupported,
        )
    }

    @Test
    fun bareBitcoinAddressesRoute() {
        assertTrue(ScanRouting.classify(btcBech32) is ScanRoute.Bitcoin)
        assertTrue(ScanRouting.classify(btcTestnet) is ScanRoute.Bitcoin)
        assertTrue(ScanRouting.classify(btcLegacy) is ScanRoute.Bitcoin)
    }

    @Test
    fun bitcoinChecksumFailuresAreRejected() {
        val badBech32 = btcBech32.dropLast(1) + "q"
        val badLegacy = btcLegacy.dropLast(1) + "b"
        assertFalse(ScanRouting.isValidBitcoinAddress(badBech32))
        assertFalse(ScanRouting.isValidBitcoinAddress(badLegacy))
        assertTrue(ScanRouting.classify("bitcoin:$badBech32") is ScanRoute.Unsupported)
        assertTrue(ScanRouting.classify("bitcoin:$badLegacy") is ScanRoute.Unsupported)
    }

    @Test
    fun solanaKeyWithBitcoinLikePrefixIsNotMisrouted() {
        // 24 leading zero bytes produce 24 leading '1's; the
        // remaining eight bytes complete a 32-byte Solana key.
        // The string has the old structural legacy-BTC shape
        // (35 chars, starts with '1'), but it is not a 25-byte
        // Base58Check payload and carries no Bitcoin checksum.
        val collision = "1111111111111111111111119EGJCxbxRGT"
        assertEquals(32, ScanRouting.base58Decode(collision)?.size)
        assertFalse(ScanRouting.isValidBitcoinAddress(collision))
        assertTrue(ScanRouting.classify(collision) is ScanRoute.SolanaPay)
    }

    // ---------- Solana Pay rows ----------

    @Test
    fun solanaPayPlainTransfer() {
        val route = ScanRouting.classify("solana:$solTokenProgram?amount=1.5")
        val pay = route as ScanRoute.SolanaPay
        assertEquals(solTokenProgram, pay.recipient)
        assertEquals("1.5", pay.amountText) // decimal text kept, never re-derived
        assertNull(pay.splToken)
        assertTrue(pay.recipientLocked)
        assertTrue(pay.amountLocked)
    }

    @Test
    fun solanaPayPreservesTokenReferencesAndMemo() {
        val route = ScanRouting.classify(
            "solana:$solTokenProgram?amount=25&spl-token=$usdcMint" +
                "&reference=$solSystem&reference=$usdcMint&memo=Order%20123",
        )
        // SPL Solana Pay refuses by name (DC-24): never a
        // silent native-SOL send.
        assertTrue(route is ScanRoute.Unsupported)
    }

    @Test
    fun solanaPayMoreThanFourReferencesRejected() {
        val refs = (1..5).joinToString("") { "&reference=$solSystem" }
        val route = ScanRouting.classify("solana:$solTokenProgram?amount=1$refs")
        assertTrue(route is ScanRoute.Unsupported)
    }

    @Test
    fun solanaPayTransactionRequestLinkNeverFollowed() {
        val route = ScanRouting.classify("solana:https%3A%2F%2Fexample.com%2Fapi%2Ftx")
        val unsupported = route as ScanRoute.Unsupported
        assertTrue(unsupported.reason.contains("never fetches"))
    }

    @Test
    fun solanaPayInvalidAmountRejected() {
        assertTrue(ScanRouting.classify("solana:$solTokenProgram?amount=-3") is ScanRoute.Unsupported)
        assertTrue(ScanRouting.classify("solana:$solTokenProgram?amount=lots") is ScanRoute.Unsupported)
    }

    @Test
    fun solanaPayRepeatedSingletonRejected() {
        assertTrue(
            ScanRouting.classify("solana:$solTokenProgram?amount=1&amount=2") is ScanRoute.Unsupported,
        )
    }

    @Test
    fun solanaPayInvalidRecipientRejected() {
        assertTrue(ScanRouting.classify("solana:not-a-key?amount=1") is ScanRoute.Unsupported)
    }

    @Test
    fun bareSolanaAddressRoutes() {
        val route = ScanRouting.classify(solTokenProgram)
        val pay = route as ScanRoute.SolanaPay
        assertEquals(solTokenProgram, pay.recipient)
        assertNull(pay.amountText)
        assertFalse(pay.amountLocked)
    }

    // ---------- Web link + malformed rows ----------

    @Test
    fun webLinksRouteToRefusal() {
        assertEquals(
            ScanRoute.WebLink("https://example.com/pay"),
            ScanRouting.classify("https://example.com/pay"),
        )
        assertTrue(ScanRouting.classify("http://example.com") is ScanRoute.WebLink)
    }

    @Test
    fun emptyAndGarbageAreUnsupported() {
        assertTrue(ScanRouting.classify("") is ScanRoute.Unsupported)
        assertTrue(ScanRouting.classify("hello world") is ScanRoute.Unsupported)
    }

    // ---------- Capture cap ----------

    @Test
    fun payloadOver4096BytesIsUnsupported() {
        val big = "ethereum:$evm@1?value=1&pad=" + "a".repeat(4200)
        assertTrue(big.toByteArray(Charsets.UTF_8).size > ScanRouting.MAX_PAYLOAD_BYTES)
        val route = ScanRouting.classify(big)
        assertTrue(route is ScanRoute.Unsupported)
        // Even a pairing-shaped payload is capped first.
        val bigPairing = "wc:" + "a".repeat(4200)
        assertTrue(ScanRouting.classify(bigPairing) is ScanRoute.Unsupported)
    }
}
