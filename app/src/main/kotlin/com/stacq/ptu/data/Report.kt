package com.stacq.ptu.data

import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import com.stacq.ptu.R
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One semester of the grid: its exam years, and the papers there are for every subject. */
class Term(val sem: Int, val years: List<Int>, val subjects: List<Subject>, private val held: Map<String, List<Int>>) {
    fun papers(s: Subject, year: Int) = s.papers.filter { it.year == year }
    /** Those of the years in which this subject was examined at all. */
    fun years(s: Subject) = held[s.key].orEmpty()
    val all = subjects.sumOf { years(it).size }
    val have = subjects.sumOf { s -> years(s).count { y -> s.papers.any { it.year == y } } }
    val share get() = if (all == 0) 0f else have.toFloat() / all
}

/** [more] are subjects outside the syllabus to have in it all the same, such as electives somebody asked for. */
fun terms(course: String, papers: List<Paper>, listed: List<Triple<Int, String, String>>, more: List<Triple<Int, String, String>> = emptyList()): List<Term> {
    val every = subjects(papers.filter { !it.note }, official(course, listed).let { l -> l + more.filter { m -> l.none { it.first == m.first && root(it.third, course) == root(m.third, course) } } })
    return (1..semesters(course)).map { sem ->
        val here = every.filter { it.sem == sem }
        val years = examYears(sem, here.flatMap { it.papers })
        Term(sem, years, here, here.associate { s ->
            val span = examined(course, sem, s.name, s.code)
            s.key to years.filter { y -> y in span || s.papers.any { it.year == y } }
        })
    }
}

/** Draws the report as a PDF of A4 pages. No student is named in it. */
suspend fun drawReport(context: Context, course: String, papers: List<Paper>, terms: List<Term>, wants: List<Want>, usage: Usage?, out: File) = withContext(Dispatchers.IO) {
    val pdf = PdfDocument()
    val font = ResourcesCompat.getFont(context, R.font.schibsted)
    fun pen(size: Float, weight: Int, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font
        textSize = size
        this.color = color
        fontVariationSettings = "'wght' $weight"
    }
    val ink = 0xFF0C0C0F.toInt()
    val grey = 0xFF63636C.toInt()
    val hero = pen(25f, 700, ink)
    val big = pen(27f, 700, ink)
    val head = pen(14f, 700, ink)
    val strong = pen(10.5f, 600, ink)
    val small = pen(9.5f, 400, grey)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val left = 44f
    val right = 595f - 44f
    val low = 842f - 60f
    var number = 0
    var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
    var y = 70f
    fun foot() = page.canvas.drawText("Stacq. Numbers only; no student is named. Page $number", left, 842f - 32f, small)
    fun room(need: Float) {
        if (y + need <= low) return
        foot()
        pdf.finishPage(page)
        page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
        y = 60f
    }
    /** As much of the text as fits. */
    fun fit(s: String, p: Paint, wide: Float) = if (p.measureText(s) <= wide) s else s.take(p.breakText(s, true, wide - p.measureText("…"), null)).trimEnd() + "…"
    fun figures(list: List<Pair<String, String>>) {
        room(62f)
        val w = (right - left) / 4
        list.forEachIndexed { i, (n, what) ->
            page.canvas.drawText(n, left + w * i, y + 24f, big)
            page.canvas.drawText(what, left + w * i, y + 40f, small)
        }
        y += 62f
    }
    fun title(s: String, next: Float) {
        room(34f + next)
        y += 14f
        page.canvas.drawText(s, left, y + 10f, head)
        y += 24f
    }

    val month = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    // One that stands in two semesters is still one paper.
    val each = papers.distinctBy { it.id }
    val asked = each.filter { !it.note }
    val all = terms.sumOf { it.all }
    val have = terms.sumOf { it.have }
    page.canvas.drawText(fit(course, hero, right - left), left, y, hero)
    y += 18f
    page.canvas.drawText("Question papers and study materials on Stacq, ${DateFormat.getDateInstance(DateFormat.LONG).format(Date())}", left, y, small)
    y += 24f
    figures(listOf("${asked.size}" to "question papers", "${each.size - asked.size}" to "study materials", "${terms.sumOf { it.subjects.size }}" to "subjects", (if (all == 0) "0%" else "${have * 100 / all}%") to "of the last five exams"))
    figures(
        listOf("${each.count { it.at >= month }}" to "shared this month", "${papers.distinctBy { it.uid }.size}" to "students have shared") +
            if (usage == null) emptyList() else listOf("${usage.students}" to "active students this month", "${usage.opens}" to "papers opened this month"),
    )

    for (t in terms.filter { it.subjects.isNotEmpty() }) {
        title("Semester ${t.sem}", 40f)
        val cell = 42f
        val start = right - 5 * cell
        t.years.forEachIndexed { i, year -> "$year".let { page.canvas.drawText(it, start + i * cell + (cell - small.measureText(it)) / 2, y + 6f, small) } }
        y += 14f
        for (s in t.subjects) {
            room(26f)
            page.canvas.drawText(fit(listOf(s.code, s.name).filter { it.isNotBlank() }.joinToString("  "), strong, start - left - 12f), left, y + 14f, strong)
            t.years.forEachIndexed { i, year ->
                if (year !in t.years(s)) return@forEachIndexed
                val n = t.papers(s, year).size
                fill.color = if (n > 0) 0xFFBFE5CF.toInt() else 0xFFEDEDF1.toInt()
                val x = start + i * cell
                page.canvas.drawRoundRect(RectF(x + 2f, y, x + cell - 2f, y + 20f), 5f, 5f, fill)
                if (n > 0) "$n".let { page.canvas.drawText(it, x + (cell - strong.measureText(it)) / 2, y + 14f, strong) }
            }
            y += 25f
        }
    }
    if (terms.any { it.subjects.isNotEmpty() }) {
        room(16f)
        y += 6f
        page.canvas.drawText("Green: number of papers there are. Grey: missing.", left, y + 4f, small)
        y += 14f
    }

    val missing = wants.groupBy { Triple(it.sem, it.key, it.year) }.mapNotNull { (k, w) ->
        val t = terms.find { it.sem == k.first }
        val s = t?.subjects?.find { it.key == k.second }
        if (s == null || k.third > 0 && t.papers(s, k.third).isNotEmpty()) null else "${s.name}, ${if (k.third > 0) k.third else "study material"}" to w.size
    }.sortedByDescending { it.second }.take(12)
    fun table(name: String, rows: List<Pair<String, String>>) {
        if (rows.isEmpty()) return
        title(name, 24f)
        rows.forEach { (a, b) ->
            room(20f)
            page.canvas.drawText(fit(a, strong, right - left - 120f), left, y + 11f, strong)
            page.canvas.drawText(b, right - small.measureText(b), y + 11f, small)
            y += 19f
        }
    }
    table("Missing papers students asked for", missing.map { it.first to if (it.second == 1) "1 student" else "${it.second} students" })
    if (usage != null) table("Opened most in ${SimpleDateFormat("MMMM", Locale.getDefault()).format(Date())}", usage.top.map { it.first to if (it.second == 1) "once" else "${it.second} times" })
    foot()
    pdf.finishPage(page)
    try {
        out.outputStream().use { pdf.writeTo(it) }
    } finally {
        pdf.close()
    }
}
