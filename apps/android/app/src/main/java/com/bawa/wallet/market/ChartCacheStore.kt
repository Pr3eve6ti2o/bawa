package com.bawa.wallet.market

import java.io.File
import java.math.BigDecimal
import java.security.MessageDigest

/**
 * Batch 1 (minor12h, audit A): the persistent chart cache.
 *
 * Series/side memory used to be in-memory only, so process
 * death, a range flip after relaunch, or the next token
 * re-burned the shared keyless budget from zero — on a
 * CGNAT IP that is exactly how a chart page rate-limits
 * itself. This store keeps the last series per identity +
 * range (and the working GT side per pool) on disk under
 * the app's private files dir.
 *
 * Privacy shape: the file name is the SHA-256 of the cache
 * key (which contains a contract/mint), never the key
 * itself; the body is timestamps + prices only. No wallet
 * address, no account data. Bounded: at most [MAX_ENTRIES]
 * files, oldest pruned on write. Every operation is
 * best-effort — a cache failure is a cache miss, never a
 * chart failure.
 */
class ChartCacheStore(private val dir: File) {

    /** One stored series: fetch-start millis + points/candles. */
    data class Entry(
        val atMillis: Long,
        val points: List<ChartPoint>,
        val candles: List<Candle>,
    )

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.txt")
    }

    fun get(key: String): Entry? = runCatching {
        val file = fileFor(key)
        if (!file.isFile) return null
        val lines = file.readText(Charsets.UTF_8).lineSequence()
            .filter { it.isNotBlank() }.toList()
        if (lines.size < 2) return null
        val at = lines[0].toLongOrNull() ?: return null
        val points = mutableListOf<ChartPoint>()
        val candles = mutableListOf<Candle>()
        for (line in lines.drop(1)) {
            val cells = line.split(',')
            if (cells.size < 2) continue
            val ts = cells[0].toLongOrNull() ?: continue
            if (cells.size >= 6) {
                val o = cells[1].toBigDecimalOrNull() ?: continue
                val h = cells[2].toBigDecimalOrNull() ?: continue
                val l = cells[3].toBigDecimalOrNull() ?: continue
                val c = cells[4].toBigDecimalOrNull() ?: continue
                val v = cells[5].takeIf { it.isNotEmpty() }
                    ?.toBigDecimalOrNull()
                candles += Candle(ts, o, h, l, c, v)
                points += ChartPoint(ts, c)
            } else {
                val close = cells[1].toBigDecimalOrNull() ?: continue
                points += ChartPoint(ts, close)
            }
        }
        if (points.isEmpty()) null else Entry(at, points, candles)
    }.getOrNull()

    fun put(key: String, atMillis: Long, points: List<ChartPoint>, candles: List<Candle>) {
        if (points.isEmpty() && candles.isEmpty()) return
        runCatching {
            dir.mkdirs()
            val body = buildString {
                append(atMillis).append('\n')
                if (candles.isNotEmpty()) {
                    for (candle in candles) {
                        append(candle.epochSeconds).append(',')
                            .append(candle.open.toPlainString()).append(',')
                            .append(candle.high.toPlainString()).append(',')
                            .append(candle.low.toPlainString()).append(',')
                            .append(candle.close.toPlainString()).append(',')
                            .append(candle.volume?.toPlainString() ?: "")
                            .append('\n')
                    }
                } else {
                    for (point in points) {
                        append(point.epochSeconds).append(',')
                            .append(point.close.toPlainString()).append('\n')
                    }
                }
            }
            val file = fileFor(key)
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeText(body, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(body, Charsets.UTF_8)
                tmp.delete()
            }
            prune()
        }
    }

    /** The remembered working GT side for one pool, if any. */
    fun getSide(poolKey: String): String? = runCatching {
        val file = fileFor("side:$poolKey")
        if (!file.isFile) return null
        file.readText(Charsets.UTF_8).trim()
            .takeIf { it == "base" || it == "quote" }
    }.getOrNull()

    fun putSide(poolKey: String, side: String) {
        if (side != "base" && side != "quote") return
        runCatching {
            dir.mkdirs()
            fileFor("side:$poolKey").writeText(side, Charsets.UTF_8)
            prune()
        }
    }

    private fun prune() {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?: return
        if (files.size <= MAX_ENTRIES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_ENTRIES)
            .forEach { runCatching { it.delete() } }
    }

    companion object {
        const val MAX_ENTRIES: Int = 96
    }
}

private fun String.toBigDecimalOrNull(): BigDecimal? =
    runCatching { BigDecimal(this) }.getOrNull()
