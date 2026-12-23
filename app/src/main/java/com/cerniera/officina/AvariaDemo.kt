package com.cerniera.officina

/**
 * A demonstration fault for the emulator, where no app is installed and main may well be green: Collaudo's
 * own of 22 Dec 2026, as GitHub gave it, under another name. `--es avaria preview`, or `never` for a build
 * GitHub refused to start. Kept nowhere, and gone when Officina closes.
 */
object AvariaDemo {
    const val ON_PHONE = 42L

    fun bench(how: String): Bench {
        val now = System.currentTimeMillis(); val day = 24 * 3600_000L
        val run = BuildRun(-53, 53, 1, "main", "completed", "failure", now - day, "https://github.com/${GitHub.ORG}", "2e58850", "346562d")
        fun rel(n: Long, at: Long) = Release(-n, "build-$n", "Esempio build $n", false, null, at, "", Asset("Esempio.apk", "https://example.invalid/Esempio.apk", 1), emptyList(), "")
        val fault = if (how == "never")
            MainFault(null, null, "The job was not started because recent account payments have failed or your spending limit needs to be increased.", neverStarted = true, twin = Twin.None)
        else MainFault("Emulator walk", "Run on emulator", "Riscontro: gone should be Tiny alone, got ['BAR First', 'BAR Second', 'SMALL Tiny']",
            twin = Twin.Passed(52, "android16", "https://github.com/${GitHub.ORG}"))
        return Bench("esempio", "Esempio", null, if (how == "never") listOf(rel(42, now - 12 * day)) else listOf(rel(53, now - day), rel(42, now - 12 * day)),
            run, null, false, streak = Streak(now - 10 * day, 4, 42, open = false), fault = fault)
    }
}
