package com.cerniera.officina

import android.content.Context
import com.cerniera.kit.ScatolaRules
import com.cerniera.kit.ScatolaRules.Closing
import com.cerniera.kit.ScatolaRules.Kind

/**
 * Invented closings on the demonstration rack, for the emulator: `--es scatola preview` (the rack), or `crash`,
 * `freeze`, `fault` (that bench). `--es scatola <package>` asks a real app on the phone instead. Kept nowhere.
 */
object ScatolaDemo {
    private val now = System.currentTimeMillis()
    private const val HOUR = 3600_000L

    private val froze = "Subject: Input dispatching timed out (com.cerniera.esempio/.MainActivity is not responding. Waited 5001ms for MotionEvent).\n\n" +
        "\"main\" prio=5 tid=1 Blocked\n  at com.cerniera.esempio.Store.read(Store.kt:31)\n  - waiting to lock <0x0a> (a java.lang.Object) held by thread 12\n  at com.cerniera.esempio.MainActivity.render(MainActivity.kt:88)\n\n" +
        "It was waiting for:\n\"io\" prio=5 tid=12 Sleeping\n  at com.cerniera.esempio.Store.write(Store.kt:55)"
    private val crashed = "java.lang.IllegalStateException: The thread was already tied\n\tat com.cerniera.esempio.Knot.tie(Knot.kt:42)\n\tat com.cerniera.esempio.MainActivity.add(MainActivity.kt:310)"
    private val fell = "SIGSEGV (SEGV_MAPERR), fault address 0x10\nCause: null pointer dereference\nThread: RenderThread\n  #00 pc 1f2a4  /system/lib64/libhwui.so (draw+36)"

    private val all = mapOf(
        "crash" to ("Nodo" to listOf(Closing(Kind.CRASH, now - 2 * HOUR, 1, 172, "main upright", "esempio", "On thread main", crashed))),
        "freeze" to ("Sveglia" to listOf(26L, 50L, 98L).map { Closing(Kind.FREEZE, now - it * HOUR, it.toInt(), 114, "cover upright", "esempio", "Input dispatching timed out", froze) }),
        "fault" to ("Solco" to listOf(Closing(Kind.FAULT, now - 60 * HOUR, 3, 141, "cover turned", "esempio", "", fell))),
        // Put away by its age alone: on the bench, not the rack
        "old" to ("Cielo" to listOf(Closing(Kind.CRASH, now - 400 * HOUR, 4, 140, "main turned", "esempio", "On thread main", crashed))))

    fun boxes(): Map<String, Scatola.Box> = all.values.associate { (title, l) -> RackDemo.repo(title) to Scatola.Box(Scatola.State.READ, l) }
    fun repo(how: String): String? = all[how]?.first?.let { RackDemo.repo(it) }

    /** A real app on the phone, standing alone on the rack. */
    fun real(c: Context, pkg: String): Bench {
        val title = runCatching { c.packageManager.getApplicationInfo(pkg, 0).loadLabel(c.packageManager).toString() }.getOrDefault(pkg)
        val n = runCatching { c.packageManager.getPackageInfo(pkg, 0).longVersionCode }.getOrDefault(1L)
        val rel = Release(-1, "build-$n", "$title build $n", false, null, now, "", Asset("Esempio.apk", "https://example.invalid/Esempio.apk", 1), emptyList(), "")
        return Bench(title, title, pkg, listOf(rel), null, null, false)
    }
}
