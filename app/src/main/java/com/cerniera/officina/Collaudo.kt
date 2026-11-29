package com.cerniera.officina

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

/** One walk Collaudo made of an app on the real Fold. */
data class Walked(val pkg: String, val version: Long, val at: Long, val walked: List<String>, val clean: List<String>, val faults: Int)

/**
 * Collaudo's walks, as it hands them over (29 Nov 2026). Only a broadcast that Android says came
 * from Collaudo is kept (Android 14+ shares the sender's identity when the sender asks): every app has
 * its own signing key, so a signature permission can't be used.
 */
class CollaudoResult : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (Build.VERSION.SDK_INT < 34 || sentFromPackage != Collaudo.PKG) return
        val pkg = i.getStringExtra("package") ?: return
        Collaudo.keep(c, Walked(pkg, i.getLongExtra("version", 0L), i.getLongExtra("at", System.currentTimeMillis()),
            i.getStringArrayExtra("walked")?.toList().orEmpty(), i.getStringArrayExtra("clean")?.toList().orEmpty(), i.getIntExtra("faults", 0)))
    }
}

object Collaudo {
    const val PKG = "com.cerniera.collaudo"
    val FOUR = listOf("cover-upright", "cover-turned", "main-upright", "main-turned")
    private val NAMES = mapOf("cover-upright" to "cover upright", "cover-turned" to "cover turned", "main-upright" to "main upright",
        "main-turned" to "main turned", "half-folded" to "half-folded")

    private fun prefs(c: Context) = c.getSharedPreferences("officina_collaudo", Context.MODE_PRIVATE)

    fun keep(c: Context, w: Walked) {
        val o = JSONObject().put("version", w.version).put("at", w.at).put("faults", w.faults)
            .put("walked", JSONArray(w.walked)).put("clean", JSONArray(w.clean))
        prefs(c).edit().putString("walk:${w.pkg}", o.toString()).apply()
    }

    fun last(c: Context, pkg: String?): Walked? {
        pkg ?: return null
        val o = runCatching { JSONObject(prefs(c).getString("walk:$pkg", null) ?: return null) }.getOrNull() ?: return null
        fun list(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        return Walked(pkg, o.optLong("version"), o.optLong("at"), list("walked"), list("clean"), o.optInt("faults"))
    }

    /** Plain words for the bench: "4 of 5 shapes clean; main turned has faults". */
    fun words(w: Walked): String {
        val dirty = w.walked.filter { it !in w.clean }.map { NAMES[it] ?: it }
        return "${w.clean.size} of ${w.walked.size} shapes clean" + if (dirty.isEmpty()) "" else "; to look at: " + dirty.joinToString(", ")
    }

    /**
     * The shapes a checklist line names, or null when it isn't about shapes. Only lines under a heading
     * containing "Shapes" are read, and only the label before the colon ("Cover turned and main screen:
     * …"). A line about split screen or pop-up windows is not a shape.
     */
    fun shapesNamed(section: String, text: String): Set<String>? {
        if (!section.contains("shape", ignoreCase = true)) return null
        val label = text.substringBefore(':').lowercase()
        if (listOf("split", "pop-up", "popup", "window").any { label.contains(it) }) return null
        if (Regex("every shape|all (four|five) shapes|four shapes").containsMatchIn(label)) return FOUR.toSet()
        val out = LinkedHashSet<String>()
        var screen: String? = null
        for (piece in label.split(Regex(",| and | & "))) {
            val p = piece.trim()
            if (Regex("half[- ]?fold").containsMatchIn(p)) { out += "half-folded"; continue }
            screen = when { "cover" in p -> "cover"; "main" in p || "unfolded" in p || "open" in p -> "main"; else -> screen }
            val s = screen ?: continue
            val upright = Regex("upright|portrait").containsMatchIn(p)
            val turned = Regex("turned|landscape|sideways|on its side").containsMatchIn(p)
            if (upright) out += "$s-upright"
            if (turned) out += "$s-turned"
            if (!upright && !turned) { out += "$s-upright"; out += "$s-turned" }
        }
        return out.ifEmpty { null }
    }

    /**
     * Ticks the Shapes lines the walk found clean in every shape they name, once per walk, and only
     * for the build that was walked. A line unticked by hand stays unticked until the next walk.
     */
    fun apply(c: Context, repo: String, installed: Long?, checks: List<Check>, w: Walked?) {
        if (w == null || installed == null || w.version != installed) return
        val p = prefs(c)
        checks.forEach { ch ->
            if (ch.doneInFile) return@forEach
            val named = shapesNamed(ch.section, ch.text) ?: return@forEach
            val key = "applied:$repo|${ch.text.hashCode()}"
            if (p.getLong(key, 0L) == w.at) return@forEach
            p.edit().putLong(key, w.at).apply()
            if (named.all { it in w.clean }) {
                Checks.tick(c, repo, ch, true)
                p.edit().putLong("by:$repo|${ch.text.hashCode()}", w.version).apply()
            }
        }
    }

    /** The build whose walk ticked this line, if Collaudo ticked it. */
    fun tickedBy(c: Context, repo: String, ch: Check): Long? = prefs(c).getLong("by:$repo|${ch.text.hashCode()}", 0L).takeIf { it > 0 }
}
