package com.stacq.ptu.data

/** A subject somebody has already entered, or one of a curriculum: then [from] is the year it began. */
class Known(val name: String, val code: String, val course: String, val sem: Int, val from: Int = 0, val asked: Boolean = true)

fun known(papers: List<Paper>, lists: Map<String, List<Triple<Int, String, String>>> = emptyMap()): List<Known> =
    lists.flatMap { (course, list) -> list.map { (sem, code, name) -> Known(name, code, course, sem) } } + papers.map { Known(it.subject, it.code, it.course, it.sem) } + everySubject

/** What the top of a paper says about it. Empty or 0 wherever it says nothing certain. */
data class Cover(
    val exam: Boolean = false, val subject: String = "", val code: String = "", val course: String = "", val sem: Int = 0, val type: String = "", val year: Int = 0,
    /** This page looks like the first of a paper. */
    val starts: Boolean = false,
)

private val months = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
private val monthYear = Regex("(?i)\\b$months\\b[.,]?(?:\\s*[/&–-]\\s*$months\\b[.,]?)?\\s*[,'’–-]?\\s*((?:19|20)\\d\\d)\\b")
private val fullDate = Regex("\\b[0-3]?\\d\\s?[./-]\\s?[01]?\\d\\s?[./-]\\s?((?:20)?\\d\\d)\\b")
private val examYear = Regex("(?i)\\bexam(?:ination)?s?\\b[\\s,:(–-]*((?:19|20)\\d\\d)\\b(?!\\s*[-–/]\\s*\\d)")
private val otherYear = Regex("(?i)regulation|batch|admitted|effect from|syllabus|academic year")

