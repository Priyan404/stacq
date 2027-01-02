package com.stacq.ptu

import com.stacq.ptu.data.answers
import com.stacq.ptu.data.EVERYONE
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.across
import com.stacq.ptu.data.before
import com.stacq.ptu.data.clipped
import com.stacq.ptu.data.codeIn
import com.stacq.ptu.data.courses
import com.stacq.ptu.data.curricula
import com.stacq.ptu.data.everySubject
import com.stacq.ptu.data.examined
import com.stacq.ptu.data.official
import com.stacq.ptu.data.placed
import com.stacq.ptu.data.programmes
import com.stacq.ptu.data.root
import com.stacq.ptu.data.shortName
import com.stacq.ptu.data.sought
import com.stacq.ptu.data.subjects
import com.stacq.ptu.data.terms
import com.stacq.ptu.data.trimmed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NamesTest {
    private val cse = "Computer Science and Engineering"
    private fun paper(id: String, subject: String, code: String, sem: Int, year: Int, course: String = cse, note: Boolean = false) =
        Paper(id, note, subject, code, course, sem, if (note) "Notes" else "End semester", if (note) 0 else year, 9, "u", "A", 1)

    @Test fun shortAsStudentsSayIt() {
        for ((name, short) in listOf(
            "Programming for Problem Solving" to "PPS", "Fundamentals of Computer Organization" to "FCO", "Essence of Indian Traditional Knowledge" to "EITK", "Design and Analysis of Algorithms" to "DAA",
            "Database Management Systems" to "DBMS", "Operating Systems Laboratory" to "OS Lab", "Physics Laboratory" to "Physics Lab", "Basic Engineering Skills Laboratory II" to "BES Lab II",
            "programming for problem solving" to "PPS",
        )) assertEquals(name, short, shortName(name, cse))
        assertEquals("PPS", shortName("Programming for Problem Solving", EVERYONE))
        // Short enough already, a short form already, or not in the syllabus: never guessed.
        for (name in listOf("Mathematics I", "Operating Systems", "English for Communication", "Fundamentals of VLSI System", "My Own Long Subject Name", "")) assertEquals(name, "", shortName(name, cse))
        assertEquals("English for Comm", trimmed("English for Communication"))
        assertEquals("Engg Graphics", trimmed("Engineering Graphics"))
    }

    /** Whatever the course, one short form is never used for two of its subjects. */
    @Test fun noShortFormMeansTwoThings() {
        val said = (courses + EVERYONE).map { course ->
            val names = everySubject.filter { if (course == EVERYONE) it.course in programmes[0].branches && it.sem in 1..2 else it.course == course }.map { it.name }.distinct()
            val by = names.map { it to shortName(it, course) }.filter { it.second.isNotEmpty() }.groupBy({ it.second }, { it.first })
            for ((short, all) in by) assertEquals("$course $short $all", 1, all.map { root(it, course) }.distinct().size)
            assertTrue(by.keys.all { it.isNotBlank() && it.length <= 40 })
            course to by.mapValues { it.value.first() }
        }
        java.io.File("build/short-names.txt").apply { parentFile.mkdirs() }.writeText(said.joinToString("\n\n") { (c, m) -> "$c\n" + m.entries.joinToString("\n") { "${it.key}  ${it.value}" } })
        assertTrue(said.sumOf { it.second.size } > 300)
    }

    @Test fun everyRenamedSubjectIsReal() {
        for (course in courses) {
            val own = curricula.filter { it.course == course }
            // Within one curriculum two subjects never become one.
            for (c in own) {
                val twice = c.lines.filter { it.sem > 0 && !it.chosen }.groupBy { root(it.name, course) }.filter { it.value.map { l -> l.name }.distinct().size > 1 }
                assertTrue("$course ${c.from} ${twice.values.map { l -> l.map { it.name } }}", twice.isEmpty())
            }
        }
        val links = courses.sumOf { course -> curricula.filter { it.course == course }.takeIf { it.size == 2 }?.let { (new, old) -> new.lines.count { l -> old.lines.any { root(it.name, course) == root(l.name, course) } } } ?: 0 }
        assertTrue("$links", links > 250)
        assertEquals(root("Database Systems", cse), root("Database Management System", cse))
        // In IT these are two subjects of one curriculum.
        assertTrue(root("Database Systems", "Information Technology") != root("Database Management Systems", "Information Technology"))
        assertTrue(root("Mathematics I", cse) != root("Mathematics II", cse))
        assertTrue(root("Data Structures", cse) != root("Data Structures Laboratory", cse))
    }

    @Test fun oldPapersStandWithTheNewSubject() {
        // Operating Systems was CS208 in semester 4 and is CSUC105 in semester 3.
        val old = paper("a", "Operating Systems", "CS208", 4, 2023)
        assertEquals(3, old.placed(cse).sem)
        val new = paper("b", "Operating Systems", "CSUC105", 3, 2025)
        val here = listOf(old, new).across(cse)
        assertEquals(listOf("a" to 3, "b" to 3), here.map { it.id to it.sem })
        val s = subjects(here, official(cse).filter { it.first == 3 }).single { it.name == "Operating Systems" }
        assertEquals(listOf("CSUC105", 2), listOf(s.code, s.papers.size))
        // Also without the syllabus beside them, as in the lists of Home.
        assertEquals(1, subjects(here).size)
        // Another name.
        val db = listOf(paper("c", "Database Management Systems", "CS210", 4, 2024), paper("d", "Database Systems", "CSUC111", 4, 2026)).across(cse)
        assertEquals(listOf("Database Systems" to 2), subjects(db, official(cse).filter { it.first == 4 }).filter { it.papers.isNotEmpty() }.map { it.name to it.papers.size })
        // The grid of the department has the old exam years of the subject too.
        val t = terms(cse, here, emptyList()).single { it.sem == 3 }
        val os = t.subjects.single { it.name == "Operating Systems" }
        assertTrue(2023 in t.years(os) && t.papers(os, 2023).size == 1)
        assertEquals(2022..9999, examined(cse, 3, "Operating Systems", "CSUC105"))
        // What is missing there gets the code it had that year.
        assertEquals("CS208", codeIn(2023, "Operating Systems", "CSUC105", cse))
        assertEquals("CSUC105", codeIn(2026, "Operating Systems", "CSUC105", cse))
        assertEquals("CS208" to 4, before("Operating Systems", "CSUC105", cse)?.let { it.code to it.sem })
        assertNull(before("Fundamentals of Computer Organization", "CSUC103", cse))
        // Nobody else's papers are moved.
        assertEquals(4, old.copy(course = "Civil").placed(cse).sem)
        assertEquals(6, paper("e", "Something New", "", 6, 2026).placed(cse).sem)
    }

    /** Those in the last year still follow the old curriculum, where a subject may stand in another semester. */
    @Test fun bothCurriculaSeeThePaper() {
        var both = 0
        for (course in courses) for (k in everySubject.filter { it.course == course && it.sem > 0 }) {
            val p = paper("x", k.name, k.code, k.sem, 2024, course)
            val at = listOf(p).across(course)
            assertTrue(at.isNotEmpty() && at.map { it.sem }.distinct().size == at.size)
            if (at.size > 1) both++
            // Moving it again changes nothing.
            assertEquals(at[0].sem, at[0].placed(course).sem)
        }
        assertTrue("$both", both > 0)
    }

    @Test fun searchKnowsBothNames() {
        val p = paper("a", "Database Management Systems", "CS210", 4, 2024)
        for (w in listOf("dbms", "csuc111", "cs210", "database")) assertTrue(w, p.matches(listOf(w)))
        assertTrue(!p.matches(listOf("physics")))
    }

    @Test fun whatSomebodyWasLookingFor() {
        fun first(typed: String, sem: Int = 1) = sought(typed, cse, sem).subjects.firstOrNull()?.name
        assertEquals("Programming for Problem Solving", first("pps 2023"))
        assertEquals("Fundamentals of Computer Organization", first("FCO question paper 2024"))
        assertEquals("Operating Systems", first("os"))
        assertEquals("Operating Systems", first("operating sytems 2022"))
        assertEquals("Operating Systems", first("cs208"))
        assertEquals("Mathematics I", first("maths"))
        assertEquals("Mathematics II", first("mathematics ii"))
        assertEquals("Database Systems", first("dbms notes"))
        assertEquals("Physics", first("phsyics"))
        assertNull(first("zebra crossing"))
        assertNull(first("question paper"))
        sought("dbms notes unit 3", cse, 1).let { assertEquals(listOf(true, 0, "dbms"), listOf(it.note, it.year, it.words)) }
        sought("PPS end sem 2023", cse, 1).let { assertEquals(listOf(false, 2023, "PPS"), listOf(it.note, it.year, it.words)) }
        for (course in courses) for (s in sought("engineering", course, 3).subjects) assertTrue(s.sem in 1..8)
    }
    @Test fun aRequestKnowsItsAnswer() {
        val w = com.stacq.ptu.data.Want("CSUC105", 3, 2023, "me", "Operating Systems", cse, 5_000_000)
        fun of(id: String, at: Long = 6_000_000, uid: String = "u", year: Int = 2023, subject: String = "Operating Systems", course: String = cse, note: Boolean = false) =
            Paper(id, note, subject, "CS208", course, 4, "End semester", if (note) 0 else year, 9, uid, "A", at)
        fun Want(year: Int) = com.stacq.ptu.data.Want("CSUC105", 3, year, "me", "Operating Systems", cse, 5_000_000)
        val all = listOf(of("yes"), of("mine", uid = "me"), of("before", at = 1), of("year", year = 2022), of("other", subject = "Physics"), of("far", course = "Civil"), of("note", note = true), of("all", course = EVERYONE))
        with(com.stacq.ptu.data.Want("", 1, 0, "")) { assertEquals("_1_0_", id) }
        assertEquals(listOf("yes", "all"), w.answers(all).map { it.id })
        assertEquals(listOf("note"), Want(0).answers(all).map { it.id })
    }

    @Test fun subjectsBetweenTwoCurriculaAreFound() {
        assertTrue(com.stacq.ptu.data.sought("compiler notes", cse, 2).subjects.any { it.name.contains("Compiler") })
    }

    @Test fun uploadersAreToldNowAndThen() {
        assertTrue(com.stacq.ptu.data.passed(0, 1) && com.stacq.ptu.data.passed(8, 11) && !com.stacq.ptu.data.passed(1, 4) && !com.stacq.ptu.data.passed(32, 32))
    }

    @Test fun clippedIsPlain() { assertNull(clipped("C++ and Java for Beginners")); assertNull(clipped("")) }
}
