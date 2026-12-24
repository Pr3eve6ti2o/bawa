package com.bawa.wallet.send

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class PostSignVerifierTest {
    // Anvil account #0 (public test key, never a real wallet).
    private val signer = BcSigner("0xac0974bec39a17e36ba4a6b4d238ff944bacb478cbed5efcae784d7bf4f2ff80")

    private fun intent(value: BigInteger = BigInteger("1000000000000000000")) = TxIntent(
        chainId = 31337,
        from = signer.address,
        to = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8",
        value = value,
        nonce = BigInteger.ZERO,
        gasLimit = BigInteger.valueOf(21_000),
        maxPriorityFeePerGas = BigInteger.valueOf(1_000_000_000),
        maxFeePerGas = BigInteger.valueOf(2_000_000_000),
    )

    @Test
    fun signerAddressMatchesAnvilAccount0() {
        assertTrue(signer.address.equals("0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266", ignoreCase = true))
    }

    @Test
    fun validSignatureVerifies() {
        val intent = intent()
        val signed = TxBuilder.signedBytes(intent, signer.signHash(TxBuilder.signingHash(intent)))
        PostSignVerifier.verify(intent, signed) // must not throw
    }

    @Test
    fun tamperedValueFailsVerification() {
        val intent = intent()
        val signed = TxBuilder.signedBytes(intent, signer.signHash(TxBuilder.signingHash(intent)))
        val tampered = intent(value = BigInteger("2000000000000000000"))
        assertThrows(PostSignVerifier.VerificationException::class.java) {
            PostSignVerifier.verify(tampered, signed)
        }
    }

    @Test
    fun nonEmptyAccessListFailsVerification() {
        // DL-171: field 8 was never inspected — a payload
        // carrying an access list the intent never had passed.
        val intent = intent()
        val signed = TxBuilder.signedBytes(intent, signer.signHash(TxBuilder.signingHash(intent)))
        val item = Rlp.decode(signed.copyOfRange(1, signed.size)) as Rlp.Item.List
        val fields = item.items.toMutableList()
        fields[8] = Rlp.Item.List(
            listOf(
                Rlp.Item.List(
                    listOf(
                        Rlp.Item.Bytes(ByteArray(20) { 0x11 }),
                        Rlp.Item.List(listOf(Rlp.Item.Bytes(ByteArray(32) { 0x22 }))),
                    ),
                ),
            ),
        )
        val tampered = byteArrayOf(0x02) + Rlp.encode(Rlp.Item.List(fields))
        val error = assertThrows(PostSignVerifier.VerificationException::class.java) {
            PostSignVerifier.verify(intent, tampered)
        }
        assertTrue(error.message!!.contains("access list"))
    }

    @Test
    fun wrongSenderFailsVerification() {
        val intent = intent()
        val signed = TxBuilder.signedBytes(intent, signer.signHash(TxBuilder.signingHash(intent)))
        val other = intent().copy(from = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8")
        assertThrows(PostSignVerifier.VerificationException::class.java) {
            PostSignVerifier.verify(other, signed)
        }
    }
}
