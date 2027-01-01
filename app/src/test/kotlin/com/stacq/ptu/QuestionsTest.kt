package com.stacq.ptu

import com.stacq.ptu.data.*
import org.junit.Assert.*
import org.junit.Test

class QuestionsTest {
    /** Lines as "x|text" pieces, laid out like the real papers: numbers, question, marks and outcome columns. */
    private fun sheet(vararg rows: String, tilt: Float = 0f) = Sheet(rows.flatMapIndexed { i, r ->
        r.split("  ").filter { it.isNotBlank() }.map { p ->
            val (x, t) = p.split("|", limit = 2)
            val l = x.trim().toFloat()
            val y = 40f + i * 30 + l * tilt
            Bit(t, l, y, l + t.length * 11, y + 24)
        }
    }, 1000f, 1400f)

    private val fco = arrayOf(
        "300|PUDUCHERRY TECHNOLOGICAL UNIVERSITY", "320|B.TECH DEGREE EXAMINATION - NOV 2025", "80|Time: Three Hours  820|Max. Marks: 60",
        "350|Part A - Answer ALL Questions.  820|5 x 2 = 10 Marks", "80|No.  450|Question  900|CO",
        "80|i.  140|A program contains 100 instructions. Of these, 25% of the instructions require 4  900|CO1", "140|clock cycles, 40% require 5 clock cycles, and the remaining instructions require 3", "140|clock cycles. Find the total time required to execute the program.",
        "80|ii.,  140|Consider a 4-segment pipeline with stage delays (4 ns, 8 ns, 10 ns, 7 ns). Find the  900|CO2", "140|time taken to execute 100 tasks in the above pipeline.",
        "80|iii.  140|Let X = 29 and Y = 34. Find X-Y and Y-X using 2's complement technique.  900|CO4", "80|iv,  140|What is double data rate SDRAM?  900|C05", "80|v.  140|Compare synchronous and asynchronous bus.  900|CO5",
        "350|Part B - Answer ALL Questions.  820|5 x 8 = 40 Marks", "80|No  450|Question  820|Marks  900|CO",
        "80|1.  130|a.  170|Simplify the Boolean function using K-map  830|4  900|CO1", "170|F(A,B,C,D) = (0,1,2,5,8,9,10)", "130|b.  170|Explain the working of a master slave flip flop.  830|4  900|CO1", "480|(OR)",
        "80|2.  170|Describe the stages of an instruction pipeline and its hazards.  830|8  900|CO2",
    )

    @Test fun readsARealLayout() {
        for (tilt in listOf(0f, 0.012f)) {
            val q = questions(listOf(sheet(*fco, tilt = tilt)))
            assertEquals(listOf("i", "ii", "iii", "iv", "v", "1a", "1b", "2"), q.map { it.n })
            assertEquals(listOf(2, 2, 2, 2, 2, 4, 4, 8), q.map { it.marks })
            assertEquals("AAAAABBB", q.joinToString("") { it.part })
            assertEquals("What is double data rate SDRAM?", q[3].text)
            assertTrue(q[0].text, q[0].text.endsWith("execute the program.") && "CO1" !in q[0].text)
            assertEquals("Simplify the Boolean function using K-map F(A,B,C,D) = (0,1,2,5,8,9,10)", q[5].text)
            assertTrue(q.zipWithNext().all { (a, b) -> a.top < b.top })
        }
    }

    /** What the reader really made of a tilted page. */
    @Test fun mendsWhatWasReadWrongly() {
        val q = questions(listOf(sheet(
            "350|Part A - Answer ALL Questions.  820|5 x 2 = 10 Marks", "80|i.  140|What is a pointer?  900|CO1", "140|Define recursion.  900|CO2", "80|ii.  140|What is a structure in C?  900|CO3",
            "80|iv.  140|List the storage classes.  900|CO4", "80|V.  140|What is a union?  900|CO5",
            "350|Part B - Answer ALL Questions.  820|5 x 10 = 50 Marks",
            "80|1.  130|a Using Karnaugh map, simplify the Boolean function F(A,B,C,D) =  830|10  900|CO1", "170|(1,3,7,11,15).", "480|(OR)", "130|b.  170|Explain string handling functions.  830|10  900|CO1",
            "80|2.  170|Explain virtual memory with paging.  830|10  900|CO2", "480|(OR)", "130|b.  170|Compare memory mapped and isolated I/O.  830|10  900|CO2",
        )))
        assertEquals(listOf("i", "ii", "iii", "iv", "v", "1a", "1b", "2a", "2b"), q.map { it.n })
        assertEquals("Using Karnaugh map, simplify the Boolean function F(A,B,C,D) = (1,3,7,11,15).", q[5].text)
        assertEquals("Define recursion.", q[1].text)
    }

