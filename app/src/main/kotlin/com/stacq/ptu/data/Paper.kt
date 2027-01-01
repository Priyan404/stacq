package com.stacq.ptu.data

import java.util.Calendar

// Plain Kotlin without Android in it: the bulk uploader on a computer uses this file too.

/** Subjects shared by every course are stored under this name. */
const val EVERYONE = "All"
val paperTypes = listOf("End semester", "Mid semester", "CAT", "Quiz", "Model exam")
val noteTypes = listOf("Notes", "Question bank", "Slides", "Lab manual")

/** One shared file. [year] is the exam year, 0 for notes. */
data class Paper(
    val id: String, val note: Boolean, val subject: String, val code: String, val course: String, val sem: Int,
    val type: String, val year: Int, val size: Long, val uid: String, val by: String, val at: Long,
) {
    val detail get() = if (year > 0) "$type $year" else type
    fun matches(words: List<String>): Boolean {
        val hay = "$subject $code $type $year $by $course ${brief(course)} sem $sem semester $sem ${if (note) "notes study material" else "question paper"}".lowercase()
        // From the start of a word, so "cat" does not find "communication".
        val parts = hay.split(' ', '-', '(', ',')
        return words.all { w -> parts.any { it.startsWith(w) } }
    }

    fun fields(): Map<String, Any> = mapOf(
        "note" to note, "subject" to subject, "code" to code, "course" to course, "sem" to sem,
        "type" to type, "year" to year, "size" to size, "uid" to uid, "by" to by,
    )
}

fun thisYear(): Int = Calendar.getInstance().get(Calendar.YEAR)
