package desk

import com.stacq.ptu.data.*
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.concurrent.LinkedBlockingDeque
import kotlin.random.asKotlinRandom
import org.json.JSONArray
import org.json.JSONObject

/** Where Stacq is. With STACQ_LOCAL set, the test servers on this computer. */
object Place {
    val local = System.getenv("STACQ_LOCAL") != null
    private val google = JSONObject(Place::class.java.getResource("/google-services.json")!!.readText())
    val project: String = google.getJSONObject("project_info").getString("project_id")
    val key: String = google.getJSONArray("client").getJSONObject(0).getJSONArray("api_key").getJSONObject(0).getString("current_key")
    val files = if (local) "http://127.0.0.1:8787" else "https://stacq-files.stacq.workers.dev"
    val data = if (local) "http://127.0.0.1:8080/v1" else "https://firestore.googleapis.com/v1"
    val token = if (local) "http://127.0.0.1:9099/securetoken.googleapis.com/v1/token" else "https://securetoken.googleapis.com/v1/token"
}

/** Something to tell the person at the computer. */
class Say(message: String) : Exception(message)

/** The student at this computer. The sign-in is only ever kept in memory here. */
class Student(private val refresh: String) {
    private var token = ""
    private var until = 0L
    var uid = ""; private set
    var mail = ""; private set
    var name = ""; private set

    init { fresh() }

    @Synchronized fun fresh(): String {
        if (System.currentTimeMillis() < until) return token
        val body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, Charsets.UTF_8)
        val r = http.send(HttpRequest.newBuilder(URI("${Place.token}?key=${Place.key}")).header("Content-Type", "application/x-www-form-urlencoded").timeout(Duration.ofSeconds(20))
            .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString())
        if (r.statusCode() != 200) throw Say("Your sign-in has ended. Sign in again.")
        val t = JSONObject(r.body()).getString("id_token")
        val c = JSONObject(String(Base64.getUrlDecoder().decode(t.split('.')[1])))
        val address = c.optString("email")
        if (!address.lowercase().matches(Regex("[^@]+@ptuniv\\.edu\\.in"))) throw Say("$address is not a college account. Use your @ptuniv.edu.in one.")
        if (!c.optBoolean("email_verified")) throw Say("Open the link in your college mail first, then sign in again.")
        uid = c.getString("sub")
        mail = address
        name = c.optString("name").ifEmpty { address.substringBefore('@') }
        until = System.currentTimeMillis() + 50 * 60_000
        token = t
        return t
    }
}

private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()

/** Puts papers on Stacq, one after another, no faster than the file server allows. */
class Sender(private val work: Work) {
    @Volatile var student: Student? = null
    private val queue = LinkedBlockingDeque<Item>()
    val left get() = work.items.count { it.state == "waiting" || it.state == "sending" }
    @Volatile var hold = ""; private set
    private val root = "projects/${Place.project}/databases/(default)/documents"
    private val gap = if (Place.local) 300L else 6_300L

    init {
        Thread {
            var last = 0L
            while (true) {
                val i = queue.take()
                if (i.state != "waiting") continue
                Thread.sleep((last + gap - System.currentTimeMillis()).coerceIn(0, gap))
                last = System.currentTimeMillis()
                i.state = "sending"
                try {
                    send(i)
                    i.state = "done"
                    i.problem = ""
                } catch (e: Say) {
                    i.state = "failed"; i.problem = e.message!!
                } catch (e: IOException) {
                    i.state = "failed"; i.problem = "The internet connection dropped"
                } catch (e: Exception) {
                    e.printStackTrace()
                    i.state = "failed"; i.problem = "Something went wrong (${e.javaClass.simpleName})"
                }
                hold = ""
            }
        }.apply { isDaemon = true }.start()
    }

    fun add(some: List<Item>) = some.forEach { it.state = "waiting"; it.problem = ""; queue += it }

    fun stop() {
        queue.clear()
        work.items.filter { it.state == "waiting" }.forEach { it.state = "new" }
    }

    private fun ask(method: String, url: String, type: String, body: HttpRequest.BodyPublisher): HttpResponse<String> = http.send(
        HttpRequest.newBuilder(URI(url)).header("Authorization", "Bearer ${(student ?: throw Say("Sign in first")).fresh()}").header("Content-Type", type).timeout(Duration.ofMinutes(4)).method(method, body).build(),
        HttpResponse.BodyHandlers.ofString(),
    )

    private fun put(file: File, url: String, type: String) {
        var tries = 0
        while (true) {
            val r = try { ask("PUT", url, type, HttpRequest.BodyPublishers.ofFile(file.toPath())) } catch (e: IOException) { if (++tries == 4) throw e; Thread.sleep(tries * 2000L); continue }
            val code = r.statusCode()
            // "Already there" after a dropped try means that try had arrived.
            if (code in 200..299 || code == 409 && tries > 0) return
            if (code == 429) { hold = "Waiting a moment, as the file server asks"; Thread.sleep(15_000); if (++tries > 12) throw Say("The file server is too busy. Try again later."); continue }
            if (code >= 500 && ++tries < 4) { Thread.sleep(tries * 2000L); continue }
            throw Say(when (code) { 401, 403 -> "The file server did not accept this account"; 413 -> "This file is too large"; else -> "The file server had a problem ($code ${r.body().take(60)})" })
        }
    }

