package com.cerniera.officina

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A published build: its tag, title, branch (for pre-releases), when, and its files. */
data class Release(
    val id: Long, val tag: String, val name: String, val prerelease: Boolean, val branch: String?,
    val published: Long, val body: String, val apk: Asset?, val shots: List<Asset>, val url: String,
    /** When the commit it was built from was made: a release holds everything on main up to then. */
    val made: Long = 0L,
) {
    /** The build number: the workflow run that made it, which is also its versionCode. */
    val number: Long? get() = tag.removePrefix("build-").toLongOrNull()
}

/** A release file. [api] is set for a private repo's file, which is fetched through the API with the token. */
data class Asset(val name: String, val url: String, val size: Long, val api: String? = null)

/** One repo's checklist file and the version GitHub holds (needed to save ticks back). */
data class ChecksFile(val text: String, val sha: String)

/**
 * GitHub's REST API, read-only unless a token is saved (16 Nov 2026). Every answer is kept with its
 * ETag and asked for again conditionally: an unchanged answer (304) doesn't count against the hourly
 * limit, which is 60 requests without a token and 5,000 with one.
 */
object GitHub {
    const val ORG = "cerniera-studio"

    /**
     * Apps kept in a private repo outside the studio's organisation (4 Dec 2026): Ferguson Consultancy's
     * financial crime tools. Listed only with a saved token that can read them.
     */
    val PRIVATE = mapOf("indagine" to "fergusonconsultancy")

    /** owner/name for a repo: the studio's, or a private one's own owner. */
    fun owner(repo: String) = PRIVATE[repo.lowercase()] ?: ORG
    fun slug(repo: String) = owner(repo) + "/" + repo

    /** The token for whoever owns the repo a request names: a fine-grained token reaches one owner only. */
    private fun tokenFor(c: Context, path: String): String? {
        val owner = PRIVATE.values.firstOrNull { path.startsWith("/repos/$it/") }
        return if (owner != null) Token.get(c, owner) else Token.get(c)
    }
    fun isPrivate(repo: String) = repo.lowercase() in PRIVATE
    private const val API = "https://api.github.com"

    class Limited(val resetAt: Long) : Exception("GitHub's hourly limit is reached")

    /** While GitHub's hourly limit is spent, the time it resets; every read is answered from what was kept. */
    @Volatile var limitedUntil = 0L
    val limited get() = System.currentTimeMillis() < limitedUntil

    /** Reads only what was kept, asking GitHub nothing (for apps unchanged since they were last read). */
    private val keptOnly = ThreadLocal<Boolean>()
    fun <T> kept(block: () -> T): T { keptOnly.set(true); try { return block() } finally { keptOnly.set(false) } }

    private fun cacheFile(c: Context, path: String) = File(File(c.cacheDir, "gh").apply { mkdirs() }, path.hashCode().toUInt().toString(16))

    /** A GET, with the ETag cache. Returns null on 404. */
    fun get(c: Context, path: String): String? {
        val cache = cacheFile(c, path)
        val tagFile = File(cache.path + ".etag")
        // Nothing asked of GitHub while the limit is spent, or for an app that hasn't changed
        if (limited || keptOnly.get() == true) {
            if (cache.exists()) return cache.readText()
            if (limited) throw Limited(limitedUntil)
        }
        val conn = (URL(API + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000; readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "Cerniera-Officina")
            tokenFor(c, path)?.let { setRequestProperty("Authorization", "Bearer $it") }
            if (cache.exists() && tagFile.exists()) setRequestProperty("If-None-Match", tagFile.readText())
        }
        try {
            return when (val code = conn.responseCode) {
                304 -> cache.readText()
                200 -> conn.inputStream.bufferedReader().readText().also { body ->
                    cache.writeText(body)
                    conn.getHeaderField("ETag")?.let { tagFile.writeText(it) }
                }
                404 -> null
                403, 429 -> {
                    val left = conn.getHeaderField("X-RateLimit-Remaining")?.toIntOrNull()
                    if (left == 0) {
                        limitedUntil = (conn.getHeaderField("X-RateLimit-Reset")?.toLongOrNull() ?: 0L) * 1000
                        // The rest of this refresh, and any before the reset, reads what was kept
                        if (cache.exists()) return cache.readText()
                        throw Limited(limitedUntil)
                    }
                    // Over the limit before: the last answer still serves
                    if (cache.exists()) cache.readText() else throw java.io.IOException("GitHub answered $code")
                }
                else -> if (cache.exists()) cache.readText() else throw java.io.IOException("GitHub answered $code")
            }
        } finally { conn.disconnect() }
    }

