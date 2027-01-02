package com.stacq.ptu

import com.stacq.ptu.data.*
import org.junit.Assert.*
import org.junit.Test

class CoverTest {
    private fun sheet(vararg rows: String) = Sheet(rows.flatMapIndexed { i, r ->
        r.split("  ").filter { it.isNotBlank() }.map { p ->
            val (x, t) = if ('|' in p) p.split("|", limit = 2) else listOf("300", p)
            val l = x.trim().toFloat()
            Bit(t, l, 40f + i * 30, l + t.length * 11, 64f + i * 30)
        }
    }, 1000f, 1400f)

    private val cse = "Computer Science and Engineering"
    private val fco = Known("Fundamentals of Computer Organization", "CSUC103", cse, 1)

    @Test fun readsPtu() = assertEquals(
        Cover(true, "Fundamentals of Computer Organization", "CSUC103", cse, 1, "End semester", 2025, true),
        cover(sheet("PUDUCHERRY TECHNOLOGICAL UNIVERSITY", "B.TECH DEGREE EXAMINATION - NOV 2025", "FIRST SEMESTER", "Branch: Computer Science and Engineering", "CSUC103 - FUNDAMENTALS OF COMPUTER ORGANIZATION",
            "80|Time: Three Hours  820|Max. Marks: 60", "350|Part A - Answer ALL Questions.  820|5 x 2 = 10 Marks", "80|i.  140|What is an IT policy in III year?  900|CO1")),
    )

    @Test fun fillsOnlyWhatItSays() {
        val c = cover(sheet("PUDUCHERRY TECHNOLOGICAL UNIVERSITY", "B.TECH DEGREE EXAMINATION - NOV 2025", "80|Time: Three Hours  820|Max. Marks: 60", "350|Part A - Answer ALL Questions.  820|5 x 2 = 10 Marks", "80|i.  140|What is a bus?"))
        assertEquals(Cover(true, "", "", "", 0, "End semester", 2025, true), c)
    }

    @Test fun codeAndNameOnTheirOwnLines() {
        val c = cover(sheet("Reg. No: 21CS1034", "PONDICHERRY ENGINEERING COLLEGE", "CONTINUOUS ASSESSMENT TEST - II, April/May 2023", "80|Subject Code: MA 2O1  600|Semester: IV", "80|Subject Name: PROBABILITY AND", "80|QUEUING THEORY", "80|Department of Information Technology", "80|Duration: 90 min  820|Marks: 50", "80|1. Define probability."))
        assertEquals(Cover(true, "Probability and Queuing Theory", "MA201", "Information Technology", 4, "CAT", 2023, true), c)
    }

    @Test fun knownSubjectsGiveTheRest() {
        val c = cover(sheet("PUDUCHERRY TECHNOLOGICAL UNIVERSITY", "MID SEMESTER EXAMINATION, OCT 2024", "FUNDAMENTALS OF COMPUTFR ORGANIZATION", "80|Time: 1.5 Hours  820|Max. Marks: 30", "80|Part A"), listOf(fco))
        assertEquals(Cover(true, fco.name, "CSUC103", cse, 1, "Mid semester", 2024, true), c)
        assertEquals(fco.name, cover(sheet("END SEMESTER EXAMINATION", "CSUC1O3", "80|Time: 3 Hours"), listOf(fco)).subject)
    }

    @Test fun severalBranches() {
        fun of(line: String, own: String = "") = cover(sheet("B.TECH DEGREE EXAMINATION, MAY 2022", "II Year / II Semester", line, "BASIC CIVIL AND MECHANICAL ENGINEERING", "80|Time: 3 Hours  820|Max. Marks: 100", "80|PART A"), own = own)
        assertEquals(EVERYONE, of("(Common to all branches)").course)
        assertEquals("", of("(Common to CSE, IT and ECE)").course)
        assertEquals("Information Technology", of("(Common to CSE, IT and ECE)", "Information Technology").course)
        val c = of("Electrical and Electronics Engineering Branch")
        assertEquals(listOf("Electrical and Electronics", "Basic Civil and Mechanical Engineering", 4), listOf(c.course, c.subject, c.sem))
    }

    @Test fun aTableOfPapersIsNotTakenForAYear() {
        assertEquals(0, cover(sheet("END SEMESTER EXAMINATION", "Regulation 2021", "Academic year 2024-25", "80|Time: 3 Hours")).year)
        assertEquals(2024, cover(sheet("END SEMESTER EXAMINATION", "80|Date: 12.11.2024  600|Time: 3 Hours")).year)
    }

