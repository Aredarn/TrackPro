"""Builds premade tracks from OpenStreetMap into app/src/main/res/raw/tracks.json.

Run from the repo root:
    python shared/tracks/build_tracks.py fetch            -> downloads the raceways (cached in shared/tracks/osm/)
    python shared/tracks/build_tracks.py report           -> what each circuit would become, nothing written
    python shared/tracks/build_tracks.py write            -> adds the new circuits to tracks.json
    python shared/tracks/build_tracks.py previews DIR     -> a PNG of each circuit (needs Pillow)

Each circuit in circuits.json is found among the `highway=raceway` ways around its centre: the
closed loop whose length is nearest the official one, driven the way the ways' `oneway` tags or
the circuit's `dir` say. Its start is the point beside the middle of the pit lane, or the middle
of the longest straight where no pit lane is mapped; or `start`, or the middle of `start_ways`,
where a circuit has more than one pit lane or names its finish straight. All OSM points are
kept and points are added so that none is more than 10 m from the next, and a circuit ends on
its start point again.

`write` never changes a track tracks.json already has points for: a premade track's TrackBoard id
is derived from its name and points, so changed points would put its laps on a new leaderboard.
A track there without points (Euro-ring was bundled empty) is filled in.

Map data (c) OpenStreetMap contributors, ODbL 1.0: https://www.openstreetmap.org/copyright
"""
import json, math, os, re, sys, time, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
TRACKS = os.path.join(REPO, "app", "src", "main", "res", "raw", "tracks.json")
CACHE = os.path.join(HERE, "osm")
OVERPASS = ["https://lz4.overpass-api.de/api/interpreter", "https://z.overpass-api.de/api/interpreter",
            "https://overpass-api.de/api/interpreter"]
MAX_GAP_M = 10.0
LENGTH_SLACK = 0.05
# Word starts, so "Spitzkehre" is no pit; and a "pit straight" is part of the circuit.
PIT_RE = re.compile(r"\bpit(?!\s*straight)|\bbox|bokszutca|\bdepot|aleja serwisowa|\bstands\b|corsia box", re.I)
OFF_ROAD = {"karting", "motocross", "dirt_bike", "bmx"}
UNPAVED = {"dirt", "gravel", "ground", "grass", "sand", "unpaved", "compacted", "fine_gravel", "earth", "mud"}


def circuits():
    return json.load(open(os.path.join(HERE, "circuits.json"), encoding="utf-8"))


# ── Download ──

def cached(c):
    """The downloaded ways, or FileNotFoundError when `fetch` has not got them yet."""
    return json.load(open(os.path.join(CACHE, c["key"] + ".json"), encoding="utf-8"))


def fetch(c):
    path = os.path.join(CACHE, c["key"] + ".json")
    if os.path.exists(path):
        return cached(c)
    q = f'[out:json][timeout:90];way["highway"="raceway"](around:{c["radius"]},{c["lat"]},{c["lon"]});out body geom;'
    data = urllib.parse.urlencode({"data": q}).encode()
    for attempt in range(8):
        for url in OVERPASS:
            try:
                req = urllib.request.Request(url, data=data, headers={"User-Agent": "TrackPro-trackbuilder/1.0"})
                with urllib.request.urlopen(req, timeout=100) as resp:
                    body = resp.read().decode("utf-8")
                if '"elements"' in body:
                    os.makedirs(CACHE, exist_ok=True)
                    open(path, "w", encoding="utf-8").write(body)
                    return json.loads(body)
            except Exception as e:
                print(f"  {c['key']}: {url} {type(e).__name__}", file=sys.stderr)
        time.sleep(30 * (attempt + 1))  # the public servers ask for backoff when busy
    raise RuntimeError(f"Overpass did not answer for {c['key']}")


# ── Geometry ──

class Plane:
    """Metres east and north of a centre: plenty for a few kilometres."""
    def __init__(self, lat0, lon0):
        self.lat0, self.lon0 = lat0, lon0
        self.kx, self.ky = 111320.0 * math.cos(math.radians(lat0)), 110574.0

    def xy(self, lat, lon):
        return ((lon - self.lon0) * self.kx, (lat - self.lat0) * self.ky)


