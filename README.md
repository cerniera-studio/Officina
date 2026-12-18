# Officina

*Workshop, where the car goes to be made right.* The Cerniera studio's workshop on the phone: every app's latest build and the lamp of its last run, one tap to install, and the list of things still to see on the Fold, ticked as you test. A Cerniera app, built to the Bellezza Necessaria mandate on the shared Kit.

## What it does

- **The Workshop.** Where every app stands, worked out rather than kept by hand: **Building** while its newest build is on a branch or a pull request is open (pull requests are read only with a token), **Polish** once it is on main with lines still to see on the Fold, **Shipped** when nothing is left to see. The **Holding basket** is the undecided ideas in [`BASKET.md`](BASKET.md). **Waiting to start** (18 Dec 2026) is the ideas sent into development that nothing in their app's repo names yet, each with a ready message to paste into Claude. Tap a stage for each app and the reason it is there; tap an app for its bench. Retired apps have no stage and are never shown. Rules in `Stages.kt`, tested by `StagesTest`.
- **The Bottega board** (github.com/orgs/cerniera-studio/projects/4) is moved by the same rules: `tools/bottega.py`, run every two hours by the *Bottega board* workflow, gives each app one draft card named after it and sets its Status; basket ideas get cards in Holding basket; retired apps go to Retired. Issue cards are left to GitHub's own board workflows. It needs the `BOTTEGA_TOKEN` secret (a token that can write the org's Projects); without it the workflow only notes that it skipped. Run it by hand with *dry run* on to see what it would change. The board's FOLD_CHECKS count is the repo's file, so ticks not yet saved from the phone still count there.
- **The rack.** Every public app repo in cerniera-studio that publishes an APK, newest build first. Each carries the lamp of its last workflow run (green passed, amber running, rosso failed), the newest build and where it came from ("main", or "branch …, not on main" in amber with main's newest build beneath it), what the phone has, and how many checks are still to see. A build you haven't opened carries a champagne dot. Retired apps and archived repos are left off the rack altogether.
- **Install.** Fetches the release's APK and hands it to Android's PackageInstaller. Android asks once before Officina may install apps; after that, updates to apps Officina installed itself go through without a prompt where Android allows it. The first update of each app installed some other way still asks. Every build of an app is signed with its repo's own key, so installs are updates and keep settings.
- **Tagliando.** While the Fold is charging, idle and on Wi-Fi (an Android job, looked at every four hours while those hold), Officina installs each app's newest green build from main: only releases from main whose *Build APK* run on main passed, only for apps already on the phone, and only a build number higher than the phone's. Branch builds and older builds are never installed. Sveglia is skipped while an alarm is due within two hours (it re-arms its alarms after an update), and Officina updates itself last. If Android wants a confirmation, the install is let go and the app waits for a tap. The next morning one line above the rack names what was updated, for 20 hours; Settings holds the switch and the last pass in full. Rules in `Tagliando.kt`, tested by `TagliandoTest`. adb hooks: `--es tagliando now` (a pass straight away) and `--es tagliando preview` (a demonstration line).
- **The bench.** Each app's builds (newest, and latest on main if different), the last run, release notes, the checklist, and the emulator's screenshots from the newest build.
- **Still to see on the Fold.** Each repo can keep a `FOLD_CHECKS.md`:

  ```
  ## Heading
  - [ ] something to check on the phone
  - [x] something already seen
  ```

  Tick items as you see them. **Share the report** sends plain words (paste them into a chat). With a token, **Save ticks to GitHub** writes them back into the file on main.

- **Walked on the Fold.** When Collaudo walks an app on the phone, the app's bench shows the build walked and how each shape fared, and the checklist lines under a heading containing "Shapes" that name only shapes the walk found clean are ticked (marked "Ticked by Collaudo"; untick any by hand). Only the build that was walked is ticked, once per walk. Collaudo's broadcast is kept only when Android says it came from Collaudo (Android 14+).

## GitHub

Read through the REST API, with every answer kept and asked for again conditionally, so unchanged answers don't count against the hourly limit (60 an hour without a token, 5,000 with one). A token is optional: a fine-grained token for cerniera-studio with read access to Actions, Contents and Pull requests (and write to Contents to save ticks). It lives in Settings at the foot of the page; tap the pill at the top to read the studio again. It is encrypted with a key held in Android's keystore. Indagine is private and stays out.

## Get the APK

Every build on main is published as a release with `Officina.apk`; branch builds are pre-releases. After the first install, Officina can update itself.
