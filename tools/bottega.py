#!/usr/bin/env python3
"""
Bottega sync (1 Dec 2026): moves the cards on the Bottega board (github.com/orgs/cerniera-studio/projects/4)
to match where each app really stands, by the same rules as Officina's Workshop (Stages.kt):

- Building: the newest build is from a branch, not main, or a pull request is open.
- Polish: on main, with unticked lines in FOLD_CHECKS.md.
- Shipped: on main, nothing left to see.
- Holding basket: every idea in BASKET.md (this repo).
- Retired: every app in Officina's RETIRED list (read from MainActivity.kt, so there is one list).

Each app has one card, a draft named exactly after the app (e.g. "Fold Widgets"); the sync adds it if
it is missing. Issue cards are left alone: GitHub's own board workflows look after those.
Basket cards are added when an idea is missing. When an idea leaves, BASKET.md keeps a line for it under
"## Left the basket" saying how (10 Dec 2026), and the sync acts on it:
- dropped: the card is archived;
- into development in another app ("in Cielo"): the card stays in Building until the idea itself is on that
  app's main (18 Dec 2026): a merged pull request or a commit there that names it. The host app being on main
  says nothing: Rifornimento's card was archived that way before any work on it had begun. A card archived too
  soon is brought back. Once built, the line gains "; built DAY" and the card is archived;
- into development as its own app: an app of the same name carries the card from then on (the rules above);
  until its repo exists, the card waits in Building.
A basket card whose idea has gone from BASKET.md without such a line is only reported, never touched.

Needs BOTTEGA_TOKEN: a token that can write the org's Projects (classic: "project" and "read:org";
fine-grained: owned by cerniera-studio, Organization permissions > Projects: Read and write).
GITHUB_TOKEN, if given, writes "; built DAY" into BASKET.md on main; without it the line is left as it is.
DRY_RUN=1 prints what would change and changes nothing.
"""
import base64, datetime, json, os, re, sys, urllib.request, urllib.error

ORG = "cerniera-studio"
PROJECT = int(os.environ.get("BOTTEGA_PROJECT", "4"))
NOT_APPS = {"kit", ".github"}
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

STAGES = ["Holding basket", "Building", "Polish", "Shipped", "Retired"]


# ---- The rules (kept in step with Stages.kt; tools/test_bottega.py checks the same cases) ----------

def place(newest_branch, newest_number, main_number, pulls, checks_left):
    if newest_branch is not None or main_number is None:
        why = f"Build {newest_number} on branch {newest_branch}, not on main" if newest_branch else "No build on main yet"
        if pulls: why += " · open: " + ", ".join(pulls)
        return "Building", why
    if pulls: return "Building", "Open: " + ", ".join(pulls)
    if checks_left: return "Polish", f"Build {main_number} on main · {checks_left} still to see on the Fold"
    return "Shipped", f"Build {main_number} on main" + ("" if checks_left is None else " · every check seen")


def basket(text):
    lines = text.splitlines()
    start = next((i for i, l in enumerate(lines) if l.strip().startswith("## ") and "basket" in l.lower()), -1)
    body = lines if start < 0 else []
    if start >= 0:
        for l in lines[start + 1:]:
            if l.strip().startswith("## "): break
            body.append(l)
    # "- **Name** (added 2026-11-23; reviewed 2026-12-09): what it is"; the bracket is optional (9 Dec 2026)
    item = re.compile(r"^\s*[-*]\s+\*\*(.+?)\*\*\s*(?:\(([^)]*)\))?\s*[:—–-]?\s*(.*)$")
    return [(m.group(1).strip(), m.group(3).strip()) for m in map(item.match, body) if m]


LEFT = re.compile(r"^\s*[-*]\s+\*\*(.+?)\*\*\s*\(([^)]*)\)")


