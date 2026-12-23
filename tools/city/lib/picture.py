"""Jobs for tools/preview: a place, a street, a district, drawn in seconds without the game."""
import glob, itertools, json, os, subprocess, tempfile
from statistics import mode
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


LEAST = 8               # cells of floor in one piece that make a storey: less is a landing or the top of a cupboard


def storeys(p, cells):
    """The storeys of a place by what is there, for shops are five high, homes four and offices six, and two houses on a lot need not agree: for each
    from the ground up the pieces of its floor, {(x, z): (height of the floor, height of what is over it)}. A piece is all one walks at one height without
    coming out from under a roof; it is of the storey over those it lies above. Where nobody is meant to get in (`note("closed", ...)`) is none."""
    shut = [b for k, b in p.notes if k == "closed"]
    solid = lambda s: s is not None and (B.is_full(s) or B.short(s).endswith(("_slab", "_stairs")))
    clear = lambda *c: (s := cells.get(c)) is None or not B.boxes(s)
    floor, high = {}, p.height + 1
    for (x, y, z), s in cells.items():
        if not (solid(s) and clear(x, y + 1, z) and clear(x, y + 2, z)) or B.short(s).startswith("roof_") or B.kind(s) == "stairs": continue
        if any(all(a[i] <= (x, y + 1, z)[i] <= b[i] for i in range(3)) for a, b in shut): continue
        over = next((k for k in range(y + 3, high) if solid(cells.get((x, k, z)))), None)
        if over: floor[x, y, z] = over
    out, of = [], {}
    for x, y, z in sorted(floor, key=lambda c: (c[1], c)):
        if (x, y, z) in of: continue
        piece, q = {(x, z)}, [(x, z)]
        while q:
            a, b = q.pop()
            for n in ((a + 1, b), (a - 1, b), (a, b + 1), (a, b - 1)):
                if (n[0], y, n[1]) in floor and n not in piece: piece.add(n); q.append(n)
        n = 1 + max((of.get((a, k, b), -1) for a, b in piece for k in range(y)), default=-1)
        while n < len(out) and y >= mode(top for _, top in max(out[n], key=len).values()): n += 1      # over a hall, or a room filled to the last cell
        for a, b in piece: of[a, y, b] = n if len(piece) >= LEAST else -1
        if len(piece) < LEAST: continue
        if n == len(out): out.append([])
        out[n].append({(a, b): (y, floor[a, y, b]) for a, b in piece})
    return out


def laid_open(p, cells, storey, ground):
    """What there is of one storey, each piece of it from its own floor to under its own ceiling, with the walls and what hangs on them; round the lowest the whole lot."""
    span, edge = {}, []
    for piece in storey:
        most = mode(top for _, top in piece.values())
        span.update({c: (y, min(top, most)) for c, (y, top) in piece.items()}); edge += [(c, 0, (next(iter(piece.values()))[0], most)) for c in sorted(piece)]
    for (x, z), n, v in edge:
        for c in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
            if c not in span and (ground or n < 3) and -1 <= c[0] <= p.w and -1 <= c[1] <= p.d: span[c] = v; edge.append((c, n + 1, v))
    return {(x, y, z): s for (x, y, z), s in cells.items() if (x, z) in span and (0 if ground else span[x, z][0]) <= y < span[x, z][1]}


