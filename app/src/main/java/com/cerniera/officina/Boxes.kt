package com.cerniera.officina

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import com.cerniera.kit.ScatolaNera
import com.cerniera.kit.ScatolaRules
import com.cerniera.officina.Scatola.Box
import com.cerniera.officina.Scatola.Mark
import com.cerniera.officina.Scatola.State
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Scatola nera: asks the apps on the phone for their black boxes, keeps what they last said, and what he put away. */
object Boxes {
    private fun file(c: Context, pkg: String) = File(File(c.noBackupFilesDir, "boxes").apply { mkdirs() }, pkg)

    /** As last read, so the rack stands right from its first drawing. */
    fun known(c: Context, pkg: String): Box? = runCatching {
        file(c, pkg).takeIf { it.exists() }?.readText()?.split(CUT)?.filter { it.isNotBlank() }?.mapNotNull { ScatolaRules.read(it) }?.let { Box(State.READ, it) }
    }.getOrNull()

    /** Asks one app. Null when it isn't on the phone. */
    private fun ask(c: Context, pkg: String): Box? {
        val app = runCatching { c.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return null
        val at = ScatolaNera.authority(pkg)
        if (c.packageManager.resolveContentProvider(at, 0) == null) return Box(State.NONE)
        // Stopped by hand, or never opened: asking would start it, which is his to do
        if (app.flags and ApplicationInfo.FLAG_STOPPED != 0) return known(c, pkg) ?: Box(State.READ)
        return runCatching {
            // Unstable: an app that falls over while it is asked must not take Officina with it
            c.contentResolver.acquireUnstableContentProviderClient(at)!!.use { p ->
                p.query(Uri.parse("content://$at/closings"), null, null, null, null)!!.use { cur ->
                    val said = ArrayList<String>(); while (cur.moveToNext()) said += cur.getString(0)
                    Box(State.READ, said.mapNotNull { ScatolaRules.read(it) }).also { runCatching { file(c, pkg).writeText(said.joinToString(CUT)) } }
                }
            }
        }.onFailure { android.util.Log.w("Officina", "scatola nera: $pkg didn't answer", it) }.getOrElse { Box(State.SILENT, known(c, pkg)?.closings.orEmpty()) }
    }

    /** Asks every app in [pkgs], a few at a time; one that is stuck is left behind after a while. Not for the UI thread. */
    fun readAll(c: Context, pkgs: List<String>): Map<String, Box> {
        val pool = Executors.newFixedThreadPool(3)
        try {
            val asked = pkgs.map { it to pool.submit<Box?> { ask(c, it) } }
            val until = System.currentTimeMillis() + 30_000
            return asked.mapNotNull { (pkg, f) ->
                runCatching { f.get((until - System.currentTimeMillis()).coerceAtLeast(1), TimeUnit.MILLISECONDS) }
                    .getOrElse { Box(State.SILENT, known(c, pkg)?.closings.orEmpty()) }?.let { pkg to it }
            }.toMap()
        } finally { pool.shutdownNow() }
    }

    private const val CUT = "\n\u001e\n"

    private fun marks(c: Context) = c.getSharedPreferences("officina_scatola", Context.MODE_PRIVATE)
    fun mark(c: Context, key: String) = Mark(marks(c).getLong("away:$key", 0L), marks(c).getLong("back:$key", 0L))
    fun putAway(c: Context, key: String, at: Long) = marks(c).edit().putLong("away:$key", at).remove("back:$key").apply()
    fun bringBack(c: Context, key: String, at: Long) = marks(c).edit().putLong("back:$key", at).apply()
    fun forget(c: Context, key: String) = marks(c).edit().remove("away:$key").remove("back:$key").apply()
}
