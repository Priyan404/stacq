package com.stacq.ptu.data

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** Reads a paper on this phone. Nothing leaves it, and it needs no internet. */
suspend fun readPaper(file: File): List<Question> = questions(readSheets(file, 12))

/** What the first page says the paper is. Null if it could not be read. */
suspend fun readCover(file: File, known: List<Known>, own: String): Cover? = try {
    if (!Eyes.open(7_000)) null
    else kotlinx.coroutines.withTimeoutOrNull(9_000) { readSheets(file, 1).firstOrNull()?.let { s -> withContext(Dispatchers.Default) { cover(s, known, own) } } }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("Stacq", "cover: ${e.javaClass.simpleName}: ${e.message}")
    null
}

/** Where the first page of a paper is among photos, if it is not the first already. Null when in doubt. */
suspend fun firstPage(photos: List<Uri>, files: Files): Uri? = try {
    if (photos.size < 2 || !Eyes.open(7_000)) null
    else withContext(Dispatchers.Default) {
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            photos.take(12).firstOrNull { u -> files.look(u).let { b -> cover(read(reader, b)).starts.also { b.recycle() } } }.takeIf { it != photos[0] }
        } finally {
            reader.close()
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("Stacq", "first: ${e.javaClass.simpleName}: ${e.message}")
    null
}

private suspend fun read(reader: TextRecognizer, b: Bitmap): Sheet = Sheet(reader.process(InputImage.fromBitmap(b, 0)).await().textBlocks.flatMap { it.lines }.mapNotNull { l ->
    l.boundingBox?.let { r -> Bit(l.text, r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat()) }
}, b.width.toFloat(), b.height.toFloat())

private suspend fun readSheets(file: File, most: Int): List<Sheet> = withContext(Dispatchers.Default) {
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            (0 until pdf.pageCount.coerceAtMost(most)).map { i ->
                val b = pdf.openPage(i).use { page ->
                    val w = 1700
                    Bitmap.createBitmap(w, (w.toFloat() * page.height / page.width).toInt().coerceIn(1, 4000), Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(android.graphics.Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
                read(reader, b).also { b.recycle() }
            }
        }
    } finally {
        reader.close()
    }
}

/** The questions of every paper this phone has asked about. They stay on it, so searching them needs no internet. */
class Bank(private val uid: String, private val files: Files, private val kept: File) {
    private val scope = MainScope()
    private val one = Mutex()
    private val writing = Dispatchers.IO.limitedParallelism(1)
    private val read = mutableStateMapOf<String, List<Question>>()
    /** Papers nobody has read yet, and when that was last asked. */
    private val none = mutableMapOf<String, Long>()
    var busy by mutableStateOf(false); private set
    var trouble by mutableStateOf<String?>(null); private set

    init {
        try {
            val o = JSONObject(kept.readText())
            if (o.getString("uid") == uid) o.getJSONObject("read").let { r -> r.keys().forEach { read[it] = unpack(r.getString(it)) } }
        } catch (_: IOException) {
        } catch (_: JSONException) {
        }
    }

    fun of(p: Paper): List<Question>? = read[p.id]

    /** Every question in these papers. */
    fun asked(papers: List<Paper>): List<Asked> = papers.flatMap { p -> read[p.id].orEmpty().map { Asked(p, it) } }

    /** Fetches what is not here yet. The student's own papers that nobody has read are read now. */
    suspend fun load(papers: List<Paper>) = one.withLock {
        val now = System.currentTimeMillis()
        val want = papers.filter { !it.note && it.id !in read && now - (none[it.id] ?: 0) > 3_600_000 }
        if (want.isEmpty()) return@withLock
        busy = true
        try {
            want.chunked(100).forEach { some ->
                val got = Web.questions(some.map { it.id })
                read += got
                some.filter { it.id !in got }.forEach { none[it.id] = now }
            }
            trouble = null
            keep()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Stacq", "bank: ${e.javaClass.simpleName}: ${e.message}")
            trouble = why(e)
        } finally {
            busy = false
        }
        val unread = want.filter { it.uid == uid && it.id in none }
        if (unread.isNotEmpty()) scope.launch { unread.forEach { learn(it) } }
    }

    private val reading = Mutex()
    /** The paper being read at this moment. */
    var now by mutableStateOf<String?>(null); private set

    /** Reads one of the student's own papers and gives everyone its questions. */
    suspend fun learn(p: Paper) = reading.withLock {
        if (p.note || p.uid != uid || p.id in read) return@withLock
        // Tried again the next time the app opens.
        if (!Eyes.open(120_000)) return@withLock
        now = p.id
        try {
            val list = readPaper(files.get(p) {})
            Web.teach(p.id, uid, list.pack())
            read[p.id] = list
            none -= p.id
            keep()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Tried again the next time the app opens.
            Log.w("Stacq", "read: ${e.javaClass.simpleName}: ${e.message}")
        } finally {
            now = null
        }
    }

    fun forget(p: Paper) {
        if (read.remove(p.id) != null) keep()
        if (!p.note && p.uid == uid) scope.launch { try { Web.erase("questions/${p.id}") } catch (e: IOException) { Log.w("Stacq", "forget: ${e.message}") } }
    }

    private fun keep() {
        val all = read.toMap()
        scope.launch(writing) {
            try {
                kept.writeText(JSONObject().put("uid", uid).put("read", JSONObject(all.mapValues { it.value.pack() })).toString())
            } catch (e: IOException) {
                Log.w("Stacq", "keep: ${e.message}")
            }
        }
    }

    fun close() = scope.cancel()
}
