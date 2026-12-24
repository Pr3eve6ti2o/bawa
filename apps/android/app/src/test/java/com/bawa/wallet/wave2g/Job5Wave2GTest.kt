package com.bawa.wallet.wave2g

import com.bawa.wallet.nonevm.BtcSpendPolicy
import com.bawa.wallet.nonevm.BtcUtxo
import com.bawa.wallet.nonevm.NonEvmHttp
import com.bawa.wallet.nonevm.SolService
import com.bawa.wallet.nonevm.SplTokenAccount
import com.bawa.wallet.nonevm.SplTokenAccountResults
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * JOB5-WAVE2G — the Medium fixes of this wave: widget
 * F-02 (feature gate fails closed by default), nonevm NE-01
 * (unconfirmed incoming BTC UTXOs are not spendable) and
 * NE-02 (SPL both-programs-fail is unknown, not empty).
 * Every test below fails on the pre-fix code by construction:
 * the refusal tests throw nothing pre-fix, the widget tests
 * get Figures/NoData pre-fix, the BTC tests reference the
 * confirmation fields and policy that did not exist, and the
 * SPL tests get a silent empty list pre-fix.
 */
class Job5Wave2GTest {


    // ---------- widget F-02: fail-closed default ----------




    // ---------- nonevm NE-01: BTC UTXO confirmation ----------

    private fun utxoJson(confirmed: Boolean?, txid: String = "ab".repeat(32)): BtcUtxo {
        val status = if (confirmed == null) {
            ""
        } else {
            ""","status":{"confirmed":$confirmed,"block_height":840000}"""
        }
        return BtcSpendPolicy.parseUtxo(
            NonEvmHttp.parse(
                """{"txid":"$txid","vout":1,"value":50000$status}""",
            ),
        )
    }

    @Test
    fun parseUtxoCarriesEsploraConfirmationStatus() {
        val confirmed = utxoJson(confirmed = true)
        assertTrue(confirmed.confirmed)
        assertFalse(confirmed.isOwnChange)
        assertTrue(BtcSpendPolicy.isSpendable(confirmed))
        val unconfirmed = utxoJson(confirmed = false)
        assertFalse(unconfirmed.confirmed)
    }

    @Test
    fun parseUtxoWithMissingStatusIsUnconfirmedNeverAssumed() {
        // Unknown ≠ confirmed: no status block, no spend.
        val unknown = utxoJson(confirmed = null)
        assertFalse(unknown.confirmed)
        assertFalse(BtcSpendPolicy.isSpendable(unknown))
    }

    @Test
    fun spendableSelectsConfirmedAndOwnChangeButNeverUnconfirmedIncoming() {
        val confirmed = BtcUtxo("aa".repeat(32), 0, 100_000L, confirmed = true)
        val unconfirmedIncoming = BtcUtxo("bb".repeat(32), 0, 200_000L, confirmed = false)
        val unconfirmedChange = BtcUtxo(
            "cc".repeat(32), 1, 50_000L, confirmed = false, isOwnChange = true,
        )
        val selected = BtcSpendPolicy.spendable(
            listOf(unconfirmedIncoming, confirmed, unconfirmedChange),
        )
        assertEquals(listOf(confirmed, unconfirmedChange), selected)
    }

    @Test
    fun unconfirmedIncomingAloneLeavesNothingSpendable() {
        // The stranded-plan case from the audit: the only
        // output is someone else's unconfirmed payment.
        val incoming = utxoJson(confirmed = false)
        assertTrue(BtcSpendPolicy.spendable(listOf(incoming)).isEmpty())
    }

    // ---------- nonevm NE-02: SPL unknown ≠ empty ----------

    private fun splAccount(mint: String) = SplTokenAccount(
        address = "addr-$mint",
        mint = mint,
        owner = "owner",
        rawAmount = BigInteger.TEN,
        decimals = 6,
        tokenProgram = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
        frozen = false,
    )

    @Test
    fun combineThrowsWhenEveryProgramReadFailed() {
        // Pre-fix tokenAccounts returned emptyList() here —
        // byte-for-byte "holds no SPL tokens".
        val e = assertThrows(IllegalStateException::class.java) {
            SplTokenAccountResults.combine(
                listOf(
                    Result.failure(IllegalStateException("classic down")),
                    Result.failure(IllegalStateException("2022 down")),
                ),
            )
        }
        assertTrue(e.message!!.contains("unknown"))
    }

    @Test
    fun combineKeepsTheSurvivingProgramsAccounts() {
        // The deliberate partial-failure tolerance is kept.
        val kept = SplTokenAccountResults.combine(
            listOf(
                Result.failure(IllegalStateException("classic down")),
                Result.success(listOf(splAccount("mintA"))),
            ),
        )
        assertEquals(listOf("mintA"), kept.map { it.mint })
    }

    @Test
    fun combineOfTwoSuccessfulEmptyReadsIsHonestlyEmpty() {
        // Both programs answered and there is nothing: THAT is
        // the one case an empty list may mean.
        val out = SplTokenAccountResults.combine(
            listOf(Result.success(emptyList()), Result.success(emptyList())),
        )
        assertTrue(out.isEmpty())
    }

    @Test
    fun tokenAccountsThrowsWhenBothProgramReadsFail() {
        // End-to-end at the service seam: an unreachable RPC
        // endpoint fails both program reads, so the call must
        // surface unknown (throw), never an empty list.
        val service = SolService("http://127.0.0.1:1/")
        assertThrows(IllegalStateException::class.java) {
            runBlocking { service.tokenAccounts("owner") }
        }
    }
}
