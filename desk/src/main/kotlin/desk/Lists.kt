package desk

import com.stacq.ptu.data.EVERYONE
import com.stacq.ptu.data.brief
import com.stacq.ptu.data.courses
import com.stacq.ptu.data.noteTypes
import com.stacq.ptu.data.paperTypes
import com.stacq.ptu.data.semesters
import com.stacq.ptu.data.syllabus
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Writes what the admin site has to know of the app's own lists: `./gradlew :desk:lists`. */
object Lists {
    @JvmStatic
    fun main(args: Array<String>) {
        val all = JSONArray(courses.map { c ->
            JSONObject().put("name", c).put("short", brief(c)).put("sems", semesters(c)).put("list", JSONArray(syllabus(c).map { JSONArray(listOf(it.first, it.second, it.third)) }))
        })
        File(args[0]).writeText(JSONObject().put("everyone", EVERYONE).put("papers", JSONArray(paperTypes)).put("notes", JSONArray(noteTypes)).put("courses", all).toString() + "\n")
    }
}
