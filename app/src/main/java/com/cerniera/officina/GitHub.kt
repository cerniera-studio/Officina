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
) {
    /** The build number: the workflow run that made it, which is also its versionCode. */
    val number: Long? get() = tag.removePrefix("build-").toLongOrNull()
}

/** A release file. [api] is set for a private repo's file, which is fetched through the API with the token. */
data class Asset(val name: String, val url: String, val size: Long, val api: String? = null)

/** The latest workflow run on a repo: its lamp. */
data class Run(val name: String, val status: String, val conclusion: String?, val branch: String, val created: Long, val url: String)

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
                files.firstOrNull { it.name.endsWith(".apk") }, files.filter { it.name.endsWith(".png") }, r.optString("html_url"))
        // Newest means the highest build number (1 Dec 2026): a branch build can finish publishing after
        // a later build on main, and must not then pass for the newest
        }.filter { it.apk != null }.sortedWith(compareByDescending<Release> { it.number ?: -1L }.thenByDescending { it.published })
    }

    fun latestRun(c: Context, repo: String): Run? {
        val o = JSONObject(get(c, "/repos/${slug(repo)}/actions/runs?per_page=1") ?: return null)
        val r = o.optJSONArray("workflow_runs")?.optJSONObject(0) ?: return null
        return Run(r.optString("name"), r.optString("status"), r.optString("conclusion").takeIf { it.isNotBlank() && it != "null" },
            r.optString("head_branch"), time(r.optString("created_at")), r.optString("html_url"))
    }

    /**
     * The build numbers on main that came out green (5 Dec 2026, for Tagliando): Build APK runs on main
     * that passed, build and emulator test alike. A build's number is its Build APK run number.
     */
    fun greenOnMain(c: Context, repo: String): Set<Long> {
        val o = JSONObject(get(c, "/repos/${slug(repo)}/actions/runs?branch=main&status=success&per_page=40") ?: return emptySet())
        val a = o.optJSONArray("workflow_runs") ?: return emptySet()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optString("name") == "Build APK" && it.optString("head_branch") == "main" && it.optString("conclusion") == "success" }
            .map { it.optLong("run_number") }.toSet()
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

    /** The holding basket: BASKET.md in Officina's own repo, read on every refresh (an unchanged file costs nothing). */
    fun basket(c: Context): List<Idea> = basketFile(c)?.let { Stages.basket(it.text) } ?: emptyList()

    /** BASKET.md and the version GitHub holds, needed to save a change back. */
    fun basketFile(c: Context): ChecksFile? {
        val o = JSONObject(get(c, "/repos/$ORG/officina/contents/BASKET.md") ?: return null)
        return ChecksFile(String(android.util.Base64.decode(o.optString("content"), android.util.Base64.DEFAULT)), o.optString("sha"))
    }

    /**
     * Changes one idea in BASKET.md on main (9 Dec 2026): read fresh, changed by [edit], saved back.
     * [edit] returns null when the idea is no longer there. Needs the studio's token with Contents write.
     */
    fun editBasket(c: Context, message: String, edit: (String) -> String?) {
        val path = "/repos/$ORG/officina/contents/BASKET.md"
        cacheFile(c, path).delete()
        val file = basketFile(c) ?: throw java.io.IOException("BASKET.md couldn't be read")
        val text = edit(file.text) ?: throw java.io.IOException("It's no longer in the basket")
        putFile(c, "officina", "BASKET.md", text, file.sha, message)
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

    /** Saves a new FOLD_CHECKS.md to the default branch. Needs a token with Contents write. */
    fun putChecks(c: Context, repo: String, text: String, sha: String, message: String) = putFile(c, repo, "FOLD_CHECKS.md", text, sha, message)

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
