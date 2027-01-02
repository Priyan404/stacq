package com.stacq.ptu.data

import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.stacq.ptu.BuildConfig
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.stacq.ptu.data.Web.number
import com.stacq.ptu.data.Web.text
import java.io.IOException
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A paper a student is missing: the exam of [year], or study material if that is 0. */
class Want(val key: String, val sem: Int, val year: Int, val uid: String, val subject: String = "", val course: String = "", val at: Long = 0) {
    val id get() = "${uid}_${sem}_${year}_$key"
}

/** What others have shared since it was asked for, also under an older name or code of the subject. */
fun Want.answers(all: List<Paper>): List<Paper> = all.filter { p ->
    // The clock of a phone may be a little ahead.
    p.uid != uid && p.at > at - 600_000 && (p.course == course || p.course == EVERYONE) && (if (year == 0) p.note else !p.note && p.year == year) && root(p.subject, course) == root(subject, course)
}

/** What one course uses in one month. Numbers only. */
class Usage(val students: Int, val opens: Int, val top: List<Pair<String, Int>>)

/** The exam years to look for: the last five, counting a year only once its exam has been held. */
fun examYears(sem: Int, papers: List<Paper>): List<Int> {
    val now = Calendar.getInstance()
    // Odd semesters end in November, even ones in May.
    val held = now.get(Calendar.MONTH) >= if (sem % 2 == 1) Calendar.NOVEMBER else Calendar.MAY
    val last = maxOf(now.get(Calendar.YEAR) - if (held) 0 else 1, papers.maxOfOrNull { it.year }?.coerceAtMost(now.get(Calendar.YEAR)) ?: 0)
    return (0..4).map { last - it }
}

/** Lines like "CS201 Data Structures", as copied from a syllabus. */
fun subjectLines(typed: String): List<Pair<String, String>> = typed.lines().mapNotNull { raw ->
    val line = raw.trim().replace(Regex("^\\d{1,2}[.)]\\s+"), "").replace(Regex("[\\t|;]+"), " ").replace(Regex("\\s+"), " ")
    val code = Regex("^(?=[A-Za-z]*\\d)[A-Za-z0-9]{3,12}\\b|^[A-Za-z]{2,5}\\s?\\d{2,5}\\b").find(line)?.value.orEmpty()
    val name = line.removePrefix(code).trim(' ', '-', '–', ':', ',').take(60)
    if (name.count(Char::isLetter) < 2) null else code.replace(" ", "").uppercase().take(12) to name
}.distinct().take(20)

/** What the Department page and its report are made from. */
class Office(private val uid: String, private val course: String, private val prefs: SharedPreferences) {
    private val scope = MainScope()

    /** The listed subjects of the courses asked about so far. */
    val lists = mutableStateMapOf<String, List<Triple<Int, String, String>>>()

