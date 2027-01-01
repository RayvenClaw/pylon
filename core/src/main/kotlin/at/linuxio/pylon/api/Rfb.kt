package at.linuxio.pylon.api

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** The picture of a remote screen: [pixels] row by row, as 0xAARRGGBB. */
class Screen(val width: Int, val height: Int) {
    val pixels = IntArray(width * height) { BLACK }

    fun fill(x: Int, y: Int, w: Int, h: Int, colour: Int) {
        for (row in y until y + h) pixels.fill(colour, row * width + x, row * width + x + w)
    }

    fun copy(fromX: Int, fromY: Int, x: Int, y: Int, w: Int, h: Int) {
        // from the side that is not written over before it is read
        val rows = if (fromY < y) (h - 1 downTo 0) else (0 until h)
        for (row in rows) {
            val from = (fromY + row) * width + fromX
            pixels.copyInto(pixels, (y + row) * width + x, from, from + w)
        }
    }

    private companion object {
        const val BLACK = 0xff000000.toInt()
    }
}

/**
 * The client of the remote framebuffer protocol (RFC 6143), as far as the screens of Proxmox need it. [run] reads until
 * the connection ends and blocks; [key] and [pointer] may be called from anywhere.
 */
class Rfb(
    input: InputStream,
    private val write: (ByteArray) -> Unit,
    private val password: String,
    private val changed: (Screen) -> Unit,
    private val copied: (String) -> Unit = {},
) {
    private val source = DataInputStream(BufferedInputStream(input, 1 shl 16))
    private val inflater = Inflater()
    @Volatile var screen: Screen? = null
        private set
    var name = ""
        private set

    private inline fun message(build: DataOutputStream.() -> Unit) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).build()
        write(bytes.toByteArray())
    }

    fun run() {
        greet()
        request(incremental = false)
        while (true) {
            val kind = source.read()
            if (kind < 0) return
            when (kind) {
                0 -> update()
                1 -> { // a colour map, which there is none of in true colour
                    source.skipFully(3)
                    source.skipFully(source.readUnsignedShort() * 6)
                }
                2 -> Unit // a bell
                3 -> {
                    source.skipFully(3)
                    copied(String(bytes(length()), Charsets.ISO_8859_1))
                }
                else -> throw IOException("The screen said something unknown ($kind)")
            }
        }
    }

    private fun greet() {
        val version = String(bytes(12), Charsets.US_ASCII)
        if (!version.startsWith("RFB ")) throw IOException("This is not a screen")
        write("RFB 003.008\n".toByteArray())
        val count = source.readUnsignedByte()
        if (count == 0) throw IOException(reason())
        val offered = bytes(count).map { it.toInt() and 0xff }
        val security = listOf(2, 1).firstOrNull { it in offered } ?: throw IOException("No known way to sign in to this screen")
        write(byteArrayOf(security.toByte()))
        if (security == 2) write(answer(password, bytes(16)))
        if (source.readInt() != 0) throw IOException(reason())
        write(byteArrayOf(1)) // others may look on
        val width = source.readUnsignedShort()
        val height = source.readUnsignedShort()
        source.skipFully(16)
        name = String(bytes(length()), Charsets.UTF_8)
        screen = Screen(width, height)
        // 32 bits, of which 24 count, little end first: red at 16, green at 8, blue at 0
        message {
            writeByte(0); writeByte(0); writeShort(0)
            writeByte(32); writeByte(24); writeByte(0); writeByte(1)
            writeShort(255); writeShort(255); writeShort(255)
            writeByte(16); writeByte(8); writeByte(0)
            writeByte(0); writeShort(0)
        }
        val encodings = intArrayOf(ZRLE, HEXTILE, COPY, RAW, NEW_SIZE, LAST)
        message {
            writeByte(2); writeByte(0); writeShort(encodings.size)
            encodings.forEach(::writeInt)
        }
    }

    private fun reason() = String(bytes(length()), Charsets.UTF_8)

    private fun length(): Int = source.readInt().also { if (it < 0 || it > 1 shl 24) throw IOException("The screen sends nonsense") }

    private fun bytes(n: Int) = ByteArray(n).also { source.readFully(it) }

    private fun DataInputStream.skipFully(n: Int) {
        readFully(ByteArray(n))
    }

    private fun request(incremental: Boolean) {
        val s = screen ?: return
        message {
            writeByte(3); writeByte(if (incremental) 1 else 0)
            writeShort(0); writeShort(0); writeShort(s.width); writeShort(s.height)
        }
    }

    private fun update() {
        source.skipFully(1)
        val count = source.readUnsignedShort()
        var anew = false
        for (i in 0 until count) {
            val x = source.readUnsignedShort()
            val y = source.readUnsignedShort()
            val w = source.readUnsignedShort()
            val h = source.readUnsignedShort()
            val encoding = source.readInt()
            var s = screen ?: return
            if (encoding == LAST) break
            if (encoding == NEW_SIZE) {
                s = Screen(w, h)
                screen = s
                anew = true
                continue
            }
            if (x + w > s.width || y + h > s.height) throw IOException("The screen sends a picture that does not fit")
            when (encoding) {
                RAW -> raw(s, x, y, w, h, source)
                COPY -> s.copy(source.readUnsignedShort(), source.readUnsignedShort(), x, y, w, h)
                HEXTILE -> hextile(s, x, y, w, h)
                ZRLE -> zrle(s, x, y, w, h)
                else -> throw IOException("Unknown kind of picture ($encoding)")
            }
        }
        screen?.let(changed)
        request(incremental = !anew)
    }

    /** Four bytes: blue, green, red, nothing. */
    private fun pixel(from: DataInputStream): Int {
        val v = Integer.reverseBytes(from.readInt())
        return v or (0xff shl 24)
    }

    /** Three bytes of the same. */
    private fun short(from: DataInputStream): Int {
        val b = from.readUnsignedByte()
        val g = from.readUnsignedByte()
        val r = from.readUnsignedByte()
        return (0xff shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun raw(s: Screen, x: Int, y: Int, w: Int, h: Int, from: DataInputStream) {
        val line = ByteArray(w * 4)
        for (row in y until y + h) {
            from.readFully(line)
            var at = row * s.width + x
            for (i in 0 until w * 4 step 4) {
                s.pixels[at++] = (0xff shl 24) or (line[i].toInt() and 0xff) or
                    ((line[i + 1].toInt() and 0xff) shl 8) or ((line[i + 2].toInt() and 0xff) shl 16)
            }
        }
    }

    private fun hextile(s: Screen, x: Int, y: Int, w: Int, h: Int) {
        var ground = 0
        var ink = 0
        for (ty in y until y + h step 16) for (tx in x until x + w step 16) {
            val tw = minOf(16, x + w - tx)
            val th = minOf(16, y + h - ty)
            val mask = source.readUnsignedByte()
            if (mask and 1 != 0) {
                raw(s, tx, ty, tw, th, source)
                continue
            }
            if (mask and 2 != 0) ground = pixel(source)
            s.fill(tx, ty, tw, th, ground)
            if (mask and 4 != 0) ink = pixel(source)
            if (mask and 8 == 0) continue
            repeat(source.readUnsignedByte()) {
                val colour = if (mask and 16 != 0) pixel(source) else ink
                val at = source.readUnsignedByte()
                val size = source.readUnsignedByte()
                val px = at shr 4
                val py = at and 15
                s.fill(tx + px, ty + py, minOf((size shr 4) + 1, tw - px).coerceAtLeast(0), minOf((size and 15) + 1, th - py).coerceAtLeast(0), colour)
            }
        }
    }

    private fun zrle(s: Screen, x: Int, y: Int, w: Int, h: Int) {
        inflater.setInput(bytes(length()))
        // one stream for the whole connection: what is taken out of it must be taken out in order
        val unpacked = ByteArrayOutputStream(w * h)
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = inflater.inflate(buffer)
            if (n > 0) unpacked.write(buffer, 0, n) else if (inflater.needsInput() || inflater.finished()) break
            else if (inflater.needsDictionary()) throw IOException("The screen sends nonsense")
        }
        val from = DataInputStream(unpacked.toByteArray().inputStream())
        for (ty in y until y + h step 64) for (tx in x until x + w step 64) {
            tile(s, from, tx, ty, minOf(64, x + w - tx), minOf(64, y + h - ty))
        }
    }

    private fun tile(s: Screen, from: DataInputStream, x: Int, y: Int, w: Int, h: Int) {
        val kind = from.readUnsignedByte()
        fun set(i: Int, colour: Int) {
            s.pixels[(y + i / w) * s.width + x + i % w] = colour
        }
        fun run(): Int {
            var length = 1
            do {
                val b = from.readUnsignedByte()
                length += b
            } while (b == 255)
            return length
        }
        when {
            kind == 0 -> for (i in 0 until w * h) set(i, short(from))
            kind == 1 -> s.fill(x, y, w, h, short(from))
            kind <= 16 -> {
                val palette = IntArray(kind) { short(from) }
                val bits = if (kind == 2) 1 else if (kind <= 4) 2 else 4
                for (row in 0 until h) {
                    var held = 0
                    var left = 0
                    for (column in 0 until w) {
                        if (left == 0) {
                            held = from.readUnsignedByte()
                            left = 8
                        }
                        left -= bits
                        set(row * w + column, palette.getOrElse((held shr left) and ((1 shl bits) - 1)) { 0 })
                    }
                }
            }
            kind == 128 -> {
                var i = 0
                while (i < w * h) {
                    val colour = short(from)
                    repeat(minOf(run(), w * h - i)) { set(i++, colour) }
                }
            }
            kind >= 130 -> {
                val palette = IntArray(kind - 128) { short(from) }
                var i = 0
                while (i < w * h) {
                    val index = from.readUnsignedByte()
                    val colour = palette.getOrElse(index and 127) { 0 }
                    val length = if (index and 128 != 0) run() else 1
                    repeat(minOf(length, w * h - i)) { set(i++, colour) }
                }
            }
            else -> throw IOException("The screen sends nonsense")
        }
    }

    /** A key by its X11 keysym. */
    fun key(keysym: Int, down: Boolean) = message {
        writeByte(4); writeByte(if (down) 1 else 0); writeShort(0); writeInt(keysym)
    }

    fun press(keysym: Int) {
        key(keysym, true)
        key(keysym, false)
    }

    /** [buttons]: 1 left, 2 middle, 4 right, 8 wheel up, 16 wheel down. */
    fun pointer(x: Int, y: Int, buttons: Int) {
        val s = screen ?: return
        message {
            writeByte(5); writeByte(buttons)
            writeShort(x.coerceIn(0, s.width - 1)); writeShort(y.coerceIn(0, s.height - 1))
        }
    }

    companion object {
        private const val RAW = 0
        private const val COPY = 1
        private const val HEXTILE = 5
        private const val ZRLE = 16
        private const val NEW_SIZE = -223
        private const val LAST = -224

        /** The keysym of a character: Latin-1 is itself, all else is its number in Unicode, marked. */
        fun keysym(codePoint: Int): Int = when (codePoint) {
            '\n'.code -> 0xff0d
            '\t'.code -> 0xff09
            8 -> 0xff08
            in 0x20..0x7e, in 0xa0..0xff -> codePoint
            else -> 0x01000000 or codePoint
        }

        /** DES of the server's 16 bytes; the key is the password, with each byte read from its other end. */
        fun answer(password: String, challenge: ByteArray): ByteArray {
            val key = password.toByteArray(Charsets.ISO_8859_1).copyOf(8)
            for (i in key.indices) key[i] = (Integer.reverse(key[i].toInt()) ushr 24).toByte()
            val cipher = Cipher.getInstance("DES/ECB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "DES"))
            return cipher.doFinal(challenge)
        }
    }
}
