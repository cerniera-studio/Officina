package com.cerniera.officina

import android.app.AlarmManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tagliando (5 Dec 2026): the overnight service. While the Fold is charging and resting, Officina
 * installs each app's newest green build from main, for every app already on the phone. In the
 * morning one line on the rack says what was updated.
 *
 * - Only builds from main (releases, never pre-releases), and only those whose Build APK run on main
 *   passed (the build and the emulator test). A red build waits for the next green one, and the morning
 *   line names the app it was held back from (Avaria, 23 Dec 2026).
 * - Never an older build: only a build number higher than the phone's versionCode.
 * - Never an app that isn't on the phone: Tagliando updates, it doesn't add.
 * - Sveglia is skipped when an alarm is due within [ALARM_GUARD]: an update stops the app, and a
 *   ringing alarm must never be in the way. (Sveglia re-arms its alarms when it is updated.)
 * - Officina goes last, as an update stops Officina too.
 */
object Tagliando {
    private const val JOB = 4120
    /** No Sveglia update while an alarm is due within this. */
    const val ALARM_GUARD = 2 * 60 * 60_000L
    /** How long the morning line stays on the rack. */
    const val LINE_KEEP = 20 * 60 * 60_000L

    private fun prefs(c: Context) = c.getSharedPreferences("tagliando", Context.MODE_PRIVATE)

    fun on(c: Context) = prefs(c).getBoolean("on", true)
    fun set(c: Context, on: Boolean) { prefs(c).edit().putBoolean("on", on).apply(); schedule(c) }

    /** Booked with Android: charging, idle, on Wi-Fi; looked at every few hours while those hold. */
    fun schedule(c: Context) { runCatching { book(c) } }

    // Never allowed to close Officina: a booking Android refuses only means no overnight pass
    private fun book(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        if (!on(c)) { js.cancel(JOB); return }
        if (js.getPendingJob(JOB) != null) return
        js.schedule(JobInfo.Builder(JOB, ComponentName(c, TagliandoJob::class.java))
            .setRequiresCharging(true)
            .setRequiresDeviceIdle(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setPeriodic(4 * 60 * 60_000L)
            .setPersisted(true)
            .build())
    }

    // ---- What one pass did ---------------------------------------------------------------------

    /** One app's outcome: updated to [build], or left with [why]. */
    data class Item(val title: String, val build: Long?, val why: String?)
    data class Pass(val at: Long, val updated: List<Item>, val waiting: List<Item>)

    fun last(c: Context): Pass? = prefs(c).getString("last", null)?.let { s ->
        runCatching {
            val o = JSONObject(s)
            fun list(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }
                .map { Item(it.getString("title"), it.optLong("build").takeIf { b -> b > 0 }, it.optString("why").ifBlank { null }) } }.orEmpty()
            Pass(o.getLong("at"), list("updated"), list("waiting"))
        }.getOrNull()
    }

    private fun save(c: Context, p: Pass) {
        fun arr(l: List<Item>) = JSONArray().apply { l.forEach { put(JSONObject().put("title", it.title).put("build", it.build ?: 0).put("why", it.why ?: "")) } }
        prefs(c).edit().putString("last", JSONObject().put("at", p.at).put("updated", arr(p.updated)).put("waiting", arr(p.waiting)).toString()).commit()
    }

