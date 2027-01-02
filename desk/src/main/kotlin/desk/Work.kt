package desk

import com.stacq.ptu.data.*
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.json.JSONObject

const val LIMIT = 25_000_000L

/** One page as it came in. [index] is its place in a PDF, or -1 for a photo, which may need [turn] quarters to stand upright. */
class Leaf(val file: File, val path: String, val index: Int, val sheet: Sheet?, val turn: Int, val sum: String)

/** One paper or set of notes on its way to Stacq. */
class Item(val id: Int, val leaves: List<Leaf>) {
    @Volatile var note: Boolean? = null
    @Volatile var subject = ""
    @Volatile var code = ""
    @Volatile var course = ""
    @Volatile var sem = 0
    @Volatile var type = ""
    @Volatile var year = 0
    /** The part of the subject that notes cover. */
    @Volatile var unit = ""
    /** Fields set by hand, which reading never changes. */
    val mine = mutableSetOf<String>()
    /** Fields taken from the name of the file or its folder. */
    @Volatile var guessed = setOf<String>()
    @Volatile var state = "new"
    @Volatile var problem = ""
    @Volatile var pdf: File? = null
    @Volatile var thumb: File? = null
    val questions: List<Question> by lazy { questions(leaves.take(12).map { it.sheet ?: Sheet(emptyList(), 1f, 1f) }) }
    val key get() = "${leaves[0].sum}:${leaves[0].index}"
    val name: String get() {
        val whole = leaves[0].path
        if (leaves[0].index < 0) return if (leaves.size == 1) whole else "$whole and ${leaves.size - 1} more"
        val of = leaves.first().index + 1
        return if (whole() != null) whole else if (leaves.size == 1) "$whole, page $of" else "$whole, pages $of to ${leaves.last().index + 1}"
    }
    /** The PDF this is, when it is all of one. */
    fun whole(): File? = leaves[0].takeIf { it.index == 0 && leaves.size == pages[it.sum] && leaves.all { l -> l.sum == it.sum } }?.file

    fun missing(): List<String> = buildList {
        if (note == null) add("note")
        if (subject.isBlank()) add("subject")
        if (course.isEmpty()) add("course")
        if (sem == 0 || course.isNotEmpty() && course != EVERYONE && sem > semesters(course)) add("sem")
        if (type.isEmpty()) add("type")
        if (note != true && year == 0) add("year")
    }

    companion object { val pages = java.util.concurrent.ConcurrentHashMap<String, Int>() }
}

