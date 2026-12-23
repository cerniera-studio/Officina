#!/usr/bin/env bash
# Avaria on the emulator (23 Dec 2026), with its demonstration fault: in every shape of the Fold the bench
# opens on the check that failed, with since when, elsewhere, Tagliando and both buttons in view.
PKG=com.cerniera.officina
source tools/emu.sh
fail=0
bad() { echo "::error::Avaria: $1" | tee -a shapes.txt; fail=1; }
start() { adb shell am force-stop $PKG; adb shell run-as $PKG rm -f files/layout.json; adb shell am start -W -n $PKG/.MainActivity --es avaria "$1" >/dev/null; sleep 10; }
read_glass() {  # what is on the glass, into ui.xml, waiting a little for the words given
  # A dump that fails leaves the last one behind, so that goes first; and it is asked for again
  for try in 1 2 3 4; do
    adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml 2>/dev/null | sed 's/\xc2\xa0/ /g; s/&#160;/ /g' > ui.xml
    grep -qF "$1" ui.xml && return; sleep 2
  done
}
see() {  # name, then the words that must be on the glass
  local name=$1; shift
  read_glass "$1"
  for w in "$@"; do grep -qF "$w" ui.xml || bad "$name: \"$w\" isn't in view"; done
}
# In the wide panes, from the layout the app records: each part inside the glass and clear of the bars
placed() {
  json=$(adb shell run-as $PKG cat files/layout.json 2>/dev/null)
  python3 - "$1" "$json" "$2" <<'PY' | tee -a shapes.txt
import sys, json
name, raw, want = sys.argv[1:4]
try: d = json.loads(raw)
except Exception: print(f"::error::Avaria, {name}: no layout recorded"); sys.exit(0)
vw, vh = d["view"]; il, it, ir, ib = d["insets"]; ox, oy = d["origin"]
bad = [] if d["wide"] else ["two panes expected"]
for k in want.split(","):
    if k not in d["parts"]: bad.append(f"{k} missing"); continue
    l, t, r, b = d["parts"][k]; l -= ox; r -= ox; t -= oy; b -= oy
    if l < il or t < it or r > vw - ir or b > vh - ib: bad.append(f"{k} at {[l, t, r, b]} leaves the view {vw}x{vh}")
print((f"::error::Avaria, {name}: " + "; ".join(bad)) if bad else f"::notice::Avaria, {name}: the fault in view, beside the rack")
PY
}
adb shell settings put system accelerometer_rotation 0
for s in "cover-portrait 823x1920 320 0" "cover-landscape 823x1920 320 1" "main-portrait 1503x1568 280 0" "main-landscape 1503x1568 280 1"; do
  set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; sleep 3
  for night in no yes; do
    adb shell cmd uimode night $night; start preview
    adb exec-out screencap -p > "shot-avaria-$1$([ $night = yes ] && echo -night).png"
  done
  case $1 in
    cover-portrait) see "$1" "Emulator walk" "Riscontro: gone should be" "Last green: build 42" "Passed on the same code in build 52" "Holding back build 53" "Copy for Claude" "Open run" ;;
    # The turned cover is short: the fault itself is in view, the buttons may need a touch of scrolling
    cover-landscape) placed "$1" avaria-line ;;
    *) placed "$1" avaria-line,avaria-copy,avaria-open ;;
  esac
done
adb shell cmd uimode night no
# The morning line above the rack, with the app held back, and the lamps down the rack
adb shell settings put system user_rotation 0; adb shell wm size 823x1920; adb shell wm density 320; sleep 3
adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity --es tagliando preview >/dev/null; sleep 10
for i in 1 2 3 4 5; do read_glass "THE RACK"; grep -qF "Held back, main rosso: Esempio" ui.xml && break; adb shell input swipe 400 1500 400 700 500; sleep 2; done
grep -qF "Held back, main rosso: Esempio" ui.xml || bad "the morning line doesn't name the held app"
adb shell input swipe 400 1200 400 700 500; sleep 2; adb exec-out screencap -p > shot-avaria-rack.png
adb shell settings put system user_rotation 0; adb shell wm size 823x1920; adb shell wm density 320; sleep 3
start never; adb exec-out screencap -p > shot-avaria-never.png
see "never started" "Never started" "GitHub refused to start it" "made no app to install"
start preview; tap_text "Copy for Claude"; sleep 1; adb exec-out screencap -p > shot-avaria-copied.png
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
grep -q "::error::Avaria" shapes.txt 2>/dev/null && fail=1
exit $fail
