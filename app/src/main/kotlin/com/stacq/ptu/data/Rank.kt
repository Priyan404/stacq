package com.stacq.ptu.data

import kotlin.math.abs
import kotlin.math.exp

/** The units of a subject in their order, each with its notes, question bank and slides; what belongs to no unit comes after them. */
private val units = compareBy<Paper>({ if (it.part > 0) it.part else 99 }, { noteTypes.indexOf(it.base) }, { it.unit.lowercase() })

/** Notes of one subject stand together, unit after unit. The subjects stay in the order they came. */
fun together(list: List<Paper>): List<Paper> = list.groupBy { it.subject.trim().lowercase() }.values.flatMap { it.sortedWith(units) }

/** For a row to slide through: the newest day first, and within one day the subjects take turns, each from its first unit or its latest exam. */
fun mixed(list: List<Paper>): List<Paper> = list.groupBy { it.at / 86_400_000 }.toList().sortedByDescending { it.first }.flatMap { (_, day) ->
    val rows = day.groupBy { it.subject.trim().lowercase() }.values.map { it.sortedWith(compareBy<Paper>({ -it.year }, { -it.month }).then(units)) }
    (0 until rows.maxOf { it.size }).flatMap { i -> rows.mapNotNull { it.getOrNull(i) } }
}

/** How a searched or filtered list stands: the student's own course first, by semester and subject, the newest exam first. */
fun orderly(course: String): Comparator<Paper> = compareBy<Paper>({ it.course != course && it.course != EVERYONE }, { it.sem }, { it.subject.trim().lowercase() }, { it.note }, { -it.year }, { if (!it.note) 0 else if (it.part > 0) it.part else 99 }, { (paperTypes + noteTypes).indexOf(it.base) }, { -it.month }, { it.unit.lowercase() }, { -it.at })

/**
 * Orders everything ever shared for one student: their semester and course
 * first, then subjects they open or save, then what is new.
 * Nothing is left out; the least related simply comes last.
 */
fun rank(all: List<Paper>, course: String, sem: Int, mine: Set<String>, now: Long = System.currentTimeMillis()): List<Paper> {
    fun key(s: String) = s.trim().lowercase()
    val near = mine.map(::key).toSet()
    // Subjects of the student's own semester count as related wherever they turn up.
    val own = all.filter { it.sem == sem && (it.course == course || it.course == EVERYONE) }.map { key(it.subject) }.toSet()
    // Units shared on one day come in their order, and papers the newest first.
    val left = all.sortedWith(Comparator { a, b -> if (a.note && b.note) units.compare(a, b) else if (a.note != b.note) a.note.compareTo(b.note) else b.at.compareTo(a.at) }).map { p ->
        val s = key(p.subject)
        val days = ((now - p.at).coerceAtLeast(0) / 86_400_000).toDouble()
        var score = 24 * exp(-days / 21)
        if (p.course == course || p.course == EVERYONE) score += 34
        score += when (abs(p.sem - sem)) { 0 -> 40.0; 1 -> 10.0; else -> 0.0 }
        if (s in own) score += 22
        if (s in near) score += 14
        p to score
    }.sortedByDescending { it.second }.toMutableList()
    // One subject should not fill the screen when others are nearly as close.
    val out = ArrayList<Paper>(left.size)
    while (left.isNotEmpty()) {
        val recent = out.takeLast(4).map { key(it.subject) }
        var best = 0
        var top = Double.NEGATIVE_INFINITY
        for (i in 0 until minOf(left.size, 24)) {
            val v = left[i].second - 9.0 * recent.count { it == key(left[i].first.subject) }
            if (v > top) {
                top = v
                best = i
            }
        }
        out += left.removeAt(best).first
    }
    return out
}
