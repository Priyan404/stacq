package com.stacq.ptu.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

private fun DocumentSnapshot.paper(): Paper? = try {
    Paper(
        id, getBoolean("note")!!, getString("subject")!!, getString("code")!!, getString("course")!!, getLong("sem")!!.toInt(),
        getString("type")!!, getLong("year")!!.toInt(), getLong("size")!!, getString("uid")!!, getString("by")!!,
        // Null for a moment on the phone that has just written it.
        (getTimestamp("at") ?: Timestamp.now()).toDate().time,
        getBoolean("hidden") == true || (getLong("flags") ?: 0) >= DOUBTS, getString("unit").orEmpty(),
    )
} catch (_: NullPointerException) {
    null
}

/** As the shared list and the copy on the phone write it. */
internal fun paper(o: JSONObject) = Paper(
    o.getString("id"), o.getBoolean("note"), o.getString("subject"), o.getString("code"), o.getString("course"), o.getInt("sem"),
    o.getString("type"), o.getInt("year"), o.getLong("size"), o.getString("uid"), o.getString("by"), o.getLong("at"), unit = o.optString("unit"),
)

/** Not accepted, and another try would not be either. */
class Denied(said: String, val status: Int) : Problem(said)

/** What this student did, for their own list of notifications. */
enum class Did(val words: String) {
    Shared("Shared with everyone"), Edited("Changes saved"), Removed("Deleted for everyone"),
    Saved("Added to Saved"), Unsaved("Taken out of Saved"), Downloaded("Saved to Downloads"),
}

/**
 * What everyone has shared. The file server keeps one list for all phones, so opening Stacq does not
 * read the database; if that server is down, the database is asked directly. A copy stays on the phone.
 */
class Library(private val uid: String, private val course: String, private val kept: File, val tell: (Did, Paper) -> Unit) {
    private val db = FirebaseFirestore.getInstance()
    var saved by mutableStateOf<List<Paper>>(emptyList()); private set
    private val savedListener = db.collection("users/$uid/saved").addSnapshotListener { s, _ ->
        if (s != null) saved = s.documents.mapNotNull { it.paper()?.placed(course) }.sortedByDescending { it.at }
    }
    private val scope = MainScope()

    /** As the server tells it, and the same with each subject in the semester where this course has it. */
    private var raw: List<Paper>? = null
    private var feed by mutableStateOf<List<Paper>?>(null)
    private val sems by derivedStateOf { feed.orEmpty().across(course).groupBy { it.sem } }

    /** Null until the first answer. */
    fun papers(sem: Int): List<Paper>? = if (feed == null) null else sems[sem].orEmpty()

    /** Why nothing has arrived yet, once a try has failed. */
    var trouble by mutableStateOf<String?>(null); private set

    /** Keeps the list up to date for as long as it is being looked at. */
    suspend fun stay() {
        while (true) {
            refresh()
            delay(90_000)
        }
    }

    fun start() = scope.launch { refresh() }

    /** What others shared in this student's semester during the last 30 days. */
    fun news(sem: Int): List<Paper> {
        val since = System.currentTimeMillis() - 30L * 86_400_000
        return papers(sem).orEmpty().filter { it.uid != uid && it.at > since }.take(20)
    }

    fun isSaved(p: Paper) = saved.any { it.id == p.id }

    fun toggleSaved(p: Paper) {
        val doc = db.document("users/$uid/saved/${p.id}")
        tell(if (isSaved(p)) Did.Unsaved else Did.Saved, p)
        if (isSaved(p)) doc.delete() else doc.set(p.fields() + ("at" to Timestamp(java.util.Date(p.at))))
    }

    fun newId(): String = db.collection("papers").document().id

