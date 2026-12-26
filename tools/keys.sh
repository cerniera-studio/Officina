#!/usr/bin/env bash
# Sheets stand on the keyboard (26 Dec 2026): in every shape of the Fold a new job and a job sent back are opened
# and looked at over and over with the keyboard up (tools/look.py). Run on Android 13 and on Android 16.
# Usage: keys.sh PREFIX [ROUNDS] (PREFIX for the pictures)
PKG=com.cerniera.officina
P=${1:-shot-}
fail=0
# On Android 13 the emulator's own home screen goes on taking the keyboard's attention from whatever is open, ten
# times a second at the main screen's size, and the app in front is then told there is no keyboard while it is on
# the glass. No phone does that, so there it is put away for this check. On Android 16, the Fold's, it stays.
OLD=$([ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 34 ] && echo yes)
[ -n "$OLD" ] && adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher && sleep 3
adb shell cmd uimode night no; adb shell settings put system accelerometer_rotation 0; adb shell settings put global hide_error_dialogs 1
for s in "cover-portrait 823x1920 320 0" "cover-landscape 823x1920 320 1" "main-portrait 1503x1568 280 0" "main-landscape 1503x1568 280 1"; do
  set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 4
  for how in add wrong; do
    adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es commessa $how >/dev/null; sleep 6
    python3 tools/look.py "$1, $how" 10 "${P}keys-$how-$1.png" || fail=1
  done
done
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
[ -n "$OLD" ] && adb shell pm enable com.google.android.apps.nexuslauncher && sleep 5
exit $fail
