package com.cerniera.officina

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Installs a build straight from its release (16 Nov 2026): the APK is fetched, then handed to
 * Android's PackageInstaller in a session. Android asks once per app before Officina may update it;
 * after that, updates to apps Officina installed itself can go through without asking.
 */
object Installer {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** What the screen shows while a build installs: progress 0 to 1, or the end with an error or none. */
    interface Watcher { fun progress(f: Float); fun done(error: String?) }
    @Volatile var watcher: Watcher? = null

    /** Fetches a release file to [file], following GitHub's redirects by hand. */
    private fun fetch(app: Context, asset: Asset, file: File, progress: (Float) -> Unit) {
        // A private repo's file is asked of the API with the token; GitHub then redirects to a signed
        // link on its file host, which must not be sent the token
        var url = URL(asset.api ?: asset.url)
        val token = asset.api?.let { a -> Token.get(app, a.substringAfter("/repos/").substringBefore("/")) ?: throw java.io.IOException("A GitHub token is needed for this app") }
        var conn: HttpURLConnection
        // Release files redirect to GitHub's file host: followed by hand, so nothing is lost on the way
        var hops = 0
        while (true) {
            conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 15_000; readTimeout = 30_000
                setRequestProperty("User-Agent", "Cerniera-Officina")
                if (token != null && url.host == "api.github.com") {
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            if (conn.responseCode in 300..399 && hops++ < 5) { url = URL(url, conn.getHeaderField("Location")); conn.disconnect(); continue }
            break
        }
        if (conn.responseCode != 200) throw java.io.IOException("Download answered ${conn.responseCode}")
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.size
        conn.inputStream.use { input ->
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var got = 0L; var last = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); got += n
                    if (total > 0 && got - last > 128 * 1024) { last = got; val f = got.toFloat() / total * 0.85f; progress(f) }
                }
            }
        }
        conn.disconnect()
    }

    fun install(c: Context, title: String, asset: Asset) {
        val app = c.applicationContext
        io.execute {
            runCatching {
                val file = File(app.cacheDir, "build.apk")
                fetch(app, asset, file) { f -> main.post { watcher?.progress(f) } }
                main.post { watcher?.progress(0.9f) }

                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    file.inputStream().use { input -> s.openWrite("base.apk", 0, file.length()).use { out -> input.copyTo(out); s.fsync(out) } }
                    val back = Intent(app, Installed::class.java).putExtra("title", title)
                    s.commit(PendingIntent.getBroadcast(app, id, back, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
                }
            }.onFailure { e -> main.post { watcher?.done(e.message ?: e.javaClass.simpleName) } }
        }
    }

    /** Quiet installs waiting for Android's answer, by session. */
    private val waiting = java.util.concurrent.ConcurrentHashMap<Int, java.util.concurrent.CompletableFuture<String?>>()

    /**
     * Tagliando's install (5 Dec 2026): fetched and committed on the calling thread, which waits for
     * Android's answer. Returns null when installed, else why not. Nothing is ever put on screen: if
     * Android wants the person to confirm, the session is let go and the app waits for a tap on the rack.
     */
    fun installNow(c: Context, title: String, asset: Asset): String? {
        val app = c.applicationContext
        val file = File(app.cacheDir, "tagliando.apk")
        try {
            fetch(app, asset, file) {}
            val pi = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = pi.createSession(params)
            val answer = java.util.concurrent.CompletableFuture<String?>()
            waiting[id] = answer
            try {
                pi.openSession(id).use { s ->
                    file.inputStream().use { input -> s.openWrite("base.apk", 0, file.length()).use { out -> input.copyTo(out); s.fsync(out) } }
                    val back = Intent(app, Installed::class.java).putExtra("title", title).putExtra("session", id)
                    s.commit(PendingIntent.getBroadcast(app, id, back, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
                }
                return answer.get(3, java.util.concurrent.TimeUnit.MINUTES)
            } catch (e: java.util.concurrent.TimeoutException) {
                runCatching { pi.abandonSession(id) }
                return "Android didn't answer"
            } finally { waiting.remove(id) }
        } finally { file.delete() }
    }

    /** Android's answer to a quiet install. True if one was waiting for it. */
    internal fun answered(c: Context, session: Int, status: Int, message: String?): Boolean {
        val w = waiting[session] ?: return false
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> w.complete(null)
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                runCatching { c.packageManager.packageInstaller.abandonSession(session) }
                w.complete(Tagliando.NEEDS_TAP)
            }
            else -> w.complete(message ?: "Install stopped ($status)")
        }
        return true
    }
}