def left(text):
    """
    The ideas under "## Left the basket", as (name, outcome, host, day, built):
    "- **Approdo** (into development 2026-12-10; in Cielo): …" -> ("Approdo", "development", "Cielo", "2026-12-10", None)
    "- **Stemma** (into development 2026-12-10; own app): …"   -> ("Stemma", "development", None, "2026-12-10", None)
    "- **Vaglio** (dropped 2026-12-09): …"                     -> ("Vaglio", "dropped", None, "2026-12-09", None)
    "; built 2026-12-11" in the bracket gives the last.
    """
    lines = text.splitlines()
    start = next((i for i, l in enumerate(lines) if l.strip().startswith("## ") and "left" in l.lower()), -1)
    out = []
    if start < 0: return out
    for l in lines[start + 1:]:
        if l.strip().startswith("## "): break
        m = LEFT.match(l)
        if not m: continue
        meta = m.group(2).lower()
        day = (re.search(r"\d{4}-\d{2}-\d{2}", meta) or [None])[0]
        host = re.search(r"(?:^|;)\s*in\s+(.+?)\s*(?:;|$)", m.group(2))
        done = re.search(r"built\s+(\d{4}-\d{2}-\d{2})", meta)
        if meta.startswith("dropped"): out.append((m.group(1).strip(), "dropped", None, day, None))
        elif "development" in meta:
            out.append((m.group(1).strip(), "development", host.group(1).strip() if host else None, day, done.group(1) if done else None))
    return out


def norm(t):
    """"Fold Widgets", "fold-widgets" and "FoldWidgets" are one app: Officina writes the name it shows."""
    return re.sub(r"[^a-z0-9]", "", t.lower())


def names(text, idea):
    """Whether a branch, title or commit names the idea, as whole words ("fino-in-fondo" is Fino in fondo)."""
    words = r"[\s_-]+".join(re.escape(w) for w in re.split(r"[\s_-]+", idea.strip()))
    return re.search(r"(?<![^\W_])" + words + r"(?![^\W_])", text, re.I) is not None


def standing(name, day, host, pulls, branches, commits):
    """
    How far an idea has got in its host app's repo: ("waiting" | "building" | "built", why). The same rule
    as Stages.standing. pulls: (number, title, branch, open, merged day or None); commits: first lines on main.
    """
    mine = [p for p in pulls if names(p[1], name) or names(p[2], name)]
    for n, _, ref, is_open, _ in mine:
        if is_open: return "building", f"Open in {host}: #{n} {ref}"
    for n, _, ref, _, merged in mine:
        if merged and (not day or merged >= day): return "built", f"On {host}'s main: #{n} {ref}"
    # A commit that keeps the basket's own book, or undoes work, builds nothing
    if any(names(c, name) and "basket" not in c.lower() and not c.lower().startswith("revert") for c in commits):
        return "built", f"On {host}'s main"
    for b in branches:
        if b != "main" and names(b, name): return "building", f"Started in {host} on branch {b}"
    return "waiting", f"Waiting to start: nothing in {host} names it yet"


def leaving(outcome, host, built, stand):
    """What to do with a left idea's card: ("archive" | "Building", why). Pure, tested. stand None: unknown."""
    if outcome == "dropped": return "archive", "Dropped"
    if built: return "archive", f"Built {built}" + (f" in {host}" if host else "")
    if not host: return "Building", "Its own app, not on the board yet"
    if stand is None: return "Building", f"In {host}, which can't be read from here: mark it built in Officina"
    return ("archive" if stand[0] == "built" else "Building"), stand[1]


def mark_built(text, name, day):
    """BASKET.md with the idea's line under "## Left the basket" recorded as built on day; None if there is no such line."""
    lines, inside = text.split("\n"), False
    for i, l in enumerate(lines):
        if l.strip().startswith("## "): inside = "left" in l.lower(); continue
        m = LEFT.match(l) if inside else None
        if m and m.group(1).strip().lower() == name.lower() and "development" in m.group(2).lower() and "built" not in m.group(2).lower():
            lines[i] = l.replace(")", f"; built {day})", 1)
            return "\n".join(lines)
    return None


def card_key(t):
    """A card's name: its title up to the first colon or dash ("Faro: a lamp…" is Faro's card)."""
    return re.split(r"\s*(?::|\s[—–-]\s)", t.strip(), maxsplit=1)[0].strip().lower()


def read(path):
    with open(path) as f: return f.read()


def retired():
    src = read(os.path.join(ROOT, "app/src/main/java/com/cerniera/officina/MainActivity.kt"))
    m = re.search(r"val RETIRED = setOf\(([^)]*)\)", src)
    return {s.lower() for s in re.findall(r'"([^"]+)"', m.group(1))} if m else set()