def rooms(p, cells, stem):
    """What one sees on coming in: from the step inside every door and every front that stands open two wide or more, from the head of every flight of stairs, and along
    the longest line of an upper storey where none of those looks that far. The first number in a picture's name is the storey, as in those of the floors."""
    floors, shots, seen, many, far = storeys(p, cells), [], set(), {}, {}
    where = lambda x, y, z: next(((n, i) for n, storey in enumerate(floors) for i, piece in enumerate(storey) if piece.get((x, z), (None,))[0] == y), None)

    def sight(on, x, y, z, d):
        """How far one looks from there over that piece of floor."""
        return next((i for i in range(1, 16) if (c := (x + d[0] * i, z + d[1] * i)) not in floors[on[0]][on[1]] or (c[0], y + 2, c[1]) in cells), 16) - 1

    def shot(on, at, d, long=0):
        n = on[0] if on else 0
        many[n] = many.get(n, 0) + 1; far[on] = max(long, far.get(on, 0))
        shots.append(eye(f"{stem}-room{n}-{many[n]}.png", at, (at[0] + d[0] * 6, at[1] - 1.6, at[2] + d[1] * 6), 85, 1200, 800, fog=[40, 200]))
    is_door = lambda s: B.short(s).endswith("_door") or B.short(s) in ("shop_door_glass", "sliding_door_wood")
    for (x, y, z), s in sorted(cells.items(), key=lambda c: (c[0][1], c)):
        b, q = B.split(s)
        name = b.split(":")[1]
        if q.get("half") == "lower" and is_door(s):
            dx, dz = B.STEP[B.opposite(q["facing"])]
            if (x - abs(dz), y, z - abs(dx)) in seen: continue      # the other half of a pair
            seen.add((x, y, z)); on = where(x, y - 1, z) or where(x + dx, y - 1, z + dz)
            shot(on, (x + .5 + dx * .7, y + 1.62, z + .5 + dz * .7), (dx, dz), on and sight(on, x, y - 1, z, (dx, dz)) or 0)
        elif name.endswith("_stairs") and not name.startswith("roof") and y:
            dx, dz = B.STEP[q["facing"]]
            on = where(x + dx, y, z + dz)
            if not on or (x - abs(dz), y, z - abs(dx)) in seen or B.kind(cells.get((x - dx, y - 1, z - dz), B.AIR)) != "stairs": continue
            seen.add((x, y, z)); d = max(((dz, dx), (-dz, -dx), (dx, dz)), key=lambda d: sight(on, x, y, z, d))
            shot(on, (x + .5 + dx * .4, y + 2.6, z + .5 + dz * .4), d, sight(on, x, y, z, d))
    for i, piece in enumerate(floors[0] if floors else ()):
        def hole(x, z):
            """Whether the wall is open there with nothing before it."""
            if (x, z) not in piece: return False
            y = piece[x, z][0]
            return not ((x, y + 1, z) in cells or (x, y + 2, z) in cells) and ((x, y + 3, z) in cells or (x, y + 4, z) in cells) and not any(
                B.boxes(cells.get((x, h, k), B.AIR)) for h in (y + 1, y + 2) for k in range(z + 1, p.d))
        way_in = lambda x, z: hole(x, z) and all((x, z - k) in piece and not is_door(cells.get((x, piece[x, z][0] + 1, z - k), B.AIR)) for k in (1, 2, 3))         # one walks on into a room
        for z in range(p.d - 1, 2, -1):
            run = []
            for x in range(p.w + 1):
                if way_in(x, z) and (x, 0) not in seen: run.append(x); continue
                if len(run) > 1:
                    y, a, b = piece[run[0], z][0], run[0] - 1, x
                    low = lambda x: hole(x, z) and ((x, z - 1) in piece or (x, y + 2, z - 1) not in cells)          # as open, but for a counter or a crate behind it
                    while low(a): a -= 1
                    while low(b): b += 1
                    ends = [cells.get((e, y + 1, z)) for e in (a, b)]
                    if all(ends) and not any(map(is_door, ends)): shot((0, i), ((run[0] + x) / 2, y + 2.62, z - .2), (0, -1)); seen |= {(k, 0) for k in run}
                run = []
    for n, storey in enumerate(floors):
        for i, piece in enumerate(storey):
            long, x, y, z, d = max(((sight((n, i), x, y, z, d), x, y, z, d) for (x, z), (y, _) in piece.items() if (x, y + 2, z) not in cells for d in B.STEP.values()), default=(0,) * 5)
            if n and long > far.get((n, i), 0) + 2: shot((n, i), (x + .5, y + 2.6, z + .5), d)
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
    box = lambda x: ((x - 2, 0, -2), (x + p.w + 1, h, p.d + 1))
    if "front" in want: shots.append(eye(f"{stem}-front.png", (mid, 2.7, p.d + 12.5 + max(0, p.w - 16) * .6), (mid, min(h * .42, 7), p.d - 2), 80))
    if "street" in want: shots.append(eye(f"{stem}-street.png", (-7, 2.7, p.d + 7.5), (mid + 2, 5, p.d - 1), 72))
    if "air" in want: alone.append(iso(f"{stem}-air.png", 205, 30, cut=box(0)))
    if "back" in want: alone.append(iso(f"{stem}-back.png", 25, 30, cut=box(0)))
    apart = dict(cells)
    if "floors" in want:            # each storey beside the last, all in one job
        for n, storey in enumerate(storeys(p, cells)):
            ox = (n + 1) * (p.w + 8)
            apart.update({(x + ox, y, z): s for (x, y, z), s in laid_open(p, cells, storey, n == 0).items()})
            alone.append(iso(f"{stem}-floor{n}.png", 200, 58, 1100, 950, cut=box(ox)))
    if "rooms" in want: shots += rooms(p, cells, stem)
    clear = {k: v for k, v in around.items() if k[2] < p.d + 9 or k[1] == 0}      # nothing of the far kerb before the lens
    out = draw(clear, shots) if shots else []
    return out + (draw(apart, alone) if alone else [])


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


