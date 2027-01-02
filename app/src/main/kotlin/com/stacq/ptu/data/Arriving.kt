package com.stacq.ptu.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.BitSet
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What the server sent back. [total] is the size of the whole file, or -1 if it did not say. */
class Answer(val part: Boolean, val total: Long, val body: InputStream, val end: () -> Unit)

/**
 * A file that can be read while it is still on its way. It comes from front to back, its end comes
 * at the same time, and anything asked for that is further off is fetched ahead of the rest.
 * What has arrived is remembered in [map], so a file left half way goes on from there.
 */
class Arriving(
    val size: Long, private val part: File, private val map: File, private val to: File, private val scope: CoroutineScope,
    /** Asks for the bytes from the first to the second, or for everything. */
    private val ask: suspend (LongRange?) -> Answer,
) {
    companion object {
        const val BLOCK = 64 * 1024
        /** Where a PDF says what is where. */
        private const val END = 2
        /** Fetched together when a place further on is wanted. */
        private const val JUMP = 8
    }

    private val blocks = ((size + BLOCK - 1) / BLOCK).toInt()
    private val have = BitSet(blocks)
    private val asked = BitSet(blocks)
    private val lock = Object()
    private val io: RandomAccessFile
    private val live: MutableSet<Answer> = Collections.synchronizedSet(mutableSetOf())
    /** The block the steady part has come to, or -1 when it is not running. */
    private var front = -1
    private var main: Job? = null
    val running get() = main != null
    private var written = 0
    private var over = false
    /** False once the server has shown that it only sends whole files. */
    @Volatile private var cuts = true
    /** True once nobody can read from it any more. */
    @Volatile private var dead = false

    val whole = CompletableDeferred<File>()
    val progress = MutableStateFlow(0f)
    /** True while the connection is gone and it is being tried again. */
    val stalled = MutableStateFlow(false)
    /** Keeps trying for as long as somebody is reading. */
    @Volatile var patient = false
    /** Asked for by somebody, not only fetched ahead. */
    @Volatile var wanted = false
    /** How many are waiting for it or reading it. Kept by [Files]. */
    var users = 0

    val left: Long get() = synchronized(lock) { (blocks - have.cardinality()).toLong() * BLOCK }

    init {
        val known = if (part.length() == size && map.exists()) try { BitSet.valueOf(map.readBytes()) } catch (_: IOException) { null } else null
        if (known != null && known.length() <= blocks) have.or(known) else map.delete()
        io = RandomAccessFile(part, "rw")
        io.setLength(size)
        progress.value = have.cardinality() / blocks.toFloat()
    }

    /** Fetches all that is missing. Calling it again does nothing. */
    fun start() = synchronized(lock) {
        if (main == null) main = scope.launch {
            try {
                if (!has(blocks - END, blocks) && blocks > END * 4) launch { edge((blocks - END) * BLOCK.toLong(), size) }
                steady()
                finish()
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** Only its beginning and its end, which is enough to open it at once later. */
    suspend fun edges(first: Long) {
        val n = ((first + BLOCK - 1) / BLOCK).toInt().coerceAtMost(blocks)
        if (!has(blocks - END, blocks)) pull((blocks - END).coerceAtLeast(0) * BLOCK.toLong(), size)
        if (cuts && !has(0, n)) pull(0, n * BLOCK.toLong().coerceAtMost(size))
        note()
    }

    private fun has(from: Int, until: Int) = synchronized(lock) { have.nextClearBit(from.coerceAtLeast(0)) >= until }

    private suspend fun edge(from: Long, until: Long) = try { pull(from, until) } catch (_: IOException) {} catch (_: Problem) {}

    private suspend fun steady() {
        var fails = 0
        while (true) {
            val gap = synchronized(lock) { have.nextClearBit(0).also { front = it } }
            if (gap >= blocks) return
            // From the very beginning it is asked for as a whole, which the server then keeps nearby.
            val until = if (gap == 0) blocks else synchronized(lock) { have.nextSetBit(gap) }.let { if (it < 0) blocks else it }
            val before = left
            try {
                pull(gap * BLOCK.toLong(), (until * BLOCK.toLong()).coerceAtMost(size), steady = true)
                fails = 0
                stalled.value = false
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (dead || e !is IOException && e !is Stumble) throw e
                if (left < before) fails = 0
                if (++fails > 3 && !patient) throw e
                stalled.value = fails > 1
                delay((fails * 700L).coerceAtMost(4000))
            }
        }
    }

    private suspend fun pull(from: Long, until: Long, steady: Boolean = false) {
        val all = from == 0L && until == size
        val a = ask(if (all) null else from until until)
        live += a
        try {
            currentCoroutineContext().ensureActive()
            if (a.total >= 0 && a.total != size) return if (steady) other(a) else Unit
            var at = from
            if (!all && !a.part) {
                cuts = false
                // The whole file came instead. Only the steady part has a use for that.
                if (!steady) return
                at = 0
            }
            val end = if (!all && !a.part) size else until
            val buf = ByteArray(32 * 1024)
            while (at < end) {
                currentCoroutineContext().ensureActive()
                val n = a.body.read(buf, 0, minOf(buf.size.toLong(), end - at).toInt())
                if (n < 0) throw IOException("It ended early")
                val b = ByteBuffer.wrap(buf, 0, n)
                var w = at
                while (b.hasRemaining()) w += io.channel.write(b, w)
                val was = (at / BLOCK).toInt()
                at += n
                val now = if (at == size) blocks else (at / BLOCK).toInt()
                if (now > was) arrived(was, now, steady)
            }
        } finally {
            live -= a
            a.end()
        }
    }

    private fun arrived(from: Int, until: Int, steady: Boolean) {
        val note = synchronized(lock) {
            have.set(from, until)
            if (steady) front = until
            progress.value = have.cardinality() / blocks.toFloat()
            lock.notifyAll()
            (!dead && have.cardinality() - written >= 16).also { if (it) written = have.cardinality() }
        }
        if (note) note()
    }

    /** Writes down what is here. Always after the bytes themselves. */
    private fun note() = synchronized(lock) {
        if (over) return@synchronized
        val next = File(map.path + "+")
        next.writeBytes(have.toByteArray())
        java.nio.file.Files.move(next.toPath(), map.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        Unit
    }

    /** It is not the size it was said to be, so it can only be read once it is all here. */
    private suspend fun other(a: Answer) {
        kill()
        map.delete()
        io.setLength(0)
        val buf = ByteArray(64 * 1024)
        var at = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = a.body.read(buf)
            if (n < 0) break
            io.channel.write(ByteBuffer.wrap(buf, 0, n), at)
            at += n
        }
        if (at != a.total) throw IOException("It ended early")
        synchronized(lock) { have.set(0, blocks) }
    }

    private fun finish() {
        if (!part.renameTo(to)) {
            part.copyTo(to, overwrite = true)
            part.delete()
        }
        synchronized(lock) { over = true }
        whole.complete(to)
        map.delete()
        progress.value = 1f
        stalled.value = false
    }

    private fun fail(e: Exception) {
        kill()
        whole.completeExceptionally(e)
    }

    private fun kill() = synchronized(lock) {
        dead = true
        lock.notifyAll()
    }

    /** Stops where it is. What came is kept for the next time. */
    fun stop() {
        if (whole.isCompleted) return
        kill()
        note()
        main?.cancel()
        synchronized(live) { live.toList() }.forEach { it.end() }
        whole.cancel()
    }

    /** Nobody reads it through this any more. */
    fun shut() = io.close()

    /** Gives back the bytes at a place, waiting for them if they are not here yet. Never call it where waiting is not allowed. */
    fun read(at: Long, want: Int, into: ByteArray): Int {
        if (at >= size || want <= 0) return 0
        val end = minOf(at + want, size)
        val last = ((end - 1) / BLOCK).toInt()
        val since = System.nanoTime()
        synchronized(lock) {
            while (true) {
                val miss = have.nextClearBit((at / BLOCK).toInt())
                if (miss > last) break
                // With nobody reading there is no reason to wait for a lost connection.
                if (dead || !running && System.nanoTime() - since > 15_000_000_000) throw IOException("It is not coming any more")
                val soon = front >= 0 && miss - front in 0..JUMP
                if (cuts && !soon && !asked.get(miss)) fetch(miss)
                lock.wait(400)
            }
        }
        val b = ByteBuffer.wrap(into, 0, (end - at).toInt())
        var from = at
        while (b.hasRemaining()) {
            val n = io.channel.read(b, from)
            if (n < 0) throw IOException("It is shorter than it was")
            from += n
        }
        return (end - at).toInt()
    }

    private fun fetch(from: Int) {
        val until = have.nextSetBit(from).let { if (it < 0) blocks else it }.coerceAtMost(from + JUMP)
        asked.set(from, until)
        scope.launch {
            try {
                pull(from * BLOCK.toLong(), (until * BLOCK.toLong()).coerceAtMost(size))
            } catch (_: IOException) {
                delay(700)
            } catch (_: Problem) {
                delay(3000)
            } finally {
                synchronized(lock) { asked.clear(from, until); lock.notifyAll() }
            }
        }
    }
}