    /** The studio's public repos, newest push first. */
    data class Repo(val name: String, val archived: Boolean, val pushed: Long)

    /** The studio's public repos, newest push first. One request answers for every app. */
    fun repos(c: Context): List<Repo> {
        val a = JSONArray(get(c, "/orgs/$ORG/repos?per_page=100&type=public") ?: "[]")
        val public = (0 until a.length()).map { a.getJSONObject(it) }
            .map { Repo(it.getString("name"), it.optBoolean("archived"), time(it.optString("pushed_at"))) }
        // A private repo costs one request each, and only with a token: without one GitHub says it doesn't exist
        val private = PRIVATE.filter { (_, owner) -> Token.get(c, owner) != null }.mapNotNull { (name, owner) ->
            runCatching { get(c, "/repos/$owner/$name")?.let { JSONObject(it) } }.getOrNull()
                ?.let { Repo(it.getString("name"), it.optBoolean("archived"), time(it.optString("pushed_at"))) }
        }
        return (public + private).sortedByDescending { it.pushed }
    }

    fun releases(c: Context, repo: String): List<Release> {
        val a = JSONArray(get(c, "/repos/${slug(repo)}/releases?per_page=12") ?: "[]")
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("draft") }.map { r ->
            val assets = r.optJSONArray("assets") ?: JSONArray()
            val files = (0 until assets.length()).map { assets.getJSONObject(it) }
                .map { Asset(it.getString("name"), it.getString("browser_download_url"), it.optLong("size"), it.optString("url").takeIf { isPrivate(repo) }) }
            val name = r.optString("name").ifBlank { r.getString("tag_name") }
            // Branch builds name their branch in brackets: "Sveglia build 13 (shapes)"
            val branch = Regex("\\(([^)]+)\\)\\s*$").find(name)?.groupValues?.get(1)
            Release(r.getLong("id"), r.getString("tag_name"), name, r.optBoolean("prerelease"), branch,
                time(r.optString("published_at")), r.optString("body"),
                files.firstOrNull { it.name.endsWith(".apk") }, files.filter { it.name.endsWith(".png") }, r.optString("html_url"), time(r.optString("created_at")))
        // Newest means the highest build number (1 Dec 2026): a branch build can finish publishing after
        // a later build on main, and must not then pass for the newest
        }.filter { it.apk != null }.sortedWith(compareByDescending<Release> { it.number ?: -1L }.thenByDescending { it.published })
    }

    // ---- Avaria: the app's own build, and what is wrong with it (23 Dec 2026) ----------------------------

    /**
     * An app's Build APK runs, newest first: on main, or on every branch with [main] false. Asked for by the
     * workflow's file, so no other workflow (a board sync, a launch test) can stand in for it; a repo that
     * keeps it in another file is read by the workflow's name.
     */
    fun builds(c: Context, repo: String, count: Int, main: Boolean = true): List<BuildRun> {
        val branch = if (main) "branch=main&" else ""
        val body = get(c, "/repos/${slug(repo)}/actions/workflows/${Avaria.FLOW}/runs?${branch}per_page=$count")
            ?: get(c, "/repos/${slug(repo)}/actions/runs?${branch}per_page=100") ?: return emptyList()
        val a = JSONObject(body).optJSONArray("workflow_runs") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optString("name") == Avaria.NAME && (!main || it.optString("head_branch") == "main") }
            .map {
                BuildRun(it.getLong("id"), it.optLong("run_number"), it.optInt("run_attempt", 1), it.optString("head_branch"), it.optString("status"),
                    it.optString("conclusion").takeIf { s -> s.isNotBlank() && s != "null" }, time(it.optString("created_at")), it.optString("html_url"),
                    it.optString("head_sha"), it.optJSONObject("head_commit")?.optString("tree_id").orEmpty())
            }
    }

    /** How long main has been rosso, reading further back when the first runs hold no green one. */
    fun streak(c: Context, repo: String, runs: List<BuildRun>, asked: Int): Streak? {
        val s = Avaria.streak(runs, whole = runs.size < asked) ?: return null
        if (!s.open) return s
        val more = runCatching { builds(c, repo, 60) }.getOrNull()?.takeIf { it.firstOrNull()?.id == runs.first().id } ?: return s
        return Avaria.streak(more, whole = more.size < 60)
    }

    /** The checks of one finished run. That attempt never changes, so it is asked for once and kept. */
    private fun checksOf(c: Context, repo: String, r: BuildRun): List<JobRun> = once {
        val a = JSONObject(get(c, "/repos/${slug(repo)}/actions/runs/${r.id}/attempts/${r.attempt}/jobs?per_page=50") ?: return@once emptyList()).optJSONArray("jobs") ?: JSONArray()
        (0 until a.length()).map { a.getJSONObject(it) }.map { j ->
            val st = j.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until st.length()).map { st.getJSONObject(it) }
            JobRun(j.getLong("id"), j.optString("name"), j.optString("conclusion").takeIf { it.isNotBlank() && it != "null" },
                steps.firstOrNull { it.optString("conclusion") in setOf("failure", "timed_out") }?.optString("name"), steps.isNotEmpty())
        }
    }

    /** What a check said as it failed, newest first. Empty when the token may not read it (a private repo's). */
    private fun errorsOf(c: Context, repo: String, k: JobRun): List<String> = runCatching {
        once {
            val a = JSONArray(get(c, "/repos/${slug(repo)}/check-runs/${k.id}/annotations?per_page=100") ?: "[]")
            (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("annotation_level") == "failure" }.map { it.optString("message") }
        }
    }.getOrDefault(emptyList())

    private fun <T> once(block: () -> T): T = kept(block)

    /**
     * The fault behind a rosso [run]: its failed checks, the first error, and whether they passed in another
     * build of the same code. Asked only for a rosso app: two reads that are then kept, and the list of builds.
     */
    fun fault(c: Context, repo: String, run: BuildRun): MainFault {
        val checks = checksOf(c, repo, run)
        val failed = checks.filter { it.failed && it.begun }.map { it.job }
        val twin = if (failed.isEmpty()) Twin.Unknown else runCatching {
            Avaria.sameCode(run, builds(c, repo, 50, main = false))?.take(4)?.let { l -> Avaria.twin(failed, l.map { it to checksOf(c, repo, it) }) }
        }.getOrNull() ?: Twin.Unknown
        return Avaria.fault(run, checks, twin) { errorsOf(c, repo, it) }
    }

    /** FOLD_CHECKS.md, if the repo keeps one. */
    fun checks(c: Context, repo: String): ChecksFile? {
        val o = JSONObject(get(c, "/repos/${slug(repo)}/contents/FOLD_CHECKS.md") ?: return null)
        val text = String(android.util.Base64.decode(o.optString("content"), android.util.Base64.DEFAULT))
        return ChecksFile(text, o.optString("sha"))
    }

    /**
     * Open pull requests, as "#12 branch-name". Asked only with a token saved: without one the hourly
     * limit is 60, and the rack already spends most of it. Branch builds still show work in progress.
     */
    fun pulls(c: Context, repo: String): List<String> {
        if (Token.get(c, owner(repo)) == null) return emptyList()
        val a = JSONArray(get(c, "/repos/${slug(repo)}/pulls?state=open&per_page=10") ?: "[]")
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { "#" + it.optInt("number") + " " + (it.optJSONObject("head")?.optString("ref") ?: "") }
    }

    /**
     * What [repo] shows since [day] for the ideas sent into it (18 Dec 2026): pull requests, branches and
     * main's commits. Asked only for an app with an idea not yet recorded as built: three requests, and
     * nothing when unchanged. Null when the repo can't be read.
     */
    fun work(c: Context, repo: String, day: java.time.LocalDate): Work? {
        fun list(path: String) = get(c, "/repos/${slug(repo)}/$path")?.let { JSONArray(it) }?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val pulls = list("pulls?state=all&sort=created&direction=desc&per_page=50") ?: return null
        val branches = list("branches?per_page=100") ?: return null
        val commits = list("commits?since=${day}T00:00:00Z&per_page=100") ?: return null
        val log = commits.mapNotNull { it.optJSONObject("commit") }.map {
            it.optString("message").lineSequence().firstOrNull().orEmpty() to time(it.optJSONObject("committer")?.optString("date").orEmpty())
        }
        return Work(pulls.map {
            val merged = it.optString("merged_at").takeIf { s -> s.isNotBlank() && s != "null" }
            Pull(it.optInt("number"), it.optString("title"), it.optJSONObject("head")?.optString("ref").orEmpty(), it.optString("state") == "open",
                merged?.let { m -> runCatching { java.time.LocalDate.parse(m.take(10)) }.getOrNull() }, merged?.let { m -> time(m) } ?: 0L)
        }, branches.map { it.optString("name") }, log.map { it.first }, log)
    }

    /** BASKET.md and the version GitHub holds, needed to save a change back. */
    fun basketFile(c: Context): ChecksFile? = bookFile(c, "BASKET.md")

    /** One of the lists kept in Officina's own repo: BASKET.md, or Commessa's JOBS.md. */
    fun bookFile(c: Context, name: String): ChecksFile? {
        val o = JSONObject(get(c, "/repos/$ORG/officina/contents/$name") ?: return null)
        return ChecksFile(String(android.util.Base64.decode(o.optString("content"), android.util.Base64.DEFAULT)), o.optString("sha"))
    }

    /**
     * Changes one line of such a list on main (9 Dec 2026): read fresh, changed by [edit], saved back, and
     * returned as saved. [edit] returns null when the line is no longer there. Needs the studio's token with
     * Contents write.
     */
    fun editBook(c: Context, name: String, message: String, edit: (String) -> String?): String {
        cacheFile(c, "/repos/$ORG/officina/contents/$name").delete()
        val file = bookFile(c, name) ?: throw java.io.IOException("$name couldn't be read")
        val text = edit(file.text) ?: throw java.io.IOException("its line in $name has changed or gone")
        putFile(c, "officina", name, text, file.sha, message)
        return text
    }

    /** The app's package name, read once from its build file and kept. */
    fun appId(c: Context, repo: String): String? {
        val prefs = c.getSharedPreferences("officina", Context.MODE_PRIVATE)
        prefs.getString("app_id:$repo", null)?.let { return it }
        val o = JSONObject(get(c, "/repos/${slug(repo)}/contents/app/build.gradle.kts") ?: return null)
        val text = String(android.util.Base64.decode(o.optString("content"), android.util.Base64.DEFAULT))
        val id = Regex("applicationId\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1) ?: return null
        prefs.edit().putString("app_id:$repo", id).apply()
        return id
    }

    /**
     * Saves a new FOLD_CHECKS.md to the default branch. Needs a token with Contents write. Ticks change no
     * app, so the commit asks GitHub to build nothing (19 Dec 2026): a round can touch eight repos at once.
     */
    fun putChecks(c: Context, repo: String, text: String, sha: String, message: String) = putFile(c, repo, "FOLD_CHECKS.md", text, sha, "$message [skip ci]")

    /** Saves a file to the repo's default branch, over the version [sha]. Needs a token with Contents write. */
    fun putFile(c: Context, repo: String, file: String, text: String, sha: String, message: String) {
        val token = Token.get(c, owner(repo)) ?: throw IllegalStateException("No token saved")
        val conn = (URL("$API/repos/${slug(repo)}/contents/$file").openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"; doOutput = true
            connectTimeout = 12_000; readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("User-Agent", "Cerniera-Officina")
            setRequestProperty("Content-Type", "application/json")
        }
        val body = JSONObject().put("message", message).put("sha", sha)
            .put("content", android.util.Base64.encodeToString(text.toByteArray(), android.util.Base64.NO_WRAP))
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            when (val code = conn.responseCode) {
                200, 201 -> {}
                409 -> throw java.io.IOException("the file changed on GitHub meanwhile; read again and retry")
                403, 404 -> throw java.io.IOException("the token can't write to $repo (needs Contents: Read and write)")
                else -> throw java.io.IOException("GitHub answered $code")
            }
        } finally { conn.disconnect() }
        // The next read must see the new file, not the cached one
        cacheFile(c, "/repos/${slug(repo)}/contents/$file").delete()
    }

    private fun time(iso: String): Long = runCatching { java.time.Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)

    // ---- Telaio: the Kit each app is built on (11 Dec 2026) ---------------------------------------

    /** The Kit commit an app's main pins, or null when the app has no `kit` submodule. */
    fun kitPin(c: Context, repo: String): String? {
        val body = get(c, "/repos/${slug(repo)}/contents/kit?ref=main") ?: return null
        // A folder named kit (not a submodule) answers with a list: that isn't the Kit
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return o.optString("sha").takeIf { o.optString("type") == "submodule" && it.length == 40 }
    }

    /** Kit main's newest commit. */
    fun kitMain(c: Context): String? =
        get(c, "/repos/$ORG/${Telaio.KIT}/branches/main")?.let { JSONObject(it).optJSONObject("commit")?.optString("sha") }?.takeIf { it.length == 40 }

    /** How a pin stands against Kit main, with what it is missing in plain words. */
    fun weave(c: Context, pin: String, main: String): Telaio.Weave {
        if (pin == main) return Telaio.Weave(pin)
        // 404: the Kit has no such commit. Anything else (offline, the limit) throws, and the last answer stands.
        val body = get(c, "/repos/$ORG/${Telaio.KIT}/compare/$pin...$main") ?: return Telaio.Weave(pin, unknown = true)
        val o = JSONObject(body)
        val a = o.optJSONArray("commits") ?: JSONArray()
        val commits = (0 until a.length()).map { a.getJSONObject(it) }.map { j ->
            val ps = j.optJSONArray("parents") ?: JSONArray()
            Telaio.Commit(j.getString("sha"), (0 until ps.length()).map { ps.getJSONObject(it).getString("sha") },
                j.optJSONObject("commit")?.optString("message").orEmpty())
        }
        // Which files changed: a change no app builds (text, workflows, the lab) is nothing to bring up
        val f = o.optJSONArray("files") ?: JSONArray()
        val files = (0 until f.length()).map { f.getJSONObject(it).optString("filename") }
        // compare base...head: ahead_by is what main has that the pin hasn't
        return Telaio.Weave(pin, behind = o.optInt("ahead_by"), ahead = o.optInt("behind_by"), missing = Telaio.mainline(commits, main),
            quiet = o.optInt("ahead_by") > 0 && Telaio.quiet(files))
    }

    /** The runs on one commit, as (workflow name, status, conclusion). */
    fun runsOn(c: Context, repo: String, sha: String): List<Triple<String, String, String?>> {
        val path = "/repos/${slug(repo)}/actions/runs?head_sha=$sha&per_page=20"
        cacheFile(c, path).delete()
        val a = JSONObject(get(c, path) ?: return emptyList()).optJSONArray("workflow_runs") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            Triple(it.optString("name"), it.optString("status"), it.optString("conclusion").takeIf { s -> s.isNotBlank() && s != "null" })
        }
    }

    /**
     * Brings an app's Kit up to [kitMain] on a branch of its own: one commit on top of the app's main,
     * changing only the `kit` pin. The app's CI then builds and tests it there. Needs Contents write.
     */
    fun liftKit(c: Context, repo: String, kitMain: String): Telaio.Lift {
        val branch = Telaio.branch(kitMain)
        val ref = JSONObject(send(c, repo, "GET", "/repos/${slug(repo)}/git/ref/heads/main", null).second)
        val main = ref.getJSONObject("object").getString("sha")
        val tree = JSONObject(send(c, repo, "GET", "/repos/${slug(repo)}/git/commits/$main", null).second).getJSONObject("tree").getString("sha")
        val entry = JSONObject().put("path", "kit").put("mode", "160000").put("type", "commit").put("sha", kitMain)
        val newTree = JSONObject(send(c, repo, "POST", "/repos/${slug(repo)}/git/trees",
            JSONObject().put("base_tree", tree).put("tree", JSONArray().put(entry))).second).getString("sha")
        val message = "Kit up to ${kitMain.take(7)}, Kit main (Telaio, in Officina)"
        val commit = JSONObject(send(c, repo, "POST", "/repos/${slug(repo)}/git/commits",
            JSONObject().put("message", message).put("tree", newTree).put("parents", JSONArray().put(main))).second).getString("sha")
        val made = send(c, repo, "POST", "/repos/${slug(repo)}/git/refs", JSONObject().put("ref", "refs/heads/$branch").put("sha", commit), ok = setOf(201, 422))
        // 422: the branch is already there (a second tap, or another phone). Its own head is the one to watch.
        val head = if (made.first == 422)
            JSONObject(send(c, repo, "GET", "/repos/${slug(repo)}/git/ref/heads/$branch", null).second).getJSONObject("object").getString("sha")
        else commit
        return Telaio.Lift(repo, branch, head, kitMain, System.currentTimeMillis())
    }

    /** Merges a lift's branch into main once it is green, then removes the branch. Returns main's new commit. */
    fun landKit(c: Context, l: Telaio.Lift): String? {
        val r = send(c, l.repo, "POST", "/repos/${slug(l.repo)}/merges",
            JSONObject().put("base", "main").put("head", l.branch).put("commit_message", "Merge ${l.branch}: Kit up to ${l.kit.take(7)} (Telaio, green on the branch)"),
            ok = setOf(201, 204, 404, 409))
        // 404: the branch is gone. The Telaio workflow merged it first (it watches the same lifts).
        if (r.first == 404) { cacheFile(c, "/repos/${slug(l.repo)}/contents/kit?ref=main").delete(); return null }
        if (r.first == 409) throw java.io.IOException("main changed the Kit meanwhile, so ${l.branch} no longer merges; it is left on the branch")
        runCatching { send(c, l.repo, "DELETE", "/repos/${slug(l.repo)}/git/refs/heads/${l.branch}", null, ok = setOf(204, 422, 404)) }
        // The next read must see main's new pin
        cacheFile(c, "/repos/${slug(l.repo)}/contents/kit?ref=main").delete()
        return if (r.first == 201) JSONObject(r.second).optString("sha").takeIf { it.isNotBlank() } else null
    }

    // ---- Telaio, automatic (12 Dec 2026) ----------------------------------------------------------

    private const val TELAIO_FLOW = "telaio.yml"

    /** The Telaio workflow's last word: telaio.json on the Kit's telaio-state branch. Null before its first run. */
    fun telaioAuto(c: Context): Telaio.Auto? {
        val body = get(c, "/repos/$ORG/${Telaio.KIT}/contents/telaio.json?ref=telaio-state") ?: return null
        val raw = JSONObject(body).optString("content").replace("\n", "")
        val o = JSONObject(String(android.util.Base64.decode(raw, android.util.Base64.DEFAULT)))
        val apps = o.optJSONObject("apps") ?: JSONObject()
        fun t(k: String) = o.optString(k).takeIf { it.isNotBlank() && it != "null" }?.let { time(it) } ?: 0L
        return Telaio.Auto(o.optString("stage"), o.optString("kit").takeIf { it.length == 40 }, t("checked"),
            o.optString("canary", "Collaudo"),
            apps.keys().asSequence().associateWith { k ->
                val a = apps.getJSONObject(k)
                Telaio.AutoApp(a.optString("state"), a.optString("words"), a.optString("branch").takeIf { it.isNotBlank() && it != "null" },
                    a.optString("due").takeIf { it.isNotBlank() && it != "null" }?.let { time(it) } ?: 0L)
            },
            o.optString("problem").takeIf { it.isNotBlank() && it != "null" })
    }

    /** Whether the Telaio workflow is paused (disabled on GitHub). Null when it couldn't be read. */
    fun telaioPaused(c: Context): Boolean? {
        val path = "/repos/$ORG/${Telaio.KIT}/actions/workflows/$TELAIO_FLOW"
        cacheFile(c, path).delete()
        val body = get(c, path) ?: return null
        return JSONObject(body).optString("state") != "active"
    }

    /** Release: the rest follow now, without waiting out Collaudo's day. Needs Actions: Read and write. */
    fun telaioRelease(c: Context) {
        val r = send(c, Telaio.KIT, "POST", "/repos/$ORG/${Telaio.KIT}/actions/workflows/$TELAIO_FLOW/dispatches",
            JSONObject().put("ref", "main").put("inputs", JSONObject().put("release", "true")), ok = setOf(204, 403, 404))
        if (r.first != 204) throw java.io.IOException("the token can't start the Telaio workflow (needs Actions: Read and write)")
        cacheFile(c, "/repos/$ORG/${Telaio.KIT}/contents/telaio.json?ref=telaio-state").delete()
    }

    /** Pause (disable) or resume (enable) the Telaio workflow. Needs Actions: Read and write. */
    fun telaioPause(c: Context, pause: Boolean) {
        val r = send(c, Telaio.KIT, "PUT", "/repos/$ORG/${Telaio.KIT}/actions/workflows/$TELAIO_FLOW/" + (if (pause) "disable" else "enable"), null, ok = setOf(204, 403, 404))
        if (r.first != 204) throw java.io.IOException("the token can't ${if (pause) "pause" else "resume"} the Telaio workflow (needs Actions: Read and write)")
    }

    /** A request that needs the token: any method, a JSON body, and the codes counted as success. */
    private fun send(c: Context, repo: String, method: String, path: String, body: JSONObject?, ok: Set<Int> = setOf(200, 201)): Pair<Int, String> {
        val token = Token.get(c, owner(repo)) ?: throw IllegalStateException("Add the GitHub token in Settings first")
        val conn = (URL(API + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000; readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("User-Agent", "Cerniera-Officina")
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            body?.let { b -> conn.outputStream.use { it.write(b.toString().toByteArray()) } }
            val code = conn.responseCode
            val text = runCatching { (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
            if (code in ok) return code to text
            throw java.io.IOException(when (code) {
                401 -> "GitHub didn't accept the token"
                403, 404 -> "the token can't write to $repo (needs Contents: Read and write)"
                else -> "GitHub answered $code"
            })
        } finally { conn.disconnect() }
    }
}

/**
 * The GitHub token, if one is saved: encrypted with a key that lives in Android's keystore and never
 * leaves it. Read-only access to public repos works without one.
 */
object Token {
    private const val ALIAS = "officina-token"
    /** The studio's token keeps its original file; another owner's (4 Dec 2026) has its own, under the same key. */
    private fun prefs(c: Context, owner: String) =
        c.getSharedPreferences(if (owner == GitHub.ORG) "officina_token" else "officina_token_$owner", Context.MODE_PRIVATE)

    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val g = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return g.generateKey()
    }

    private val cached = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun get(c: Context, owner: String = GitHub.ORG): String? {
        cached[owner]?.let { return it }
        val p = prefs(c, owner)
        val data = p.getString("data", null) ?: return null
        val iv = p.getString("iv", null) ?: return null
        return runCatching {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, android.util.Base64.decode(iv, 0)))
            String(cipher.doFinal(android.util.Base64.decode(data, 0)))
        }.getOrNull()?.also { cached[owner] = it }
    }

    fun set(c: Context, token: String?, owner: String = GitHub.ORG) {
        // A new token (or none) has its own hourly limit: ask GitHub again rather than wait out the old one
        GitHub.limitedUntil = 0L
        cached.remove(owner)
        if (token.isNullOrBlank()) { prefs(c, owner).edit().clear().apply(); return }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
        prefs(c, owner).edit()
            .putString("iv", android.util.Base64.encodeToString(cipher.iv, android.util.Base64.NO_WRAP))
            .putString("data", android.util.Base64.encodeToString(cipher.doFinal(token.trim().toByteArray()), android.util.Base64.NO_WRAP))
            .apply()
        cached[owner] = token.trim()
    }
}
