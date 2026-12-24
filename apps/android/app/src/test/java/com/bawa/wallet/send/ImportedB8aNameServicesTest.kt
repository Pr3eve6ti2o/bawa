package com.bawa.wallet.send

import com.bawa.wallet.chains.Chain
import com.bawa.wallet.chains.Hex
import com.bawa.wallet.nonevm.Base58
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IMPORTEDB8 (R10): SNS + SPACE ID name services. Every vector
 * here was verified live against @bonfida/spl-name-service
 * 4.0.1 and the chain registries on 10 Dec 2026 (probe
 * record in branches/IMPORTEDB8-reach-hardening.md) — the PDA
 * derivations, record layouts and precedence are pinned so
 * a refactor cannot silently change which account a name
 * resolves through.
 */
class ImportedB8aNameServicesTest {

    private fun b58(bytes: ByteArray): String = Base58.encode(bytes)

    @Test
    fun hashedNameMatchesTheSdkVector() {
        // sha256("SPL Name Service" || "solana").
        assertEquals(
            "0x45c0a79bb4c5eb42ec23454a54ab545a337e69f130c579cc1d1cfef569a5ba99",
            Hex.bytesToHex(SnsResolver.hashedName("solana")),
        )
    }

    @Test
    fun tldAndDomainKeysMatchTheSdkVectors() {
        // The .sol TLD account (exists on-chain, owner = the
        // SNS program, parent = the root account).
        assertEquals(
            "2633MNnUpS347TXFFq7Vb13CgZ7M4tNyKRmeZSqDxQpC",
            b58(SnsResolver.snsDomainKey("sol").pubkey),
        )
        // The .sns TLD account.
        assertEquals(
            "GCFmMocu3cqK5Fd5GwKqCcrmRP4nDstQBYKeQL5TwY2s",
            b58(SnsResolver.snsDomainKey("sns").pubkey),
        )
        // The bare label is the SNS-IP 5 resolution key:
        // resolve("bonfida.sns") reads THIS account, whose
        // registry owner is the address the SDK returns.
        assertEquals(
            "Crf8hzfthWGbGbLTVCiqRqV5MVnbpHB1L9KQMd6gsinb",
            b58(SnsResolver.snsDomainKey("bonfida").pubkey),
        )
        // The suffixed two-label derivation (not the
        // resolution key — pinned so the distinction holds).
        assertEquals(
            "ExjNqJWcdeE4n2ZFgjTh7gz5eaA8MMsjn1JKoaZXgJFw",
            b58(SnsResolver.snsDomainKey("bonfida.sns").pubkey),
        )
        // The legacy .sol name account — null on-chain today.
        assertEquals(
            "ERMBvtRpGnRj79GADcuRwRdBnSWT99Qp15R7DcgjYVK1",
            b58(SnsResolver.snsDomainKey("solana.sol").pubkey),
        )
    }

    @Test
    fun recordKeysMatchTheSdkVectors() {
        assertEquals(
            "5WCZ6uhXPXJ7UrzBvXBnE9biZykq1ezJ6JhYe6CHgA7d",
            b58(SnsResolver.v1RecordKey("bonfida")),
        )
        assertEquals(
            "ETARvCjLwjyM6Jux1ndxuXuYEYy56Nf5uvU3abL1WyW6",
            b58(SnsResolver.v2RecordKey("bonfida")),
        )
    }

    @Test
    fun onCurveCheckSeparatesKeysFromPdas() {
        // The ed25519 base point is on-curve.
        val basePoint = Hex.hexToBytes(
            "0x5866666666666666666666666666666666666666666666666666666666666666",
        )
        assertTrue(SnsResolver.isOnCurve(basePoint))
        // A real registry owner (bonfida.sns) is on-curve.
        assertTrue(
            SnsResolver.isOnCurve(
                Base58.decode("Fw1ETanDZafof7xEULsnq9UY6o71Tpds89tNwPkWLb1v"),
            ),
        )
        // A PDA is off-curve by construction.
        assertFalse(SnsResolver.isOnCurve(SnsResolver.snsDomainKey("bonfida").pubkey))
    }

    @Test
    fun nameRegistryParseReadsThe96ByteHeader() {
        val owner = Base58.decode("Fw1ETanDZafof7xEULsnq9UY6o71Tpds89tNwPkWLb1v")
        val data = ByteArray(105)
        Base58.decode(SnsResolver.ROOT_DOMAIN_ACCOUNT).copyInto(data, 0)
        owner.copyInto(data, 32)
        // class stays zero; the 9-byte tail is the live
        // account's data beyond the header.
        val registry = SnsResolver.parseNameRegistry(data)
        assertEquals(SnsResolver.ROOT_DOMAIN_ACCOUNT, b58(registry.parent))
        assertEquals("Fw1ETanDZafof7xEULsnq9UY6o71Tpds89tNwPkWLb1v", b58(registry.owner))
        assertTrue(registry.classKey.all { it == 0.toByte() })
    }

