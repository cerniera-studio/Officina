# Commessa

*A workshop's job order.* Every tweak or feature Mechack has decided he wants in an app that already exists, one job to a line. Officina reads this file and works out where each job stands. Ideas he is still undecided on belong in [`BASKET.md`](BASKET.md), not here.

**This repo is public, so this file is too.** Never write a client's name, case detail, key or password in a job, Indagine's included.

One line per job, under **Open**: `- **Job 12** (for Cielo; tweak; noted YYYY-MM-DD): what is wanted`. Take the next number after the highest anywhere in this file, closed jobs included, and never use one twice. `tweak` puts right or refines what is there; `feature` adds something new.

**Name the work after the job,** and Officina moves it along by itself:

- **Noted:** nothing in the app's repo names it yet.
- **In hand:** a branch (`job-12`) or an open pull request (`Job 12: …`, or `Jobs 12, 14 and 15: …`) names it.
- **On your Fold:** it is on the app's main, by a merged pull request or a commit naming it, and waits for Mechack to look.

Mechack answers **Seen** or **Not right** in Officina. Not right adds `; back <time> from build N` to the bracket and his words to the line, and the job is Noted again; do its second round on a branch named `job-12-2` (then `-3`). Seen, or dropped, moves the line to **Closed** with the day. A job is its own check, so it doesn't also need a line in the app's FOLD_CHECKS.md. `; landed <time>` records work that reached main under another name.

Change this file on main directly, one job at a time, as Officina does: a change to it alone builds nothing. Start the commit message with `Commessa:`.

## Open

- **Job 1** (for Fold Motion; feature; noted 2026-12-26; back 2026-12-26T19:01:32Z from build 177; landed 2026-12-26T19:12:37Z): Chiavistello, the latch. When you open the phone onto the lock screen, the opening plays there too, as brief as ever and without touching the lock, over the clock through Accessibility access. Not right in build 177: Doesn't seem to work
- **Job 2** (for Abaco; tweak; noted 2026-12-27): The Play audit's fixes (Google AI Studio, build 38): no crash on huge powers, exponents typed into the converter or a zero rate; 1 ÷ 3 = then × 3 = gives 1; Share and Clear kept apart from the tape's top line; dark bar icons and deeper inks in Light mode; TalkBack moves key by key and names every key; larger text fits; the Kit's family parts out of the Play build; Privacy policy in Settings
- **Job 3** (for Nodo; feature; noted 2026-12-27): Proroga. When a knot comes due, the notification's third button is the Later that fits: When home if you're out and home is set, Tomorrow 09:00 after 20:00, otherwise 1 hour. Later inside Nodo offers When home too
- **Job 4** (for Fold Widgets; feature; noted 2026-12-27): Tribuna, with the Kit. Events from calendars you only follow (fixtures, holidays) never trigger Partenza's leave-by, Momento's leaving soon or Cielo's weather at the event's place
- **Job 5** (for Riserva; feature; noted 2026-12-27): Trasferta. When the next diary event with a place keeps you out past your usual charge and the battery won't last, Riserva says so hours ahead, with the top-up that fixes it
- **Job 6** (for Indagine; feature; noted 2026-12-27): Vigilanza. Checks HMRC's register of businesses supervised for money laundering, and its suspension and penalty lists, for companies in sectors that must be supervised

## Closed

Newest first.
