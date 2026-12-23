"""Jobs for tools/preview: a place, a street, a district, drawn in seconds without the game."""
import glob, itertools, json, os, subprocess, tempfile
from . import blocks as B

_jobs = itertools.count()
SKY = {"fog": [60, 260], "ambient": .5, "sun": [-.45, .8, .5]}


def scene(cells):
    """{(x, y, z): state} -> a scene, big runs of one block as boxes to keep the job small."""
    left, out, rest = dict(cells), [], []
    for (x, y, z) in sorted(cells):
        s = left.pop((x, y, z), None)
        if s is None or s in B.NOTHING or s.startswith("apoc_raid:spawn_marker"): continue      # unseen in the game
        n = x
        while left.get((n + 1, y, z)) == s: n += 1; del left[n, y, z]
        if n - x > 2: out.append({"fill": s, "from": [x, y, z], "to": [n, y, z]})
        else: rest += [[s, i, y, z] for i in range(x, n + 1)]
    return out + [{"blocks": rest, "at": [0, 0, 0]}]


def draw(cells, shots, job=None):
    job = job or os.path.join(tempfile.gettempdir(), f"apoc-city-{os.getpid()}-{next(_jobs)}.json")
    for s in shots: os.makedirs(os.path.dirname(os.path.abspath(s["out"])), exist_ok=True)
    os.makedirs(os.path.dirname(os.path.abspath(job)), exist_ok=True)
    with open(job, "w", encoding="utf-8") as f: json.dump({"scene": scene(cells), "shots": shots}, f)
    bash = "C:/Program Files/Git/bin/bash.exe"
    p = subprocess.run([bash if os.path.exists(bash) else "bash", f"{B.ROOT}/tools/preview/preview.sh".replace("\\", "/"), job.replace("\\", "/")],
                       capture_output=True, text=True, encoding="utf-8", errors="replace")
    if p.returncode: raise SystemExit(p.stdout + p.stderr)
    return [s["out"] for s in shots]


def eye(out, at, look, fov=70, w=1500, h=950, **more):
    return {"out": out.replace("\\", "/"), "eye": list(at), "look": list(look), "fov": fov, "width": w, "height": h, **SKY, **more}


def iso(out, yaw=35, pitch=35, w=1500, h=1000, cut=None, **more):
    s = {"out": out.replace("\\", "/"), "yaw": yaw, "pitch": pitch, "width": w, "height": h, "sun": [-.45, .8, .5], "ambient": .5, **more}
    if cut: s["cut"] = [list(cut[0]), list(cut[1])]
    return s


def _point(text): return tuple(float(v) for v in text.split(","))


def street_before(p, roads):
    """The road a place looks on to, one part for each lot, and the pavement beyond it; blank fronts to its left and right."""
    out = {}
    got = [s for k, shape, _, s in roads.streets() if k == "minor" and "straight_quiet" in s.id]
    for i in range(-1, p.lots[0] + 1):
        s = got[(i * 5 + 3 + len(p.id)) % len(got)]
        for (x, y, z), v in s.joined().items(): out[x + 16 * i, y, z + p.d] = v
    for i, x0 in enumerate((-16, p.w)):
        for x in range(x0, x0 + 16):
            for z in range(3, p.d - 1):
                for y in range(0, 9 + 3 * i):
                    if x in (x0, x0 + 15) or z in (3, p.d - 2) or y in (0, 8 + 3 * i): out[x, y, z] = "apoc_facility:weathered_concrete"
    return out


def rooms(p, cells, stem):
    """What one sees on coming in: from the step inside every door, and from the head of every flight of stairs."""
    shots, n, seen = [], 0, set()
    for (x, y, z), s in sorted(cells.items()):
        b, q = B.split(s)
        name = b.split(":")[1]
        if q.get("half") == "lower" and (name.endswith("_door") or name in ("shop_door_glass", "sliding_door_wood")):
            dx, dz = B.STEP[B.opposite(q["facing"])]
            if (x - abs(dz), y, z - abs(dx)) in seen: continue      # the other half of a pair
            seen.add((x, y, z)); at = (x + .5 + dx * .7, y + 1.62, z + .5 + dz * .7)
        elif name.endswith("_stairs") and not name.startswith("roof") and y % 6 == 0 and y:
            dx, dz = B.STEP[q["facing"]]
            at = (x + .5 + dx * .4, y + 2.6, z + .5 + dz * .4)
            free = lambda d: next((i for i in range(1, 12) if (x + d[0] * i, y + 2, z + d[1] * i) in cells), 12)
            dx, dz = max(((dz, dx), (-dz, -dx), (dx, dz), (-dx, -dz)), key=free)
        else: continue
        n += 1
        shots.append(eye(f"{stem}-room{n}.png", at, (at[0] + dx * 6, at[1] - 1.6, at[2] + dz * 6), 85, 1200, 800, fog=[40, 200]))
    return shots