private val counts = listOf("first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7, "eighth" to 8)
private const val COUNT = "first|second|third|fourth|fifth|sixth|seventh|eighth|[1-8](?:\\s?(?:st|nd|rd|th))?|[ivl1|]{1,4}"
private val semBefore = Regex("(?i)(?<![a-z0-9])($COUNT)\\s*[-–]?\\s*sem(?:ester)?\\b")
private val semAfter = Regex("(?i)\\bsem(?:ester)?\\s*[:.–-]*\\s*($COUNT)(?![a-z0-9])")
private val yearOf = Regex("(?i)(?<![a-z0-9])($COUNT)\\s*[-–]?\\s*(?:b\\.?\\s?tech\\.?\\s*)?year\\b")

private fun count(s: String): Int {
    val t = s.lowercase().trim()
    counts.find { it.first == t }?.let { return it.second }
    t.replace(Regex("\\s?(st|nd|rd|th)$"), "").toIntOrNull()?.takeIf { it in 1..8 && t != "11" }?.let { return it }
    // Capital I is often read as l, 1 or |.
    return listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii").indexOf(t.replace(Regex("[l1|]"), "i")) + 1
}

private val kinds = listOf(
    "Model exam" to Regex("(?i)\\bmodel\\s+(?:exam|test|question|paper)"),
    "CAT" to Regex("\\bCAT\\b\\s*[-–:]?\\s*(?:[I1l|]{1,3}\\b|\\d|EXAM|TEST|$)|(?i:continuous assessment)"),
    "Quiz" to Regex("(?i)\\bquiz\\b"),
    "Mid semester" to Regex("(?i)\\bmid[\\s-]*(?:sem|term)"),
    "End semester" to Regex("(?i)\\bend[\\s-]*sem|\\bsemester\\s+exam|\\bdegree\\s+exam|\\buniversity\\s+exam|\\b(?:supplementary|arrear)\\s+exam"),
)

private val branches = listOf(
    "Computer Science and Engineering" to Regex("(?i)computer\\s+science|\\bC\\.?S\\.?E\\b"),
    "Information Technology" to Regex("(?i:information\\s+technology)|\\bI\\.?T\\b"),
    "Artificial Intelligence and Data Science" to Regex("(?i)artificial\\s*intelligence\\s*(?:and|&)\\s*data\\s*science|\\bA\\.?I\\.?\\s*(?:and|&|-)?\\s*D\\.?S\\b"),
    "Electronics and Communication" to Regex("(?i)electronics\\s*(?:and|&)\\s*comm|\\bE\\.?C\\.?E\\b"),
    "Electrical and Electronics" to Regex("(?i)electrical\\s*(?:and|&)\\s*electronics|\\bE\\.?E\\.?E\\b"),
    "Electronics and Instrumentation" to Regex("(?i)electronics\\s*(?:and|&)\\s*instr|\\bE\\.?I\\.?E\\b"),
    "Mechatronics" to Regex("(?i)mechatronics"),
    "Mechanical" to Regex("(?i)\\bmech(?:anical)?\\b"),
    "Civil" to Regex("(?i)\\bcivil\\b"),
    "Chemical" to Regex("(?i)\\bchem(?:ical)?\\b"),
)
private val higher = listOf("M.Tech" to Regex("(?i)\\bM\\.?\\s?Tech\\b"), "MCA" to Regex("\\bM\\.?C\\.?A\\b"), "MBA" to Regex("\\bM\\.?B\\.?A\\b"), "M.Sc" to Regex("(?i)\\bM\\.?\\s?Sc\\b"))
private val saysCourse = Regex("(?i)\\bbranch|\\bdep(?:artmen)?t\\b|\\bprogram|\\bdegree\\b|\\bB\\.?\\s?Tech\\b|\\bcommon\\s+(?:to|for)\\b|^\\s*[(\\[][^)\\]]*[)\\]]\\s*$")

private val code = Regex("(?<![A-Z0-9])((?:U?\\d{2})?[A-Z]{2,5}?)\\s?[-–]?\\s?([0-9OI]{2,3})([A-Z]?)(?![A-Z0-9])|(?<![A-Z0-9])([A-Z]{2})\\s?([TPEH])\\s?(\\d{2})(?![A-Z0-9])")
private val notCode = Regex("CO|PO|BT|BTL|NO|NOV|DEC|JAN|FEB|MAR|MARCH|APR|APRIL|MAY|JUN|JUNE|JUL|JULY|AUG|SEP|SEPT|OCT|SEM|UNIT|PART|PAGE|REG|TIME|MAX|MARKS|MARK|QP|SET|PIN|TECH|YEAR|BATCH|CAT|QUIZ|TEST|EXAM|OF|TO|IN|HRS|MIN|ROLL|DATE|SL|AND|FOR|ALL|ANY|ISO|ROOM|HALL")
private val label = Regex("(?i)\\b(?:subject|course|paper)\\s*(?:(?:name|title|code)\\s*)?(?:(?:and|&|/|with)\\s*(?:name|title|code)\\s*)?(?:[:–=]|-(?!\\w))\\s*(.*)$|\\b(?:name|title)\\s+of\\s+the\\s+(?:subject|course|paper)\\s*[:–-]?\\s*(.*)$")
/** Lines that are on every paper and never name its subject. */
private val usual = Regex(
    "(?i)\\buniversity\\b|\\bcollege\\b|\\binstitute\\b|autonomous|accredited|\\bexam(?:ination)?s?\\b|\\bdegree\\b|\\bB\\.?\\s?Tech\\b|\\bM\\.?\\s?Tech\\b|\\bsem(?:ester)?\\b|\\bdep(?:artmen)?t\\b|\\bbranch\\b|\\btime\\s*[:–-]|\\bhours?\\b|\\bhrs?\\b|\\bmax(?:imum)?\\b|" +
        "\\bmarks?\\b|\\breg(?:ister|istration|\\.)?\\s*(?:no|num)|\\broll\\s*(?:no|num)|\\bdate\\b|\\bpart\\s*[-–]?\\s*[A-C]\\b|\\banswer\\b|\\binstructions?\\b|\\bnote\\s*:|\\bpage\\b|\\bcommon\\s+(?:to|for)\\b|\\bregulations?\\b|\\bduration\\b|" +
        "\\bquestions?\\b|\\bcode\\b|continuous assessment|\\bCAT\\b|\\bquiz\\b|test document|puducherry|pondicherry|\\bpermitted\\b|\\ballowed\\b|\\bdata\\s*book|\\bcalculator|\\byear\\b|\\bname\\s*:",
)

private val short = setOf("of", "and", "the", "in", "for", "to", "with", "on", "a", "an", "using", "by")
private val always = setOf("VLSI", "CMOS", "DBMS", "AI", "ML", "IOT", "PHP", "OOPS", "OOP", "CAD", "CAM", "RF", "DSP", "UNIX", "HDL", "VHDL", "SQL", "PLC", "GIS", "HR", "CNC", "UX", "UI", "IC", "API", "PC", "EMI", "AC", "DC", "IPR", "NSS", "NCC")

/** "FUNDAMENTALS OF COMPUTER ORGANIZATION" as a name to read. Names already in small letters stay as they are. */
fun named(raw: String): String {
    val s = raw.replace(Regex("\\s+"), " ").trim(' ', '-', '–', ':', '.', ',', '|', '/', '(', '[', '_', '"', '\'')
    if (s.count { it.isLowerCase() } * 3 > s.count { it.isLetter() }) return s.take(60)
    // "II" in capitals is often read as "11".
    return Regex("[\\p{L}\\d']+").replace(s.replace(Regex("(?<=[A-Z] )1{1,3}$")) { "I".repeat(it.value.length) }) { m ->
        val w = m.value
        when {
            w.uppercase() in always || w.matches(Regex("[IVX]{1,4}|[A-Z]|[A-Z]*\\d\\w*")) -> w.uppercase()
            w.lowercase() in short && m.range.first > 0 -> w.lowercase()
            w.none { it.lowercaseChar() in "aeiouy" } -> w.uppercase()
            else -> w.lowercase().replaceFirstChar { it.uppercase() }
        }
    }.take(60)
}

private fun plain(s: String) = s.uppercase().filter { it.isLetterOrDigit() }

/** Letters read as digits and digits read as letters, where only one of them makes sense. */
private fun codeOf(m: MatchResult): String {
    val g = m.groupValues
    if (g[4].isNotEmpty()) return g[4] + g[5] + g[6]
    return g[1] + g[2].map { if (it == 'O') '0' else if (it == 'I') '1' else it }.joinToString("") + g[3]
}

private fun codes(s: String): List<Pair<IntRange, String>> = code.findAll(s).filter { m ->
    val letters = m.groupValues[1].ifEmpty { m.groupValues[4] }.dropWhile { it == 'U' && m.groupValues[1].any(Char::isDigit) || it.isDigit() }
    !notCode.matches(letters) && (m.groupValues[4].isNotEmpty() || m.groupValues[2].let { d -> d.any(Char::isDigit) || d.length == 3 })
}.map { it.range to codeOf(it) }.toList()

/** How many letters differ, counted up to [most]. */
private fun apart(a: String, b: String, most: Int): Int {
    if (kotlin.math.abs(a.length - b.length) > most) return most + 1
    var row = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val next = IntArray(b.length + 1)
        next[0] = i
        for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        row = next
    }
    return row[b.length]
}

