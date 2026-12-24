package com.bawa.wallet.send

import com.bawa.wallet.engine.XpubDerivation
import org.bouncycastle.asn1.sec.SECNamedCurves
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.crypto.signers.ECDSASigner
import org.bouncycastle.crypto.signers.HMacDSAKCalculator
import org.bouncycastle.jcajce.provider.digest.Keccak
import java.math.BigInteger

/**
 * Test-only signer using BouncyCastle (RFC 6979 deterministic ECDSA).
 * Production signing is WalletCoreSigner; this exists so the full send
 * pipeline — including PostSignVerifier's sender recovery — can run in
 * JVM tests against a local Anvil chain.
 */
class BcSigner(privateKeyHex: String) : Signer {
    private val params = SECNamedCurves.getByName("secp256k1")
    private val domain = ECDomainParameters(params.curve, params.g, params.n, params.h)
    private val privateKey: BigInteger = BigInteger(privateKeyHex.removePrefix("0x"), 16)
    val address: String

    init {
        val pub = ECPublicKeyParameters(domain.g.multiply(privateKey), domain).q
        val uncompressed = pub.getEncoded(false)
        val digest = Keccak.Digest256().digest(uncompressed.copyOfRange(1, 65))
        address = XpubDerivation.toChecksumAddress(digest.copyOfRange(12, 32))
    }

    override fun signHash(hash: ByteArray): ByteArray {
        val signer = ECDSASigner(HMacDSAKCalculator(SHA256Digest()))
        signer.init(true, ECPrivateKeyParameters(privateKey, domain))
        val (r, s0) = signer.generateSignature(hash)
        var s = s0
        var recId = -1
        // Normalise to low-s (flip recovery parity when s is negated).
        val halfN = domain.n.shiftRight(1)
        val flipped = s > halfN
        if (flipped) s = domain.n.subtract(s)
        for (candidate in 0..1) {
            val parity = if (flipped) candidate xor 1 else candidate
            val recovered = try {
                PostSignVerifier.recoverAddress(hash, r, s, parity)
            } catch (e: Exception) {
                continue
            }
            if (recovered.equals(address, ignoreCase = true)) {
                recId = parity
                break
            }
        }
        check(recId >= 0) { "could not determine recovery id" }
        val out = ByteArray(65)
        System.arraycopy(pad32(r), 0, out, 0, 32)
        System.arraycopy(pad32(s), 0, out, 32, 32)
        out[64] = recId.toByte()
        return out
    }

    private fun pad32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val trimmed = if (raw.size > 32) raw.copyOfRange(raw.size - 32, raw.size) else raw
        val out = ByteArray(32)
        System.arraycopy(trimmed, 0, out, 32 - trimmed.size, trimmed.size)
        return out
    }
}