def of_place(p, roads, stem, args):
    from kits import flank
    cells = {**p.joined(), **flank.outside(p)}
    mid, h = p.w / 2, p.height
    around = {**street_before(p, roads), **cells}
    if args.eye: return draw(around, [eye(f"{stem}-custom.png", _point(args.eye), _point(args.to or f"{mid},3,{p.d / 2}"), args.fov)])
    want = args.only.split(",") if args.only else ["front", "street", "air", "back", "floors"]
    for k in {"rooms", "floors"} & set(want):
        for old in glob.glob(f"{stem}-{k[:-1]}*.png"): os.remove(old)
    shots, alone = [], []
    if "front" in want: shots.append(eye(f"{stem}-front.png", (mid, 2.7, p.d + 12.5 + max(0, p.w - 16) * .6), (mid, min(h * .42, 7), p.d - 2), 80))
    if "street" in want: shots.append(eye(f"{stem}-street.png", (-7, 2.7, p.d + 7.5), (mid + 2, 5, p.d - 1), 72))
    if "air" in want: alone.append(iso(f"{stem}-air.png", 205, 30))
    if "back" in want: alone.append(iso(f"{stem}-back.png", 25, 30))
    if "floors" in want:
        n = (h + 5) // 6
        for f in range(n): alone.append(iso(f"{stem}-floor{f}.png", 200, 58, 1100, 950, cut=((0, 6 * f, 0), (p.w - 1, 6 * f + 4, p.d - 1))))
    if "rooms" in want: shots += rooms(p, cells, stem)
    clear = {k: v for k, v in around.items() if k[2] < p.d + 9 or k[1] == 0}      # nothing of the far kerb before the lens
    out = draw(clear, shots) if shots else []
    return out + (draw(cells, alone) if alone else [])


def sheet(parts, stem, across=4, far=20, yaw=195):
    """Parts of 16 by 16 beside each other, seen from above; the names in the order they lie."""
    cells = {}
    for i, s in enumerate(parts):
        ox, oz = i % across * far, i // across * far
        for (x, y, z), v in s.joined().items(): cells[x + ox, y, z + oz] = v
    for i in range(0, len(parts), across): print("  " + " | ".join(s.id for s in parts[i:i + across]))
    return draw(cells, [iso(f"{stem}.png", yaw, 48, 2000, 1500)])


def roads(kind, out):
    """All versions of one kind of road, checked and drawn: minor, main, alley, highway, other; or one shape of it: minor/straight."""
    import town
    from . import check
    groups = {}
    for where, shape, s in town.street_parts():
        if where == kind.split("/")[0] and shape.startswith(kind[len(where) + 1:]): groups.setdefault(shape, []).append(s)
    if not groups: raise SystemExit(f"no roads {kind}")
    bad = 0
    for shape, parts in groups.items():
        for s in parts:
            r = check.street(s) if where_people_walk(s) else None
            if r: print("\n".join(r.lines())); bad += len(r.errors)
        for f in sheet(parts, f"{out}/roads-{kind.split('/')[0]}-{shape}", yaw=125 if where == "front" else 195): print("  " + f)
    return bad


PLANS = ["""
......
MMMMMM
.m....
.m.mmm
.m.m..
.mmm.a
...m.a""", """
...m..
MMMMMM
...m..
.a.m..
.a.mmm
.aam..
...m.."""]
TURN = {"straight": {"we": 0, "ns": 1}, "end": {"w": 0, "n": 1, "e": 2, "s": 3}, "bend": {"nw": 0, "en": 1, "es": 2, "sw": 3},
        "t": {"enw": 0, "ens": 1, "esw": 2, "nsw": 3}, "all": {"ensw": 0}, "none": {"": 0}}