    private fun data(what: String, body: JSONObject): String {
        var tries = 0
        while (true) {
            val r = try { ask("POST", "${Place.data}/$root:$what", "application/json", HttpRequest.BodyPublishers.ofString(body.toString())) } catch (e: IOException) { if (++tries == 4) throw e; Thread.sleep(tries * 2000L); continue }
            if (r.statusCode() == 200) return r.body()
            if (r.statusCode() >= 500 && ++tries < 4) { Thread.sleep(tries * 2000L); continue }
            throw Say(if (r.statusCode() == 429) "Today's free limit is used up. Go on tomorrow." else "The list did not accept this (${r.statusCode()})")
        }
    }

    private fun text(s: String) = JSONObject().put("stringValue", s)
    private fun number(n: Long) = JSONObject().put("integerValue", n.toString())
    private fun doc(path: String, fields: JSONObject) = JSONObject().put("writes", JSONArray(listOf(
        JSONObject().put("update", JSONObject().put("name", "$root/$path").put("fields", fields)).put("updateTransforms", JSONArray(listOf(JSONObject().put("fieldPath", "at").put("setToServerValue", "REQUEST_TIME")))),
    )))

    private fun send(i: Item) {
        val who = student ?: throw Say("Sign in first")
        val file = i.pdf ?: throw Say("Not ready yet")
        val note = i.note == true
        val id = List(20) { (('A'..'Z') + ('a'..'z') + ('0'..'9')).random(random) }.joinToString("")
        // Signed before anything is sent, as the name must match the sign-in.
        who.fresh()
        val at = "${Place.files}/f/${who.uid}/$id"
        put(file, at, "application/pdf")
        i.thumb?.let { t -> try { put(t, "${Place.files}/t/${who.uid}/$id", "image/jpeg") } catch (e: Say) { println("  picture: ${e.message}") } }
        val p = Paper(id, note, i.subject.trim().replace(Regex("\\s+"), " ").take(60), i.code, i.course, i.sem, i.type, if (note) 0 else i.year, file.length(), who.uid, who.name, System.currentTimeMillis(), unit = if (note) i.unit else "")
        try {
            data("commit", doc("papers/$id", JSONObject().put("note", JSONObject().put("booleanValue", p.note)).put("subject", text(p.subject)).put("code", text(p.code)).put("course", text(p.course))
                .put("sem", number(p.sem.toLong())).put("type", text(p.type)).put("year", number(p.year.toLong())).put("size", number(p.size)).put("uid", text(p.uid)).put("by", text(p.by)).put("unit", text(p.unit))))
        } catch (e: Exception) {
            // Do not leave a file nobody can find.
            try { ask("DELETE", at, "text/plain", HttpRequest.BodyPublishers.noBody()) } catch (_: IOException) {}
            throw e
        }
        work.there = work.there + p
        work.sent(i)
        // Without this the student's phone reads the paper later on.
        if (!note && i.leaves.any { it.sheet != null }) try { data("commit", doc("questions/$id", JSONObject().put("uid", text(who.uid)).put("q", text(i.questions.pack())))) } catch (e: Exception) { println("  questions: ${e.message}") }
    }

    /** What is on Stacq already, to fill in names and to notice what is there. */
    fun look() {
        val rows = JSONArray(data("runQuery", JSONObject().put("structuredQuery", JSONObject().put("from", JSONArray(listOf(JSONObject().put("collectionId", "papers")))).put("limit", 5000))))
        work.there = (0 until rows.length()).mapNotNull { rows.getJSONObject(it).optJSONObject("document") }.mapNotNull { d ->
            try {
                val f = d.getJSONObject("fields")
                fun s(k: String) = f.getJSONObject(k).getString("stringValue")
                fun n(k: String) = f.getJSONObject(k).get("integerValue").toString().toLong()
                Paper(d.getString("name").substringAfterLast('/'), f.getJSONObject("note").getBoolean("booleanValue"), s("subject"), s("code"), s("course"), n("sem").toInt(), s("type"), n("year").toInt(), n("size"), s("uid"), s("by"),
                    Instant.parse(f.getJSONObject("at").getString("timestampValue")).toEpochMilli(), unit = f.optJSONObject("unit")?.optString("stringValue").orEmpty())
            } catch (_: org.json.JSONException) { null }
        }
        val subjects = JSONArray(data("batchGet", JSONObject().put("documents", JSONArray(courses.map { "$root/subjects/$it" }))))
        work.lists = (0 until subjects.length()).mapNotNull { subjects.getJSONObject(it).optJSONObject("found") }.mapNotNull { d ->
            try {
                val list = JSONArray(d.getJSONObject("fields").getJSONObject("list").getString("stringValue"))
                d.getString("name").substringAfterLast('/') to (0 until list.length()).map { list.getJSONArray(it) }.map { Triple(it.getInt(0), it.getString(1), it.getString(2)) }
            } catch (_: org.json.JSONException) { null }
        }.toMap()
        work.settle()
    }
}

private val random = java.security.SecureRandom().asKotlinRandom()
