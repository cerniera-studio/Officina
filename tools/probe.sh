PKG=com.cerniera.officina; P=$1
bash tools/keys.sh $P
adb shell wm size 1503x1568; adb shell wm density 280; sleep 4
for n in 1 2 3 4 5; do adb shell am force-stop $PKG; sleep 1; adb shell am start -W -n $PKG/.MainActivity --es commessa add >/dev/null; sleep 5; python3 tools/look.py "main-portrait again $n" 14 "${P}keys-again-$n.png"; done
adb shell dumpsys window InputMethod | grep -E "isOnScreen|isVisible|mHasSurface|frame=" | head -5 | sed 's/^/PROBE 9 /'
