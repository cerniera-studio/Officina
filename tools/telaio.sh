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
# The emulator's own launcher runs out of memory as the screen changes shape, and its error box covers the page
adb shell settings put global hide_error_dialogs 1
for s in "cover-portrait 823x1920 320 0 400 1500 900" "cover-landscape 823x1920 320 1 400 700 350" "main-portrait 1503x1568 280 0 350 1300 800" "main-landscape 1503x1568 280 1 350 1300 800"; do
  set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 3
  for night in no yes; do
    adb shell cmd uimode night $night; start preview
    seen=""
    for i in $(seq 30); do   # past the rack, which leads the page
      seen="$seen$(glass)"
      echo "$seen" | grep -qF "Needs a look" && break
      adb shell input swipe "$5" "$6" "$5" "$7" 600; sleep 2
    done
    adb exec-out screencap -p > "shot-telaio-$1$([ $night = yes ] && echo -night).png"
    for w in "Solco needs a look" "The new Kit's journey" "Solco: Its tests failed" "Fold Taskbar: Being updated" "Riserva: Due from" "Stemma: Has the newest Kit" "Waiting its turn"; do
      echo "$seen" | grep -qF "$w" || bad "$1, night $night: \"$w\" never came into view"
    done
    # Every lamp's own row, the last one included, which isn't full: Sveglia's was once a sliver (30 Dec 2026)
    echo "$seen" | python3 -c "
import re, sys
tall = {}
for m in re.finditer(r'content-desc=\"(Abaco|Cielo|Schedario|Stemma|Sveglia): [^\"]*\"[^>]*?bounds=\"\[\d+,(\d+)\]\[\d+,(\d+)\]\"', sys.stdin.read()): tall[m[1]] = max(tall.get(m[1], 0), int(m[3]) - int(m[2]))
short = {k: tall.get(k, 0) for k in ('Abaco', 'Cielo', 'Schedario', 'Stemma', 'Sveglia') if tall.get(k, 0) < 47 * $3 / 160}
sys.exit(f'lamps cut short: {short}' if short else 0)" || bad "$1, night $night: a lamp is cut short"
  done
  adb shell cmd uimode night no; start sheet; adb exec-out screencap -p > "shot-telaio-sheet-$1.png"
  seen="$(glass)"
  for w in "Bring all 4 up now" "Solco needs a look"; do echo "$seen" | grep -qF "$w" || bad "$1: the sheet doesn't show \"$w\""; done
done
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
# After a crash, Officina opens on its report and Try again brings the page back (25 Dec 2026: it closed again instead)
adb shell am force-stop $PKG; adb shell run-as $PKG sh -c "'echo Officina test report > files/crash.txt'"
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 6; adb exec-out screencap -p > shot-telaio-report.png
glass | grep -qF "Try again" || bad "after a crash the report didn't open"
tap_text "Try again"; sleep 8
glass | grep -qF "Officina" || bad "Try again didn't bring the page back"
crashed && bad "Officina crashed"
adb shell dumpsys meminfo $PKG | grep -E "Dalvik Heap|TOTAL PSS|Views:|Activities:" | tee -a shapes.txt
exit $fail
