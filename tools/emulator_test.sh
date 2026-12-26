#!/usr/bin/env bash
# TEMPORARY probe: where the Add sheet stands when the keyboard is up
PKG=com.cerniera.officina
source tools/emu.sh
adb install -r Officina.apk
adb shell settings put system accelerometer_rotation 0; adb shell settings put global hide_error_dialogs 1
adb shell wm size 1503x1568; adb shell wm density 280; sleep 4
for n in 1 2 3 4 5 6 7 8; do
  adb shell am force-stop $PKG; adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 2
  if [ $((n%2)) = 0 ]; then adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 9; adb shell am start -n $PKG/.MainActivity --activity-single-top --es commessa add >/dev/null
  else adb shell am start -W -n $PKG/.MainActivity --es commessa add >/dev/null; fi
  for t in 1 2 3 4 5; do
    sleep 2
    c=$(adb exec-out screencap | python3 -c "import sys; d=sys.stdin.buffer.read()[16:]; print(d.count(bytes([0x9A,0x7A,0x45,0xFF])))")
    echo "PROBE run $n t $t champagne $c" | tee -a shapes.txt
    adb shell dumpsys activity top | grep -E "PullPanel|id/content|DecorView" | head -4 | sed "s/^/PROBE   /" | tee -a shapes.txt
    adb shell dumpsys window windows | grep -E "type=ime|ITYPE_IME" | head -3 | sed "s/^/PROBE   /" | tee -a shapes.txt
    adb shell dumpsys window | grep -m2 -E "softInputMode|sim=" | sed "s/^/PROBE   /" | tee -a shapes.txt
    [ "$c" -lt 3000 ] && adb exec-out screencap -p > "shot-probe-$n-$t.png"
  done
done
adb logcat -d > app-log.txt