    @Test fun otherPagesDoNotStartAPaper() {
        assertFalse(cover(sheet("80|b.  130|Explain the time complexity of an algorithm.  900|CO2", "480|(OR)", "80|2.  130|Describe paging.  900|CO3")).starts)
        val notes = cover(sheet("UNIT I", "INTRODUCTION TO COMPUTERS", "80|A computer is a machine that takes 3 inputs."))
        assertFalse(notes.exam || notes.starts)
    }

    @Test fun names() {
        assertEquals("VLSI Design II", named("VLSI DESIGN II"))
        assertEquals("Programming in C", named(" PROGRAMMING IN C - "))
        assertEquals("Data Structures", named("Data Structures"))
    }

    /** What Windows really made of a photo. */
    @Test fun lettersReadForDigits() {
        val c = cover(sheet("MID SEMESTER EXAMINATION, SEP 2025", "SECOND SEMESTER (Common to all branches)", "MAUCIOI ENGINEERING MATHEMATICS 11", "80|Time: 1.5 Hours  820|Max. Marks: 30"))
        assertEquals(listOf("MAUC101", "Engineering Mathematics II", EVERYONE, 2), listOf(c.code, c.subject, c.course, c.sem))
        assertEquals("", cover(sheet("END SEMESTER EXAMINATION", "AUDIO AND RADIO ENGINEERING", "80|Time: 3 Hours")).code)
        assertEquals("", cover(sheet("UNIT I - INTRODUCTION TO DATA STRUCTURES", "80|A data structure is a way of organising data.")).subject)
    }

    private fun at(year: Int, month: Int) = java.util.Calendar.getInstance().apply { set(year, month, 15) }

    @Test fun curriculaAreWhole() {
        for (c in curricula) {
            assertTrue(c.course, c.course in courses)
            for (l in c.lines) {
                assertTrue("${c.course} ${l.code}", l.name.length in 2..60 && l.code.length in 2..12 && l.sem in 0..semesters(c.course))
                assertTrue(l.name, l.name.none { it == '*' } && l.name.first().let { it.isUpperCase() || it.isDigit() })
            }
        }
        for (course in courses - "M.Tech") for (sem in 1..semesters(course) - 1) assertTrue("$course $sem", syllabus(course, at(2027, 0)).any { it.first == sem })
    }

    @Test fun whatIsTaughtNow() {
        fun names(course: String, sem: Int) = syllabus(course, at(2027, 0)).filter { it.first == sem }.map { it.second }
        assertEquals(listOf("MAUC101", "CSUC103", "CYUC101", "CSUC101", "HSUA101"), names(cse, 1))
        // Those in the last year joined in 2023, under the curriculum before.
        assertTrue(names(cse, 7).none { it.startsWith("CSUC") } && names(cse, 7).isNotEmpty())
        assertEquals(2024..9999, examined(cse, 1, "Fundamentals of Computer Organization", "CSUC103"))
        // It was Database Management Systems before, first examined in 2022.
        assertEquals(2022, examined(cse, 4, "Database Systems", "CSUC111").first)
        assertEquals(0..9999, examined(cse, 4, "Something Else", ""))
    }

    /** PTU marks these out of 100 in class, or not at all, so there is never a question paper to miss. */
    @Test fun someSubjectsHaveNoSemesterExam() {
        val none = listOf("Indian Traditional Knowledge", "Universal Human Values", "Environmental Education", "Environmental Science", "Indian Constitution", "Professional Ethics")
        for (course in courses) for (s in syllabus(course, at(2027, 0))) assertTrue("$course ${s.third}", none.none { it in s.third })
        for (n in none) assertTrue(n, everySubject.any { n in it.name } && everySubject.filter { n in it.name }.none { it.asked })
    }

