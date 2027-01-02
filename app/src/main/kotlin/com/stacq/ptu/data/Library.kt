package com.stacq.ptu.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import androidx.compose.runtime.mutableStateSetOf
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
import kotlinx.coroutines.isActive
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

/** What this student did, for their own list of notifications. */
enum class Did(val words: String) {
    Shared("Shared with everyone"), Edited("Changes saved"), Removed("Deleted for everyone"),
    Saved("Added to Saved"), Unsaved("Taken out of Saved"), Downloaded("Saved to Downloads"),
}

/** Live lists from Firestore. It keeps its own copy on the phone, so they also open offline. */
class Library(private val uid: String, private val course: String, private val kept: File, val tell: (Did, Paper) -> Unit) {
    private val db = FirebaseFirestore.getInstance()
    private val listeners = mutableMapOf<Int, ListenerRegistration>()
    private val bySem = mutableStateMapOf<Int, List<Paper>>()
    var saved by mutableStateOf<List<Paper>>(emptyList()); private set
    private val savedListener = db.collection("users/$uid/saved").addSnapshotListener { s, _ ->
        if (s != null) saved = s.documents.mapNotNull { it.paper()?.placed(course) }.sortedByDescending { it.at }
    }

    /** Null until the first answer. An empty answer from an offline phone is not an answer. */
    fun papers(sem: Int): List<Paper>? = bySem[sem]

    private val scope = MainScope()
    /** Semesters the live connection has confirmed. */
    private val sure = mutableStateSetOf<Int>()

    /** Why nothing has arrived yet, once a try has failed. */
    var trouble by mutableStateOf<String?>(null); private set

    /** Asks at once over the web, and listens for changes. Whichever answers first fills the page. */
    fun watch(sem: Int) {
        if (sem in listeners || !scope.isActive) return
        val courses = listOf(course, EVERYONE)
        // First-year subjects are taught in either semester, depending on the branch.
        val sems = if (sem <= 2) listOf(1, 2) else listOf(sem)
        listeners[sem] = db.collection("papers").whereIn("sem", sems).whereIn("course", courses).limit(500)
            // Without the metadata changes, "still empty, and now certain" is never announced.
            .addSnapshotListener(MetadataChanges.INCLUDE) { s, e ->
                if (e != null) {
                    // Firestore gives up after an error, so ask again.
                    android.util.Log.w("Stacq", "papers: ${e.code}")
                    listeners.remove(sem)?.remove()
                    sure -= sem
                    scope.launch {
                        delay(5000)
                        watch(sem)
                    }
                } else if (s != null && (!s.metadata.isFromCache || sem !in bySem && !s.isEmpty)) {
                    val list = s.documents.mapNotNull { it.paper()?.placed(course) }.filter { it.sem == sem && !it.hidden }.sortedByDescending { it.at }
                    if (s.metadata.isFromCache && list.isEmpty()) return@addSnapshotListener
                    if (!s.metadata.isFromCache) sure += sem
                    trouble = null
                    bySem[sem] = list
                }
            }
        scope.launch {
            while (sem in listeners && sem !in sure) {
                // What was kept from last time fills the page while the web answers.
                if (sem !in bySem) feed?.filter { it.sem == sem && it.course in courses }?.ifEmpty { null }?.let { bySem[sem] = it }
                val wait = try {
                    refresh()
                    // Every read counts towards the free daily limit, so ask again only for what the list may lack.
                    val all = feed.orEmpty()
                    val list = all.filter { it.sem == sem && it.course in courses }
                    if (sem !in sure) bySem[sem] = list
                    trouble = null
                    60_000L
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("Stacq", "web: ${e.javaClass.simpleName}: ${e.message}")
                    trouble = why(e)
                    2_000L
                }
                delay(wait)
            }
        }
    }

    /** What others shared in this student's semester during the last 30 days. */
    fun news(sem: Int): List<Paper> {
        val since = System.currentTimeMillis() - 30L * 86_400_000
        return bySem[sem].orEmpty().filter { it.uid != uid && it.at > since }.take(20)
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
        throw Problem(why(e))
    }

    suspend fun publish(new: Paper) {
        web { Web.publish(new) }
        val p = new.placed(course)
        // Shown at once, before the live list hears of it.
        val now = bySem[p.sem].orEmpty()
        if (p.course == course && now.none { it.id == p.id }) bySem[p.sem] = listOf(p) + now
        feed = listOf(p) + feed.orEmpty().filter { it.id != p.id }
        keep()
        shared = shared?.let { listOf(new) + it }
        tell(Did.Shared, p)
    }

    /** What this student has shared. Null until it has been asked for and has arrived. */
    var shared by mutableStateOf<List<Paper>?>(null); private set

    suspend fun refreshShared() {
        shared = web { Web.mine(uid) }.sortedByDescending { it.at }
    }

    suspend fun edit(new: Paper) {
        web { Web.edit(listOf(new)) }
        val p = new.placed(course)
        for ((sem, list) in bySem.toMap()) if (list.any { it.id == p.id }) bySem[sem] = list.filter { it.id != p.id }
        if (!p.hidden && (p.course == course || p.course == EVERYONE)) bySem[p.sem]?.let { bySem[p.sem] = (it + p).sortedByDescending { x -> x.at } }
        feed = feed?.map { if (it.id == p.id) p else it }
        keep()
        shared = shared?.map { if (it.id == p.id) new else it }
        tell(Did.Edited, p)
    }

