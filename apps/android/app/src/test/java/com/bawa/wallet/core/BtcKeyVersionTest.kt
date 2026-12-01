package com.bawa.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 4, F1: BTC key-version detection, display paths and address
 * validation. The vectors use the published test mnemonic ("abandon"
 * x23 + "art", never a real key); the ypub / P2SH vector was computed
 * with bip_utils and cross-checked against the two published truths
 * (xpub44, P2PKH, P2WPKH) in the same run. The native encoding itself
 * (CoreWalletEngine.deriveAddress) is verified on-device — the JVM
 * cannot load the Trust Wallet Core library.
 */
class BtcKeyVersionTest {

    // BIP44 account xpub (published in the Phase 3 audit).
    private val xpub44 =
        "xpub6CDwootAjK1YycduSmTrAAXjfW9A8bPhVamZeofd8wX6rvGm2vLz6qtnqx4FagbFeXJwFThkzDPGkErrjFpLpr1wsj7NXgHHkevPUxHYjUP"
    // BIP49 account ypub (bip_utils, same mnemonic).
    private val ypub49 =
        "ypub6XHaCH3J7SSMemKiiYq9rDmKxYnyLMiEAoSEuWKgidbgeQXnTp9sNRRGByuorXbGMaRUj2jobjTxjsygCmHqLPe2s3TfRigzpwYWqAE9d3V"
    // BIP84 account zpub (bip_utils, same mnemonic).
    private val zpub84 =
        "zpub6qTBTNftBzVTjgVcSUw7vW5N1KQbV93Jnrw314RHGkCkSx4vk6nEWH1MJfReXi2WThvuDRiRpyT7cDoakEcZMQ1iZPgfJgQrcVMR4aJWh6S"

    private val addr44 = "1KBdbBJRVYffWHWWZ1moECfdVBSEnDpLHi"
    private val addr49 = "3D9piUVfmbS7UzNsFYad9YRmGjuEshvrWH"
    private val addr84 = "bc1qzmtrqsfuaf6l6kkcsseumq26ukaphfj9skkug6"

    @Test
    fun xpubIsBip44() {
        assertEquals(BtcKeyVersion.XPUB, CoreWalletEngine.btcKeyVersion(xpub44))
    }

    @Test
    fun ypubIsBip49() {
        assertEquals(BtcKeyVersion.YPUB, CoreWalletEngine.btcKeyVersion(ypub49))
    }

    @Test
    fun zpubIsBip84() {
        assertEquals(BtcKeyVersion.ZPUB, CoreWalletEngine.btcKeyVersion(zpub84))
    }

    @Test
    fun unknownVersionReturnsNull() {
        assertNull(CoreWalletEngine.btcKeyVersion("not-a-key"))
        assertNull(
            CoreWalletEngine.btcKeyVersion(
                Validation.encodeBase58(byteArrayOf(0x01, 0x02, 0x03, 0x04))
            )
        )
    }

    @Test
    fun displayPathsFollowVersion() {
        assertEquals("m/44'/0'/0'/0/0", CoreWalletEngine.btcDisplayPath(BtcKeyVersion.XPUB, 0))
        assertEquals("m/49'/0'/0'/0/0", CoreWalletEngine.btcDisplayPath(BtcKeyVersion.YPUB, 0))
        assertEquals("m/84'/0'/0'/0/0", CoreWalletEngine.btcDisplayPath(BtcKeyVersion.ZPUB, 0))
        assertEquals("m/44'/0'/0'/0/7", CoreWalletEngine.btcDisplayPath(BtcKeyVersion.XPUB, 7))
    }

    @Test
    fun btcAddressValidationAcceptsAllThreeForms() {
        assertTrue(Validation.isValidBtc(addr44))
        assertTrue(Validation.isValidBtc(addr49))
        assertTrue(Validation.isValidBtc(addr84))
        assertFalse(Validation.isValidBtc("1KBdbBJRVYffWHWWZ1moECfdVBSEnDpLHj"))
        assertFalse(Validation.isValidBtc("3D9piUVfmbS7UzNsFYad9YRmGjuEshvrWI"))
        assertFalse(Validation.isValidBtc("bc1qinvalid"))
        assertFalse(Validation.isValidBtc(""))
    }
}
