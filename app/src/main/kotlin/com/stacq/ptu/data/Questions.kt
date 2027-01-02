package com.stacq.ptu.data

import kotlin.math.abs
import kotlin.math.ln

/** A line of text found on a page, and where. */
class Bit(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)
class Sheet(val bits: List<Bit>, val width: Float, val height: Float)

/** One question of a paper. [marks] is 0 when the paper does not say; [top] is how far down its page it stands, from 0 to 1. */
data class Question(val n: String, val text: String, val marks: Int, val part: String, val page: Int, val top: Float)

private val romans = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii")
internal val partLine = Regex("(?i)\\bpart\\s*[-–—:.]*\\s*[\"'(]?([A-C])\\b")
private val sums = Regex("(\\d{1,2})\\s*[xX×*]\\s*(\\d{1,2})(?:\\s*=\\s*\\d{1,3}|\\s+\\d{1,3}\\s*[Mm]arks)")
private val outcome = "(?:C\\s?[O0]\\s?[\\dIlO]|K\\s?\\d|L\\s?\\d|BT\\s?\\d|PO\\s?\\d)"
private val tail = Regex("[\\s|]+(?:\\(?(\\d{1,2})\\)?[\\s|]+)?$outcome(?:[\\s,&|]*$outcome)*[\\s|]*$")
private val lastMarks = Regex("\\s*[\\[(]\\s*(\\d{1,2})\\s*(?:marks?|m)?\\s*[\\])]\\s*$", RegexOption.IGNORE_CASE)
// "CO5" in a column of its own is often read as "cos".
private val aside = Regex("(?:$outcome[\\s,&|]*)+|(?i:c[o0][sz])|[\\[(]?\\d{1,2}[\\])]?")
private val or = Regex("(?i)[\\[(]?\\s*or\\s*[\\])]?")
private val over = Regex("[*\\-_=~.\\s]{4,}|(?i:.*all the best.*|page\\s*\\d+.*|p\\.?t\\.?o\\.?)")
private val heads = setOf("no", "q", "qno", "question", "questions", "marks", "mark", "co", "cos", "bl", "btl", "k", "level", "s", "sno")
private val number = Regex("^\\(?(\\d{1,2})\\s*(?:[.):](?!\\d)|,(?!\\s*\\d))\\s*(?:\\(?([a-h])(?:\\s*[.,)]\\s*|\\s+(?=[A-Z])))?(.*)$", RegexOption.DOT_MATCHES_ALL)
private val letter = Regex("^\\(?([a-h])\\s*[.,)]\\s*(.*)$", RegexOption.DOT_MATCHES_ALL)
private val roman = Regex("^\\(?([ivxlIVX1|]{1,5})\\s*[.,):](?!\\d)\\s*(.*)$", RegexOption.DOT_MATCHES_ALL)

internal class Line(val bits: MutableList<Bit>) {
    val left get() = bits.minOf { it.left }
    val top get() = bits.minOf { it.top }
    /** Lines of a slightly tilted photo still belong together, so only the nearest neighbour is asked. */
    fun holds(b: Bit): Boolean {
        val near = bits.minBy { if (it.right < b.left) b.left - it.right else if (b.right < it.left) it.left - b.right else 0f }
        val shared = minOf(near.bottom, b.bottom) - maxOf(near.top, b.top)
        return shared > 0.5f * minOf(near.bottom - near.top, b.bottom - b.top)
    }
}

/** What stands side by side on a page, from top to bottom. */
internal fun Sheet.lines(): List<Line> {
    val lines = mutableListOf<Line>()
    for (b in bits.sortedBy { (it.top + it.bottom) / 2 }) (lines.takeLast(4).lastOrNull { it.holds(b) } ?: Line(mutableListOf()).also { lines += it }).bits += b
    return lines.sortedBy { l -> l.bits.map { (it.top + it.bottom) / 2 }.average() }
}

