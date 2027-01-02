package com.stacq.ptu.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.stacq.ptu.data.Arriving
import com.stacq.ptu.data.pdf
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What is on the screen: the first and last page, which way they go and how. [peek] is the page looked at in the strip of small ones, -1 while that is shut. */
internal data class Look(val first: Int, val last: Int, val down: Boolean, val moving: Boolean, val pulled: Boolean, val peek: Int = -1)

/** How finely a page is drawn. */
private enum class Grain { Tiny, Small, Sharp }

/** The width of a tiny page in pixels, and how many of them are kept. */
private const val TINY = 176
private const val KEEP = 240

/**
 * The pages of a file, drawn by Android's PDF reader, which allows one open page at a time.
 * The ones on the screen come first, then the next ones, so they are ready before they are reached.
 */
internal class Pages private constructor(private var pdf: PdfRenderer, start: Int) : AutoCloseable {
    val count = pdf.pageCount
    private val one = Mutex()
    private var closed = false
    private val known = BooleanArray(count)
    private val bad = mutableSetOf<Int>()

    /** Height over width for each page. Until all of the file is here, a page not seen yet is taken to be like the first one seen. */
    var shapes: List<Float> by mutableStateOf(emptyList()); private set
    val sharp = mutableStateMapOf<Int, ImageBitmap>()
    val small = mutableStateMapOf<Int, ImageBitmap>()
    /** For the strip of small pages. */
    val tiny = mutableStateMapOf<Int, ImageBitmap>()
    /** All of the file is here, so any page can be drawn without waiting for the internet. */
    private var whole by mutableStateOf(false)
    /** True once there is a page to see. */
    var begun by mutableStateOf(false); private set

    init {
        val at = start.coerceIn(0, (count - 1).coerceAtLeast(0))
        if (count > 0) {
            val s = pdf.openPage(at).use { it.height.toFloat() / it.width }
            shapes = List(count) { s }
            known[at] = true
        }
    }

