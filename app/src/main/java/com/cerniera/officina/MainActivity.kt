package com.cerniera.officina

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.cerniera.kit.Card
import com.cerniera.kit.Crash
import com.cerniera.kit.Fold
import com.cerniera.kit.Kit
import com.cerniera.kit.Row
import com.cerniera.kit.Screen
import com.cerniera.kit.Sheet
import com.cerniera.kit.Toggle
import com.cerniera.kit.Tier
import com.cerniera.kit.endValue
import com.cerniera.kit.eyebrow
import com.cerniera.kit.field
import com.cerniera.kit.pressable
import com.cerniera.kit.primary
import com.cerniera.kit.px
import com.cerniera.kit.rounded
import com.cerniera.kit.text
import com.cerniera.kit.withAlpha
import java.util.concurrent.Executors

class OfficinaApp : Application() {
    override fun onCreate() { super.onCreate(); Crash.install(this, "Officina") }
}

/** One app on the rack: its repo, its builds, main's last Build APK run, its checklist and its package name. */
data class Bench(val repo: String, val title: String, val appId: String?, val releases: List<Release>, val run: BuildRun?, val checks: ChecksFile?, val retired: Boolean,
                 val pulls: List<String> = emptyList(),
                 /** The Kit commit main pins (Telaio), null with no Kit; [kitKnown] false until it has been read. */
                 val kit: String? = null, val kitKnown: Boolean = false,
                 /** Avaria: how long main has been rosso and what is wrong, null while it isn't. */
                 val streak: Streak? = null, val fault: MainFault? = null) {
    /**
     * The newest build that is anyone's work. Telaio tries each Kit update on a branch of its own, which joins main
     * by itself or is held (and then says so): its trial builds are not news, nor anything to install (31 Dec 2026).
     */
    val newest get() = Rack.newest(releases) { it.branch } ?: releases.firstOrNull()
    val onMain get() = releases.firstOrNull { !it.prerelease }
}

/**
 * Officina (16 Nov 2026): the studio's workshop on the phone. Every Cerniera app's latest build and
 * the state of its last run, one tap to install, and the list of things still to see on the Fold,
 * ticked as they are seen and sent back to the repo.
 */
