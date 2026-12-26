package com.cerniera.officina

import java.time.LocalDate

/** A list with a job in every standing, for the emulator's pictures (`--es commessa preview`). Kept nowhere. */
object CommessaDemo {
    fun jobs(today: LocalDate = LocalDate.now()): List<JobAt> {
        fun job(n: Int, app: String, kind: JobKind, words: String, ago: Long, backs: List<Back> = emptyList()) = Job(n, app, kind, words, today.minusDays(ago), backs)
        fun noted(j: Job) = JobAt(j, Commessa.noted(j))
        val hour = 3600_000L; val now = System.currentTimeMillis()
        return listOf(
            noted(job(21, "Cielo", JobKind.TWEAK, "The rain words a size larger on the cover", 2)),
            noted(job(22, "Cielo", JobKind.TWEAK, "The week's highs line up when one is below zero", 2)),
            noted(job(24, "Fold Widgets", JobKind.FEATURE, "A month widget that opens on the day you tap", 1)),
            noted(job(17, "Nastro", JobKind.TWEAK, "The counter's digits sit level in their windows. Not right in build 151: the last one still leans", 6, listOf(Back(now - 20 * hour, 151)))),
            noted(job(25, "Solco", JobKind.TWEAK, "Marea settles sooner after a fast fold", 0)),
            noted(job(26, "Riserva", JobKind.TWEAK, "The gauge's needle rests exactly on the mark", 0)),
            JobAt(job(19, "Abaco", JobKind.FEATURE, "Hold equals to copy the answer", 4), JobStanding(JobStage.HAND, "Open in Abaco: #9 job-19")),
            JobAt(job(16, "Sveglia", JobKind.TWEAK, "Snooze says when it will ring again", 7), JobStanding(JobStage.FOLD, "", now - 5 * hour), 118, 118),
            JobAt(job(18, "Fold Taskbar", JobKind.TWEAK, "The trim thinner on the main screen, so it reads as an edge and not a bar", 5), JobStanding(JobStage.FOLD, "", now - hour), 240, 238),
        )
    }
}