/** Finds the questions in what was read from a paper, using where things stand on the page as well as what they say. */
fun questions(sheets: List<Sheet>): List<Question> {
    class Open(var n: String, val part: String, val page: Int, val top: Float, var marks: Int, val text: StringBuilder, var tagged: Boolean)
    val out = mutableListOf<Open>()
    var now: Open? = null
    var part = ""
    var each = 0
    var main = 0
    val parted = sheets.any { s -> s.bits.any { partLine.containsMatchIn(it.text) } }
    var begun = !parted

    sheets.forEachIndexed { page, sheet ->
        val lines = sheet.lines()
        // The column of numbers is where most numbered lines begin.
        fun first(l: Line) = l.bits.minBy { it.left }.text.trim()
        val starts = lines.filter { l -> first(l).let { number.matches(it) || roman.matches(it) || it.length <= 3 && it.any(Char::isLetterOrDigit) } }.map { it.left }.sorted()
        val edge = starts.getOrNull(starts.size / 10) ?: lines.minOfOrNull { it.left } ?: 0f
        val counted = lines.count { l -> roman.find(first(l))?.groupValues?.get(1)?.lowercase()?.let { it in romans && it.length > 1 } == true } > 1

        for (line in lines) {
            val bits = line.bits.sortedBy { it.left }.toMutableList()
            var marks = 0
            var tagged = false
            // The columns for marks and course outcomes at the right are not part of the question.
            while (bits.size > 1 && bits.last().left > edge + 0.66f * (sheet.width - edge) && aside.matches(bits.last().text.trim())) {
                bits.last().text.trim().trim('(', ')', '[', ']').toIntOrNull().let { if (it != null) marks = it else tagged = true }
                bits.removeAt(bits.lastIndex)
            }
            // A lone "1." is often read as "l." or "I.".
            if (part == "B" || part == "C") bits[0].let { b -> if (bits.size > 1 && b.text.trim().matches(Regex("[lI|][.,]?"))) bits[0] = Bit("1.", b.left, b.top, b.right, b.bottom) }
            var s = bits.joinToString(" ") { it.text.trim() }.replace(Regex("\\s+"), " ").trim()
            val named = partLine.find(s)
            if (named != null && s.length < 110) {
                part = named.groupValues[1].uppercase()
                each = sums.find(s)?.groupValues?.get(2)?.toInt() ?: 0
                begun = true
                now = null
                main = 0
                continue
            }
            if (!begun) continue
            sums.find(s)?.let { m -> if (s.length < 60) { each = m.groupValues[2].toInt(); s = "" } }
            if (s.isEmpty() || over.matches(s)) continue
            if (or.matches(s)) { now = null; continue }
            if (s.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }.let { w -> w.isNotEmpty() && w.all { it in heads } }) continue
            tail.find(s)?.let { m ->
                m.groupValues[1].toIntOrNull()?.let { marks = it }
                s = s.removeRange(m.range)
                tagged = true
            }
            lastMarks.find(s)?.let { m ->
                marks = m.groupValues[1].toInt()
                s = s.removeRange(m.range)
            }

            val shift = (line.left - edge) / sheet.width
            // A number standing alone in its column needs no dot after it.
            if (bits.size > 1 && bits[0].text.trim().matches(Regex("\\d{1,2}|[a-h]|[ivx]{1,4}"))) s = bits[0].text.trim() + ". " + s.removePrefix(bits[0].text.trim()).trim()
            var n: String? = null
            var said = s
            if (shift < 0.09f && counted && part != "B" && part != "C") roman.find(s)?.let { m ->
                val r = romans.indexOf(m.groupValues[1].map { if (it in "l1|") 'i' else it.lowercaseChar() }.joinToString(""))
                // "iii" is easily read as "ii"; the numbers only go up.
                val before = now?.takeIf { it.part == part }?.let { romans.indexOf(it.n) } ?: -1
                if (r >= 0) { n = romans.getOrNull(if (r in before + 1..before + 3) r else before + 1); said = m.groupValues[2] }
            }
            if (n == null && shift < 0.09f) number.find(s)?.let { m ->
                val v = m.groupValues[1].toInt()
                if (v == 1 || main == 0 || v in main + 1..main + 4 || v == main && m.groupValues[2].isNotEmpty()) {
                    // "a" and "b" before a "2" belong to a "1" that was not read.
                    if (main == 0 && v > 1) out.filter { it.part == part && it.n.length == 1 && it.n[0] in 'a'..'h' }.forEach { it.n = "${v - 1}${it.n}" }
                    main = v
                    n = "$v" + m.groupValues[2]
                    said = m.groupValues[3]
                }
            }
            if (n == null && shift < 0.18f) letter.find(s)?.let { m ->
                n = (if (main > 0) "$main" else "") + m.groupValues[1]
                said = m.groupValues[2]
            }
            // Its number was not read, but it has an outcome of its own beside it and the one before it had ended.
            if (n == null && tagged) now?.let { o ->
                if (o.tagged && o.text.trimEnd().lastOrNull() in listOf('.', '?')) n = romans.getOrNull(romans.indexOf(o.n).let { if (it < 0) -1 else it + 1 }) ?: o.n.toIntOrNull()?.let { main = it + 1; "${it + 1}" }
            }
            // The very first number went missing.
            if (n == null && tagged && now == null && part == "A" && shift < 0.18f && out.none { it.part == part }) n = if (counted) "i" else { main = 1; "1" }
            val opened = n
            if (opened != null) {
                now = Open(opened, part, page, (line.top / sheet.height).coerceIn(0f, 1f), if (marks > 0) marks else each, StringBuilder(said), tagged)
                out += now!!
            } else now?.let {
                it.text.append(' ').append(said)
                if (tagged) it.tagged = true
                if (marks > 0) it.marks = marks
            }
        }
        // A question may run on over the page.
    }
    // A "3" followed by "3b" was "3a".
    fun name(i: Int) = out[i].n.let { n -> if (n.toIntOrNull() != null && out.getOrNull(i + 1)?.n == n + "b") n + "a" else n }
    return out.mapIndexed { i, o -> Question(name(i), o.text.toString().replace(Regex("\\s+"), " ").trim().take(900), o.marks, o.part, o.page, o.top) }
        .filter { q -> q.text.count(Char::isLetter) >= 8 }.take(120)
}

