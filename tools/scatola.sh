#!/usr/bin/env bash
# Scatola nera (1 Jan 2027). scatola.sh real: Officina itself is made to fall in three ways (a native fault, a
# freeze, a crash) and must have each on record, once, with its build and its trace, and show the last; no other app
# may read them; and another app's black box is read across (Nastro's newest build, when it has one).
# scatola.sh shapes: the rack and the bench with invented closings, in every shape of the Fold, day and night.
PKG=com.cerniera.officina
source tools/emu.sh
OUT=scatola.txt; : > $OUT
fail=0; tag=${2:-shot-}
bad() { echo "::error::Scatola nera: $1" | tee -a $OUT shapes.txt; fail=1; }
good() { echo "::notice::Scatola nera: $1" | tee -a $OUT shapes.txt; }
pic() { adb exec-out screencap -p > "${tag}scatola-$1.png"; }
glass() {  # the glass into ui.xml, waiting a little for the words given
  for _ in 1 2 3 4 5; do
    adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml 2>/dev/null | sed 's/\xc2\xa0/ /g; s/&#160;/ /g; s/&apos;/'"'"'/g; s/&#39;/'"'"'/g' > ui.xml
    grep -qF "$1" ui.xml && return 0; sleep 2
  done; return 1
}
see() { local n=$1; shift; glass "$1"; for w in "$@"; do grep -qF "$w" ui.xml || bad "$n: \"$w\" isn't in view"; done; }
pid() { adb shell pidof "$1" | tr -d '\r' | awk '{print $1}'; }
gone() {  # package, old pid, seconds: waits until that process has ended
  for _ in $(seq "$3"); do [ "$(pid "$1")" != "$2" ] && return 0; sleep 1; done; return 1
}
open_app() { adb shell am start -W -n $PKG/.MainActivity "$@" >/dev/null; }
records() { adb shell "run-as $PKG sh -c 'for f in no_backup/scatola/*.txt; do echo @@@; cat \$f; echo; done'" 2>/dev/null | tr -d '\r'; }

real() {
  adb shell settings put global hide_error_dialogs 1
  adb shell settings put system user_rotation 0; adb shell wm size 823x1920; adb shell wm density 320; sleep 3
  adb shell am force-stop $PKG; adb shell run-as $PKG rm -rf no_backup/scatola files/crash.txt
  # A native fault
  open_app; sleep 8; p=$(pid $PKG)
  adb shell run-as $PKG kill -SEGV "$p" || adb shell su 0 kill -SEGV "$p"
  gone $PKG "$p" 30 || bad "the native fault never closed it"; sleep 4
  # A freeze: the main thread held for a minute, and a finger on the glass. Started afresh: a page already open is
  # only brought forward, and never told
  adb shell am force-stop $PKG; open_app --es scatola hang; sleep 7; p=$(pid $PKG)
  for _ in 1 2 3; do adb shell input tap 400 900 & sleep 1; done
  gone $PKG "$p" 55 || bad "the freeze never closed it"; sleep 4
  # A crash
  adb shell am force-stop $PKG; open_app; sleep 8; p=$(pid $PKG)
  adb shell am crash $PKG; gone $PKG "$p" 20 || bad "the crash never closed it"; sleep 3
  adb shell run-as $PKG rm -f files/crash.txt   # the Kit's own report would stand before the page
  adb shell am force-stop $PKG; open_app --es scatola $PKG; sleep 8
  see "its own bench" "Crashed" "CrashedByAdbException" "Copy for Claude" "Put away"; pic real
  records > scatola-records.txt; cat scatola-records.txt
  want=$(adb shell dumpsys package $PKG | grep -o 'versionCode=[0-9]*' | head -1 | cut -d= -f2)
  python3 - "$want" <<'PY' | tee -a $OUT shapes.txt
import sys
want = sys.argv[1]; got = {}
for r in open("scatola-records.txt").read().split("@@@")[1:]:
    head, _, trace = r.strip("\n").partition("\n\n"); h = dict(l.split("=", 1) for l in head.splitlines() if "=" in l)
    got.setdefault(h["kind"], []).append((h, trace))
bad = []
for k in ("FAULT", "FREEZE", "CRASH"):
    n = len(got.get(k, []))
    if n != 1: bad.append(f"{n} records of a {k.lower()}, not one"); continue
    h, t = got[k][0]
    if h["build"] != want: bad.append(f"the {k.lower()} says build {h['build'] or 'unknown'}, not {want}")
    if h["screen"] != "cover upright": bad.append(f"the {k.lower()} was held {h['screen'] or 'unknown'}")
    need = {"FAULT": ("SIGSEGV", "#00 pc", "Thread: "), "FREEZE": ('"main"', "MainActivity.kt"), "CRASH": ("CrashedByAdbException",)}[k]
    for w in need:
        if w not in t: bad.append(f"the {k.lower()}'s trace lacks {w}: {t[:300]!r}")
if set(got) - {"FAULT", "FREEZE", "CRASH"}: bad.append(f"unexpected: {sorted(got)}")
print("::error::Scatola nera: " + "; ".join(bad).replace("\n", " ") if bad else f"::notice::Scatola nera: a native fault, a freeze and a crash each on record once, build {want}, with their traces")
PY
  # Ordinary exits add nothing
  n=$(records | grep -c '^kind='); adb shell am force-stop $PKG; open_app; sleep 9; [ "$(records | grep -c '^kind=')" = "$n" ] || bad "an ordinary stop was recorded"
  # Nobody else may read them
  adb shell content query --uri content://$PKG.scatola/closings > stranger.txt 2>&1
  { grep -q "Shared only with Officina" stranger.txt && ! grep -q "said=" stranger.txt; } || bad "another app could read the box: $(head -c 200 stranger.txt)"
  neighbour
  adb shell wm size reset; adb shell wm density reset
}