    private suspend fun <T> web(work: suspend () -> T): T = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("Stacq", "office: ${e.javaClass.simpleName}: ${e.message}")
        throw Problem(why(e))
    }

    private fun want(f: JSONObject): Want? = try {
        fun s(k: String) = f.getJSONObject(k).getString("stringValue")
        Want(s("key"), f.getJSONObject("sem").getInt("integerValue"), f.getJSONObject("year").getInt("integerValue"), s("uid"), s("subject"), s("course"),
            f.optJSONObject("at")?.optString("timestampValue")?.takeIf { it.isNotEmpty() }?.let { java.time.Instant.parse(it).toEpochMilli() } ?: 0)
    } catch (_: JSONException) {
        null
    }

    suspend fun wants(course: String): List<Want> = web { Web.find("wants", "course", text(course)).mapNotNull { want(it.second) } }

    suspend fun ask(course: String, s: Subject, year: Int) {
        val w = Want(s.key.take(60), s.sem, year, uid, s.name.take(60), course, System.currentTimeMillis())
        web {
            Web.put("wants/${w.id}", JSONObject().put("course", text(course)).put("key", text(w.key)).put("subject", text(w.subject)).put("sem", number(w.sem)).put("year", number(year)).put("uid", text(uid)))
        }
        settled = settled - w.id
        keepMine(mine.filter { it.id != w.id } + w)
    }

    suspend fun unask(s: Subject, year: Int) {
        val id = Want(s.key.take(60), s.sem, year, uid).id
        web { Web.erase("wants/$id") }
        keepMine(mine.filter { it.id != id })
    }

    /** What this student asked for and has not got yet. A copy is on the phone, so looking costs nothing. */
    var mine by mutableStateOf(readMine()); private set
    /** Those that were answered. Kept until they are gone from the database too, so nobody is told twice. */
    private var settled: Set<String>
        get() = prefs.getStringSet("wants_settled", null).orEmpty()
        set(ids) = prefs.edit { putStringSet("wants_settled", ids) }
    /** Papers that came because this student had asked, newest first. */
    var came by mutableStateOf(prefs.getString("came", "").orEmpty().split(' ').filter { it.isNotEmpty() }); private set

    private fun readMine(): List<Want> = try {
        JSONArray(prefs.getString("wants", "[]")).let { a -> (0 until a.length()).map { a.getJSONArray(it) }.map { Want(it.getString(0), it.getInt(1), it.getInt(2), uid, it.getString(3), it.getString(4), it.getLong(5)) } }
    } catch (_: JSONException) {
        emptyList()
    }

    private fun keepMine(all: List<Want>) {
        mine = all
        prefs.edit { putString("wants", JSONArray(all.map { JSONArray(listOf(it.key, it.sem, it.year, it.subject, it.course, it.at)) }).toString()) }
    }

    /** Once a day the database is asked too, for what was asked for on another phone. */
    suspend fun own() {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("wants_at", 0) in 0..20 * 3_600_000L) return
        val all = web { Web.find("wants", "uid", text(uid)).mapNotNull { want(it.second) } }
        keepMine(all.filter { it.id !in settled })
        prefs.edit { putLong("wants_at", now) }
        for (w in all) if (w.id in settled) clear(w.id)
        settled = settled.filter { id -> all.any { it.id == id } }.toSet()
    }

    private fun clear(id: String) = scope.launch {
        try {
            Web.erase("wants/$id")
            settled = settled - id
        } catch (e: IOException) {
            Log.w("Stacq", "settle: ${e.message}")
        }
    }

    /** The student was told that [papers] came for these. */
    fun settle(wants: List<Want>, papers: List<Paper>) {
        settled = settled + wants.map { it.id }
        keepMine(mine.filter { w -> wants.none { it.id == w.id } })
        came = (papers.map { it.id } + came).distinct().take(12)
        prefs.edit { putString("came", came.joinToString(" ")) }
        wants.forEach { clear(it.id) }
    }

    /** The subjects of a course, if someone has listed them: semester, code, name. */
    suspend fun list(course: String): List<Triple<Int, String, String>> = web {
        val s = Web.get("subjects/$course")?.optJSONObject("list")?.optString("stringValue") ?: return@web emptyList()
        try {
            JSONArray(s).let { a -> (0 until a.length()).map { a.getJSONArray(it) }.map { Triple(it.getInt(0), it.getString(1), it.getString(2)) } }
        } catch (_: JSONException) {
            emptyList()
        }.also { lists[course] = it }
    }

    suspend fun setList(course: String, all: List<Triple<Int, String, String>>) {
        web { Web.put("subjects/$course", JSONObject().put("list", text(JSONArray(all.map { JSONArray(listOf(it.first, it.second, it.third)) }).toString()))) }
        lists[course] = all
    }

    /** Whether this student runs Stacq. The rules decide what they may do; this only decides what is shown. */
    suspend fun runs(): Boolean = web { Web.get("admins/$uid") != null }

    private fun month(): String = Calendar.getInstance().let { String.format(Locale.US, "%04d%02d", it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1) }

    suspend fun usage(course: String): Usage = web {
        val all = Web.find("usage", "month", text(month())).map { it.second }.filter { it.optJSONObject("course")?.optString("stringValue") == course }
        val by = HashMap<String, Int>()
        all.forEach { f ->
            f.optJSONObject("subjects")?.optJSONObject("mapValue")?.optJSONObject("fields")?.let { m -> m.keys().forEach { k -> by.merge(k, m.getJSONObject(k).optInt("integerValue"), Int::plus) } }
        }
        Usage(all.size, all.sumOf { it.optJSONObject("opens")?.optInt("integerValue") ?: 0 }, by.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value })
    }

    /** Counts on the phone and sends the sum now and then, so counting hardly uses the free limit. */
    fun count(p: Paper) {
        val month = month()
        val o = try { JSONObject(prefs.getString("usage", "")!!) } catch (_: JSONException) { JSONObject() }
        val now = if (o.optString("month") == month && o.optString("uid") == uid) o else JSONObject().put("month", month).put("uid", uid).put("opens", 0).put("subjects", JSONObject()).put("sent", 0).put("at", 0L)
        val opens = now.getInt("opens") + 1
        val subjects = now.getJSONObject("subjects")
        if (subjects.has(p.subject) || subjects.length() < 60) subjects.put(p.subject, subjects.optInt(p.subject) + 1)
        now.put("opens", opens)
        val due = opens - now.getInt("sent") >= 10 || System.currentTimeMillis() - now.getLong("at") > 12 * 3_600_000L
        prefs.edit { putString("usage", now.toString()) }
        if (due) scope.launch {
            try {
                val fields = JSONObject(subjects.keys().asSequence().associateWith { number(subjects.getInt(it)) })
                Web.put("usage/${month}_$uid", JSONObject().put("uid", text(uid)).put("course", text(course)).put("month", text(month)).put("opens", number(opens))
                    .put("subjects", JSONObject().put("mapValue", JSONObject().put("fields", fields))))
                val latest = JSONObject(prefs.getString("usage", "")!!)
                if (latest.optString("month") == month) prefs.edit { putString("usage", latest.put("sent", opens).put("at", System.currentTimeMillis()).toString()) }
            } catch (e: IOException) {
                Log.w("Stacq", "count: ${e.message}")
            } catch (_: JSONException) {
            }
        }
    }

    /** What a student thinks of Stacq, for whoever runs it. [stars] is 0 when none were asked for. */
    suspend fun tell(kind: String, stars: Int, words: String) = web {
        val phone = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}".take(80)
        Web.put("feedback/${uid}_${System.currentTimeMillis()}", JSONObject().put("uid", text(uid)).put("kind", text(kind)).put("stars", number(stars)).put("text", text(words.take(1000)))
            .put("app", text(BuildConfig.VERSION_NAME)).put("phone", text(phone)))
    }

    /** Takes back everything kept here about this student. */
    suspend fun forget() = web {
        Web.find("feedback", "uid", text(uid)).forEach { Web.erase("feedback/${it.first}") }
        Web.find("wants", "uid", text(uid)).forEach { Web.erase("wants/${it.first}") }
        keepMine(emptyList())
        Web.find("usage", "uid", text(uid)).forEach { Web.erase("usage/${it.first}") }
    }

    fun close() = scope.cancel()
}