    @Test fun numbersLettersWhoseNumberWasMissed() {
        val q = questions(listOf(sheet("350|Part B - Answer ALL Questions.  820|2 x 10 = 20 Marks", "130|a.  170|Explain the hazards in an instruction pipeline.  900|CO1", "130|b.  170|Describe cache mapping techniques in detail.  900|CO1", "80|12.  130|a.  170|Explain Booth multiplication algorithm.  900|CO2")))
        assertEquals(listOf("11a", "11b", "12a"), q.map { it.n })
    }

    /** What Windows really made of a photo and a scan. */
    @Test fun mendsWhatWindowsMissed() {
        val q = questions(listOf(sheet(
            "350|Part A - Answer ALL Questions.  820|5 x 2  920|10 Marks", "140|What is a data bus?  900|COI", "80|ii.  140|Define cache memory.  900|C02", "80|iii.  140|What is meant by pipelining?  900|C03",
            "140|List any two addressing modes.  900|C 04", "140|What is an interrupt?  900|cos",
            "350|Part B - Answer ALL Questions.  820|5x 10=50 Marks", "80|1.  130|a.  170|Explain the hazards in an instruction pipeline.  830|10  900|COI", "480|(OR)", "80|l.  130|b.  170|Describe cache mapping techniques in detail.  830|10  900|COI",
            "80|2.  130|a,  170|Explain Booth multiplication algorithm.  830|10  900|C02",
        )))
        assertEquals(listOf("i", "ii", "iii", "iv", "v", "1a", "1b", "2a"), q.map { it.n })
        assertEquals(listOf(2, 2, 2, 2, 2, 10, 10, 10), q.map { it.marks })
        assertEquals("What is an interrupt?", q[4].text)
    }

    @Test fun readsPlainNumbersAcrossPages() {
        val q = questions(listOf(
            sheet("80|PART A (10 x 2 = 20 marks)", "80|1. Define Ohm's law with its units.", "80|2. State Kirchhoff's current law.", "110|5 volts are applied in this case.", "80|3. What is resonance in circuits? (2)"),
            sheet("80|across a series network.", "80|PART B (5 x 16 = 80 marks)", "80|11. (a) Derive the expression for resonance. [CO2, K3]", "80|OR", "110|(b) Explain mesh analysis with an example. (16)", "400|*****", "400|Page 2 of 2"),
        ))
        assertEquals(listOf("1", "2", "3", "11a", "11b"), q.map { it.n })
        assertTrue(q[1].text.endsWith("in this case."))
        assertEquals("What is resonance in circuits? across a series network.", q[2].text)
        assertEquals(listOf(2, 2, 2, 16, 16), q.map { it.marks })
        assertEquals(1, q[4].page)
    }

    @Test fun findsNothingInOtherText() = assertEquals(0, questions(listOf(sheet("80|Lecture notes on pipelines", "80|These are only words."), Sheet(emptyList(), 100f, 100f))).size)

    private fun paper(id: String, year: Int, subject: String = "FCO", code: String = "CS1") = Paper(id, false, subject, code, "C", 1, "End semester", year, 1, "u", "U", 1)
    private fun asked(id: String, year: Int, text: String, marks: Int = 8, part: String = "B") = Asked(paper(id, year), Question("1", text, marks, part, 0, 0f))

    @Test fun groupsTheSameQuestion() {
        val r = repeats(listOf(
            asked("a", 2021, "Explain the stages of an instruction pipeline and its hazards."), asked("b", 2022, "Describe instruction pipeline hazards and stages in detail"),
            asked("c", 2023, "Discuss the instruction pipelne stages with hazards."), asked("d", 2024, "What are the hazards in instruction pipeline? List its stages."),
            asked("a", 2021, "Explain cache memory mapping techniques."), asked("c", 2023, "Write short notes on the various cache mapping techniques of memory"),
            asked("b", 2022, "Simplify the Boolean function using K-map F(A,B,C) = (0,1,2)"), asked("d", 2024, "Simplify using Karnaugh map the Boolean function F(A,B,C,D) = (1,3,5,7)"),
            asked("a", 2021, "Compare RISC and CISC."), asked("b", 2022, "Explain virtual memory with paging."), asked("d", 2024, "Explain the memory hierarchy."),
        ))
        assertEquals(listOf(4, 2, 2, 1, 1, 1), r.map { it.times })
        assertEquals(listOf(2024, 2023, 2022, 2021), r[0].years)
    }

