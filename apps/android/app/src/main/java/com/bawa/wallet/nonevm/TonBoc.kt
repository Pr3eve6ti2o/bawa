package com.bawa.wallet.nonevm

import java.security.MessageDigest
import java.util.Base64

/**
 * OP-TON-STATEINIT: a pure-Kotlin Bag-of-Cells reader and
 * external-message verifier. Before this, the seqno-0
 * (state-init present) branch of a WalletCore-signed TON
 * message was checked by bit-count only and awaited a live
 * seqno-0 sample (branches/IMPORTEDB4b-ton-tron.md). This file
 * makes the check structural and offline: every signed
 * message the new signer returns is parsed back and must
 * prove, cell by cell, that
 * - it is an external-in message to OUR address hash,
 * - state-init is present exactly when seqno == 0
 *   (WalletCore's recorded behaviour: init only at
 *   seqno 0, stored Maybe(1) + Either(1 = ref)),
 * - a present state-init's code hash is the expected
 *   wallet version's code hash, its data hash is the
 *   expected initial data cell for our public key, and
 *   the state-init hash itself equals the destination
 *   (the deployment lands at the address it claims).
 * Any mismatch throws — a message that cannot be proven
 * is never broadcast. Exotic cells are refused outright:
 * a wallet external message contains none.
 */
object TonBoc {

    /** One parsed cell: data bits (completion tag stripped) + refs. */
    class Cell(val bits: BooleanArray, val refs: List<Cell>) {
        val depth: Int get() = if (refs.isEmpty()) 0 else 1 + refs.maxOf { it.depth }

        /** TON cell hash: SHA-256(d1 ‖ d2 ‖ stored data ‖ ref depths ‖ ref hashes). */
        fun hash(): ByteArray {
            val stored = storedBytes(bits)
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(refs.size.toByte())
            digest.update(((bits.size + 7) / 8 + bits.size / 8).toByte())
            digest.update(stored)
            for (ref in refs) {
                digest.update((ref.depth ushr 8).toByte())
                digest.update(ref.depth.toByte())
            }
            for (ref in refs) digest.update(ref.hash())
            return digest.digest()
        }

        fun reader(): BitReader = BitReader(bits)
    }

    class BitReader(private val bits: BooleanArray) {
        var pos: Int = 0
            private set
        val remaining: Int get() = bits.size - pos

        fun bit(): Boolean {
            require(pos < bits.size) { "TON cell bit overrun" }
            return bits[pos++]
        }

        fun uint(count: Int): Long {
            require(count in 0..64) { "TON uint width $count" }
            var value = 0L
            repeat(count) { value = (value shl 1) or if (bit()) 1L else 0L }
            return value
        }

        fun bytes(count: Int): ByteArray {
            val out = ByteArray(count)
            for (i in 0 until count) out[i] = uint(8).toByte()
            return out
        }
    }