def title(repo):
    return " ".join(w[:1].upper() + w[1:] for w in repo.split("-"))


def unticked(text):
    return sum(1 for l in text.splitlines() if re.match(r"^\s*[-*]\s+\[ \]", l))


# ---- GitHub ------------------------------------------------------------------------------------------

TOKEN = os.environ.get("BOTTEGA_TOKEN", "")


def call(url, body=None):
    req = urllib.request.Request(url, data=None if body is None else json.dumps(body).encode(), headers={
        "Accept": "application/vnd.github+json", "User-Agent": "Cerniera-Bottega",
        **({"Authorization": f"Bearer {TOKEN}"} if TOKEN else {}),
        **({"Content-Type": "application/json"} if body is not None else {}),
    })
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read() or b"null")
    except urllib.error.HTTPError as e:
        if e.code == 404: return None
        raise SystemExit(f"GitHub answered {e.code} for {url}: {e.read()[:300]!r}")


def rest(path):
    return call("https://api.github.com" + path)


def gql(query, **variables):
    out = call("https://api.github.com/graphql", {"query": query, "variables": variables})
    if out.get("errors"): raise SystemExit("GraphQL: " + json.dumps(out["errors"])[:600])
    return out["data"]


def app_stage(repo):
    rels = [r for r in (rest(f"/repos/{ORG}/{repo}/releases?per_page=12") or [])
            if not r.get("draft") and any(a["name"].endswith(".apk") for a in r.get("assets", []))]
    if not rels: return None
    num = lambda r: int(r["tag_name"].removeprefix("build-")) if r["tag_name"].removeprefix("build-").isdigit() else r["tag_name"]
    # Newest means the highest build number: a branch build can finish publishing after a later main build
    rels.sort(key=lambda r: (num(r) if isinstance(num(r), int) else -1, r.get("published_at") or ""), reverse=True)
    newest = rels[0]
    main = next((r for r in rels if not r.get("prerelease")), None)
    branch = None
    if newest.get("prerelease"):
        m = re.search(r"\(([^)]+)\)\s*$", newest.get("name") or "")
        branch = m.group(1) if m else newest["tag_name"]
    pulls = [f"#{p['number']} {p['head']['ref']}" for p in (rest(f"/repos/{ORG}/{repo}/pulls?state=open&per_page=10") or [])]
    checks = rest(f"/repos/{ORG}/{repo}/contents/FOLD_CHECKS.md")
    left = None
    if checks:
        left = unticked(base64.b64decode(checks["content"]).decode())
    return place(branch, num(newest), num(main) if main else None, pulls, left)


def work(repo, day):
    """What a repo shows since day, for [standing]; None when it can't be read (a private one)."""
    pulls = rest(f"/repos/{ORG}/{repo}/pulls?state=all&sort=created&direction=desc&per_page=50")
    branches = rest(f"/repos/{ORG}/{repo}/branches?per_page=100")
    commits = rest(f"/repos/{ORG}/{repo}/commits?per_page=100" + (f"&since={day}T00:00:00Z" if day else ""))
    if pulls is None or branches is None or commits is None: return None
    return ([(p["number"], p["title"], p["head"]["ref"], p["state"] == "open", (p.get("merged_at") or "")[:10] or None) for p in pulls],
            [b["name"] for b in branches],
            [(c["commit"]["message"].splitlines() or [""])[0] for c in commits])