class MainActivity : Activity() {
    private val io = Executors.newFixedThreadPool(4)
    private var benches: List<Bench> = emptyList()
    private var basket: List<Idea> = emptyList()
    /** Ideas sent into development and not yet recorded as built, each with how far it has got (18 Dec 2026). */
    private var decided: List<Pair<Decided, Standing>> = emptyList()
    /** Whether BASKET.md has been read since Officina opened: without it, an empty list is no news at all. */
    private var bookRead = false
    @Volatile private var decidedNext: List<Pair<Decided, Standing>>? = null
    /** Commessa (26 Dec 2026): the open jobs of JOBS.md, each with how far it has got, and the ones closed. */
    private var jobs: List<Pair<Job, JobStanding>> = emptyList()
    private var jobsClosed: List<Job> = emptyList()
    private var jobsRead = false
    /** A list read before the last change was saved is already out of date, and is let go. */
    @Volatile private var jobsSavedAt = 0L
    @Volatile private var jobsNext: Pair<List<Pair<Job, JobStanding>>, List<Job>>? = null
    private var jobsDemo: List<JobAt>? = null
    /** The column each job stood in when the board was last drawn, so a card that moves is seen to. */
    private var stood: Map<Int, JobStage>? = null
    /** What was being written when the Add sheet was lowered, kept until it is saved. */
    private var draft = ""
    /** Puts the words being typed where the keyboard leaves room for them, again whenever the phone is turned. */
    private var seat: (() -> Unit)? = null
    /** The studio's site, by repo name in lower case: what the public sees of each app. */
    private var site: Map<String, SiteApp> = emptyMap()
    /** Telaio: Kit main's newest commit, and where each app's Kit stands against it, by repo. */
    private var kitMain: String? = null
    private var weaves: Map<String, Telaio.Weave> = emptyMap()
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private var error: String? = null
    private var loading = false
    /** Telaio's answer from the read in progress, handed to the UI thread with the rest. */
    @Volatile private var kitNext: Pair<String?, Map<String, Telaio.Weave>>? = null
    /** Telaio, automatic (12 Dec 2026): the workflow's last word, and whether it is paused (null: unknown). */
    private var auto: Telaio.Auto? = null
    private var autoPaused: Boolean? = null
    @Volatile private var autoNext: Pair<Telaio.Auto?, Boolean?>? = null
    private var loadedAt = 0L
    private var chosen: String? = null
    private var sheet: Sheet? = null
    private lateinit var content: FrameLayout
    private var overlay: View? = null
    /** Giro, when it is on the glass (19 Dec 2026); [giroDemo] is the emulator's demonstration of it. */
    private var giro: GiroView? = null
    private var giroOn = false
    private var giroDemo = false
    /** A demonstration app with a rosso main, for the emulator's pictures (`--es avaria preview`). */
    private var faulty: Bench? = null
    private var wanted: String? = null
    private fun openWanted() {
        val b = shown().firstOrNull { it.repo.equals(wanted, true) } ?: return
        wanted = null; choose(b)
    }
    /** Scatola nera (1 Jan 2027): each app's black box as last read, by package; the emulator's demonstration, by repo. */
    private var boxes: Map<String, Scatola.Box> = emptyMap()
    private var boxesDemo: Map<String, Scatola.Box>? = null
    @Volatile private var boxesNext: Map<String, Scatola.Box>? = null
    private var boxesAt = 0L
    private var boxesReading = false
    private val traced = HashSet<Long>()
    /** The faults already seen, so each lamp blooms once. */
    private val bloomed = HashSet<Long>()

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        if (Crash.show(this, "Officina")) return
        Kit.follow(this)
        content = FrameLayout(this)
        setContentView(content)
        makeRoomForKeys()
        giroOn = saved?.getBoolean("giro") == true
        Tagliando.schedule(this)
        hook(intent)
        drawnFor = shapeOf(resources.configuration)
        render()
    }

    /**
     * Sheets stand on the keyboard, never behind it (26 Dec 2026). Android's own ways of making room both failed on
     * the main screen: slid up, the window lost its place whenever it was laid out again; shrunk, it was given its
     * full height back for moments at a time, over and over, while a taskbar was coming and going. So the window is
     * left alone and the room is made here: taken the moment the keyboard is there, and given back only once it has
     * been gone long enough to be gone.
     */
    private fun makeRoomForKeys() {
        // Drawn to the glass's edges on every Android, as from 15 it always is: before that, a page that isn't is
        // never told of the keyboard. Every page and sheet here already keeps clear of the bars by itself.
        window.setDecorFitsSystemWindows(false)
        val page = findViewById<View>(android.R.id.content)
        val giveBack = Runnable { page.setPadding(0, 0, 0, 0); page.requestApplyInsets() }
        page.setOnApplyWindowInsetsListener { v, i ->
            val keys = if (i.isVisible(WindowInsets.Type.ime())) i.getInsets(WindowInsets.Type.ime()).bottom else 0
            if (keys > 0) { v.removeCallbacks(giveBack); if (v.paddingBottom != keys) v.setPadding(0, 0, 0, keys) }
            else if (v.paddingBottom > 0) { v.removeCallbacks(giveBack); v.postDelayed(giveBack, KEYS_GONE_MS) }
            // The keyboard already covers the bar at the foot: the page above it isn't to leave that room again
            if (v.paddingBottom == 0) i else WindowInsets.Builder(i).setInsets(WindowInsets.Type.ime(), android.graphics.Insets.NONE)
                .setInsets(WindowInsets.Type.navigationBars(), i.getInsets(WindowInsets.Type.navigationBars()).let { android.graphics.Insets.of(it.left, it.top, it.right, 0) }).build()
        }
    }

    /** False while Crash shows its report instead of the page: nothing below may touch the page then. */
    private val made get() = ::content.isInitialized

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putBoolean("giro", giroOn && !giroDemo) }

    /** Back closes what is open before it leaves Officina (19 Dec 2026): a sheet first, then Giro. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val s = sheet
        when {
            s != null -> { sheet = null; s.dismiss() }
            giroOn -> leaveGiro()
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (made) hook(i) }

    /**
     * adb hooks for Tagliando: `--es tagliando preview` writes a demonstration morning line (for the
     * emulator's pictures); `--es tagliando now` runs a pass straight away, without waiting for the
     * charger and the night. A pass only ever installs newer green builds from main.
     */
    private fun hook(i: Intent?) {
        // A demonstration idea, for the emulator (GitHub turns it away without a token): saved nowhere,
        // and gone at the next read that succeeds
        if (i?.getStringExtra("waiting") == "preview") content.post {
            val one = Decided("Esempio", "a demonstration idea, with a line long enough to wrap: on the charger, the app shows the hours put back and the time there'll be enough for your usual day",
                java.time.LocalDate.now().minusDays(1), "Riserva") to Standing(Progress.WAITING, "Nothing in Riserva names it yet")
            decided = listOf(one); render(); openDecided(one.first, one.second)
        }
        // Held icon, "Add a job": straight to the words. Once only, so a page made again doesn't ask again
        if (i?.getStringExtra("job") == "new") { i.removeExtra("job"); content.post { sheet?.dismiss(); addJob(null) } }
        // Commessa with a job in every standing, for the emulator: the page, its list, one job, or a new one
        i?.getStringExtra("commessa")?.let { how ->
            content.post {
                jobsDemo = if (how == "empty") emptyList() else CommessaDemo.jobs(); render()
                when (how) {
                    "list" -> jobsSheet(JobStage.NOTED)
                    "seen" -> openJob(jobsDemo!!.first { it.ready })
                    "noted" -> openJob(jobsDemo!!.first())
                    "add" -> addJob("Cielo")
                    "wrong" -> jobsDemo!!.first { it.ready }.let { notRight(it.job, it.build) }
                }
            }
        }
        // Telaio with an app in every standing, for the emulator; "sheet" opens its sheet as well
        i?.getStringExtra("telaio")?.let { how ->
            content.post { telaioDemo = TelaioDemo.places(); render(); if (how == "sheet") telaioSheet() }
        }
        // The whole rack, with apps on the phone: some with something to say, or none
        i?.getStringExtra("rack")?.let { how ->
            content.post { rackDemoQuiet = how == "quiet"; rackDemo = RackDemo.benches(rackDemoQuiet); telaioDemo = RackDemo.places(rackDemoQuiet); render() }
        }
        // Scatola nera: invented closings on the demonstration rack, one of their benches, or a real app's black box
        i?.getStringExtra("scatola")?.let { how ->
            // The emulator's own way to a real freeze; on a phone it does nothing
            if (how == "hang") { if (android.os.Build.HARDWARE in setOf("ranchu", "goldfish")) content.postDelayed({ Thread.sleep(60_000) }, 4000); return@let }
            content.post {
                rackDemoQuiet = true; telaioDemo = RackDemo.places(true)
                if ('.' in how) {
                    val one = ScatolaDemo.real(this, how); rackDemo = listOf(one); boxesDemo = null
                    render(); readBoxes { choose(one) }
                } else {
                    rackDemo = RackDemo.benches(true); boxesDemo = ScatolaDemo.boxes().onEach { Boxes.forget(this, it.key) }
                    render(); ScatolaDemo.repo(how)?.let { r -> choose(rackDemo!!.first { it.repo == r }) }
                }
            }
        }
        // A demonstration fault: Collaudo's own of 22 Dec 2026, under another name
        i?.getStringExtra("avaria")?.let { how ->
            // Any other word is an app's name: its real bench, opened once it has been read
            if (how != "preview" && how != "never") { wanted = how; content.post { openWanted() } }
            else content.post { faulty = AvariaDemo.bench(how); render(); choose(faulty!!) }
        }
        // A demonstration round for the emulator, where no Cerniera app is installed: kept in a drawer of its own
        i?.getStringExtra("giro")?.let { how ->
            giroOn = true; giroDemo = true; giro?.stop(); giro = null
            if (how == "fresh") GiroStore(this, demo = true).clear()
            if (how == "nearly") GiroDemo.nearly(GiroStore(this, demo = true))
            content.post { render() }
        }
        when (i?.getStringExtra("tagliando")) {
            "preview" -> Tagliando.preview(this)
            "now" -> io.execute { runCatching { Tagliando.pass(applicationContext) }; runOnUiThread { if (!isDestroyed) render() } }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!made) return
        if (System.currentTimeMillis() - loadedAt > 120_000) load() else render()
        // An app may have closed since he was last here: coming back to Officina is when he would look
        if (System.currentTimeMillis() - boxesAt > BOXES_AGAIN_MS) readBoxes()
        ticker.removeCallbacks(watchLifts); ticker.postDelayed(watchLifts, LIFT_WATCH_MS)
        if (giroOn && giro == null) render()
    }

    override fun onPause() { super.onPause(); ticker.removeCallbacks(watchLifts); giro?.stop(); giro = null }

    /** While a bring-up's runs go, its lamp is watched every 90 s with the app open (a few requests each). */
    private val watchLifts: Runnable = object : Runnable {
        override fun run() {
            if (Telaio.lifts(this@MainActivity).any { it.outcome == null } && !loading) io.execute {
                val landed = runCatching { landLifts() }.getOrDefault(false)
                runOnUiThread { if (!isDestroyed) { if (landed) { loadedAt = 0; load() } else render() } }
            }
            ticker.postDelayed(this, LIFT_WATCH_MS)
        }
    }

    /** What the page is drawn from. A taskbar coming or going changes the configuration but none of this. */
    private fun shapeOf(c: Configuration) = listOf(c.screenWidthDp,
        // As wide() asks it: on the nearly square main screen a taskbar alone can tip "wider than tall"
        c.screenWidthDp > c.screenHeightDp || c.smallestScreenWidthDp >= 600,
        c.uiMode and Configuration.UI_MODE_NIGHT_MASK, c.fontScale, c.densityDpi, c.locales)
    private var drawnFor: List<Any>? = null

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (!made) return
        Kit.follow(this)
        if (sheet != null) seat?.invoke()
        val now = shapeOf(c)
        if (giroOn || now != drawnFor) render(turned = true)
        drawnFor = now
    }

    // ---- Reading the phone -------------------------------------------------------------------

    /** Asks every app on the rack for its black box (Scatola nera), away from the page, and draws it again if anything is new. */
    private fun readBoxes(then: () -> Unit = {}) {
        val ids = shown().mapNotNull { it.appId }.distinct()
        if (boxesReading || ids.isEmpty()) return
        boxesReading = true; boxesAt = System.currentTimeMillis()
        Thread({
            val got = runCatching { Boxes.readAll(applicationContext, ids) }.getOrDefault(emptyMap())
            runOnUiThread {
                boxesReading = false
                if (!isDestroyed) { val before = boxes; boxes = boxes + got; if (boxes != before) render(); then() }
            }
        }, "scatola nera, reading").start()
    }

    private fun boxKey(b: Bench) = b.appId ?: b.repo
    private fun box(b: Bench): Scatola.Box? = boxesDemo?.let { it[b.repo] } ?: b.appId?.let { boxes[it] }
    /** How [b] last closed when it shouldn't have, while that is still news or asked to be seen. */
    private fun closing(b: Bench) = if (installed(b) == null) null else Scatola.standing(box(b), Boxes.mark(this, boxKey(b)), System.currentTimeMillis())

    // ---- Reading the studio ------------------------------------------------------------------

    private fun load() {
        if (loading) return
        loading = true; render()
        val began = System.currentTimeMillis()
        io.execute {
            val result = runCatching {
                // Telaio's bring-ups first: one that went green is merged before the rack reads main's pins
                landLifts()
                val retired = RETIRED
                // The site is read alongside: GitHub Pages, so it costs nothing against the hourly limit
                val onSite = io.submit<Map<String, SiteApp>> { Site.read(this) }
                val known = benches.associateBy { it.repo }
                // One request lists every repo with its last push. Only apps pushed to since they were
                // last read, or whose run was still going, are asked about again; the rest come from
                // what was kept. A quiet refresh costs one request instead of thirty-odd.
                val repos = GitHub.repos(this)
                val rack = repos.filter { !it.archived && it.name !in NOT_APPS }.map { r ->
                    io.submit<Bench?> {
                        val name = r.name
                        val fresh = Read.needed(this, name, r.pushed)
                        val read = {
                            val releases = GitHub.releases(this, name)
                            if (releases.isEmpty()) null
                            else {
                                // The Kit pin: failing to read it keeps the last one known
                                val pin = runCatching { GitHub.kitPin(this, name) }
                                val before = known[name]
                                Bench(name, title(name, site), GitHub.appId(this, name), releases, before?.run,
                                    runCatching { GitHub.checks(this, name) }.getOrNull(), name.lowercase() in retired,
                                    runCatching { GitHub.pulls(this, name) }.getOrDefault(emptyList()),
                                    pin.getOrElse { known[name]?.kit }, pin.isSuccess || known[name]?.kitKnown == true, before?.streak, before?.fault)
                            }
                        }
                        // One app failing to read keeps what was last known of it, never sinks the rest
                        runCatching {
                            val b = if (fresh) read() else GitHub.kept(read)
                            if (fresh && !GitHub.limited) Read.done(this, name, r.pushed)
                            b
                        }.getOrElse { known[name] }?.let { lit(it, fresh) }
                    }
                }.mapNotNull { it.get() }.sortedByDescending { it.newest?.published ?: 0L }
                // The black boxes as last read, so the rack stands right at its first drawing
                boxesNext = rack.mapNotNull { it.appId }.associateWith { Boxes.known(this, it) }.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
                // Telaio: Kit main, then one comparison per pin in use (most apps share a pin)
                val main = runCatching { GitHub.kitMain(this) }.getOrNull() ?: kitMain
                val woven = HashMap<String, Telaio.Weave>()
                if (main != null) {
                    val byPin = HashMap<String, Telaio.Weave?>()
                    rack.filter { it.kitKnown }.forEach { b ->
                        val pin = b.kit
                        val w = if (pin == null) Telaio.Weave(null)
                            else byPin.getOrPut(pin) { runCatching { GitHub.weave(this, pin, main) }.getOrNull() }
                                // Couldn't compare now: the last answer for this app stands, if it was for this pin
                                ?: weaves[b.repo]?.takeIf { it.pin == pin }
                        if (w != null) woven[b.repo] = w
                    }
                }
                kitNext = main to woven
                // The automatic bring-ups: where they stand, and whether they are paused
                autoNext = (runCatching { GitHub.telaioAuto(this) }.getOrNull() ?: auto) to
                    (runCatching { GitHub.telaioPaused(this) }.getOrNull() ?: autoPaused)
                // The basket failing to read keeps the last one known, never sinks the rack
                val book = runCatching { GitHub.basketFile(this)?.text }.getOrNull()
                if (book != null) decidedNext = standings(book, repos.map { it.name }, rack)
                val list = runCatching { GitHub.bookFile(this, Commessa.FILE)?.text }.getOrNull()
                if (list != null) jobsNext = jobStandings(Commessa.open(list), repos.map { it.name }, rack) to Commessa.closed(list)
                Triple(rack, book?.let { Stages.basket(it) } ?: basket, runCatching { onSite.get() }.getOrDefault(site))
            }
            runOnUiThread {
                loading = false
                kitNext?.let { (m, w) -> kitMain = m; weaves = w }; kitNext = null
                boxesNext?.let { boxes = it + boxes }; boxesNext = null
                autoNext?.let { (a, p) -> auto = a; autoPaused = p }; autoNext = null
                decidedNext?.let { decided = it; bookRead = true }; decidedNext = null
                jobsNext?.let { (open, shut) -> if (began > jobsSavedAt) { jobs = open; jobsClosed = shut; jobsRead = true } }; jobsNext = null
                result.onSuccess { (b, k, w) -> site = w; benches = b.map { it.copy(title = title(it.repo, w)) }; basket = k; error = null
                    if (b.isNotEmpty()) getSharedPreferences("officina", MODE_PRIVATE).edit().putStringSet("job_apps", shown().filter { it !== faulty }.map { it.title }.toSet()).apply()
                    if (!GitHub.limited) loadedAt = System.currentTimeMillis() }
                    .onFailure { e -> error = if (e is GitHub.Limited || e.cause is GitHub.Limited) limitWords((e as? GitHub.Limited ?: e.cause as GitHub.Limited).resetAt) else (e.message ?: "Couldn't reach GitHub") }
                if (!isDestroyed) { render(); openWanted(); readBoxes() }
            }
        }
    }

    /**
     * The app's lamp (Avaria, 23 Dec 2026): main's Build APK runs and, when the newest is rosso, the fault.
     * A run can start or be run again without a push, so the lamp is always asked about with a token (an
     * unchanged answer costs nothing); without one, only after a push or while it isn't green.
     */
    private fun lit(b: Bench, fresh: Boolean): Bench = runCatching {
        val n = 12
        val ask = fresh || Token.get(this, GitHub.owner(b.repo)) != null
        var runs = if (ask) GitHub.builds(this, b.repo, n) else GitHub.kept { GitHub.builds(this, b.repo, n) }
        if (!ask && runs.firstOrNull()?.green != true) runs = GitHub.builds(this, b.repo, n)
        val run = runs.firstOrNull()
        if (run?.rosso != true) b.copy(run = run, streak = null, fault = null)
        else b.copy(run = run, streak = GitHub.streak(this, b.repo, runs, n),
            // Not readable just now: what was known of this same run stands
            fault = runCatching { GitHub.fault(this, b.repo, run) }.getOrElse { b.fault.takeIf { _ -> b.run?.id == run.id && b.run.attempt == run.attempt } })
    }.getOrElse { b }

    /** How far each idea sent into development has got, asking only about those not yet recorded as built. */
    private fun standings(book: String, repos: List<String>, rack: List<Bench>): List<Pair<Decided, Standing>> =
        Stages.decided(book).filter { it.built == null }.map { d ->
            val bench = rack.firstOrNull { Stages.same(it.repo, d.host ?: d.name) || Stages.same(it.title, d.host ?: d.name) }
            val repo = bench?.repo ?: repos.firstOrNull { Stages.same(it, d.host ?: d.name) }
            d to if (d.host == null) Stages.standingAlone(d, repo != null, bench?.onMain != null)
            else repo?.let { r -> runCatching { GitHub.work(this, r, d.day ?: java.time.LocalDate.now().minusDays(60)) }.getOrNull() }?.let { Stages.standing(d, it) }
                // Couldn't be read now: the last answer stands, or else it says so rather than vanishing
                ?: decided.firstOrNull { it.first.name == d.name }?.second
                ?: Standing(Progress.WAITING, "${d.host} couldn't be read just now")
        }

    /** Where each open job stands (Commessa): one look at each app that has any, from the day its oldest was noted. */
    private fun jobStandings(open: List<Job>, repos: List<String>, rack: List<Bench>): List<Pair<Job, JobStanding>> {
        val before = jobs.toMap()
        val work = open.groupBy { it.app }.mapValues { (app, list) ->
            val repo = rack.firstOrNull { Stages.same(it.repo, app) || Stages.same(it.title, app) }?.repo ?: repos.firstOrNull { Stages.same(it, app) }
            repo?.let { r -> runCatching { GitHub.work(this, r, list.mapNotNull { it.noted }.minOrNull() ?: java.time.LocalDate.now().minusDays(60)) }.getOrNull() }
        }
        return open.map { j ->
            // Couldn't be read now: the last answer stands, or else it says so
            j to (work[j.app]?.let { Commessa.standing(j, it) } ?: before[j] ?: JobStanding(JobStage.NOTED, "${j.app} couldn't be read just now"))
        }
    }

    private fun limitWords(at: Long) = "GitHub's hourly limit is reached until " +
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(at)) + ". A token raises it (Settings, below)."

    private fun installed(b: Bench): Long? = if (rackDemo != null && b.appId == null) RackDemo.installed(b.repo, rackDemoQuiet) else if (b === faulty) AvariaDemo.ON_PHONE else b.appId?.let { id -> runCatching { packageManager.getPackageInfo(id, 0).longVersionCode }.getOrNull() }

    // Retired apps are never shown or named in the app (29 Nov 2026)
    private fun shown() = rackDemo ?: (listOfNotNull(faulty) + benches.filter { !it.retired })

    /** A full rack for the emulator's pictures (`--es rack preview` or `quiet`). */
    private var rackDemo: List<Bench>? = null
    private var rackDemoQuiet = false

    // ---- Drawing -----------------------------------------------------------------------------

    private fun wide() = resources.configuration.let { it.screenWidthDp > it.screenHeightDp || it.smallestScreenWidthDp >= 600 }

    /** [turned]: the phone was folded or turned, so Giro composes itself again; otherwise a round on the glass is left be. */
    private fun render(turned: Boolean = false) {
        window.statusBarColor = Kit.GROUND; window.navigationBarColor = Kit.GROUND
        // The clock and the bars' icons in ink on the day's ivory, where they were white on it (19 Dec 2026)
        val ink = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (Kit.dark) 0 else ink, ink)
        if (giroOn && (giroDemo || benches.isNotEmpty())) {
            giro?.let { if (!turned || it.stands()) return }
            giro?.stop()
            content.removeAllViews()
            giro = GiroView(this, GiroDesk()).also { content.addView(it.root, FrameLayout.LayoutParams(-1, -1)); it.start() }
            return
        }
        content.removeAllViews()
        val screen = Screen(this, "Officina", "Cerniera studio")
        // The pill says what is really the matter: the hourly limit is not being offline
        val limited = GitHub.limited
        screen.status.set(when {
            loading -> "Reading"
            limited -> "Limit until " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(GitHub.limitedUntil))
            error != null -> "Offline"
            else -> "${shown().size} apps"
        }, if (limited || error != null) Kit.WARN else Kit.MUTED)
        // Tap the pill to read the studio again (1 Dec 2026): Refresh no longer needs a row of its own.
        // Its touch area reaches 48 dp tall, though the pill itself stays small.
        screen.status.apply {
            contentDescription = "Read the studio again"
            setOnClickListener { loadedAt = 0; load() }
            post {
                val r = android.graphics.Rect(); getHitRect(r)
                val grow = ((px(48) - r.height()) / 2).coerceAtLeast(0) + px(2)
                r.inset(-px(10), -grow)
                (parent as? View)?.touchDelegate = android.view.TouchDelegate(r, this)
            }
        }
        // How it works (30 Nov 2026): folded, under the name. It used to sit at the foot inside the
        // doctrine card; the doctrine itself now lives on the studio's site only.
        screen.add(howItWorks("The rack, main or branch, and the checks", NOTES), px(18))
        // Access first, as in every Cerniera app (29 Nov 2026): only while installs are not yet allowed
        if (!packageManager.canRequestPackageInstalls()) {
            screen.section("Access", Tier.ACCESS)
            screen.add(Card(this).apply {
                row(Row(this@MainActivity, "Allow installs", "Android asks once before Officina may install apps", endValue("Open  ›", Kit.CHAMPAGNE)) { askInstalls() })
            })
        }
        // In the order it is needed (Job 22, 30 Dec 2026): the rack first, as every app's build and state is what
        // matters most; then the work decided on, the Kit, and where each app and idea stands. Settings last.
        screen.section("The rack", Tier.APP)
        // Tagliando's morning line: what was updated overnight, for the day after (5 Dec 2026)
        Tagliando.line(Tagliando.last(this), stillHeld = { t -> benches.firstOrNull { title(it.repo) == t }?.run?.green != true })?.let { line ->
            val words = android.text.SpannableString(line)
            words.setSpan(android.text.style.ForegroundColorSpan(Kit.CHAMPAGNE), 0, line.indexOf(':').coerceAtLeast(0), android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            screen.add(text(words, 13.5f, Kit.MUTED).apply { setPadding(px(4), 0, px(4), px(10)) })
        }
        // The apps lead: their state and builds matter more than Giro, which follows them (31 Dec 2026)
        val rack = rack()
        screen.add(rack)
        val round = Card(this).apply { row(giroRow()) }
        screen.add(round, px(10))
        (error ?: if (GitHub.limited) "GitHub's hourly limit is spent, so this is the list as last read. It resets at " +
            java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(GitHub.limitedUntil)) + "; a token raises the limit (Settings, below)." else null)
            ?.let { screen.add(text(it, 13.5f, Kit.WARN).apply { setPadding(px(4), px(10), px(4), 0) }) }
        // A retired app the site still offers to the public. Retired apps are never named in the app
        // (29 Nov 2026), so this only counts them.
        site.keys.count { it in RETIRED }.takeIf { it > 0 }?.let { n ->
            screen.add(text((if (n == 1) "A retired app is" else "$n retired apps are") + " still on the site. Take " +
                (if (n == 1) "it" else "them") + " out of content/apps.js in the site's repo.", 13.5f, Kit.WARN)
                .apply { setPadding(px(4), px(10), px(4), 0) })
        }
        // Commessa (26 Dec 2026): the tweaks and features decided on, followed from noted to seen
        screen.section("Commessa", Tier.APP)
        val board = commessa()
        screen.add(board)
        // Telaio (11 Dec 2026): the Kit each app is built on
        screen.section("Telaio", Tier.APP)
        val frame = telaio()
        screen.add(frame)
        screen.section("Workshop", Tier.APP)
        val stages = workshop()
        screen.add(stages)
        settings(screen)

        val panes = Panes(this, screen)
        if (!wide()) {
            content.addView(screen.root)
            panes.record(screen.root, mapOf("giro" to round, "workshop" to stages, "first-stage" to stages.getChildAt(0), "commessa" to board, "telaio" to frame, "rack" to rack, "first-app" to rack.getChildAt(0)))
            return
        }
        // Wide: the rack, and beside it the chosen app's bench, each scrolling on its own
        val pick = shown().firstOrNull { it.repo == chosen } ?: racked().firstOrNull()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Kit.GROUND)
            setOnApplyWindowInsetsListener { v, i ->
                val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom); WindowInsets.CONSUMED
            }
        }
        row.addView(screen.root, LinearLayout.LayoutParams(0, -1, 1f))
        val bench = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(10), px(28), px(24), px(40)) }
        if (pick != null) bench(pick, bench) else bench.addView(text(if (loading) "Reading the studio…" else "Nothing to show yet.", 15f, Kit.MUTED))
        row.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(bench) }, LinearLayout.LayoutParams(0, -1, 1f))
        content.addView(row)
        panes.record(row, mapOf("giro" to round, "workshop" to stages, "first-stage" to stages.getChildAt(0), "commessa" to board, "telaio" to frame, "rack" to rack, "first-app" to rack.getChildAt(0), "bench" to bench) +
            listOf("avaria-line", "avaria-copy", "avaria-open", "scatola-why", "scatola-copy", "scatola-away").associateWith { bench.findViewWithTag<View>(it) })
    }

    private fun quiet(b: Bench) = Rack.quiet(b.newest?.number, b.newest?.prerelease == true, installed(b), b.run?.rosso == true, place(b).stand == Telaio.Stand.STUCK, closing(b) != null)

    /** The apps as the rack stands them. */
    private fun racked() = Rack.order(shown(), { it.run?.rosso == true }, { quiet(it) }, { closing(it) != null })

    /** The rack: every app with the lamp of main's build. What has something to say first, in full; the rest a line each. */
    private fun rack(): LinearLayout {
        val card = Card(this)
        val list = racked()
        if (list.isEmpty()) card.row(Row(this, if (loading) "Reading the studio…" else "No builds found", if (loading) null else "Tap the pill at the top to read again"))
        val (still, asks) = list.partition { quiet(it) }
        asks.forEach { card.row(rackRow(it, fullRow(it))) }
        if (still.isNotEmpty()) card.row(text(Rack.caption(still.size, list.size), 13f, Kit.MUTED).apply { setPadding(px(18), px(14), px(18), px(12)) })
        still.forEach { card.row(rackRow(it, lineRow(it))) }
        return card
    }

    /** The lamp before the row, and after it the champagne dot of a build not yet looked at; its place is kept, so the ends line up. */
    private fun rackRow(b: Bench, r: Row): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        // The lamp reads the app's Build APK on main and nothing else: green passed, amber running, rosso failed
        addView(View(this@MainActivity).apply { background = rounded(lamp(b.run), px(5).toFloat()); contentDescription = lampWords(b.run) },
            LinearLayout.LayoutParams(px(10), px(10)).apply { marginStart = px(16) })
        addView(r, LinearLayout.LayoutParams(0, -2, 1f))
        addView(View(this@MainActivity).apply {
            background = rounded(Kit.CHAMPAGNE, px(3).toFloat())
            if (Prefs.seen(this@MainActivity, b.repo) == b.newest!!.id) visibility = View.INVISIBLE else contentDescription = "Not looked at yet"
        }, LinearLayout.LayoutParams(px(6), px(6)).apply { marginEnd = px(10) })
    }

    /** One line: the app, its build and what is left to see. Where it came from is said once, above. */
    private fun lineRow(b: Bench): Row {
        val left = checksLeft(b) ?: 0
        return Row(this, b.title, null, endValue(Rack.line(b.newest!!.number!!, left), Kit.MUTED)) { choose(b) }.apply {
            minimumHeight = px(48)
            setPadding(px(18), px(10), px(8), px(10))
            contentDescription = "${b.title}, build ${b.newest!!.number} on main, installed" + if (left > 0) ", $left still to see on the Fold" else ""
        }
    }

    /** Everything about an app with something to say. */
    private fun fullRow(b: Bench): Row {
        val newest = b.newest!!
        val have = installed(b)
        val ready = newest.number?.let { n -> have == null || n > have } == true
        val end = endValue(when { have == null -> "Install  ›"; ready -> "Update  ›"; else -> "Installed" }, if (ready) Kit.CHAMPAGNE else Kit.MUTED)
        if (ready) end.setOnClickListener { install(b, newest) }
        // Where each build came from (29 Nov 2026): a branch build can look finished on the phone while
        // main never got it, so branch builds are flagged in amber
        val onPhone = b.releases.firstOrNull { it.number == have }
        val closed = closing(b)?.let { Scatola.line(it, System.currentTimeMillis()) }
        val sub = buildString {
            site[b.repo.lowercase()]?.let { append(it.roleWord + " · ") }
            append("Build ${newest.number ?: newest.tag} · ${origin(newest)} · ${ago(newest.published)}")
            if (b.run?.rosso == true) append("\nMain's build failed: tap for why")
            closed?.let { append("\n").append(it) }
            if (newest.prerelease) b.onMain?.let { append("\nOn main: build ${it.number ?: it.tag}") }
            if (have != null && (ready || onPhone?.prerelease == true))
                append("\nOn the phone: build $have" + (onPhone?.takeIf { it.prerelease }?.let { ", ${origin(it)}" } ?: ""))
            checksLeft(b)?.let { if (it > 0) append("\n$it still to see on the Fold") }
            // Only what needs him: an app waiting its turn for the Kit is not news on the rack (25 Dec 2026)
            if (place(b).stand == Telaio.Stand.STUCK) append("\nKit update held: see Telaio")
        }
        return Row(this, b.title, sub, end) { choose(b) }.apply { subView.text = flagBranches(sub, closed); setPadding(px(18), px(14), px(8), px(14)) }
    }

    /** Where a build came from: "main", or the branch it is still on (29 Nov 2026). */
    private fun origin(rel: Release): String =
        if (!rel.prerelease) "main" else "branch ${rel.branch ?: "build"}, not on main"

    /** The same words, with every "branch …, not on main", and [also], in amber so it can't be missed. */
    private fun flagBranches(s: String, also: String? = null): CharSequence {
        val out = android.text.SpannableString(s)
        also?.let { w -> s.indexOf(w).takeIf { it >= 0 }?.let { out.setSpan(android.text.style.ForegroundColorSpan(Kit.WARN), it, it + w.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) } }
        Regex("[Bb]ranch [^,\\n]+, not on main").findAll(s).forEach { m ->
            out.setSpan(android.text.style.ForegroundColorSpan(Kit.WARN), m.range.first, m.range.last + 1, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return out
    }

    private fun lamp(r: BuildRun?): Int = when {
        r == null -> withAlpha(Kit.MUTED, 0.5f)
        !r.done -> Kit.WARN
        r.green -> Kit.GOOD
        r.rosso -> Kit.ROSSO
        else -> Kit.MUTED
    }

    private fun lampWords(r: BuildRun?): String = "Main's build: " + when {
        r == null -> "not read yet"
        !r.done -> "running"
        r.green -> "passed"
        r.rosso -> "failed"
        else -> r.conclusion ?: r.status
    }

    private fun checksLeft(b: Bench): Int? = b.checks?.let { f -> Checks.parse(f.text).count { !Checks.ticked(this, b.repo, it) } }

    /**
     * Every sheet is raised here, so Back always knows the one on top (19 Dec 2026). A sheet that opens
     * another closes a moment later, and must not then take the new one's place away.
     */
    private fun raise(title: String, action: Pair<String, (Sheet) -> Unit>? = null, build: (Sheet) -> Unit): Sheet {
        var mine: Sheet? = null
        return Sheet.show(this, title, onClose = { if (sheet === mine) sheet = null; render() }, action = action, build = build).also { mine = it; sheet = it }
    }

    private fun choose(b: Bench) {
        chosen = b.repo
        b.newest?.let { Prefs.setSeen(this, b.repo, it.id) }
        if (wide()) { render(); return }
        raise(b.title) { s -> bench(b, s.body) }
    }

    /** The bench drawn again where it stands, and the rack behind it. */
    private fun rebench(b: Bench) {
        if (!wide()) sheet?.let { s -> s.body.removeAllViews(); bench(b, s.body) }
        render()
    }

    /** One app's bench: its builds, what is still to see on the Fold, and the emulator's pictures. */
    private fun bench(b: Bench, into: LinearLayout) {
        val have = installed(b)
        // Avaria: a rosso main explains itself first. Green says nothing at all.
        val red = b.run?.takeIf { it.rosso }
        if (red != null) {
            val next = Tagliando.pick(b.releases, setOfNotNull(b.streak?.lastGreen), have)?.number
            into.addView(avariaBlock(b.title.takeIf { wide() }, red, b.streak, b.fault,
                Avaria.held(Tagliando.on(this), red, b.releases.any { !it.prerelease && it.number == red.number }, have, next),
                bloom = bloomed.add(red.id),
                copy = {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Avaria", Avaria.message(b.title, red, b.streak, b.fault)))
                    toastLine("Copied. Paste it into a new chat in the Cerniera-studio project")
                },
                open = { view(red.url) }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(6) })
        }
        // Scatola nera: how the app last closed when it shouldn't have, until it is put away
        val closed = closing(b)
        if (closed != null) {
            val all = box(b)!!.closings
            into.addView(scatolaBlock(b.title.takeIf { wide() }, all, have, fresh = traced.add(closed.at),
                copy = {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Scatola nera",
                        Scatola.message(b.title, GitHub.slug(b.repo), all, have, "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}", System.currentTimeMillis())))
                    toastLine("Copied. Paste it into a new chat in the Cerniera-studio project")
                },
                away = { Boxes.putAway(this, boxKey(b), closed.at); rebench(b) }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(if (red != null) 14 else 6) })
        }
        into.addView(eyebrow("Builds").apply { setPadding(px(4), px(if (red != null || closed != null) 24 else 6), 0, px(10)) })
        val builds = Card(this)
        listOfNotNull(b.newest, b.onMain.takeIf { it != b.newest }).forEach { rel ->
            val n = rel.number
            val canInstall = n != null && (have == null || n > have)
            val end = endValue(when { n != null && have == n -> "Installed"; canInstall -> "Install  ›"; else -> "Older" }, if (canInstall) Kit.CHAMPAGNE else Kit.MUTED)
            val sub = origin(rel).replaceFirstChar { it.uppercase() } + ", " + ago(rel.published)
            builds.row(Row(this, "Build ${n ?: rel.tag}", sub, end) { if (canInstall) install(b, rel) }.apply { subView.text = flagBranches(sub) })
        }
        b.run?.takeIf { !it.rosso }?.let { run ->
            builds.row(Row(this, lampWords(run), "Build ${run.number}, ${ago(run.created)}", endValue("Open  ›", Kit.CHAMPAGNE)) { view(run.url) })
        }
        if (have != null) {
            val sub = "Build $have" + (b.releases.firstOrNull { it.number == have }?.takeIf { it.prerelease }?.let { ", ${origin(it)}" } ?: "")
            builds.row(Row(this, "On the phone", sub).apply { subView.text = flagBranches(sub) })
        }
        // The last walk Collaudo made of this app on the real Fold
        val walked = Collaudo.last(this, b.appId)
        if (walked != null) {
            val sub = "Build ${walked.version}, ${ago(walked.at)}: " + Collaudo.words(walked) + if (have != null && walked.version != have) "\nAn older build than the phone's" else ""
            val open = packageManager.getLaunchIntentForPackage(Collaudo.PKG)
            builds.row(Row(this, "Walked on the Fold", sub, if (open != null) endValue("Collaudo  ›", Kit.CHAMPAGNE) else null) {
                open?.let { runCatching { startActivity(it) } }
            })
        }
        // With nothing at the head of the bench, the black box is one line here, and an old closing can be brought back
        if (have != null && closed == null) box(b)?.let { k ->
            val (words, some) = Scatola.quietly(k, have, System.currentTimeMillis())
            builds.row(Row(this, "Scatola nera", words, if (some) endValue("Show  ›", Kit.CHAMPAGNE) else null) {
                if (some) { Boxes.bringBack(this, boxKey(b), k.closings.first().at); rebench(b) }
            })
        }
        into.addView(builds)
        jobsBench(b, into)
        kitBench(b, into)
        b.newest?.body?.takeIf { it.isNotBlank() }?.let { notes ->
            into.addView(Fold(this, "Release notes", b.newest!!.name).apply { body.addView(text(notes.trim(), 13.5f, Kit.MUTED)) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(12) })
        }

        // ---- Still to see on the Fold
        val file = b.checks
        into.addView(eyebrow("Still to see on the Fold"))
        if (file == null) {
            into.addView(text("No FOLD_CHECKS.md in this repo yet.", 13.5f, Kit.MUTED).apply { setPadding(px(4), 0, px(4), 0) })
        } else {
            val items = Checks.parse(file.text)
            // Collaudo ticks the Shapes lines its last walk of this build found clean
            Collaudo.apply(this, b.repo, have, items, walked)
            items.groupBy { it.section }.forEach { (section, list) ->
                if (section.isNotBlank()) into.addView(text(section, 14f, Kit.MUTED, 450).apply { setPadding(px(4), px(10), 0, px(6)) })
                val card = Card(this)
                list.forEach { ch ->
                    val toggle = Toggle(this, Checks.ticked(this, b.repo, ch)) { on -> Checks.tick(this, b.repo, ch, on) }
                    if (ch.doneInFile) toggle.isEnabled = false
                    val by = Collaudo.tickedBy(this, b.repo, ch)?.takeIf { Checks.ticked(this, b.repo, ch) }
                    val fault = GiroStore(this).fault(Stop.id(b.repo, ch.text))
                    card.row(Row(this, ch.text, when { ch.doneInFile -> "Ticked in the repo"; by != null -> "Ticked by Collaudo, build ${by.first}" + if (by.second > 0) ": clean, ${by.second} set aside" else ""
                        fault != null -> "Not right in build ${fault.build}, ${fault.shape.lowercase()}: ${fault.words}"; else -> null }, toggle).apply { if (ch.doneInFile) alpha = 0.55f })
                }
                into.addView(card)
            }
            val build = b.newest?.let { "build ${it.number ?: it.tag}" } ?: ""
            into.addView(primary("Share the report", filled = false) {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, Checks.report(this, b.title, build, b.repo, items)), "Share the report"))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(14) })
            if (Token.get(this, GitHub.owner(b.repo)) != null) into.addView(primary("Save ticks to GitHub") { saveTicks(b, file, build) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
        }

        // ---- The emulator's pictures from the newest build
        val shots = b.newest?.shots.orEmpty().take(8)
        if (shots.isNotEmpty()) {
            into.addView(eyebrow("From the emulator"))
            val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            shots.forEach { a ->
                val img = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = rounded(Kit.RAISED, px(12).toFloat())
                    contentDescription = a.name
                    setOnClickListener { view(a.url) }
                    pressable()
                }
                strip.addView(img, LinearLayout.LayoutParams(px(96), px(180)).apply { marginEnd = px(10) })
                io.execute {
                    val bmp = runCatching { thumb(a.url) }.getOrNull()
                    runOnUiThread { if (bmp != null) img.setImageBitmap(bmp) }
                }
            }
            into.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        }
        siteCard(b, into)
        into.addView(Row(this, "Open on GitHub", "github.com/${GitHub.slug(b.repo)}", endValue("›", Kit.CHAMPAGNE)) { view("https://github.com/${GitHub.slug(b.repo)}") },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(14) })
    }

    /** What the studio's site says of this app, and whether it is offering the build main has. */
    private fun siteCard(b: Bench, into: LinearLayout) {
        into.addView(eyebrow("On the site"))
        val card = Card(this)
        val s = site[b.repo.lowercase()]
        if (s == null) {
            card.row(Row(this, "Not on the site", if (site.isEmpty()) "The site couldn't be read yet" else "Add it to content/apps.js in the site's repo when it's ready for the public",
                endValue("›", Kit.CHAMPAGNE)) { view(Site.SOURCE) })
        } else {
            val main = b.onMain?.number
            val offered = when {
                s.build == null -> "No build offered yet"
                main != null && main > s.build -> "Offers build ${s.build}; main has $main. The site catches up within the hour"
                else -> "Offers build ${s.build}, the newest on main"
            }
            val sub = listOf(s.kind, s.line, offered).filter { it.isNotBlank() }.joinToString("\n")
            card.row(Row(this, s.roleWord, sub, endValue("Open  ›", Kit.CHAMPAGNE)) { view(s.page) })
        }
        into.addView(card)
    }

    private fun thumb(url: String): android.graphics.Bitmap? {
        val bytes = java.net.URL(url).openStream().use { it.readBytes() }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        var s = 1; while (o.outHeight / (s * 2) >= px(180)) s *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
    }

    private fun saveTicks(b: Bench, file: ChecksFile, build: String) {
        val items = Checks.parse(file.text)
        val n = Checks.pending(this, b.repo, items)
        if (n == 0) { toastLine("Nothing new to save"); return }
        io.execute {
            val r = runCatching { GitHub.putChecks(this, b.repo, Checks.withTicks(this, b.repo, file.text), file.sha, "Fold checks: $n ticked in Officina ($build)") }
            runOnUiThread {
                toastLine(r.fold({ "Saved $n to ${b.repo}" }, { "Not saved: ${it.message}" }))
                if (r.isSuccess) { sheet?.dismiss(); loadedAt = 0; load() }
            }
        }
    }

    private fun toastLine(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show()

    // ---- Installing, with everything else stepping back (Concentrato) ------------------------

    private fun install(b: Bench, rel: Release) {
        val asset = rel.apk ?: return
        if (!packageManager.canRequestPackageInstalls()) { askInstalls(); return }
        sheet?.dismiss()
        val wrap = content.getChildAt(0)
        wrap?.animate()?.alpha(0.06f)?.setDuration(Kit.GLIDE)?.start()
        val line = View(this).apply { background = rounded(Kit.CHAMPAGNE, px(2).toFloat()); pivotX = 0f; scaleX = 0f }
        val words = text("Fetching build ${rel.number ?: rel.tag}", 13.5f, Kit.MUTED)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(px(40), 0, px(40), 0)
            addView(text(b.title, 40f, Kit.INK, displayFace = true))
            addView(FrameLayout(this@MainActivity).apply {
                addView(View(this@MainActivity).apply { background = rounded(Kit.HAIRLINE, px(2).toFloat()) }, FrameLayout.LayoutParams(-1, px(3)))
                addView(line, FrameLayout.LayoutParams(-1, px(3)))
            }, LinearLayout.LayoutParams(px(240), px(3)).apply { topMargin = px(18); bottomMargin = px(12) })
            addView(words)
            isClickable = true
        }
        overlay = box
        content.addView(box, FrameLayout.LayoutParams(-1, -1))
        Installer.watcher = object : Installer.Watcher {
            override fun progress(f: Float) {
                line.animate().scaleX(f).setDuration(Kit.QUICK).start()
                if (f >= 0.9f) words.text = "Installing"
            }
            override fun done(error: String?) {
                line.animate().scaleX(1f).setDuration(Kit.QUICK).start()
                words.text = error ?: "Installed"
                words.setTextColor(if (error == null) Kit.GOOD else Kit.WARN)
                box.postDelayed({
                    content.removeView(box); overlay = null
                    wrap?.animate()?.alpha(1f)?.setDuration(Kit.SETTLE)?.start()
                    Installer.watcher = null
                    render()
                }, if (error == null) 1200 else 3600)
            }
        }
        Installer.install(this, b.title, asset)
    }

    private fun askInstalls() {
        raise("Allow installs", "Open" to { s ->
            s.dismiss(); startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
        }) { s ->
            s.body.addView(text("Android asks once before Officina may install apps. Switch on Allow from this source, then come back and tap Install again.", 14f, Kit.MUTED))
        }
    }

    // ---- The Workshop: where every app stands (1 Dec 2026) -------------------------------------

    private fun placed(b: Bench): Placed {
        val newest = b.newest!!
        return Stages.place(if (newest.prerelease) newest.branch ?: newest.tag else null, newest.number, b.onMain?.number, b.pulls, checksLeft(b))
    }

    /** One row per stage, the apps in it named beneath; a tap lists them with the reason for each. */
    private fun workshop(): LinearLayout {
        val card = Card(this)
        val byStage = shown().groupBy { placed(it).stage }
        Stage.values().forEach { st ->
            val names = when (st) {
                Stage.BASKET -> Stages.byAge(basket).map { it.name }
                Stage.WAITING -> waiting().map { it.first.name }
                Stage.BUILDING -> byStage[st].orEmpty().map { it.title } + underway(byStage[st].orEmpty()).map { it.first.name }
                else -> byStage[st].orEmpty().map { it.title }
            }
            val sub = when {
                // The basket by the app each idea would join (10 Dec 2026): "Indagine: Albo, Reperto"
                names.isNotEmpty() && st == Stage.BASKET -> Stages.grouped(basket, basketSort()).joinToString("\n") { (g, l) -> g + ": " + l.joinToString(", ") { it.name } } +
                    (basketSummary()?.let { "\n$it" } ?: "")
                // As the basket reads: "Riserva: Rifornimento"
                names.isNotEmpty() && st == Stage.WAITING -> waiting().groupBy { it.first.host ?: "New apps" }.toList()
                    .joinToString("\n") { (g, l) -> g + ": " + l.joinToString(", ") { it.first.name } }
                names.isNotEmpty() -> names.joinToString(", ")
                loading && benches.isEmpty() -> "Reading the studio…"
                st == Stage.WAITING -> if (bookRead) "Nothing waiting: every idea you sent on has been started" else "The holding basket couldn't be read yet"
                else -> "Nothing here"
            }
            // The basket counts against its cap (9 Dec 2026): "13 of 13"
            val count = if (st == Stage.BASKET) "${names.size} of ${Stages.CAP}" else "${names.size}"
            val row = if (names.isEmpty()) Row(this, st.title, sub)
                else Row(this, st.title, sub, endValue("$count  ›", if (st == Stage.BASKET && names.size >= Stages.CAP) Kit.WARN else Kit.CHAMPAGNE)) { stage(st, byStage[st].orEmpty()) }
            if (st == Stage.BASKET) row.subView.text = ageWords(sub)
            card.row(row)
        }
        return card
    }

    // ---- Giro: every open check, walked as one round (19 Dec 2026) ----------------------------------

    /** "Giro · 129 to see": the one row the round begins from, beneath the rack. */
    private fun giroRow(): Row {
        if (shown().isEmpty()) return Row(this, "Giro", if (loading) "Reading the studio…" else "Nothing read yet")
        val desk = GiroDesk(); val store = desk.store
        val stops = desk.stops(); val total = stops.size + desk.absent() + desk.reported()
        val round = store.round()
        val faults = store.faults().count { !it.shared }
        // Lists that couldn't be read are not lists with nothing left in them
        if (total == 0 && faults == 0) return Row(this, "Giro", if (shown().any { it.checks != null }) "Every check on the Fold has been seen" else "The lists of checks couldn't be read yet")
        val now = desk.moments()
        val flag = "$faults not right, not yet in a report"
        val sub = listOfNotNull(
            if (round != null && round.given.isNotEmpty() && !round.over) "Round under way: ${round.given.size} of ${Giro.LAP}" else "The Fold checks, ten to a round, in the order you hold the phone",
            stops.filter { it.sight.moment in now }.groupBy { it.sight.moment!! }.entries.joinToString(", ") { "${it.value.size} ${it.key.words}" }.ifBlank { null }?.let { "Can be seen now: $it" },
            if (faults > 0) flag else null).joinToString("\n")
        return Row(this, "Giro", sub, endValue("$total to see  ›", Kit.CHAMPAGNE)) { enterGiro() }.apply {
            if (faults > 0) subView.text = android.text.SpannableString(sub).also { it.setSpan(android.text.style.ForegroundColorSpan(Kit.WARN), sub.length - flag.length, sub.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
    }

    private fun enterGiro() {
        val store = GiroStore(this)
        // A finished round, or one left for a day, gives way to a new one
        store.round()?.let { if (it.over || System.currentTimeMillis() - it.started > 24 * 3600_000L) store.keep(null) }
        giroDemo = false; giroOn = true; render()
    }

    private fun leaveGiro() { giroOn = false; giroDemo = false; giro?.stop(); giro = null; render() }

    /** What Giro asks of Officina, answered from the rack and the ordinary ticks. */
    private inner class GiroDesk : GiroHost {
        override val store = GiroStore(this@MainActivity, giroDemo)
        private val c get() = this@MainActivity

        private fun lines(wanted: (Bench) -> Boolean): List<Stop> = shown().filter(wanted).flatMapIndexed { n, b ->
            val items = b.checks?.let { Checks.parse(it.text) }.orEmpty()
            // Collaudo first: it clears the shapes it has walked clean, and Giro asks only for what is left
            Collaudo.apply(c, b.repo, installed(b), items, Collaudo.last(c, b.appId))
            items.filter { !Checks.ticked(c, b.repo, it) }.mapIndexed { i, ch -> Stop(b.repo, b.title, ch, Giro.sight(ch), n * 1000 + i, store.seenIn(Stop.id(b.repo, ch.text))) }
        }

        /** A line already reported stays out of the rounds until a newer build is on the phone to look at. */
        override fun stops(): List<Stop> = if (giroDemo) GiroDemo.stops(store) else lines { installed(it) != null }.filter { !reported(it) }
        override fun reported(): Int = if (giroDemo) GiroDemo.all(store).size - GiroDemo.stops(store).size else lines { installed(it) != null }.count { reported(it) }
        override fun absent(): Int = if (giroDemo) 0 else lines { installed(it) == null }.size
        private fun reported(s: Stop) = store.fault(s.id)?.let { it.build >= builds(s.repo).first } == true

        override fun builds(repo: String): Pair<Long, Long?> {
            if (giroDemo) return 41L to null
            val b = benches.firstOrNull { it.repo == repo } ?: return 0L to null
            val have = installed(b) ?: 0L
            return have to b.onMain?.number?.takeIf { it > have }
        }

        override fun moments(): Set<Moment> {
            val b = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = b?.let { it.getIntExtra("level", 0) * 100 / it.getIntExtra("scale", 100).coerceAtLeast(1) } ?: 0
            return Moment.at(java.time.LocalTime.now().hour, (b?.getIntExtra("plugged", 0) ?: 0) != 0, level)
        }

        override fun tick(stop: Stop, on: Boolean) {
            if (giroDemo) store.demoTick(stop.id, on) else Checks.tick(c, stop.repo, stop.check, on)
        }

        override fun open(stop: Stop) {
            if (giroDemo) return
            val b = benches.firstOrNull { it.repo == stop.repo } ?: return
            // Officina's own checks are in Officina: the round waits behind its row beneath the rack
            if (b.appId == packageName) { leaveGiro(); return }
            val i = b.appId?.let { packageManager.getLaunchIntentForPackage(it) }
            if (i == null) toastLine("${b.title} has no page to open") else runCatching { startActivity(i) }.onFailure { toastLine("${b.title} couldn't be opened") }
        }

        override fun unsaved(): Int? = if (giroDemo) null else saveable().ifEmpty { null }?.sumOf { it.second }

        override fun saveTicks() = saveAll(saveable().map { it.first })

        private fun saveable() = shown().mapNotNull { b ->
            val f = b.checks ?: return@mapNotNull null
            if (Token.get(c, GitHub.owner(b.repo)) == null) null else Checks.pending(c, b.repo, Checks.parse(f.text)).takeIf { it > 0 }?.let { b to it }
        }

        override fun copy(report: String) = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(android.content.ClipData.newPlainText("Giro", report))

        override fun share(report: String) = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), "Share the report"))
        override fun sheet(s: Sheet?) { c.sheet = s }
        override fun leave() = leaveGiro()
    }

    /** Saves the ticks of several apps, one after another, each into its own FOLD_CHECKS.md. */
    private fun saveAll(list: List<Bench>) {
        toastLine("Saving to GitHub")
        io.execute {
            val failed = list.mapNotNull { b ->
                val f = b.checks!!
                val n = Checks.pending(this, b.repo, Checks.parse(f.text))
                runCatching { GitHub.putChecks(this, b.repo, Checks.withTicks(this, b.repo, f.text), f.sha, "Fold checks: $n seen on a round (Giro, in Officina)") }.exceptionOrNull()?.let { "${b.title}: ${it.message}" }
            }
            runOnUiThread {
                toastLine(if (failed.isEmpty()) "Saved" else "Not saved. " + failed.joinToString("; "))
                if (!isDestroyed) { loadedAt = 0; load() }
            }
        }
    }

    /** Ideas sent into development that nothing has been done about yet. */
    private fun waiting() = decided.filter { it.second.progress == Progress.WAITING }

    /** Ideas being built whose app isn't itself among [building] yet (a branch with no build on it, say). */
    private fun underway(building: List<Bench>) = decided.filter { (d, s) ->
        s.progress == Progress.BUILDING && building.none { Stages.same(it.title, d.host ?: d.name) || Stages.same(it.repo, d.host ?: d.name) }
    }

    /** A decided idea's row: its lamp, its name, and why it stands where it does. */
    private fun decidedRow(s: Sheet, one: Pair<Decided, Standing>): View {
        val (d, at) = one
        return lampRow(progressLamp(at.progress), Row(this, d.name, at.why, endValue("›", Kit.CHAMPAGNE)) { s.dismiss(); openDecided(d, at) })
    }

    private fun progressLamp(p: Progress) = when (p) { Progress.WAITING -> Kit.WARN; Progress.BUILDING -> Kit.CHAMPAGNE; Progress.BUILT -> Kit.GOOD }

    /**
     * An idea sent into development (18 Dec 2026). Saying yes starts nothing by itself, so while it waits
     * this holds the message that does: copy it, paste it into Claude. It stays until work names it.
     */
    private fun openDecided(d: Decided, at: Standing) {
        val today = java.time.LocalDate.now()
        var builtArmed = false
        val waits = at.progress == Progress.WAITING
        val message = Stages.startMessage(d)
        val next = text("Copy the message, then paste it into a new chat in the Cerniera-studio project.", 14f, Kit.INK).apply { setPadding(px(4), 0, px(4), px(10)) }
        // Copy sits beside the title, so it is in reach on the cover, upright or turned, without scrolling
        val copy: Pair<String, (Sheet) -> Unit>? = if (!waits) null else "Copy" to { _ ->
            (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                .setPrimaryClip(android.content.ClipData.newPlainText("Start ${d.name}", message))
            next.text = "Copied. Now paste it into a new chat in the Cerniera-studio project."
            next.setTextColor(Kit.GOOD)
        }
        raise(d.name, copy) { s ->
            s.body.addView(lampRow(progressLamp(at.progress), text(when (at.progress) {
                Progress.WAITING -> "Waiting to start"; Progress.BUILDING -> "Being built"; Progress.BUILT -> "Built"
            }, 14f, Kit.INK, 500).apply { setPadding(px(10), 0, 0, 0) }), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(10) })
            s.body.addView(text(d.host?.let { "Joins $it" } ?: "An app of its own", 13.5f, Kit.CHAMPAGNE, 500).apply { setPadding(px(4), 0, px(4), px(6)) })
            // While it waits the message below says what it is; no need to say it twice
            if (!waits && d.line.isNotBlank()) s.body.addView(text(d.line.replaceFirstChar { it.uppercase() }, 15f, Kit.INK).apply { setPadding(px(4), 0, px(4), px(8)) })
            val since = d.day?.let { "Into development " + it.format(dayWords) + " (" + agoWord(java.time.temporal.ChronoUnit.DAYS.between(it, today).coerceAtLeast(0)) + ")\n" }.orEmpty()
            s.body.addView(text(since + at.why, 13.5f, Kit.MUTED).apply { setPadding(px(4), 0, px(4), px(16)) })
            if (waits) {
                s.body.addView(next)
                s.body.addView(text(message, 14.5f, Kit.INK).apply {
                    setPadding(px(18), px(16), px(18), px(16))
                    background = rounded(Kit.GROUND, px(20).toFloat(), Kit.HAIRLINE, px(1))
                    setTextIsSelectable(true)
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(6) })
                s.body.addView(text("${d.name} stays here until work on it begins, then moves to Building by itself.",
                    12.5f, Kit.MUTED).apply { setPadding(px(4), px(6), px(4), px(14)) })
            }
            if (Token.get(this) != null) {
                lateinit var done: TextView
                done = primary("It's already built", filled = false) {
                    if (!builtArmed) { builtArmed = true; done.text = "Tap again: ${d.name} is on main"; done.setTextColor(Kit.CHAMPAGNE); return@primary }
                    basketChange(s, "Basket: ${d.name} built (Officina)", "${d.name} recorded as built") { Stages.built(it, d.name, today) }
                }
                s.body.addView(done)
                s.body.addView(text("Only needed if the work went onto main under another name, so Officina couldn't recognise it.",
                    12.5f, Kit.MUTED).apply { setPadding(px(4), px(6), px(4), 0) })
            }
        }
    }

    private fun stage(st: Stage, list: List<Bench>) {
        raise(st.title) { s ->
            s.body.addView(text(st.line, 13.5f, Kit.MUTED).apply { setPadding(px(4), 0, px(4), px(12)) })
            val card = Card(this)
            if (st == Stage.BASKET) {
                basketHead(s.body)
                // The ideas, grouped by the app each would join; rebuilt when the order is switched
                val ideas = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val fill = { by: BasketSort -> ideas.removeAllViews(); basketList(s, ideas, by) }
                s.body.addView(com.cerniera.kit.Segmented(this, BasketSort.values().map { it.label }, basketSort().ordinal) { i ->
                    val by = BasketSort.values()[i]
                    getSharedPreferences("officina", MODE_PRIVATE).edit().putString("basket_sort", by.name).apply()
                    fill(by)
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(6) })
                s.body.addView(ideas)
                fill(basketSort())
                return@raise
            } else {
                list.forEach { b ->
                    val why = placed(b).why
                    card.row(Row(this, b.title, why, endValue("›", Kit.CHAMPAGNE)) { s.dismiss(); choose(b) }.apply { subView.text = flagBranches(why) })
                }
                (if (st == Stage.WAITING) waiting() else if (st == Stage.BUILDING) underway(list) else emptyList()).forEach { card.row(decidedRow(s, it)) }
            }
            s.body.addView(card)
        }
    }

    // ---- The holding basket's ages and cap (9 Dec 2026) --------------------------------------------

    /** The rack's lamps, lent to the basket: green looked at this week, amber a week on, rosso two. */
    private fun ageLamp(a: Age): Int = when (a) {
        Age.FRESH -> Kit.GOOD
        Age.DUE -> Kit.WARN
        Age.OVERDUE -> Kit.ROSSO
        Age.UNKNOWN -> withAlpha(Kit.MUTED, 0.5f)
    }

    /** A row with a lamp before it, as on the rack. */
    private fun lampRow(colour: Int, r: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(View(this@MainActivity).apply { background = rounded(colour, px(5).toFloat()) },
            LinearLayout.LayoutParams(px(10), px(10)).apply { marginStart = px(16) })
        addView(r, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private val dayWords = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.UK)

    /** How the basket sheet is ordered, as last chosen. */
    private fun basketSort(): BasketSort = runCatching {
        BasketSort.valueOf(getSharedPreferences("officina", MODE_PRIVATE).getString("basket_sort", null) ?: "")
    }.getOrDefault(BasketSort.LAST_LOOK)

    private fun daysWord(d: Long) = if (d == 1L) "1 day" else "$d days"
    private fun agoWord(d: Long) = when (d) { 0L -> "today"; 1L -> "yesterday"; else -> "$d days ago" }

    /**
     * The two figures under each idea (10 Dec 2026): how long it has been in the basket, and when it was
     * last looked at. The second is what the lamp counts, so it is set in the lamp's colour.
     */
    private fun figures(i: Idea, today: java.time.LocalDate): CharSequence {
        val inside = Stages.inBasket(i, today)?.let { if (it == 0L) "In the basket since today" else "In the basket ${daysWord(it)}" } ?: "No date it went in"
        val look = when {
            i.reviewed != null -> "last looked at " + agoWord(Stages.days(i, today) ?: 0)
            i.added != null -> "not looked at since it went in"
            else -> null
        } ?: return inside
        val out = android.text.SpannableString("$inside · $look")
        out.setSpan(android.text.style.ForegroundColorSpan(ageLamp(Stages.age(i, today))), inside.length + 3, out.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        return out
    }

    /** The idea's own sheet: the same two facts, with their dates. */
    private fun lookWords(i: Idea, today: java.time.LocalDate): String? = listOfNotNull(
        i.added?.let { "Went in " + it.format(dayWords) + " (" + agoWord(Stages.inBasket(i, today) ?: 0) + ")" },
        when {
            i.reviewed != null -> "Last looked at " + i.reviewed.format(dayWords) + " (" + agoWord(Stages.days(i, today) ?: 0) + ")"
            i.added != null -> "Not looked at since it went in"
            else -> null
        },
    ).joinToString("\n").ifBlank { null }

    /** One line per idea, grouped by the app it would join; a tap opens the idea's sheet. */
    private fun basketList(s: Sheet, into: LinearLayout, by: BasketSort) {
        val today = java.time.LocalDate.now()
        Stages.grouped(basket, by).forEach { (group, ideas) ->
            into.addView(text(group, 14f, Kit.MUTED, 500).apply { setPadding(px(4), px(14), px(4), px(8)) })
            val card = Card(this)
            ideas.forEach { one ->
                val row = Row(this, one.name, one.line.replaceFirstChar { it.uppercase() }.ifBlank { null }, endValue("›", Kit.CHAMPAGNE)) { s.dismiss(); openIdea(one) }
                row.subView.maxLines = 1
                row.subView.ellipsize = android.text.TextUtils.TruncateAt.END
                (row.subView.parent as LinearLayout).addView(text(figures(one, today), 12.5f, Kit.MUTED),
                    LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(4) })
                card.row(lampRow(ageLamp(Stages.age(one, today)), row))
            }
            into.addView(card)
        }
    }

    /** A legend entry: a lamp and its words. */
    private fun legend(colour: Int, words: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(View(this@MainActivity).apply { background = rounded(colour, px(4).toFloat()) }, LinearLayout.LayoutParams(px(8), px(8)).apply { marginEnd = px(6) })
        addView(text(words, 12.5f, Kit.MUTED))
    }

    /** "3 ready for a decision · 2 due a look", or null when every idea is fresh. */
    private fun basketSummary(): String? {
        val today = java.time.LocalDate.now()
        val ages = basket.groupingBy { Stages.age(it, today) }.eachCount()
        return listOfNotNull(ages[Age.OVERDUE]?.let { "$it ready for a decision" }, ages[Age.DUE]?.let { "$it due a look" })
            .joinToString(" · ").ifBlank { null }
    }

    /** The age words in the lamps' colours, so the line reads like the lamp beside it. */
    private fun ageWords(s: String): CharSequence {
        val out = android.text.SpannableString(s)
        listOf(Regex("\\d+ ready for a decision|(1[4-9]|[2-9]\\d|\\d{3,}) days without a look") to Kit.ROSSO,
            Regex("\\d+ due a look|([7-9]|1[0-3]) days without a look") to Kit.WARN).forEach { (re, colour) ->
            re.findAll(s).forEach { m -> out.setSpan(android.text.style.ForegroundColorSpan(colour), m.range.first, m.range.last + 1, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
        return out
    }

    /** The basket sheet's head: how full it is, the lamps' legend, and (beneath, in [stage]) the order. */
    private fun basketHead(into: LinearLayout) {
        val n = basket.size
        val full = n >= Stages.CAP
        into.addView(text(when {
            n > Stages.CAP -> "$n of ${Stages.CAP}: over the cap. Move ${n - Stages.CAP} out before another idea goes in."
            full -> "$n of ${Stages.CAP}: full. One idea leaves before another goes in."
            else -> "$n of ${Stages.CAP}: room for ${Stages.CAP - n} more."
        }, 14f, if (full) Kit.WARN else Kit.INK, 500).apply { setPadding(px(4), 0, px(4), px(10)) })
        // The legend (10 Dec 2026): what each lamp means, and what it counts
        into.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(4), 0, px(4), 0)
            listOf(Kit.GOOD to "Under 7 days", Kit.WARN to "7 to 13 days", Kit.ROSSO to "14 days or more").forEach { (c, w) ->
                addView(legend(c, w), LinearLayout.LayoutParams(-2, -2).apply { marginEnd = px(14) })
            }
        })
        into.addView(text("Each lamp counts the days since you last looked at the idea (kept it, or else put it in). Rosso means ready for a decision; keeping it counts as a look, and there's no rush to an outcome.",
            12.5f, Kit.MUTED).apply { setPadding(px(4), px(8), px(4), px(12)) })
    }

    /** One idea: what it is, its dates, and the three answers to it. */
    private fun openIdea(i: Idea) {
        val today = java.time.LocalDate.now()
        val canWrite = Token.get(this) != null
        var dropArmed = false
        raise(i.name) { s ->
            val age = Stages.age(i, today)
            s.body.addView(lampRow(ageLamp(age), text(age.words, 14f, Kit.INK, 500).apply { setPadding(px(10), 0, 0, 0) }),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(10) })
            s.body.addView(text(when (i.home) { null -> "Not yet placed in an app"; Idea.NEW_APP -> "Would be a new app"; else -> "Would join ${i.home}" },
                13.5f, Kit.CHAMPAGNE, 500).apply { setPadding(px(4), 0, px(4), px(6)) })
            if (i.line.isNotBlank()) s.body.addView(text(i.line.replaceFirstChar { it.uppercase() }, 15f, Kit.INK).apply { setPadding(px(4), 0, px(4), px(8)) })
            lookWords(i, today)?.let { s.body.addView(text(it, 13.5f, Kit.MUTED).apply { setPadding(px(4), 0, px(4), px(16)) }) }
            if (!canWrite) {
                s.body.addView(text("Add the GitHub token in Settings, with Contents: Read and write, to answer from here. Until then, edit BASKET.md in Officina's repo.",
                    13.5f, Kit.WARN).apply { setPadding(px(4), 0, px(4), 0) })
                return@raise
            }
            s.body.addView(primary("Keep for now") {
                basketChange(s, "Basket: ${i.name} kept for now (Officina)", "${i.name} kept; its lamp is green again") { Stages.kept(it, i.name, today) }
            })
            s.body.addView(text("Counts as a look: the lamp goes back to green.", 12.5f, Kit.MUTED).apply { setPadding(px(4), px(6), px(4), px(14)) })
            s.body.addView(primary("Into development", filled = false) { whereBuilt(s, i, today) })
            s.body.addView(text("Leaves the basket for Waiting to start. Next you say where it belongs, then you get the message that starts it in Claude.", 12.5f, Kit.MUTED).apply { setPadding(px(4), px(6), px(4), px(14)) })
            lateinit var drop: TextView
            drop = primary("Drop", filled = false) {
                if (!dropArmed) { dropArmed = true; drop.text = "Tap again to drop ${i.name}"; drop.setTextColor(Kit.ROSSO); return@primary }
                basketChange(s, "Basket: ${i.name} dropped (Officina)", "${i.name} dropped") { Stages.leave(it, i.name, today, dropped = true) }
            }
            s.body.addView(drop)
            s.body.addView(text("Leaves the basket for good. The Daily App Ideas won't offer it again once it's recorded as dropped.", 12.5f, Kit.MUTED).apply { setPadding(px(4), px(6), px(4), 0) })
        }
    }

    /**
     * Into development, second step (10 Dec 2026): where the idea is to be built. The answer goes in its
     * line under "Left the basket", and the Bottega sync moves or archives its card by it. Then its own
     * sheet opens with the message that starts the work (18 Dec 2026): saying yes builds nothing by itself.
     */
    private fun whereBuilt(s: Sheet, i: Idea, today: java.time.LocalDate) {
        s.body.removeAllViews()
        s.body.addView(text("Where does ${i.name} belong?", 15f, Kit.INK, 500).apply { setPadding(px(4), 0, px(4), px(4)) })
        s.body.addView(text("Nothing is built yet: next you get the message that starts it. Its Bottega card stays on the board until ${i.name} itself is on main.",
            13f, Kit.MUTED).apply { setPadding(px(4), 0, px(4), px(14)) })
        s.body.addView(primary("Its own app") {
            basketChange(s, "Basket: ${i.name} into development as its own app (Officina)", "${i.name} is waiting to start", { started(i, today, null) }) {
                Stages.leave(it, i.name, today, dropped = false)
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(10) })
        // The app it was meant to join comes first
        benches.filter { !it.retired }.sortedWith(compareBy<Bench> { !it.title.equals(i.home, ignoreCase = true) }.thenBy { it.title.lowercase() }).forEach { b ->
            s.body.addView(primary("In ${b.title}", filled = false) {
                basketChange(s, "Basket: ${i.name} into development in ${b.title} (Officina)", "${i.name} is waiting to start, in ${b.title}", { started(i, today, b.title) }) {
                    Stages.leave(it, i.name, today, dropped = false, host = b.title)
                }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(8) })
        }
    }

    /** Just sent into development: shown as waiting straight away, with its message open. */
    private fun started(i: Idea, today: java.time.LocalDate, host: String?) {
        val one = Decided(i.name, i.line, today, host) to Standing(Progress.WAITING, if (host == null) "It has no repo yet" else "Nothing in $host names it yet")
        basket = basket.filter { it.name != i.name }
        decided = listOf(one) + decided.filter { it.first.name != i.name }
        openDecided(one.first, one.second)
    }

    /** Saves one change to BASKET.md on main, then reads the studio again. [then] follows a change that was saved. */
    private fun basketChange(s: Sheet, message: String, done: String, then: () -> Unit = {}, edit: (String) -> String?) {
        toastLine("Saving to BASKET.md")
        io.execute {
            val r = runCatching { GitHub.editBook(this, "BASKET.md", message, edit) }
            runOnUiThread {
                toastLine(r.fold({ done }, { "Not saved: ${it.message}" }))
                if (r.isSuccess) {
                    s.dismiss(); then(); loadedAt = 0; load()
                }
            }
        }
    }

    // ---- Commessa: every tweak and feature, from noted to seen (26 Dec 2026) -------------------------

    private fun benchOf(app: String) = shown().firstOrNull { Stages.same(it.title, app) || Stages.same(it.repo, app) }

    /** The open jobs as they stand this moment, with the build that holds each and the one on the phone. */
    private fun jobsNow(): List<JobAt> = jobsDemo ?: jobs.map { (j, at) ->
        val b = benchOf(j.app)
        JobAt(j, at, if (at.landed > 0) b?.let { Commessa.buildWith(it.releases, at.landed) } else null, b?.let { installed(it) })
    }

    private fun canWriteJobs() = jobsDemo != null || Token.get(this) != null

    /** The answer in words, Add beside it, and the board of cards beneath. */
    private fun commessa(): LinearLayout {
        val all = jobsNow()
        val unread = jobsDemo == null && !jobsRead
        val (head, line) = if (unread) (if (loading) "Reading the list" else "The list couldn't be read") to
            (if (loading) "Officina is asking GitHub for the jobs." else "Tap the pill at the top to read the studio again.") else Commessa.headline(all)
        val card = Card(this)
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(18), px(18), px(14), px(14))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(head, 23f, Kit.INK, displayFace = true))
                addView(text(line, 14f, Kit.MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(5) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(text("Add", 15f, Kit.GROUND, 500).apply {
                gravity = Gravity.CENTER
                minHeight = px(48); minWidth = px(76)
                background = android.graphics.drawable.InsetDrawable(rounded(Kit.CHAMPAGNE, px(22).toFloat()), 0, px(3), 0, px(3))
                contentDescription = "Add a job"
                setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); addJob(null) }
                pressable()
            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(12) })
        })
        val now = all.associate { it.job.number to it.stage }
        val moved = stood?.let { was -> now.filter { (n, st) -> was[n] != st }.keys } ?: emptySet()
        if (!unread) stood = now
        card.addView(CommessaBoard(this, all, moved) { jobsSheet(it) }, LinearLayout.LayoutParams(-1, -2).apply { marginStart = px(12); marginEnd = px(12); bottomMargin = px(12) })
        return card
    }

    /** One job's row: what is wanted, then its number, its kind and why it stands where it does. */
    private fun jobRow(j: JobAt, withStage: Boolean, tap: () -> Unit): View {
        val since = j.job.noted?.let { agoWord(java.time.temporal.ChronoUnit.DAYS.between(it, java.time.LocalDate.now()).coerceAtLeast(0)) }
        val head = "Job ${j.job.number} · ${j.job.kind.title}"
        val sub = when {
            j.stage == JobStage.NOTED && j.job.backs.isNotEmpty() -> "$head · sent back"
            j.stage == JobStage.NOTED -> head + (since?.let { " · noted $it" } ?: "")
            withStage && j.stage == JobStage.HAND -> "$head · in hand\n${j.why}"
            else -> "$head\n${j.why}"
        }
        val row = Row(this, j.job.words.replaceFirstChar { it.uppercase() }, sub, endValue("›", Kit.CHAMPAGNE), tap)
        row.titleView.maxLines = 3
        row.titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        return lampRow(jobLamp(j), row)
    }

    private fun jobLamp(j: JobAt) = when {
        j.ready -> Kit.GOOD
        j.stage == JobStage.NOTED -> if (j.job.backs.isEmpty()) Kit.WARN else Kit.ROSSO
        else -> Kit.CHAMPAGNE
    }

    /** The whole list, a stage at a time, grouped by app. */
    private fun jobsSheet(first: JobStage) {
        raise("Commessa", "Add" to { s -> s.dismiss(); addJob(null) }) { s ->
            val all = jobsNow()
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            fun fill(st: JobStage) {
                list.removeAllViews()
                val some = all.filter { it.stage == st }
                list.addView(text(if (some.isEmpty()) when (st) {
                    JobStage.NOTED -> "Nothing noted. Add is at the top."
                    JobStage.HAND -> "Nothing being worked on. A job moves here once a branch or a pull request names it."
                    JobStage.FOLD -> "Nothing to look at. A job moves here once it is on its app's main."
                } else st.line, 13.5f, Kit.MUTED).apply { setPadding(px(4), px(8), px(4), 0) })
                some.groupBy { it.job.app }.toList().sortedBy { (app, l) -> (if (l.any { it.ready }) "0" else "1") + app.lowercase() }.forEach { (app, l) ->
                    list.addView(text(app, 14f, Kit.MUTED, 500).apply { setPadding(px(4), px(14), px(4), px(8)) })
                    list.addView(Card(this).apply { Commessa.inOrder(l).forEach { j -> row(jobRow(j, false) { s.dismiss(); openJob(j) }) } })
                    if (st == JobStage.NOTED && l.size > 1) list.addView(copyAll(app, l), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
                }
            }
            s.body.addView(com.cerniera.kit.Segmented(this, JobStage.values().map { st -> st.title + " " + all.count { it.stage == st } }, first.ordinal) { fill(JobStage.values()[it]) },
                LinearLayout.LayoutParams(-1, -2))
            s.body.addView(list)
            fill(first)
        }
    }

    /** Several small jobs in one app are one piece of work: one message, one branch, one build to install. */
    private fun copyAll(app: String, l: List<JobAt>): View {
        lateinit var v: TextView
        v = primary(if (l.size == 2) "Copy both $app jobs for Claude" else "Copy all ${l.size} $app jobs for Claude", filled = false) {
            copyJobs(l.map { it.job })
            v.text = "Copied. Paste it into a new chat"; v.setTextColor(Kit.GOOD)
        }
        return v
    }

    private fun copyJobs(l: List<Job>) = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
        .setPrimaryClip(android.content.ClipData.newPlainText(Commessa.numbers(l), Commessa.message(l.sortedBy { it.number })))

    /** One job: what is wanted, where it stands, and the answer it is waiting for. */
    private fun openJob(j: JobAt) {
        val job = j.job
        val today = java.time.LocalDate.now()
        val name = "Job ${job.number}"
        val next = text("Copy the message, then paste it into a new chat in the Cerniera-studio project.", 14f, Kit.INK).apply { setPadding(px(4), 0, px(4), px(10)) }
        val copy: Pair<String, (Sheet) -> Unit>? = if (j.stage != JobStage.NOTED) null else "Copy" to { _ ->
            copyJobs(listOf(job))
            next.text = "Copied. Now paste it into a new chat in the Cerniera-studio project."; next.setTextColor(Kit.GOOD)
        }
        raise(name, copy) { s ->
            fun say(words: CharSequence, size: Float, colour: Int, below: Int, weight: Int = 400) =
                s.body.addView(text(words, size, colour, weight).apply { setPadding(px(4), 0, px(4), px(below)) })
            s.body.addView(lampRow(jobLamp(j), text(if (j.ready) "Ready to look at" else j.stage.title, 14f, Kit.INK, 500).apply { setPadding(px(10), 0, 0, 0) }),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(10) })
            say("${job.app} · ${job.kind.title}", 13.5f, Kit.CHAMPAGNE, 6, 500)
            say(job.words.replaceFirstChar { it.uppercase() }, 16f, Kit.INK, 8)
            say(listOfNotNull(
                job.noted?.let { "Noted " + it.format(dayWords) + " (" + agoWord(java.time.temporal.ChronoUnit.DAYS.between(it, today).coerceAtLeast(0)) + ")" },
                job.backs.size.takeIf { it > 0 }?.let { if (it == 1) "Sent back once" else "Sent back $it times" }, j.why).joinToString("\n"), 13.5f, Kit.MUTED, 16)
            when (j.stage) {
                JobStage.NOTED -> {
                    s.body.addView(next)
                    s.body.addView(text(Commessa.message(listOf(job)), 14.5f, Kit.INK).apply {
                        setPadding(px(18), px(16), px(18), px(16))
                        background = rounded(Kit.GROUND, px(20).toFloat(), Kit.HAIRLINE, px(1))
                        setTextIsSelectable(true)
                    }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(16) })
                }
                JobStage.HAND -> say("It moves to On your Fold by itself once it is on ${job.app}'s main.", 13.5f, Kit.MUTED, 8)
                JobStage.FOLD -> {
                    val b = benchOf(job.app)
                    val rel = b?.releases?.firstOrNull { !it.prerelease }
                    val launch = b?.appId?.let { packageManager.getLaunchIntentForPackage(it) }
                    if (!j.ready && b != null && j.build != null && rel?.number != null && rel.number!! >= j.build)
                        s.body.addView(primary("Install ${job.app} ${rel.number}") { install(b, rel) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(12) })
                    else if (j.ready && b != null && launch != null && b.appId != packageName)
                        s.body.addView(primary("Open ${job.app}", filled = false) { runCatching { startActivity(launch) } }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(12) })
                }
            }
            if (!canWriteJobs()) { say("Add the GitHub token in Settings, with Contents: Read and write, to answer from here.", 13.5f, Kit.WARN, 0); return@raise }
            if (j.stage == JobStage.FOLD) {
                val build = j.build?.let { maxOf(it, j.phone?.takeIf { p -> p >= it } ?: it) }
                // Only what is on the phone can be judged
                if (j.ready) {
                    s.body.addView(primary("Seen, it's right") {
                        jobChange(s, "$name seen in ${job.app} (Officina)", "$name closed: seen") { Commessa.close(it, job.number, "seen $today" + (build?.let { b -> " in build $b" } ?: "")) }
                    }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(12) })
                    s.body.addView(primary("Not right", filled = false) { s.dismiss(); notRight(job, build) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(8) })
                    say("Not right asks for a few words and sends it back to Noted, with the message for its second round.", 12.5f, Kit.MUTED, 0)
                }
                return@raise
            }
            // Before it lands: change it, or let it go
            s.body.addView(primary("Change the words", filled = false) { s.dismiss(); addJob(job.app, job) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(12) })
            var armed = false
            lateinit var drop: TextView
            drop = primary("Drop", filled = false) {
                if (!armed) { armed = true; drop.text = "Tap again to drop $name"; drop.setTextColor(Kit.ROSSO); return@primary }
                jobChange(s, "$name dropped (Officina)", "$name dropped") { Commessa.close(it, job.number, "dropped $today") }
            }
            s.body.addView(drop, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(12) })
            s.body.addView(primary("It's already on main", filled = false) {
                jobChange(s, "$name is on ${job.app}'s main (Officina)", "$name is on your Fold's list") { t -> Commessa.change(t, job.number) { it.copy(landed = System.currentTimeMillis() / 1000 * 1000) } }
            })
            s.body.addView(text("Only needed if the work went onto main without the job's number, so Officina couldn't recognise it.", 12.5f, Kit.MUTED).apply { setPadding(px(4), px(6), px(4), 0) })
        }
    }

    /** A field for a few lines of words, with the keyboard up once the sheet has risen. */
    private fun wordsField(hint: String, value: String) = field(hint, value).apply {
        isSingleLine = false
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        typeface = Kit.sans(this@MainActivity, 450)
        maxLines = 4; minLines = 2; gravity = Gravity.TOP
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
        val raise = { requestFocus(); setSelection(text.length); getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(this, 0); Unit }
        postDelayed({
            // Opened cold from the icon, the page may not have the phone's attention yet, and a keyboard asked for
            // before then never comes: so it is asked for the moment it has
            if (hasWindowFocus()) raise()
            else viewTreeObserver.addOnWindowFocusChangeListener(object : android.view.ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(has: Boolean) {
                    if (has) { viewTreeObserver.removeOnWindowFocusChangeListener(this); post(raise) }
                }
            })
        }, Kit.GLIDE + 40)
    }

    /**
     * On the turned cover the keyboard leaves the height of one line, so there the words take the title's
     * place beside the sheet's button; anywhere taller they stand first in its body.
     */
    private fun seatWords(s: Sheet, f: android.widget.EditText) {
        val head = ((s.body.parent as? View)?.parent as? LinearLayout)?.getChildAt(1) as? LinearLayout
        val name = head?.getChildAt(0)
        var was: Boolean? = null
        fun put() {
            val short = resources.configuration.screenHeightDp < 480
            // Only when it is a different kind of room: the keyboard and the taskbar change the window's
            // height too, and moving the words then takes the keyboard away, which changes it again
            if (short == was) return
            was = short
            if (head == null || name == null) { if (f.parent == null) s.body.addView(f, 0); return }
            val typing = f.hasFocus()
            (f.parent as? android.view.ViewGroup)?.removeView(f)
            f.minLines = if (short) 1 else 2; f.maxLines = if (short) 1 else 4
            name.visibility = if (short) View.GONE else View.VISIBLE
            if (short) head.addView(f, 0, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = px(12) }) else s.body.addView(f, 0, LinearLayout.LayoutParams(-1, -2))
            if (typing) f.requestFocus()
        }
        put(); seat = { put() }
    }

    /** What is in the field, or null (saying so in the field) when it is empty. */
    private fun said(f: android.widget.EditText): String? = Commessa.tidy(f.text.toString()).ifBlank { f.hint = "A few words first"; f.setHintTextColor(Kit.WARN); f.requestFocus(); null }

    private fun lowerKeys(f: View) { getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0) }

    /** A new job, or [old] put in better words. */
    private fun addJob(app: String?, old: Job? = null) {
        val prefs = getSharedPreferences("officina", MODE_PRIVATE)
        // Opened from the icon, the rack may not be read yet: the apps as they were last read will do
        val names = shown().filter { it !== faulty }.map { it.title }.ifEmpty { jobsDemo?.map { it.job.app }?.distinct() ?: prefs.getStringSet("job_apps", null)?.toList().orEmpty() }.sortedBy { it.lowercase() }
        val lead = app ?: prefs.getString("job_app", null)
        // The app it was opened from, or the last one used, comes first and is chosen
        val apps = names.filter { lead != null && Stages.same(it, lead) } + names.filter { lead == null || !Stages.same(it, lead) }
        var where = apps.firstOrNull()
        var kind = old?.kind ?: JobKind.TWEAK
        val f = wordsField("What should change?", old?.words ?: draft)
        raise(old?.let { "Job ${it.number}" } ?: "A new job", "Save" to { s ->
            val words = said(f)
            val to = where
            if (!canWriteJobs()) toastLine("Add the GitHub token in Settings first")
            else if (words != null && to != null) {
                lowerKeys(f)
                val today = java.time.LocalDate.now()
                if (old != null) jobChange(s, "Job ${old.number} reworded (Officina)", "Job ${old.number} saved") { t -> Commessa.change(t, old.number) { it.copy(app = to, kind = kind, words = words) } }
                else {
                    prefs.edit().putString("job_app", to).apply()
                    jobChange(s, "a ${kind.title.lowercase()} noted for $to (Officina)", "Noted for $to", { draft = "" }) { Commessa.add(it, to, kind, words, today) }
                }
            }
        }) { s ->
            if (old == null) f.addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(e: android.text.Editable) { draft = e.toString() }
                override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
            })
            seatWords(s, f)
            s.body.addView(com.cerniera.kit.Chips(this, apps, 0) { where = apps[it] }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
            s.body.addView(com.cerniera.kit.Segmented(this, JobKind.values().map { it.title }, kind.ordinal) { kind = JobKind.values()[it] }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(6) })
            if (apps.isEmpty()) s.body.addView(text("The apps haven't been read yet. Close this, tap the pill at the top, and try again; your words are kept.", 13.5f, Kit.WARN).apply { setPadding(px(4), px(12), px(4), 0) })
            s.body.addView(text(if (canWriteJobs()) "The list is public on GitHub: leave out client names and anything private. An idea you're undecided on belongs in the holding basket."
                else "Add the GitHub token in Settings, with Contents: Read and write, to save a job from here.", 12.5f, if (canWriteJobs()) Kit.MUTED else Kit.WARN).apply { setPadding(px(4), px(12), px(4), 0) })
        }
    }

    /** Not right: what was wrong goes with it, back to Noted. */
    private fun notRight(job: Job, build: Long?) {
        val f = wordsField("What was wrong?", "")
        raise("Not right", "Send back" to { s ->
            said(f)?.let { wrong ->
                lowerKeys(f)
                jobChange(s, "Job ${job.number} sent back (Officina)", "Job ${job.number} sent back to Noted") { Commessa.sendBack(it, job.number, System.currentTimeMillis(), build, wrong) }
            }
        }) { s ->
            seatWords(s, f)
            s.body.addView(text("${job.app}: ${job.words}", 13.5f, Kit.MUTED).apply { setPadding(px(4), px(12), px(4), 0) })
        }
    }

    private var savingJob = false

    /**
     * Saves one change to JOBS.md on main. The page takes the saved list at once, so a new card stands on the
     * board as the sheet lowers; then the studio is read again for the rest. A refusal leaves the sheet, and
     * the words in it, as they were.
     */
    private fun jobChange(s: Sheet, message: String, done: String, then: () -> Unit = {}, edit: (String) -> String?) {
        if (jobsDemo != null) { toastLine("A demonstration: nothing is saved"); return }
        if (savingJob) return
        savingJob = true
        toastLine("Saving")
        io.execute {
            val r = runCatching { GitHub.editBook(this, Commessa.FILE, "Commessa: $message", edit) }
            runOnUiThread {
                savingJob = false
                toastLine(r.fold({ done }, { "Not saved: ${it.message}" }))
                r.onSuccess { text ->
                    jobsSavedAt = System.currentTimeMillis()
                    val was = jobs.toMap()
                    jobs = Commessa.open(text).map { j -> j to (was[j] ?: if (j.landed > j.since) JobStanding(JobStage.FOLD, "On ${j.app}'s main", j.landed) else Commessa.noted(j)) }
                    jobsClosed = Commessa.closed(text); jobsRead = true
                    then(); s.dismiss(); loadedAt = 0; load()
                }
            }
        }
    }

    /** The bench's jobs: this app's open ones, one more, and what has been seen. */
    private fun jobsBench(b: Bench, into: LinearLayout) {
        if (b === faulty || (!jobsRead && jobsDemo == null)) return
        into.addView(eyebrow("Jobs").apply { setPadding(px(4), px(18), 0, px(10)) })
        val mine = jobsNow().filter { Stages.same(it.job.app, b.title) || Stages.same(it.job.app, b.repo) }
        val card = Card(this)
        JobStage.values().reversed().forEach { st -> Commessa.inOrder(mine.filter { it.stage == st }).forEach { j -> card.row(jobRow(j, true) { sheet?.dismiss(); openJob(j) }) } }
        card.row(Row(this, "Add a job", if (mine.isEmpty()) "Nothing on ${b.title}'s list" else null, endValue("Add  ›", Kit.CHAMPAGNE)) { sheet?.dismiss(); addJob(b.title) })
        into.addView(card)
        val noted = mine.filter { it.stage == JobStage.NOTED }
        if (noted.size > 1) into.addView(copyAll(b.title, noted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
        val seen = jobsClosed.filter { it.seen && (Stages.same(it.app, b.title) || Stages.same(it.app, b.repo)) }
        if (seen.isNotEmpty()) into.addView(Fold(this, "Seen on the Fold", if (seen.size == 1) "1 job done" else "${seen.size} jobs done").apply {
            body.addView(text(seen.joinToString("\n") { "Job ${it.number}, ${it.closed}: ${it.words}" }, 13.5f, Kit.MUTED))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
    }

    // ---- Telaio: the Kit each app is built on (11 Dec 2026) -----------------------------------------

    /** Set by `--es telaio preview`: every kind of standing at once, for the emulator's pictures. */
    private var telaioDemo: List<Telaio.Place>? = null

    /** The phone's own bring-up of an app, unless what it says is out of date. */
    private fun lift(repo: String): Telaio.Lift? = Telaio.lift(this, repo)?.takeUnless { Telaio.outdated(it, weaves[repo], kitMain) }

    private fun place(b: Bench) = Telaio.place(b.repo, b.title, weaves[b.repo], lift(b.repo), auto, System.currentTimeMillis())

    private fun places(): List<Telaio.Place> = telaioDemo ?: shown().map { place(it) }

    private fun telaioHead(all: List<Telaio.Place>) =
        Telaio.headline(all, telaioDemo == null && autoPaused == true, if (telaioDemo == null) auto?.problem else null, System.currentTimeMillis())

    /**
     * Telaio at a glance (25 Dec 2026): the answer in words, then the instrument. A new Kit runs left to
     * right, from the Kit to Collaudo to the apps, and every app has a lamp of its own beneath.
     * While every app is up to date that is one line, and the lamps are a tap away in the sheet (30 Dec 2026).
     */
    private fun telaio(): LinearLayout {
        val all = places()
        val (head, line) = telaioHead(all)
        val card = Card(this)
        if (Telaio.settled(all, telaioDemo == null && autoPaused == true, if (telaioDemo == null) auto?.problem else null)) {
            val well = all.any { it.stand == Telaio.Stand.OK }
            card.row(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(LampView(this@MainActivity, if (well) Telaio.Stand.OK else Telaio.Stand.UNREAD), LinearLayout.LayoutParams(px(26), px(26)).apply { marginStart = px(10) })
                addView(Row(this@MainActivity, head, if (well) null else line, endValue("›", Kit.CHAMPAGNE)) { telaioSheet() }.apply {
                    setPadding(px(10), px(14), px(16), px(14))
                }, LinearLayout.LayoutParams(0, -2, 1f))
            })
            return card
        }
        card.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(18), px(18), px(16), px(14))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(head, 23f, Kit.INK, displayFace = true))
                addView(text(line, 14f, Kit.MUTED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(5) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(endValue("›", Kit.CHAMPAGNE), LinearLayout.LayoutParams(-2, -2).apply { marginStart = px(12) })
            isClickable = true
            setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); telaioSheet() }
            pressable()
        })
        val first = auto?.canary ?: "Collaudo"
        val c = resources.configuration
        val pane = if (wide()) c.screenWidthDp / 2 else c.screenWidthDp
        val columns = ((pane - 84) / (104 * c.fontScale)).toInt().coerceIn(2, 4)
        card.addView(TelaioPanel(this, all, first, columns) { p -> open(p) }, LinearLayout.LayoutParams(-1, -2).apply { marginStart = px(12); marginEnd = px(12); bottomMargin = px(12) })
        return card
    }

    private fun open(p: Telaio.Place) { shown().firstOrNull { it.repo.equals(p.repo, true) }?.let { choose(it) } }

    /** Every app under the heading its lamp belongs to, what needs him first, with Bring them all up and Pause. */
    private fun telaioSheet() {
        raise("Telaio") { s ->
            val all = places()
            val (head, line) = telaioHead(all)
            s.body.addView(text(head, 21f, Kit.INK, displayFace = true).apply { setPadding(px(4), 0, px(4), px(4)) })
            s.body.addView(text(line, 14f, Kit.MUTED).apply { setPadding(px(4), 0, px(4), px(14)) })
            val hasToken = Token.get(this) != null
            val ready = all.count { it.stand == Telaio.Stand.WAITING && it.due > 0L }
            if (ready > 0 && (telaioDemo != null || hasToken && autoPaused != true)) {
                s.body.addView(primary(if (ready == 1) "Bring it up now" else "Bring all $ready up now") { if (telaioDemo == null) telaioRelease() })
                s.body.addView(text("Skips the wait. They get the Kit Collaudo has already tried, and each still has to pass its own tests before it reaches main.",
                    13f, Kit.MUTED).apply { setPadding(px(4), px(8), px(4), 0) })
            }
            Telaio.Stand.values().forEach { stand ->
                val group = all.filter { it.stand == stand }.sortedWith(compareBy({ if (it.due > 0L) it.due else Long.MAX_VALUE }, { it.title.lowercase() }))
                if (group.isEmpty()) return@forEach
                s.body.addView(eyebrow(stand.heading).apply { setPadding(px(4), px(18), 0, px(10)) })
                val card = Card(this)
                group.forEach { p ->
                    val row = Row(this, p.title, p.words, endValue("›", Kit.CHAMPAGNE)) { s.dismiss(); open(p) }
                    if (stand == Telaio.Stand.STUCK) row.subView.setTextColor(Kit.WARN)
                    card.row(LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        if (stand != Telaio.Stand.OFF) addView(LampView(this@MainActivity, stand), LinearLayout.LayoutParams(px(26), px(26)).apply { marginStart = px(10) })
                        addView(row, LinearLayout.LayoutParams(0, -2, 1f))
                    })
                }
                s.body.addView(card)
            }
            s.body.addView(text("The Kit is the set of parts every app shares: the lettering, the cards, the switches, the weather. When it improves, " +
                "Collaudo is rebuilt on it and tested first, then every other app a day later. Nothing reaches an app's main until its own tests pass, " +
                "so an app in the queue works exactly as it did.", 13.5f, Kit.MUTED).apply { setPadding(px(4), px(18), px(4), px(12)) })
            if (hasToken && autoPaused != null) s.body.addView(Card(this).apply {
                row(Row(this@MainActivity, "Pause updates", if (autoPaused == true) "Paused: nothing starts or lands until you resume" else "Hold everything while the Kit is being worked on",
                    Toggle(this@MainActivity, autoPaused == true) { on -> telaioPause(on) }))
            })
            if (!hasToken) s.body.addView(text("Add the GitHub token in Settings, with Actions: Read and write, to bring apps up or pause from here.",
                13.5f, Kit.WARN).apply { setPadding(px(4), px(12), px(4), 0) })
        }
    }

    private fun telaioRelease() {
        toastLine("Asking GitHub to bring them up")
        io.execute {
            val r = runCatching { GitHub.telaioRelease(this) }
            runOnUiThread {
                toastLine(r.fold({ "Started. Their lamps turn amber within a few minutes." }, { "Not started: ${it.message}" }))
                sheet?.dismiss(); if (!isDestroyed) { loadedAt = 0; load() }
            }
        }
    }

    private fun telaioPause(pause: Boolean) {
        io.execute {
            val r = runCatching { GitHub.telaioPause(this, pause) }
            runOnUiThread {
                r.onSuccess { autoPaused = pause }
                toastLine(r.fold({ if (pause) "Automatic bring-ups paused" else "Automatic bring-ups resumed" }, { "Not changed: ${it.message}" }))
                sheet?.dismiss(); if (!isDestroyed) render()
            }
        }
    }

    /** The bench's Kit card: the pin, what it hasn't got, and the one tap to bring it up. */
    private fun kitBench(b: Bench, into: LinearLayout) {
        val w = weaves[b.repo]
        if (w == null && !b.kitKnown) return
        into.addView(eyebrow("Kit").apply { setPadding(px(4), px(14), 0, px(10)) })
        val card = Card(this)
        val at = place(b)
        val row = Row(this, at.stand.heading, when (at.stand) {
            Telaio.Stand.UNREAD -> "GitHub hasn't been read for this app yet"
            Telaio.Stand.OFF -> at.words
            else -> at.words + "\n" + Telaio.state(w)
        })
        if (at.stand == Telaio.Stand.STUCK) row.subView.text = android.text.SpannableString(row.subView.text).apply {
            setSpan(android.text.style.ForegroundColorSpan(Kit.WARN), 0, at.words.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE) }
        card.row(if (at.stand == Telaio.Stand.OFF) row else LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LampView(this@MainActivity, at.stand), LinearLayout.LayoutParams(px(26), px(26)).apply { marginStart = px(10) })
            addView(row, LinearLayout.LayoutParams(0, -2, 1f))
        })
        into.addView(card)
        w?.missing?.takeIf { it.isNotEmpty() && w.behind > 0 }?.let { list ->
            into.addView(Fold(this, "What it hasn't got", if (list.size == 1) "1 change on Kit main" else "${list.size} changes on Kit main").apply {
                body.addView(text(list.joinToString("\n") { "· $it" }, 13.5f, Kit.MUTED))
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
        }
        when {
            w?.canBringUp != true -> {}
            // Already on a branch, from here or from the workflow: nothing to add by hand
            at.stand == Telaio.Stand.MOVING || lift(b.repo) != null -> {}
            Token.get(this, GitHub.owner(b.repo)) == null -> into.addView(text("Add the GitHub token in Settings, with Contents: Read and write, to bring it up from here.",
                13.5f, Kit.WARN).apply { setPadding(px(4), px(10), px(4), 0) })
            else -> {
                into.addView(primary("Bring up now") { bringUp(b) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(12) })
                into.addView(text("Telaio brings every app up by itself; this starts it now instead of waiting its turn. Moves only the Kit pin, on a branch, merged into main once its build and tests pass there; a red run leaves it on the branch.",
                    12.5f, Kit.MUTED).apply { setPadding(px(4), px(6), px(4), 0) })
            }
        }
    }

    /** One tap: a branch with the Kit pin moved to Kit main. The watch merges it when green. */
    private fun bringUp(b: Bench) {
        val main = kitMain ?: return
        if (lift(b.repo) != null) return
        toastLine("Bringing ${b.title} up to Kit main")
        io.execute {
            val r = runCatching { GitHub.liftKit(this, b.repo, main) }
            r.onSuccess { Telaio.keep(this, it) }
            runOnUiThread {
                toastLine(r.fold({ "${b.title}: checks running on ${it.branch}" }, { "Not started: ${it.message}" }))
                sheet?.dismiss(); if (!isDestroyed) render()
            }
        }
    }

    /**
     * Each bring-up under way: merged into main once every run on its commit is green, held on its
     * branch if one is red. A finished one is forgotten once main's pin is the one it brought. Runs on io.
     * Returns true when something reached main.
     */
    private fun landLifts(): Boolean {
        var landed = false
        Telaio.lifts(this).forEach { l ->
            if (l.outcome != null) {
                // Done: forget it once it says nothing true any more (or a day on, whatever happened)
                if (Telaio.outdated(l, weaves[l.repo], kitMain) || System.currentTimeMillis() - l.at > 24 * 3600_000L) Telaio.forget(this, l.repo)
                return@forEach
            }
            val runs = runCatching { GitHub.runsOn(this, l.repo, l.commit) }.getOrNull() ?: return@forEach
            when (Telaio.next(runs)) {
                Telaio.Next.WAIT -> {}
                Telaio.Next.FAILED -> Telaio.keep(this, l.copy(outcome = "A run failed on ${l.branch}, so the Kit change is left on the branch. Main is unchanged.", failed = true))
                Telaio.Next.MERGE -> runCatching { GitHub.landKit(this, l) }.fold(
                    { sha -> landed = true; Telaio.keep(this, l.copy(outcome = "Brought up to ${l.kit.take(7)}: on main" + (sha?.let { " as ${it.take(7)}" } ?: "") + "; main's build follows")) },
                    { e -> Telaio.keep(this, l.copy(outcome = "Green, but not merged: ${e.message}", failed = true)) })
            }
        }
        return landed
    }

    // ---- Settings, at the foot ---------------------------------------------------------------

    private fun settings(screen: Screen) {
        screen.section("Settings", Tier.TECHNICAL)
        screen.add(Card(this).apply {
            row(Row(this@MainActivity, "Tagliando", tagliandoWords(), Toggle(this@MainActivity, Tagliando.on(this@MainActivity)) { on ->
                Tagliando.set(this@MainActivity, on); render()
            }))
            row(Row(this@MainActivity, "GitHub token", if (Token.get(this@MainActivity) != null) "Saved, kept encrypted on the phone" else "Optional: raises the hourly limit, shows open pull requests, and lets ticks be saved to the repos",
                endValue(if (Token.get(this@MainActivity) != null) "Change  ›" else "Add  ›", Kit.CHAMPAGNE)) { editToken() })
            GitHub.PRIVATE.values.distinct().forEach { owner ->
                val has = Token.get(this@MainActivity, owner) != null
                row(Row(this@MainActivity, "Token for $owner", if (has) "Saved, kept encrypted on the phone" else "Lists and installs the private apps kept there (Indagine)",
                    endValue(if (has) "Change  ›" else "Add  ›", Kit.CHAMPAGNE)) { editToken(owner) })
            }
        })
        val read = if (loadedAt > 0) " · read ${ago(loadedAt)}" else ""
        screen.add(text("Version " + runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrDefault("?") + read, 12f, Kit.MUTED).apply { setPadding(px(4), px(16), 0, px(24)) })
    }

    /** The last overnight pass in full: what was updated and what waited, with the reason (settings only). */
    private fun tagliandoWords(): String {
        if (!Tagliando.on(this)) return "Off. Updates wait for a tap on the rack"
        val p = Tagliando.last(this) ?: return "Overnight, while charging and on Wi-Fi, installs each app's newest green build from main. No pass yet"
        val at = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.UK).format(java.util.Date(p.at))
        return buildString {
            append("Last pass $at: ")
            append(if (p.updated.isEmpty()) "nothing new to install" else "updated " + p.updated.joinToString(", ") { "${it.title} ${it.build}" })
            p.waiting.forEach { append("\n${it.title}${it.build?.let { b -> " $b" } ?: ""} waited: ${it.why}") }
        }
    }

    private fun editToken(owner: String = GitHub.ORG) {
        val f = field("github_pat_…", "").apply { transformationMethod = android.text.method.PasswordTransformationMethod.getInstance() }
        raise(if (owner == GitHub.ORG) "GitHub token" else "Token for $owner", "Save" to { s ->
            Token.set(this, f.text.toString().ifBlank { null }, owner); s.dismiss(); loadedAt = 0; load()
        }) { s ->
            s.body.addView(text(if (owner == GitHub.ORG) "A fine-grained token for cerniera-studio with read access to Actions, Contents and Pull requests, and write access to Contents if ticks, jobs, and changes to the holding basket, are to be saved back. It is encrypted with a key held in Android's keystore. Leave empty and save to remove it."
                else "A fine-grained token with $owner as its resource owner, limited to the private app repos (Indagine), with read access to Actions, Contents and Pull requests. A token reaches one owner only, so this one is separate from the studio's. It is encrypted with a key held in Android's keystore and sent only to GitHub. Leave empty and save to remove it.",
                13.5f, Kit.MUTED).apply { setPadding(0, 0, 0, px(12)) })
            s.body.addView(f)
        }
    }

    private fun view(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

    private fun ago(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60_000
        return when {
            t <= 0 -> "unknown"
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 24 * 60 -> "${m / 60} h ago"
            m < 48 * 60 -> "yesterday"
            else -> "${m / (24 * 60)} days ago"
        }
    }

    companion object {
        /** Repos that hold no app. */
        val NOT_APPS = setOf("kit", ".github")
        /** Apps Mechack has retired: hidden unless asked for. */
        val RETIRED = setOf("ferro", "giano", "curva", "ribalta", "finestra", "trafila")

        fun title(repo: String) = repo.split('-').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        /** The app's own name as the site gives it ("Fold Widgets"), else one made from the repo's. */
        fun title(repo: String, site: Map<String, SiteApp>) = site[repo.lowercase()]?.name?.takeIf { it.isNotBlank() } ?: title(repo)

        const val LIFT_WATCH_MS = 90_000L
        /** The black boxes are asked for again on coming back after this long away. */
        const val BOXES_AGAIN_MS = 30_000L
        /** The keyboard counts as gone after this long without it. */
        const val KEYS_GONE_MS = 220L

        val NOTES = listOf(
            "The rack" to "Every app in one rack, first on the page. An app with something to say stands at the top in full: a failed build first, then an app that closed when it shouldn't have, then a build to install, one still on a branch, or a Kit update held back. The rest take a line each: the lamp, the name, the build and how many checks are left to see. All of those are on main, with that same build on your phone. Within each part the newest build comes first, and a build you haven't looked at carries a champagne dot. Tap any app for its bench.",
            "Main or branch" to "\"main\" is the real app, and every app on a single line in the rack is on it. A build still on a branch says so in amber, with main's newest build beneath it, so a change that only looks finished on the phone can't pass for one that is. The builds Telaio makes to try a Kit update are left out: they join main by themselves once they pass, and the rack shows main's build then.",
            "The lamps" to "Each lamp on the rack reads one thing: the app's Build APK on main. Green passed, amber running, rosso failed. A branch, or any other job on GitHub, never lights it. When it is rosso the app's bench opens with the fault: which check failed and its first error, since when, whether the same check passed on the same code in another build (then it may be flaky), and what Tagliando is doing about it. Copy for Claude puts all of it in one message. A build GitHub refused to start is said to be that, not a failed test.",
            "Scatola nera" to "The black box. Every app records how it last closed when it shouldn't have: a crash, a freeze, a fault in native code, or Android closing it because it couldn't start, used too much or ran out of memory while you were using it. An app you swiped away, one that was updated, and one let go quietly in the background don't count. Officina asks each app on the phone when you open it, and one that has something to say moves up the rack with a line in amber. Its bench opens with what happened, why, which build it was and how the phone was held. Copy for Claude puts all of it in one message, with the trace; read it before you paste if the app holds anything private, as an error can quote what it was working on. Put away takes it off the rack until it happens again; after seven days it leaves by itself. Either way Scatola nera on the bench brings it back. Nothing leaves the phone by itself, and the versions on Google Play have no black box.",
            "Giro" to "Beneath the rack: every check still to see on the Fold, from every app on the phone, walked as one round. It asks for what can be seen the way you are holding the phone, newest builds first, then says which way to turn it. Open the app, look, come back, and say Seen, Not right (with a few words) or Later. Ten is a round, and it ends as one report to paste into Claude. Checks that need the charger, a night, a heavy day or the dark wait, and come forward when you open Officina in that moment; a heavy day is taken to be 40% battery or less between noon and nine in the evening. A line that names several shapes is ticked once it has been seen in each. Not right stays on the phone, and that check returns when a newer build is installed.",
            "Commessa" to "Every tweak or feature you've decided on for an app that already exists, one card to a job. Add one here, on an app's bench or by holding Officina's icon, or ask for it in any chat. Noted means nothing has begun: open it for the message that starts the work in Claude, or copy all of one app's jobs at once so they arrive in one build. It moves to In hand once a branch or a pull request names the job, and to On your Fold once it is on the app's main; you never move a card yourself. When the build is on your phone, look, then say Seen, which closes it, or Not right with a few words, which sends it back to Noted. Ivory cards are tweaks, champagne ones features, a rosso corner means one has been sent back, and a green lamp that its build is on your phone. The list is JOBS.md in Officina's repo and is public, so leave out client names. Saving needs the token with Contents write. Ideas you're undecided on stay in the holding basket.",
            "Telaio" to "The Kit is the set of parts every app shares. When it improves, the new version goes to Collaudo first, then to each other app a day after Collaudo has had it; a newer version arriving meanwhile doesn't start that day again. While every app has the newest Kit, Telaio is one line; tap it for the list. It opens out to its lamps when an app is updating, waiting or stuck. Green has the newest Kit, amber is being updated now, unlit is waiting its turn, rosso needs a look. Only rosso asks anything of you. Tap the words above the lamps for the list, for Bring all up now (it skips the wait, never the tests), and for Pause. Tap an app's lamp for its bench, where the exact Kit commit is. Each update moves only the app's Kit pin, on a branch named telaio-kit-…, and joins main once the app's own build and tests pass there; if they fail, the update is held and main is untouched. The times are the earliest: GitHub starts the check when it has room, which can be a few hours later. Bring up and Pause need the token with Actions: Read and write; the workflow itself needs the TELAIO_TOKEN secret in the Kit repo.",
            "The Workshop" to "Where every app stands, worked out for you: Building while its newest build is on a branch or a pull request is open, Polish once it is on main with lines still to see on the Fold, Shipped when nothing is left to see. Waiting to start is the ideas you sent into development that no work names yet. The Holding basket is the undecided ideas, kept in BASKET.md in Officina's repo. Tap a stage to see each app and why it is there. The Bottega board on GitHub is moved by the same rules.",
            "The holding basket" to "Up to 13 undecided ideas, grouped by the app each would join (or New apps). Each shows two figures: how long it has been in the basket, and when you last looked at it. The lamp follows the second: green under 7 days, amber 7 to 13, rosso 14 or more and ready for a decision. Order them by last look or by time in the basket with the switch at the top. Tap an idea to keep it for now (the lamp goes back to green), send it into development, or drop it; the change is saved to BASKET.md on main, so it needs the token with Contents write. At 13 the basket is full: one idea leaves before another goes in.",
            "Into development" to "Saying yes doesn't start the work by itself. The idea moves to Waiting to start and gives you the message that does: copy it and paste it into a new chat in the Cerniera-studio project. Officina then watches the app it belongs to for a pull request, a branch or a change on main with the idea's name, and moves it to Building, then off the list once it is on main.",
            "Tagliando" to "While the Fold is charging, resting and on Wi-Fi, Officina installs each app's newest green build from main: only builds from main whose run passed, only for apps already on the phone, and never an older build than the phone has. Branch builds are never installed overnight. Sveglia is left alone when an alarm is due within two hours, and Officina updates itself last. In the morning one line above the rack says what was updated and which apps were held back because their main is rosso; Settings has the full account and the switch.",
            "Reading again" to "Officina reads the studio when you open it, and again after two minutes away. Tap the pill at the top to read it now.",
            "While it installs" to "While a build installs, everything else steps back to almost nothing: the app's name and one line of progress.",
            "Inside each bench" to "Release notes, the checklist and the emulator's pictures stay inside each app's bench until you open it. Install appears only where there is something newer than the phone has.",
            "Still to see on the Fold" to "Each repo can keep a FOLD_CHECKS.md: \"## Heading\" lines and \"- [ ] item\" lines. Tick items as you see them on the phone; share the report, or, with a token, save the ticks back to the file.",
            "The site" to "cerniera-studio.github.io is the studio's shop window. Its list of apps, with each one's role (cornerstone or complementary), is read here too: each bench names the app's role, and says whether the site has it and which build the site is offering. The site reads the newest build on main every hour. To put an app on the site, or take one off, edit content/apps.js in the site's repo.",
            "Collaudo" to "When Collaudo walks an app on the Fold, its bench says how each shape fared, and the lines under a Shapes heading that name only shapes the walk found clean are ticked for you (untick any by hand). Only the build that was walked is ticked. A shape clean but for findings you set aside in Collaudo is never called plainly clean: its line is ticked as \"clean, 1 set aside\", and the tick comes off if you bring the finding back. The bench also says what the walk found changed since the last build: new, gone, still there.",
        )
    }
}