/** Everything brought in so far. */
class Work(private val temp: File) {
    val inbox = File(temp, "in").apply { mkdirs() }
    private val built = File(temp, "out").apply { mkdirs() }
    private val kept = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), if (Place.local) "Stacq/tried.txt" else "Stacq/shared.txt")
    private val before: MutableSet<String> = java.util.Collections.synchronizedSet(if (kept.exists()) kept.readLines().toMutableSet() else mutableSetOf())
    private val reader by lazy { Reader(temp) }
    private val ids = AtomicInteger()
    private val hands = Executors.newFixedThreadPool(2) { Thread(it).apply { isDaemon = true } }
    private val order = Comparator<String> { a, b -> natural(a, b) }

    @Volatile var items = listOf<Item>(); private set
    @Volatile var skipped = listOf<Pair<String, String>>(); private set
    @Volatile var total = 0; private set
    val done = AtomicInteger()
    @Volatile var busy = false; private set
    private val sums = mutableSetOf<String>()

    /** What is on Stacq already. */
    @Volatile var there = listOf<Paper>()
    @Volatile var lists = mapOf<String, List<Triple<Int, String, String>>>()

    private fun skip(path: String, why: String) = synchronized(this) { skipped = skipped + (path to why) }

    /** What a list named stacq.json says about the files beside it. These are taken whole and as listed. */
    private val told = java.util.concurrent.ConcurrentHashMap<String, JSONObject>()

    fun read(all: List<Pair<File, String>>) {
        if (busy) return
        busy = true
        done.set(0)
        val (list, files) = all.partition { it.second.substringAfterLast('/').equals("stacq.json", true) }
        for ((f, path) in list) try {
            val o = JSONObject(f.readText())
            for (k in o.keySet()) told[path.dropLast("stacq.json".length) + k] = o.getJSONObject(k)
        } catch (_: org.json.JSONException) { skip(path, "This list cannot be read") }
        total = files.size
        Thread {
            try {
                val came = files.sortedWith(compareBy(order) { it.second }).map { (f, path) -> hands.submit<List<Leaf>> { try { open(f, path) } finally { done.incrementAndGet() } } }.map { it.get() }
                add(group(came.flatten()))
            } catch (e: Exception) {
                e.printStackTrace()
                skip("", "Reading stopped: ${e.message}")
            } finally {
                busy = false
            }
        }.apply { isDaemon = true }.start()
    }

    private fun open(f: File, path: String): List<Leaf> = try {
        val sum = MessageDigest.getInstance("SHA-256").let { d -> f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }; d.digest().joinToString("") { "%02x".format(it) } }
        when {
            !synchronized(sums) { sums.add(sum) } -> emptyList<Leaf>().also { skip(path, "The same file is already in this list") }
            path.endsWith(".pdf", true) -> pdf(f, path, sum)
            path.lowercase().matches(Regex(".*\\.(jpe?g|png|bmp|gif|webp)")) -> listOf(photo(f, path, sum))
            else -> emptyList<Leaf>().also { skip(path, if (path.endsWith(".heic", true)) "iPhone photo; save it as JPG first" else "Only PDFs and photos can be shared") }
        }
    } catch (_: InvalidPasswordException) {
        emptyList<Leaf>().also { skip(path, "Locked with a password") }
    } catch (e: Exception) {
        println("  $path: ${e.javaClass.simpleName}: ${e.message}")
        emptyList<Leaf>().also { skip(path, "Damaged, or a kind that cannot be opened") }
    }

    private fun pdf(f: File, path: String, sum: String): List<Leaf> = Loader.loadPDF(f).use { doc ->
        val n = doc.numberOfPages
        if (n == 0) throw IOException("no pages")
        Item.pages[sum] = n
        // Notes that are listed have nothing left to find out.
        if (told[path]?.optBoolean("note") == true) return (0 until n).map { Leaf(f, path, it, null, 0, sum) }
        val first = (0 until n.coerceAtMost(3)).map { reader.sheet(doc, it) }
        // Several papers are often scanned into one file; notes never need reading to the end.
        val far = if (first.any { cover(it).starts }) n.coerceAtMost(200) else 3
        (0 until n).map { i -> Leaf(f, path, i, first.getOrNull(i) ?: if (i < far) reader.sheet(doc, i) else null, 0, sum) }
    }

    private fun photo(f: File, path: String, sum: String): Leaf {
        val b = photo(f)
        // Upside down, a page still gives letters, but hardly any real words.
        fun much(s: Sheet) = s.bits.sumOf { x -> x.text.lowercase().split(Regex("[^a-z]+")).count { it in plainWords } }
        var best = reader.sheet(b)
        var turn = 0
        // A page photographed sideways reads as next to nothing.
        if (much(best) < 6) for (q in listOf(1, 3, 2)) reader.sheet(rotated(b, q)).let { if (much(it) > much(best) + 1) { best = it; turn = q } }
        return Leaf(f, path, -1, best, turn, sum)
    }

    private fun folder(path: String) = path.substringBeforeLast('/', "")

    /** Photos of one folder and pages of one PDF belong together until the next first page. */
    private fun group(leaves: List<Leaf>): List<Item> {
        val out = mutableListOf<MutableList<Leaf>>()
        for (l in leaves) {
            val last = out.lastOrNull()?.last()
            val on = last != null && (if (l.index >= 0) last.sum == l.sum else last.index < 0 && folder(last.path) == folder(l.path))
            if (on && (told.containsKey(l.path) || l.sheet?.let { cover(it).starts } != true)) out.last() += l else out += mutableListOf(l)
        }
        return out.map { l -> Item(ids.incrementAndGet(), l).also { i -> told[l[0].path]?.let { i.take(it) } } }
    }

    private fun Item.take(o: JSONObject) {
        note = o.getBoolean("note"); subject = o.getString("subject"); code = o.getString("code"); course = o.getString("course")
        sem = o.getInt("sem"); type = o.getString("type"); year = o.getInt("year"); unit = o.optString("unit")
        mine += listOf("note", "subject", "code", "course", "sem", "type", "year", "unit")
    }

    @Synchronized private fun add(new: List<Item>) {
        items = items + new
        settle()
        items.filter { it.pdf == null }.map { hands.submit { make(it) } }.forEach { it.get() }
    }

    /** Fills in everything that can be known, now that all papers are here to help each other. */
    @Synchronized fun settle() {
        val open = items.filter { it.state == "new" }
        val old = known(there, lists)
        val alone = open.associateWith { i -> i.leaves[0].sheet?.let { cover(it, old) } ?: Cover() }
        val all = old + alone.values.filter { it.subject.isNotEmpty() && it.code.isNotEmpty() }.map { Known(it.subject, it.code, it.course, it.sem) }
        for (i in open) {
            val c = i.leaves[0].sheet?.let { cover(it, all) } ?: Cover()
            val h = hints(i.leaves[0].path)
            val from = mutableSetOf<String>()
            fun <T> set(name: String, read: T, hint: T, none: T, put: (T) -> Unit) {
                if (name in i.mine) return
                if (read == none && hint != none) from += name
                put(if (read != none) read else hint)
            }
            set("note", if (c.exam) false else null, if (h.exam) false else if (h.type.isNotEmpty()) true else null, null) { i.note = it }
            set("subject", c.subject, "", "") { i.subject = it }
            set("code", c.code, "", "") { i.code = it }
            set("course", c.course, h.course, "") { i.course = it }
            set("sem", c.sem, h.sem.takeIf { i.course.isEmpty() || i.course == EVERYONE || it <= semesters(i.course) } ?: 0, 0) { i.sem = it }
            set("type", c.type, if (h.exam == (i.note == false)) h.type else "", "") { i.type = it }
            set("year", if (i.note == true) 0 else c.year, if (i.note == true) 0 else h.year, 0) { i.year = it }
            i.guessed = from
        }
    }

    private fun plain(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

    /** Why this one may be on Stacq already. */
    fun twin(i: Item): String {
        if (i.key in before) return "You shared this file before"
        if (i.missing().isNotEmpty()) return ""
        fun same(subject: String, code: String, course: String, sem: Int, type: String, year: Int, unit: String) =
            (plain(subject) == plain(i.subject) || code.isNotEmpty() && plain(code) == plain(i.code)) && course == i.course && sem == i.sem && type == i.type && year == (if (i.note == true) 0 else i.year) && unit.equals(i.unit, true)
        there.find { it.note == i.note && same(it.subject, it.code, it.course, it.sem, it.type, it.year, it.unit) }?.let { return "${it.by} already shared this one" }
        items.takeWhile { it !== i }.find { it.note == i.note && it.missing().isEmpty() && same(it.subject, it.code, it.course, it.sem, it.type, it.year, it.unit) }?.let { return "Same details as ${it.leaves[0].path.substringAfterLast('/')}" }
        return ""
    }

    fun sent(i: Item) {
        before += i.key
        kept.parentFile.mkdirs()
        kept.appendText(i.key + "\n")
    }

    @Synchronized fun join(id: Int) {
        val at = items.indexOfFirst { it.id == id }
        if (at < 1 || items[at].state != "new" || items[at - 1].state != "new") return
        val one = Item(ids.incrementAndGet(), items[at - 1].leaves + items[at].leaves).also { it.copy(items[at - 1]) }
        items = items.take(at - 1) + one + items.drop(at + 1)
        settle()
        make(one)
    }

    @Synchronized fun split(id: Int) {
        val at = items.indexOfFirst { it.id == id }
        val i = items.getOrNull(at)?.takeIf { it.state == "new" && it.leaves.size in 2..60 } ?: return
        val parts = i.leaves.map { Item(ids.incrementAndGet(), listOf(it)) }
        items = items.take(at) + parts + items.drop(at + 1)
        settle()
        parts.map { p -> hands.submit { make(p) } }.forEach { it.get() }
    }

    private fun Item.copy(from: Item) {
        mine += from.mine
        note = from.note; subject = from.subject; code = from.code; course = from.course; sem = from.sem; type = from.type; year = from.year; unit = from.unit
    }

    @Synchronized fun drop(gone: Set<Int>) {
        items.filter { it.id in gone }.forEach { i -> synchronized(sums) { i.leaves.forEach { sums -= it.sum } } }
        items = items.filter { it.id !in gone }
    }

    @Synchronized fun clearSkipped() { skipped = emptyList() }

    /** The finished PDF and the small picture of its first page. */
    private fun make(i: Item) = try {
        val whole = i.whole()
        var f = whole ?: File(built, "${i.id}.pdf").also { write(i, it) }
        if (f.length() > LIMIT) f = File(built, "${i.id}-small.pdf").also { shrink(f, it) }
        if (f.length() > LIMIT) i.problem = "Larger than 25 MB"
        val pic = Loader.loadPDF(f).use { picture(it, 0, 600) }
        val t = File(built, "${i.id}.jpg")
        val tall = pic.height.coerceIn(200, 760)
        jpeg(BufferedImage(pic.width, tall, BufferedImage.TYPE_INT_RGB).also { b -> b.createGraphics().apply { color = java.awt.Color.WHITE; fillRect(0, 0, b.width, b.height); drawImage(pic, 0, 0, null); dispose() } }, t)
        i.thumb = t
        i.pdf = f
    } catch (e: Exception) {
        println("  ${i.name}: ${e.javaClass.simpleName}: ${e.message}")
        i.problem = "This file could not be made ready"
    }

    private fun write(i: Item, to: File) = PDDocument().use { out ->
        val open = mutableMapOf<File, PDDocument>()
        try {
            for (l in i.leaves) if (l.index >= 0) out.importPage(open.getOrPut(l.file) { Loader.loadPDF(l.file) }.getPage(l.index)).also { it.resources = open[l.file]!!.getPage(l.index).resources }
            else sheetOf(out, rotated(photo(l.file), l.turn))
            out.save(to)
        } finally {
            open.values.forEach { it.close() }
        }
    }

    private fun shrink(from: File, to: File) = Loader.loadPDF(from).use { doc -> PDDocument().use { out -> for (p in 0 until doc.numberOfPages) sheetOf(out, picture(doc, p, 1500), 0.7f); out.save(to) } }

    private fun sheetOf(doc: PDDocument, b: BufferedImage, quality: Float = 0.82f) {
        val page = PDPage(PDRectangle(595f, 595f * b.height / b.width))
        doc.addPage(page)
        PDPageContentStream(doc, page).use { it.drawImage(JPEGFactory.createFromImage(doc, b, quality), 0f, 0f, page.mediaBox.width, page.mediaBox.height) }
    }
}

private val plainWords = "the of and in is to with for on are what explain define any two answer all marks part question time or that by using an from its state describe write each hours maximum find".split(' ').toSet()

/** "2.jpg" before "10.jpg". */
private fun natural(a: String, b: String): Int {
    val part = Regex("\\d+|\\D+")
    val x = part.findAll(a.lowercase()).map { it.value }.toList()
    val y = part.findAll(b.lowercase()).map { it.value }.toList()
    for (i in 0 until minOf(x.size, y.size)) {
        val c = if (x[i][0].isDigit() && y[i][0].isDigit()) x[i].toBigInteger().compareTo(y[i].toBigInteger()) else x[i].compareTo(y[i])
        if (c != 0) return c
    }
    return x.size - y.size
}
