# Sourced by emulator_test.sh. shot NAME, tap_text TEXT, crashed
shot() { adb exec-out screencap -p > "shot-$1.png"; }
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  local b=$(adb shell cat /sdcard/ui.xml | tr '>' '\n' | grep -F "text=\"$1\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
  set -- $b
  [ -n "$4" ] && adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
crashed() { adb logcat -d | grep -A2 "FATAL EXCEPTION" | grep -q "Process: $PKG"; }
# reach TEXT: scrolls down the page until TEXT is on the glass, clear of its foot (the page is long since the rack leads it, 30 Dec 2026)
reach() {
  local w h b size=$(adb shell wm size | tail -1 | grep -o '[0-9]\+x[0-9]\+'); w=${size%x*}; h=${size#*x}
  [ "$(adb shell settings get system user_rotation | tr -d '\r')" = 1 ] && { local t=$w; w=$h; h=$t; }
  for _ in $(seq 40); do
    adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    b=$(adb shell cat /sdcard/ui.xml 2>/dev/null | tr '>' '\n' | grep -F "text=\"$1\"" | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ')
    set -- "$1" $b
    [ -n "$5" ] && [ "$5" -lt $((h * 85 / 100)) ] && return 0
    adb shell input swipe $((w / 4)) $((h * 75 / 100)) $((w / 4)) $((h * 45 / 100)) 600; sleep 1.5
  done
  return 1
}
