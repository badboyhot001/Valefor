package io.valefor.data

import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Pone la fecha de creación dentro de un MP4 (caja moov/mvhd). Android calcula la "fecha de captura" de un
 * vídeo leyendo esa caja e ignora la que se le pasa al guardarlo; los vídeos de Instagram la traen a cero,
 * y entonces algunas galerías los mandan a 1970. Sin dependencias de Android: se prueba en JVM.
 */
object Mp4Dates {
    /** Segundos entre 1904-01-01 (época del MP4) y 1970-01-01. */
    private const val EPOCH_1904 = 2_082_844_800L

    private data class Box(val type: String, val start: Long, val content: Long, val end: Long)

    /**
     * True si encontró y escribió la fecha. No cambia el tamaño del archivo. [ch] se lee y [writer] se escribe
     * (pueden ser el mismo canal; en Android van separados porque salen del mismo descriptor).
     */
    fun stamp(ch: FileChannel, writer: FileChannel, unixSeconds: Long): Boolean {
        val moov = find(ch, 0, ch.size(), "moov") ?: return false
        val mvhd = find(ch, moov.content, moov.end, "mvhd") ?: return false
        val version = read(ch, mvhd.content, 1)?.get()?.toInt() ?: return false
        val t = unixSeconds + EPOCH_1904
        val at = mvhd.content + 4 // versión (1) + flags (3)
        val buf = if (version == 1) {
            ByteBuffer.allocate(16).putLong(t).putLong(t)
        } else {
            ByteBuffer.allocate(8).putInt(t.toInt()).putInt(t.toInt())
        }
        buf.flip()
        if (at + buf.remaining() > mvhd.end) return false
        writer.write(buf, at)
        return true
    }

    private fun find(ch: FileChannel, from: Long, to: Long, type: String): Box? {
        var pos = from
        while (pos + 8 <= to) {
            val head = read(ch, pos, 16) ?: return null
            var size = head.int.toLong() and 0xFFFFFFFFL
            val name = ByteArray(4).also { head.get(it) }.toString(Charsets.ISO_8859_1)
            var header = 8L
            when (size) {
                1L -> {
                    if (head.remaining() < 8) return null
                    size = head.long
                    header = 16
                }
                0L -> size = to - pos
            }
            if (size < header) return null
            val box = Box(name, pos, pos + header, minOf(pos + size, to))
            if (name == type) return box
            pos += size
        }
        return null
    }

    private fun read(ch: FileChannel, at: Long, n: Int): ByteBuffer? {
        val buf = ByteBuffer.allocate(n)
        val got = ch.read(buf, at)
        if (got <= 0) return null
        buf.flip()
        return buf
    }
}
