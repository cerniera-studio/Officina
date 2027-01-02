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

- **Job 30** (for Fold Taskbar; tweak; noted 2027-01-01): Undo in the hold menus. Unpin, Remove from recents and Remove pair stand apart below a line, and for a few seconds after, a small plaque beside the bar puts the thing back exactly where it was. With it: the bar no longer hides for a keyboard that has already gone
- **Job 31** (for Riserva; feature; noted 2027-01-01): Veglia, a vigil. When the phone loses far more charge than usual while folded, Riserva says so the next time you look. If you allow it, it also names the apps that kept running
- **Job 32** (for Collaudo; feature; noted 2027-01-01): Singhiozzo, a hiccup. A walk times frames as well as checking layout, and flags any screen shape that stutters as it scrolls. A slow fold or turn into a shape is said on its own line. Each app times itself, through the Kit, for Collaudo alone
- **Job 34** (for Riserva; tweak; noted 2027-01-01): Trips in plain words. Settings shows the next trip in order (when to leave, when it starts and ends, when you're home), with the drives and the charge at each step, and says whether that is enough
- **Job 35** (for Indagine; feature; noted 2027-01-01; landed 2027-01-02T02:29:06Z): Insegna, a shop sign. Give a company file the client's website once and it is read as evidence the business is real: when the domain was registered, how long the site has been on the web, and whether its footer shows this company's number or another's
- **Job 38** (for Collaudo; fix; noted 2027-01-01): Cornice's home screen walk sometimes stalls on the test emulator and turns main red for no real reason. Find the cause and cure it
- **Job 40** (for Nastro; fix; noted 2027-01-01): The gapless test sometimes turns main red for no real reason, when the test emulator drops sound just as one track runs into the next. It listens to the join again before it fails
- **Job 41** (for Indagine; feature; noted 2027-01-01): Ramo, a branch. A company file shows the UK companies this company controls, as well as those that control it, from Companies House's free list of every person with significant control, matched on the phone. A group can then be walked down as well as up
- **Job 42** (for Indagine; feature; noted 2027-01-01): Insegna opens the client's website inside Indagine, from the sign, a button and every page it read. Keep screenshot saves each one to the company file with its address, time and hash, and the client report prints them. Open in browser stays for a site that refuses
- **Job 43** (for Indagine; tweak; noted 2027-01-01): Screen space used well on every page with two columns, in all four shapes: no column left empty beside a long one, Insegna first
- **Job 44** (for Indagine; feature; noted 2027-01-01): Light, dark or as the phone is set, chosen in Settings. Today it only follows the phone
- **Job 45** (for Riserva; tweak; noted 2027-01-01): Enough charge means enough to last to the next usual charge, on both screens and with the screen off. It was the main-screen time between two charges, which came to 12 minutes
- **Job 49** (for Solco; fix; noted 2027-01-02): Real sand on Deserto, Orma and Sentiero. Sand with a grain and a noticeable texture, every grain lit, in place of build 152's flat surface. A finger presses a furrow that fills again, and the wallpaper opens on its picture, never on blank ground
- **Job 50** (for Fold Taskbar; feature; noted 2027-01-02): No tab. A choice where the bar, once put away, leaves nothing on the screen at all: no sliver to see and no patch that takes the app's touches. It is called back by Android's accessibility shortcut or the Quick Settings tile
- **Job 51** (for Fold Taskbar; tweak; noted 2027-01-02): Open beside the bar works with the bar upright at a side. In his recording Solco and Schedario, already open, kept the window they had at the foot, and the bar lay over them
- **Job 52** (for Fold Taskbar; feature; noted 2027-01-02): Atrio, a home screen of our own, as a one-page trial. Your widgets with one large place, your icons, all apps in categories with hiding and search, and the bar you already use beneath it. Smart Launcher stays installed, and going back to it is one tap
- **Job 53** (for Schedario; tweak; noted 2027-01-02): The folder surfaces are quieter: the same materials with calmer colour and detail, so they read as part of the Cerniera family. Nothing drastic
- **Job 54** (for Schedario; tweak; noted 2027-01-02): The recycle bin stops looking like a real glass and sits closer to the mandate. The dust when it's emptied stays
- **Job 55** (for Cielo; feature; noted 2027-01-02): Indomani, tomorrow. From sunset, Cielo adds one line with tomorrow's daytime weather, in the same words the other apps already share

## Closed

Newest first.

- **Job 39** (for Fold Taskbar; feature; noted 2027-01-01; seen 2027-01-02 in build 313): Isola, an island, a trial. On the cover screen, where the bar never goes, a call, directions or music hang round the camera as one sheet of black glass with a wave of broken tile along its foot. The tile is the gauge: how much of the track is behind you, or how near the next turn is. Nothing live, and it isn't there
- **Job 48** (for Solco; tweak; noted 2027-01-01; seen 2027-01-02 in build 152): Sentiero gains a sky: the raked lines run to a horizon and meet beneath the sun or moon, with the planets where they really stand. Today's touches still press their hollows
- **Job 47** (for Solco; tweak; noted 2027-01-01; seen 2027-01-02 in build 152): Orma gains a sky: today's footprints walk away from you to a horizon, with the sun, moon and planets above it where they really stand
- **Job 46** (for Solco; tweak; noted 2027-01-01; seen 2027-01-02 in build 152): Deserto loses its grain: a smooth dune under a real sky, as in the seven Deserto pictures. The sun, moon and planets share that one sky, each where it really stands, and never land on the sand
- **Job 33** (for Schedario; feature; noted 2027-01-01; seen 2027-01-02 in build 53): Home's wave stops repeating the folders above it. It shows when the phone filled up instead, a swell for each month at its true size, and a tap opens that month's files. Its pill frame goes, and the percentages move onto the folders
- **Job 36** (for Schedario; feature; noted 2027-01-01; seen 2027-01-02 in build 53): Make room moves into the side rail in place of Storage, and its page becomes only about freeing space, adapted from and improving on Samsung's Manage storage: a panel for each thing that could go, showing the files themselves and what each would give back
- **Job 37** (for Schedario; tweak; noted 2027-01-01; seen 2027-01-02 in build 53): The gold S at the top of the main screen's side rail goes
- **Job 29** (for Fold Taskbar; feature; noted 2026-12-31; seen 2027-01-02 in build 313): Open above the bar, a trial. Hold an app, choose it, and the app opens in a window that stops just short of the bar, so nothing sits under it. If Samsung's title strip or the resizing spoils it, it goes, and the bar keeps moving aside as it does today
- **Job 28** (for Fold Motion; feature; noted 2026-12-31; seen 2027-01-02 in build 198): Ritorno, the return. The close finishes on a locked cover too: the light that drained into the hinge crosses the lock screen, through the access already given for Chiavistello. Diagnostics counts how often the cover locks on a fold
- **Job 26** (for Schedario; feature; noted 2026-12-31; seen 2027-01-01 in build 43): Volume and brightness controls while viewing, watching or listening
- **Job 25** (for Schedario; feature; noted 2026-12-31; seen 2027-01-01 in build 43): Bulk rename: many files in one go, with the new names shown before anything changes
- **Job 24** (for Schedario; feature; noted 2026-12-31; seen 2027-01-01 in build 43): Choosing several files or folders at once, easy to find and quick to do
- **Job 27** (for Schedario; tweak; noted 2026-12-31; seen 2027-01-01 in build 43): The bin keeps its own place but looks modern and finely made, not dated
- **Job 23** (for Schedario; feature; noted 2026-12-31; seen 2027-01-01 in build 43): The look and the home screen, rethought to the standard of the family's best: clearer and more fluid, folder names and sizes that look made rather than an afterthought, and a lower half whose purpose is understood at a glance
- **Job 22** (for Officina; tweak; noted 2026-12-30; back 2026-12-31T01:04:26Z from build 110; seen 2026-12-31 in build 112): The page in the order it is needed: the rack first with Giro at its head, then Commessa, Telaio, the Workshop and Settings. On the rack, apps that need something keep their full detail at the top and the rest take one line each (lamp, name, build, checks left). Telaio is one line while every app is up to date, and opens out when one is updating, waiting or stuck. Sveglia's lamp, squashed out of sight on Telaio's last row, shows again. Not right in build 110: Giro itself shouldn't be at the head of the Rack. The apps should be at the top, followed by Giro
- **Job 8** (for Fold Motion; tweak; noted 2026-12-27; back 2026-12-29T00:11:40Z from build 189; dropped 2026-12-31): The page sometimes shows for a moment before the opening plays. The main screen should be black from its first instant, on every style. Not right in build 189: Still see some of the content before the animation
- **Job 21** (for Schedario; tweak; noted 2026-12-28; seen 2026-12-29 in build 32): The bin stands on its own, apart from the folders and always in the same place, rather than as the last line of the list. A carried file can be dropped on it from anywhere
- **Job 20** (for Schedario; feature; noted 2026-12-28; seen 2026-12-29 in build 32): Categories brought forward: photos, films, music, documents, downloads and install files from the home screen, and a place to look through what could be cleared (large, old, copies, screenshots)
- **Job 17** (for Schedario; feature; noted 2026-12-28; seen 2026-12-29 in build 32): Options once a picture is open, as Samsung's and Solid Explorer's viewers offer
- **Job 16** (for Schedario; tweak; noted 2026-12-28; seen 2026-12-29 in build 32): The free space also says what it means in documents, films and music, not only photos
- **Job 13** (for Schedario; tweak; noted 2026-12-28; seen 2026-12-29 in build 32): The menu for a file or folder shows while it is still held, not when the finger lifts, and stays once it does. A carried file can also go up one folder at the panel's outer edge
- **Job 15** (for Schedario; feature; noted 2026-12-28; seen 2026-12-29 in build 32): A home screen that welcomes, more prominent than the present first page
- **Job 19** (for Schedario; feature; noted 2026-12-28; seen 2026-12-29 in build 32): Files and folders grouped under headings that follow the sort: letters by name, months by date, bands by size, and by kind. Small groups share a row, so no holes are left
- **Job 14** (for Schedario; feature; noted 2026-12-28; seen 2026-12-29 in build 32): A scroll handle for long folders
- **Job 11** (for Schedario; tweak; noted 2026-12-28; seen 2026-12-29 in build 32): Something to show progress whenever a move, copy or delete takes a while, above all when emptying or deleting from the bin, which shows nothing today
- **Job 12** (for Schedario; tweak; noted 2026-12-28; seen 2026-12-29 in build 32): The folders' lines run level. They slant today, which looks unfinished
- **Job 10** (for Schedario; tweak; noted 2026-12-28; seen 2026-12-29 in build 32): The look leans Bauhaus: clear, straight and quiet, with Gaudí and Alfa Romeo as elements rather than the lead. Interactivity, fluid movement and the finishes stay
- **Job 7** (for Fold Taskbar; tweak; noted 2026-12-27; seen 2026-12-29 in build 269): Easier to hit, from the audit against Fitts's Law: every touch area on the bar, the grip, Spia's lamps, the collapsed tab, the hold menus and Stallo's plaque at least 48 dp; the grip's six dots drawn apart; the grid button in line with the icons
- **Job 18** (for Fold Taskbar; feature; noted 2026-12-28; seen 2026-12-29 in build 269): Cortesia, a courtesy. When the bar would cover one of an app's buttons, it slides along the edge or shrinks to its thin line. It reads where an app's buttons sit, but never their words
- **Job 9** (for Fold Taskbar; feature; noted 2026-12-27; seen 2026-12-29 in build 269): Search in the All apps grid. A field on the grid's edge nearest the bar; tap it and type, the matches draw together above the keyboard, and Enter opens the first
- **Job 2** (for Abaco; tweak; noted 2026-12-27; seen 2026-12-28 in build 62): The Play audit's fixes (Google AI Studio, build 38): no crash on huge powers, exponents typed into the converter or a zero rate; 1 ÷ 3 = then × 3 = gives 1; Share and Clear kept apart from the tape's top line; dark bar icons and deeper inks in Light mode; TalkBack moves key by key and names every key; larger text fits; the Kit's family parts out of the Play build; Privacy policy in Settings
- **Job 1** (for Fold Motion; feature; noted 2026-12-26; back 2026-12-26T19:01:32Z from build 177; landed 2026-12-26T19:12:37Z; seen 2026-12-28 in build 189): Chiavistello, the latch. When you open the phone onto the lock screen, the opening plays there too, as brief as ever and without touching the lock, over the clock through Accessibility access. Not right in build 177: Doesn't seem to work
- **Job 6** (for Indagine; feature; noted 2026-12-27; dropped 2026-12-27): Vigilanza. Logged by mistake: undecided, so it is in the holding basket
- **Job 5** (for Riserva; feature; noted 2026-12-27; dropped 2026-12-27): Trasferta. Logged by mistake: undecided, so it is in the holding basket
- **Job 4** (for Fold Widgets; feature; noted 2026-12-27; dropped 2026-12-27): Tribuna, with the Kit. Logged by mistake: undecided, so it is in the holding basket
- **Job 3** (for Nodo; feature; noted 2026-12-27; dropped 2026-12-27): Proroga. Logged by mistake: undecided, so it is in the holding basket