/** A question and the paper it was in. */
class Asked(val paper: Paper, val q: Question)

/** The same question wherever it was asked, newest first. */
class Repeat(val asked: List<Asked>) {
    val times = asked.distinctBy { it.paper.id }.size
    val years = asked.map { it.paper.year }.distinct().sortedDescending()
    /** The fullest wording that is not much longer than the others. */
    val lead = asked.sortedBy { it.q.text.length }.let { it[it.size / 2] }
}

private val plain = ("a an the of and or to in for with by is are be been was were from on at as its it that this these those which using use used your any given give following suitable neat sketch diagram " +
    "example examples explain describe define what write state discuss list mention briefly brief detail details short note notes how why draw also obtain find show has have can do does between about into " +
    "various different types type clearly each two three four five one important").split(' ').toSet()

private val same = listOf(Regex("\\bk\\s?-?\\s?maps?\\b|\\bkarnaugh('?s)?\\s+maps?\\b") to "kmap", Regex("\\bflip\\s?-?\\s?flops?\\b") to "flipflop")

/** Words as they are compared: small letters, one form for near-identical ones. */
fun wordsOf(text: String): List<String> {
    var s = text.lowercase()
    for ((from, to) in same) s = s.replace(from, to)
    return s.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
}

private fun stem(w: String) = when {
    w.length > 5 && w.endsWith("ies") -> w.dropLast(3) + "y"
    w.length > 6 && w.endsWith("ing") -> w.dropLast(3)
    w.length > 5 && w.endsWith("ed") -> w.dropLast(2)
    w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
    else -> w
}

private fun near(a: String, b: String): Boolean {
    if (a == b) return true
    // One letter read wrongly in a long word.
    if (a.length < 6 || b.length < 6 || abs(a.length - b.length) > 1) return false
    var i = 0
    while (i < minOf(a.length, b.length) && a[i] == b[i]) i++
    var j = 0
    while (j < minOf(a.length, b.length) - i && a[a.length - 1 - j] == b[b.length - 1 - j]) j++
    return maxOf(a.length, b.length) - i - j <= 1
}

/** Puts together the questions that ask for the same thing. Only for questions of one subject. */
fun repeats(all: List<Asked>): List<Repeat> {
    val terms = all.map { a -> wordsOf(a.q.text).filter { it !in plain && it.any(Char::isLetter) && (it.length > 1) }.map(::stem).toSet() }
    val seen = HashMap<String, Int>()
    terms.forEach { t -> t.forEach { seen.merge(it, 1, Int::plus) } }
    fun weight(w: String) = ln(1.0 + all.size.toDouble() / (seen[w] ?: 1)).coerceAtLeast(0.3)
    fun alike(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var shared = 0.0
        for (w in a) if (w in b || b.any { near(w, it) }) shared += weight(w)
        val own = a.sumOf(::weight)
        val other = b.sumOf(::weight)
        return (2 * shared / (own + other)).coerceAtMost(1.0)
    }
    val groups = mutableListOf<MutableList<Int>>()
    for (i in all.indices.sortedByDescending { all[it].paper.year }) {
        val best = groups.map { g -> g to g.map { alike(terms[i], terms[it]) } }.filter { (_, s) -> s.max() >= 0.64 && s.average() >= 0.55 }.maxByOrNull { (_, s) -> s.average() }
        if (best != null) best.first += i else groups += mutableListOf(i)
    }
    return groups.map { g -> Repeat(g.map { all[it] }) }.sortedWith(compareByDescending<Repeat> { it.times }.thenByDescending { it.years.first() }.thenByDescending { it.lead.q.marks })
}

