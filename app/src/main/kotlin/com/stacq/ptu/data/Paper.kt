package com.stacq.ptu.data

import java.util.Calendar

// Plain Kotlin without Android in it: the bulk uploader on a computer uses this file too.

/** Subjects shared by every course are stored under this name. */
const val EVERYONE = "All"
val paperTypes = listOf("End semester", "Mid semester", "CAT", "Quiz", "Model exam")
val noteTypes = listOf("Notes", "Question bank", "Slides", "Lab manual")

private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** After this many students reported a file it is out of sight until someone has looked at it. */
const val DOUBTS = 3

private val numbered = Regex("^Unit (\\d{1,2})(, .*)?$")

/** How the unit of some notes is written, such as "Unit 4, Complex functions". Both halves may be missing. */
fun unitOf(part: Int, topic: String) = listOfNotNull("Unit $part".takeIf { part > 0 }, topic.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() }).joinToString(", ").take(60)

/** One shared file. [year] is the exam year, 0 for notes. [unit] is the part of the subject that notes cover, empty for all of it. Only its owner still sees a [hidden] one. */
data class Paper(
    val id: String, val note: Boolean, val subject: String, val code: String, val course: String, val sem: Int,
    val type: String, val year: Int, val size: Long, val uid: String, val by: String, val at: Long, val hidden: Boolean = false, val unit: String = "",
) {
    val detail get() = if (year > 0) "$type $year" else if (unit.isEmpty()) type else "$unit, $type"
    /** The number of the unit, 0 if there is none. */
    val part get() = numbered.find(unit)?.groupValues?.get(1)?.toInt() ?: 0
    /** The unit without its number. */
    val topic get() = if (part > 0) unit.substringAfter(", ", "") else unit
    /** The type without what may follow it, such as the month in "End semester, May". */
    val base get() = type.substringBefore(',')
    /** The month of the exam, 0 if it is not known. */
    val month get() = months.indexOf(type.substringAfter(", ", "").take(3)) + 1
    private val parts by lazy {
        // Also as students say it: "os", "dbms".
        val short = initials(subject) + " " + initials(subject.replace("atabase", "ata base"))
        "$subject $short ${kin(subject, course).joinToString(" ") { "${it.name} ${initials(it.name)} ${it.code}" }} $code $unit $type $year $by $course ${brief(course)} sem $sem semester $sem ${if (note) "notes study material" else "question paper"}".lowercase().split(' ', '-', '(', ',')
    }
    /** From the start of a word, so "cat" does not find "communication". */
    fun matches(words: List<String>): Boolean = words.all { w -> parts.any { it.startsWith(w) } }

    fun fields(): Map<String, Any> = mapOf(
        "note" to note, "subject" to subject, "code" to code, "course" to course, "sem" to sem,
        "type" to type, "year" to year, "size" to size, "uid" to uid, "by" to by, "unit" to unit,
    )
}

/** The same exam of the same subject, if somebody shared it already. */
fun twin(p: Paper, all: List<Paper>): Paper? {
    fun tidy(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    return if (p.note) null else all.find {
        !it.note && it.year == p.year && it.base == p.base && (it.month == 0 || p.month == 0 || it.month == p.month) &&
            (p.code.isNotEmpty() && it.code == p.code || tidy(it.subject) == tidy(p.subject))
    }
}

fun thisYear(): Int = Calendar.getInstance().get(Calendar.YEAR)
