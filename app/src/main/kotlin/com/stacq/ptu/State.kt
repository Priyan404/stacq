package com.stacq.ptu

import com.stacq.ptu.data.Thumbs
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.stacq.ptu.data.Auth
import com.stacq.ptu.data.Bank
import com.stacq.ptu.data.Office
import com.stacq.ptu.data.Did
import com.stacq.ptu.data.Files
import com.stacq.ptu.data.Library
import com.stacq.ptu.data.Paper
import com.stacq.ptu.data.Problem
import java.io.File
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class Look { System, Light, Dark }

/** How far this student has got. */
enum class Gate { SignedOut, Unverified, NoName, NoCourse, Ready }

/** One line in the student's own notifications. */
class Event(val did: Did, val about: String, val at: Long)

class Upload(var paper: Paper, val file: File) {
    var progress by mutableFloatStateOf(0f)
    var problem by mutableStateOf<String?>(null)
    var done by mutableStateOf(false)
    /** The file itself has arrived; only the list does not have it yet. */
    var stored = false
    var tries = 0

    /** True while its own page is open, which then does the telling. */
    var watched by mutableStateOf(true)
}

/** Where a student stopped reading: [sheet] and how far down it, and the [page] of [count] that was in the middle. */
class Last(val id: String, val sheet: Int, val top: Float, val page: Int, val count: Int)

private const val DAY = 86_400_000L

/** Whether to ask how Stacq is: after three days and eight opened files, then each month with ten more, or three months once they have answered. */
fun due(now: Long, first: Long, opens: Int, asked: Long, opensThen: Int, answered: Boolean): Boolean =
    if (asked == 0L) first > 0 && now - first >= 3 * DAY && opens >= 8
    else now - asked >= (if (answered) 90 else 30) * DAY && opens - opensThen >= 10

/**
 * The student and their choices. The profile lives in Firestore and is copied
 * on the phone, so a returning student gets in at once, even offline.
 */
class StacqState(private val prefs: SharedPreferences, val files: Files, val auth: Auth = Auth()) {
    private val scope = MainScope()
    val updater = com.stacq.ptu.data.Updater(files.context, prefs)
    val thumbs = Thumbs(files)

    /** Subjects opened lately, which the feed leans towards. */
    val opened get() = prefs.getString("opened", "").orEmpty().lines().filter { it.isNotEmpty() }

    fun open(p: Paper) {
        prefs.edit { putString("opened", (listOf(p.subject) + opened).distinct().take(12).joinToString("\n")).putInt("opens", prefs.getInt("opens", 0) + 1) }
        office?.count(p)
    }

    init {
        if (!prefs.contains("first")) prefs.edit { putLong("first", System.currentTimeMillis()) }
    }

    fun timeToAsk() = due(System.currentTimeMillis(), prefs.getLong("first", 0), prefs.getInt("opens", 0), prefs.getLong("asked", 0), prefs.getInt("asked_opens", 0), prefs.getBoolean("answered", false))

    /** They are being asked now. Until they answer, that counts as not now. */
    fun asked() = prefs.edit { putLong("asked", System.currentTimeMillis()).putInt("asked_opens", prefs.getInt("opens", 0)).putBoolean("answered", false) }

    suspend fun tell(kind: com.stacq.ptu.screens.Tell, stars: Int, words: String) {
        (office ?: throw Problem("You are signed out. Sign in and try again.")).tell(kind.name.lowercase(), stars, words)
        if (stars > 0) prefs.edit { putBoolean("answered", true) }
    }

    /** The file read last. Kept on this phone only. */
    var last by mutableStateOf(prefs.getString("last", "").orEmpty().split('\t').takeIf { it.size == 5 }?.let { l ->
        Last(l[0], l[1].toIntOrNull() ?: 0, l[2].toFloatOrNull() ?: 0f, l[3].toIntOrNull() ?: 0, l[4].toIntOrNull() ?: 0)
    }); private set

    fun stopped(at: Last) {
        last = at
        prefs.edit { putString("last", "${at.id}\t${at.sheet}\t${at.top}\t${at.page}\t${at.count}") }
    }

    /** What another app handed over to be shared, until the sheet takes it. */
    var incoming by mutableStateOf<List<Uri>>(emptyList())