/** One entered subject for a name, also with a letter or two read wrongly. */
private fun List<Known>.like(name: String): Known? {
    val w = plain(name)
    if (w.length < 2) return null
    // "Chemistry II" is not a misread "Chemistry".
    return find { plain(it.name) == w } ?: filter { w.length >= 10 && apart(plain(it.name), w, 2) <= 2 && numeral(it.name) == numeral(name) }.distinctBy { plain(it.name) }.singleOrNull()
}

private fun numeral(s: String) = Regex("(?i)\\b([ivx]+|\\d+)$").find(s.trim())?.value?.lowercase().orEmpty()

/** Whether two names may mean the same subject, one of them read badly or cut short. */
private fun alike(a: String, b: String): Boolean {
    val x = plain(a)
    val y = plain(b)
    if (x.length < 2 || y.length < 2) return true
    if (numeral(a).isNotEmpty() && numeral(b).isNotEmpty() && numeral(a) != numeral(b)) return false
    val most = maxOf(x.length, y.length) * 35 / 100
    return x in y || y in x || initials(a) == y || initials(b) == x || apart(x, y, most) <= most || wordsOf(a).filter { it.length > 3 }.let { w -> wordsOf(b).count { it in w } * 2 >= w.size.coerceAtLeast(1) }
}

private fun <T> List<T>.only(): T? = distinct().singleOrNull()

private fun yearIn(s: String): Int? = (monthYear.find(s) ?: fullDate.find(s) ?: examYear.find(s))?.groupValues?.get(1)?.toInt()?.let { if (it < 100) 2000 + it else it }?.takeIf { it in 1990..thisYear() }

private fun semIn(s: String): Int {
    val sem = (semBefore.findAll(s).map { count(it.groupValues[1]) } + semAfter.findAll(s).map { count(it.groupValues[1]) }).firstOrNull { it > 0 } ?: return 0
    val year = yearOf.findAll(s).map { count(it.groupValues[1]) }.firstOrNull { it in 1..4 } ?: 0
    // "III Year, II Semester" is the sixth.
    return if (sem <= 2 && year >= 2) (year - 1) * 2 + sem else sem
}

