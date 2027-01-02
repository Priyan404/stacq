package com.stacq.ptu.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import com.stacq.ptu.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** A version of Stacq, as the file server tells of it. */
class Release(val code: Int, val name: String, val size: Long, val sha: String, val notes: List<String>)

/** What [said] tells of a version newer than [have], or null. */
internal fun release(said: String, have: Int): Release? = try {
    val o = JSONObject(said)
    val notes = o.getJSONArray("notes")
    Release(o.getInt("code"), o.getString("name").take(12), o.getLong("size"), o.getString("sha256").lowercase(), (0 until notes.length()).map { notes.getString(it).take(90) }.take(4))
        .takeIf { it.code > have && it.size in 1..60_000_000 && it.sha.length == 64 }
} catch (_: JSONException) {
    null
}

/** Looks for a newer Stacq, fetches it, and hands it to the phone to install. Android itself refuses one that is not signed by the same key. */
class Updater(private val context: Context, private val prefs: SharedPreferences) {
    enum class Step { Found, Getting, Ready }

    private val scope = MainScope()
    private val dir = File(context.cacheDir, "update")

    var found by mutableStateOf(release(prefs.getString("release", "").orEmpty(), BuildConfig.VERSION_CODE)); private set
    var step by mutableStateOf(Step.Found); private set
    var progress by mutableFloatStateOf(0f); private set
    var problem by mutableStateOf<String?>(null); private set

    init {
        // The one it was made from is running now.
        if (found == null) scope.launch(Dispatchers.IO) { dir.deleteRecursively() }
        else if (file(found!!).exists()) step = Step.Ready
    }

    private fun file(r: Release) = File(dir, "Stacq-${r.code}.apk")

    /** Whether to speak of it unasked: once for each version, and again two days after "Later". */
    val due get() = found.let { it != null && (prefs.getInt("later", 0) != it.code || System.currentTimeMillis() - prefs.getLong("later_at", 0) !in 0..2 * 86_400_000L) }

    fun later() = prefs.edit { putInt("later", found?.code ?: 0).putLong("later_at", System.currentTimeMillis()) }

    private var looked = 0L

    /** Asks at most every few hours, or at once when the student does. Quiet about failing unless they [asked]. */
    suspend fun look(asked: Boolean = false) {
        if (Files.base.isEmpty() || step == Step.Getting || !asked && System.currentTimeMillis() - looked in 0..4 * 3_600_000L) return
        try {
            val said = withContext(Dispatchers.IO) {
                val c = (URL("${Files.base}/stacq.json").openConnection() as HttpURLConnection).apply { connectTimeout = 8_000; readTimeout = 8_000; useCaches = false }
                // None has been put there yet.
                if (c.responseCode == 404) return@withContext ""
                if (c.responseCode != 200) throw IOException("code ${c.responseCode}")
                c.inputStream.use { it.readBytes().decodeToString() }
            }
            looked = System.currentTimeMillis()
            val r = release(said, BuildConfig.VERSION_CODE)
            if (r?.sha == found?.sha) return
            prefs.edit { putString("release", if (r == null) "" else said) }
            found = r
            step = if (r != null && withContext(Dispatchers.IO) { file(r).exists() }) Step.Ready else Step.Found
        } catch (e: IOException) {
            if (asked) throw Problem(why(e))
        }
    }

    fun get() {
        val r = found ?: return
        if (step != Step.Found) return
        step = Step.Getting
        problem = null
        progress = 0f
        scope.launch {
            step = try {
                withContext(Dispatchers.IO) { fetch(r) }
                Step.Ready
            } catch (e: Problem) {
                problem = e.message
                Step.Found
            }
        }
    }

    private suspend fun fetch(r: Release) {
        dir.deleteRecursively()
        dir.mkdirs()
        val part = File(dir, "part")
        var tries = 0
        while (true) try {
            val c = (URL("${Files.base}/Stacq.apk").openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 20_000; useCaches = false }
            if (c.responseCode != 200) throw IOException("code ${c.responseCode}")
            val sum = MessageDigest.getInstance("SHA-256")
            var done = 0L
            c.inputStream.use { from ->
                part.outputStream().use { to ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val n = from.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > r.size) break
                        sum.update(buf, 0, n)
                        to.write(buf, 0, n)
                        progress = done.toFloat() / r.size
                    }
                }
            }
            if (done != r.size || sum.digest().joinToString("") { "%02x".format(it) } != r.sha) throw IOException("not the file that was announced")
            break
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            android.util.Log.w("Stacq", "update: ${e.javaClass.simpleName}: ${e.message}")
            if (++tries == 3) throw Problem(why(e))
            delay(tries * 1500L)
        }
        val inside = context.packageManager.getPackageArchiveInfo(part.path, 0)
        if (inside == null || inside.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(inside) != r.code.toLong()) throw Problem("The new version could not be opened. Try again later.")
        part.renameTo(file(r))
    }

    /** Opens the phone's own page for installing it. */
    fun install(from: Context) {
        val r = found ?: return
        if (!file(r).exists()) {
            // The phone made room for something else.
            step = Step.Found
            return get()
        }
        try {
            val at = FileProvider.getUriForFile(context, "${context.packageName}.files", file(r))
            from.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(at, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: android.content.ActivityNotFoundException) {
            problem = "This phone does not let apps install an update. Get the newest Stacq from a friend."
        }
    }
}
