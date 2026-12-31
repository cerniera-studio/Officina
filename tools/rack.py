"""What rack.sh saw, judged: rack.py SHAPE HOW DENSITY, over rack-layout.json and rack-glass-*.xml."""
import glob, json, re, sys
shape, how, dpi = sys.argv[1], sys.argv[2], int(sys.argv[3])
dp = dpi / 160
bad = []
try:
    d = json.load(open("rack-layout.json"))
    p = d["parts"]; vw, vh = d["view"]; ib = d["insets"][3]; ox, oy = d["origin"]
    # The first app is on the glass at rest: whole, or on the turned cover, which is short, its name and build at least
    for k in ["first-app"]:
        l, t, r, b = p[k]
        if shape == "cover-landscape": b = min(b, t + int(60 * dp))
        if l - ox < 0 or t - oy < 0 or r - ox > vw or b - oy > vh - ib: bad.append(f"{k} at {p[k]} leaves the view {vw}x{vh}")
    order = ["rack", "giro", "commessa", "telaio", "workshop"]
    tops = [p[k][1] for k in order]
    if tops != sorted(tops): bad.append(f"out of order: {dict(zip(order, tops))}")
    if p["telaio"][3] - p["telaio"][1] > 90 * dp: bad.append("Telaio isn't one line")
except Exception as e:
    bad.append(f"layout: {e!r}")
full = {} if how == "quiet" else {"Riserva", "Fold Widgets", "Cielo", "Dorso"}
seen = {}
for f in sorted(glob.glob("rack-glass-*.xml")):
    for m in re.finditer(r'content-desc="([^"]*), build \d+ on main, installed[^"]*"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', open(f, errors="ignore").read()):
        seen[m[1]] = max(seen.get(m[1], 0), (int(m[5]) - int(m[3])) / dp)
apps = {"Abaco", "Riserva", "Fold Widgets", "Fold Taskbar", "Schedario", "Fold Motion", "Officina", "Cielo", "Solco", "Dorso", "Nodo", "Collaudo", "Sveglia", "Stemma", "Nastro"}
if set(seen) != apps - set(full): bad.append(f"single lines: missing {sorted(apps - set(full) - set(seen))}, unexpected {sorted(set(seen) & set(full))}")
for a, h in seen.items():
    if h < 47: bad.append(f"{a}'s line is {h:.0f} dp tall")
    if h > 60: bad.append(f"{a}'s line runs to a second ({h:.0f} dp)")
words = "".join(open(f, errors="ignore").read() for f in glob.glob("rack-glass-*.xml"))
want = "Every app is on main, with its newest build on your phone" if how == "quiet" else "11 apps on main, with their newest builds on your phone"
for w in (want, "Every app is up to date"):
    if w not in words: bad.append(f'"{w}" never came into view')
print(f"::error::Rack, {shape}, {how}: " + "; ".join(bad) if bad else f"::notice::Rack, {shape}, {how}: {len(seen)} apps on a line each, in order, Telaio on one line")
sys.exit(1 if bad else 0)
