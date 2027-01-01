#!/usr/bin/env bash
# Run by the emulator job: the rack read live from GitHub (without a token, so the hourly limit may
# bite on a busy runner), a bench opened, and all four shapes. Fails if the app crashed.
set -x
PKG=com.cerniera.officina
source tools/emu.sh

adb install -r Officina.apk
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 20; shot rack
adb shell input swipe 540 1900 540 700 300; sleep 1; shot rack-lower
adb shell input swipe 540 700 540 1900 300; sleep 1
# The Workshop: open the first stage that has apps in it, then its first app's bench
for st in "Building" "Polish" "Shipped"; do reach "$st"; tap_text "$st"; sleep 3; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  if adb shell cat /sdcard/ui.xml | grep -q "Being built or reworked\|Built; refining on the Fold\|Merged and living on the Fold"; then shot "workshop-$st"; adb shell input keyevent KEYCODE_BACK; sleep 2; break; fi; done
adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity; sleep 12
reach "Holding basket"; tap_text "Holding basket"; sleep 3; shot workshop-basket; adb shell input keyevent KEYCODE_BACK; sleep 2
# Waiting to start (18 Dec 2026): a demonstration idea's sheet, with the message that starts it, in every
# shape of the Fold; then its row in the Workshop
adb shell am force-stop $PKG
adb shell am start -n $PKG/.MainActivity --es waiting preview; sleep 12; shot waiting-idea
tap_text "Copy"; sleep 2; shot waiting-copied
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb shell cat /sdcard/ui.xml | grep -q "Copied. Now paste it" || { echo "::error::Waiting to start: the message wasn't copied"; waitfail=1; }
adb shell input tap 540 130; sleep 2; reach "Waiting to start"; shot workshop-waiting   # the scrim closes the sheet
adb shell settings put system accelerometer_rotation 0
for shape in "cover-portrait 823x1920 320 0" "cover-landscape 823x1920 320 1" "main-portrait 1503x1568 280 0" "main-landscape 1503x1568 280 1"; do set -- $shape
  adb shell am force-stop $PKG; adb shell wm size $2; adb shell wm density $3; adb shell settings put system user_rotation $4; sleep 3
  adb shell am start -n $PKG/.MainActivity --es waiting preview; sleep 10; shot "waiting-$1"
done
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity; sleep 15
reach "Sveglia"
tap_text "Sveglia"; sleep 8; shot bench-sveglia
adb shell input swipe 540 1900 540 700 300; sleep 3; shot bench-sveglia-lower
adb shell input keyevent KEYCODE_BACK; sleep 1
# Tagliando's morning line, as a pass would leave it; it then stands above the rack in every shape
adb shell am force-stop $PKG
adb shell am start -n $PKG/.MainActivity --es tagliando preview
sleep 15; shot tagliando-line
# A real pass on a phone with no Cerniera apps: nothing to install, and nothing may crash
adb shell am start -n $PKG/.MainActivity --es tagliando now; sleep 15
adb shell run-as $PKG cat shared_prefs/tagliando.xml || true
adb shell am start -n $PKG/.MainActivity --es tagliando preview; sleep 5

bash tools/rack.sh || rackfail=1

bash tools/telaio.sh || telaiofail=1

bash tools/commessa.sh || commessafail=1

bash tools/keys.sh shot- | tee -a shapes.txt; [ "${PIPESTATUS[0]}" = 0 ] || keysfail=1

bash tools/avaria.sh || avariafail=1

bash tools/giro.sh || girofail=1

bash tools/scatola.sh shapes || scatolafail=1

bash tools/shapes.sh

adb logcat -d > app-log.txt
if crashed; then echo "::error::Officina crashed"; exit 1; fi
# Last, as it makes Officina fall on purpose: nothing after it may read a crash as news
bash tools/scatola.sh real || scatolafail=1
if [ -n "$scatolafail$rackfail$waitfail$girofail$avariafail$telaiofail$commessafail$keysfail" ]; then exit 1; fi