private fun courseIn(rows: List<String>, own: String): String {
    val said = rows.filter { saysCourse.containsMatchIn(it) }.map { it.replace(Regex("(?i)faculty of.*"), "") }
    higher.find { (_, r) -> said.any { r.containsMatchIn(it) } }?.let { return it.first }
    if (said.any { Regex("(?i)common\\s+(?:to|for)\\s+all").containsMatchIn(it) }) return EVERYONE
    val all = branches.filter { (_, r) -> said.any { r.containsMatchIn(it) } }.map { it.first }
    return all.singleOrNull() ?: own.takeIf { it in all }.orEmpty()
}

/**
 * Reads the head of a paper's first page. [known] are the subjects entered before, which give a code its name and a name its code.
 * [own] is the student's course, chosen when a paper is shared by several. Anything doubtful is left out for people to fill in.
 */
fun cover(sheet: Sheet, known: List<Known> = emptyList(), own: String = ""): Cover {
    val rows = sheet.lines().map { l -> l.bits.sortedBy { it.left }.joinToString("  ") { it.text.trim() } }.filter { it.isNotBlank() }
    val first = rows.indexOfFirst { partLine.containsMatchIn(it) || Regex("(?i)^\\W*answer\\s+(?:all|any)").containsMatchIn(it) || Regex("^\\(?1\\s*[.)]\\s*\\S").containsMatchIn(it) }
    val head = rows.take(if (first < 0) 16 else first.coerceAtMost(24))
    val whole = head.joinToString(" \n ")

    val marks = Regex("(?i)\\bmax(?:imum|\\.)?\\s*(?:marks?)?\\s*[:.–-]*\\s*\\d|\\bmarks?\\s*[:–-]\\s*\\d").containsMatchIn(whole)
    val time = Regex("(?i)\\b(?:time|duration)\\b.*(?:hour|hr|min|\\d)|\\b(?:three|two|one|\\d(?:[.½]\\d?)?)\\s*(?:hours?|hrs?)\\b").containsMatchIn(whole)
    val words = Regex("(?i)\\bexam(?:ination)?s?\\b|\\btest\\b|\\bquiz\\b|\\bCAT\\b|continuous assessment").containsMatchIn(whole.replace(Regex("(?i)test document"), ""))
    val type = kinds.find { (_, r) -> head.any { r.containsMatchIn(it) } }?.first.orEmpty()
    val exam = (type.isNotEmpty() || words) && (marks || time || first >= 0) || marks && time
    val starts = listOf(marks, time, words || type.isNotEmpty(), Regex("(?i)\\buniversity\\b|\\bcollege\\b").containsMatchIn(whole)).count { it } >= 2 && (marks || time || words)

    val year = head.filter { !otherYear.containsMatchIn(it) || monthYear.containsMatchIn(it) }.firstNotNullOfOrNull(::yearIn) ?: 0
    var sem = semIn(whole)

    // The code, and the name beside, under or over it.
    val open = head.map { it.uppercase() to it }
    val spots = open.mapIndexedNotNull { i, (up, row) -> if (Regex("(?i)\\breg|\\broll").containsMatchIn(row)) null else codes(up).firstOrNull()?.let { Triple(i, it.first, it.second) } }
    val spot = spots.find { known.any { k -> plain(k.code) == it.third } } ?: spots.find { Regex("(?i)code|subject|course").containsMatchIn(head[it.first]) } ?: spots.firstOrNull()
    var found = spot?.third.orEmpty()

    fun name(s: String): String? {
        val bare = s.replace(Regex("(?i)[(\\[]?\\s*common\\s+(?:to|for).*$"), "").replace(Regex("(?i)\\b(?:subject|course|paper)?\\s*code\\b\\s*[:–-]*"), " ").trim(' ', '-', '–', ':', '.', ',', '|', '/', ')', ']')
        return bare.takeIf { b -> b.count { it.isLetter() } >= 4 && !usual.containsMatchIn(b) && b.count { it.isDigit() } <= 4 }
    }
    /** A long name may run on into the next line. */
    fun on(i: Int, s: String): String {
        val next = head.getOrNull(i + 1)?.let(::name) ?: return s
        return if (s.trim().substringAfterLast(' ').lowercase() in short || next.trim().substringBefore(' ').lowercase() in short) "$s $next" else s
    }
    val labelled = head.withIndex().firstNotNullOfOrNull { (i, row) ->
        label.find(row)?.let { m -> m.groupValues[1].ifEmpty { m.groupValues[2] } }?.let { v ->
            val cut = codes(v.uppercase()).firstOrNull()?.let { v.removeRange(it.first) } ?: v
            name(cut)?.let { on(i, it) }
        }
    }
    val beside = spot?.let { (i, at, _) -> name(head[i].removeRange(at))?.let { on(i, it) } ?: name(head.getOrElse(i + 1) { "" })?.let { on(i + 1, it) } ?: name(head.getOrElse(i - 1) { "" }) }
    // With neither, only a line that stands alone among the usual ones will do.
    val alone = head.indices.filter { name(head[it]) != null }
    val lone = alone.firstNotNullOfOrNull { known.like(head[it])?.name } ?: alone.takeIf { exam }?.singleOrNull()?.let { i -> name(head[i]) } ?: alone.firstOrNull()?.takeIf { exam && alone.size == 2 && alone[1] == it + 1 }?.let { i -> on(i, name(head[i])!!).takeIf { it != name(head[i]) } }
    var subject = named((labelled ?: beside ?: lone).orEmpty())

    // An old code may have meant another subject, so a name printed beside it counts for more.
    val sure = labelled != null || spot?.let { (i, at, _) -> name(head[i].removeRange(at)) } != null
    val byCode = known.filter { found.isNotEmpty() && plain(it.code) == found }.let { all -> all.filter { alike(it.name, subject) }.ifEmpty { if (sure) emptyList() else all } }
    var same = byCode.ifEmpty { known.like(subject)?.let { k -> known.filter { plain(it.name) == plain(k.name) } }.orEmpty() }
    if (same.isNotEmpty()) {
        subject = same.groupBy { it.name.trim() }.entries.maxWith(compareBy({ ' ' in it.key }, { plain(it.key) == plain(subject) }, { e -> e.value.any { it.course == own } }, { it.value.size }, { it.key.length })).key
        // What a curriculum says about a subject only holds for the years it was followed in.
        if (byCode.isEmpty()) same = same.filter { it.current(year) }
        if (found.isEmpty()) found = same.filter { it.course == own }.ifEmpty { same }.map { plain(it.code) }.filter { it.isNotEmpty() }.only().orEmpty()
        if (sem > 0) same = same.filter { it.sem == sem || it.sem == 0 }.ifEmpty { same }
    }
    var course = courseIn(head.filter { subject.isEmpty() || plain(it) != plain(subject) }, own)
    if (course.isEmpty()) course = same.map { it.course }.filter { it.isNotEmpty() }.let { all -> if (EVERYONE in all || same.map { it.sem }.only()?.let { s -> everywhere(all, s, year) } == true) EVERYONE else all.only() ?: own.takeIf { it in all }.orEmpty() }
    if (sem == 0) sem = same.filter { it.course == course }.ifEmpty { same }.map { it.sem }.filter { it > 0 }.only() ?: 0
    if (course.isNotEmpty() && course != EVERYONE && sem > semesters(course)) sem = 0
    return Cover(exam, subject, found.take(12), course, sem, if (exam) type else "", year, starts)
}

