package com.cerniera.officina

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What Giro keeps on the phone (19 Dec 2026): the round under way, the shapes a line has been seen in so
 * far, and what was not right. Nothing here reaches a repo by itself; Seen goes through the ordinary
 * ticks, and a fault leaves only in the report Mechack shares. [demo] is a separate drawer for the
 * emulator's demonstration round, so it can never touch a real one.
 */
class GiroStore(c: Context, val demo: Boolean = false) {
    private val p = c.getSharedPreferences(if (demo) "officina_giro_demo" else "officina_giro", Context.MODE_PRIVATE)

    fun clear() = p.edit().clear().apply()

    // ---- The round -------------------------------------------------------------------------------

    fun round(): Round? = runCatching {
        val o = JSONObject(p.getString("round", null) ?: return null)
        val a = o.optJSONArray("given") ?: JSONArray()
        Round(o.getLong("started"), (0 until a.length()).map { a.getJSONObject(it) }.map {
            Given(it.getString("id"), it.getString("app"), it.getString("text"), Answer.valueOf(it.getString("answer")), Shape.valueOf(it.getString("shape")))
        }, o.optString("current").ifBlank { null }, o.optString("opened").ifBlank { null }?.let { Shape.valueOf(it) }, o.optBoolean("ended"))
    }.getOrNull()

    fun keep(r: Round?) {
        if (r == null) { p.edit().remove("round").apply(); return }
        val a = JSONArray()
        r.given.forEach { a.put(JSONObject().put("id", it.id).put("app", it.app).put("text", it.text).put("answer", it.answer.name).put("shape", it.shape.name)) }
        p.edit().putString("round", JSONObject().put("started", r.started).put("given", a).put("current", r.current ?: "")
            .put("opened", r.opened?.name ?: "").put("ended", r.ended).toString()).apply()
    }

    // ---- The shapes a line has been seen in ---------------------------------------------------------

    fun seenIn(id: String): Set<Shape> = p.getStringSet("in:$id", null).orEmpty().mapNotNull { Shape.of(it) }.toSet()
    fun setSeenIn(id: String, s: Set<Shape>) =
        p.edit().apply { if (s.isEmpty()) remove("in:$id") else putStringSet("in:$id", s.map { it.key }.toSet()) }.apply()

    // ---- What was not right -------------------------------------------------------------------------

    fun faults(): List<Fault> = p.all.filterKeys { it.startsWith("fault:") }.values.mapNotNull { v ->
        runCatching {
            val o = JSONObject(v as String)
            Fault(o.getString("repo"), o.getString("app"), o.getString("text"), o.getString("words"), o.getLong("build"), o.getString("shape"), o.getLong("at"), o.optBoolean("shared"))
        }.getOrNull()
    }.sortedBy { it.at }

    fun fault(id: String): Fault? = faults().firstOrNull { Stop.id(it.repo, it.text) == id }

    fun keep(f: Fault) = p.edit().putString("fault:" + Stop.id(f.repo, f.text), JSONObject().put("repo", f.repo).put("app", f.app).put("text", f.text)
        .put("words", f.words).put("build", f.build).put("shape", f.shape).put("at", f.at).put("shared", f.shared).toString()).apply()

    fun forget(id: String) = p.edit().remove("fault:$id").apply()

    // ---- The demonstration's own ticks ---------------------------------------------------------------

    fun demoTicked(id: String) = p.getBoolean("tick:$id", false)
    fun demoTick(id: String, on: Boolean) = p.edit().putBoolean("tick:$id", on).apply()
}
