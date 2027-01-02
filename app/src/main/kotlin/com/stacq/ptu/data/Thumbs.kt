package com.stacq.ptu.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The top of each file's first page, as a small picture. Made once by whoever shares it, then kept on the phone. */
class Thumbs(private val files: Files) {
    private val dir = File(files.cache, "thumbs").apply { mkdirs() }
    private val near = object : LruCache<String, ImageBitmap>(24_000_000) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val hopeless = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val few = Semaphore(4)

    fun ready(id: String): ImageBitmap? = near.get(id)

    suspend fun ahead(p: Paper) = try { files.ahead(p) } catch (_: Problem) {}

    /** Null when there is none to show, now or ever. */
    suspend fun of(p: Paper): ImageBitmap? = ready(p.id) ?: if (p.id in hopeless) null else few.withPermit {
        withContext(Dispatchers.IO) {
            try {
                val f = File(dir, "${p.id}.jpg")
                if (!f.exists()) fetch(p, f)
                BitmapFactory.decodeFile(f.path)?.asImageBitmap()?.also { near.put(p.id, it) }
            } catch (_: Problem) {
                null
            }
        }
    }

    private suspend fun fetch(p: Paper, to: File) {
        val sent = files.picture(p)
        if (sent != null) {
            val part = File.createTempFile("thumb", null, files.cache)
            part.writeBytes(sent)
            part.renameTo(to)
            return
        }
        // Shared before pictures existed: make it from the file itself, if that is not too much to fetch.
        if (p.size > 8_000_000 || !make(files.get(p) {}, to)) hopeless += p.id
        else if (p.uid == FirebaseAuth.getInstance().currentUser?.uid) try { files.putPicture(to, p.uid, p.id) } catch (_: Problem) {}
    }

    /** Called with a file on its way up, so everyone gets its picture. Sharing goes on without one if this fails. */
    suspend fun share(pdf: File, uid: String, id: String) = withContext(Dispatchers.IO) {
        try {
            val f = File(dir, "$id.jpg")
            if (make(pdf, f)) files.putPicture(f, uid, id)
        } catch (_: Problem) {
        }
    }

    /** A look at a file that has not been shared yet. */
    suspend fun peek(pdf: File): ImageBitmap? = withContext(Dispatchers.IO) {
        val f = File.createTempFile("peek", null, files.cache)
        try {
            if (make(pdf, f)) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
        } finally {
            f.delete()
        }
    }

    private fun make(pdf: File, to: File): Boolean = try {
        PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { doc ->
            doc.openPage(0).use { page ->
                val w = 600
                val whole = w * page.height / page.width.coerceAtLeast(1)
                val b = Bitmap.createBitmap(w, whole.coerceIn(200, 760), Bitmap.Config.ARGB_8888)
                b.eraseColor(Color.WHITE)
                val fit = android.graphics.Matrix().apply { setScale(w.toFloat() / page.width, w.toFloat() / page.width) }
                page.render(b, null, fit, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                to.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                b.recycle()
            }
        }
        true
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        // Locked with a password.
        false
    } catch (_: IllegalStateException) {
        false
    }
}