def metres(a, b):
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 2 * 6371008.8 * math.asin(math.sqrt(h))


def line_length(xy):
    return sum(math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(xy, xy[1:]))


def signed_area(xy):
    return 0.5 * sum(x1 * y2 - x2 * y1 for (x1, y1), (x2, y2) in zip(xy, xy[1:] + xy[:1]))


def nearest_on_ring(ring, p):
    """(squared distance, segment index, fraction along it) of the ring point nearest p."""
    best = (float("inf"), 0, 0.0)
    for i in range(len(ring)):
        (x1, y1), (x2, y2) = ring[i], ring[(i + 1) % len(ring)]
        dx, dy = x2 - x1, y2 - y1
        t = max(0.0, min(1.0, ((p[0] - x1) * dx + (p[1] - y1) * dy) / ((dx * dx + dy * dy) or 1e-9)))
        d = (x1 + t * dx - p[0]) ** 2 + (y1 + t * dy - p[1]) ** 2
        if d < best[0]:
            best = (d, i, t)
    return best


def midpoint(xy):
    half, run = line_length(xy) / 2, 0.0
    for a, b in zip(xy, xy[1:]):
        step = math.hypot(b[0] - a[0], b[1] - a[1])
        if run + step >= half:
            t = (half - run) / (step or 1)
            return (a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]))
        run += step
    return xy[0]


def longest_straight_middle(ring):
    """Middle of the longest stretch that holds its heading within 6 degrees."""
    n = len(ring)
    legs = [(math.atan2(ring[(i + 1) % n][1] - ring[i][1], ring[(i + 1) % n][0] - ring[i][0]),
             math.hypot(ring[(i + 1) % n][0] - ring[i][0], ring[(i + 1) % n][1] - ring[i][1])) for i in range(n)]
    best = (0.0, 0, 0)
    for i in range(n):
        run, j = 0.0, i
        while j < i + n and abs((legs[j % n][0] - legs[i][0] + math.pi) % (2 * math.pi) - math.pi) <= math.radians(6):
            run += legs[j % n][1]
            j += 1
        if run > best[0]:
            best = (run, i, j)
    return midpoint([ring[k % n] for k in range(best[1], best[2] + 1)]), best[0]


# ── Loop finding ──

def oneway(tags):
    v = tags.get("oneway", "no")
    return 1 if v in ("yes", "true", "1") else (-1 if v == "-1" else 0)


def segments(ways):
    """The ways cut at their junctions: (from node, to node, points, direction, length).
    Direction 1 is drivable from-to only, -1 to-from only, 0 both, None contradictory."""
    coord, adj, allowed = {}, {}, {}
    for w in ways:
        ids, ow = w["nodes"], oneway(w.get("tags", {}))
        for i, g in zip(ids, w["geometry"]):
            coord[i] = (g["lat"], g["lon"])
        for u, v in zip(ids, ids[1:]):
            if u == v:
                continue
            adj.setdefault(u, set()).add(v)
            adj.setdefault(v, set()).add(u)
            if ow == 0:
                allowed.setdefault((u, v), 0)
                allowed.setdefault((v, u), 0)
            else:
                fwd, back = ((u, v), (v, u)) if ow == 1 else ((v, u), (u, v))
                allowed[fwd], allowed[back] = 1, -1

    junctions = {n for n, near in adj.items() if len(near) != 2}
    seen, out = set(), []

    def walk(start, first):
        path = [start, first]
        while path[-1] not in junctions and path[-1] != start:
            onward = [x for x in adj[path[-1]] if x != path[-2]]
            if not onward:
                break
            path.append(onward[0])
        for a, b in zip(path, path[1:]):
            seen.add((a, b))
            seen.add((b, a))
        dirs = {allowed.get((a, b), 0) for a, b in zip(path, path[1:])}
        d = None if {1, -1} <= dirs else (1 if 1 in dirs else (-1 if -1 in dirs else 0))
        pts = [coord[n] for n in path]
        out.append((path[0], path[-1], pts, d, sum(metres(p, q) for p, q in zip(pts, pts[1:]))))

    for j in junctions:
        for nb in adj[j]:
            if (j, nb) not in seen:
                walk(j, nb)
    # A circuit drawn as closed ways with nothing joining it has no junction to start from.
    for u in adj:
        for v in adj[u]:
            if (u, v) not in seen:
                junctions.add(u)
                walk(u, v)
    return out