    /** Files on their way up. They carry on while the student does something else. */
    var uploads by mutableStateOf<List<Upload>>(emptyList()); private set
    var said by mutableStateOf<String?>(null)

    fun share(paper: Paper, file: File): Upload {
        val u = Upload(paper, file)
        uploads = uploads + u
        send(u)
        return u
    }

    fun retry(u: Upload) {
        if (u.problem != null) send(u)
    }

    fun drop(u: Upload, keepFile: Boolean = false) {
        uploads = uploads - u
        if (!keepFile) u.file.delete()
        // Nobody could find what was stored of it. But it may have been listed after all.
        val to = library
        if (!u.done && u.problem != null && u.tries > 0 && to != null) scope.launch {
            // What made it fail may last a while.
            for (wait in listOf(0L, 5_000L, 20_000L, 60_000L, 300_000L)) try {
                kotlinx.coroutines.delay(wait)
                if (!to.listed(u.paper)) files.delete(u.paper)
                break
            } catch (_: Problem) {}
        }
    }

    private fun send(u: Upload) {
        val to = library ?: return
        u.problem = null
        u.progress = 0f
        scope.launch {
            try {
                val again = u.tries++ > 0
                if (!u.stored) {
                    files.put(u.file, u.paper.uid, u.paper.id, again) { u.progress = it }
                    u.stored = true
                    thumbs.share(u.file, u.paper.uid, u.paper.id)
                }
                u.progress = 1f
                try {
                    to.publish(u.paper, again)
                } catch (e: com.stacq.ptu.data.Denied) {
                    // Do not leave a file nobody can find.
                    try { files.delete(u.paper); u.stored = false } catch (_: Problem) {}
                    throw e
                }
                u.done = true
                drop(u)
                scope.launch { bank?.learn(u.paper) }
                if (!u.watched) said = "Shared with everyone"
            } catch (e: Problem) {
                u.problem = e.message
            }
        }
    }

    /** Takes a shared file down. The listing goes first, so nobody can open one that is half gone. */
    suspend fun remove(p: Paper) {
        library?.remove(p)
        bank?.forget(p)
        scope.launch { try { files.delete(p) } catch (_: Problem) {} }
    }

    /** What this student did lately, newest first. Kept on this phone only. */
    var events by mutableStateOf(readEvents()); private set
    /** Notifications up to this moment were cleared. */
    var cleared by mutableLongStateOf(prefs.getLong("cleared", 0)); private set

    private fun readEvents(): List<Event> = prefs.getString("events", "").orEmpty().lines().mapNotNull { line ->
        val (did, at, about) = line.split('\t', limit = 3).takeIf { it.size == 3 } ?: return@mapNotNull null
        Event(Did.entries.find { it.name == did } ?: return@mapNotNull null, about, at.toLongOrNull() ?: return@mapNotNull null)
    }

    private fun tell(did: Did, p: Paper) {
        events = (listOf(Event(did, p.subject, System.currentTimeMillis())) + events.filter { it.did != did || it.about != p.subject }).take(30)
        prefs.edit { putString("events", events.joinToString("\n") { "${it.did.name}\t${it.at}\t${it.about}" }) }
    }

    fun clearEvents() {
        events = emptyList()
        cleared = System.currentTimeMillis()
        prefs.edit { remove("events").putLong("cleared", cleared) }
    }

    private val db get() = FirebaseFirestore.getInstance()

    var course by mutableStateOf(""); private set
    var year by mutableIntStateOf(1); private set
    var second by mutableStateOf(false); private set
    var name by mutableStateOf(""); private set
    var mail by mutableStateOf(""); private set
    var photo by mutableStateOf<String?>(null); private set
    var gate by mutableStateOf(Gate.SignedOut); private set

    var look by mutableStateOf(Look.entries[prefs.getInt("look", 0)]); private set
    var frost by mutableFloatStateOf(prefs.getFloat("frost", 0.35f)); private set
    /** The banner that came first last time and the papers on banners then, so that others do next time. */
    var front: String
        get() = prefs.getString("front", "").orEmpty()
        set(key) = prefs.edit { putString("front", key) }
    var seen by mutableLongStateOf(prefs.getLong("seen", 0)); private set

