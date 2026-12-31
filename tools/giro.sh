#!/usr/bin/env bash
# Giro on the emulator (19 Dec 2026), with its demonstration round: a check in every shape of the Fold with
# all three answers in view, an answer given, Not right with its words, the report at the end, the round
# turning with the phone, and Back closing a sheet, then the round, then Officina.
PKG=com.cerniera.officina
source tools/emu.sh
fail=0
bad() { echo "::error::Giro: $1" | tee -a shapes.txt; fail=1; }
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml; }
has() { ui | grep -qF "$1" || bad "$2"; }
hold() { adb shell wm size "$1"; adb shell wm density "$2"; adb shell settings put system user_rotation "$3"; sleep 3; }
start() { adb shell am force-stop $PKG; adb shell run-as $PKG rm -f files/giro.json; adb shell am start -W -n $PKG/.MainActivity --es giro "$1" >/dev/null; sleep 6; }

# In view: every named part inside the window, clear of the bars, and the buttons tall enough to tap
inview() {
  json=$(adb shell run-as $PKG cat files/giro.json 2>/dev/null)
  python3 - "$1" "$json" "$2" <<'PY' | tee -a shapes.txt
import sys, json
name, raw, want = sys.argv[1:4]
try: d = json.loads(raw)
except Exception: print(f"::error::Giro, {name}: no layout recorded"); sys.exit(0)
vw, vh = d["view"]; il, it, ir, ib = d["insets"]; ox, oy = d["origin"]
bad = []
for k in want.split(","):
    if k not in d["parts"]: bad.append(f"{k} missing"); continue
    l, t, r, b = d["parts"][k]; l -= ox; r -= ox; t -= oy; b -= oy
    if l < il or t < it or r > vw - ir or b > vh - ib: bad.append(f"{k} at {[l, t, r, b]} leaves the view {vw}x{vh}")
print((f"::error::Giro, {name}: " + "; ".join(bad)) if bad else f"::notice::Giro, {name}: the check and its answers in view")
PY
}

adb shell settings put system accelerometer_rotation 0
# The emulator says it is charging; off the charger, the first check is the newest build's
adb shell dumpsys battery unplug; adb shell dumpsys battery set level 80
for s in "cover-portrait 823x1920 320 0" "cover-landscape 823x1920 320 1" "main-portrait 1503x1568 280 0" "main-landscape 1503x1568 280 1"; do
  set -- $s; hold "$2" "$3" "$4"
  start fresh; adb exec-out screencap -p > "shot-giro-$1.png"; inview "$1" giro-name,giro-seen,giro-wrong,giro-later,giro-open
  start nearly; adb exec-out screencap -p > "shot-giro-$1-nearly.png"; inview "$1, nine answered" giro-name,giro-seen,giro-wrong,giro-later
  tap_text "Later"; sleep 2; adb exec-out screencap -p > "shot-giro-$1-done.png"
  has "The lap is done" "$1: the tenth answer didn't end the round"
  inview "$1, done" giro-copy
done

# At night
adb shell cmd uimode night yes
for s in "cover-portrait 823x1920 320 0" "main-portrait 1503x1568 280 0" "main-landscape 1503x1568 280 1"; do
  set -- $s; hold "$2" "$3" "$4"; start nearly; adb exec-out screencap -p > "shot-giro-night-$1.png"
done
adb shell cmd uimode night no

# The round turns with the phone: upright it asks for a cover-upright line, turned it must not
hold 823x1920 320 0; start fresh
has "Cover upright: the tape" "the first check on the upright cover isn't the one for it"
adb shell settings put system user_rotation 1; sleep 4
ui | grep -qF "Cover upright: the tape" && bad "turned, it still asks for a cover-upright check"
has "Cover turned: tape and sum" "turned, it doesn't ask for the cover-turned check"
adb shell settings put system user_rotation 0; sleep 4

# Plugged in, what can only be seen on the charger comes first
adb shell dumpsys battery set ac 1; sleep 1; start fresh
has "Plug in with Riserva open" "on the charger, the charging check didn't come first"
adb exec-out screencap -p > shot-giro-charging.png
adb shell dumpsys battery unplug; sleep 1; start fresh

# Seen moves on; Undo brings it back
tap_text "Seen"; sleep 2
ui | grep -qF "Cover upright: the tape" && bad "Seen didn't move on"
tap_text "Undo"; sleep 2
has "Cover upright: the tape" "Undo didn't bring the check back"

# Not right asks for words, and keeps them
tap_text "Not right"; sleep 3; adb exec-out screencap -p > shot-giro-words.png
adb shell input keyevent KEYCODE_BACK; sleep 1; ui | grep -qF "What was wrong?" && { adb shell input keyevent KEYCODE_BACK; sleep 2; }
ui | grep -qF "What was wrong?" && bad "Back didn't close the sheet"
has "Cover upright: the tape" "Back left the round instead of closing the sheet"
tap_text "Not right"; sleep 3; adb shell input text "clipped"; sleep 1; tap_text "Keep"; sleep 2
ui | grep -qF "Cover upright: the tape" && bad "Not right didn't move on"
adb shell run-as $PKG cat shared_prefs/officina_giro_demo.xml | grep -q "lipped" || bad "the words weren't kept"

# Back leaves the round for the rack, and only then Officina
adb shell input keyevent KEYCODE_BACK; sleep 3
has "THE RACK" "Back didn't return from the round to Officina"
reach "Giro"; adb exec-out screencap -p > shot-giro-row.png
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell dumpsys window | grep mCurrentFocus | grep -q $PKG && bad "Back on the rack didn't leave Officina"

adb shell dumpsys battery reset
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
grep -q "::error::Giro" shapes.txt 2>/dev/null && fail=1
exit $fail
