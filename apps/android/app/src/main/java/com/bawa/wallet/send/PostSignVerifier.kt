package com.bawa.wallet.send

import com.bawa.wallet.chains.Hex
import com.bawa.wallet.engine.XpubDerivation
import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.bouncycastle.math.ec.ECPoint
import java.math.BigInteger

/**
 * Post-sign verification — the wired version of what the bawa audit found
 * coded-but-unconnected (DA-012). Before ANY signed transaction is broadcast,
 * [SendService] runs [verify]: the signed bytes are parsed back, the sender
 * is recovered from the signature, and every field is compared against the
 * intent the user reviewed. Any mismatch throws and the transaction is
 * never broadcast.
 */
object PostSignVerifier {

    class VerificationException(message: String) : Exception(message)

    private val curveParams = SECNamedCurves.getByName("secp256k1")
    private val curve = curveParams.curve
    private val n: BigInteger = curveParams.n
    private val g = curveParams.g

    fun verify(intent: TxIntent, signedBytes: ByteArray) {
        if (signedBytes.isEmpty() || signedBytes[0] != 0x02.toByte()) {
            throw VerificationException("not an EIP-1559 (type-2) transaction")
        }
        val item = Rlp.decode(signedBytes.copyOfRange(1, signedBytes.size))
        val fields = (item as? Rlp.Item.List)?.items
            ?: throw VerificationException("signed tx is not an RLP list")
        if (fields.size != 12) throw VerificationException("expected 12 fields, got ${fields.size}")

        fun uintAt(i: Int): BigInteger {
            val bytes = (fields[i] as? Rlp.Item.Bytes)?.value
                ?: throw VerificationException("field $i is not bytes")
            return if (bytes.isEmpty()) BigInteger.ZERO else BigInteger(1, bytes)
        }
        fun bytesAt(i: Int): ByteArray =
            (fields[i] as? Rlp.Item.Bytes)?.value ?: throw VerificationException("field $i is not bytes")

        if (uintAt(0) != BigInteger.valueOf(intent.chainId)) throw VerificationException("chainId mismatch")
        if (uintAt(1) != intent.nonce) throw VerificationException("nonce mismatch")
        if (uintAt(2) != intent.maxPriorityFeePerGas) throw VerificationException("maxPriorityFeePerGas mismatch")
        if (uintAt(3) != intent.maxFeePerGas) throw VerificationException("maxFeePerGas mismatch")
        if (uintAt(4) != intent.gasLimit) throw VerificationException("gasLimit mismatch")
        if (!Hex.bytesToHex(bytesAt(5)).equals(intent.to, ignoreCase = true)) {
            throw VerificationException("recipient mismatch")
        }
        if (uintAt(6) != intent.value) throw VerificationException("value mismatch")
        if (!bytesAt(7).contentEquals(intent.data)) throw VerificationException("calldata mismatch")
        // DEEP-FIX (DL-171): field 8 (the access list) is part
        // of "every field" — the intent never carries one, so
        // the signed payload must carry an empty list.
        val accessList = (fields[8] as? Rlp.Item.List)?.items
            ?: throw VerificationException("access list field is not a list")
        if (accessList.isNotEmpty()) throw VerificationException("access list mismatch")

        val yParity = uintAt(9).toInt()
        if (yParity != 0 && yParity != 1) throw VerificationException("invalid yParity $yParity")
        val r = uintAt(10)
        val s = uintAt(11)
        if (r.signum() <= 0 || r >= n || s.signum() <= 0 || s >= n) {
            throw VerificationException("signature scalars out of range")
        }

        // DL-171 (second leg): recovery runs over a signing
        // hash recomputed from the PARSED signed bytes (fields
        // 0–8 re-encoded), not over the intent's own hash — so
        // a payload whose bytes differ from the intent in any
        // covered field fails recovery even if a future field
        // comparison is missed.
        val unsignedPayload = byteArrayOf(0x02) +
            Rlp.encode(Rlp.Item.List(fields.subList(0, 9)))
        val signingHash = Keccak.Digest256().digest(unsignedPayload)
        val recovered = recoverAddress(signingHash, r, s, yParity)
        if (!recovered.equals(intent.from, ignoreCase = true)) {
            throw VerificationException("recovered sender $recovered != intent sender ${intent.from}")
        }
    }

    /** ECDSA public-key recovery (SEC 1) -> EIP-55 address. */
    fun recoverAddress(hash: ByteArray, r: BigInteger, s: BigInteger, yParity: Int): String {
        val x = r
        // Rebuild point R from x and the y parity bit via compressed encoding.
        val compressed = ByteArray(33)
        compressed[0] = (0x02 + yParity).toByte()
        val xBytes = Rlp.bigEndianMinimal(x)
        System.arraycopy(xBytes, 0, compressed, 33 - xBytes.size, xBytes.size)
        val pointR: ECPoint = curve.decodePoint(compressed).normalize()
        val e = BigInteger(1, hash)
        val rInv = r.modInverse(n)
        // Q = r^-1 (sR - eG)
        val sR = pointR.multiply(s)
        val eG = g.multiply(e)
        val q = sR.subtract(eG).multiply(rInv).normalize()
        if (q.isInfinity) throw VerificationException("recovered point at infinity")
        val uncompressed = q.getEncoded(false)
        val digest = Keccak.Digest256().digest(uncompressed.copyOfRange(1, 65))
        return XpubDerivation.toChecksumAddress(digest.copyOfRange(12, 32))
    }
}
