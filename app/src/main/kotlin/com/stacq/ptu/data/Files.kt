package com.stacq.ptu.data

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.google.firebase.auth.FirebaseAuth
import com.stacq.ptu.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

const val MAX_FILE = 25_000_000L

/** The file was taken down. */
class Gone : Problem("This has been taken down.")

/** The server itself stumbled, which is often over a moment later. */
class Stumble(said: String) : Problem(said)

/** Moves PDFs between the phone and the file server, which checks who is asking. */
class Files(val context: Context) {
    companion object {
        /** Debug builds may point this at a server on the developer's computer. */
        var base: String = BuildConfig.FILES
    }

    private val dir = File(context.filesDir, "papers").apply { mkdirs() }

    val cache: File get() = context.cacheDir

    /** Where the list of papers is kept between visits. */
    val kept = File(context.filesDir, "feed.json")
    val bank = File(context.filesDir, "bank.json")

    /** The small picture of a first page, or null if there is none. */
    suspend fun picture(p: Paper): ByteArray? = net {
        val c = open(p.uid, p.id, "GET", "t")
        if (c.responseCode == 404) null
        else {
            check(c)
            c.inputStream.use { it.readBytes() }
        }
    }

    suspend fun putPicture(picture: File, uid: String, id: String) = net {
        val c = open(uid, id, "PUT", "t")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "image/jpeg")
        c.setFixedLengthStreamingMode(picture.length())
        picture.inputStream().use { from -> c.outputStream.use { from.copyTo(it) } }
        check(c)
    }

    fun used(): Long = dir.listFiles().orEmpty().sumOf { it.length() } + aheadUsed()
    fun clear() {
        dir.listFiles().orEmpty().forEach { it.delete() }
        synchronized(coming) { early.listFiles().orEmpty().filter { it.name.substringBefore('.') !in coming }.forEach { it.delete() } }
    }

    /** Files fetched before anyone asked, and the ones left half way. */
    private val early = File(context.cacheDir, "ahead").apply { mkdirs() }
    private val coming = HashMap<String, Arriving>()
    /** Outlives the page that started it. */
    val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // A file left half way takes the room it fills, not the room it will fill.
    private fun aheadUsed() = early.listFiles().orEmpty().sumOf { f ->
        if (f.name.endsWith(".part")) try { android.system.Os.stat(f.path).st_blocks * 512 } catch (_: android.system.ErrnoException) { 0L } else f.length()
    }

    /** Opens something that has to be closed again, also when whoever asked has left meanwhile. */
    suspend fun <T : AutoCloseable> opened(open: () -> T): T {
        val one = work.async { runCatching(open) }
        try {
            return one.await().getOrThrow()
        } catch (e: CancellationException) {
            work.launch { one.await().getOrNull()?.close() }
            throw e
        }
    }

    /** The file if all of it is on this phone. */
    fun have(p: Paper): File? = synchronized(coming) {
        val file = File(dir, "${p.id}.pdf")
        if (!file.exists()) File(early, "${p.id}.pdf").let { if (it.exists()) it.renameTo(file) }
        file.takeIf { it.exists() }
    }

    /** The file on its way here. Whoever holds it must let go of it with [drop]. */
    fun hold(p: Paper, all: Boolean = true): Arriving = synchronized(coming) {
        val a = coming.getOrPut(p.id) {
            Arriving(p.size.coerceAtLeast(1), File(early, "${p.id}.part"), File(early, "${p.id}.map"), File(early, "${p.id}.pdf"), work) { part ->
                val c = open(p.uid, p.id, "GET")
                c.readTimeout = 15_000
                c.setRequestProperty("Accept-Encoding", "identity")
                if (part != null) c.setRequestProperty("Range", "bytes=${part.first}-${part.last}")
                if (c.responseCode == 404) throw Gone()
                check(c)
                val total = if (c.responseCode == 206) c.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull() else c.contentLengthLong
                Answer(c.responseCode == 206, total ?: -1, c.inputStream) { c.disconnect() }
            }.also { a -> a.whole.invokeOnCompletion { synchronized(coming) { if (coming[p.id] === a) { coming -= p.id; if (a.users == 0) a.shut() } } } }
        }
        a.users++
        if (all) {
            a.wanted = true
            a.start()
        }
        a
    }

    fun drop(a: Arriving) = synchronized(coming) {
        if (--a.users > 0) return@synchronized
        a.patient = false
        if (a.whole.isCompleted) a.shut()
        // What little is left may as well come.
        else if (a.left > 1_500_000 || !a.running) {
            coming.values -= a
            work.launch { a.stop(); a.shut() }
        }
    }

    private val two = Semaphore(2)
    private var spent = 0L

    /** Fetches a file somebody is looking at the card of, so it opens at once. Careful with mobile data, and quiet about failing. */
    suspend fun ahead(p: Paper) {
        if (base.isEmpty() || p.id.isEmpty() || p.size <= 0) return
        two.withPermit {
            net {
                if (File(dir, "${p.id}.pdf").exists() || File(early, "${p.id}.pdf").exists()) return@net
                val net = context.getSystemService(ConnectivityManager::class.java)
                val paid = net.isActiveNetworkMetered
                if (paid && net.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) return@net
                if (net.activeNetwork == null || paid && spent > 15_000_000) return@net
                // A file somebody opened comes first. It may be this one.
                while (synchronized(coming) { coming.values.any { it.wanted } }) delay(500)
                if (File(dir, "${p.id}.pdf").exists() || File(early, "${p.id}.pdf").exists()) return@net
                tidy()
                val a = hold(p, all = false)
                val before = a.left
                try {
                    if (p.size <= if (paid) 1_500_000 else 8_000_000) {
                        a.start()
                        a.whole.await()
                    } else {
                        a.edges(if (paid) 250_000 else 600_000)
                        try { a.taste(context) } catch (_: IllegalStateException) {}
                        a.edges(0)
                    }
                } finally {
                    spent += before - a.left
                    drop(a)
                }
            }
        }
    }

    private fun tidy() = synchronized(coming) {
        var over = aheadUsed() - 150_000_000
        for (f in early.listFiles().orEmpty().sortedBy { it.lastModified() }) {
            if (over <= 0) break
            if (f.name.substringBefore('.') in coming) continue
            over -= f.length()
            f.delete()
        }
    }

    private suspend fun open(uid: String, id: String, method: String, kind: String = "f"): HttpURLConnection {
        if (base.isEmpty()) throw Problem("The file server is not connected yet.")
        val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token ?: throw Problem("You are signed out. Sign in and try again.")
        return (URL("$base/$kind/$uid/$id").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }
    }

    /** The file on this phone, fetched first if needed. */
    suspend fun get(p: Paper, progress: (Float) -> Unit): File = net {
        have(p) ?: hold(p).let { a ->
            val told = work.launch { a.progress.collect { progress(it) } }
            try {
                a.whole.await()
                have(p) ?: throw IOException("moved")
            } finally {
                told.cancel()
                drop(a)
            }
        }
    }

    /** [again] is another try with a file that may have arrived already. */
    suspend fun put(file: File, uid: String, id: String, again: Boolean = false, progress: (Float) -> Unit) = net {
        var tries = if (again) 1 else 0
        val most = tries + 3
        while (true) try {
            val c = open(uid, id, "PUT")
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/pdf")
            c.setFixedLengthStreamingMode(file.length())
            file.inputStream().use { from -> c.outputStream.use { copy(from, it, file.length(), progress) } }
            // "Already there" after a dropped try means that try had arrived.
            if (tries == 0 || c.responseCode != 409) check(c)
            break
        } catch (e: Exception) {
            if (e !is IOException && e !is Stumble) throw e
            android.util.Log.w("Stacq", "put: ${e.javaClass.simpleName}: ${e.message}")
            if (++tries == most) throw e
            delay(tries * 1000L)
        }
        file.copyTo(File(dir, "$id.pdf"), overwrite = true)
        Unit
    }

    suspend fun delete(p: Paper) = delete(p.uid, p.id)

    suspend fun delete(uid: String, id: String) = net {
        val c = open(uid, id, "DELETE")
        check(c)
        File(dir, "$id.pdf").delete()
        early.listFiles { f -> f.name.startsWith("$id.") }.orEmpty().forEach { it.delete() }
    }

    /** A profile picture: Google's own, or one kept on the file server. */
    suspend fun face(url: String): Bitmap? = net {
        val kept = faceFile(url)
        if (!kept.exists()) {
            val own = ownFace(url)
            val c = if (own != null) open(own.first, own.second, "GET", "t")
            else (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
            if (c.responseCode != 200) return@net null
            kept.writeBytes(c.inputStream.use { it.readBytes() })
        }
        BitmapFactory.decodeFile(kept.path)
    }

    fun faceFile(url: String) = File(context.cacheDir, "photo-${url.hashCode()}")

    /** Whose it is and its id, if the picture is on the file server. */
    fun ownFace(url: String?): Pair<String, String>? =
        url?.takeIf { base.isNotEmpty() && it.startsWith("$base/t/") }?.removePrefix("$base/t/")?.split('/')?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    fun faceAt(uid: String, id: String) = "$base/t/$uid/$id"

    /** Opens a chosen photo, turned the right way up. */
    suspend fun look(uri: Uri): Bitmap = net { photo(context.contentResolver, uri) }

    private val few = Semaphore(3)

    /** The same, small enough for one of many pages on the screen. */
    suspend fun small(uri: Uri): Bitmap = few.withPermit { net { photo(context.contentResolver, uri, 420) } }

    suspend fun photos(uris: List<Uri>): Boolean = net { uris.all { isPhoto(context.contentResolver, it) } }

    // The scanner hands over plain files, which have no type of their own.
    private fun isPhoto(r: ContentResolver, uri: Uri) = uri.scheme == "file" || r.getType(uri)?.startsWith("image/") == true

    /** Puts a copy in the phone's Downloads folder. Android 10 and later. */
    suspend fun export(file: File, name: String) = net {
        val r = context.contentResolver
        val uri = r.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            },
        ) ?: throw Problem("Could not save to Downloads.")
        r.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        Unit
    }

    /** Takes one PDF, or any number of photos, which become the pages of one. */
    suspend fun prepare(uris: List<Uri>): File = net {
        val r = context.contentResolver
        val out = File.createTempFile("share", ".pdf", context.cacheDir)
        if (uris.size == 1 && r.getType(uris[0]) == "application/pdf") {
            r.openInputStream(uris[0])!!.use { from -> out.outputStream().use { from.copyTo(it) } }
            if (!out.inputStream().use { s -> ByteArray(5).also { s.read(it) } }.contentEquals("%PDF-".toByteArray())) throw Problem("That file is not a PDF.")
        } else {
            if (!uris.all { isPhoto(r, it) }) throw Problem("Choose one PDF, or photos only.")
            photosToPdf(uris.asSequence().map { photo(r, it) }, uris.size, out)
        }
        if (out.length() > MAX_FILE) throw Problem("That is ${sizeText(out.length())}. The limit is ${sizeText(MAX_FILE)}.")
        out
    }

    private fun photo(r: ContentResolver, uri: Uri, most: Int = 1800): Bitmap {
        return if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val f = most.toFloat() / maxOf(info.size.width, info.size.height)
            if (f < 1) d.setTargetSize((info.size.width * f).toInt().coerceAtLeast(1), (info.size.height * f).toInt().coerceAtLeast(1))
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            r.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
            o.inSampleSize = Integer.highestOneBit((maxOf(o.outWidth, o.outHeight) / most).coerceAtLeast(1))
            o.inJustDecodeBounds = false
            r.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) } ?: throw Problem("One of those photos could not be read.")
        }
    }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code in 200..299) return
        val said = try { c.errorStream?.use { it.readBytes().decodeToString().take(60) }.orEmpty() } catch (_: IOException) { "" }
        android.util.Log.w("Stacq", "files: $code $said")
        val words = when (code) {
            403 if said == "Blocked" -> "You cannot share files at the moment. To ask why, use Report a problem."
            401, 403 -> "The file server did not accept this account. Sign out and in again."
            413 -> "That file is too large."
            429 -> "Too many files at once. Wait a minute and try again."
            else -> "The file server had a problem ($code${if (said.isEmpty() || '<' in said) "" else ", $said"})."
        }
        throw if (code >= 500) Stumble(words) else Problem(words)
    }

    private suspend fun copy(from: InputStream, to: OutputStream, total: Long, progress: (Float) -> Unit) {
        val buf = ByteArray(64 * 1024)
        var done = 0L
        while (true) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val n = from.read(buf)
            if (n < 0) return
            to.write(buf, 0, n)
            done += n
            progress((done.toFloat() / total.coerceAtLeast(1)).coerceAtMost(1f))
        }
    }

    private suspend fun <T> net(work: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            work()
        } catch (e: IOException) {
            android.util.Log.w("Stacq", "files: ${e.javaClass.simpleName}: ${e.message}")
            throw Problem(why(e))
        } catch (e: com.google.firebase.FirebaseException) {
            throw Problem("Could not check your account. Check your internet and try again.")
        } catch (e: SecurityException) {
            throw Problem("That file could not be opened.")
        }
    }
}

