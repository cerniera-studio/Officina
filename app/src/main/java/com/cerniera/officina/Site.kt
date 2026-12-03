package com.cerniera.officina

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One app as the studio's site presents it (from the site's apps.json). */
data class SiteApp(
    val repo: String, val name: String, val role: String, val kind: String, val line: String,
    val page: String, val build: Long?,
) {
    val roleWord get() = role.replaceFirstChar { it.uppercase() }
}

/**
 * The studio's site, cerniera-studio.github.io (3 Dec 2026). Its content/apps.js is where each app is
 * described for the public, and its build writes apps.json: every app on the site, its role
 * (cornerstone or complementary) and the build the site is offering. Officina reads that file, so the
 * rack and the site say the same thing. It's GitHub Pages, not the API, so it costs nothing against
 * GitHub's hourly limit. Kept with its ETag; if the site can't be reached, the last copy serves.
 */
object Site {
    const val HOME = "https://cerniera-studio.github.io/"
    private const val APPS = HOME + "apps.json"
    const val SOURCE = "https://github.com/cerniera-studio/cerniera-studio.github.io/blob/main/content/apps.js"

    private fun file(c: Context) = File(File(c.cacheDir, "site").apply { mkdirs() }, "apps.json")

    /** Every app on the site, by repo name in lower case. Empty if the site has never been reached. */
    fun read(c: Context): Map<String, SiteApp> {
        val cache = file(c)
        val tag = File(cache.path + ".etag")
        val body = runCatching {
            val conn = (URL(APPS).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 15_000
                setRequestProperty("User-Agent", "Cerniera-Officina")
                if (cache.exists() && tag.exists()) setRequestProperty("If-None-Match", tag.readText())
            }
            try {
                when (conn.responseCode) {
                    304 -> cache.readText()
                    200 -> conn.inputStream.bufferedReader().readText().also { text ->
                        cache.writeText(text)
                        conn.getHeaderField("ETag")?.let { tag.writeText(it) }
                    }
                    else -> null
                }
            } finally { conn.disconnect() }
        }.getOrNull() ?: cache.takeIf { it.exists() }?.readText() ?: return emptyMap()
        return parse(body)
    }

    fun parse(json: String): Map<String, SiteApp> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val repo = o.optString("repo").substringAfter('/')
            SiteApp(repo, o.optString("name"), o.optString("role"), o.optString("kind"), o.optString("line"),
                o.optString("page"), o.optJSONObject("build")?.optLong("number")?.takeIf { it > 0 })
        }.associateBy { it.repo.lowercase() }
    }.getOrDefault(emptyMap())
}