    /** One web request, so it is either done or not; nothing is left to go out later by itself. */
    private suspend fun <T> web(work: suspend () -> T): T = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("Stacq", "web: ${e.javaClass.simpleName}: ${e.message}")
        // A lost connection leaves open whether it was done. Only this is a clear no.
        throw if (e is Refused && e.status in listOf(400, 403, 404)) Denied(why(e), e.status) else Problem(why(e))
    }

    /** The same for something a blocked student may not do, who is then told so. */
    private suspend fun write(work: suspend () -> Unit) = try {
        web(work)
    } catch (e: Denied) {
        val blocked = e.status == 403 && try { web { Web.get("blocked/$uid") } != null } catch (_: Problem) { false }
        throw if (blocked) Denied("You cannot share files at the moment. To ask why, use Report a problem.", 403) else e
    }

    /** Changes made on this phone that the shared list may not know of yet. Null is a paper taken down. */
    private val mine = HashMap<String, Paper?>()

    private fun put(list: List<Paper>) {
        val now = if (mine.isEmpty()) list else (list.filter { it.id !in mine } + mine.values.filterNotNull()).sortedByDescending { it.at }
        raw = now
        feed = now.map { it.placed(course) }
        keep()
    }

    /** Shows a change at once, and tells the server to look at those papers again so that everyone sees it. */
    private fun changed(what: Map<String, Paper?>) {
        mine += what
        put(raw.orEmpty())
        scope.launch {
            for (some in what.keys.chunked(50)) for (wait in listOf(2_000L, 8_000L, 30_000L, 70_000L, 0L)) try {
                Web.told(some)
                one.withLock { for (id in some) if (mine[id] === what[id]) mine -= id }
                // The next answer may already be the changed one.
                at = 0
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Stacq", "told: ${e.javaClass.simpleName}: ${e.message}")
                delay(wait)
            }
        }
    }

    /** [again] is another try, and the one before may have arrived after all. */
    suspend fun publish(new: Paper, again: Boolean = false) {
        if (!again || !listed(new)) write { Web.publish(new) }
        changed(mapOf(new.id to new))
        shared = shared?.let { l -> listOf(new) + l.filter { it.id != new.id } }
        tell(Did.Shared, new)
    }

    suspend fun listed(p: Paper): Boolean = web { Web.get("papers/${p.id}") } != null

    /** What this student has shared. Null until it has been asked for and has arrived. */
    var shared by mutableStateOf<List<Paper>?>(null); private set

    suspend fun refreshShared() {
        shared = web { Web.mine(uid) }.sortedByDescending { it.at }
    }

    suspend fun edit(new: Paper) {
        write { Web.edit(listOf(new)) }
        changed(mapOf(new.id to new.takeIf { !it.hidden }))
        shared = shared?.map { if (it.id == new.id) new else it }
        tell(Did.Edited, new)
    }

    /** Puts the student's present name on everything they have shared. */
    suspend fun sign(name: String) {
        write { Web.edit(Web.mine(uid)) }
        changed(raw.orEmpty().filter { it.uid == uid }.associate { it.id to it.copy(by = name) })
        shared = shared?.map { it.copy(by = name) }
    }

    suspend fun remove(p: Paper) {
        send { db.document("papers/${p.id}").delete().await() }
        changed(mapOf(p.id to null))
        shared = shared?.filter { it.id != p.id }
        tell(Did.Removed, p)
    }

    suspend fun report(p: Paper, reason: String) =
        send {
            val at = db.document("reports/${p.id}_$uid")
            val said = mapOf("paper" to p.id, "uid" to uid, "reason" to reason, "at" to FieldValue.serverTimestamp())
            try {
                // The first report of a student also counts on the paper itself.
                db.batch().set(at, said).update(db.document("papers/${p.id}"), "flags", FieldValue.increment(1)).commit().await()
                // Enough of them put it out of sight, for everyone.
                scope.launch { try { Web.told(listOf(p.id)) } catch (_: java.io.IOException) {} }
            } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                if (e.code != com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                at.set(said).await()
            }
        }

    /** Which list this is, so that the server sends it only when it is another one. */
    private var tag = ""
    private var at = 0L
    private var wholeAt = 0L
    /** Made by asking the database directly, which gives only the newest. */
    private var short = false
    private val writing = Dispatchers.IO.limitedParallelism(1)
    private val one = Mutex()

    init {
        // What was known last time shows at once, also without internet.
        try {
            val o = JSONObject(kept.readText())
            if (o.getString("uid") == uid) {
                val list = o.getJSONArray("papers")
                raw = (0 until list.length()).map { paper(list.getJSONObject(it)) }
                feed = raw?.map { it.placed(course) }
                wholeAt = o.getLong("at")
                tag = o.optString("tag")
                short = tag.isEmpty()
            }
        } catch (_: IOException) {
        } catch (_: JSONException) {
        }
    }

    /** Everything known here, from every course and semester. Null until something has answered. */
    fun everyone(): List<Paper>? = feed

    /** One paper by its id, also if it was shared a moment ago. Null if it is not there for everyone any more. */
    suspend fun find(id: String): Paper? = (raw?.find { it.id == id } ?: web { Web.paper(id) }?.takeIf { !it.hidden || it.uid == uid })?.placed(course)

    /** The list here holds only the newest, so once that is full it may lack older ones. */
    private val full get() = short && raw.orEmpty().size >= MOST

    /** All papers of one course, each in every semester where that course has it. */
    suspend fun of(name: String): List<Paper> {
        if (!full) refresh()
        return (if (full) web { Web.course(listOf(name, EVERYONE)) } else raw.orEmpty()).across(name)
    }

    /** Fetches what is new, unless that was done a moment ago. Without internet it goes on trying. */
    suspend fun refresh() = one.withLock {
        var wait = 2_000L
        while (raw == null || System.currentTimeMillis() - at !in 0..30_000) try {
            fetch()
            trouble = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Stacq", "list: ${e.javaClass.simpleName}: ${e.message}")
            trouble = why(e)
            delay(wait)
            wait = (wait * 2).coerceAtMost(20_000)
        }
    }

    private suspend fun fetch() {
        val now = System.currentTimeMillis()
        try {
            val got = Web.list(tag)
            if (got != null) {
                tag = got.first
                wholeAt = now
                short = false
                put(got.second)
            }
            wholeAt = now
        } catch (e: IOException) {
            if (raw != null && now - wholeAt in 0..600_000) throw e
            android.util.Log.w("Stacq", "shared list: ${e.message}")
            direct(now)
        }
        at = now
    }

    /** Without the file server. Every paper read this way counts towards the day's free limit, so only what is new is asked for. */
    private suspend fun direct(now: Long) {
        val fresh = raw == null || now - wholeAt !in 0..3 * 86_400_000L
        val got = Web.newest(if (fresh) 0 else raw.orEmpty().maxOfOrNull { it.at } ?: 0)
        // All of the student's own course is kept, however much is shared elsewhere.
        val own = if (fresh && got.size >= MOST) Web.course(listOf(course, EVERYONE)) else emptyList()
        if (fresh) short = true
        wholeAt = now
        tag = ""
        put((got + if (fresh) own else raw.orEmpty()).distinctBy { it.id }.sortedByDescending { it.at })
    }

    private fun keep() {
        val list = raw ?: return
        val o = JSONObject().put("uid", uid).put("at", wholeAt).put("tag", tag)
        scope.launch(writing) {
            try {
                o.put("papers", JSONArray(list.map { JSONObject(it.fields()).put("id", it.id).put("at", it.at) }))
                // Never half a list, should the phone give up in the middle.
                val part = File("${kept.path}.new")
                part.writeText(o.toString())
                part.renameTo(kept)
            } catch (e: IOException) {
                android.util.Log.w("Stacq", "keep: ${e.message}")
            }
        }
    }

    /** Someone took this down since the list was fetched. */
    fun forget(p: Paper) {
        changed(mapOf(p.id to null))
    }

    fun close() {
        scope.cancel()
        savedListener.remove()
    }

    private suspend fun send(work: suspend () -> Unit) {
        try {
            withTimeout(15_000) { work() }
        } catch (_: TimeoutCancellationException) {
            throw Problem("No internet connection. Connect and try again.")
        } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
            android.util.Log.w("Stacq", "library: ${e.code}")
            throw Problem("That was not accepted. Check your internet and try again.")
        }
    }
}

fun ago(at: Long): String {
    val min = (System.currentTimeMillis() - at).coerceAtLeast(0) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 1440 -> "${min / 60} h ago"
        min < 2880 -> "yesterday"
        min < 43_200 -> "${min / 1440} days ago"
        else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(at))
    }
}

fun sizeText(bytes: Long): String =
    if (bytes < 1_000_000) "${(bytes + 999) / 1000} KB" else String.format(java.util.Locale.US, "%.1f MB", bytes / 1e6)
