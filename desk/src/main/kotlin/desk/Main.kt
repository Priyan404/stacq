package desk

import com.stacq.ptu.data.*
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.Desktop
import java.io.File
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

private const val PORT = 8722

/** The bulk uploader: a page in the browser, served by this computer to itself only. */
fun main() {
    System.setProperty("java.awt.headless", "false")
    System.setProperty("sun.java2d.cmm", "sun.java2d.cmm.kcms.KcmsServiceProvider")
    java.util.logging.Logger.getLogger("org.apache.pdfbox").level = java.util.logging.Level.OFF
    java.util.logging.Logger.getLogger("org.apache.fontbox").level = java.util.logging.Level.OFF
    val address = "http://localhost:$PORT/"
    val server = try {
        HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 0)
    } catch (_: BindException) {
        println("Already running. Opening it.")
        show(address)
        return
    }
    val temp = File(System.getProperty("java.io.tmpdir"), "stacq-bulk").apply { deleteRecursively(); mkdirs() }
    val work = Work(temp)
    val sender = Sender(work)
    val came = java.util.Collections.synchronizedList(mutableListOf<Pair<File, String>>())

    fun state() = JSONObject().put("who", sender.student?.let { JSONObject().put("name", it.name).put("mail", it.mail) } ?: JSONObject.NULL)
        .put("busy", work.busy).put("done", work.done.get()).put("total", work.total).put("left", sender.left).put("hold", sender.hold)
        .put("skipped", JSONArray(work.skipped.map { JSONArray(listOf(it.first, it.second)) }))
        .put("items", JSONArray(work.items.map { i ->
            JSONObject().put("id", i.id).put("name", i.name).put("pages", i.leaves.size).put("note", i.note ?: JSONObject.NULL).put("subject", i.subject).put("code", i.code).put("course", i.course)
                .put("sem", i.sem).put("type", i.type).put("year", i.year).put("unit", i.unit).put("missing", JSONArray(i.missing())).put("guessed", JSONArray(i.guessed.toList())).put("state", i.state).put("problem", i.problem)
                .put("twin", if (i.state == "new") work.twin(i) else "").put("ready", i.pdf != null).put("asked", if (i.note == false) i.questions.size else 0)
        }))

    fun set(i: Item, o: JSONObject) {
        if (i.state != "new" && i.state != "failed") return
        for (k in o.keySet() - "ids") {
            i.mine += k
            i.guessed = i.guessed - k
            when (k) {
                "note" -> { val v = o.getBoolean(k); if (i.note != v) { i.note = v; i.type = ""; i.mine -= "type" } }
                "subject" -> i.subject = o.getString(k).take(60)
                "code" -> i.code = o.getString(k).uppercase().filter { it.isLetterOrDigit() }.take(12)
                "course" -> i.course = o.getString(k).takeIf { it == EVERYONE || it in courses }.orEmpty()
                "sem" -> i.sem = o.getInt(k).coerceIn(0, 8)
                "type" -> i.type = o.getString(k).takeIf { it.substringBefore(',') in paperTypes + noteTypes }?.take(30).orEmpty()
                "unit" -> i.unit = o.getString(k).trim().replace(Regex("\\s+"), " ").take(60)
                "year" -> i.year = o.getInt(k).takeIf { it in 1990..thisYear() } ?: 0
            }
        }
    }

    fun ids(o: JSONObject) = o.getJSONArray("ids").let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }

    server.executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    server.createContext("/") { x ->
        try {
            val q = x.requestURI.rawQuery.orEmpty().split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8) }
            val path = x.requestURI.path
            // Only this page, on this computer, may talk to it.
            if (x.requestHeaders.getFirst("Host") !in listOf("localhost:$PORT", "127.0.0.1:$PORT")) return@createContext x.reply(403, "No")
            if (x.requestMethod == "POST") {
                if (x.requestHeaders.getFirst("X-Stacq") != "1") return@createContext x.reply(403, "No")
                if (path == "/file") {
                    val name = q["path"].orEmpty().replace('\\', '/').split('/').filter { it.isNotBlank() && it != ".." && it != "." }.joinToString("/")
                    val f = File.createTempFile("came", null, work.inbox)
                    f.outputStream().use { x.requestBody.copyTo(it) }
                    came += f to name
                    return@createContext x.reply(200, "ok")
                }
                val o = x.requestBody.readBytes().decodeToString().let { if (it.isBlank()) JSONObject() else JSONObject(it) }
                val open = work.items
                when (path) {
                    "/login" -> { sender.student = Student(o.getString("refresh")); sender.look() }
                    "/logout" -> { sender.stop(); sender.student = null }
                    "/read" -> synchronized(came) { if (!work.busy) { work.clearSkipped(); work.read(came.toList()); came.clear() } }
                    "/set" -> ids(o).let { some -> open.filter { it.id in some }.forEach { set(it, o) } }
                    "/join" -> work.join(o.getInt("id"))
                    "/split" -> work.split(o.getInt("id"))
                    "/drop" -> work.drop(ids(o).let { some -> open.filter { it.id in some && it.state != "waiting" && it.state != "sending" }.map { it.id }.toSet() })
                    "/send" -> ids(o).let { some -> sender.add(open.filter { it.id in some && it.state in listOf("new", "failed") && it.missing().isEmpty() && it.pdf != null && it.pdf!!.length() <= LIMIT }) }
                    "/stop" -> sender.stop()
                    else -> return@createContext x.reply(404, "Not found")
                }
                return@createContext x.reply(200, state().toString(), "application/json")
            }
            when (path) {
                "/" -> x.reply(200, object {}.javaClass.getResource("/page.html")!!.readText(), "text/html; charset=utf-8")
                "/config" -> x.reply(200, JSONObject().put("key", Place.key).put("project", Place.project).put("local", Place.local).put("year", thisYear()).put("everyone", EVERYONE)
                    .put("courses", JSONArray(courses.map { JSONArray(listOf(it, brief(it), semesters(it))) })).put("papers", JSONArray(paperTypes)).put("notes", JSONArray(noteTypes))
                    .put("subjects", JSONArray(known(work.there, work.lists).map { it.name }.distinct())).toString(), "application/json")
                "/state" -> x.reply(200, state().toString(), "application/json")
                "/thumb" -> work.items.find { it.id == q["id"]?.toInt() }?.thumb?.let { x.reply(200, it.readBytes(), "image/jpeg") } ?: x.reply(404, "")
                "/pdf" -> work.items.find { it.id == q["id"]?.toInt() }?.pdf?.let { x.reply(200, it.readBytes(), "application/pdf") } ?: x.reply(404, "")
                else -> x.reply(404, "Not found")
            }
        } catch (e: Say) {
            x.reply(400, e.message!!)
        } catch (e: java.io.IOException) {
            try { x.reply(400, "No internet connection. Connect and try again.") } catch (_: java.io.IOException) {}
        } catch (e: Exception) {
            e.printStackTrace()
            try { x.reply(500, "Something went wrong (${e.javaClass.simpleName})") } catch (_: java.io.IOException) {}
        }
    }
    // A folder named on the command line is brought in by itself.
    System.getProperty("stacq.folder")?.let(::File)?.takeIf { it.isDirectory }?.let { root ->
        work.read(root.walkTopDown().filter { it.isFile }.map { it to it.relativeTo(root).path.replace('\\', '/') }.toList())
    }
    server.start()
    println("Stacq bulk upload is open in your browser: $address")
    println("Keep this window open until everything is shared. Close it when you are done.")
    if (System.getenv("STACQ_QUIET") == null) show(address)
    Thread.currentThread().join()
}

private fun show(address: String) = try { Desktop.getDesktop().browse(URI(address)) } catch (_: Exception) { println("Open $address in your browser.") }

private fun HttpExchange.reply(code: Int, body: String, type: String = "text/plain; charset=utf-8") = reply(code, body.toByteArray(), type)
private fun HttpExchange.reply(code: Int, body: ByteArray, type: String) {
    responseHeaders.set("Content-Type", type)
    responseHeaders.set("Cache-Control", "no-store")
    responseHeaders.set("X-Content-Type-Options", "nosniff")
    sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
    if (body.isNotEmpty()) responseBody.write(body)
    close()
}