def record_built(names_built):
    """Writes "; built TODAY" for each into BASKET.md on main. A refusal is only said: the next run tries again."""
    token = os.environ.get("GITHUB_TOKEN", "")
    if not token or not names_built: return
    url, head = f"https://api.github.com/repos/{ORG}/officina/contents/BASKET.md", {
        "Accept": "application/vnd.github+json", "User-Agent": "Cerniera-Bottega", "Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    try:
        with urllib.request.urlopen(urllib.request.Request(url + "?ref=main", headers=head), timeout=30) as r: f = json.loads(r.read())
        text, done = base64.b64decode(f["content"]).decode(), []
        for n in names_built:
            new = mark_built(text, n, datetime.date.today().isoformat())
            if new: text, done = new, done + [n]
        if not done: return
        body = {"message": f"Basket: {', '.join(done)} built (Bottega)", "content": base64.b64encode(text.encode()).decode(), "sha": f["sha"], "branch": "main"}
        with urllib.request.urlopen(urllib.request.Request(url, data=json.dumps(body).encode(), headers=head, method="PUT"), timeout=30): pass
        print("Recorded as built in BASKET.md: " + ", ".join(done))
    except (urllib.error.URLError, OSError) as e:
        print(f"::notice::BASKET.md not updated this time ({e}); the next run tries again")


BOARD = """
query($org: String!, $n: Int!, $after: String) {
  organization(login: $org) { projectV2(number: $n) {
    id
    field(name: "Status") { ... on ProjectV2SingleSelectField { id options { id name } } }
    items(first: 100, after: $after) {
      pageInfo { hasNextPage endCursor }
      nodes { id isArchived
        content { __typename ... on DraftIssue { title } ... on Issue { title } ... on PullRequest { title } }
        fieldValueByName(name: "Status") { ... on ProjectV2ItemFieldSingleSelectValue { name } }
      }
    }
  } }
}"""


def board():
    items, after, head = [], None, None
    while True:
        p = gql(BOARD, org=ORG, n=PROJECT, after=after)["organization"]["projectV2"]
        if p is None: raise SystemExit(f"Project {PROJECT} not found, or the token can't see it")
        head = head or p
        items += p["items"]["nodes"]
        if not p["items"]["pageInfo"]["hasNextPage"]: break
        after = p["items"]["pageInfo"]["endCursor"]
    return head["id"], head["field"], items


def option_ids(field):
    """Maps each stage to the board's Status option, by name, ignoring case ("Holding Basket" is fine)."""
    by = {o["name"].strip().lower(): o["id"] for o in field["options"]}
    missing = [s for s in STAGES if s.lower() not in by]
    if missing:
        raise SystemExit("The board's Status field needs these options: " + ", ".join(missing) +
                         " (it has: " + ", ".join(o["name"] for o in field["options"]) + ")")
    return {s: by[s.lower()] for s in STAGES}


# ---- The sync ----------------------------------------------------------------------------------------

def main():
    dry = os.environ.get("DRY_RUN", "") not in ("", "0", "false")
    if not TOKEN:
        print("::notice::No BOTTEGA_TOKEN secret yet, so the board was not synced. See tools/bottega.py.")
        return
    gone = retired()
    repos = [r for r in (rest(f"/orgs/{ORG}/repos?per_page=100&type=public") or [])
             if not r.get("archived") and r["name"] not in NOT_APPS]
    want = {}  # card title -> (stage, why)
    for r in repos:
        if r["name"].lower() in gone:
            want[title(r["name"])] = ("Retired", "Retired in Officina")
            continue
        s = app_stage(r["name"])
        if s: want[title(r["name"])] = s
    ideas = basket(read(os.path.join(ROOT, "BASKET.md"))) if os.path.exists(os.path.join(ROOT, "BASKET.md")) else []
    for name, line in ideas:
        want.setdefault(name, ("Holding basket", line))
    gone_ideas = left(read(os.path.join(ROOT, "BASKET.md"))) if os.path.exists(os.path.join(ROOT, "BASKET.md")) else []

    pid, field, items = board()
    opt = option_ids(field)
    cards, shelved = {}, {}
    for it in items:
        c = it.get("content") or {}
        if c.get("__typename") == "DraftIssue":
            (shelved if it["isArchived"] else cards).setdefault(card_key(c["title"]), it)

    summary = []
    for name, (stage, why) in sorted(want.items(), key=lambda kv: (STAGES.index(kv[1][0]), kv[0])):
        card = cards.get(name.lower())
        now = ((card or {}).get("fieldValueByName") or {}).get("name")
        if card and (now or "").lower() == stage.lower():
            summary.append(f"  {stage:<15} {name}: {why}")
            continue
        summary.append(f"→ {stage:<15} {name}: {why}" + (f" (was {now or 'no status'})" if card else " (new card)"))
        if dry: continue
        if not card:
            card = {"id": gql("""mutation($p: ID!, $t: String!, $b: String) {
                addProjectV2DraftIssue(input: {projectId: $p, title: $t, body: $b}) { projectItem { id } } }""",
                p=pid, t=name, b=why)["addProjectV2DraftIssue"]["projectItem"]["id"]}
        gql("""mutation($p: ID!, $i: ID!, $f: ID!, $o: String!) {
            updateProjectV2ItemFieldValue(input: {projectId: $p, itemId: $i, fieldId: $f, value: {singleSelectOptionId: $o}}) { projectV2Item { id } } }""",
            p=pid, i=card["id"], f=field["id"], o=opt[stage])

    # Ideas that left the basket, as BASKET.md records it: archived, or moved to Building
    just_built = []
    for name, outcome, host, day, built in gone_ideas:
        card = cards.get(name.lower())
        if name.lower() in {n.lower() for n in want}: continue  # an app of that name has the card
        stand = None
        if outcome == "development" and host and not built:
            repo = next((r["name"] for r in repos if norm(r["name"]) == norm(host)), None)
            seen = work(repo, day) if repo else None
            if seen: stand = standing(name, day, host, *seen)
            if stand and stand[0] == "built": just_built.append(name)
        act, why = leaving(outcome, host, built, stand)
        if not card:
            # Archived too soon, or never made: an idea known not to be built yet keeps a card
            if not stand or act == "archive": continue
            old = shelved.get(name.lower())
            summary.append(f"→ {'Building':<15} {name}: {why} " + ("(brought back from the archive)" if old else "(new card)"))
            if dry: continue
            if old:
                gql("""mutation($p: ID!, $i: ID!) { unarchiveProjectV2Item(input: {projectId: $p, itemId: $i}) { item { id } } }""", p=pid, i=old["id"])
                at = old["id"]
            else:
                at = gql("""mutation($p: ID!, $t: String!, $b: String) {
                    addProjectV2DraftIssue(input: {projectId: $p, title: $t, body: $b}) { projectItem { id } } }""",
                    p=pid, t=name, b=why)["addProjectV2DraftIssue"]["projectItem"]["id"]
            gql("""mutation($p: ID!, $i: ID!, $f: ID!, $o: String!) {
                updateProjectV2ItemFieldValue(input: {projectId: $p, itemId: $i, fieldId: $f, value: {singleSelectOptionId: $o}}) { projectV2Item { id } } }""",
                p=pid, i=at, f=field["id"], o=opt["Building"])
            continue
        now = (card.get("fieldValueByName") or {}).get("name") or ""
        if act == "Building" and now.lower() == "building":
            summary.append(f"  {'Building':<15} {name}: {why}")
            continue
        summary.append((f"✕ archived        {name}: {why}" if act == "archive" else f"→ {'Building':<15} {name}: {why} (was {now or 'no status'})"))
        if dry: continue
        if act == "archive":
            gql("""mutation($p: ID!, $i: ID!) { archiveProjectV2Item(input: {projectId: $p, itemId: $i}) { item { id } } }""",
                p=pid, i=card["id"])
        else:
            gql("""mutation($p: ID!, $i: ID!, $f: ID!, $o: String!) {
                updateProjectV2ItemFieldValue(input: {projectId: $p, itemId: $i, fieldId: $f, value: {singleSelectOptionId: $o}}) { projectV2Item { id } } }""",
                p=pid, i=card["id"], f=field["id"], o=opt["Building"])

    if not dry: record_built(just_built)

    # Basket cards whose idea has gone from BASKET.md with no line saying how: said, never touched
    known = {n.lower() for n in want} | {g[0].lower() for g in gone_ideas}
    for key, it in cards.items():
        now = (it.get("fieldValueByName") or {}).get("name") or ""
        if now.lower() == "holding basket" and key not in known:
            summary.append(f"? Holding basket: \"{it['content']['title']}\" is no longer in BASKET.md; move or archive its card by hand")

    print(("Dry run, nothing changed:\n" if dry else "Bottega board:\n") + "\n".join(summary))
    out = os.environ.get("GITHUB_STEP_SUMMARY")
    if out:
        with open(out, "a") as f: f.write("### Bottega\n\n```\n" + "\n".join(summary) + "\n```\n")


if __name__ == "__main__":
    main()
