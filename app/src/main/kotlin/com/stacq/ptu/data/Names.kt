package com.stacq.ptu.data

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

// Plain Kotlin without Android in it: the bulk uploader on a computer uses this file too.
//
// What subjects are called: the same one under an older and a newer name, and the short names students use.

/**
 * Subjects that go on under another name in the newer curriculum: course, earlier name, present name. "*" is every course.
 * Only those that are clearly the same. Names that differ in "&", "and" or a plural need no line here.
 */
private const val RENAMED = """
* | Engineering Graphics and Computer Aided Drawing | Engineering Graphics
* | Transforms, Partial Differential Equations and Statistics | Transforms and Partial Differential Equations
* | Transforms, PDE and Statistics | Transforms and Partial Differential Equations
Computer Science and Engineering | Database Management Systems | Database Systems
Computer Science and Engineering | Principles of Database Management | Principles of Database Systems
Computer Science and Engineering | Internet of Things | Internet of Things and Applications
Computer Science and Engineering | Human Computer Interaction | Human Machine Interaction
Electronics and Communication | Digital Signal Processing and DSP Processors | Digital Signal Processing
Electronics and Communication | Industrial Management and Economics | Industrial Economics and Management
Electrical and Electronics | Electrical Circuit Analysis | Electric Circuit Analysis
Electrical and Electronics | Power Quality | Electric Power Quality
Electronics and Instrumentation | Data Structures and OOPS | Data Structure and Object Oriented Programming
Mechanical | Machine Drawing | Machine Drawing and Drafting
Mechatronics | Sensors and Measurements | Basics of Sensors and Measurements
Civil | Engineering Mechanics | Applied Mechanics
Civil | Fluid Mechanics | Mechanics of Fluids
Civil | Basics of Solid Mechanics | Mechanics of Solids
Civil | Eco-friendly Building Materials and Construction | Ecofriendly Building Materials for Construction
Civil | Airport and Harbour Engineering | Railways, Airport and Harbour Engineering
Chemical | Mass Transfer I | Basics of Mass Transfer
Chemical | Mass Transfer II | Mass Transfer Operations
Chemical | Chemical Process Industries | Chemical Process Industry
Chemical | Process Equipment Design & Practice | Process Equipment and Design
Chemical | Computational Methods and Practice in Chemical Engineering | Computational Methods for Chemical Engineers
Chemical | Fluidization Engineering | Fluidisation Engineering
Chemical | Process Optimization | Chemical Process Optimisation
Chemical | Semiconductor Processing Technology | Semiconductor Processing
Chemical | Membrane Technology | Membrane Separation Technology
M.Sc | Strength of Materials | Strength of Materials Theory
"""

/** A name without what changes from one curriculum to the next: capitals, "&" and "and", and plurals. */
private fun plain(s: String): String = s.lowercase().split(Regex("[^a-z0-9+#]+")).filter { it.isNotEmpty() && it != "and" }
    .joinToString("") { if (it.length > 3 && it.endsWith('s') && !it.endsWith("ss")) it.dropLast(1) else it }

private val renamed: Map<String, String> by lazy {
    RENAMED.trim().lines().associate { l -> l.split(" | ").let { (course, before, now) -> "$course|${plain(before)}" to plain(now) } }
}

private val roots = ConcurrentHashMap<String, String>()

/** What a subject is at its root in [course]. The same for its older and its newer name, whatever its code and semester. */
fun root(name: String, course: String): String = roots.getOrPut("$course|$name") { plain(name).let { renamed["$course|$it"] ?: renamed["*|$it"] ?: it } }

/** Every subject of every curriculum by its course and root. What all branches have stands under [EVERYONE] too. */
private val kin: Map<Pair<String, String>, List<Known>> by lazy {
    val tech = programmes[0].branches
    (everySubject.map { (it.course to root(it.name, it.course)) to it } + everySubject.filter { it.course in tech && it.sem in 1..2 }.map { (EVERYONE to root(it.name, EVERYONE)) to it })
        .groupBy({ it.first }, { it.second })
}

/** All the names and codes a subject has had in a course. */
fun kin(name: String, course: String): List<Known> = kin[course to root(name, course)].orEmpty()

/** The code a subject had before the one it has now, and its semester then. Null if it is a new one or never changed. */
fun before(name: String, code: String, course: String): Known? {
    val all = kin(name, course)
    val now = all.maxOfOrNull { it.from } ?: return null
    return if (all.none { it.from == now && it.code == code }) null else all.filter { it.from < now && it.code != code && it.code.isNotEmpty() }.maxByOrNull { it.from }
}

private val numeral = Regex("^(I{1,3}|IV|V|VI{1,3}|\\d)$")

/** The first letters, as students write them: "PPS", "BEE", "OS Lab", "TPDE". Null where that would not be clear. */
internal fun clipped(name: String): String? {
    var w = name.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() && it != "&" }
    var tail = ""
    if (w.size > 1 && numeral.matches(w.last())) {
        tail = " ${w.last()}"
        w = w.dropLast(1)
    }
    if (w.size > 1 && w.last().lowercase() in setOf("laboratory", "lab")) {
        tail = " Lab$tail"
        w = w.dropLast(1)
    }
    val big = w.filter { it.lowercase() !in little }
    // "VLSI" and "C++" are short forms already.
    if (big.any { b -> b.drop(1).any(Char::isUpperCase) || !b.all { it.isLetter() || it == '-' } }) return null
    if (big.size == 1 && "Lab" in tail) return big[0] + tail
    if (big.size !in (if ("Lab" in tail) 2 else 3)..4) return null
    return big.joinToString("") { if (it.equals("database", true)) "DB" else it.take(1).uppercase() } + tail
}

