package com.bawa.wallet.nonevm

import java.math.BigInteger
import java.util.Base64

/**
 * Executable-autoroutes: local TON cell builder.
 *
 * STON.fi execution needs a locally built swap forward
 * payload — a remote payload blob is never signed. This
 * builder writes ordinary cells only (no exotic/levelled),
 * with strict bounds: <=1023 bits, <=4 refs per cell.
 * Addresses are checksum-validated (friendly) or raw
 * workchain-0, and encoded addr_std with no anycast.
 * BoC serialisation is the canonical single-root form
 * (magic, no index, no CRC) WalletCore's customPayload
 * accepts as a one-cell body.
 */
object TonCells {

    class Builder {
        private val bits = ArrayList<Boolean>()
        private val refs = ArrayList<TonBoc.Cell>()

        fun bit(value: Boolean): Builder {
            bits += value
            return this
        }

        fun uint(value: Long, width: Int): Builder {
            require(width in 1..64) { "TON uint width $width" }
            require(value >= 0) { "TON uint negative" }
            for (i in width - 1 downTo 0) {
                bits += (value ushr i) and 1L == 1L
            }
            return this
        }

        fun uint(value: BigInteger, width: Int): Builder {
            require(width in 1..256) { "TON uint width $width" }
            require(value.signum() >= 0 && value.bitLength() <= width) {
                "TON uint overflow"
            }
            for (i in width - 1 downTo 0) bits += value.testBit(i)
            return this
        }

        /** VarUInteger 16 (coins): 4-bit byte length + bytes. */
        fun coins(amount: BigInteger): Builder {
            require(amount.signum() >= 0) { "TON coins negative" }
            if (amount.signum() == 0) return uint(0, 4)
            val bytes = amount.toByteArray()
                .let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
            require(bytes.size <= 15) { "TON coins too large" }
            uint(bytes.size.toLong(), 4)
            for (b in bytes) uint((b.toInt() and 0xff).toLong(), 8)
            return this
        }

        /** addr_std, no anycast, workchain 0. */
        fun address(address: String): Builder {
            val hash = addressHash(address)
                ?: throw IllegalArgumentException("invalid TON address")
            uint(2, 2)
            bit(false)
            uint(0, 8)
            for (b in hash) uint((b.toInt() and 0xff).toLong(), 8)
            return this
        }

        /** addr_none. */
        fun addressNone(): Builder = uint(0, 2)

        fun maybeRef(cell: TonBoc.Cell?): Builder {
            bit(cell != null)
            if (cell != null) refs += cell
            return this
        }

        fun ref(cell: TonBoc.Cell): Builder {
            refs += cell
            return this
        }

        fun build(): TonBoc.Cell {
            require(bits.size <= 1023) { "TON cell bits ${bits.size}" }
            require(refs.size <= 4) { "TON cell refs ${refs.size}" }
            return TonBoc.Cell(bits.toBooleanArray(), refs.toList())
        }
    }

    /** 32-byte hash of a friendly (checksum-checked) or
     *  raw 0:hex address; null when invalid/testnet. */
    fun addressHash(address: String): ByteArray? {
        val text = address.trim()
        TonAddress.decodeUserFriendly(text)?.let { (flag, workchain, hash) ->
            if (workchain != 0) return null
            if (flag != TonAddress.FLAG_BOUNCEABLE &&
                flag != TonAddress.FLAG_NON_BOUNCEABLE
            ) return null
            return hash
        }
        if (text.startsWith("0:") && text.length == 66) {
            return runCatching { TonAddress.hex(text.substring(2)) }
                .getOrNull()
        }
        return null
    }

    fun sameAddress(a: String, b: String): Boolean {
        val ha = addressHash(a) ?: return false
        val hb = addressHash(b) ?: return false
        return ha.contentEquals(hb)
    }

    /** Canonical BoC (base64) for one root cell tree. */
    fun bocBase64(root: TonBoc.Cell): String =
        Base64.getEncoder().encodeToString(boc(root))

    fun boc(root: TonBoc.Cell): ByteArray {
        // Flatten in BFS order so ref indexes follow the
        // root-first layout parsers expect.
        val cells = ArrayList<TonBoc.Cell>()
        val index = HashMap<TonBoc.Cell, Int>()
        val queue = ArrayDeque<TonBoc.Cell>()
        queue += root
        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            if (cell in index) continue
            index[cell] = cells.size
            cells += cell
            queue += cell.refs
        }
        require(cells.size < 256) { "TON BoC too many cells" }
        val body = ArrayList<Byte>()
        for (cell in cells) {
            val stored = storedBytes(cell.bits)
            body += cell.refs.size.toByte()
            body += ((cell.bits.size + 7) / 8 + cell.bits.size / 8).toByte()
            body += stored.toList()
            for (ref in cell.refs) body += index.getValue(ref).toByte()
        }
        require(body.size < 65_536) { "TON BoC body too large" }
        val header = byteArrayOf(
            0xb5.toByte(), 0xee.toByte(), 0x9c.toByte(), 0x72,
            0x01, // size_bytes=1, no index/crc
            0x02, // off_bytes=2
            cells.size.toByte(),
            0x01, // roots
            0x00, // absent
            (body.size ushr 8).toByte(), body.size.toByte(),
            0x00, // root index
        )
        return header + body.toByteArray()
    }

    private fun storedBytes(bits: BooleanArray): ByteArray {
        val out = ByteArray((bits.size + 7) / 8)
        for (i in bits.indices) {
            if (bits[i]) {
                out[i / 8] =
                    (out[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
            }
        }
        if (bits.size % 8 != 0) {
            out[bits.size / 8] =
                (out[bits.size / 8].toInt() or
                    (1 shl (7 - bits.size % 8))).toByte()
        }
        return out
    }

    // ---- reader helpers (decode-back verification) ----

    fun TonBoc.BitReader.coins(): BigInteger {
        val len = uint(4).toInt()
        if (len == 0) return BigInteger.ZERO
        return BigInteger(1, bytes(len))
    }

    /** addr_std hash, or null for addr_none. Throws on
     *  any other address form. */
    fun TonBoc.BitReader.addressHashOrNull(): ByteArray? =
        when (val kind = uint(2)) {
            0L -> null
            2L -> {
                require(!bit()) { "TON anycast refused" }
                require(uint(8) == 0L) { "TON workchain is not 0" }
                bytes(32)
            }
            else -> throw IllegalArgumentException(
                "TON address kind $kind refused",
            )
        }
}
