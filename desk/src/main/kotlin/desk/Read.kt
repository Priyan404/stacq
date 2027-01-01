package desk

import com.stacq.ptu.data.Bit
import com.stacq.ptu.data.Sheet
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition

private class Word(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float, val row: Int = -1)

/** Words that belong together become one piece of text; a wide gap means the next column. */
private fun bits(words: List<Word>, gap: Float): List<Bit> {
    val out = mutableListOf<MutableList<Word>>()
    for (w in words) {
        val before = out.lastOrNull()?.last()
        val tall = maxOf(w.bottom - w.top, before?.let { it.bottom - it.top } ?: 0f)
        val same = before != null && before.row == w.row && minOf(before.bottom, w.bottom) - maxOf(before.top, w.top) > 0.3f * minOf(before.bottom - before.top, w.bottom - w.top)
        if (same && w.left - before!!.right in -tall..gap * tall) out.last() += w else out += mutableListOf(w)
    }
    return out.map { l -> Bit(l.joinToString(" ") { it.text }, l.minOf { it.left }, l.minOf { it.top }, l.maxOf { it.right }, l.maxOf { it.bottom }) }
}

/** The reader built into Windows, kept running between pages. */
class Reader(private val temp: File) {
    private inner class Helper {
        val script = File(temp, "read.ps1").also { f -> if (!f.exists()) f.writeBytes(Reader::class.java.getResourceAsStream("/read.ps1")!!.readBytes()) }
        val process: Process = ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.path).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val to: BufferedWriter = process.outputStream.bufferedWriter()
        val from: BufferedReader = process.inputStream.bufferedReader()
        val works = from.readLine() == "ready"

        fun ask(path: String): List<Word> {
            to.write(path); to.newLine(); to.flush()
            val words = mutableListOf<Word>()
            while (true) {
                val line = from.readLine() ?: throw IOException("The Windows text reader stopped.")
                if (line == ".") return words
                if (line.startsWith("!")) { println("  could not read a page: ${line.drop(1)}"); continue }
                val p = line.split('\t', limit = 6)
                if (p.size < 6) continue
                val (x, y, w, h) = p.subList(1, 5).map { it.toFloat() }
                words += Word(p[5], x, y, x + w, y + h, p[0].toInt())
            }
        }
    }

    private val free = LinkedBlockingQueue<Helper>()
    private val all = mutableListOf<Helper>()
    /** False when this Windows has no English reader; typed PDFs still work. */
    val works: Boolean

    init {
        repeat(2) { Helper().let { h -> all += h; if (h.works) free += h } }
        works = free.isNotEmpty()
        Runtime.getRuntime().addShutdownHook(Thread { all.forEach { it.process.destroy() } })
    }

    fun sheet(picture: BufferedImage): Sheet {
        if (!works) return Sheet(emptyList(), picture.width.toFloat(), picture.height.toFloat())
        val f = File.createTempFile("page", ".bmp", temp)
        val h = free.take()
        try {
            ImageIO.write(picture, "bmp", f)
            return Sheet(bits(h.ask(f.absolutePath), 1.1f), picture.width.toFloat(), picture.height.toFloat())
        } finally {
            free += h
            f.delete()
        }
    }

    /** A page of a PDF: its own text if it was typed, otherwise what can be read from its picture. */
    fun sheet(doc: PDDocument, page: Int): Sheet {
        if (!scanned(doc.getPage(page))) typed(doc, page)?.let { return it }
        return sheet(picture(doc, page, 1700))
    }

    /** Scanners often put bad text behind the picture, so a page that is one big picture is read afresh. */
    private fun scanned(page: PDPage): Boolean = try {
        val r = page.resources
        r != null && r.xObjectNames.any { n -> (r.getXObject(n) as? PDImageXObject)?.let { it.width > 900 && it.height > 900 } == true }
    } catch (_: IOException) {
        true
    }

    private fun typed(doc: PDDocument, page: Int): Sheet? {
        val words = mutableListOf<Word>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String, at: List<TextPosition>) {
                var from = 0
                fun put(to: Int) {
                    val some = at.subList(from, to).filter { it.unicode?.isNotBlank() == true }
                    if (some.isNotEmpty()) {
                        val size = some.maxOf { maxOf(it.heightDir, it.fontSizeInPt * 0.7f) }
                        words += Word(some.joinToString("") { it.unicode }, some.first().xDirAdj, some.first().yDirAdj - size, some.last().let { it.xDirAdj + it.widthDirAdj }, some.first().yDirAdj + size * 0.35f)
                    }
                }
                for (i in at.indices) if (at[i].unicode.isNullOrBlank()) { put(i); from = i + 1 }
                put(at.size)
            }
        }
        stripper.sortByPosition = true
        stripper.startPage = page + 1
        stripper.endPage = page + 1
        stripper.getText(doc)
        if (words.sumOf { w -> w.text.count(Char::isLetter) } < 40) return null
        val box = doc.getPage(page).cropBox
        val turned = doc.getPage(page).rotation % 180 != 0
        return Sheet(bits(words, 1f), if (turned) box.height else box.width, if (turned) box.width else box.height)
    }
}