    private fun storedBytes(bits: BooleanArray): ByteArray {
        val out = ByteArray((bits.size + 7) / 8)
        for (i in bits.indices) {
            if (bits[i]) out[i / 8] = (out[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
        }
        if (bits.size % 8 != 0) {
            out[bits.size / 8] =
                (out[bits.size / 8].toInt() or (1 shl (7 - bits.size % 8))).toByte()
        }
        return out
    }

    /** Parses a base64 BoC and returns its single root cell. Throws on any malformation. */
    fun parseRoot(bocBase64: String): Cell {
        val raw = runCatching { Base64.getDecoder().decode(bocBase64.trim()) }
            .getOrElse { throw IllegalArgumentException("TON BoC is not base64", it) }
        return parseRoot(raw)
    }

    fun parseRoot(raw: ByteArray): Cell {
        require(raw.size >= 6) { "TON BoC too short" }
        require(
            raw[0] == 0xb5.toByte() && raw[1] == 0xee.toByte() &&
                raw[2] == 0x9c.toByte() && raw[3] == 0x72.toByte(),
        ) { "TON BoC magic missing" }
        var p = 4
        val flags = raw[p++].toInt() and 0xff
        val hasIndex = flags and 0x80 != 0
        val hasCrc32c = flags and 0x40 != 0
        val sizeBytes = flags and 0x07
        require(sizeBytes in 1..4) { "TON BoC size width $sizeBytes" }
        val offBytes = raw[p++].toInt() and 0xff
        require(offBytes in 1..8) { "TON BoC offset width $offBytes" }
        fun readInt(width: Int): Long {
            require(p + width <= raw.size) { "TON BoC truncated" }
            var value = 0L
            repeat(width) { value = (value shl 8) or (raw[p++].toInt() and 0xff).toLong() }
            return value
        }
        val cellCount = readInt(sizeBytes)
        val rootCount = readInt(sizeBytes)
        val absentCount = readInt(sizeBytes)
        require(cellCount in 1..100_000) { "TON BoC cell count $cellCount" }
        require(rootCount == 1L) { "TON BoC root count $rootCount, expected 1" }
        require(absentCount == 0L) { "TON BoC absent cells not supported" }
        readInt(offBytes) // total cell-data size; bounds-checked by parsing below
        val rootIndex = readInt(sizeBytes)
        require(rootIndex in 0 until cellCount) { "TON BoC root index $rootIndex" }
        if (hasIndex) {
            // Index entries are offBytes each; skip them —
            // cells are parsed sequentially regardless.
            val indexBytes = cellCount * offBytes
            require(p + indexBytes <= raw.size) { "TON BoC index truncated" }
            p += indexBytes.toInt()
        }
        val dataEnd = if (hasCrc32c) raw.size - 4 else raw.size
        require(dataEnd >= p) { "TON BoC truncated before cells" }

        // First pass: descriptors + data + ref indexes.
        data class RawCell(val bits: BooleanArray, val refIndexes: List<Int>)
        val rawCells = ArrayList<RawCell>(cellCount.toInt())
        repeat(cellCount.toInt()) {
            require(p + 2 <= dataEnd) { "TON BoC cell descriptor truncated" }
            val d1 = raw[p++].toInt() and 0xff
            val d2 = raw[p++].toInt() and 0xff
            val refCount = d1 and 0x07
            require(d1 and 0x08 == 0) { "TON exotic cell refused" }
            require(d1 ushr 5 == 0) { "TON levelled cell refused" }
            val storedLen = (d2 + 1) / 2
            require(p + storedLen + refCount * sizeBytes <= dataEnd) {
                "TON BoC cell data truncated"
            }
            val stored = raw.copyOfRange(p, p + storedLen)
            p += storedLen
            val bitCount = if (d2 % 2 == 0) {
                storedLen * 8
            } else {
                // Partial last byte: lowest set bit is the
                // completion tag; data bits precede it.
                require(storedLen > 0) { "TON BoC partial cell with no data" }
                val last = stored[storedLen - 1].toInt() and 0xff
                require(last != 0) { "TON BoC completion tag missing" }
                val trailingZeros = Integer.numberOfTrailingZeros(last)
                (storedLen - 1) * 8 + (7 - trailingZeros)
            }
            val bits = BooleanArray(bitCount) { i ->
                (stored[i / 8].toInt() ushr (7 - i % 8)) and 1 == 1
            }
            val refs = List(refCount) {
                val index = readInt(sizeBytes)
                require(index in 0 until cellCount) { "TON BoC ref index $index" }
                index.toInt()
            }
            rawCells += RawCell(bits, refs)
        }
        require(p == dataEnd) { "TON BoC has ${dataEnd - p} trailing byte(s)" }

        // Second pass: link, refusing reference cycles.
        val linked = arrayOfNulls<Cell>(rawCells.size)
        val visiting = BooleanArray(rawCells.size)
        fun link(index: Int): Cell {
            linked[index]?.let { return it }
            require(!visiting[index]) { "TON BoC reference cycle" }
            visiting[index] = true
            val rawCell = rawCells[index]
            val cell = Cell(rawCell.bits, rawCell.refIndexes.map { link(it) })
            visiting[index] = false
            linked[index] = cell
            return cell
        }
        return link(rootIndex.toInt())
    }
}

/** The proven shape of a signed TON external message. */
data class TonExternalMessage(
    val destHash: ByteArray,
    val hasStateInit: Boolean,
    val stateInitHash: ByteArray?,
    val codeHash: ByteArray?,
    val dataHash: ByteArray?,
) {
    // ByteArray fields: identity is the destination hash.
    override fun equals(other: Any?): Boolean =
        other is TonExternalMessage && destHash.contentEquals(other.destHash) &&
            hasStateInit == other.hasStateInit

    override fun hashCode(): Int = destHash.contentHashCode() * 31 + hasStateInit.hashCode()
}

object TonStateInitVerifier {

    /**
     * Parses [bocBase64] as an external-in message and
     * returns its proven shape. Throws on anything that is
     * not exactly: ext-in, empty source, addr_std workchain
     * 0 destination, optional ref state-init, ref body.
     */
    fun inspect(bocBase64: String): TonExternalMessage {
        val root = TonBoc.parseRoot(bocBase64)
        val reader = root.reader()
        require(reader.uint(2) == 2L) { "TON message is not external-in" }
        require(reader.uint(2) == 0L) { "TON external source is not addr_none" }
        require(reader.uint(2) == 2L) { "TON destination is not addr_std" }
        require(!reader.bit()) { "TON destination anycast refused" }
        require(reader.uint(8) == 0L) { "TON destination workchain is not 0" }
        val destHash = reader.bytes(32)
        val feeLen = reader.uint(4).toInt()
        reader.bytes(feeLen) // import fee (VarUInteger 16)
        val hasInit = reader.bit()
        var refIndex = 0
        var initCell: TonBoc.Cell? = null
        if (hasInit) {
            require(reader.bit()) { "TON state-init must be a ref (Either=1)" }
            require(refIndex < root.refs.size) { "TON state-init ref missing" }
            initCell = root.refs[refIndex++]
        }
        require(reader.bit()) { "TON message body must be a ref (Either=1)" }
        require(refIndex < root.refs.size) { "TON message body ref missing" }
        refIndex++
        require(refIndex == root.refs.size) { "TON message has unexpected refs" }
        require(reader.remaining == 0) { "TON message has trailing bits" }

        if (initCell == null) {
            return TonExternalMessage(destHash, false, null, null, null)
        }
        val initReader = initCell.reader()
        // StateInit header: split_depth 0, special 0, code 1,
        // data 1, library 0.
        require(initReader.uint(5) == 0b00110L) { "TON state-init header is not 00110" }
        require(initReader.remaining == 0) { "TON state-init has trailing bits" }
        require(initCell.refs.size == 2) { "TON state-init must ref [code, data]" }
        return TonExternalMessage(
            destHash = destHash,
            hasStateInit = true,
            stateInitHash = initCell.hash(),
            codeHash = initCell.refs[0].hash(),
            dataHash = initCell.refs[1].hash(),
        )
    }

    /**
     * The full seqno-0 check: [bocBase64] must be addressed
     * to [expectedDestHash], carry state-init exactly when
     * [expectStateInit], and a present state-init must hash
     * to the destination with [expectedCodeHash] /
     * [expectedDataHash] inside. Throws on any mismatch.
     */
    fun verify(
        bocBase64: String,
        expectedDestHash: ByteArray,
        expectStateInit: Boolean,
        expectedCodeHash: ByteArray,
        expectedDataHash: ByteArray,
    ): TonExternalMessage {
        val message = inspect(bocBase64)
        check(message.destHash.contentEquals(expectedDestHash)) {
            "TON message destination is not our wallet address"
        }
        check(message.hasStateInit == expectStateInit) {
            if (expectStateInit) {
                "TON seqno-0 message carries no state-init (wallet would never deploy)"
            } else {
                "TON message carries an unexpected state-init"
            }
        }
        if (message.hasStateInit) {
            // SA-06: missing hash fails the same authored
            // check, never an NPE masking the mismatch.
            check(message.stateInitHash?.contentEquals(expectedDestHash) == true) {
                "TON state-init does not hash to the destination address"
            }
            // SA-06: missing hash fails the same authored
            // check, never an NPE masking the mismatch.
            check(message.codeHash?.contentEquals(expectedCodeHash) == true) {
                "TON state-init code is not the expected wallet contract"
            }
            // SA-06: missing hash fails the same authored
            // check, never an NPE masking the mismatch.
            check(message.dataHash?.contentEquals(expectedDataHash) == true) {
                "TON state-init data is not our initial wallet data"
            }
        }
        return message
    }

    /** [verify] specialised to a wallet [version] + [pubkey32] at [sequenceNumber]. */
    fun verifyForWallet(
        bocBase64: String,
        version: TonWalletVersion,
        pubkey32: ByteArray,
        sequenceNumber: Long,
    ): TonExternalMessage = verify(
        bocBase64 = bocBase64,
        expectedDestHash = TonWalletDerivation.stateInitHash(version, pubkey32),
        expectStateInit = sequenceNumber == 0L,
        expectedCodeHash = TonAddress.hex(TonWalletDerivation.codeHashHex(version)),
        expectedDataHash = TonWalletDerivation.dataCellHash(version, pubkey32),
    )
}
