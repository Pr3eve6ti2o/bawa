package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.ui.screens.SimulationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * IMPORTEDB6 (A3): the Send review's local simulation-depth
 * decoder. Vectors cover every decoded call (native /
 * transfer / transferFrom / approve finite + unlimited),
 * the registry-aware formatting and its raw-units fallback,
 * the exactness rule (truncated calldata and unknown
 * selectors render nothing), the native value riding on a
 * token call. The wording discipline is the review's own.
 */
class SimulationChangesTest {

    private val chain = Chain.ETHEREUM
    private val account = "0x1234567890AbcdEF1234567890aBcdef12345678"
    private val usdc = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
    private val unknownToken = "0x2222222222222222222222222222222222222222"
    private val recipient = "0x9999999999999999999999999999999999999999"
    private val spender = "0x5555555555555555555555555555555555555555"
    private val thirdParty = "0x7777777777777777777777777777777777777777"
    private val gasLimit = BigInteger("100000")
    private val maxUint256 = BigInteger.ONE.shiftLeft(256) - BigInteger.ONE

    private fun addressWord(address: String): String =
        "0".repeat(24) + address.removePrefix("0x").lowercase()

    private fun uintWord(amount: BigInteger): String =
        amount.toString(16).padStart(64, '0')

    private fun transferData(to: String, amount: BigInteger): ByteArray =
        Hex.hexToBytes("a9059cbb" + addressWord(to) + uintWord(amount))

    private fun transferFromData(from: String, to: String, amount: BigInteger): ByteArray =
        Hex.hexToBytes("23b872dd" + addressWord(from) + addressWord(to) + uintWord(amount))

    private fun approveData(spender: String, amount: BigInteger): ByteArray =
        Hex.hexToBytes("095ea7b3" + addressWord(spender) + uintWord(amount))

    private fun changes(
        to: String = usdc,
        value: BigInteger = BigInteger.ZERO,
        data: ByteArray = ByteArray(0),
    ) = SimulationChanges.changes(chain, account, to, value, data)

    // ---- Native calls ----

    @Test
    fun nativeTransferLines() {
        assertEquals(
            listOf(
                "-0.25 ETH from your account",
                "+0.25 ETH to 0x99999999…99999999",
            ),
            changes(
                to = recipient,
                value = BigInteger("250000000000000000"),
            ),
        )
    }

    @Test
    fun zeroValueEmptyCallExpectsNoBalanceChanges() {
        assertEquals(
            listOf("No balance changes expected."),
            changes(to = recipient),
        )
    }

    // ---- ERC-20 transfer / transferFrom ----

    @Test
    fun erc20TransferLines() {
        assertEquals(
            listOf(
                "-1.5 USDC from your account",
                "+1.5 USDC to 0x99999999…99999999",
            ),
            changes(data = transferData(recipient, BigInteger("1500000"))),
        )
    }

    @Test
    fun transferFromThirdPartyNamesBothSides() {
        assertEquals(
            listOf(
                "-1.5 USDC from 0x77777777…77777777",
                "+1.5 USDC to 0x99999999…99999999",
            ),
            changes(data = transferFromData(thirdParty, recipient, BigInteger("1500000"))),
        )
    }

    @Test
    fun transferFromFromOwnAccount() {
        assertEquals(
            listOf(
                "-1.5 USDC from your account",
                "+1.5 USDC to 0x99999999…99999999",
            ),
            changes(data = transferFromData(account, recipient, BigInteger("1500000"))),
        )
    }

    @Test
    fun transferFromToOwnAccount() {
        assertEquals(
            listOf(
                "-1.5 USDC from 0x77777777…77777777",
                "+1.5 USDC to your account",
            ),
            changes(data = transferFromData(thirdParty, account, BigInteger("1500000"))),
        )
    }

    // ---- ERC-20 approve ----

    @Test
    fun approveFiniteAllowanceLine() {
        assertEquals(
            listOf(
                "No balance changes — this grants 0x55555555…55555555 an allowance of 2 USDC",
            ),
            changes(data = approveData(spender, BigInteger("2000000"))),
        )
    }

    @Test
    fun approveUnlimitedLine() {
        assertEquals(
            listOf(
                "No balance changes — this grants 0x55555555…55555555 an unlimited allowance of USDC",
            ),
            changes(data = approveData(spender, maxUint256)),
        )
    }

    @Test
    fun approveUnlimitedUnregisteredTokenNamesNoSymbol() {
        assertEquals(
            listOf(
                "No balance changes — this grants 0x55555555…55555555 an unlimited allowance of the token",
            ),
            changes(to = unknownToken, data = approveData(spender, maxUint256)),
        )
    }

    // ---- Registry fallback ----