    @Test
    fun nftRecordParseReadsThe98ByteLayout() {
        val data = ByteArray(98)
        data[0] = 2 // ActiveRecord
        data[1] = 255.toByte() // nonce
        SnsResolver.snsDomainKey("bonfida").pubkey.copyInto(data, 2)
        ByteArray(32) { 7 }.copyInto(data, 34)
        ByteArray(32) { 9 }.copyInto(data, 66)
        val nft = SnsResolver.parseNftRecord(data)
        assertEquals(2, nft.tag)
        assertEquals(255, nft.nonce)
        assertEquals(
            "Crf8hzfthWGbGbLTVCiqRqV5MVnbpHB1L9KQMd6gsinb",
            b58(nft.nameAccount),
        )
        assertTrue(nft.owner.all { it == 7.toByte() })
        assertTrue(nft.nftMint.all { it == 9.toByte() })
    }

    private fun v2Record(
        stalenessValidation: Int = 1,
        roaValidation: Int = 1,
        contentLength: Long = 32,
        stalenessId: ByteArray,
        roaId: ByteArray,
        content: ByteArray,
    ): ByteArray {
        val data = ByteArray(104 + stalenessId.size + roaId.size + content.size)
        data[96] = (stalenessValidation and 0xff).toByte()
        data[97] = ((stalenessValidation shr 8) and 0xff).toByte()
        data[98] = (roaValidation and 0xff).toByte()
        data[99] = ((roaValidation shr 8) and 0xff).toByte()
        for (i in 0 until 4) {
            data[100 + i] = ((contentLength shr (8 * i)) and 0xff).toByte()
        }
        stalenessId.copyInto(data, 104)
        roaId.copyInto(data, 104 + stalenessId.size)
        content.copyInto(data, 104 + stalenessId.size + roaId.size)
        return data
    }

    @Test
    fun solRecordV2ValidatesStalenessAndRoa() {
        val owner = ByteArray(32) { 3 }
        val content = ByteArray(32) { 5 }
        val valid = SnsResolver.parseSolRecordV2(
            v2Record(stalenessId = owner, roaId = content, content = content), owner,
        )
        assertTrue(valid is SnsResolver.V2Outcome.Valid)
        assertTrue((valid as SnsResolver.V2Outcome.Valid).content.contentEquals(content))

        // A stale record (owner changed since) falls through.
        val stale = SnsResolver.parseSolRecordV2(
            v2Record(stalenessId = ByteArray(32) { 4 }, roaId = content, content = content),
            owner,
        )
        assertEquals(SnsResolver.V2Outcome.NotApplicable, stale)

        // A broken owner proof fails the resolution — the SDK
        // throws InvalidRoaError rather than falling back.
        val brokenRoa = SnsResolver.parseSolRecordV2(
            v2Record(stalenessId = owner, roaId = ByteArray(32) { 6 }, content = content),
            owner,
        )
        assertTrue(brokenRoa is SnsResolver.V2Outcome.Broken)

        // Wrong validation type fails (WrongValidation).
        val wrongValidation = SnsResolver.parseSolRecordV2(
            v2Record(
                stalenessValidation = 2,
                stalenessId = owner, roaId = content, content = content,
            ),
            owner,
        )
        assertTrue(wrongValidation is SnsResolver.V2Outcome.Broken)

        // Short data is broken, never a fallback.
        assertTrue(
            SnsResolver.parseSolRecordV2(ByteArray(50), owner)
                is SnsResolver.V2Outcome.Broken,
        )
    }

    @Test
    fun solRecordV1VerifiesTheSdkSignatureConstruction() {
        // Deterministic fixture generated with @noble/curves
        // (seed sha256("importedb8-sns-v1-fixture")): the message
        // is the UTF-8 of the lowercase hex of
        // (content || recordKey), verified against the
        // registry owner.
        val owner = Hex.hexToBytes(
            "0x71e2d2d7d1463ebb47c91fa853fd848241bd16e902f58c73a64eb12aabfdf1b0",
        )
        val content = Hex.hexToBytes(
            "0xc99245e3176de706ff10cdb3608320790dbad2c12dabad0407c7a66fba145a33",
        )
        val recordKey = Hex.hexToBytes(
            "0x923bba169b18619627412074715089b7afc2aecbf1b9dbbe2fe8eb03e1485b20",
        )
        val signature = Hex.hexToBytes(
            "0x2790562e19fbe96f2bfaebd4ab16b2ad7ddb8928ca49d4b3ce0bdb9b5cc0" +
                "acdfc85daee53da7d9bd3db7c868eb9ea390e7f34bcc68bac4290bfa43dbecd77c01",
        )
        val data = ByteArray(192)
        content.copyInto(data, 96)
        signature.copyInto(data, 128)
        val verified = SnsResolver.verifySolRecordV1(data, owner, recordKey)
        assertTrue(verified != null && verified.contentEquals(content))

        // A tampered signature does not verify — the caller
        // falls through to the registry owner, as the SDK does.
        val tampered = data.copyOf()
        tampered[128] = (tampered[128].toInt() xor 1).toByte()
        assertNull(SnsResolver.verifySolRecordV1(tampered, owner, recordKey))

        // Short data never verifies.
        assertNull(SnsResolver.verifySolRecordV1(ByteArray(100), owner, recordKey))
    }