def loops(segs, longest):
    """Every directed simple loop of segments up to `longest` metres: (length, [(segment, forward)])."""
    exits = {}
    for i, (a, b, _, d, length) in enumerate(segs):
        if d in (0, 1):
            exits.setdefault(a, []).append((i, True, b, length))
        if d in (0, -1):
            exits.setdefault(b, []).append((i, False, a, length))
    order = {n: k for k, n in enumerate(sorted(exits))}
    found = []
    sys.setrecursionlimit(10000)

    def dfs(start, at, nodes, used, path, run):
        if len(found) > 50000:
            return
        for i, fwd, to, length in exits.get(at, ()):
            if i in used or run + length > longest:
                continue
            if to == start:
                found.append((run + length, path + [(i, fwd)]))
            elif to not in nodes and order.get(to, -1) > order[start]:
                nodes.add(to)
                used.add(i)
                dfs(start, to, nodes, used, path + [(i, fwd)], run + length)
                nodes.discard(to)
                used.discard(i)

    for s in sorted(exits):
        dfs(s, s, {s}, set(), [], 0.0)
    return found


def is_pit(tags):
    text = " ".join(v for k, v in tags.items() if k.startswith("name") or k in ("raceway", "service", "description"))
    return bool(PIT_RE.search(text)) or tags.get("raceway") in ("pitlane", "pit_lane") or tags.get("pit_lane") == "yes"


