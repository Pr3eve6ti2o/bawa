package com.bawa.wallet

import com.bawa.wallet.engine.SeedMaterial

import com.bawa.wallet.chains.RpcOverrides
import com.bawa.wallet.nonevm.CosmosParses
import com.bawa.wallet.nonevm.NonEvmHttp
import com.bawa.wallet.send.WalletCoreSigner
import com.bawa.wallet.vault.WalletSecrets
import java.math.BigDecimal
import java.math.BigInteger
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IMPORTEDB8b: R11 Cosmos staking parses (live-probe fixtures,
 * 10 Dec 2026), WB #14 per-app account labels, A5 RPC
 * override URL validation, A6 secret-safe toString pins.
 */
class ImportedB8bHardeningTest {

    // ---------- R11: Cosmos delegation / rewards parses ----------

    @Test
    fun delegationsParseTheLiveShape() {
        // The live fixture delegator's response shape
        // (cosmos1qphf0ferqcch0jca9hlqfm3x0eds3dpkac4g9j).
        val root = NonEvmHttp.parse(
            """{"delegation_responses":[{"delegation":{
                "delegator_address":"cosmos1qphf0ferqcch0jca9hlqfm3x0eds3dpkac4g9j",
                "validator_address":"cosmosvaloper1qphf0ferqcch0jca9hlqfm3x0eds3dpkcvpafp",
                "shares":"1000000.000000000000000000"},
                "balance":{"denom":"uatom","amount":"999908"}}],
                "pagination":{"next_key":null,"total":"1"}}""",
        ).jsonObject
        val delegations = CosmosParses.parseDelegations(root, "uatom")
        assertEquals(1, delegations.size)
        assertEquals(
            "cosmosvaloper1qphf0ferqcch0jca9hlqfm3x0eds3dpkcvpafp",
            delegations[0].validatorAddress,
        )
        assertEquals(BigInteger("999908"), delegations[0].rawAmount)
    }

    @Test
    fun delegationsEmptyIsAttestedAndTruncationThrows() {
        val empty = NonEvmHttp.parse(
            """{"delegation_responses":[],"pagination":{"next_key":null,"total":"0"}}""",
        ).jsonObject
        assertTrue(CosmosParses.parseDelegations(empty, "uatom").isEmpty())

        val truncated = NonEvmHttp.parse(
            """{"delegation_responses":[],"pagination":{"next_key":"abc","total":"5"}}""",
        ).jsonObject
        assertThrows(IllegalStateException::class.java) {
            CosmosParses.parseDelegations(truncated, "uatom")
        }

        val missing = NonEvmHttp.parse("""{"pagination":{}}""").jsonObject
        assertThrows(IllegalStateException::class.java) {
            CosmosParses.parseDelegations(missing, "uatom")
        }
    }

    @Test
    fun delegationsExcludeForeignDenoms() {
        val root = NonEvmHttp.parse(
            """{"delegation_responses":[
                {"delegation":{"validator_address":"cosmosvaloper1aaa"},
                 "balance":{"denom":"uatom","amount":"100"}},
                {"delegation":{"validator_address":"cosmosvaloper1bbb"},
                 "balance":{"denom":"uother","amount":"200"}}],
                "pagination":{"next_key":null,"total":"2"}}""",
        ).jsonObject
        val delegations = CosmosParses.parseDelegations(root, "uatom")
        assertEquals(1, delegations.size)
        assertEquals(BigInteger("100"), delegations[0].rawAmount)
    }

    @Test
    fun rewardsTotalParsesTheLiveShape() {
        val root = NonEvmHttp.parse(
            """{"rewards":[{"validator_address":"cosmosvaloper1qphf0ferqcch0jca9hlqfm3x0eds3dpkcvpafp",
                "reward":[{"denom":"uatom","amount":"215.316965328581351283"}]}],
                "total":[{"denom":"uatom","amount":"215.316965328581351283"}]}""",
        ).jsonObject
        assertEquals(
            BigDecimal("215.316965328581351283"),
            CosmosParses.parseRewardsTotal(root, "uatom"),
        )
        val empty = NonEvmHttp.parse("""{"rewards":[],"total":[]}""").jsonObject
        assertEquals(BigDecimal.ZERO, CosmosParses.parseRewardsTotal(empty, "uatom"))
        val missing = NonEvmHttp.parse("""{"rewards":[]}""").jsonObject
        assertThrows(IllegalStateException::class.java) {
            CosmosParses.parseRewardsTotal(missing, "uatom")
        }
    }

    // ---------- A5: RPC override URL validation ----------

    @Test
    fun rpcOverrideUrlValidation() {
        assertNull(RpcOverrides.validate("https://rpc.example.com", false))
        assertNull(RpcOverrides.validate("https://rpc.example.com:8545/path", false))
        assertTrue(RpcOverrides.validate("", false) != null)
        assertTrue(RpcOverrides.validate("http://rpc.example.com", false) != null)
        assertTrue(RpcOverrides.validate("https://", false) != null)
        assertTrue(RpcOverrides.validate("https://exa mple.com", false) != null)
        // Loopback http only where cleartext-local is allowed,
        // and only for exact loopback hosts (AUD-037).
        assertNull(RpcOverrides.validate("http://127.0.0.1:8545", true))
        assertTrue(RpcOverrides.validate("http://127.0.0.1:8545", false) != null)
        assertTrue(RpcOverrides.validate("http://127.0.0.1.evil.com", true) != null)
    }

    // ---------- A6: secret-safe toString ----------

    @Test
    fun walletSecretsToStringRedacts() {
        val secrets = WalletSecrets(
            mnemonic = "abandon abandon abandon art",
            apiKeys = mapOf("legacy_api_key" to "super-secret-key-value"),
        )
        val text = secrets.toString()
        assertFalse(text.contains("abandon"))
        assertFalse(text.contains("super-secret-key-value"))
        assertTrue(text.contains("<redacted>"))
        // The key NAMES may show (Settings lists them); values never.
        assertTrue(text.contains("legacy_api_key"))
    }

    @Test
    fun signerToStringRedacts() {
        val signer = WalletCoreSigner(SeedMaterial("abandon abandon abandon art"), accountIndex = 3)
        val text = signer.toString()
        assertFalse(text.contains("abandon"))
        assertTrue(text.contains("accountIndex=3"))
    }
}
