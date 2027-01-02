package com.stacq.ptu.data

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.io.IOException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Numbers worth telling an uploader of. */
private val steps = listOf(1, 5, 10, 25, 50, 100, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000)

/** Whether a number worth telling of was passed on the way from [before] to [now]. */
fun passed(before: Int, now: Int): Boolean = steps.any { it in before + 1..now }

/**
 * How many students read what somebody shared. Each student counts once for a paper, as the file server counts them;
 * a phone tells it only the first time, so this costs next to nothing.
 */
class Reach(private val uid: String, private val prefs: SharedPreferences) {
    private val scope = MainScope()
    private var sending = false

    /** Different students who read anything this student shared. */
    var students by mutableIntStateOf(prefs.getInt("readers", 0)); private set
    /** And for each paper, those that were read at all. */
    var papers by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    var told by mutableIntStateOf(prefs.getInt("readers_told", 0)); private set
    val fresh get() = passed(told, students)

    fun told() {
        told = students
        prefs.edit { putInt("readers_told", told) }
    }

    private fun set(key: String) = prefs.getStringSet(key, null).orEmpty()

    /** This student has read [p]. Kept until the server knows, also without internet. */
    fun read(p: Paper) {
        if (p.uid == uid || p.id.isEmpty()) return
        if (p.id !in set("read")) prefs.edit { putStringSet("reading", set("reading") + p.id) }
        send()
    }

    private fun send() {
        if (sending || set("reading").isEmpty()) return
        sending = true
        scope.launch {
            try {
                while (true) {
                    val some = set("reading").take(50).ifEmpty { break }
                    Web.opened(some)
                    prefs.edit { putStringSet("reading", set("reading") - some.toSet()).putStringSet("read", (set("read") + some).toList().takeLast(4000).toSet()) }
                }
            } catch (e: IOException) {
                android.util.Log.w("Stacq", "opened: ${e.message}")
            } finally {
                sending = false
            }
        }
    }

    /** Asks for the numbers. Quiet when there is no answer; the last ones stay. */
    suspend fun look() {
        send()
        try {
            val (n, each) = Web.readers()
            students = n
            papers = each
            prefs.edit { putInt("readers", n) }
        } catch (e: IOException) {
            android.util.Log.w("Stacq", "readers: ${e.message}")
        }
    }

    fun close() = scope.cancel()
}