def pit_lanes(ways, ring, plane):
    """Pit lane pieces beside the loop: named ones, else unnamed ways that run alongside it."""
    def near_loop(w):
        return nearest_on_ring(ring, midpoint([plane.xy(g["lat"], g["lon"]) for g in w["geometry"]]))[0] ** 0.5 < 120

    named = [w for w in ways if is_pit(w.get("tags", {})) and near_loop(w)]
    if named:
        return named, "pit lane"
    beside = []
    for w in ways:
        t = w.get("tags", {})
        if t.get("area") == "yes" or t.get("sport") in OFF_ROAD:
            continue
        xy = [plane.xy(g["lat"], g["lon"]) for g in w["geometry"]]
        length = line_length(xy)
        if not 350 <= length <= 2000:
            continue
        samples = []
        for a, b in zip(xy, xy[1:]):
            k = max(1, int(math.hypot(b[0] - a[0], b[1] - a[1]) // 10))
            samples += [(a[0] + (b[0] - a[0]) * m / k, a[1] + (b[1] - a[1]) * m / k) for m in range(k)]
        gaps = [nearest_on_ring(ring, p)[0] ** 0.5 for p in samples]
        on = sum(g < 4 for g in gaps) / len(gaps)  # mostly on the loop: part of it or another layout
        beside_it = sum(g < 45 for g in gaps) / len(gaps)
        if on <= 0.3 and beside_it >= 0.85:
            beside.append((length, w))
    beside.sort(key=lambda x: -x[0])
    return [w for _, w in beside[:3]], "unnamed pit lane"


def build(c):
    elements = [e for e in cached(c)["elements"] if e["type"] == "way" and len(e.get("nodes", [])) >= 2]
    plane = Plane(c["lat"], c["lon"])

    def usable(w):
        t = w.get("tags", {})
        if "include" in c:
            return w["id"] in c["include"]
        return not (is_pit(t) or t.get("surface") in UNPAVED or t.get("area") == "yes" or t.get("sport") in OFF_ROAD
                    or w["id"] in c.get("exclude", ()))

    segs = segments([w for w in elements if usable(w)])
    target = c["length"] * 1000 if c.get("length") else None
    slack = c.get("slack", LENGTH_SLACK)
    found = loops(segs, target * (1 + slack) if target else 40000.0)
    if target:
        found = sorted((f for f in found if abs(f[0] - target) <= target * slack), key=lambda f: abs(f[0] - target))
    else:
        found.sort(key=lambda f: -f[0])
    if not found:
        raise ValueError(f"{c['key']}: no loop within {slack:.0%} of {c.get('length')} km")

    # A two-way loop comes out once each way round, at the same length: take the circuit's direction.
    options = []
    for length, path in found:
        if abs(length - found[0][0]) > 0.5:
            continue
        ring = []
        for i, fwd in path:
            pts = segs[i][2] if fwd else segs[i][2][::-1]
            ring.extend(pts if not ring else pts[1:])
        if metres(ring[0], ring[-1]) < 0.5:
            ring = ring[:-1]
        xy = [plane.xy(*p) for p in ring]
        options.append((ring, xy, "ccw" if signed_area(xy) > 0 else "cw", any(segs[i][3] for i, _ in path)))
    ring, xy, direction, by_tags = next((o for o in options if o[2] == c.get("dir", "cw")), options[0])

    if "start" in c:
        start, how = plane.xy(*c["start"]), "given"
    else:
        if "start_ways" in c:
            pits, how = [w for w in elements if w["id"] in c["start_ways"]], "given ways"
        else:
            pits, how = pit_lanes(elements, xy, plane)
        if pits:
            mids = [(line_length(p), midpoint(p)) for p in ([plane.xy(g["lat"], g["lon"]) for g in w["geometry"]] for w in pits)]
            total = sum(m[0] for m in mids)
            start = (sum(m[0] * m[1][0] for m in mids) / total, sum(m[0] * m[1][1] for m in mids) / total)
            how = f"{how}, {total:.0f} m"
        else:
            start, run = longest_straight_middle(xy)
            how = f"longest straight, {run:.0f} m"
    _, i, t = nearest_on_ring(xy, start)

    n = len(ring)
    a, b = ring[i], ring[(i + 1) % n]
    s = (a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]))
    lap = [s] + [ring[(i + 1 + k) % n] for k in range(n)] + [s]
    # OSM points closer than a metre to the one before add nothing; drop them before filling gaps.
    kept = [lap[0]]
    for p in lap[1:-1]:
        if metres(kept[-1], p) >= 1.0:
            kept.append(p)
    if len(kept) > 1 and metres(kept[-1], lap[-1]) < 1.0:
        kept.pop()
    kept.append(lap[-1])
    points = [kept[0]]
    for p, q in zip(kept, kept[1:]):
        k = math.ceil(metres(p, q) / MAX_GAP_M)
        points += [(p[0] + (q[0] - p[0]) * m / k, p[1] + (q[1] - p[1]) * m / k) for m in range(1, k + 1)]
    points = [(round(p[0], 6), round(p[1], 6)) for p in points]
    km = sum(metres(p, q) for p, q in zip(points, points[1:])) / 1000

    return {
        "track": {
            "trackName": c["name"],
            "totalLength": c.get("length") or round(km, 3),
            "country": c["country"],
            "type": "Circuit",
            "coordinates": [{"lat": p[0], "lon": p[1]} for p in points],
        },
        "km": km, "direction": direction, "by_tags": by_tags, "start": how, "ring": xy, "plane": plane,
        "elements": elements,
    }


# ── Output ──

