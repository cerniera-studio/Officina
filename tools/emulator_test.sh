#!/usr/bin/env bash
# TEMPORARY probe (to be undone): one opening after another, looked at as fast as the emulator allows
PKG=com.cerniera.officina
adb install -r Officina.apk
adb shell cmd uimode night no; adb shell settings put system accelerometer_rotation 0; adb shell settings put global hide_error_dialogs 1
adb shell wm size 1503x1568; adb shell wm density 280; sleep 4
cat > /tmp/look.py <<'P'
import subprocess,sys,time,re
n=sys.argv[1]; t0=time.time(); run=lambda *a: subprocess.run(["adb",*a],capture_output=True).stdout
k=0
while time.time()-t0<24:
    t=time.time()-t0; d=run("exec-out","screencap"); c=d[16:].count(bytes([0x9A,0x7A,0x45,0xFF]))
    a=run("shell","dumpsys activity top | grep -E 'PullPanel|id/content'").decode(); im=run("shell","dumpsys input_method | grep -m1 mInputShown").decode()
    b=re.findall(r'(-?\d+,-?\d+-\d+,\d+)',a)
    print(f"PROBE {n} {t:5.1f}s bytes {len(d)} champagne {c} boxes {b} {'keys' if 'mInputShown=true' in im else 'no-keys'}",flush=True)
    if c<3000 and k<3:
        k+=1; open(f"shot-probe-{n}-{k}.png","wb").write(run("exec-out","screencap","-p"))
P
for n in 1 2 3 4 5 6 7 8; do
  adb shell am force-stop $PKG; adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 2
  adb shell am start -W -n $PKG/.MainActivity --es commessa add >/dev/null; sleep 4; python3 /tmp/look.py $n | tee -a shapes.txt
done
adb logcat -d | grep -E "ActivityTaskManager: |WindowManager: |ImeTracker|InputMethodManager" | tail -400 > app-log.txt