    @Test
    fun unregisteredTokenFallsBackToRawUnits() {
        assertEquals(
            listOf(
                "-1500000 (smallest units of the token at 0x22222222…) from your account",
                "+1500000 (smallest units of the token at 0x22222222…) to 0x99999999…99999999",
            ),
            changes(to = unknownToken, data = transferData(recipient, BigInteger("1500000"))),
        )
    }

    // ---- Exactness: partial decodes render nothing ----

    @Test
    fun truncatedApproveRendersNothing() {
        // Selector + spender word only; the amount word is missing.
        val partial = Hex.hexToBytes("095ea7b3" + addressWord(spender))
        assertTrue(changes(data = partial).isEmpty())
    }

    @Test
    fun truncatedTransferRendersNothing() {
        val partial = Hex.hexToBytes("a9059cbb" + addressWord(recipient))
        assertTrue(changes(data = partial).isEmpty())
    }

    @Test
    fun truncatedTransferFromRendersNothing() {
        val partial = Hex.hexToBytes(
            "23b872dd" + addressWord(thirdParty) + addressWord(recipient),
        )
        assertTrue(changes(data = partial).isEmpty())
    }

    @Test
    fun unknownSelectorRendersNothing() {
        val data = Hex.hexToBytes(
            "deadbeef" + addressWord(recipient) + uintWord(BigInteger("1500000")),
        )
        assertTrue(changes(data = data).isEmpty())
    }

    @Test
    fun shortDataTreatedAsNativeCall() {
        // Fewer than 4 bytes is no call at all — the native
        // value lines still apply for a short data blob.
        assertEquals(
            listOf(
                "-0.1 ETH from your account",
                "+0.1 ETH to 0x99999999…99999999",
            ),
            changes(
                to = recipient,
                value = BigInteger("100000000000000000"),
                data = byteArrayOf(0xa9.toByte(), 0x05),
            ),
        )
    }

    // ---- Native value riding on a token call ----

    @Test
    fun nativeValueRidingOnTokenTransferAddsLine() {
        assertEquals(
            listOf(
                "-1.5 USDC from your account",
                "+1.5 USDC to 0x99999999…99999999",
                "-0.1 ETH from your account",
            ),
            changes(
                value = BigInteger("100000000000000000"),
                data = transferData(recipient, BigInteger("1500000")),
            ),
        )
    }

    @Test
    fun trailingBytesAfterValidArgsStillDecode() {
        // The trailing-bytes tolerance: words are read at fixed
        // offsets and extra bytes after the last argument are
        // ignored. Pinned here so a future strictness change
        // is a deliberate decision, not drift.
        val data = transferData(recipient, BigInteger("1500000")) + byteArrayOf(0xde.toByte(), 0xad.toByte(), 0xbe.toByte(), 0xef.toByte())
        assertEquals(
            listOf(
                "-1.5 USDC from your account",
                "+1.5 USDC to 0x99999999…99999999",
            ),
            changes(data = data),
        )
    }

    // ---- Formatting ----

    @Test
    fun formatAmountVectors() {
        assertEquals("1.5 USDC", SimulationChanges.formatAmount(BigInteger("1500000"), 6, "USDC"))
        assertEquals("250 USDC", SimulationChanges.formatAmount(BigInteger("250000000"), 6, "USDC"))
        assertEquals("0.25 ETH", SimulationChanges.formatAmount(BigInteger("250000000000000000"), 18, "ETH"))
        assertEquals("0 ETH", SimulationChanges.formatAmount(BigInteger.ZERO, 18, "ETH"))
        assertEquals("1 USDC", SimulationChanges.formatAmount(BigInteger("1000000"), 6, "USDC"))
        assertEquals("1.234567 USDC", SimulationChanges.formatAmount(BigInteger("1234567"), 6, "USDC"))
        assertEquals("12.345678 USDC", SimulationChanges.formatAmount(BigInteger("12345678"), 6, "USDC"))
        // B5: sub-6-decimal dust never renders as zero.
        assertEquals("<0.000001 ETH", SimulationChanges.formatAmount(BigInteger.ONE, 18, "ETH"))
        assertEquals("0.0015 ETH", SimulationChanges.formatAmount(BigInteger("1500000000000000"), 18, "ETH"))
    }

    // ---- Review wiring: the state carries the lines ----

    @Test
    fun availableStateDefaultsToNoChanges() {
        assertTrue(SimulationState.Available(gasLimit).changes.isEmpty())
        assertEquals(
            SimulationState.Available(gasLimit),
            SimulationState.Available(gasLimit, emptyList()),
        )
        val withLines = SimulationState.Available(
            gasLimit,
            changes = listOf("-1.5 USDC from your account"),
        )
        assertEquals(listOf("-1.5 USDC from your account"), withLines.changes)
    }
}