    /** Opened as soon as the student is known, so home is already filled when the splash ends. */
    var library by mutableStateOf<Library?>(null); private set
    private var libraryFor = ""
    var bank: Bank? = null; private set
    var office: Office? = null; private set
    var reach: com.stacq.ptu.data.Reach? = null; private set

    /** The paper of a link that was tapped, until it is open. */
    var link by mutableStateOf<String?>(null)

    /** The name they typed, kept on the phone. */
    private var called = ""
    /** True once Stacq is sure they have never typed one. */
    private var nameless = false

    val sem get() = year * 2 - if (second) 0 else 1

    init {
        if (auth.user != null && prefs.getString("uid", null) == auth.user?.uid) {
            course = prefs.getString("course", "")!!
            year = prefs.getInt("year", 1)
            second = prefs.getBoolean("second", false)
            called = prefs.getString("name", "")!!
        }
        readUser()
    }

    private fun readUser() {
        val u = auth.user
        mail = u?.email.orEmpty()
        name = called.ifEmpty { u?.displayName?.takeIf { it.isNotBlank() } ?: mail.substringBefore("@") }
        photo = u?.photoUrl?.toString()
        gate = when {
            u == null -> Gate.SignedOut
            !u.isEmailVerified -> Gate.Unverified
            nameless -> Gate.NoName
            course.isEmpty() -> Gate.NoCourse
            else -> Gate.Ready
        }
        openLibrary()
    }

    private fun openLibrary() {
        val key = if (gate == Gate.Ready) "${auth.user?.uid} $course" else ""
        if (key != libraryFor) {
            library?.close()
            bank?.close()
            office?.close()
            reach?.close()
            reach = if (key.isEmpty()) null else com.stacq.ptu.data.Reach(auth.user!!.uid, prefs)
            libraryFor = key
            // Before the library, which is what the pages watch.
            bank = if (key.isEmpty()) null else Bank(auth.user!!.uid, files, files.bank)
            office = if (key.isEmpty()) null else Office(auth.user!!.uid, course, prefs)
            library = if (key.isEmpty()) null else Library(auth.user!!.uid, course, files.kept, ::tell).also { it.start() }
        }
    }

    /** Call after any sign-in step, and on launch to pick up changes made elsewhere. */
    suspend fun refresh() {
        val u = auth.user
        if (u != null && u.isEmailVerified) {
            val doc = db.document("users/${u.uid}").get().explain()
            if (prefs.getString("uid", null) != u.uid) called = ""
            doc.getString("name")?.let { called = it }
            nameless = called.isEmpty() && !doc.metadata.isFromCache
            if (doc.exists()) keep(doc.getString("course").orEmpty(), doc.getLong("year")?.toInt() ?: 1, doc.getBoolean("second") == true)
            else if (!doc.metadata.isFromCache) keep("", 1, false)
        }
        readUser()
    }

    val named get() = called.isNotEmpty()

    /** What to suggest: the account's own name without any college number in it. */
    val suggested: String get() = auth.user?.displayName.orEmpty().split(' ').filter { w -> w.isNotEmpty() && w.none { it.isDigit() } }
        .joinToString(" ") { w -> if (w.length > 2 && w.all { it.isUpperCase() }) w[0] + w.drop(1).lowercase() else w }.take(40)

    suspend fun rename(to: String) {
        val n = to.trim().replace(Regex("\\s+"), " ")
        if (n.count { it.isLetter() } < 2) throw Problem("Type your name, not your college number.")
        auth.rename(n)
        called = n
        nameless = false
        prefs.edit { putString("uid", auth.user?.uid).putString("name", n) }
        // Goes out by itself, now or when there is internet, so their next phone does not ask again.
        if (course.isNotEmpty()) db.document("users/${auth.user?.uid}").set(profile(course, year, second))
        readUser()
        sign()
    }