def made_up(belt_name, seed, places, asked_for=(), on=None):
    """A piece of town by the engine's rules: roads on a plan of lots, houses turned to the widest road, what hangs out before them, lots left bare, a highway
    across where the seed is odd. `M` main, `m` minor (a lane where the belt has lanes), `a` alley, `.` a lot; north is up. What is asked for by name chooses its lot
    before all others, on a road of the kind `on` if that is said, and the lots to its left and right are built on. It knows no levels, no neighbours alike, no corners
    (but for what is asked for). Gives its blocks, its plan, the road of each lot that has one, and who stands on the others:
    {(x, z): (place, x and z of its first lot, the side its front is on)}, None for an open one."""
    import random
    import town
    from streets import frontage, highway, kit, lots
    from .canvas import Canvas
    from .export import turned
    r = random.Random(seed)
    plan = PLANS[seed % len(PLANS)].strip().split("\n")
    w, d = len(plan[0]), len(plan)
    at = lambda x, z: plan[z][x] if 0 <= x < w and 0 <= z < d else None
    if belt_name not in town.BELTS: raise SystemExit(f"no town {belt_name}: there are {', '.join(town.BELTS)}")
    belt = town.BELTS[belt_name]
    key = {"M": "main", "m": "alley" if belt.get("lanes") else "minor", "a": "alley"}         # as `parts` in town.py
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
    share = {**town.shares(belt_name, [p for p in places if p.lots == (1, 1)]), **town.shares(belt_name, [p for p in places if p.lots != (1, 1)])}
    want = [(share[p.id] * (1 if p.lots == (1, 1) else .3), p) for p in places if share[p.id]]
    first = list(dict.fromkeys(p for n in asked_for for p in places if n in (p.id, p.group)))
    if lacks := [n for n in asked_for if not any(n in (p.id, p.group) for p in first)]: raise SystemExit(f"no place {', '.join(lacks)}")
    if on and on not in key.values(): raise SystemExit(f"{belt_name} has no {on} roads, only {' and '.join(dict.fromkeys(key.values()))}")
    if not want: raise SystemExit(f"no place comes in {belt_name}")
    rank = {"M": 3, "m": 2, "a": 1}
    front = {"s": 0, "w": 1, "n": 2, "e": 3}

    def site(p, x, z):
        """The side its front would be on there and the lots it would take; None where it does not go."""
        for side in sorted("swne", key=lambda k: -rank.get(at(x + sides[k][0], z + sides[k][1]), 0)):
            lw, ld = p.lots if side in "sn" else p.lots[::-1]
            spots = [(x + i, z + j) for i in range(lw) for j in range(ld)]
            if all(at(*c) == "." and c not in taken for c in spots): return side, spots

    def settle(p, x, z, side, spots): taken.update(spots); lay(p, x, z, front[side]); houses.append((p, x, z, spots)); ways.update({c: side for c in spots})

    def sites(p):
        """Every way it can stand, its front on the widest road there: how good that is, x and z of its first lot, the side, its lots, those to its left and right."""
        wide, deck = town.one_of(p, town.WIDE), d - 3 if seed % 2 else None
        small = not wide and frontage.kind_of(p) != "office"           # what it mostly has: offices stand on main roads, the most of all else on smaller ones
        for x, z in ((x, z) for z in range(d) for x in range(w)):
            got = []
            for side, (dx, dz) in sides.items():
                lw, ld = p.lots if side in "sn" else p.lots[::-1]
                spots = [(x + i, z + j) for i in range(lw) for j in range(ld)]
                if any(at(*c) != "." or c in taken for c in spots): continue
                road = max((at(a + dx, b + dz) or "" for a, b in spots), key=lambda c: rank.get(c, 0))
                a, b = x + (lw - 1) * (dx > 0), z + (ld - 1) * (dz > 0)
                ends = [c for c in ((a - abs(dz), b - abs(dx)), (a + abs(dz) * lw, b + abs(dx) * ld)) if at(*c) == "."]
                c = p.corner and sides[B.turn_side(p.corner, front[side])[0]]
                good = (not c or at(x + c[0], z + c[1]) in key, (key.get(road) != "main") == small, deck not in (z, z + ld - 1, b + dz), len(ends),
                        key.get(road) == "minor", not next_to & set(spots), side in "sw")            # the sun of the pictures is in the south-west
                got.append((rank.get(road, 0), good, x, z, side, spots, ends, key.get(road)))
            most = max((g[0] for g in got), default=0)
            yield from (g[1:7] for g in got if most and g[0] == most and (not wide or g[7] == "main") and on in (None, g[7]))
    next_to = set()
    for p in sorted(first, key=lambda p: -p.lots[0] * p.lots[1]):
        if best := max(sites(p), key=lambda g: g[0], default=None): settle(p, *best[1:5]); next_to |= set(best[5]); continue
        if on not in (None, "main") and town.one_of(p, town.WIDE): try_ = ["it comes on main roads alone (WIDE in town.py)"]
        else: try_ = ["ask for fewer at once"] * (len(first) > 1) + (["leave --on out"] * bool(on) if seed % 2 else ["try an odd seed, whose plan has alleys and room for 2 by 2 lots"])
        print(f"  no lot left for {p.id}" + (f" on a road of the kind {on}" if on else "") + ": " + ", or ".join(try_))
    if first: want = [(q, p) for q, p in want if p.group not in {o.group for o in first}] or want
    for z in range(d):
        for x in range(w):
            if at(x, z) != "." or (x, z) in taken: continue
            near = (x, z) in next_to
            if r.random() > belt["built"] and not near:
                lay(draw_one([(q * town.fits(belt_name, kinds), s) for q, kinds, s in lots.lots() if town.fits(belt_name, kinds)]), x, z); continue
            for _ in range(99 if near else 8):
                p = draw_one(want); got = site(p, x, z)
                if got: break
            else: continue
            settle(p, x, z, *got)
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
    if seed % 2:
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
    every = [(x, z) for z in range(d) for x in range(w)]
    return cells, plan, {c: key[at(*c)] for c in every if at(*c) in key}, {c: (*asked[c][:3], ways[c]) if c in asked else None for c in every if at(*c) == "."}