def dump(tracks):
    """One point per line, numbers in their shortest exact form so the shipped tracks keep their ids."""
    out = ["["]
    for k, t in enumerate(tracks):
        pts = t.get("coordinates") or []
        out.append("  {")
        out.append(f'    "trackName": {json.dumps(t["trackName"], ensure_ascii=False)},')
        out.append(f'    "totalLength": {json.dumps(t["totalLength"])},')
        out.append(f'    "country": {json.dumps(t["country"], ensure_ascii=False)},')
        out.append(f'    "type": {json.dumps(t["type"])},')
        if pts:
            out.append('    "coordinates": [')
            out += [f'      {{"lat": {p["lat"]!r}, "lon": {p["lon"]!r}}}' + ("," if j < len(pts) - 1 else "") for j, p in enumerate(pts)]
            out.append("    ]")
        else:
            out.append('    "coordinates": []')
        out.append("  }" + ("," if k < len(tracks) - 1 else ""))
    out.append("]")
    return "\n".join(out) + "\n"


def preview(result, path, size=420):
    from PIL import Image, ImageDraw
    plane = result["plane"]
    pts = [plane.xy(p["lat"], p["lon"]) for p in result["track"]["coordinates"]]
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    scale = (size - 20) / (max(max(xs) - min(xs), max(ys) - min(ys)) * 1.15 or 1)
    at = lambda p: (size / 2 + (p[0] - cx) * scale, size / 2 + 10 - (p[1] - cy) * scale)
    im = Image.new("RGB", (size, size + 20), "white")
    d = ImageDraw.Draw(im)
    for w in result["elements"]:
        d.line([at(plane.xy(g["lat"], g["lon"])) for g in w["geometry"]], fill=(190, 190, 190), width=2)
    d.line([at(p) for p in pts], fill="black", width=2)
    for k in range(1, 8):
        i = k * len(pts) // 8
        a, b = at(pts[i]), at(pts[min(i + 3, len(pts) - 1)])
        h = math.atan2(b[1] - a[1], b[0] - a[0])
        d.polygon([(a[0] + 10 * math.cos(h), a[1] + 10 * math.sin(h)), (a[0] + 7 * math.cos(h + 2.5), a[1] + 7 * math.sin(h + 2.5)),
                   (a[0] + 7 * math.cos(h - 2.5), a[1] + 7 * math.sin(h - 2.5))], fill=(0, 150, 0))
    s = at(pts[0])
    d.ellipse([s[0] - 5, s[1] - 5, s[0] + 5, s[1] + 5], fill="red")
    d.text((5, 3), f"{result['track']['trackName']}  {result['km']:.3f} km  {result['direction']}  start: {result['start']}", fill="black")
    im.save(path)


def main():
    cmd = sys.argv[1] if len(sys.argv) > 1 else "report"
    todo = circuits()
    if cmd == "fetch":
        for c in todo:
            els = fetch(c)["elements"]
            print(f"{c['key']:14s} {len(els)} ways")
        return
    results = []
    for c in todo:
        try:
            r = build(c)
        except (ValueError, RuntimeError, FileNotFoundError) as e:
            print(f"{c['key']:14s} SKIPPED {e}")
            continue
        off = f"{(r['km'] / c['length'] - 1) * 100:+.1f}%" if c.get("length") else "no official length"
        print(f"{c['key']:14s} {r['km']:7.3f} km ({off})  {len(r['track']['coordinates']):4d} points  {r['direction']}"
              f"{' (oneway tags)' if r['by_tags'] else ''}  start: {r['start']}")
        results.append(r)
    if cmd == "previews":
        os.makedirs(sys.argv[2], exist_ok=True)
        for r in results:
            preview(r, os.path.join(sys.argv[2], r["track"]["trackName"].replace("/", "-") + ".png"))
    elif cmd == "write":
        current = json.load(open(TRACKS, encoding="utf-8"))
        built = {r["track"]["trackName"]: r["track"] for r in results}
        names = {t["trackName"] for t in current}
        merged = [built[t["trackName"]] if t["trackName"] in built and not t.get("coordinates") else t for t in current]
        merged += [t for name, t in built.items() if name not in names]
        open(TRACKS, "w", encoding="utf-8", newline="\n").write(dump(merged))
        print(f"tracks.json: {len(merged)} tracks, {sum(len(t.get('coordinates') or []) for t in merged)} points")


if __name__ == "__main__":
    main()