    /**
     * The morning line on the rack, or null. Shown for [LINE_KEEP] after a pass that updated something
     * or left an app needing a tap, or held one back because its main was rosso. [stillHeld] drops a held
     * app from the line once its main is green again.
     */
    fun line(p: Pass?, now: Long = System.currentTimeMillis(), stillHeld: (String) -> Boolean = { true }): String? {
        if (p == null || now - p.at > LINE_KEEP) return null
        val needs = p.waiting.filter { it.why == NEEDS_TAP }
        val held = p.waiting.filter { it.why == NOT_GREEN && stillHeld(it.title) }
        if (p.updated.isEmpty() && needs.isEmpty() && held.isEmpty()) return null
        return buildString {
            append("Tagliando, ").append(java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(p.at))).append(": ")
            append(if (p.updated.isEmpty()) "nothing updated" else "updated " + p.updated.joinToString(", ") { "${it.title} ${it.build}" })
            if (needs.isNotEmpty()) append(". ").append(needs.joinToString(", ") { it.title }).append(if (needs.size == 1) " needs a tap to update" else " need a tap to update")
            if (held.isNotEmpty()) append(". Held back, main rosso: ").append(held.joinToString(", ") { it.title })
        }
    }

    /** A demonstration line, for the emulator's pictures (`--es tagliando preview`). */
    fun preview(c: Context) = save(c, Pass(System.currentTimeMillis(), listOf(Item("Nodo", 112, null), Item("Cielo", 58, null)), listOf(Item("Sveglia", null, ALARM_SOON), Item("Esempio", 53, NOT_GREEN))))

    const val ALARM_SOON = "An alarm is due soon"
    const val NEEDS_TAP = "Android asked to confirm"
    const val NOT_GREEN = "main isn't green"

    // ---- Choosing the build -----------------------------------------------------------------------

    /**
     * The build to install, or null: the highest-numbered release from main whose run passed, and only
     * if it is newer than the phone's. Pure, so the rules are tested on the JVM.
     */
    fun pick(releases: List<Release>, green: Set<Long>, onPhone: Long?): Release? {
        if (onPhone == null) return null
        return releases.filter { !it.prerelease && it.branch == null && it.apk != null }
            .filter { it.number?.let { n -> n in green && n > onPhone } == true }
            .maxByOrNull { it.number!! }
    }

    // ---- One pass -------------------------------------------------------------------------------

    @Volatile var stopped = false

    /** Runs on a worker thread. Returns when every app has been seen to, or Android asked it to stop. */
    fun pass(c: Context) {
        stopped = false
        val updated = mutableListOf<Item>(); val waiting = mutableListOf<Item>()
        val repos = GitHub.repos(c).filter { !it.archived && it.name !in MainActivity.NOT_APPS && it.name.lowercase() !in MainActivity.RETIRED }
        // Officina last: updating it ends this pass
        val order = repos.sortedBy { it.name.equals("officina", true) }
        for (r in order) {
            if (stopped) break
            val name = r.name
            val title = MainActivity.title(name)
            runCatching {
                val id = GitHub.appId(c, name) ?: return@runCatching
                val have = runCatching { c.packageManager.getPackageInfo(id, 0).longVersionCode }.getOrNull() ?: return@runCatching
                val releases = GitHub.releases(c, name)
                val runs = GitHub.builds(c, name, 40)
                Avaria.heldBack(releases, runs, have)?.let { waiting += Item(title, it, NOT_GREEN) }
                val rel = pick(releases, runs.filter { it.green }.map { it.number }.toSet(), have) ?: return@runCatching
                if (name.equals("sveglia", true) && alarmSoon(c)) { waiting += Item(title, rel.number, ALARM_SOON); return@runCatching }
                val self = id == c.packageName
                if (self) save(c, Pass(System.currentTimeMillis(), updated + Item(title, rel.number, null), waiting))
                when (val why = Installer.installNow(c, title, rel.apk!!)) {
                    null -> updated += Item(title, rel.number, null)
                    else -> waiting += Item(title, rel.number, why)
                }
            }.onFailure { e -> waiting += Item(title, null, e.message ?: e.javaClass.simpleName) }
        }
        save(c, Pass(System.currentTimeMillis(), updated, waiting))
    }

    /** True when the next alarm on the phone (Sveglia's or any) is due within [ALARM_GUARD]. */
    private fun alarmSoon(c: Context): Boolean {
        val next = c.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime ?: return false
        return next - System.currentTimeMillis() < ALARM_GUARD
    }
}

/** Android runs this while the phone charges, rests and is on Wi-Fi. */
class TagliandoJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        if (!Tagliando.on(this)) return false
        Thread {
            runCatching { Tagliando.pass(applicationContext) }
            jobFinished(p, false)
        }.start()
        return true
    }

    override fun onStopJob(p: JobParameters): Boolean { Tagliando.stopped = true; return true }
}