    @Test fun twiceInOnePaperIsNotARepeat() = assertEquals(1, repeats(listOf(asked("a", 2021, "Compare RISC and CISC."), asked("a", 2021, "Compare CISC and RISC"))).single().times)

    @Test fun asksForAnOpinionOnlyNowAndThen() {
        val day = 86_400_000L
        val t = 1_000 * day
        assertFalse(due(t, t - 2 * day, 50, 0, 0, false))
        assertFalse(due(t, t - 9 * day, 7, 0, 0, false))
        assertTrue(due(t, t - 3 * day, 8, 0, 0, false))
        // Asked before: a month later if they said not now, three if they answered, and only with more use.
        assertFalse(due(t, 1, 30, t - 29 * day, 8, false))
        assertTrue(due(t, 1, 30, t - 30 * day, 8, false))
        assertFalse(due(t, 1, 17, t - 60 * day, 8, false))
        assertFalse(due(t, 1, 30, t - 60 * day, 8, true))
        assertTrue(due(t, 1, 30, t - 90 * day, 8, true))
    }

    @Test fun homeShowsTheSubjectsThatRepeatMostFirst() {
        fun many(vararg times: Int) = times.map { n -> Repeat((0 until n).map { asked("$n$it", 2024 - it, "Explain it") }) }
        val s = listOf("a", "b", "c", "d").map { Subject(it, it, "", 1, emptyList()) }
        val t = com.stacq.ptu.screens.askers(s, mapOf("a" to many(1, 1, 1), "b" to many(2, 1), "c" to many(3, 2), "d" to emptyList()))
        assertEquals(listOf("c", "b", "a"), t.map { it.subject.key })
        assertEquals(listOf(2, 1, 0), t.map { it.again })
        assertEquals(listOf(2, 2, 3), t.map { it.all })
    }

    @Test fun homeShowsWhatIsMissing() {
        val a = Subject("a", "Physics", "PH1", 1, listOf(paper("a", 2025)))
        val b = Subject("b", "Maths", "MA1", 1, emptyList())
        val c = Subject("c", "Chemistry", "CY1", 1, listOf(paper("c", 2025), paper("d", 2024)))
        val t = Term(1, listOf(2025, 2024), listOf(a, b, c), listOf("a", "b", "c").associateWith { listOf(2025, 2024) })
        assertEquals(listOf("Maths" to listOf(2025, 2024), "Physics" to listOf(2024)), com.stacq.ptu.screens.gaps(t).map { it.subject.name to it.years })
    }

    @Test fun subjectsMeetByCodeOrName() {
        val list = subjects(listOf(paper("a", 2021, "FCO", "CSUC 103"), paper("b", 2022, "Fundamentals of Computer Organization", "CSUC103"), paper("c", 2023, "fco", ""), paper("d", 2023, "Physics", "")),
            listOf(Triple(1, "CSUC103", "Fundamentals of Computer Organization"), Triple(2, "MA2", "Maths")))
        assertEquals(listOf("Fundamentals of Computer Organization", "Physics", "Maths"), list.map { it.name })
        assertEquals(listOf(3, 1, 0), list.map { it.papers.size })
    }

    @Test fun shortFormsMeetTheFullName() {
        val full = "Fundamentals of Computer Organization"
        val list = shelves(listOf(paper("p", 2022, "Physics", ""), paper("a", 2021, "FCO", ""), paper("b", 2024, full, "CSUC103"), paper("c", 2023, "FCO", "")))
        assertEquals(listOf("Physics", full), list.map { it.name })
        assertEquals(listOf(2024, 2023, 2021), list[1].papers.map { it.year })
        assertEquals(full, list.called("fco")?.name)
        assertEquals(full, list.called("csuc 103")?.name)
        assertNull(list.called("Maths"))
        // Two subjects with the same short form are left apart.
        assertEquals(3, shelves(listOf(paper("a", 2021, "DS", ""), paper("b", 2021, "Data Structures", ""), paper("c", 2021, "Digital Systems", ""))).size)
    }
}

class SubjectLinesTest {
    @Test fun readsASyllabus() = assertEquals(
        listOf("CS201" to "Data Structures", "CSUC103" to "Fundamentals of Computer Organization", "" to "Engineering Physics", "MA101" to "Maths II"),
        subjectLines("1. CS201 Data Structures\nCSUC103 - Fundamentals of Computer Organization\n\nEngineering Physics\nMA 101\tMaths II\n12"),
    )
}
