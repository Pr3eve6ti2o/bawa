package com.bawa.wallet.nonevm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PR-2 (pipeline plan 2.6): the SPL mint-authority parse —
 * the exact read behind the Solana Security signals. The
 * base mint layout: mint-authority COption at 0, supply at
 * 36, decimals at 44, isInitialized at 45, freeze-authority
 * COption at 46. Under test: a present authority encodes
 * its key, an absent one is an exact null (not an error),
 * and anything malformed — short data, an uninitialised
 * mint, a COption tag other than 0/1 — parses to null
 * rather than a partial guess.
 */
class SplMintAuthoritiesTest {

    /** The system program's key: 32 zero bytes. */
    private val zeroKey = ByteArray(32)

    private fun mintBytes(
        mintTag: Int,
        mintKey: ByteArray? = null,
        freezeTag: Int,
        freezeKey: ByteArray? = null,
        initialized: Boolean = true,
        size: Int = 82,
    ): ByteArray {
        val data = ByteArray(size)
        if (size >= 82) {
            data[0] = mintTag.toByte()
            mintKey?.let { System.arraycopy(it, 0, data, 4, 32) }
            data[45] = if (initialized) 1 else 0
            data[46] = freezeTag.toByte()
            freezeKey?.let { System.arraycopy(it, 0, data, 50, 32) }
        }
        return data
    }

    @Test
    fun bothAuthoritiesPresentEncodeTheirKeys() {
        val parsed = SplTokens.parseMintAuthorities(
            mintBytes(mintTag = 1, mintKey = zeroKey, freezeTag = 1, freezeKey = zeroKey),
        )
        assertNotNull(parsed)
        // Base58 of 32 zero bytes is 32 '1' characters.
        assertEquals("1".repeat(32), parsed!!.mintAuthority)
        assertEquals("1".repeat(32), parsed.freezeAuthority)
    }

    @Test
    fun bothAuthoritiesAbsentAreExactNulls() {
        val parsed = SplTokens.parseMintAuthorities(
            mintBytes(mintTag = 0, freezeTag = 0),
        )
        assertNotNull(parsed)
        assertNull(parsed!!.mintAuthority)
        assertNull(parsed.freezeAuthority)
    }

    @Test
    fun mintAuthorityPresentFreezeAbsent() {
        val parsed = SplTokens.parseMintAuthorities(
            mintBytes(mintTag = 1, mintKey = zeroKey, freezeTag = 0),
        )
        assertNotNull(parsed)
        assertEquals("1".repeat(32), parsed!!.mintAuthority)
        assertNull(parsed.freezeAuthority)
    }

    @Test
    fun truncatedDataDoesNotParse() {
        assertNull(
            SplTokens.parseMintAuthorities(
                mintBytes(mintTag = 1, mintKey = zeroKey, freezeTag = 1, freezeKey = zeroKey, size = 40),
            ),
        )
    }

    @Test
    fun uninitializedMintDoesNotParse() {
        assertNull(
            SplTokens.parseMintAuthorities(
                mintBytes(mintTag = 0, freezeTag = 0, initialized = false),
            ),
        )
    }

    @Test
    fun unknownCoptionTagDoesNotParse() {
        assertNull(
            SplTokens.parseMintAuthorities(
                mintBytes(mintTag = 2, freezeTag = 0),
            ),
        )
        assertNull(
            SplTokens.parseMintAuthorities(
                mintBytes(mintTag = 0, freezeTag = 7),
            ),
        )
    }
}
