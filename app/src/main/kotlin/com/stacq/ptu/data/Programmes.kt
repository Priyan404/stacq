package com.stacq.ptu.data

import java.util.Calendar

class Programme(val name: String, val years: Int, val branches: List<String> = emptyList())

val programmes = listOf(
    Programme(
        "B.Tech", 4,
        listOf(
            "Computer Science and Engineering", "Information Technology", "Artificial Intelligence and Data Science", "Electronics and Communication",
            "Electrical and Electronics", "Electronics and Instrumentation", "Mechanical", "Mechatronics", "Civil", "Chemical",
        ),
    ),
    Programme("M.Tech", 2), Programme("MCA", 2), Programme("MBA", 2), Programme("M.Sc", 2),
)

val courses = programmes.flatMap { it.branches.ifEmpty { listOf(it.name) } }

private val brief = mapOf(
    "Computer Science and Engineering" to "CSE", "Information Technology" to "IT", "Electronics and Communication" to "ECE", "Electrical and Electronics" to "EEE",
    "Electronics and Instrumentation" to "EIE", "Mechanical" to "MECH", "Mechatronics" to "MCT", "Civil" to "CIVIL", "Chemical" to "CHEM",
    "Artificial Intelligence and Data Science" to "AI & DS",
)

/** As students say it: CSE, ECE. */
fun brief(course: String): String = brief[course] ?: course

/** The college year a course began in, for those so young that not every year of it has students yet. */
private val began = mapOf("Artificial Intelligence and Data Science" to 2026)

/** How many years of a course have students. A college year starts in July. */
fun yearsOf(course: String, now: Calendar = Calendar.getInstance()): Int {
    val all = programmes.find { it.name == course || course in it.branches }?.years ?: 4
    val first = began[course] ?: return all
    return (now.get(Calendar.YEAR) - (if (now.get(Calendar.MONTH) >= Calendar.JULY) 0 else 1) - first + 1).coerceIn(1, all)
}

fun semesters(course: String): Int = yearsOf(course) * 2

/** Whether a course is in its first year. */
fun isNew(course: String): Boolean = course in began && yearsOf(course) == 1
