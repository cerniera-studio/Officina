#!/usr/bin/env bash
# Telaio's lamps on the emulator (25 Dec 2026), with an app in every standing: in every shape of the Fold,
# day and night, the headline and every lamp can be brought on to the glass; then the sheet.
PKG=com.cerniera.officina
source tools/emu.sh
fail=0
bad() { echo "::error::Telaio: $1" | tee -a shapes.txt; fail=1; }
glass() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml 2>/dev/null | sed "s/&apos;/'/g"; }
start() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es telaio "$1" >/dev/null; sleep 10; }
adb shell settings put system accelerometer_rotation 0
for s in "cover-portrait 823x1920 320 0 400 1500 900" "cover-landscape 823x1920 320 1 400 700 350" "main-portrait 1503x1568 280 0 350 1300 800" "main-landscape 1503x1568 280 1 350 1300 800"; do
  set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; sleep 3
  for night in no yes; do
    adb shell cmd uimode night $night; start preview
    seen=""
    for i in 1 2 3 4 5 6 7 8; do
      seen="$seen$(glass)"
      echo "$seen" | grep -qF "Needs a look" && break
      adb shell input swipe "$5" "$6" "$5" "$7" 600; sleep 2
    done
    adb exec-out screencap -p > "shot-telaio-$1$([ $night = yes ] && echo -night).png"
    for w in "Solco needs a look" "The new Kit's journey" "Solco: Its tests failed" "Fold Taskbar: Being updated" "Riserva: Due from" "Stemma: Has the newest Kit" "Waiting its turn"; do
      echo "$seen" | grep -qF "$w" || bad "$1, night $night: \"$w\" never came into view"
    done
  done
  adb shell cmd uimode night no; start sheet; adb exec-out screencap -p > "shot-telaio-sheet-$1.png"
  seen="$(glass)"
  for w in "Bring all 4 up now" "Solco needs a look"; do echo "$seen" | grep -qF "$w" || bad "$1: the sheet doesn't show \"$w\""; done
done
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
exit $fail