    /** Stores a new profile picture beside the shared files, or takes the present one away. */
    suspend fun changePhoto(to: android.graphics.Bitmap?) {
        val uid = auth.user?.uid ?: throw Problem("You are signed out. Sign in and try again.")
        val before = photo
        val old = files.ownFace(before)
        var at: String? = null
        if (to != null) {
            val id = library?.newId() ?: return
            val jpg = File.createTempFile("face", ".jpg", files.cache)
            try {
                jpg.outputStream().use { to.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
                files.putPicture(jpg, uid, id)
                at = files.faceAt(uid, id)
                jpg.copyTo(files.faceFile(at), overwrite = true)
            } finally {
                jpg.delete()
            }
        }
        auth.picture(at)
        readUser()
        // The old one is of no use to anyone now.
        before?.let { files.faceFile(it).delete() }
        if (old != null) scope.launch { try { files.delete(old.first, old.second) } catch (_: Problem) {} }
    }

    private var signing = false

    /** Puts their present name on what they shared under an older one. */
    fun sign() {
        val to = library
        if (to == null || signing || called.isEmpty()) return
        signing = true
        scope.launch {
            try {
                to.sign(called)
            } catch (_: Problem) {
                // Left for the next time the list changes.
            } finally {
                signing = false
            }
        }
    }

    suspend fun finishSetup(course: String, sem: Int) {
        val year = (sem + 1) / 2
        write(course, year, sem % 2 == 0)
        keep(course, year, sem % 2 == 0)
        readUser()
    }

    suspend fun signOut(context: Context) {
        auth.signOut()
        prefs.edit { remove("uid").remove("course").remove("year").remove("second").remove("seen").remove("opened").remove("last").remove("name").remove("events").remove("cleared").remove("usage").remove("learned")
            for (k in listOf("wants", "wants_at", "wants_settled", "came", "read", "reading", "readers", "readers_told")) remove(k) }
        course = ""
        seen = 0
        called = ""
        nameless = false
        events = emptyList()
        cleared = 0
        readUser()
        auth.forgetChoice(context)
    }

    private suspend fun write(course: String, year: Int, second: Boolean) {
        val uid = auth.user?.uid ?: throw Problem("You are signed out. Sign in and try again.")
        db.document("users/$uid").set(profile(course, year, second)).explain()
    }

    private fun profile(course: String, year: Int, second: Boolean) = 
        mapOf("course" to course, "year" to year, "second" to second) + if (called.isEmpty()) emptyMap() else mapOf("name" to called)

    private fun keep(course: String, year: Int, second: Boolean) {
        this.course = course
        this.year = year
        this.second = second
        // Someone new to this phone starts with nothing marked as new.
        if (seen == 0L) markSeen()
        prefs.edit {
            putString("uid", auth.user?.uid).putString("course", course).putInt("year", year).putBoolean("second", second)
        }
    }

    private suspend fun <T> com.google.android.gms.tasks.Task<T>.explain(): T = try {
        kotlinx.coroutines.withTimeout(12_000) { await() }
    } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
        throw Problem("No internet connection. Connect and try again.")
    } catch (e: FirebaseFirestoreException) {
        android.util.Log.w("Stacq", "firestore: ${e.code}")
        throw Problem(
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) "This account cannot use Stacq."
            else "Could not reach Stacq. Check your internet and try again."
        )
    }

    fun chooseLook(look: Look) {
        this.look = look
        prefs.edit { putInt("look", look.ordinal) }
    }

    fun chooseFrost(frost: Float) {
        this.frost = frost
        prefs.edit { putFloat("frost", frost) }
    }

    /** Everything newer than this shows as new. */
    fun markSeen() {
        seen = System.currentTimeMillis()
        prefs.edit { putLong("seen", seen) }
    }

    suspend fun deleteAccount(context: Context) {
        val u = auth.user ?: throw Problem("You are signed out. Sign in and try again.")
        // Firebase only deletes accounts that signed in moments ago. Check before removing anything.
        if (System.currentTimeMillis() - (u.metadata?.lastSignInTimestamp ?: 0) > 4 * 60_000) {
            throw Problem("For safety, log out and sign in again, then delete within a few minutes.")
        }
        db.collection("users/${u.uid}/saved").get().explain().documents.forEach { it.reference.delete() }
        try { office?.forget() } catch (_: Problem) {}
        db.document("users/${u.uid}").delete().explain()
        files.ownFace(photo)?.let { try { files.delete(it.first, it.second) } catch (_: Problem) {} }
        auth.delete()
        signOut(context)
    }
}
