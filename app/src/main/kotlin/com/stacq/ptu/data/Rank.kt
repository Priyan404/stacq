package com.stacq.ptu.data

import kotlin.math.abs
import kotlin.math.exp

/** How a searched or filtered list stands: the student's own course first, by semester and subject, the newest exam first. */
fun orderly(course: String): Comparator<Paper> = compareBy<Paper>({ it.course != course && it.course != EVERYONE }, { it.sem }, { it.subject.trim().lowercase() }, { it.note }, { -it.year }, { (paperTypes + noteTypes).indexOf(it.base) }, { -it.month }, { -it.at })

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
    val left = all.map { p ->
        val s = key(p.subject)
        val days = (now - p.at).coerceAtLeast(0) / 86_400_000.0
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