def district(args, places, out):
    """A made-up piece of town from the air and along its smaller streets, and each place that was asked for from over the way; or only where each stands."""
    import random
    names = args.with_.split(",") if args.with_ else []
    if args.eye and not args.to: raise SystemExit("--from wants a --to")
    if args.on and not names: raise SystemExit("--on says on what road the places of --with are to stand")
    cells, plan, roads_, who = made_up(args.town, args.seed, places, names, args.on)
    r, sides = random.Random(args.seed), {"w": (-1, 0), "e": (1, 0), "n": (0, -1), "s": (0, 1)}
    stem = f"{out}/district-{args.town}-{args.seed}" + (f"-{args.on}" if args.on else "")
    if args.eye: return print("  " + draw(cells, [eye(f"{stem}-custom.png", _point(args.eye), _point(args.to), args.fov)])[0])
    shots = [iso(f"{stem}-air.png", 200, 42, 2000, 1500)]
    beside = lambda c: f"a road ({roads_[c]})" if c in roads_ else "the edge of the plan" if c not in who else who[c][0].id if who[c] else "an open lot"
    say = lambda c: ",".join(f"{v:g}" for v in c)
    for p, x, z, side in dict.fromkeys(v for v in who.values() if v and ({v[0].id, v[0].group} & set(names) or not names and args.no_pictures)):
        (dx, dz), (lw, ld) = sides[side], p.lots if side in "sn" else p.lots[::-1]
        mx, mz = 16 * x + 8 * lw * (1 + dx), 16 * z + 8 * ld * (1 + dz)            # the middle of its front, at the pavement
        road = min((roads_[c] for i in range(lw) for j in range(ld) if (c := (x + i + dx, z + j + dz)) in roads_), key=("main", "minor", "alley").index, default="none")
        a, b = x + (lw - 1) * (dx > 0), z + (ld - 1) * (dz > 0)
        ends = [beside((a - abs(dz), b - abs(dx))), beside((a + abs(dz) * lw, b + abs(dx) * ld))][::1 if side in "sw" else -1]
        at, look = (mx + dx * 10.5 + dz * 7, 2.7, mz + dz * 10.5 - dx * 7), (mx - dx * 3, 4.5, mz - dz * 3)
        print(f"  {p.id} stands at {16 * x},{16 * z}, its front to the {B.SIDES['nesw'.index(side)]}, on a road of the kind {road}, left of it {ends[0]}, right of it {ends[1]} (--from {say(at)} --to {say(look)})")
        shots.append(eye(f"{stem}-{p.id}.png", at, look, 80))
    if args.no_pictures: return
    walk = [c for c, k in roads_.items() if plan[c[1]][c[0]] != "M"]
    for i, (x, z) in enumerate(walk[::max(1, len(walk) // 5)][:6]):
        ways_ = [k for k, (dx, dz) in sides.items() if (x + dx, z + dz) in roads_]
        dx, dz = sides[r.choice(ways_)]
        mx, mz = 16 * x + 8, 16 * z + 8
        shots.append(eye(f"{stem}-street{i + 1}.png", (mx - dx * 7 + dz * 2.5, 2.7, mz - dz * 7 + dx * 2.5), (mx + dx * 20, 5.5, mz + dz * 20), 75))
    for f in draw(cells, shots): print("  " + f)


def where_people_walk(s): return getattr(s, "walked", True)