/** Asked for a couple of marks, in Part A. */
val Question.short get() = part == "A" || part.isEmpty() && marks in 1..3

/** One subject of a semester with the papers there are for it. */
class Subject(val key: String, val name: String, val code: String, val sem: Int, val papers: List<Paper>)

internal fun tidy(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

internal val little = setOf("of", "and", "the", "in", "for", "to", "with", "on", "a", "an")

/** "FCO" for Fundamentals of Computer Organization. Empty for a single word. */
fun initials(name: String): String = name.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in little }.let { w -> if (w.size < 2) "" else w.joinToString("") { it.take(1) }.uppercase() }

/** The subject someone means by a name, its short form or its code. */
fun List<Subject>.called(what: String): Subject? = tidy(what).let { w -> if (w.isEmpty()) null else find { tidy(it.name) == w || tidy(it.code) == w } ?: singleOrNull { initials(it.name) == w } }

/** Papers by subject. The code decides; without one the name does. [official] subjects are there even without papers. */
fun subjects(papers: List<Paper>, official: List<Triple<Int, String, String>> = emptyList()): List<Subject> {
    val codes = (official.map { it.third to it.second } + papers.map { it.subject to it.code }).filter { it.second.isNotBlank() }.associate { "${tidy(it.first)}" to tidy(it.second) }
    fun plainKey(name: String, code: String) = tidy(code).ifEmpty { codes[tidy(name)] ?: tidy(name) }
    // Short forms that can only mean one subject of that semester.
    val shorts = (official.map { Triple(it.first, it.third, plainKey(it.third, it.second)) } + papers.map { Triple(it.sem, it.subject, plainKey(it.subject, it.code)) })
        .filter { initials(it.second).isNotEmpty() }.groupBy({ it.first to initials(it.second) }, { it.third }).mapValues { it.value.distinct().singleOrNull() }
    // One name in one semester is one subject, also after its code was changed.
    val names = official.associate { (sem, code, name) -> (sem to tidy(name)) to plainKey(name, code) }
    fun one(name: String, code: String, sem: Int) = names[sem to tidy(name)] ?: plainKey(name, code).let { k -> if (code.isBlank()) shorts[sem to k] ?: k else k }
    // Its older name or code leads to the same subject. What is taught now comes first, then what the newest papers say.
    val course = papers.firstOrNull { it.course != EVERYONE }?.course ?: EVERYONE
    val linked = HashMap<Pair<Int, String>, String>()
    official.forEach { (sem, code, name) -> linked.putIfAbsent(sem to root(name, course), one(name, code, sem)) }
    papers.sortedWith(compareBy({ it.code.isBlank() }, { -it.year })).forEach { linked.putIfAbsent(it.sem to root(it.subject, course), one(it.subject, it.code, it.sem)) }
    fun key(name: String, code: String, sem: Int) = linked[sem to root(name, course)] ?: one(name, code, sem)
    val by = papers.groupBy { it.sem to key(it.subject, it.code, it.sem) }
    val listed = official.map { (sem, code, name) -> Subject(key(name, code, sem), name, code, sem, by[sem to key(name, code, sem)].orEmpty()) }
    val had = listed.map { it.sem to it.key }.toSet()
    val more = by.filterKeys { it !in had }.map { (k, list) ->
        Subject(k.second, list.groupingBy { it.subject.trim() }.eachCount().maxWith(compareBy({ ' ' in it.key }, { it.value }, { it.key.length })).key, list.firstOrNull { it.code.isNotBlank() }?.code.orEmpty(), k.first, list)
    }
    return (listed + more.sortedBy { it.name.lowercase() }).sortedBy { it.sem }
}

/** A list of papers put under their subjects. Both keep to the order of the list, the newest exam first within a subject. */
fun shelves(list: List<Paper>): List<Subject> {
    val place = list.withIndex().associate { it.value.id to it.index }
    return list.groupBy { it.course }.values.flatMap { subjects(it) }
        .map { s -> Subject(s.key, s.name, s.code, s.sem, s.papers.sortedWith(compareByDescending<Paper> { it.year }.thenByDescending { it.at })) }
        .sortedBy { s -> s.papers.minOf { place[it.id]!! } }
}