neighbour() {  # another app's black box, read by Officina across the phone
  local n=com.fergusonconsultancy.nastro url
  url=$(gh api "repos/cerniera-studio/Nastro/releases?per_page=5" --jq '[.[].assets[] | select(.name=="Nastro.apk")][0].browser_download_url' 2>/dev/null)
  [ -n "$url" ] && curl -sfL -o neighbour.apk "$url" && adb install -r -g neighbour.apk >/dev/null 2>&1 || { echo "::warning::Scatola nera: no neighbour to read"; return; }
  adb shell dumpsys package $n | grep -q "$n.scatola" || { echo "::warning::Scatola nera: Nastro's newest build has no black box yet"; return; }
  adb shell monkey -p $n -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 8; local p=$(pid $n)
  adb shell am crash $n; gone $n "$p" 20 || bad "the neighbour never closed"; sleep 2
  adb shell am force-stop $PKG; open_app --es scatola $n; sleep 10
  see "a neighbour's bench" "Nastro" "Crashed" "CrashedByAdbException"; pic neighbour
  [ $fail = 0 ] && good "Nastro's black box read from Officina"
}

placed() {  # in the wide panes: each part inside the glass and clear of the bars
  adb shell run-as $PKG cat files/layout.json > scatola-layout.json 2>/dev/null
  python3 - "$1" "$2" <<'PY' | tee -a $OUT shapes.txt
import sys, json
name, want = sys.argv[1:3]
try: d = json.load(open("scatola-layout.json"))
except Exception: print(f"::error::Scatola nera, {name}: no layout recorded"); sys.exit(0)
vw, vh = d["view"]; il, it, ir, ib = d["insets"]; ox, oy = d["origin"]; bad = [] if d["wide"] else ["two panes expected"]
for k in want.split(","):
    if k not in d["parts"]: bad.append(f"{k} missing"); continue
    l, t, r, b = d["parts"][k]; l -= ox; r -= ox; t -= oy; b -= oy
    if l < il or t < it or r > vw - ir or b > vh - ib: bad.append(f"{k} at {[l, t, r, b]} leaves the view {vw}x{vh}")
print((f"::error::Scatola nera, {name}: " + "; ".join(bad)) if bad else f"::notice::Scatola nera, {name}: what happened in view, beside the rack")
PY
}

shapes() {
  adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow; adb shell settings put system accelerometer_rotation 0
  demo() { adb shell am force-stop $PKG; adb shell run-as $PKG rm -f files/layout.json; open_app --es scatola "$1"; sleep 9; }
  for s in "cover-portrait 823x1920 320 0" "cover-landscape 823x1920 320 1" "main-portrait 1503x1568 280 0" "main-landscape 1503x1568 280 1"; do
    set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; sleep 3
    for night in no yes; do
      adb shell cmd uimode night $night; n=$([ $night = yes ] && echo -night)
      demo freeze; pic "$1$n"
      [ $night = yes ] && continue
      case $1 in
        cover-portrait) see "$1" "Froze" "cover screen upright" "Didn't answer a touch in time, at Store.kt:31" "Build 114. The phone has build 115 now" "Twice before" "Copy for Claude" "Put away" ;;
        cover-landscape) placed "$1" scatola-why ;;   # short: the buttons may need a touch of scrolling
        *) placed "$1" scatola-why,scatola-copy,scatola-away ;;
      esac
    done
    demo preview; pic "rack-$1-night"
  done
  # The rack upright on the cover: the three stand first, in amber; an old one doesn't
  adb shell cmd uimode night no; adb shell settings put system user_rotation 0; adb shell wm size 823x1920; adb shell wm density 320; sleep 3
  demo preview; adb shell input swipe 400 1300 400 700 800; sleep 2; pic rack
  see "the rack" "Crashed " "Froze " "Closed on a native fault "
  # Copied, put away, and brought back
  demo crash; tap_text "Copy for Claude"; sleep 1; pic copied
  demo crash; tap_text "Put away"; sleep 3; see "put away" "Scatola nera" "Show"; grep -qF "Put away" ui.xml && bad "it is still at the head of the bench"; pic away
  tap_text "Show  ›"; sleep 3; see "brought back" "The thread was already tied" "Put away"
  adb shell settings put system font_scale 1.3; sleep 2; demo freeze; pic large-text; adb shell settings put system font_scale 1.0
  adb shell wm size reset; adb shell wm density reset; sleep 2
  crashed && bad "Officina crashed on the demonstration"
}

case $1 in real) real ;; shapes) shapes ;; *) shapes; real ;; esac
grep -q "::error::" $OUT && fail=1
exit $fail
