package pl.ballistics.app.data

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/**
 * Reads single tiles from a PMTiles v3 archive on the phone (https://github.com/protomaps/PMTiles).
 * MapLibre draws the offline packs itself; this is for the app's own use of the terrain pack:
 * ground heights for the shot angle and altitude without a network.
 */
class PmTiles(file: File) : Closeable {
    private val raf = RandomAccessFile(file, "r")
    private val header: Header
    private val root: List<Entry>

    class Header(
        val rootOffset: Long,
        val rootLength: Long,
        val leafOffset: Long,
        val tileDataOffset: Long,
        val internalCompression: Int,
        val tileCompression: Int,
        val tileType: Int,
        val minZoom: Int,
        val maxZoom: Int,
    )

    class Entry(val tileId: Long, val offset: Long, val length: Int, val runLength: Int)

    init {
        val h = read(0, 127)
        if (String(h, 0, 7, Charsets.US_ASCII) != "PMTiles" || h[7].toInt() != 3) {
            raf.close()
            throw IOException("Not a PMTiles v3 file")
        }
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        header = Header(
            rootOffset = b.getLong(8),
            rootLength = b.getLong(16),
            leafOffset = b.getLong(40),
            tileDataOffset = b.getLong(56),
            internalCompression = h[97].toInt(),
            tileCompression = h[98].toInt(),
            tileType = h[99].toInt(),
            minZoom = h[100].toInt() and 0xff,
            maxZoom = h[101].toInt() and 0xff,
        )
        root = directory(header.rootOffset, header.rootLength.toInt())
    }

    val maxZoom get() = header.maxZoom

    /** The tile's bytes, uncompressed; null where the archive has no such tile. */
    @Synchronized
    fun tile(z: Int, x: Int, y: Int): ByteArray? {
        val id = tileId(z, x, y)
        var entries = root
        repeat(4) { // the spec allows at most three levels of leaf directories
            val e = find(entries, id) ?: return null
            if (e.runLength > 0) {
                val data = read(header.tileDataOffset + e.offset, e.length)
                return decompress(data, header.tileCompression)
            }
            entries = directory(header.leafOffset + e.offset, e.length)
        }
        return null
    }

    override fun close() = raf.close()

    private fun read(offset: Long, length: Int): ByteArray {
        val out = ByteArray(length)
        raf.seek(offset)
        raf.readFully(out)
        return out
    }

    private fun directory(offset: Long, length: Int): List<Entry> {
        val buf = decompress(read(offset, length), header.internalCompression)
        var pos = 0
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val b = buf[pos++].toInt() and 0xff
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
        }
        val n = varint().toInt()
        val ids = LongArray(n)
        var last = 0L
        for (i in 0 until n) { last += varint(); ids[i] = last }
        val runs = IntArray(n) { varint().toInt() }
        val lengths = IntArray(n) { varint().toInt() }
        val offsets = LongArray(n)
        for (i in 0 until n) {
            val v = varint()
            offsets[i] = if (i > 0 && v == 0L) offsets[i - 1] + lengths[i - 1] else v - 1
        }
        return List(n) { Entry(ids[it], offsets[it], lengths[it], runs[it]) }
    }

    companion object {
        private const val COMPRESSION_GZIP = 2

        private fun decompress(data: ByteArray, compression: Int): ByteArray =
            if (compression == COMPRESSION_GZIP) GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() } else data

        /** The entry holding [id]: the tile run that covers it, or the leaf directory it lies in. */
        fun find(entries: List<Entry>, id: Long): Entry? {
            var lo = 0
            var hi = entries.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val c = id.compareTo(entries[mid].tileId)
                when {
                    c > 0 -> lo = mid + 1
                    c < 0 -> hi = mid - 1
                    else -> return entries[mid]
                }
            }
            if (hi >= 0) {
                val e = entries[hi]
                if (e.runLength == 0 || id - e.tileId < e.runLength) return e
            }
            return null
        }

        /** The tile's position on the Hilbert curve, counted over all lower zoom levels first. */
        fun tileId(z: Int, x: Int, y: Int): Long {
            var acc = ((1L shl (z * 2)) - 1) / 3
            var tx = x.toLong()
            var ty = y.toLong()
            for (a in z - 1 downTo 0) {
                val s = 1L shl a
                val rx = if (tx and s != 0L) s else 0L
                val ry = if (ty and s != 0L) s else 0L
                acc += ((3 * rx) xor ry) shl a
                if (ry == 0L) {
                    if (rx != 0L) {
                        tx = s - 1 - tx
                        ty = s - 1 - ty
                    }
                    val t = tx; tx = ty; ty = t
                }
            }
            return acc
        }
    }
}