    @Test
    fun splTokenAccountOwnerRequiresExactlyOneToken() {
        val data = ByteArray(165)
        ByteArray(32) { 8 }.copyInto(data, 32) // owner
        data[64] = 1 // amount u64 LE = 1
        val owner = SnsResolver.parseSplTokenAccountOwner(data)
        assertTrue(owner != null && owner.all { it == 8.toByte() })

        data[64] = 2
        assertNull(SnsResolver.parseSplTokenAccountOwner(data))
        assertNull(SnsResolver.parseSplTokenAccountOwner(ByteArray(40)))
    }

    @Test
    fun nameShapesFollowTheDl038Discipline() {
        assertTrue(SnsResolver.isSnsName("bonfida.sns"))
        assertTrue(SnsResolver.isSnsName("sub.bonfida.sns"))
        assertFalse(SnsResolver.isSnsName("bonfida..sns"))
        assertFalse(SnsResolver.isSnsName(".bonfida.sns"))
        // Outer whitespace trims (as isEnsName does); an
        // interior space is never a name.
        assertTrue(SnsResolver.isSnsName("bonfida.sns "))
        assertFalse(SnsResolver.isSnsName("bon fida.sns"))
        assertFalse(SnsResolver.isSnsName("bonfida.sol"))
        assertTrue(SnsResolver.isSolName("bonfida.sol"))
        assertFalse(SnsResolver.isSolName("bonfida.sns"))
        assertTrue(SpaceIdResolver.isBnbName("spaceid.bnb"))
        assertFalse(SpaceIdResolver.isBnbName("spaceid..bnb"))
        assertTrue(SpaceIdResolver.isArbName("spaceid.arb"))
        assertFalse(SpaceIdResolver.isArbName("spaceid.bnb"))
    }

    @Test
    fun spaceIdNamehashMatchesTheLiveVector() {
        // namehash("spaceid.bnb"), read live 10 Dec 2026 —
        // the node whose resolver answered
        // 0xb5932a6b7d50a966aec6c74c97385412fb497540.
        assertEquals(
            "0xb79823769e3cb2b91391009234a048603f0fe259882303d115d10603fbcbf28e",
            Hex.bytesToHex(EnsResolver.namehash("spaceid.bnb")),
        )
    }

    @Test
    fun solNamesArePausedNotResolved() = runBlocking {
        // The SDK pauses .sol past finalized slot 452,825,395;
        // the observed finalized slot (479,752,335 on
        // 10 Dec 2026) is past it. No network is touched.
        val outcome = SnsResolver.resolve("bonfida.sol")
        assertTrue(outcome is SnsResolver.SnsOutcome.Paused)
        val paused = outcome as SnsResolver.SnsOutcome.Paused
        assertEquals(452_825_395L, paused.cutoffSlot)
        assertTrue(paused.observedFinalizedSlot > paused.cutoffSlot)
    }

    @Test
    fun dispatcherRoutesByTldAndRefusesByName() {
        assertTrue(NameServices.isName("vitalik.eth"))
        assertTrue(NameServices.isName("spaceid.bnb"))
        assertTrue(NameServices.isName("spaceid.arb"))
        assertTrue(NameServices.isName("bonfida.sns"))
        assertTrue(NameServices.isName("bonfida.sol"))
        assertFalse(NameServices.isName("0xd8dA6BF26964aF9D7eEd9e03E53415D37aA96045"))
        // Unstoppable is BLOCKED (keyed API — "No API key
        // found in request", probed 10 Dec 2026): it is not
        // routed anywhere, and the refusal names the reason.
        assertFalse(NameServices.isName("vitalik.crypto"))
        assertTrue(NameServices.unstoppableRefusal("vitalik.crypto").contains("API key"))

        // A Solana name in an EVM send refuses by name, with
        // no network call.
        val solanaRefusal = runCatching {
            runBlocking { NameServices.resolveForEvm("bonfida.sns", Chain.ETHEREUM) }
        }.exceptionOrNull()
        assertTrue(solanaRefusal is IllegalStateException)
        assertTrue(solanaRefusal!!.message!!.contains("Solana name"))

        val garbageRefusal = runCatching {
            runBlocking { NameServices.resolveForEvm("not a name", Chain.ETHEREUM) }
        }.exceptionOrNull()
        assertTrue(garbageRefusal is IllegalStateException)
    }
}
