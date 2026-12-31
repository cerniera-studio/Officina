#!/usr/bin/env bash
# The page led by the rack (Job 22, 30 Dec 2026), with fifteen demonstration apps on the phone: in every shape of
# the Fold, day and night, the first app starts in view and Giro follows the rack, the sections stand in their order, every quiet app
# is one line of its own and tall enough to tap, and Telaio is a single line.
PKG=com.cerniera.officina
source tools/emu.sh
fail=0
start() { adb shell am force-stop $PKG; adb shell run-as $PKG rm -f files/layout.json; adb shell am start -W -n $PKG/.MainActivity --es rack "$1" >/dev/null; sleep 9; }
# On the Fold installs are allowed, so the Access card isn't there; nor should it be here
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
adb shell settings put system accelerometer_rotation 0; adb shell settings put global hide_error_dialogs 1
glass() { for _ in 1 2 3; do adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml > ui.xml 2>/dev/null; [ -s ui.xml ] && return; sleep 2; done; }
for s in "cover-portrait 823x1920 320 0 400 1500 700" "cover-landscape 823x1920 320 1 400 650 300" "main-portrait 1503x1568 280 0 350 1250 600" "main-landscape 1503x1568 280 1 350 1200 600"; do
  set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 3
  for how in preview quiet; do
    adb shell cmd uimode night yes; start $how
    adb exec-out screencap -p > "shot-rack-$how-$1-night.png"
    adb shell run-as $PKG cat files/layout.json > rack-layout.json 2>/dev/null
    rm -f rack-glass-*.xml; glass; cp ui.xml rack-glass-00.xml
    for i in 01 02 03 04 05 06 07 08 09 10 11 12 13 14; do
      grep -qF 'text="Every app is up to date"' ui.xml && break
      adb shell input swipe "$5" "$6" "$5" "$7" 900; sleep 1.5; glass; cp ui.xml "rack-glass-$i.xml"
      [ "$i" -le 03 ] 2>/dev/null && adb exec-out screencap -p > "shot-rack-$how-$1-night-$i.png"
    done
    adb exec-out screencap -p > "shot-rack-$how-$1-night-telaio.png"
    python3 tools/rack.py "$1" $how "$3" | tee -a shapes.txt; [ "${PIPESTATUS[0]}" = 0 ] || fail=1
  done
  adb shell cmd uimode night no; start preview; adb exec-out screencap -p > "shot-rack-preview-$1.png"
done
# Larger text, as some people keep it: nothing may be cut off a line
adb shell settings put system user_rotation 0; adb shell wm size 823x1920; adb shell wm density 320; adb shell settings put system font_scale 1.3; sleep 3
start quiet; adb exec-out screencap -p > shot-rack-large-text.png
adb shell settings put system font_scale 1.0
adb shell wm size reset; adb shell wm density reset; sleep 3
crashed && { echo "::error::Rack: Officina crashed" | tee -a shapes.txt; fail=1; }
rm -f rack-glass-*.xml rack-layout.json
exit $fail