/** By course: the short forms that can mean only one of its subjects, in any of its curricula. */
private val shorts = ConcurrentHashMap<String, Set<String>>()

/** "PPS" for Programming for Problem Solving. Empty unless the subject is in the syllabus and no other one of the course would be called the same. */
fun shortName(name: String, course: String): String {
    val s = clipped(name) ?: return ""
    if (kin(name, course).isEmpty()) return ""
    val clear = shorts.getOrPut(course) {
        kin.filterKeys { it.first == course }.values.flatten().mapNotNull { k -> clipped(k.name)?.let { it to root(k.name, course) } }.groupBy({ it.first }, { it.second }).filterValues { it.distinct().size == 1 }.keys
    }
    return if (s in clear) s else ""
}

private val longer = listOf("Engineering" to "Engg", "Laboratory" to "Lab", "Mathematics" to "Maths", "Communication" to "Comm", "Management" to "Mgmt", "Technology" to "Tech", "Introduction" to "Intro")

/** With the usual short form of its longest words. */
fun trimmed(name: String): String = longer.fold(name) { s, (long, short) -> s.replace(Regex("\\b$long\\b"), short) }

/** One subject as it can be asked for. */
data class Seat(val name: String, val code: String, val sem: Int)

/** What somebody who found nothing may have been looking for. [year] is 0 if they named none. */
class Sought(val subjects: List<Seat>, val year: Int, val note: Boolean, val words: String)

private val chatter = setOf(
    "paper", "papers", "question", "questions", "qp", "qps", "pyq", "pyqs", "note", "notes", "cat", "cat1", "cat2", "quiz", "end", "mid", "sem", "semester", "exam", "exams", "previous", "year", "years", "old", "last",
    "material", "materials", "study", "unit", "units", "pdf", "ptu", "pec", "slides", "bank", "subject", "the", "of", "for", "and", "in", "to",
)
private val noteWords = setOf("note", "notes", "material", "materials", "slides", "unit", "units", "bank")

/** Reads what was typed into a search: the subjects of [course] it may mean, those of semester [sem] first. Small slips of the finger are forgiven. */
fun sought(typed: String, course: String, sem: Int, listed: List<Triple<Int, String, String>> = emptyList()): Sought {
    val all = typed.lowercase().split(Regex("[^a-z0-9+#]+")).filter { it.isNotEmpty() }
    val year = all.mapNotNull { it.toIntOrNull() }.firstOrNull { it in 1990..thisYear() } ?: 0
    val words = all.filter { it !in chatter && it.toIntOrNull() == null }
    val note = all.any { it in noteWords }
    val kept = Regex("\\s+").split(typed.trim()).filter { w -> w.lowercase().filter { it.isLetterOrDigit() || it in "+#" } in words }.joinToString(" ")
    if (words.isEmpty()) return Sought(emptyList(), year, note, "")
    val asked = official(course, listed).map { Seat(it.third, it.second, it.first) }
    // Electives come after the subjects everyone takes. One without a fixed semester counts as the student's own.
    val every = curricula.filter { it.course == course }.flatMap { it.lines }.filter { it.asked }
    val chosen = every.filter { it.chosen }.map { Seat(it.name, it.code, if (it.sem == 0) sem else it.sem) }
    // And last those nobody has this year, because they moved to another semester with the newer curriculum.
    val moved = every.filter { !it.chosen && it.sem > 0 }.map { Seat(it.name, it.code, it.sem) }
    fun off(s: Seat): Int? {
        val names = kin(s.name, course).map { it.name } + s.name
        val parts = names.flatMap { n -> n.lowercase().split(Regex("[^a-z0-9+#]+")) + initials(n).lowercase() + initials(n.replace("atabase", "ata base")).lowercase() + clipped(n).orEmpty().lowercase().filter { it.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }.toSet() + kin(s.name, course).map { it.code.lowercase() } + s.code.lowercase()
        if (words.all { w -> parts.any { it.startsWith(w) } }) return 0
        if (words.all { w -> parts.any { it.startsWith(w) || slip(w, it) } }) return 1
        val hits = words.filter { it.length > 2 }.count { w -> parts.any { it.startsWith(w) || slip(w, it) } }
        return if (hits * 2 >= words.size && hits > 0) 2 else null
    }
    val found = (asked.map { it to 0 } + chosen.map { it to 1 } + moved.map { it to 2 }).mapNotNull { (s, late) -> off(s)?.let { Triple(s, it, late) } }
        .sortedWith(compareBy({ it.second }, { it.third }, { abs(it.first.sem - sem) })).distinctBy { root(it.first.name, course) }
    return Sought(found.map { it.first }.take(6), year, note, kept)
}

/** One letter wrong, missing, doubled or changed with its neighbour, in a word of five letters or more. */
internal fun slip(typed: String, word: String): Boolean {
    if (typed.length < 5) return false
    return (typed.length - 1..typed.length + 1).filter { it in 4..word.length }.any { n ->
        val b = word.take(n)
        var i = 0
        while (i < minOf(typed.length, b.length) && typed[i] == b[i]) i++
        var j = 0
        while (j < minOf(typed.length, b.length) - i && typed[typed.length - 1 - j] == b[b.length - 1 - j]) j++
        val left = maxOf(typed.length, b.length) - i - j
        left <= 1 || left == 2 && typed.length == b.length && typed[i] == b[i + 1] && typed[i + 1] == b[i]
    }
}
