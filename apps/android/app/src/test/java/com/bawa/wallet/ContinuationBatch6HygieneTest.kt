package com.bawa.wallet

import com.bawa.wallet.nonevm.CosmosStakeAction
import com.bawa.wallet.ui.screens.cosmosStakeRequestOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigInteger

/**
 * Continuation batch 6 hygiene (SA-06 remainder): the last
 * force-unwraps in Swap / Positions / Portfolio / Settings
 * (34 at 0.10.11/code33) are gone. The Positions money
 * path builds its request through a pure null-safe helper
 * pinned here; the four screens stay at zero code `!!`
 * by source pin, so a refactor cannot quietly re-add one
 * behind a check the compiler cannot smart-cast.
 */
class ContinuationBatch6HygieneTest {

    private val selected = "cosmosvaloper1selected"
    private val source = "cosmosvaloper1source"
    private val amount = BigInteger("12345")

    @Test
    fun cosmosRequestRefusesMissingInputsInsteadOfCrashing() {
        // Delegate: no validator picked, or no amount.
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.DELEGATE, null, null, amount, null,
            ),
        )
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.DELEGATE, selected, null, null, null,
            ),
        )
        // Undelegate: no source validator, or no amount.
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.UNDELEGATE, null, null, amount, null,
            ),
        )
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.UNDELEGATE, null, source, null, null,
            ),
        )
        // Redelegate: each of the three inputs is required.
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.REDELEGATE, selected, null, amount, null,
            ),
        )
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.REDELEGATE, null, source, amount, null,
            ),
        )
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.REDELEGATE, selected, source, null, null,
            ),
        )
        // Claim: not loaded yet, or loaded empty.
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.CLAIM_REWARDS, null, null, null, null,
            ),
        )
        assertNull(
            cosmosStakeRequestOrNull(
                CosmosStakeAction.CLAIM_REWARDS,
                null, null, null, emptyList(),
            ),
        )
    }

    @Test
    fun cosmosRequestCarriesValidInputsUnchanged() {
        val delegate = cosmosStakeRequestOrNull(
            CosmosStakeAction.DELEGATE, selected, null, amount, null,
        )
        assertEquals(CosmosStakeAction.DELEGATE, delegate?.action)
        assertEquals(selected, delegate?.validatorAddress)
        assertEquals(amount, delegate?.amountBaseUnits)

        val undelegate = cosmosStakeRequestOrNull(
            CosmosStakeAction.UNDELEGATE, null, source, amount, null,
        )
        assertEquals(CosmosStakeAction.UNDELEGATE, undelegate?.action)
        assertEquals(source, undelegate?.validatorAddress)
        assertEquals(amount, undelegate?.amountBaseUnits)

        val redelegate = cosmosStakeRequestOrNull(
            CosmosStakeAction.REDELEGATE, selected, source, amount, null,
        )
        assertEquals(CosmosStakeAction.REDELEGATE, redelegate?.action)
        assertEquals(source, redelegate?.validatorAddress)
        assertEquals(selected, redelegate?.destinationValidatorAddress)
        assertEquals(amount, redelegate?.amountBaseUnits)

        val claim = cosmosStakeRequestOrNull(
            CosmosStakeAction.CLAIM_REWARDS,
            null, null, null, listOf(source, selected),
        )
        assertEquals(CosmosStakeAction.CLAIM_REWARDS, claim?.action)
        assertEquals(
            listOf(source, selected), claim?.claimValidatorAddresses,
        )
    }

    @Test
    fun fourScreensCarryNoForceUnwrap() {
        for (name in listOf(
            "Swap.kt", "Positions.kt", "Portfolio.kt", "Settings.kt",
        )) {
            val file = listOf(
                File(
                    "app/src/main/java/com/bawa/wallet/" +
                        "ui/screens/$name",
                ),
                File(
                    "src/main/java/com/bawa/wallet/" +
                        "ui/screens/$name",
                ),
            ).first { it.isFile }
            // Strip string literals and line comments so only
            // code `!!` counts (the SA-06 audit definition).
            val code = file.readLines().joinToString("\n") { line ->
                line.replace(Regex("\"\"\"[\\s\\S]*?\"\"\""), "\"\"")
                    .replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"")
                    .substringBefore("//")
            }
            assertTrue(
                "$name must stay at zero force-unwraps (SA-06)",
                !code.contains("!!"),
            )
        }
    }
}