    companion object {
        fun of(file: File, start: Int) = of(PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)), start).also { it.whole = true }

        private fun of(pdf: PdfRenderer, start: Int) = try { Pages(pdf, start) } catch (e: Exception) { pdf.close(); throw e }

        /** Opens a file that is still on its way. Waits only for the parts it needs. */
        fun of(a: Arriving, context: Context, start: Int) = of(a.pdf(context), start)
    }

    /** All of it is here now: reads straight from the file, and learns the real shape of every page. */
    suspend fun settle(file: File) = withContext(Dispatchers.IO) {
        val next = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
        one.withLock {
            if (closed) return@withContext next.close()
            pdf.close()
            pdf = next
            bad.clear()
        }
        whole = true
        measure()
    }

    suspend fun measure() = withContext(Dispatchers.IO) {
        val all = shapes.toFloatArray()
        for (i in 0 until count) if (!known[i]) one.withLock {
            if (closed) return@withContext
            try { all[i] = pdf.openPage(i).use { it.height.toFloat() / it.width } } catch (_: IllegalStateException) {} catch (_: IOException) {}
            known[i] = true
        } else all[i] = shapes[i]
        val now = all.toList()
        if (now != shapes) shapes = now
    }

    /** Keeps drawing what [look] needs, until cancelled. */
    suspend fun follow(width: Int, look: () -> Look) {
        while (true) {
            val l = look()
            val all = whole
            val job = next(l)
            if (job == null) {
                snapshotFlow { look() to whole }.first { it != l to all }
                continue
            }
            // Out of sight and not next: let go, a sharp page is large.
            sharp.keys.filter { it < l.first - 1 || it > l.last + 1 }.forEach { sharp -= it }
            small.keys.filter { it < l.first - 9 || it > l.last + 9 }.forEach { small -= it }
            if (tiny.size > KEEP) (if (l.peek >= 0) l.peek else l.first).let { at -> tiny.keys.maxByOrNull { abs(it - at) } }?.let { tiny -= it }
            draw(job.first, width, job.second)
        }
    }

    /** The first one to be seen, drawn while the page is still growing out of its card. */
    suspend fun begin(i: Int, width: Int) { if (count > 0) draw(i.coerceIn(0, count - 1), width, Grain.Sharp) }

    /** The nearest pages to [at] first, so those looked at in the strip come before the others. */
    private fun little(at: Int, far: Int): Pair<Int, Grain>? =
        if (!whole) null else (0..far).asSequence().flatMap { sequenceOf(at + it, at - it) }.firstOrNull { it in 0 until count && it !in bad && it !in tiny }?.let { it to Grain.Tiny }

    /** The page to draw now, and how. */
    private fun next(l: Look): Pair<Int, Grain>? {
        if (l.peek >= 0) little(l.peek, 9)?.let { return it }
        return near(l)?.let { (i, fine) -> i to if (fine) Grain.Sharp else Grain.Small } ?: if (l.moving || l.pulled) null else little(l.first, KEEP / 2)
    }

    private fun near(l: Look): Pair<Int, Boolean>? {
        fun lacks(i: Int, fine: Boolean) = i in 0 until count && i !in bad && i !in sharp && (fine || i !in small)
        val step = if (l.down) 1 else -1
        val seen = if (l.down) l.first..l.last else l.last downTo l.first
        val front = if (l.down) l.last else l.first
        val back = if (l.down) l.first else l.last
        // While things move a small picture is there sooner.
        if (l.moving || l.pulled) seen.firstOrNull { lacks(it, false) }?.let { return it to false }
        if (l.pulled) return (1..3).map { front + step * it }.firstOrNull { lacks(it, false) }?.let { it to false }
        seen.firstOrNull { lacks(it, true) }?.let { return it to true }
        if (lacks(front + step, true)) return front + step to true
        (2..6).map { front + step * it }.firstOrNull { lacks(it, false) }?.let { return it to false }
        if (lacks(back - step, true)) return back - step to true
        return (2..3).map { back - step * it }.firstOrNull { lacks(it, false) }?.let { it to false }
    }

    private class Drawn(val shape: Float, val page: ImageBitmap?, val little: ImageBitmap?, val tiny: ImageBitmap?)

    private suspend fun draw(i: Int, width: Int, grain: Grain) {
        val fine = grain == Grain.Sharp
        val done: Any? = withContext(Dispatchers.Default) {
            one.withLock {
                if (closed) return@withLock null
                // Somebody else was quicker.
                if (fine && i in sharp) return@withContext false
                try {
                    pdf.openPage(i).use { page ->
                        val shape = page.height.toFloat() / page.width
                        val w = if (fine) width else if (grain == Grain.Small) width / 4 else TINY
                        val b = Bitmap.createBitmap(w, (w * shape).toInt().coerceIn(1, 8000), Bitmap.Config.ARGB_8888)
                        b.eraseColor(android.graphics.Color.WHITE)
                        page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val little = if (fine && i !in small) Bitmap.createScaledBitmap(b, width / 4, (b.height / 4).coerceAtLeast(1), true) else null
                        val tiny = if (i in tiny) null else (if (grain == Grain.Tiny) b else Bitmap.createScaledBitmap(little ?: b, TINY, (TINY * shape).toInt().coerceIn(1, TINY * 8), true)).copy(Bitmap.Config.RGB_565, false)?.asImageBitmap()
                        Drawn(shape, if (grain == Grain.Tiny) null else ready(b), little?.let(::ready), tiny)
                    }
                } catch (e: IllegalStateException) {
                    Log.w("Stacq", "page $i: ${e.message}")
                    null
                } catch (e: IOException) {
                    Log.w("Stacq", "page $i: ${e.message}")
                    null
                }
            }
        }
        if (done !is Drawn) {
            if (done == null) bad += i
            return
        }
        if (!known[i]) {
            known[i] = true
            if (abs(shapes[i] - done.shape) > 0.001f) shapes = shapes.toMutableList().also { it[i] = done.shape }
        }
        done.tiny?.let { tiny[i] = it }
        if (done.page == null) return
        if (fine) sharp[i] = done.page else small[i] = done.page
        done.little?.let { small[i] = it }
        begun = true
    }

    // Handed to the graphics chip here, so no frame has to wait for it.
    private fun ready(b: Bitmap) = (b.copy(Bitmap.Config.HARDWARE, false)?.also { b.recycle() } ?: b).asImageBitmap()

    /** Waits for a page that is being drawn, so not for the main thread. */
    override fun close() = runBlocking {
        one.withLock {
            if (!closed) {
                closed = true
                pdf.close()
            }
        }
    }
}
