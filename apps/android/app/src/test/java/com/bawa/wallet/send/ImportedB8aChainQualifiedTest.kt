package com.bawa.wallet.send

import com.bawa.wallet.qr.ScanRoute
import com.bawa.wallet.qr.ScanRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IMPORTEDB8 (R10/WB #26): ERC-7828 chain-qualified addresses —
 * the parser, the chain-mismatch refusal, and the scan
 * routing of qualified payloads. The qualifier pins which
 * chain a send must be on; it never retargets one.
 */
class ImportedB8aChainQualifiedTest {

    @Test
    fun plainTargetsPassThrough() {
        val address = ChainQualifiedAddress.parse(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
        )
        assertTrue(address is ChainQualifiedAddress.Parsed.Plain)
        assertEquals(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045",
            (address as ChainQualifiedAddress.Parsed.Plain).target,
        )
        val name = ChainQualifiedAddress.parse("  vitalik.eth  ")
        assertEquals(
            "vitalik.eth",
            (name as ChainQualifiedAddress.Parsed.Plain).target,
        )
    }

    @Test
    fun qualifiedTargetsSplitTargetAndChain() {
        val byAddress = ChainQualifiedAddress.parse(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045@eip155:8453",
        )
        assertTrue(byAddress is ChainQualifiedAddress.Parsed.Qualified)
        byAddress as ChainQualifiedAddress.Parsed.Qualified
        assertEquals("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045", byAddress.target)
        assertEquals(8453L, byAddress.chainId)

        val byName = ChainQualifiedAddress.parse("vitalik.eth@eip155:1")
        assertTrue(byName is ChainQualifiedAddress.Parsed.Qualified)
        byName as ChainQualifiedAddress.Parsed.Qualified
        assertEquals("vitalik.eth", byName.target)
        assertEquals(1L, byName.chainId)
    }

    @Test
    fun malformedQualifiersRefuseByName() {
        fun invalid(input: String): String {
            val parsed = ChainQualifiedAddress.parse(input)
            assertTrue("$input should be Invalid, was $parsed",
                parsed is ChainQualifiedAddress.Parsed.Invalid)
            return (parsed as ChainQualifiedAddress.Parsed.Invalid).reason
        }
        assertTrue(invalid("").contains("recipient"))
        assertTrue(invalid("0xabc def@eip155:1").contains("space"))
        assertTrue(invalid("a@b@eip155:1").contains("more than one '@'"))
        assertTrue(invalid("@eip155:1").contains("empty"))
        assertTrue(invalid("vitalik.eth@").contains("empty"))
        assertTrue(invalid("vitalik.eth@8453").contains("eip155:<chain id>"))
        assertTrue(invalid("vitalik.eth@solana:1").contains("Only the eip155"))
        assertTrue(invalid("vitalik.eth@eip155:").contains("decimal"))
        assertTrue(invalid("vitalik.eth@eip155:0x1").contains("decimal"))
        assertTrue(invalid("vitalik.eth@eip155:0").contains("above zero"))
        assertTrue(
            invalid("vitalik.eth@eip155:99999999999999999999").contains("too large"),
        )
    }

    @Test
    fun chainMismatchRefusalNamesBothChains() {
        val reason = ChainQualifiedAddress.chainMismatchReason(8453, 1, "Ethereum")
        assertTrue(reason.contains("chain 8453"))
        assertTrue(reason.contains("Ethereum"))
        assertTrue(reason.contains("chain 1"))
        assertTrue(reason.contains("never moved"))
    }

    @Test
    fun scanRoutesQualifiedPayloads() {
        val byAddress = ScanRouting.classify(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045@eip155:8453",
        )
        assertTrue(byAddress is ScanRoute.Evm)
        val request = (byAddress as ScanRoute.Evm).request
        assertEquals(8453L, request.chainId)
        assertEquals("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045", request.recipient)
        assertTrue(request.chainSpecified)
        assertTrue(request.recipientLocked)

        val byName = ScanRouting.classify("vitalik.eth@eip155:1")
        assertTrue(byName is ScanRoute.Evm)
        assertEquals("vitalik.eth", (byName as ScanRoute.Evm).request.recipient)
        assertEquals(1L, byName.request.chainId)

        // EIP-681 keeps its own @<chainId>: the ethereum:
        // namespace is never intercepted as a 7828 payload.
        val eip681 = ScanRouting.classify(
            "ethereum:0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045@8453?value=1000",
        )
        assertTrue(eip681 is ScanRoute.Evm)
        assertEquals(8453L, (eip681 as ScanRoute.Evm).request.chainId)
    }

    @Test
    fun scanRefusesUnknownChainsAndSolanaNamesByName() {
        val unknownChain = ScanRouting.classify(
            "0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045@eip155:999999",
        )
        assertTrue(unknownChain is ScanRoute.Unsupported)
        assertTrue(
            (unknownChain as ScanRoute.Unsupported).reason
                .contains("not a network this wallet supports"),
        )

        val solanaQualified = ScanRouting.classify("bonfida.sns@eip155:1")
        assertTrue(solanaQualified is ScanRoute.Unsupported)
        assertTrue(
            (solanaQualified as ScanRoute.Unsupported).reason.contains("Solana name"),
        )

        val solanaBare = ScanRouting.classify("bonfida.sns")
        assertTrue(solanaBare is ScanRoute.Unsupported)
        assertTrue(
            (solanaBare as ScanRoute.Unsupported).reason.contains("Solana name"),
        )

        val garbageTarget = ScanRouting.classify("not-an-address@eip155:1")
        assertTrue(garbageTarget is ScanRoute.Unsupported)
        assertTrue(
            (garbageTarget as ScanRoute.Unsupported).reason
                .contains("not a valid EVM address or name"),
        )
    }
}
