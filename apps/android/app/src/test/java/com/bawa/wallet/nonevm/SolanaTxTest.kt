package com.bawa.wallet.nonevm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * G22 core pins. The signer is pinned against RFC 8032 TEST 1;
 * base58 against the canonical test vectors; the message compiler
 * and the ATA derivation against an independent Python reference
 * implementation of the Solana wire format (computed outside this
 * codebase — see branches/G22-spl-tokens.md).
 */
class SolanaTxTest {

    private fun hex(text: String): ByteArray =
        ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

    // ---------- Base58 ----------

    @Test
    fun base58_canonicalVectors() {
        val vectors = listOf(
            "" to "",
            "61" to "2g",
            "626262" to "a3gV",
            "516b6fcd0f" to "ABnLTmg",
            "bf4f89001e670274dd" to "3SEo3LWLoPntC",
            "572e4794" to "3EFU7m",
            "ecac89cad93923c02321" to "EJDM8drfXA6uyA",
            "10c8511e" to "Rt5zm",
            "00000000000000000000" to "1111111111",
        )
        for ((hexIn, expected) in vectors) {
            assertEquals(expected, Base58.encode(hex(hexIn)))
            assertArrayEquals(hex(hexIn), Base58.decode(expected))
        }
        // The system program id is 32 zero bytes.
        assertEquals("11111111111111111111111111111111", Base58.encode(ByteArray(32)))
        assertArrayEquals(ByteArray(32), Base58.decode("11111111111111111111111111111111"))
    }