    /** Puts the student's present name on everything they have shared. */
    suspend fun sign(name: String) {
        web { Web.edit(Web.mine(uid)) }
        fun List<Paper>.signed() = map { if (it.uid == uid) it.copy(by = name) else it }
        for ((sem, list) in bySem.toMap()) bySem[sem] = list.signed()
        feed = feed?.signed()
        keep()
        shared = shared?.signed()
    }

    suspend fun remove(p: Paper) {
        send { db.document("papers/${p.id}").delete().await() }
        feed = feed?.filter { it.id != p.id }
        keep()
        shared = shared?.filter { it.id != p.id }
        bySem[p.sem]?.let { bySem[p.sem] = it.filter { x -> x.id != p.id } }
        tell(Did.Removed, p)
    }

    suspend fun report(p: Paper, reason: String) =
        send {
            val at = db.document("reports/${p.id}_$uid")
            val said = mapOf("paper" to p.id, "uid" to uid, "reason" to reason, "at" to FieldValue.serverTimestamp())
            try {
                // The first report of a student also counts on the paper itself.
                db.batch().set(at, said).update(db.document("papers/${p.id}"), "flags", FieldValue.increment(1)).commit().await()
            } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                if (e.code != com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                at.set(said).await()
            }
        }

    private var feed by mutableStateOf<List<Paper>?>(null)
    private var feedAt = 0L
    private var wholeAt = 0L
    /** The latest the server has told of, by its own clock; a phone's clock may be wrong. */
    private var seen = 0L
    private val writing = Dispatchers.IO.limitedParallelism(1)
    private val one = Mutex()

    init {
        // What was known last time shows at once, also without internet.
        try {
            val o = JSONObject(kept.readText())
            if (o.getString("uid") == uid) {
                val list = o.getJSONArray("papers")
                feed = (0 until list.length()).map { paper(list.getJSONObject(it)).placed(course) }
                wholeAt = o.getLong("at")
                seen = o.getLong("seen")
            }
        } catch (_: IOException) {
        } catch (_: JSONException) {
        }
    }

    /** Everything known here, from every course and semester. Null until something has answered. */
    fun everyone(): List<Paper>? {
        val here = bySem.values.flatten()
        if (feed == null && here.isEmpty()) return null
        // The live lists know better: what is missing from one of them has been taken down.
        val old = feed.orEmpty().filter { it.sem !in sure || it.course != course && it.course != EVERYONE }
        return (here + old).distinctBy { it.id }
    }

    /** The list here holds only the newest, so once that is full it may lack older ones. */
    val full get() = feed.orEmpty().size >= MOST

    /** All papers of one course, straight from the server. */
    suspend fun of(name: String): List<Paper> =
        if (name == course) { refresh(); everyone().orEmpty().filter { it.course == course || it.course == EVERYONE } } else web { Web.course(listOf(name, EVERYONE)) }.map { it.placed(name) }

    /** Fetches what is new everywhere, unless that was done a moment ago. Every few days it starts over, to notice what was taken down. */
    suspend fun refresh() = one.withLock { fetch() }

    private suspend fun fetch() {
        while (feed == null || System.currentTimeMillis() - feedAt > 60_000) try {
            val now = System.currentTimeMillis()
            val fresh = feed == null || now - wholeAt !in 0..3 * 86_400_000L
            val got = Web.newest(if (fresh) 0 else seen)
            // All of the student's own course is kept, however much is shared elsewhere.
            val own = if (fresh && got.size >= MOST) Web.course(listOf(course, EVERYONE)) else emptyList()
            val (mine, others) = (if (fresh) got + own else got + feed.orEmpty()).distinctBy { it.id }.sortedByDescending { it.at }.partition { it.course == course || it.course == EVERYONE }
            val list = (mine.map { it.placed(course) } + others.take(MOST)).sortedByDescending { it.at }
            if (fresh) wholeAt = now
            feed = list
            feedAt = now
            seen = maxOf(if (fresh) 0 else seen, got.maxOfOrNull { it.at } ?: 0)
            trouble = null
            keep()
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Stacq", "feed: ${e.javaClass.simpleName}: ${e.message}")
            trouble = why(e)
            delay(3000)
        }
    }

    private fun keep() {
        val list = feed ?: return
        val whole = wholeAt
        val last = seen
        scope.launch(writing) {
            try {
                val all = JSONArray(list.map { JSONObject(it.fields()).put("id", it.id).put("at", it.at) })
                kept.writeText(JSONObject().put("uid", uid).put("at", whole).put("seen", last).put("papers", all).toString())
            } catch (e: IOException) {
                android.util.Log.w("Stacq", "keep: ${e.message}")
            }
        }
    }

    private fun paper(o: JSONObject) = Paper(
        o.getString("id"), o.getBoolean("note"), o.getString("subject"), o.getString("code"), o.getString("course"), o.getInt("sem"),
        o.getString("type"), o.getInt("year"), o.getLong("size"), o.getString("uid"), o.getString("by"), o.getLong("at"), unit = o.optString("unit"),
    )

    /** Someone took this down since the list was fetched. */
    fun forget(p: Paper) {
        feed = feed?.filter { it.id != p.id }
        keep()
        bySem[p.sem]?.let { bySem[p.sem] = it.filter { x -> x.id != p.id } }
    }

    fun close() {
        scope.cancel()
        listeners.values.forEach { it.remove() }
        listeners.clear()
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
