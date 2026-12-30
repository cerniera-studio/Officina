package com.cerniera.officina

/** Every standing at once, for the emulator's pictures (`--es telaio preview`). Kept nowhere. */
object TelaioDemo {
    fun places(now: Long = System.currentTimeMillis()): List<Telaio.Place> {
        val hour = 3600_000L
        fun at(title: String, s: Telaio.Stand, words: String, due: Long = 0L) = Telaio.Place(title.lowercase().replace(' ', '-'), title, s, words, due)
        fun queued(title: String, h: Int) = at(title, Telaio.Stand.WAITING, "Due from " + Telaio.clock(now + h * hour, now), now + h * hour)
        return listOf(
            at("Collaudo", Telaio.Stand.MOVING, "Trying the new Kit first: its tests are running"),
            at("Solco", Telaio.Stand.STUCK, "Its tests failed on the new Kit. The update is held; the app is unchanged."),
            at("Fold Taskbar", Telaio.Stand.MOVING, "Being updated: its tests are running"),
            queued("Riserva", 2), queued("Dorso", 2), queued("Nodo", 5), queued("Fold Motion", 14),
            at("Cielo", Telaio.Stand.OK, "Has the newest Kit"), at("Fold Widgets", Telaio.Stand.OK, "Has the newest Kit"),
            at("Sveglia", Telaio.Stand.OK, "Has the newest Kit"), at("Abaco", Telaio.Stand.OK, "Has the newest Kit"),
            at("Stemma", Telaio.Stand.OK, "Has the newest Kit"), at("Officina", Telaio.Stand.OK, "Has the newest Kit"),
            at("Schedario", Telaio.Stand.OK, "Has the newest Kit"),
            at("Nastro", Telaio.Stand.OFF, "Has its own parts, so Kit changes don't touch it"))
    }
}
