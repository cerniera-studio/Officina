"""Looks at a sheet with the keyboard up, over and over (26 Dec 2026), and says how each look went.
Run: look.py NAME SECONDS PICTURE. The sheet is known by the champagne of its own button; the keyboard by the
window Android gives it. A look that brought no picture back is a failed reading, never a missing sheet, and
one with no keyboard proves nothing: neither counts for or against, but there must be enough that do."""
import subprocess, sys, time
name, secs, shot = sys.argv[1], float(sys.argv[2]), sys.argv[3]
adb = lambda *a: subprocess.run(["adb", *a], capture_output=True).stdout
CHAMPAGNE = bytes([0x9A, 0x7A, 0x45, 0xFF])

def keys():
    # The keyboard's own window, on the glass (Android 13 and 16 both list it so)
    out = adb("shell", "dumpsys window InputMethod | grep -E 'isOnScreen|isVisible|mHasSurface'").decode()
    return "isVisible=true" in out or "isOnScreen=true" in out

seen = []
t0 = time.time()
while time.time() - t0 < secs:
    before = keys()
    d = adb("exec-out", "screencap")
    w, h = (int.from_bytes(d[0:4], "little"), int.from_bytes(d[4:8], "little")) if len(d) > 16 else (0, 0)
    if w * h == 0 or len(d) < w * h * 4: seen.append("unread"); time.sleep(0.5); continue
    if not (before and keys()): seen.append("nokeys"); continue
    if d[16:].count(CHAMPAGNE) > 3000: seen.append("ok")
    else:
        seen.append("GONE")
        with open(shot, "wb") as f: f.write(adb("exec-out", "screencap", "-p"))
if "GONE" not in seen:
    with open(shot, "wb") as f: f.write(adb("exec-out", "screencap", "-p"))
n = {k: seen.count(k) for k in ("ok", "GONE", "nokeys", "unread")}
bad = n["GONE"] > 0 or n["ok"] < 3
print(("::error::" if bad else "::notice::") + f"Keyboard, {name}: " + ("the sheet left the glass" if n["GONE"] else "too few looks to tell" if bad else "the sheet on the glass every time") +
      f" ({n['ok']} seen, {n['GONE']} gone, {n['nokeys']} with no keyboard, {n['unread']} unread)", flush=True)
sys.exit(1 if bad else 0)