    @Test fun curriculaFillTheRest() {
        val all = known(emptyList())
        fun of(vararg rows: String) = cover(sheet("PUDUCHERRY TECHNOLOGICAL UNIVERSITY", *rows, "80|Time: 3 Hours  820|Max. Marks: 60", "80|Part A"), all, cse)
        // Only the code.
        of("B.TECH DEGREE EXAMINATION - NOV 2025", "CSUC103").let { assertEquals(listOf(fco.name, cse, 1), listOf(it.subject, it.course, it.sem)) }
        // Only the name, and the code of the curriculum of that year.
        of("B.TECH DEGREE EXAMINATION - NOV 2025", "FUNDAMENTALS OF COMPUTER ORGANIZATION").let { assertEquals(listOf("CSUC103", 1), listOf(it.code, it.sem)) }
        of("B.TECH DEGREE EXAMINATION - MAY 2025", "MATHEMATICS II").let { assertEquals(listOf("MAUC102", EVERYONE, 2), listOf(it.code, it.course, it.sem)) }
        // From before any of these curricula: nothing but the name is known.
        of("B.TECH DEGREE EXAMINATION - MAY 2015", "MATHEMATICS II").let { assertEquals(listOf("Mathematics II", "", 0), listOf(it.subject, it.code, it.sem)) }
        // The code once meant something else.
        of("B.TECH DEGREE EXAMINATION - MAY 2016", "Subject Code & Name: CS201 - THEORY OF KITES").let { assertEquals(listOf("Theory of Kites", "CS201"), listOf(it.subject, it.code)) }
    }

    @Test fun bannersTakeTurnsAtBeingFirst() {
        val keys = listOf("x7Kq0", "pP93a", "welcome", "missing", "find", "share")
        var last = ""
        val first = (1..6000).map { seed -> keys.minBy { com.stacq.ptu.screens.place(it, seed * 7919, last) }.also { assertTrue(it != last); last = it } }
        for (k in keys) assertTrue(k, first.count { it == k } in 800..1200)
        // One that comes later leaves the order of the others alone.
        fun order(l: List<String>) = l.sortedBy { com.stacq.ptu.screens.place(it, 42, null) }
        assertEquals(order(keys), order(keys + "late") - "late")
    }

    @Test fun theNewCourse() {
        val ai = "Artificial Intelligence and Data Science"
        val all = known(emptyList())
        fun of(own: String, vararg rows: String) = cover(sheet("PUDUCHERRY TECHNOLOGICAL UNIVERSITY", *rows, "80|Time: 3 Hours  820|Max. Marks: 60", "80|Part A"), all, own)
        of(ai, "B.TECH DEGREE EXAMINATION - NOV 2026", "ADUC101").let { assertEquals(listOf("Essentials of Artificial Intelligence and Data Science", ai, 1), listOf(it.subject, it.course, it.sem)) }
        assertEquals(ai, cover(sheet("B.TECH (ARTIFICIAL INTELLIGENCE AND DATA SCIENCE) DEGREE EXAMINATION, MAY 2026", "80|Max. Marks: 60", "80|Part A")).course)
        // Shared by all of B.Tech, with the new course and from before it.
        for (on in listOf("NOV 2026", "NOV 2025")) assertEquals(on, EVERYONE, of(cse, "B.TECH DEGREE EXAMINATION - $on", "MATHEMATICS I").course)
        assertEquals(EVERYONE to 1, shared("Mathematics I", cse))
        assertEquals(EVERYONE to 3, shared("Entrepreneurship", cse))
        assertEquals(listOf(1, 1, 2, 4, 4), listOf(at(2026, 8), at(2027, 0), at(2027, 6), at(2030, 0), at(2040, 0)).map { yearsOf(ai, it) })
        assertEquals(4, yearsOf(cse, at(2027, 0)))
        assertEquals(2026, examined(ai, 1, "Physics", "PHUC101").first)
    }

    @Test fun electivesAreKnownButNotExpected() {
        val all = known(emptyList())
        fun of(own: String, vararg rows: String) = cover(sheet("PUDUCHERRY TECHNOLOGICAL UNIVERSITY", *rows, "80|Time: 3 Hours  820|Max. Marks: 60", "80|Part A"), all, own)
        of(cse, "B.TECH DEGREE EXAMINATION - NOV 2025", "CSY10").let { assertEquals(listOf("Machine Learning", cse, 7), listOf(it.subject, it.course, it.sem)) }
        of(cse, "B.TECH DEGREE EXAMINATION - NOV 2026", "CSUE104").let { assertEquals(listOf("Data Warehousing and Data Mining", cse, 5), listOf(it.subject, it.course, it.sem)) }
        of("M.Tech", "M.TECH DEGREE EXAMINATION - NOV 2023", "CS269").let { assertEquals(listOf("Ethical Hacking", "M.Tech", 2), listOf(it.subject, it.course, it.sem)) }
        for (course in courses) assertTrue(course, syllabus(course, at(2027, 0)).none { it.second.startsWith("CSY") || it.second.startsWith("CSUE") })
        assertTrue(syllabus("M.Tech", at(2027, 0)).isEmpty())
        assertTrue(all.any { it.code == "MA205" && it.name.startsWith("Linear Algebra") })
    }