/**
 * Writes JPEGs straight into a PDF, one per page. Android's own PdfDocument
 * stores photos uncompressed, which makes files about ten times larger.
 */
internal fun photosToPdf(photos: Sequence<Bitmap>, count: Int, out: File) {
    var at = 0L
    val offsets = LongArray(3 + count * 3)
    out.outputStream().buffered().use { o ->
        fun raw(b: ByteArray) { o.write(b); at += b.size }
        fun text(s: String) = raw(s.toByteArray(Charsets.ISO_8859_1))
        fun obj(n: Int, body: () -> Unit) { offsets[n] = at; text("$n 0 obj\n"); body(); text("\nendobj\n") }
        text("%PDF-1.4\n")
        obj(1) { text("<</Type/Catalog/Pages 2 0 R>>") }
        obj(2) { text("<</Type/Pages/Count $count/Kids[${(0 until count).joinToString(" ") { "${3 + it * 3} 0 R" }}]>>") }
        photos.forEachIndexed { i, bmp ->
            val n = 3 + i * 3
            val w = 595
            val h = w * bmp.height / bmp.width
            val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
            val draw = "q $w 0 0 $h 0 0 cm /P Do Q"
            obj(n) { text("<</Type/Page/Parent 2 0 R/MediaBox[0 0 $w $h]/Contents ${n + 1} 0 R/Resources<</XObject<</P ${n + 2} 0 R>>>>>>") }
            obj(n + 1) { text("<</Length ${draw.length}>>stream\n$draw\nendstream") }
            obj(n + 2) {
                text("<</Type/XObject/Subtype/Image/Width ${bmp.width}/Height ${bmp.height}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${jpg.size}>>stream\n")
                raw(jpg)
                text("\nendstream")
            }
            bmp.recycle()
        }
        val table = at
        text("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
        for (n in 1 until offsets.size) text("${offsets[n].toString().padStart(10, '0')} 00000 n \n")
        text("trailer<</Size ${offsets.size}/Root 1 0 R>>\nstartxref\n$table\n%%EOF")
    }
}
