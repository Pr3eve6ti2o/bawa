package com.bawa.wallet.positions

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G29 live read: the production positions reader against real
 * Ethereum mainnet state for public, well-known addresses
 * (reads are address-public). Proves the deployments, the
 * selectors and the decoders end-to-end: every protocol's
 * outcome must be a completed read (Ok or Empty) — a Failed
 * here means a deployment, selector or decode is wrong, not
 * that the account has no position. A transport failure
 * (public RPC down) can also surface as Failed; re-run before
 * concluding, per the house live-test discipline.
 */
class PositionsLiveTest {

    @Test
    fun readsPublicHolderOnEthereum() {
        runBlocking {
        val snapshot = PositionsService().load(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045", // vitalik.eth
            trackedContracts = emptyList(),
        )
        println(
            "live positions @ block ${snapshot.blockNumber}: " +
                "aave=${snapshot.aave} lido=${snapshot.lido} uniswap=${snapshot.uniswap}",
        )
        assertTrue("block number must be read", snapshot.blockNumber > 0)
        assertTrue("aave read must complete", snapshot.aave !is ProtocolOutcome.Failed)
        assertTrue("lido read must complete", snapshot.lido !is ProtocolOutcome.Failed)
        assertTrue("uniswap read must complete", snapshot.uniswap !is ProtocolOutcome.Failed)
        (snapshot.uniswap as? ProtocolOutcome.Ok)?.value?.positions?.forEach { position ->
            assertTrue(position.tokenId.signum() > 0)
        }
        }
    }

    @Test
    fun readsEmptyAccountOnEthereum() {
        runBlocking {
        // The public standard-test-mnemonic account (never funded
        // on mainnet): every protocol must answer, position or not.
        val snapshot = PositionsService().load(
            "0xF278cF59F82eDcf871d630F28EcC8056f25C1cdb",
            trackedContracts = emptyList(),
        )
        assertTrue(snapshot.blockNumber > 0)
        assertTrue(snapshot.aave !is ProtocolOutcome.Failed)
        assertTrue(snapshot.lido !is ProtocolOutcome.Failed)
        assertTrue(snapshot.uniswap !is ProtocolOutcome.Failed)
        }
    }
}
