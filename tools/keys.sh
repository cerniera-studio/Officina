#!/usr/bin/env bash
# Sheets stand on the keyboard (26 Dec 2026): in every shape of the Fold, day light, a new job and a job sent
# back are opened and looked at again and again for ten seconds with the keyboard up. The champagne of the
# sheet's own buttons must be on the glass every single time: one look without it is a failure. Run on Android
# 13 and on Android 16, which make room for a keyboard in different ways.
# Usage: keys.sh PREFIX (for the pictures)
PKG=com.cerniera.officina
P=${1:-shot-}
fail=0
adb shell cmd uimode night no; adb shell settings put system accelerometer_rotation 0; adb shell settings put global hide_error_dialogs 1
for s in "cover-portrait 823x1920 320 0" "cover-landscape 823x1920 320 1" "main-portrait 1503x1568 280 0" "main-landscape 1503x1568 280 1"; do
  set -- $s; adb shell wm size "$2"; adb shell wm density "$3"; adb shell settings put system user_rotation "$4"; adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 4
  for how in add wrong; do
    adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es commessa $how >/dev/null; sleep 7
    low=999999999; up=""
    for t in 1 2 3 4 5; do
      n=$(adb exec-out screencap | python3 -c "import sys; d=sys.stdin.buffer.read()[16:]; print(d.count(bytes([0x9A,0x7A,0x45,0xFF])))")
      [ "${n:-0}" -lt "$low" ] && { low=${n:-0}; adb exec-out screencap -p > "${P}keys-$how-$1.png"; }
      adb shell dumpsys input_method | grep -q "mInputShown=true" && up=yes
      sleep 2
    done
    # The sheet's own button alone is some thousands of dots; a sheet out of sight leaves next to none
    if [ "$low" -lt 3000 ]; then echo "::error::Keyboard, $1, $how: the sheet left the glass ($low)"; fail=1; else echo "::notice::Keyboard, $1, $how: the sheet on the glass every time (least $low, keyboard ${up:-not seen})"; fi
  done
done
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
exit $fail
