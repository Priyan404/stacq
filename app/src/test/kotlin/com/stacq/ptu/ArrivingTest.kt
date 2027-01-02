package com.stacq.ptu

import com.stacq.ptu.data.Answer
import com.stacq.ptu.data.Arriving
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ArrivingTest {
    private val dir = kotlin.io.path.createTempDirectory("arriving").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bytes = ByteArray(3_000_000) { (it * 31 + it / 977).toByte() }
    private val asked: MutableList<LongRange?> = Collections.synchronizedList(mutableListOf())

    /** A server that sends [speed] bytes a millisecond, and hangs up after [cut] bytes the first [drops] times. */
    private fun arriving(size: Long = bytes.size.toLong(), ranges: Boolean = true, speed: Int = 100_000, cut: Int = Int.MAX_VALUE, drops: Int = 0): Arriving {
        var left = drops
        return Arriving(size, File(dir, "a.part"), File(dir, "a.map"), File(dir, "a.pdf"), scope) { part ->
            asked += part
            val from = if (ranges && part != null) part.first.toInt() else 0
            val until = if (ranges && part != null) part.last.toInt() + 1 else bytes.size
            val breaks = left-- > 0
            var closed = false
            Answer(ranges && part != null, bytes.size.toLong(), object : InputStream() {
                var at = from
                override fun read() = error("one by one")
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (closed || breaks && at - from >= cut) throw IOException("gone")
                    if (at >= until) return -1
                    val n = minOf(len, until - at, 16_384)
                    Thread.sleep((n / speed).toLong())
                    bytes.copyInto(b, off, at, at + n)
                    at += n
                    return n
                }
            }) { closed = true }
        }
    }

    private fun Arriving.get() = runBlocking { withTimeout(20_000) { whole.await() } }
    private fun Arriving.look(at: Int, n: Int) = ByteArray(n).also { assertEquals(n, read(at.toLong(), n, it)) }

    @Test fun `all of it arrives as it was`() {
        val a = arriving()
        a.start()
        assertArrayEquals(bytes, a.get().readBytes())
        assertEquals("the whole is asked for as a whole", 1, asked.count { it == null })
        assertFalse(File(dir, "a.map").exists())
        // Still readable by whoever had it open.
        assertArrayEquals(bytes.copyOfRange(70_000, 90_000), a.look(70_000, 20_000))
    }

    @Test fun `the end and the middle are there long before the rest`() {
        val a = arriving(speed = 300)
        a.start()
        assertArrayEquals(bytes.copyOfRange(2_990_000, 3_000_000), a.look(2_990_000, 10_000))
        assertArrayEquals(bytes.copyOfRange(1_800_000, 1_900_000), a.look(1_800_000, 100_000))
        assertFalse(a.whole.isCompleted)
        assertArrayEquals(bytes, a.get().readBytes())
    }

    @Test fun `a server that only sends whole files will do`() {
        val a = arriving(ranges = false)
        a.start()
        assertArrayEquals(bytes.copyOfRange(2_900_000, 3_000_000), a.look(2_900_000, 100_000))
        assertArrayEquals(bytes, a.get().readBytes())
    }

    @Test fun `a lost connection is picked up where it was`() {
        val a = arriving(cut = 700_000, drops = 3)
        a.start()
        assertArrayEquals(bytes, a.get().readBytes())
        assertTrue(asked.any { it != null && it.first in 500_000..2_500_000 })
    }

    @Test fun `it goes on from where it was left`() = runBlocking {
        val a = arriving()
        a.edges(1_000_000)
        a.stop()
        a.shut()
        asked.clear()
        val b = arriving()
        assertTrue(b.left < 2_000_000)
        assertArrayEquals(bytes.copyOfRange(0, 900_000), b.look(0, 900_000))
        assertTrue("nothing had to be asked", asked.isEmpty())
        b.start()
        assertArrayEquals(bytes, b.get().readBytes())
        assertTrue(asked.toString(), asked.all { it != null && it.first >= 1_000_000 })
    }

    @Test fun `a file of another size still comes`() {
        val a = arriving(size = 2_000_000)
        a.start()
        assertArrayEquals(bytes, a.get().readBytes())
    }

    @Test fun `nobody waits for ever`() {
        val a = arriving(cut = 0, drops = 99)
        a.start()
        try { a.look(0, 10); fail() } catch (_: IOException) {}
        val b = arriving(speed = 1)
        b.start()
        scope.let { Thread { Thread.sleep(300); b.stop() }.start() }
        try { b.look(1_000_000, 10); fail() } catch (_: IOException) {}
    }
}
