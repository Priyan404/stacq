package com.stacq.ptu.data

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.Instant
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The server answered, but said no. */
class Refused(val status: Int, message: String) : IOException(message)

/** How many papers are fetched when only the database can be asked. */
const val MOST = 400

/** Why a request got nowhere, in words a student can act on. */
fun why(e: Exception): String = when (e) {
    is UnknownHostException -> "Your phone can't find the server. Check your internet, or switch between Wi-Fi and mobile data."
    is SocketTimeoutException -> "The internet is too slow right now. Try again."
    is SSLException -> "This network is blocking Stacq. Switch between Wi-Fi and mobile data."
    is Refused -> "The list did not accept this (${e.message}). Log out and in again."
    is com.google.firebase.FirebaseNetworkException -> "Could not check your account. Check your internet."
    is java.net.ConnectException -> "Could not reach the server. Try again in a moment."
    else -> "The connection dropped (${e.javaClass.simpleName}). Try again."
}

/**
 * Asks Firestore in single web requests. Its own live connection can stall for
 * minutes on some networks without saying so; these answer or fail in seconds.
 */
object Web {
    /** Debug builds may point this at a database on the developer's computer. */
    var base = "https://firestore.googleapis.com/v1"
    private val root get() = "projects/${FirebaseApp.getInstance().options.projectId}/databases/(default)/documents"

    private suspend fun ask(what: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token ?: throw Refused(401, "signed out")
        val c = (URL("$base/$root:$what").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json")
        }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        if (c.responseCode != 200) throw Refused(c.responseCode, "code ${c.responseCode}")
        c.inputStream.use { it.readBytes().decodeToString() }
    }

    private suspend fun server(path: String, how: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        if (Files.base.isEmpty()) throw IOException("no file server")
        val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token ?: throw Refused(401, "signed out")
        val c = (URL(Files.base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = how
            connectTimeout = 6_000
            readTimeout = 12_000
            setRequestProperty("Authorization", "Bearer $token")
        }
        if (c.responseCode !in 200..299) throw Refused(c.responseCode, "code ${c.responseCode}")
        c.responseCode to c.inputStream.use { it.readBytes().decodeToString() }
    }

    /** The list the file server keeps for everyone, with its tag. Null if it is still the one of [tag]. */
    suspend fun list(tag: String): Pair<String, List<Paper>>? {
        val (code, said) = server("/list?tag=$tag", "GET")
        if (code == 204) return null
        return withContext(Dispatchers.Default) {
            try {
                val o = JSONObject(said)
                val all = o.getJSONArray("papers")
                o.getString("tag") to (0 until all.length()).map { paper(all.getJSONObject(it)) }
            } catch (e: org.json.JSONException) {
                // A network that answers with a page of its own, such as one that wants a login.
                throw IOException("not a list")
            }
        }
    }

    /** Has the file server look at these papers again. */
    suspend fun told(ids: List<String>) { server("/list?ids=${ids.joinToString(",")}", "POST") }

    /** This student has read these. */
    suspend fun opened(ids: List<String>) { server("/opened?ids=${ids.joinToString(",")}", "POST") }

    /** How many students read what this one shared, and how many read each of the papers. */
    suspend fun readers(): Pair<Int, Map<String, Int>> = server("/opened", "GET").second.let { said ->
        try {
            val o = JSONObject(said)
            val each = o.getJSONObject("papers")
            o.getInt("students") to each.keys().asSequence().associateWith { each.getInt(it) }
        } catch (_: org.json.JSONException) {
            throw IOException("not numbers")
        }
    }

    /** One paper, as the database has it now. */
    suspend fun paper(id: String): Paper? {
        val rows = JSONArray(ask("batchGet", JSONObject().put("documents", JSONArray(listOf("$root/papers/$id")))))
        return (0 until rows.length()).firstNotNullOfOrNull { rows.getJSONObject(it).optJSONObject("found") }?.let(::read)
    }

    private suspend fun find(query: JSONObject, all: Boolean = false): List<Paper> {
        val rows = JSONArray(ask("runQuery", JSONObject().put("structuredQuery", query)))
        return (0 until rows.length()).mapNotNull { rows.getJSONObject(it).optJSONObject("document") }.mapNotNull(::read).filter { all || !it.hidden }
    }

    /** Everything one student has shared. */
    suspend fun mine(uid: String): List<Paper> = find(
        JSONObject().put("from", JSONArray(listOf(JSONObject().put("collectionId", "papers")))).put("limit", 3000).put(
            "where", JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", "uid")).put("op", "EQUAL").put("value", text(uid))),
        ), all = true,
    )

    /** The newest from every course and semester, or only those shared after [since]. */
    suspend fun newest(since: Long = 0): List<Paper> {
        val order = JSONObject().put("field", JSONObject().put("fieldPath", "at")).put("direction", "DESCENDING")
        val query = JSONObject().put("from", JSONArray(listOf(JSONObject().put("collectionId", "papers")))).put("orderBy", JSONArray(listOf(order))).put("limit", MOST)
        if (since > 0) query.put("where", JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", "at")).put("op", "GREATER_THAN")
            .put("value", JSONObject().put("timestampValue", Instant.ofEpochMilli(since).toString()))))
        return find(query)
    }

    /** The rules compare this with the name inside the sign-in itself, so take it from there. */
    private suspend fun signature(): String? {
        val claims = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.claims.orEmpty()
        return claims["name"] as? String ?: (claims["email"] as? String)?.substringBefore('@')
    }

