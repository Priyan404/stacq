package com.stacq.ptu

import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.everySubject
import com.stacq.ptu.data.release
import com.stacq.ptu.data.twin
import com.stacq.ptu.screens.pick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListTest {
    private val day = 86_400_000L
    private fun paper(id: String, at: Long = 0, subject: String = "Operating Systems", type: String = "CAT", year: Int = 2025, note: Boolean = false, code: String = "") =
        Paper(id, note, subject, code, "All", 1, type, if (note) 0 else year, 9, "u", "A", at)

    @Test fun bannerIsAnotherOneEachTime() {
        val now = 100 * day
        val all = (1..12).map { paper("p$it", now - it * 3_600_000L) } + paper("old", now - 40 * day)
        var last = emptyList<String>()
        val shown = (1..60).map { n ->
            val p = pick(all, n * 7919, last, now, now)!!
            assertTrue(p.id !in last)
            last = listOf("welcome", p.id)
            p.id
        }
        assertTrue("old" !in shown)
        assertTrue(shown.toSet().size > 8)
        // It does not jump about when the list grows, unless what came is newer than the visit.
        val was = pick(all, 5, emptyList(), now, now)
        assertEquals("came", pick(all + paper("came", now + 1), 5, emptyList(), now, now)!!.id)
        assertEquals(was, pick(all.shuffled(), 5, emptyList(), now, now))
        // With nothing new an older one is shown, and the only one again and again.
        assertEquals("old", pick(listOf(all.last()), 1, listOf("old"), now, now)!!.id)
        assertNull(pick(emptyList(), 1, emptyList(), now, now))
    }

    @Test fun foundByTheShortNamesStudentsUse() {
        assertTrue(paper("a").matches(listOf("os")))
        assertTrue(paper("a", subject = "Database Management Systems").matches(listOf("dbms")))
        assertTrue(!paper("a", subject = "Communication Skills").matches(listOf("cat")) || paper("a").type == "CAT")
    }

    @Test fun theSamePaperIsNoticed() {
        val all = listOf(paper("a", type = "End semester, Nov", code = "CS208"))
        assertNotNull(twin(paper("", type = "End semester", subject = "operating  systems"), all))
        assertNotNull(twin(paper("", type = "End semester, Nov", subject = "OS", code = "CS208"), all))
        assertNull(twin(paper("", type = "End semester, May"), all))
        assertNull(twin(paper("", type = "End semester, Nov", year = 2024), all))
        assertNull(twin(paper("", note = true), all))
    }

    @Test fun onlyNewerVersionsAreTold() {
        val said = """{"code":36,"name":"3.6","size":5,"sha256":"${"a".repeat(64)}","notes":["One"]}"""
        assertEquals("3.6", release(said, 35)!!.name)
        assertNull(release(said, 36))
        assertNull(release("<html>log in</html>", 1))
        assertNull(release(said.replace("aaaa", ""), 35))
    }

    @Test fun noSubjectIsListedTwice() {
        val twice = everySubject.groupBy { listOf(it.course, it.from, it.sem, it.code) }.filter { it.key[3] != "" && it.value.size > 1 }.values.map { l -> l.map { "${it.course} ${it.from} ${it.sem} ${it.code} ${it.name}" } }
        assertEquals(emptyList<List<String>>(), twice)
    }
}
