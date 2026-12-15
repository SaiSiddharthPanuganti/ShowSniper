package com.showsniper

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject

data class Watch(
    val id: String, val movie: String, val url: String,
    val theatres: List<String>, val formats: List<String>, val languages: List<String>,
    val seats: Int, val rowFrom: String, val rowTo: String, val enabled: Boolean = true
)

object Store {
    private fun sp(c: Context) = c.getSharedPreferences("watches", 0)
    private fun split(s: String) = s.split("|").filter { it.isNotBlank() }
    fun load(c: Context): List<Watch> {
        val a = JSONArray(sp(c).getString("l", "[]"))
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Watch(o.getString("id"), o.getString("movie"), o.getString("url"), split(o.getString("t")),
                split(o.getString("f")), split(o.getString("g")), o.getInt("n"),
                o.getString("r1"), o.getString("r2"), o.getBoolean("e"))
        }
    }
    fun save(c: Context, l: List<Watch>) {
        val a = JSONArray()
        l.forEach {
            a.put(JSONObject().put("id", it.id).put("movie", it.movie).put("url", it.url)
                .put("t", it.theatres.joinToString("|")).put("f", it.formats.joinToString("|"))
                .put("g", it.languages.joinToString("|")).put("n", it.seats)
                .put("r1", it.rowFrom).put("r2", it.rowTo).put("e", it.enabled))
        }
        sp(c).edit().putString("l", a.toString()).apply()
    }
}

object Bus {
    @Volatile var armed: Watch? = null
    @Volatile var dryRun = true          // starts safe: logs only, no taps
    @Volatile var kill = false
    @Volatile var running = false
    val log = mutableStateListOf<String>()
    fun log(m: String) { log.add(0, m); while (log.size > 80) log.removeAt(log.lastIndex) }
}