    @Test fun oneNameIsOneSubject() {
        val old = Paper("a", false, "Operating Systems", "CS999", cse, 3, "End semester", 2023, 1, "u", "n", 0)
        val s = subjects(listOf(old), listOf(Triple(3, "CSUC105", "Operating Systems")))
        assertEquals(listOf("CSUC105" to 1), s.map { it.key to it.papers.size })
    }

    @Test fun hintsFromFolders() {
        val h = hints("PTU papers/CSE/3rd sem/FCO_nov2023_endsem.pdf")
        assertEquals(Cover(true, "", "", cse, 3, "End semester", 2023), h)
        assertEquals("Question bank" to false, hints("ece/DSP question bank.pdf").let { it.type to it.exam })
        assertEquals(Cover(), hints("IMG_20240512_101112.jpg"))
    }
}

class PlacedTest {
    private fun paper(subject: String, sem: Int, type: String = "End semester, May", course: String = EVERYONE, year: Int = 2022) = Paper("x", false, subject, "", course, sem, type, year, 1, "u", "n", 0)

    @Test fun everyBranchSeesItsOwnSemester() {
        val physics = paper("Physics", 2)
        assertEquals(2, physics.placed("Computer Science and Engineering").sem)
        assertEquals(1, physics.placed("Electronics and Communication").sem)
        assertEquals(1, paper("Chemistry", 2).placed("Computer Science and Engineering").sem)
        // Nobody else's list is touched, and what the curriculum does not know stays where it was put.
        assertEquals(2, paper("Physics", 2, course = "Civil").placed("Electronics and Communication").sem)
        assertEquals(2, paper("Basic Electrical Engineering", 2).placed("Computer Science and Engineering").sem)
    }

    @Test fun monthFollowsTheType() {
        val may = paper("Physics", 2); val nov = paper("Physics", 2, "End semester, Nov"); val none = paper("Physics", 2, "End semester")
        assertEquals("End semester, May 2022", may.detail)
        assertEquals("End semester" to 5, may.base to may.month)
        assertEquals("End semester" to 0, none.base to none.month)
        assertEquals(listOf(nov, may, none), listOf(none, may, nov).sortedWith(orderly("Civil")))
    }

    @Test fun unitsStandInOrder() {
        fun n(unit: String, type: String = "Notes", subject: String = "Physics", at: Long = 0) = Paper(subject + unit + type, true, subject, "", EVERYONE, 1, type, 0, 1, "u", "n", at, unit = unit)
        val list = listOf(n("Formulas", at = 9), n("Unit 10"), n("Unit 2, Dielectrics", "Slides"), n("Unit 1, Waves", subject = "Chemistry"), n("Unit 2, Dielectrics"), n("Unit 1, Fields", at = 5))
        val want = listOf("Unit 1, Fields", "Unit 2, Dielectrics", "Unit 2, Dielectrics", "Unit 10", "Formulas")
        assertEquals(want + "Unit 1, Waves", together(list).map { it.unit })
        assertEquals(listOf("Unit 1, Waves") + want, list.sortedWith(orderly("Civil")).map { it.unit })
        assertEquals("Notes", together(list)[1].type)
        // Sliding through a day: one of each subject in turn.
        assertEquals(listOf("Unit 1, Fields", "Unit 1, Waves") + want.drop(1), mixed(list).map { it.unit })
        assertEquals(want, rank(list, "Civil", 1, emptySet(), 99).filter { it.subject == "Physics" }.map { it.unit })
        n("Unit 2, Dielectrics").let { assertEquals(2 to "Dielectrics", it.part to it.topic) }
        n("Unit 3").let { assertEquals(3 to "", it.part to it.topic) }
        n("Cycle 1, record").let { assertEquals(0 to "Cycle 1, record", it.part to it.topic) }
        assertEquals("Unit 4, Complex functions", unitOf(4, "  Complex   functions "))
        assertEquals("", unitOf(0, " "))
    }
}
