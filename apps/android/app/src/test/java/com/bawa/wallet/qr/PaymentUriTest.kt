package com.bawa.wallet.qr

import com.google.zxing.BinaryBitmap
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.RGBLuminanceSource
import com.bawa.wallet.chains.Chain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class PaymentUriTest {

    private val checksummed = "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb"
    private val usdcEth = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val lookup = TokenLookup { chainId, contract ->
        if (chainId == 1L && contract.equals(usdcEth, ignoreCase = true)) 6 else null
    }

    private fun ok(result: ParseResult): PaymentRequest =
        (result as? ParseResult.Ok)?.request ?: error("expected Ok, was $result")

    @Test
    fun bareAddressParses() {
        val req = ok(PaymentUri.parse(checksummed))
        assertEquals(checksummed, req.recipient)
        assertEquals(1L, req.chainId)
    }

    @Test
    fun eip681NativeWithValueAndChain() {
        val req = ok(PaymentUri.parse("ethereum:$checksummed@8453?value=1000000000000000000"))
        assertEquals(8453L, req.chainId)
        assertEquals(BigInteger("1000000000000000000"), req.amountBaseUnits)
    }

    @Test
    fun eip681ScientificValue() {
        val req = ok(PaymentUri.parse("ethereum:$checksummed?value=1e18"))
        assertEquals(BigInteger("1000000000000000000"), req.amountBaseUnits)
    }

    @Test
    fun eip681TokenTransfer() {
        val req = ok(
            PaymentUri.parse(
                "ethereum:$usdcEth@1/transfer?address=$checksummed&uint256=25000000",
                lookup,
            ),
        )
        assertEquals(checksummed, req.recipient)
        assertEquals(usdcEth, req.tokenContract)
        assertEquals(6, req.tokenDecimals)
        assertEquals(BigInteger("25000000"), req.amountBaseUnits)
    }

    @Test
    fun unknownTokenFailsClosed() {
        val result = PaymentUri.parse(
            "ethereum:$usdcEth@1/transfer?address=$checksummed&uint256=1",
            TokenLookup { _, _ -> null },
        )
        assertTrue(result is ParseResult.Fail)
    }

    @Test
    fun unsupportedChainFails() {
        assertTrue(PaymentUri.parse("ethereum:$checksummed@999999") is ParseResult.Fail)
    }

    @Test
    fun hexChainIdRejected() {
        assertTrue(PaymentUri.parse("ethereum:$checksummed@0x89") is ParseResult.Fail)
    }

    @Test
    fun corruptedChecksumRejected() {
        // One letter's case flipped from the valid EIP-55 checksum.
        val corrupted = "0xf278cF59F82eDcf871d630F28EcC8056f25C1cdb"
        assertTrue(PaymentUri.parse(corrupted) is ParseResult.Fail)
        assertTrue(PaymentUri.parse("ethereum:$corrupted@1") is ParseResult.Fail)
    }

    @Test
    fun malformedAddressesRejected() {
        assertTrue(PaymentUri.parse("0x123") is ParseResult.Fail)
        assertTrue(PaymentUri.parse("ethereum:notanaddress@1") is ParseResult.Fail)
        assertTrue(PaymentUri.parse("bitcoin:1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa") is ParseResult.Fail)
    }

    @Test
    fun receivePayloadRoundTrips() {
        val payload = PaymentUri.buildReceivePayload(checksummed, Chain.BASE, BigInteger("500000000000000000"))
        val req = ok(PaymentUri.parse(payload))
        assertEquals(8453L, req.chainId)
        assertEquals(checksummed, req.recipient)
        assertEquals(BigInteger("500000000000000000"), req.amountBaseUnits)
    }

    // ---------- S3: EIP-681 payment-request building ----------

    @Test
    fun receivePayloadNativeWithoutAmountIsBareAddressUri() {
        assertEquals(
            "ethereum:$checksummed@1",
            PaymentUri.buildReceivePayload(checksummed, Chain.ETHEREUM),
        )
    }

    @Test
    fun receivePayloadNativeWithAmount() {
        assertEquals(
            "ethereum:$checksummed@1?value=1500000000000000000",
            PaymentUri.buildReceivePayload(checksummed, Chain.ETHEREUM, BigInteger("1500000000000000000")),
        )
    }

    @Test
    fun receivePayloadTokenTransfer() {
        val payload = PaymentUri.buildTokenReceivePayload(
            checksummed,
            Chain.ETHEREUM,
            usdcEth,
            BigInteger("25000000"),
        )
        assertEquals(
            "ethereum:$usdcEth@1/transfer?address=$checksummed&uint256=25000000",
            payload,
        )
        // The builder's output is exactly what the parser accepts.
        val req = ok(PaymentUri.parse(payload, lookup))
        assertEquals(usdcEth, req.tokenContract)
        assertEquals(checksummed, req.recipient)
        assertEquals(6, req.tokenDecimals)
        assertEquals(BigInteger("25000000"), req.amountBaseUnits)
    }

    @Test
    fun parseAmountToBaseUnits() {
        assertEquals(BigInteger("1500000000000000000"), PaymentUri.parseAmountToBaseUnits("1.5", 18))
        assertEquals(BigInteger("25000000"), PaymentUri.parseAmountToBaseUnits("25", 6))
        assertEquals(BigInteger.ONE, PaymentUri.parseAmountToBaseUnits("0.000001", 6))
        // Trailing zeros are exact, not dust.
        assertEquals(BigInteger("1500000"), PaymentUri.parseAmountToBaseUnits("1.5000000", 6))
        assertEquals(BigInteger.ZERO, PaymentUri.parseAmountToBaseUnits("0", 6))
        assertEquals(BigInteger("2500000"), PaymentUri.parseAmountToBaseUnits(" 2.5 ", 6))
    }

    @Test
    fun parseAmountRejectsDustAndBadInput() {
        // One fractional digit more than the asset supports.
        assertEquals(null, PaymentUri.parseAmountToBaseUnits("0.0000001", 6))
        assertEquals(null, PaymentUri.parseAmountToBaseUnits("1.5", 0))
        assertEquals(null, PaymentUri.parseAmountToBaseUnits("", 18))
        assertEquals(null, PaymentUri.parseAmountToBaseUnits("abc", 18))
        assertEquals(null, PaymentUri.parseAmountToBaseUnits("-1", 18))
        assertEquals(null, PaymentUri.parseAmountToBaseUnits("1.2.3", 18))
    }

    @Test
    fun buildRequestPayloadSelector() {
        // Blank amount → today's bare address payload.
        assertEquals(
            "ethereum:$checksummed@1",
            PaymentUri.buildRequestPayload(checksummed, Chain.ETHEREUM, null, "", 18),
        )
        // Unparseable amount → the bare payload, never a bad encoding.
        assertEquals(
            "ethereum:$checksummed@1",
            PaymentUri.buildRequestPayload(checksummed, Chain.ETHEREUM, null, "0.0000000000000000001", 18),
        )
        // Native + amount.
        assertEquals(
            "ethereum:$checksummed@8453?value=500000000000000000",
            PaymentUri.buildRequestPayload(checksummed, Chain.BASE, null, "0.5", 18),
        )
        // Token + amount, and token + blank amount.
        assertEquals(
            "ethereum:$usdcEth@1/transfer?address=$checksummed&uint256=25000000",
            PaymentUri.buildRequestPayload(checksummed, Chain.ETHEREUM, usdcEth, "25", 6),
        )
        assertEquals(
            "ethereum:$checksummed@1",
            PaymentUri.buildRequestPayload(checksummed, Chain.ETHEREUM, usdcEth, "", 6),
        )
    }

    @Test
    fun qrEncodeDecodeRoundTrip() {
        val payload = PaymentUri.buildReceivePayload(checksummed, Chain.ETHEREUM)
        val modules = QrCode.encode(payload, 512)
        val width = modules[0].size
        val height = modules.size
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (modules[y][x]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
        val decoded = QRCodeReader().decode(bitmap)
        assertEquals(payload, decoded.text)
    }

    @Test
    fun chainLessEthereumUriNamesNoChain() {
        // AUD-068: an ethereum: URI without @chain defaults
        // to mainnet for the DRAFT's chain, but it must not
        // claim the chain was specified — the send flow asks
        // when it wasn't, exactly as for a bare address.
        val request = ok(PaymentUri.parse("ethereum:$checksummed?value=1000"))
        assertEquals(1L, request.chainId)
        assertFalse(request.chainSpecified)
        val transfer = ok(
            PaymentUri.parse(
                "ethereum:$usdcEth/transfer?address=$checksummed&uint256=5",
                lookup,
            ),
        )
        assertFalse(transfer.chainSpecified)
        val named = ok(PaymentUri.parse("ethereum:$checksummed@8453?value=1000"))
        assertTrue(named.chainSpecified)
    }
}
