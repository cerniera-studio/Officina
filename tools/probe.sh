PKG=com.cerniera.officina
adb shell cmd uimode night no; adb shell settings put system accelerometer_rotation 0; adb shell settings put global hide_error_dialogs 1
adb shell wm size 1503x1568; adb shell wm density 280; adb logcat -G 8M; sleep 4
cat > /tmp/look.py <<'P'
import subprocess,sys,time
n=sys.argv[1]; t0=time.time(); r=[]
while time.time()-t0<20:
    d=subprocess.run(["adb","exec-out","screencap"],capture_output=True).stdout
    r.append("ok" if d[16:].count(bytes([0x9A,0x7A,0x45,0xFF]))>3000 else "GONE")
print(f"PROBE {n} looks {len(r)} gone {r.count('GONE')}: {' '.join(r)}",flush=True)
P
for n in 1 2 3 4 5 6 7 8; do
  [ $n = 5 ] && adb shell pm disable-user --user 0 com.google.android.apps.nexuslauncher && sleep 5
  adb shell am force-stop $PKG; sleep 2; adb logcat -c
  adb shell am start -W -n $PKG/.MainActivity --es commessa add >/dev/null; sleep 4; python3 /tmp/look.py $n
  adb logcat -d -s OfficinaKeys | tail -n +2 > /tmp/k; echo "PROBE   insets $(wc -l < /tmp/k): $(sed 's/.*: //' /tmp/k | cut -d' ' -f1-2 | uniq -c | awk '{print $1"x"$3}' | tail -25 | tr '\n' ' ')"
done
adb shell pm enable com.google.android.apps.nexuslauncher