/** Android's answer to an install: asks the person where it must, and reports the end. */
class Installed : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        // Tagliando's quiet installs are answered to the waiting pass, never on screen
        val session = i.getIntExtra("session", -1)
        if (session >= 0 && Installer.answered(c, session, i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
                i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))) return
        when (val status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Installer.watcher?.done(null)
            else -> Installer.watcher?.done(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Install stopped ($status)")
        }
    }
}

/** One item of a checklist: its heading, its words, and whether the file already has it ticked. */
data class Check(val section: String, val text: String, val doneInFile: Boolean,
                 /** What a trailing `<!-- giro: … -->` says of how it is seen (19 Dec 2026), or null. */
                 val tag: String? = null)

/**
 * FOLD_CHECKS.md: "## Heading" lines, then "- [ ] item" or "- [x] item". Ticks made on the phone
 * are kept here per app and item, until they are saved back to the file.
 */
object Checks {
    private val item = Regex("^\\s*[-*] \\[( |x|X)] (.+)$")

    fun parse(md: String): List<Check> {
        var section = ""
        return md.lines().mapNotNull { line ->
            if (line.startsWith("## ")) { section = line.removePrefix("## ").trim(); null }
            else item.find(line)?.let { m -> Check(section, words(m.groupValues[2]), m.groupValues[1] != " ", tag.find(line)?.groupValues?.get(1)?.trim()) }
        }
    }

    private val tag = Regex("<!--\\s*giro:(.*?)-->")
    /** A line's words without its tag, so adding a tag never loses a tick already made. */
    private fun words(s: String) = s.replace(tag, "").trim()

    private fun prefs(c: Context) = c.getSharedPreferences("officina_ticks", Context.MODE_PRIVATE)
    private fun key(repo: String, text: String) = "$repo|${text.hashCode()}"

    fun ticked(c: Context, repo: String, ch: Check) = ch.doneInFile || prefs(c).getBoolean(key(repo, ch.text), false)
    fun tick(c: Context, repo: String, ch: Check, on: Boolean) = prefs(c).edit().putBoolean(key(repo, ch.text), on).apply()

    /** The file with this phone's ticks written into it. */
    fun withTicks(c: Context, repo: String, md: String): String = md.lines().joinToString("\n") { line ->
        val m = item.find(line)
        if (m != null && m.groupValues[1] == " " && prefs(c).getBoolean(key(repo, words(m.groupValues[2])), false)) line.replaceFirst("[ ]", "[x]") else line
    }

    /** Ticks made here and not yet in the file. */
    fun pending(c: Context, repo: String, list: List<Check>) = list.count { !it.doneInFile && prefs(c).getBoolean(key(repo, it.text), false) }

    /** Plain words, to paste into a chat: what was seen on the Fold and what wasn't yet. */
    fun report(c: Context, title: String, build: String, repo: String, list: List<Check>): String = buildString {
        append("$title, $build, checked on the Fold (Officina, ")
        append(java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.UK).format(java.util.Date()))
        append(")\n")
        list.groupBy { it.section }.forEach { (section, items) ->
            if (section.isNotBlank()) append("\n$section\n")
            items.forEach { append(if (ticked(c, repo, it)) "✓ " else "· ").append(it.text).append('\n') }
        }
    }
}