    private fun details(p: Paper, by: String) = JSONObject().put("note", JSONObject().put("booleanValue", p.note)).put("subject", text(p.subject)).put("code", text(p.code))
        .put("course", text(p.course)).put("sem", number(p.sem)).put("type", text(p.type)).put("year", number(p.year)).put("by", text(by)).put("unit", text(p.unit))

    private suspend fun commit(writes: List<JSONObject>) = ask("commit", JSONObject().put("writes", JSONArray(writes)))

    suspend fun publish(p: Paper) {
        val fields = details(p, signature() ?: p.by).put("size", JSONObject().put("integerValue", p.size.toString())).put("uid", text(p.uid))
        commit(listOf(
            JSONObject().put("update", JSONObject().put("name", "$root/papers/${p.id}").put("fields", fields))
                .put("updateTransforms", JSONArray(listOf(JSONObject().put("fieldPath", "at").put("setToServerValue", "REQUEST_TIME")))),
        ))
    }

    /** New details for files already shared. The file, its owner and its date stay as they were. */
    suspend fun edit(papers: List<Paper>) {
        val by = signature()
        papers.chunked(300).forEach { some ->
            commit(some.map { p ->
                val fields = details(p, by ?: p.by)
                JSONObject().put("update", JSONObject().put("name", "$root/papers/${p.id}").put("fields", fields))
                    .put("updateMask", JSONObject().put("fieldPaths", JSONArray(fields.keys().asSequence().toList())))
                    .put("currentDocument", JSONObject().put("exists", true))
            })
        }
    }

    /** One document's fields, or null if there is none. */
    suspend fun get(path: String): JSONObject? = many(listOf(path)).firstOrNull()?.second

    private suspend fun many(paths: List<String>): List<Pair<String, JSONObject>> {
        val rows = JSONArray(ask("batchGet", JSONObject().put("documents", JSONArray(paths.map { "$root/$it" }))))
        return (0 until rows.length()).mapNotNull { rows.getJSONObject(it).optJSONObject("found") }.map { it.getString("name").substringAfterLast('/') to (it.optJSONObject("fields") ?: JSONObject()) }
    }

    /** Every document of a collection whose [field] is [value], with its id. */
    suspend fun find(collection: String, field: String, value: JSONObject): List<Pair<String, JSONObject>> {
        val query = JSONObject().put("from", JSONArray(listOf(JSONObject().put("collectionId", collection)))).put("limit", 3000).put(
            "where", JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", field)).put("op", "EQUAL").put("value", value)),
        )
        val rows = JSONArray(ask("runQuery", JSONObject().put("structuredQuery", query)))
        return (0 until rows.length()).mapNotNull { rows.getJSONObject(it).optJSONObject("document") }.map { it.getString("name").substringAfterLast('/') to it.getJSONObject("fields") }
    }

    /** Writes a whole document, stamped with the server's time. */
    suspend fun put(path: String, fields: JSONObject) {
        commit(listOf(
            JSONObject().put("update", JSONObject().put("name", "$root/$path").put("fields", fields))
                .put("updateTransforms", JSONArray(listOf(JSONObject().put("fieldPath", "at").put("setToServerValue", "REQUEST_TIME")))),
        ))
    }

    suspend fun erase(path: String) {
        commit(listOf(JSONObject().put("delete", "$root/$path")))
    }

    /** The questions of those papers that have been read. */
    suspend fun questions(ids: List<String>): Map<String, List<Question>> = many(ids.map { "questions/$it" }).mapNotNull { (id, f) ->
        try { id to unpack(f.getJSONObject("q").getString("stringValue")) } catch (_: org.json.JSONException) { null }
    }.toMap()

    suspend fun teach(id: String, uid: String, q: String) = put("questions/$id", JSONObject().put("uid", text(uid)).put("q", text(q)))

    /** Every paper of some courses, whatever its semester. */
    suspend fun course(names: List<String>): List<Paper> = find(
        JSONObject().put("from", JSONArray(listOf(JSONObject().put("collectionId", "papers")))).put("limit", 3000).put(
            "where", JSONObject().put("fieldFilter", JSONObject().put("field", JSONObject().put("fieldPath", "course")).put("op", "IN")
                .put("value", JSONObject().put("arrayValue", JSONObject().put("values", JSONArray(names.map { text(it) }))))),
        )
    )

    fun text(s: String) = JSONObject().put("stringValue", s)
    fun number(n: Int) = JSONObject().put("integerValue", n.toString())

    private fun read(d: JSONObject): Paper? = try {
        val f = d.getJSONObject("fields")
        fun s(k: String) = f.getJSONObject(k).getString("stringValue")
        fun n(k: String) = f.getJSONObject(k).getString("integerValue").toLong()
        Paper(
            d.getString("name").substringAfterLast('/'), f.getJSONObject("note").getBoolean("booleanValue"), s("subject"), s("code"), s("course"), n("sem").toInt(),
            s("type"), n("year").toInt(), n("size"), s("uid"), s("by"), Instant.parse(f.getJSONObject("at").getString("timestampValue")).toEpochMilli(),
            f.optJSONObject("hidden")?.optBoolean("booleanValue") == true || (f.optJSONObject("flags")?.optLong("integerValue") ?: 0) >= DOUBTS,
            f.optJSONObject("unit")?.optString("stringValue").orEmpty(),
        )
    } catch (_: org.json.JSONException) {
        null
    }
}