/** What the name of a file and its folders give away, for whatever the paper itself does not say. */
fun hints(path: String, own: String = ""): Cover {
    val s = path.replace(Regex("\\.\\w{2,4}$"), "").replace(Regex("[_/\\\\+]"), " ").replace(Regex("(?<=[a-z])(?=\\d)|(?<=\\d)(?=[A-Za-z]{3})"), " ").replace(Regex("\\s+"), " ")
    val year = yearIn(s) ?: Regex("(?<!\\d)((?:19|20)\\d\\d)(?!\\d)").findAll(s).map { it.groupValues[1].toInt() }.filter { it in 1990..thisYear() }.toList().only() ?: 0
    val all = branches.filter { (_, r) -> r.containsMatchIn(s) }.map { it.first }
    val course = higher.find { (_, r) -> r.containsMatchIn(s) }?.first ?: all.singleOrNull() ?: own.takeIf { it in all }.orEmpty()
    val note = listOf("Question bank" to "question\\s*bank|\\bqb\\b", "Lab manual" to "\\blab\\b", "Slides" to "\\bslides?\\b|\\bppt\\b", "Notes" to "\\bnotes?\\b|\\bunit\\b|\\bmodule\\b|\\bmaterials?\\b").find { Regex("(?i)" + it.second).containsMatchIn(s) }?.first
    val type = note ?: kinds.find { (_, r) -> r.containsMatchIn(s) }?.first.orEmpty()
    return Cover(note == null && type.isNotEmpty(), "", "", course, semIn(s), type, year)
}
