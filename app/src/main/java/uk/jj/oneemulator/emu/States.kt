package uk.jj.oneemulator.emu

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Saved moments on disk. A PSP's is 75 MB and a Dreamcast's 38, mostly empty memory, so they're squeezed quickly before
 * they're written: a mark, the full size, then the data.
 */
object States {
    private val MARK = "OES1".toByteArray()

    fun pack(raw: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_SPEED, true)
        try {
            d.setInput(raw); d.finish()
            val out = ByteArrayOutputStream(maxOf(raw.size / 6, 4096)); out.write(MARK); out.write(ByteBuffer.allocate(4).putInt(raw.size).array())
            val buf = ByteArray(1 shl 16); while (!d.finished()) out.write(buf, 0, d.deflate(buf))
            return out.toByteArray()
        } finally { d.end() }
    }

    /** The moment back at its full size, or null when the file is damaged or cut short. */
    fun unpack(b: ByteArray): ByteArray? {
        if (b.size < 8 || !b.copyOf(4).contentEquals(MARK)) return null
        val n = ByteBuffer.wrap(b, 4, 4).int; if (n <= 0 || n > 512 shl 20) return null
        val i = Inflater(true)
        return try {
            i.setInput(b, 8, b.size - 8); val out = ByteArray(n); var at = 0
            while (at < n && !i.finished()) { val r = i.inflate(out, at, n - at); if (r == 0 && (i.needsInput() || i.needsDictionary())) break; at += r }
            if (at == n) out else null
        } catch (_: Exception) { null } finally { i.end() }
    }
}