fun picture(doc: PDDocument, page: Int, wide: Int): BufferedImage {
    val box = doc.getPage(page).cropBox
    val across = if (doc.getPage(page).rotation % 180 != 0) box.height else box.width
    val b = PDFRenderer(doc).apply { isSubsamplingAllowed = true }.renderImage(page, (wide / across).coerceAtMost(8f), ImageType.RGB)
    return if (b.height > 4000) b.getSubimage(0, 0, b.width, 4000) else b
}

/** A photo the right way up and no larger than the app would make it. */
fun photo(file: File): BufferedImage {
    val raw = ImageIO.read(file) ?: throw IOException("This picture format is not supported.")
    val scale = (1800f / maxOf(raw.width, raw.height)).coerceAtMost(1f)
    var now = raw
    // In halves, which keeps thin letters clear.
    while (now.width * 0.5f > raw.width * scale) now = resized(now, now.width / 2, now.height / 2)
    now = resized(now, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1))
    return when (turn(file)) { 3 -> rotated(now, 2); 6 -> rotated(now, 1); 8 -> rotated(now, 3); else -> now }
}

private fun resized(b: BufferedImage, w: Int, h: Int) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { to ->
    to.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        drawImage(b, 0, 0, w, h, Color.WHITE, null)
        dispose()
    }
}

/** Turned to the right by [quarters]. */
fun rotated(b: BufferedImage, quarters: Int): BufferedImage {
    if (quarters % 4 == 0) return b
    val side = quarters % 2 == 1
    val to = BufferedImage(if (side) b.height else b.width, if (side) b.width else b.height, BufferedImage.TYPE_INT_RGB)
    val t = AffineTransform()
    t.translate(to.width / 2.0, to.height / 2.0)
    t.quadrantRotate(quarters)
    t.translate(-b.width / 2.0, -b.height / 2.0)
    to.createGraphics().apply { drawImage(b, t, null); dispose() }
    return to
}

/** Which way the camera was held, from the photo's own notes. 1 is upright. */
private fun turn(file: File): Int = try {
    val b = file.inputStream().use { it.readNBytes(128 * 1024) }
    fun u(i: Int) = b[i].toInt() and 0xff
    var i = 2
    var found = 1
    if (u(0) == 0xff && u(1) == 0xd8) while (i + 4 < b.size && u(i) == 0xff && u(i + 1) != 0xda) {
        val size = u(i + 2) * 256 + u(i + 3)
        if (u(i + 1) == 0xe1 && String(b, i + 4, 4, Charsets.ISO_8859_1) == "Exif") {
            val t = i + 10
            val little = u(t) == 'I'.code
            fun n2(at: Int) = if (little) u(at) + u(at + 1) * 256 else u(at) * 256 + u(at + 1)
            fun n4(at: Int) = if (little) n2(at) + n2(at + 2) * 65536 else n2(at) * 65536 + n2(at + 2)
            val dir = t + n4(t + 4)
            for (k in 0 until n2(dir)) if (n2(dir + 2 + k * 12) == 0x0112) found = n2(dir + 2 + k * 12 + 8)
            break
        }
        i += 2 + size
    }
    found
} catch (_: IndexOutOfBoundsException) {
    1
}

fun jpeg(b: BufferedImage, to: File, quality: Float = 0.82f) {
    val w = ImageIO.getImageWritersByFormatName("jpeg").next()
    ImageIO.createImageOutputStream(to.also { it.delete() }).use { out ->
        w.output = out
        w.write(null, IIOImage(b, null, null), w.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality })
    }
    w.dispose()
}