/**
 * When each app was last read in full, and the push it saw then. An app is asked about again only when
 * it has been pushed to since, or when the push was recent enough that its build may still have been
 * publishing (a build takes about ten minutes; 40 allows the emulator test too). Its lamp is read apart.
 */
object Read {
    private fun of(c: android.content.Context) = c.getSharedPreferences("officina_read", android.content.Context.MODE_PRIVATE)
    fun needed(c: android.content.Context, repo: String, pushed: Long): Boolean {
        val p = of(c)
        val sawPush = p.getLong("pushed:$repo", -1L)
        val readAt = p.getLong("at:$repo", 0L)
        return sawPush != pushed || readAt - pushed < 40 * 60_000L
    }
    fun done(c: android.content.Context, repo: String, pushed: Long) =
        of(c).edit().putLong("pushed:$repo", pushed).putLong("at:$repo", System.currentTimeMillis()).apply()
}

object Prefs {
    private fun of(c: android.content.Context) = c.getSharedPreferences("officina", android.content.Context.MODE_PRIVATE)
    fun seen(c: android.content.Context, repo: String) = of(c).getLong("seen:$repo", -1L)
    fun setSeen(c: android.content.Context, repo: String, id: Long) = of(c).edit().putLong("seen:$repo", id).apply()
}

/** How it works (30 Nov 2026): a folded card of plain notes, near the top of the page. */
fun android.content.Context.howItWorks(sub: String, notes: List<Pair<String, String>>): android.view.View =
    com.cerniera.kit.Fold(this, "How it works", sub).apply {
        val ctx = this@howItWorks
        notes.forEachIndexed { i, (name, words) ->
            body.addView(ctx.text(name, 15f, Kit.INK, 500), android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.px(if (i == 0) 2 else 14) })
            body.addView(ctx.text(words, 13.5f, Kit.MUTED, 400), android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.px(3) })
        }
    }
