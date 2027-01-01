package com.stacq.ptu.data

import org.json.JSONArray
import org.json.JSONObject

/** Questions as they are stored, on the server and on the phone. */
fun List<Question>.pack(): String =
    JSONArray(map { JSONObject().put("n", it.n).put("t", it.text).put("m", it.marks).put("a", it.part).put("p", it.page).put("y", (it.top * 1000).toInt()) }).toString()

fun unpack(s: String): List<Question> = JSONArray(s).let { a ->
    (0 until a.length()).map { a.getJSONObject(it) }.map { Question(it.getString("n"), it.getString("t"), it.getInt("m"), it.getString("a"), it.getInt("p"), it.getInt("y") / 1000f) }
}
