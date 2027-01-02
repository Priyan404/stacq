package com.stacq.ptu.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import java.io.IOException

/** Opens a file that is still on its way. Waits only for the parts it needs. */
fun Arriving.pdf(context: Context): PdfRenderer {
    val thread = HandlerThread("arriving").apply { start() }
    val fd = try {
        context.getSystemService(StorageManager::class.java).openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
            override fun onGetSize() = size
            override fun onRead(offset: Long, size: Int, data: ByteArray) = try { read(offset, size, data) } catch (_: IOException) { throw ErrnoException("read", OsConstants.EIO) }
            override fun onRelease() { thread.quitSafely() }
        }, Handler(thread.looper))
    } catch (e: Exception) {
        thread.quitSafely()
        throw e
    }
    return try { PdfRenderer(fd) } catch (e: Exception) { fd.close(); throw e }
}

/** Draws the first page once, unseen, so that all it is made of is here. */
fun Arriving.taste(context: Context) = pdf(context).use { pdf ->
    if (pdf.pageCount > 0) pdf.openPage(0).use {
        val b = Bitmap.createBitmap(60, 85, Bitmap.Config.ARGB_8888)
        it.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        b.recycle()
    }
}