    @Test
    fun base58_rejectsInvalidCharacters() {
        try {
            Base58.decode("0OIl")
            fail("expected rejection of non-alphabet characters")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    // ---------- Shortvec ----------

    @Test
    fun shortvec_vectors() {
        assertArrayEquals(byteArrayOf(0), Shortvec.encode(0))
        assertArrayEquals(byteArrayOf(0x7f), Shortvec.encode(0x7f))
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x01), Shortvec.encode(0x80))
        assertArrayEquals(byteArrayOf(0xff.toByte(), 0x7f), Shortvec.encode(0x3fff))
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x80.toByte(), 0x01), Shortvec.encode(0x4000))
        for (value in listOf(0, 1, 63, 127, 128, 300, 16383, 16384, 65535)) {
            val encoded = Shortvec.encode(value)
            val (decoded, consumed) = Shortvec.decode(encoded)
            assertEquals(value, decoded)
            assertEquals(encoded.size, consumed)
        }
    }

    // ---------- Ed25519 (RFC 8032 TEST 1) ----------

    @Test
    fun ed25519_rfc8032TestVector1() {
        val seed = hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        val pubkey = SolanaKeys.publicKey(seed)
        assertEquals(
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
            pubkey.hex(),
        )
        val signature = SolanaKeys.sign(seed, ByteArray(0))
        assertEquals(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
                "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
            signature.hex(),
        )
        assertTrue(SolanaKeys.verify(pubkey, ByteArray(0), signature))
        assertFalse(SolanaKeys.verify(pubkey, byteArrayOf(1), signature))
    }

    // ---------- PDA / ATA ----------

    @Test
    fun onCurve_basePointAndKnownPubkeys() {
        // The ed25519 base point, compressed (y = 4/5, sign 0).
        assertTrue(ProgramAddress.isOnCurve(hex("5866666666666666666666666666666666666666666666666666666666666666")))
        // A wallet pubkey is a curve point by construction.
        val seed = hex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")
        assertTrue(ProgramAddress.isOnCurve(SolanaKeys.publicKey(seed)))
    }

    @Test
    fun associatedTokenAddress_matchesIndependentReference() {
        // Owner = the wallet's test-mnemonic SOL address (index 0);
        // mint = USDC. Reference value computed independently
        // (Python, hashlib + curve check) — see branch file.
        val owner = Base58.decode("3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx")
        val mint = Base58.decode("EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v")
        val (address, bump) = ProgramAddress.findProgramAddress(
            listOf(owner, SolanaPrograms.TOKEN, mint),
            SolanaPrograms.ASSOCIATED_TOKEN,
        )
        assertEquals("DVzExN61F5LA4AQ8GPucUqWs3y5MMKDuagtDvAMCHpgP", Base58.encode(address))
        assertEquals(255, bump)
        assertFalse(ProgramAddress.isOnCurve(address))
    }

    // ---------- Message compiler ----------

    @Test
    fun compiler_systemTransfer_matchesIndependentReference() {
        val owner = Base58.decode("3Cy3YNTFywCmxoxt8n7UH6hg6dLo5uACowX3CFceaSnx")
        val recipient = Base58.decode("5frqxtii9LeGq2bz3dSNokvZcEooF483MzeU24JrhcTA")
        val data = LeWriter.u32(2) + LeWriter.u64(1000)
        val compiled = SolanaMessageCompiler.compile(
            feePayer = owner,
            instructions = listOf(
                SolanaInstruction(
                    programId = SolanaPrograms.SYSTEM,
                    accounts = listOf(
                        AccountMeta(owner, isSigner = true, isWritable = true),
                        AccountMeta(recipient, isSigner = false, isWritable = true),
                    ),
                    data = data,
                ),
            ),
            recentBlockhash = ByteArray(32) { 0x07 },
        )
        assertEquals(
            "0100010320c821b6510834ae1c47084c6f61fd97864d5f12d731f95f4b06fe477b1efb454563" +
                "2d6e888681237618e0716779104dbf83cd4c26b4695604e05db7aef436090000000000000000" +
                "0000000000000000000000000000000000000000000000000707070707070707070707070707" +
                "07070707070707070707070707070707070701020200010c02000000e803000000000000",
            compiled.bytes.hex(),
        )
        assertEquals(1, compiled.signerCount)
        assertEquals(3, compiled.accountKeys.size)
    }

    @Test
    fun compiler_mergesPrivilegesAndOrdersKeys() {
        val payer = ByteArray(32) { 1 }
        val coSigner = ByteArray(32) { 2 }
        val writable = ByteArray(32) { 3 }
        val program = ByteArray(32) { 4 }
        val compiled = SolanaMessageCompiler.compile(
            feePayer = payer,
            instructions = listOf(
                SolanaInstruction(
                    programId = program,
                    accounts = listOf(
                        // First seen read-only, upgraded to signer+writable by the second.
                        AccountMeta(coSigner, isSigner = false, isWritable = false),
                        AccountMeta(writable, isSigner = false, isWritable = true),
                    ),
                    data = byteArrayOf(9),
                ),
                SolanaInstruction(
                    programId = program,
                    accounts = listOf(AccountMeta(coSigner, isSigner = true, isWritable = true)),
                    data = byteArrayOf(8),
                ),
            ),
            recentBlockhash = ByteArray(32) { 5 },
        )
        // Order: payer, coSigner (writable signer), writable, program (readonly non-signer).
        assertEquals(4, compiled.accountKeys.size)
        assertArrayEquals(payer, compiled.accountKeys[0])
        assertArrayEquals(coSigner, compiled.accountKeys[1])
        assertArrayEquals(writable, compiled.accountKeys[2])
        assertArrayEquals(program, compiled.accountKeys[3])
        assertEquals(2, compiled.signerCount)
        // Header: 2 signers, 0 read-only signers, 1 read-only non-signer.
        assertEquals(2, compiled.bytes[0].toInt())
        assertEquals(0, compiled.bytes[1].toInt())
        assertEquals(1, compiled.bytes[2].toInt())
    }

    @Test
    fun signTransaction_requiresEverySigner() {
        val payer = ByteArray(32) { 1 }
        val compiled = SolanaMessageCompiler.compile(
            feePayer = payer,
            instructions = emptyList(),
            recentBlockhash = ByteArray(32) { 5 },
        )
        val seed = ByteArray(32) { 7 }
        val pubkey = SolanaKeys.publicKey(seed)
        // Compiled with a different payer than the seed's key: refuse.
        try {
            SolanaMessageCompiler.signTransaction(compiled, mapOf(Base58.encode(pubkey) to seed))
            fail("expected refusal when a signer key is missing")
        } catch (e: IllegalStateException) {
            // expected
        }
        val compiled2 = SolanaMessageCompiler.compile(
            feePayer = pubkey,
            instructions = emptyList(),
            recentBlockhash = ByteArray(32) { 5 },
        )
        val tx = SolanaMessageCompiler.signTransaction(compiled2, mapOf(Base58.encode(pubkey) to seed))
        val signature = tx.copyOfRange(1, 65)
        assertTrue(SolanaKeys.verify(pubkey, compiled2.bytes, signature))
    }

    // ---------- External (Jupiter-shaped) transactions ----------

    @Test
    fun externalSigner_placesSignatureInVersionedTransaction() {
        val seed = ByteArray(32) { 11 }
        val pubkey = SolanaKeys.publicKey(seed)
        val other = ByteArray(32) { 12 }
        // Hand-built v0 message: version 0x80, header (1 required, 0 ro-signers, 1 ro-nonsigner),
        // static keys [pubkey, other], blockhash, 0 instructions, 0 lookup tables.
        val message = mutableListOf<Byte>()
        message.add(0x80.toByte())
        message.add(1); message.add(0); message.add(1)
        message.addAll(Shortvec.encode(2).toList())
        pubkey.forEach { message.add(it) }
        other.forEach { message.add(it) }
        ByteArray(32) { 3 }.forEach { message.add(it) }
        message.addAll(Shortvec.encode(0).toList()) // instructions
        message.addAll(Shortvec.encode(0).toList()) // lookup tables
        val messageBytes = message.toByteArray()
        val tx = Shortvec.encode(1) + ByteArray(64) + messageBytes

        val parsed = ExternalTransactionSigner.parse(tx)
        assertTrue(parsed.isVersioned)
        assertEquals(1, parsed.requiredSignatures)
        assertEquals(2, parsed.staticKeys.size)

        val signed = ExternalTransactionSigner.sign(tx, seed)
        val signature = signed.copyOfRange(1, 65)
        assertTrue(SolanaKeys.verify(pubkey, messageBytes, signature))
        // The message itself is untouched.
        assertArrayEquals(
            messageBytes,
            signed.copyOfRange(parsed.messageOffset, signed.size),
        )
    }

    @Test
    fun externalSigner_refusesWhenNotASigner() {
        val seed = ByteArray(32) { 11 }
        val stranger = ByteArray(32) { 99 }
        val message = mutableListOf<Byte>()
        message.add(1); message.add(0); message.add(0)
        message.addAll(Shortvec.encode(1).toList())
        stranger.forEach { message.add(it) }
        ByteArray(32) { 3 }.forEach { message.add(it) }
        message.addAll(Shortvec.encode(0).toList())
        val tx = Shortvec.encode(1) + ByteArray(64) + message.toByteArray()
        try {
            ExternalTransactionSigner.sign(tx, seed)
            fail("expected refusal: our key does not sign this transaction")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    // ---------- AR01/B21 external-transaction guard ----------

    private fun externalTx(
        owner: ByteArray,
        instructions: List<SolanaInstruction>,
        feePayer: ByteArray = owner,
    ): ByteArray {
        val compiled = SolanaMessageCompiler.compile(
            feePayer = feePayer,
            instructions = instructions,
            recentBlockhash = ByteArray(32) { 7 },
        )
        return Shortvec.encode(compiled.signerCount) +
            ByteArray(compiled.signerCount * 64) + compiled.bytes
    }

    private fun meta(key: ByteArray, signer: Boolean = false, writable: Boolean = true) =
        AccountMeta(key, signer, writable)

    @Test
    fun guard_acceptsSwapShapedAndRefusesAuthorityTheftShapes() {
        val seed = ByteArray(32) { 21 }
        val owner = SolanaKeys.publicKey(seed)
        val stranger = ByteArray(32) { 33 }
        val big = java.math.BigInteger.valueOf(10_000_000_000L)

        // System transfer within bound: accepted.
        val transfer = SolanaInstruction(
            SolanaPrograms.SYSTEM,
            listOf(meta(owner, signer = true), meta(stranger)),
            LeWriter.u32(2) + LeWriter.u64(1_000_000),
        )
        ExternalTransactionSigner.assertSafeToSign(
            externalTx(owner, listOf(transfer)), owner, big, big,
        )

        // Assign (1) and AdvanceNonceAccount (4): refused.
        for (discriminator in listOf(1L, 4L, 7L)) {
            val ix = SolanaInstruction(
                SolanaPrograms.SYSTEM,
                listOf(meta(owner, signer = true), meta(stranger)),
                LeWriter.u32(discriminator) + ByteArray(32),
            )
            try {
                ExternalTransactionSigner.assertSafeToSign(
                    externalTx(owner, listOf(ix)), owner, big, big,
                )
                fail("expected refusal for system discriminator $discriminator")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }

        // Token Approve (4) and SetAuthority (6): refused.
        for (discriminator in listOf(4, 6, 8)) {
            val ix = SolanaInstruction(
                SolanaPrograms.TOKEN,
                listOf(meta(stranger), meta(stranger), meta(owner, signer = true)),
                byteArrayOf(discriminator.toByte()) + LeWriter.u64(1),
            )
            try {
                ExternalTransactionSigner.assertSafeToSign(
                    externalTx(owner, listOf(ix)), owner, big, big,
                )
                fail("expected refusal for token discriminator $discriminator")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }

        // CloseAccount paying a stranger: refused; paying owner: ok.
        val closeToStranger = SolanaInstruction(
            SolanaPrograms.TOKEN,
            listOf(meta(stranger), meta(stranger), meta(owner, signer = true)),
            byteArrayOf(9),
        )
        try {
            ExternalTransactionSigner.assertSafeToSign(
                externalTx(owner, listOf(closeToStranger)), owner, big, big,
            )
            fail("expected refusal for close-to-stranger")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        val closeToOwner = SolanaInstruction(
            SolanaPrograms.TOKEN,
            listOf(meta(stranger), meta(owner), meta(owner, signer = true)),
            byteArrayOf(9),
        )
        ExternalTransactionSigner.assertSafeToSign(
            externalTx(owner, listOf(closeToOwner)), owner, big, big,
        )

        // Foreign fee payer: refused.
        try {
            ExternalTransactionSigner.assertSafeToSign(
                externalTx(owner, listOf(transfer), feePayer = stranger),
                owner, big, big,
            )
            fail("expected refusal for foreign fee payer")
        } catch (e: IllegalArgumentException) {
            // expected
        }

        // Native outflow above bound: refused.
        try {
            ExternalTransactionSigner.assertSafeToSign(
                externalTx(owner, listOf(transfer)), owner,
                java.math.BigInteger.valueOf(999_999), big,
            )
            fail("expected refusal for native outflow above bound")
        } catch (e: IllegalArgumentException) {
            // expected
        }

        // AR01 wave 2: ATA creation for a stranger refuses;
        // for the owner it is the swap shape.
        val ataForStranger = SolanaInstruction(
            SolanaPrograms.ASSOCIATED_TOKEN,
            listOf(
                meta(owner, signer = true), meta(stranger),
                meta(stranger), meta(stranger),
            ),
            byteArrayOf(0),
        )
        try {
            ExternalTransactionSigner.assertSafeToSign(
                externalTx(owner, listOf(ataForStranger, transfer)),
                owner, big, big,
            )
            fail("expected refusal for stranger ATA creation")
        } catch (e: IllegalArgumentException) {
            // expected
        }
        val ataForOwner = SolanaInstruction(
            SolanaPrograms.ASSOCIATED_TOKEN,
            listOf(
                meta(owner, signer = true), meta(stranger),
                meta(owner), meta(stranger),
            ),
            byteArrayOf(1),
        )
        ExternalTransactionSigner.assertSafeToSign(
            externalTx(owner, listOf(ataForOwner, transfer)),
            owner, big, big,
        )

        // AR01 wave 2: TransferChecked of another mint than
        // the reviewed input refuses.
        val inputMint = ByteArray(32) { 44 }
        val otherMint = ByteArray(32) { 45 }
        fun transferChecked(mint: ByteArray) = SolanaInstruction(
            SolanaPrograms.TOKEN,
            listOf(
                meta(stranger), meta(mint), meta(stranger),
                meta(owner, signer = true),
            ),
            byteArrayOf(12) + LeWriter.u64(10) + byteArrayOf(6),
        )
        ExternalTransactionSigner.assertSafeToSign(
            externalTx(owner, listOf(transferChecked(inputMint))),
            owner, big, big,
            expectedInputMint = inputMint,
        )
        try {
            ExternalTransactionSigner.assertSafeToSign(
                externalTx(owner, listOf(transferChecked(otherMint))),
                owner, big, big,
                expectedInputMint = inputMint,
            )
            fail("expected refusal for wrong-mint transfer")
        } catch (e: IllegalArgumentException) {
            // expected
        }

        // Prioritisation fee above cap: refused.
        // price 100_000_000 micro-lamports x limit 200_000
        // = 20_000_000 lamports, above the 1_000_000 cap.
        val computeBudget = Base58.decode(
            "ComputeBudget111111111111111111111111111111",
        )
        val priceIx = SolanaInstruction(
            computeBudget,
            emptyList(),
            byteArrayOf(3) + LeWriter.u64(100_000_000),
        )
        val limitIx = SolanaInstruction(
            computeBudget,
            emptyList(),
            byteArrayOf(2) + LeWriter.u32(200_000),
        )
        try {
            ExternalTransactionSigner.assertSafeToSign(
                externalTx(owner, listOf(limitIx, priceIx, transfer)),
                owner, big, big,
            )
            fail("expected refusal for prioritisation fee above cap")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }
}
