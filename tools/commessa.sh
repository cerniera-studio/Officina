#!/usr/bin/env bash
# Commessa on the emulator (26 Dec 2026), with a job in every standing: in every shape of the Fold, day and
# night, the board comes whole on to the glass; then its list, a job to answer, a job to start, and a new one
# with the keyboard up. The demonstration saves nothing.
PKG=com.cerniera.officina
source tools/emu.sh
fail=0
bad() { echo "::error::Commessa: $1" | tee -a shapes.txt; fail=1; }
glass() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | sed "s/&apos;/'/g"; }
start() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es commessa "$1" >/dev/null; sleep 9; }
see() {  # name, then the words that must be on the glass
  local name=$1 seen; shift
  for try in 1 2 3 4; do seen="$(glass)"; local all=1; for w in "$@"; do echo "$seen" | grep -qF "$w" || all=0; done; [ $all = 1 ] && break; sleep 2; done
  for w in "$@"; do echo "$seen" | grep -qF "$w" || bad "$name: \"$w\" isn't in view"; done
}

# The sheet itself on the glass with the keyboard up, looked at over and over (tools/look.py)
risen() { python3 tools/look.py "Commessa, $1" 5 "shot-look.png" | tee -a shapes.txt; [ "${PIPESTATUS[0]}" = 0 ] || fail=1; }

# Android 13's emulator home screen takes the keyboard from the app in front (see tools/keys.sh): put away for this
adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher; sleep 3

# The words typed, in view with Save. Where Android can't list the glass at all because the emulator's window
# won't settle (the main screen upright), that is said, and the sheet itself must still stand there
typed() {
  local seen
  for try in 1 2 3 4; do seen="$(glass)"; [ -n "$seen" ] && break; sleep 2; done
  if [ -z "$seen" ]; then echo "::notice::Commessa: $1, the words couldn't be listed; checked by the sheet, and see its picture" | tee -a shapes.txt; risen "$1, typing"; return; fi
  for w in "clipped" "Save"; do echo "$seen" | grep -qF "$w" || bad "$1, typing: \"$w\" isn't in view"; done
}

adb shell settings put system accelerometer_rotation 0
adb shell settings put global hide_error_dialogs 1
for s in "cover-portrait 823x1920 320 0 400 1500 900" "cover-landscape 823x1920 320 1 400 700 350" "main-portrait 1503x1568 280 0 350 1300 800" "main-landscape 1503x1568 280 1 350 1300 800"; do
  set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 3
  for night in no yes; do
    adb shell cmd uimode night $night; start preview
    seen=""
    for i in $(seq 30); do   # past the rack, which leads the page
      seen="$(glass)"
      # The key along the foot is in view, so the board above it is on the glass
      echo "$seen" | grep -qF 'text="Ready to look at"' && break
      adb shell input swipe "$5" "$6" "$5" "$7" 700; sleep 2
    done
    adb exec-out screencap -p > "shot-commessa-$1$([ $night = yes ] && echo -night).png"
    for w in "Noted: 6 jobs. Job 17, Nastro" "In hand: 1 job. Job 19, Abaco" "On your Fold: 2 jobs. Job 16, Sveglia, ready to look at" "Sent back"; do
      echo "$seen" | grep -qF "$w" || bad "$1, night $night: \"$w\" never came into view"
    done
  done
  adb shell cmd uimode night no
  start list; adb exec-out screencap -p > "shot-commessa-list-$1.png"; see "$1, the list" "Noted 6" "In hand 1" "On your Fold 2" "Cielo"
  start seen; adb exec-out screencap -p > "shot-commessa-seen-$1.png"; see "$1, a job to answer" "Job 16" "Ready to look at" "Snooze says when"
  start noted; adb exec-out screencap -p > "shot-commessa-noted-$1.png"; see "$1, a job to start" "Job 21" "Copy"
  start add; adb exec-out screencap -p > "shot-commessa-add-$1.png"; risen "$1, a new job"
  adb shell input text "clipped"; sleep 1; adb exec-out screencap -p > "shot-commessa-typing-$1.png"; typed "$1"
done
adb shell settings put system user_rotation 0; adb shell wm size 823x1920; adb shell wm density 320; sleep 3
start seen; see "the answers" "Seen, it's right" "Not right"
tap_text "Not right"; sleep 3; adb exec-out screencap -p > shot-commessa-notright.png; see "Not right" "Send back" "What was wrong?"
start noted; tap_text "Copy"; sleep 2; see "the message" "Copied. Now paste it"
start add; adb shell input text "clipped"; sleep 1; see "the words" "clipped"
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 3
start empty; for i in $(seq 30); do glass | grep -qF 'text="Ready to look at"' && break; adb shell input swipe 400 1500 400 900 700; sleep 2; done
see "the empty board" "Nothing on the list" "Noted: no jobs"; adb exec-out screencap -p > shot-commessa-empty.png
# Held icon, on a phone that has read nothing yet
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es job new >/dev/null; sleep 6; see "the icon's shortcut" "A new job" "What should change?"; adb exec-out screencap -p > shot-commessa-shortcut.png
crashed && bad "Officina crashed"
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
adb shell pm enable com.google.android.apps.nexuslauncher; sleep 5
exit $fail