def frontage_of(p, quarter, lx, lz, to, width):
    """What a house, turned so often, has before the lot (lx, lz) of it on the side of its road: `to` is where the house lies, as the road sees it."""
    from streets import frontage
    from .canvas import turned_xz
    w, d = p.lots if quarter % 2 == 0 else p.lots[::-1]
    side = {"w": "east", "e": "west", "n": "south", "s": "north"}[to]
    k = (2 - B.SIDES.index(side)) % 4
    i, _ = turned_xz(lx, lz, w, d, k)
    got = frontage.sides(p)[(quarter + k) % 4][i]
    return got and frontage.of_house(frontage.kind_of(p), *got, width, p.fronts, 9)


def hung_of(p, quarter, lx, lz, to):
    """What hangs on the wall of that lot of it on that side: a strip one deep."""
    from .canvas import turned_xz
    w, d = p.lots if quarter % 2 == 0 else p.lots[::-1]
    k = (2 - B.SIDES.index({"w": "east", "e": "west", "n": "south", "s": "north"}[to])) % 4
    return p.hung.get((("south", "east", "north", "west")[(quarter + k) % 4], turned_xz(lx, lz, w, d, k)[0]))


def district(args, places, out):
    """A made-up piece of town, by the engine's rules: roads on a plan of lots, houses turned to the widest road, what hangs out before
    them, lots left bare, a highway across. `M` main, `m` minor, `a` alley, `.` a lot. North is up."""
    import random
    import town
    from streets import frontage, highway, kit, lots
    from .canvas import Canvas
    from .export import turned
    r = random.Random(args.seed)
    plan = PLANS[args.seed % len(PLANS)].strip().split("\n")
    w, d = len(plan[0]), len(plan)
    at = lambda x, z: plan[z][x] if 0 <= x < w and 0 <= z < d else None
    key = {"M": "main", "m": "minor", "a": "alley"}
    parts = {}
    for k, shape, weight, s in town.roads.streets(): parts.setdefault((k, shape), []).append((weight, s))
    draw_one = lambda items: r.choices([v for *_, v in items], [i[0] for i in items])[0]
    cells = {}

    def lay(part, x, z, quarter=0, y=0):
        got, _ = turned(part, quarter)
        for (cx, cy, cz), l in got.items():
            c = (16 * x + cx, y + cy, 16 * z + cz)
            s = l.one(c)
            if s == B.NOTHING[1]: cells.pop(c, None)
            elif s != B.AIR: cells[c] = s
        if "lines" in getattr(part, "meta", {}):
            of, open_ = part.meta["lines"].split("_")
            to = "".join(sorted(("wnes"[("wnes".index(k) + quarter) % 4] for k in open_), key="wens".index))
            if f"{of}_{to}" in over: lay(over[f"{of}_{to}"], x, z)
    over = {s.id.split("/")[1]: s for s in kit.all_lines()}
    sides = {"w": (-1, 0), "e": (1, 0), "n": (0, -1), "s": (0, 1)}
    for z in range(d):
        for x in range(w):
            c = at(x, z)
            if c == ".": continue
            joins = "".join(sorted(k for k, (dx, dz) in sides.items() if (n := at(x + dx, z + dz)) in key or n is None))
            if c == "M": joins = "".join(k for k in joins if at(x + sides[k][0], z + sides[k][1]) in ("M", None))
            shape = next(k for k, v in TURN.items() if joins in v or joins == "sn" or (joins == "ew" and k == "straight"))
            quarter = 0 if joins == "ew" else TURN[shape].get(joins, 0)
            lay(draw_one(parts[key[c], shape]), x, z, quarter)
            if c == "M":
                for q, k in enumerate("wnes"):
                    if at(x + sides[k][0], z + sides[k][1]) in ("m", "a"): lay(r.choice(town.connectors()), x, z, q)
    taken, houses, ways = set(), [], {}
    share = {**town.shares(args.town, [p for p in places if p.lots == (1, 1)]), **town.shares(args.town, [p for p in places if p.lots != (1, 1)])}
    want = [(share[p.id] * (1 if p.lots == (1, 1) else .3), p) for p in places if share[p.id]]
    belt = town.BELTS[args.town]
    if not want: raise SystemExit(f"no place comes in {args.town}")
    rank = {"M": 3, "m": 2, "a": 1}
    front = {"s": 0, "w": 1, "n": 2, "e": 3}
    for z in range(d):
        for x in range(w):
            if at(x, z) != "." or (x, z) in taken: continue
            if r.random() > belt["built"]:
                lay(draw_one([(q * town.fits(args.town, kinds), s) for q, kinds, s in lots.lots() if town.fits(args.town, kinds)]), x, z); continue
            order = list(want)
            for _ in range(8):
                p = draw_one(order)
                for side in sorted("swne", key=lambda k: -rank.get(at(x + sides[k][0], z + sides[k][1]), 0)):
                    lw, ld = p.lots if side in "sn" else p.lots[::-1]
                    spots = [(x + i, z + j) for i in range(lw) for j in range(ld)]
                    if all(at(*c) == "." and c not in taken for c in spots): break
                else: continue
                break
            else: continue
            taken |= set(spots); lay(p, x, z, front[side]); houses.append((p, x, z, spots)); ways.update({c: side for c in spots})
    asked = {}
    for p, x, z, spots in houses: asked.update({c: (p, x, z, front) for c in spots})
    families = {}
    for width, what, c in frontage.families(): families.setdefault((width, what), []).append(c)
    for z in range(d):
        for x in range(w):
            if at(x, z) not in key: continue
            width, laid = "main" if at(x, z) == "M" else "lane", []
            for q, k in enumerate("wnes"):
                hx, hz = x + sides[k][0], z + sides[k][1]
                if at(hx, hz) != ".": continue
                what = asked.get((hx, hz))
                strips = families[width, "side" if what else "lot"]
                if what:
                    p, px, pz, _ = what
                    turn = front[ways[hx, hz]]
                    got = frontage_of(p, turn, hx - px, hz - pz, k, width)
                    if got: strips = got
                    hung = hung_of(p, turn, hx - px, hz - pz, k)
                    if hung:
                        wide = Canvas(16, 16); wide.cells = dict(hung.cells); lay(wide, x, z, q)
                wide = Canvas(16, 16); wide.cells = dict(r.choice(strips).cells)
                lay(wide, x, z, q); laid.append(k)
            for q, pair in enumerate(("wn", "ne", "es", "sw")):
                if width == "lane" and set(pair) <= set(laid):
                    wide = Canvas(16, 16); wide.cells = dict(r.choice(families["lane", "corner"]).cells); lay(wide, x, z, q)
    if args.seed % 2:
        row = d - 3 if any(at(x, d - 3) for x in range(w)) else 2
        spans = [(q, s) for kind, q, s in highway.decks() if kind == "bridge"]
        piers = {"apoc_city:" + c.id: c for c in highway.piers()}
        fall = r.randrange(w)           # one break in all of it, as in the game
        for x in range(w):
            s = draw_one([(q, s) for q, s in spans if s.meta.get("broken", False) == (x == fall)])
            pier = piers[s.meta["piers"]]; high = pier.height
            for c in [c for c in cells if c[0] // 16 == x and c[2] // 16 == row and c[1] >= 12]: del cells[c]
            if hasattr(s, "below"):
                for c in [c for c in cells if c[0] // 16 == x and c[2] // 16 == row and c[1] > 0]: del cells[c]
                lay(s.below, x, row)
            else:
                for (cx, cy, cz), l in sorted(pier.cells.items(), key=lambda i: -i[0][1]):
                    y = 11 - (high - 1 - cy)
                    if y > 0 and (16 * x + cx, y, 16 * row + cz) not in cells: cells[16 * x + cx, y, 16 * row + cz] = l.state
            lay(s, x, row, 0, 12)
    stem = f"{out}/district-{args.town}-{args.seed}"
    if args.eye: return print("  " + draw(cells, [eye(f"{stem}-custom.png", _point(args.eye), _point(args.to), args.fov)])[0])
    shots = [iso(f"{stem}-air.png", 200, 42, 2000, 1500)]
    walk = [(x, z) for z in range(d) for x in range(w) if at(x, z) in ("m", "a")]
    for i, (x, z) in enumerate(walk[::max(1, len(walk) // 5)][:6]):
        ways_ = [k for k, (dx, dz) in sides.items() if at(x + dx, z + dz) in key]
        dx, dz = sides[r.choice(ways_)]
        mx, mz = 16 * x + 8, 16 * z + 8
        shots.append(eye(f"{stem}-street{i + 1}.png", (mx - dx * 7 + dz * 2.5, 2.7, mz - dz * 7 + dx * 2.5), (mx + dx * 20, 5.5, mz + dz * 20), 75))
    for f in draw(cells, shots): print("  " + f)


def where_people_walk(s): return getattr(s, "walked", True)
