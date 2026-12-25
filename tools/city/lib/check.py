"""Looks a canvas over before it goes into the game. `errors` stop the generator, `notes` are for the builder to weigh."""
import math, re
from . import blocks as B, signs
from .canvas import STOREY, Look, look, turned_xz
from .walk import DROP, ENEMY, JUMP, PLAYER, SUB, UP, Ground, Walk, groups

MOST_A_LOT, FEWEST_A_LOT = 12, 2
OUT_OF_PLACE = re.compile(r"^(white|light_gray|gray|black)_concrete$|quartz|^iron_bars$|^glass(_pane)?$|_stained_glass|diamond|gold_block|purpur|prismarine"
                          r"|^(dark_)?oak_|^spruce_|^birch_|^stripped_|^grass_block$|^(coarse_)?dirt$|^mud$|^soul_soil$|^coal_block$|terracotta|blackstone|basalt|^cobblestone|stone_brick")
FLOOR, CEILING, WALL = B.FLOOR, B.CEILING, B.WALL
PINNED = {"briefing_board", "military_bulletin_board", "quarantine_notice_board", "bunker_wall_clock", "fire_extinguisher"}        # they hang on a wall, and `WALL` has none of them
POSTS = {"timber_post", "steel_post"}
MAY_BE_THERE = re.compile("railing$|^balcony_panel$|^concrete_rubble$")         # right before a door: the edge of a narrow balcony, what fell down


class Report:
    def __init__(self, name):
        self.name, self.errors, self.notes, self.facts = name, [], [], {}

    def error(self, text): self.errors.append(text)
    def note(self, text): self.notes.append(text)

    def lines(self):
        head = f"{self.name}: " + ", ".join(f"{k} {v}" for k, v in self.facts.items())
        return [head] + [f"  ERROR {e}" for e in self.errors] + [f"  note  {n}" for n in self.notes]


def things(c, r):
    """Big things and doors are whole."""
    for (x, y, z), l in sorted(c.cells.items()):
        for _, s in l.options:
            block, p = B.split(s)
            name = block.split(":")[1]
            if name in B.BIG:
                w, h, d = B.BIG[name]
                if len(l.options) > 1 and w * h * d > 1: r.error(f"{name} at {x},{y},{z} is one of several looks: the halves would not agree"); continue
                part, k = int(p.get("part", 0)), B.SIDES.index(p["facing"])
                nx, nz = turned_xz(part % w, part // w // h, w, d, k)
                ox, oy, oz = x - nx, y - part // w % h, z - nz
                for q in B.parts_of(name):
                    qx, qz = turned_xz(q % w, q // w // h, w, d, k)
                    at = (ox + qx, oy + q // w % h, oz + qz)
                    got = c.get(*at)
                    if got is None or B.block_of(got) != block or B.split(got)[1].get("part", "0") != str(q) or B.split(got)[1]["facing"] != p["facing"]:
                        r.error(f"{name} at {ox},{oy},{oz} lacks its cell {at} (there: {got})"); break
            elif p.get("half") in ("lower", "upper"):
                if len(l.options) > 1: r.error(f"{name} at {x},{y},{z} is one of several looks: the halves would not agree"); continue
                other = c.get(x, y + (1 if p["half"] == "lower" else -1), z)
                want = B.join(block, {**p, "half": "upper" if p["half"] == "lower" else "lower"})
                if other != want: r.error(f"half a {name} at {x},{y},{z}: over or under it is {other}")


def holds(c, r):
    """Nothing floats: all hangs together with the ground, and what needs a floor, a wall or a ceiling has one."""
    full = lambda x, y, z: (s := c.get(x, y, z)) is not None
    lets = [b for k, b in c.notes if k == "float"]
    free = lambda p: any(all(a[i] <= p[i] <= b[i] for i in range(3)) for a, b in lets)
    for (x, y, z), l in sorted(c.cells.items()):
        s = l.state
        if s in B.NOTHING or y == 0: continue
        name = B.short(s)
        p = B.split(s)[1]
        if free((x, y, z)): continue
        if name == "rebar_burst" and p["facing"] in B.STEP:         # iron that sticks out of the edge of a slab
            dx, dz = B.STEP[B.opposite(p["facing"])]
            if full(x + dx, y, z + dz): continue
        if name in FLOOR and p.get("half") != "upper":
            part = int(p.get("part", 0)); w, h, d = B.BIG.get(name, (1, 1, 1))
            if part // w % h == 0:
                under = c.get(x, y - 1, z)
                if under is None or not any(b[4] >= 8 for b in B.boxes(under)) and B.short(under) not in FLOOR: r.error(f"{name} at {x},{y},{z} stands on {under and B.short(under)}")
        elif name in CEILING:
            if not full(x, y + 1, z): r.error(f"{name} at {x},{y},{z} hangs from nothing")
        elif name in WALL and (name not in B.BIG or p.get("part") == "1"):
            dx, dz = B.STEP[B.opposite(p["facing"])]
            if 0 <= x + dx < c.w and 0 <= z + dz < c.d and not full(x + dx, y, z + dz): r.error(f"{name} at {x},{y},{z}, facing {p['facing']}, has nothing behind it")
    left = {p for p, l in c.cells.items() if l.state not in B.NOTHING}
    seen = {p for p in left if p[1] == 0}
    q = list(seen)
    while q:
        for n in c.beside(*q.pop()):
            if n in left and n not in seen: seen.add(n); q.append(n)
    loose = sorted(p for p in left - seen if not free(p))
    if loose:
        names = sorted({B.short(c.get(*p)) for p in loose})
        r.error(f"{len(loose)} blocks hang in the air: {', '.join(names[:6])} from {loose[0]} to {loose[-1]}")


def slips(c, r):
    """What holds and yet looks wrong: a board in the air before a doorway; a post in the place of a wall's block, with a slot on each side of it one sees through;
    a door with a thing right before it; an advertisement painted over two walls, or over a window."""
    full, posts, adverts = lambda x, y, z: (s := c.get(x, y, z)) is not None and B.is_full(s), {}, {}
    for (x, y, z), l in sorted(c.cells.items()):
        name, p = B.short(l.state), B.split(l.state)[1]
        if name in PINNED:
            dx, dz = B.STEP[B.opposite(p["facing"])]; behind = c.get(x + dx, y, z + dz)
            if 0 <= x + dx < c.w and 0 <= z + dz < c.d and (behind is None or behind not in B.NOTHING and "hinge=" in behind): r.note(f"{name} at {x},{y},{z}, facing {p['facing']}, has no wall behind it: it hangs in the air, or in a doorway")
        elif name in POSTS and p.get("axis", "y") == "y":
            if any(full(x + a, y, z + b) and full(x - a, y, z - b) and not full(x + b, y, z + a) and not full(x - b, y, z - a) for a, b in ((1, 0), (0, 1))): posts.setdefault((name, x, z), y)
        elif "hinge" in p and p.get("half") == "lower" and p.get("facing") in B.STEP:
            for dx, dz in (B.STEP[p["facing"]], B.STEP[B.opposite(p["facing"])]):
                before = c.get(x + dx, y, z + dz)
                if before and not B.is_full(before) and "hinge=" not in before and B.kind(before) != "stairs" and not MAY_BE_THERE.search(B.short(before)) and any(b[4] > 8 for b in B.boxes(before)):
                    r.note(f"{name} at {x},{y},{z} opens on to {B.short(before)} at {x + dx},{y},{z + dz}")
        elif name.startswith("wall_advert_"):
            w, h, d = B.BIG[name]; part = int(p["part"]); dx, dz = B.STEP[B.opposite(p["facing"])]
            nx, nz = turned_xz(part % w, part // w // h, w, d, B.SIDES.index(p["facing"]))
            if 0 <= x + dx < c.w and 0 <= z + dz < c.d: adverts.setdefault((name, x - nx, y - part // w % h, z - nz), set()).add(B.short(c.get(x + dx, y, z + dz) or "air").removesuffix("_worn"))
    for (name, x, y, z), on in adverts.items():
        if len(on - {"weathered_concrete"}) > 1: r.note(f"{name} at {x},{y},{z} is painted over {' and '.join(sorted(on))}: it belongs on one wall")
    for (name, x, z), y in posts.items(): r.note(f"{name} at {x},{y},{z} stands in the line of a wall in place of its block: one sees through on both sides of it")


def ways(c, r, apron=3):
    """From the street to every room and storey and back, for one two blocks high; ladders and tighter places for a player."""
    cells = c.joined()
    g = Ground(cells, c.w, c.d, apron)
    shut = [b for k, b in c.notes if k == "closed"]
    start = lambda w: [(x, z, UP) for x in range(w.n) for z in range(c.d * SUB, w.m) if UP in w.stand[x][z]]
    w = Walk(g, ENEMY)
    got = w.reach(start(w))
    me = Walk(g, PLAYER, ladders=True, drop=7 * UP)        # a player may jump and take the hurt
    mine = me.reach(start(me))
    me.drop = 99 * UP           # who climbed out of a broken window on to a ledge can still jump, whatever comes of it: a trap is a hole
    back = me.back(me.reach(mine), start(me))
    me.drop = 7 * UP
    cover = {}
    for (x, y, z), s in cells.items():
        if B.boxes(s): cover.setdefault((x, z), []).append(y)

    def cell(a): return (a[0] * 2 + 3) // (2 * SUB), a[2] / UP, (a[1] * 2 + 3) // (2 * SUB)

    def floor(a):
        """Whether it is a floor someone is meant to walk, and whether it is under a roof."""
        x, y, z = cell(a)
        s = cells.get((x, math.ceil(y) - 1, z))
        if B.short(cells.get((x, math.ceil(y), z)) or "minecraft:air") in B.OPEN_WHEN_BROKEN: return None           # the sill of a broken window
        if s is None or z >= c.d or B.short(s).startswith("roof_") or not (B.is_full(s) or B.kind(s) == "stairs" or B.short(s).endswith("_slab")): return None
        if any(all(b[0][i] <= (x, y, z)[i] <= b[1][i] for i in range(3)) for b in shut): return None
        return any(k >= y + 1.5 for k in cover.get((x, z), ()))
    lost = {a for a in me.all() - mine if floor(a) or (floor(a) is False and a[2] == UP)}
    for one in groups(lost):
        x, y, z = cell(one[len(one) // 2])
        if len(one) < (4 if (y - 1) % STOREY < 1 else 24): continue         # off a storey's floor: the top of a broken wall, a ledge
        r.error(f"no way for a player into {'a room' if floor(one[0]) else 'the yard'} at {x},{y:g},{z} ({len(one) / 16:.1f} m2)")
    hard = {a for a in w.all() - got if floor(a) and a in mine}
    for one in groups(hard):
        if len(one) < 16: continue
        x, y, z = cell(one[len(one) // 2])
        r.error(f"enemies cannot come to {x},{y:g},{z} ({len(one) / 16:.1f} m2): too low or up a ladder only")
    trap = {a for a in mine - back if cell(a)[2] < c.d}
    for one in groups(trap):
        if len(one) >= 4:
            x, y, z = cell(one[0]); r.error(f"one can fall to {x},{y:g},{z} and not come out again")
    inside = {}
    for a in got:
        if floor(a): inside.setdefault(int((a[2] / UP - .5) // STOREY), set()).add(cell(a)[::2])
    sky = [cell(a) for a in mine if floor(a) is False and a[2] > 2 * UP]
    r.facts["walkable"] = "/".join(str(len(inside[k])) for k in sorted(inside)) + " m2 by storey"
    if sky: r.facts["outdoors up to y"] = f"{max(y for _, y, _ in sky):g}"
    return mine, me


def finds(c, r, mine, lots):
    """What can be searched: how many, and whether one can stand before each and see it."""
    n, kinds = 0, {}
    near = {}
    for a in mine: near.setdefault((int((a[0] + 1.5) / SUB), int((a[1] + 1.5) / SUB)), []).append(a)
    for (x, y, z), l in sorted(c.cells.items()):
        for _, s in l.options:
            if B.searchable(s):
                n += 1
                name = B.short(s)
                kinds[name] = kinds.get(name, 0) + 1
                if not any(_sees(c, a, (x, y, z)) for dx in (-1, 0, 1, -2, 2) for dz in (-1, 0, 1, -2, 2) for a in near.get((x + dx, z + dz), ())[::3]):
                    r.error(f"{name} at {x},{y},{z} cannot be got at")
                break
    most = MOST_A_LOT * lots
    if n > most: r.error(f"{n} things to search on {lots} lots: {most} at most")
    if n < FEWEST_A_LOT * lots: r.note(f"only {n} things to search")
    r.facts["to search"] = f"{n} ({', '.join(f'{v} {k}' if v > 1 else k for k, v in sorted(kinds.items()))})"
    marks = [(p, l) for p, l in c.cells.items() if B.short(l.state) == "spawn_marker"]
    for p, l in marks:
        pool = re.search(r'"pool":"([^"]+)"', l.tag or "")
        if not pool or pool[1] not in B.pools(): r.error(f"spawn marker at {p}: no pool {pool and pool[1]}")
        chance = re.search(r'"chance":([\d.]+)', l.tag or "")
        if not chance or float(chance[1]) > .25: r.error(f"spawn marker at {p}: chance over a quarter")
        if not any(abs((a[0] + 1.5) / SUB - p[0] - .5) < 1 and abs((a[1] + 1.5) / SUB - p[2] - .5) < 1 and abs(a[2] / UP - p[1]) < .6 for a in mine):
            r.error(f"spawn marker at {p} is where no one can stand")
    if len(marks) > 1: r.error(f"{len(marks)} spawn markers: one at most")
    r.facts["markers"] = len(marks)


def _sees(c, a, b):
    ax, ay, az = (a[0] + 1.5) / SUB, a[2] / UP + 1.5, (a[1] + 1.5) / SUB
    bx, by, bz = b[0] + .5, b[1] + .6, b[2] + .5
    if math.dist((ax, ay, az), (bx, by, bz)) > 3.2: return False
    for i in range(1, 12):
        t = i / 12
        p = (int(ax + (bx - ax) * t), int(ay + (by - ay) * t), int(az + (bz - az) * t))
        if p == b: return True
        s = c.get(*p)
        if s is not None and B.is_full(s): return False
    return True


def words(c, r, here=None):
    """What is written is true: a sign, a lantern, a curtain, a board speaks of somebody who is there (lib/signs.py). And who lives by being found has his name out."""
    who = [] if here else signs.of(c)
    here = here or (lambda x, z: {t.trade for t in who if t.has(x, z)})
    for (x, y, z), name, of in signs.untrue(c.cells, here):
        r.error(f"{name} at {x},{y},{z} speaks of {' or '.join(sorted(of)) or 'nobody in a town'}; there: {', '.join(sorted(here(x, z))) or 'nobody'}")
    names = [(x, z, t) for (x, _, z), l in c.cells.items() if (t := signs.named(l.state))]
    for t in who:
        if t.y0 == 1 and t.trade in signs.SHOPS | signs.PUBLIC and not any(n == t.trade and t.has(x, z) for x, z, n in names): r.note(f"{t.trade} at x {t.x0} to {t.x1} has no name out")


def place(c, r=None):
    r = r or Report(c.id)
    lots = c.lots[0] * c.lots[1]
    r.facts["lots"] = f"{c.lots[0]}x{c.lots[1]}"
    r.facts["high"] = c.height
    if (c.w, c.d) != (16 * c.lots[0], 16 * c.lots[1]) or max(c.lots) > 3: r.error(f"{c.w} by {c.d} is not {c.lots} lots of 16")
    if c.height > 60: r.error(f"{c.height} high: 60 at most")
    for x in range(c.w):
        for z in range(c.d):
            s = c.get(x, 0, z)
            if s is None or B.boxes(s) != B.FULL: r.error(f"the ground at {x},0,{z} is {s}: a hole into the earth"); break
    for name in sorted({B.short(s) for l in c.cells.values() for _, s in l.options}):
        if OUT_OF_PLACE.search(name): r.note(f"{name} looks out of place in these towns")
    things(c, r)
    holds(c, r)
    slips(c, r)
    mine, _ = ways(c, r)
    finds(c, r, mine, lots)
    words(c, r)
    return r


# ---- streets ---------------------------------------------------------------------------------------------------------------------------------
# Solid blocks in the first five layers of a road; the test of a built town allows a little more, for a wall at a town's edge counts too. In a lane
# stalls may stand on both sides.
MOST_SOLID, IN_A_LANE = 110, 110


def solids(cells, low=1, high=5):
    return sum(1 for (x, y, z), s in cells.items() if low <= y <= high and B.is_solid(s))


def street(s):
    """A part of a road: whole, open 2 wide for one on foot from each side to each other, with cover, not too full."""
    r = Report(s.id)
    things(s, r)
    holds(s, r)
    words(s, r, lambda x, z: set())
    cells = s.joined()
    n = solids(cells)
    r.facts["solid"] = n
    most = IN_A_LANE if s.road.key == "alley" else MOST_SOLID
    r.heavy = getattr(s, "counted", True) and n > most
    if r.heavy: r.note(f"{n} solid blocks low down: {most} at most, so it is left out (see README)")
    level = getattr(s, "level", 1)          # where one walks: a deck has its road one higher
    if not getattr(s, "torn", False) and not getattr(s, "no_ground", False):
        for x in range(16):
            for z in range(16):
                if (x, z) in getattr(s, "hatch", ()): continue
                g = s.get(x, level - 1, z) or s.get(x, 0, z)
                if g is None or B.short(g) != "caged_ladder" and B.boxes(g)[0][4] < 8: r.error(f"no ground at {x},{z}: {g}")
    if len(s.open) > 1 and not getattr(s, "torn", False):
        w = Walk(Ground(cells, 16, 16), ENEMY, 8)
        at = {"w": lambda a: a[0] == 0, "e": lambda a: a[0] == w.n - 1, "n": lambda a: a[1] == 0, "s": lambda a: a[1] == w.m - 1}
        low = [a for a in w.all() if s.climbs or UP * (level - 1) <= a[2] <= UP * level + 6]
        got = w.reach([a for a in low if at[s.open[0]](a)])
        for side in s.open[1:]:
            if not any(at[side](a) for a in got): r.error(f"no way 2 wide from {s.open[0]} to {side}")
        up = getattr(s, "up_to", None)          # a deck over it that one is to get up to
        if up:
            w = Walk(Ground(cells, 16, 16), ENEMY)
            if not any(a[2] == up * UP and a[0] in (0, w.n - 1) for a in w.reach([a for a in w.all() if a[2] == UP and a[0] == 0])): r.error(f"no way up to y {up}")
    if s.shape == "straight" and level == 1:
        tall = {x for (x, y, z), v in cells.items() if y == 1 and 1 <= z <= 14 and any(b[4] >= 12 for b in B.boxes(v)) and B.short(v) not in ("weeds", "shrub", "silver_grass")}
        gap = most = 0
        for x in list(range(16)) * 2:
            gap = 0 if x in tall else gap + 1
            most = max(most, gap)
        r.facts["longest stretch without cover"] = most
        if most > 8: r.note(f"{most} blocks without cover")
    if s.road.key != "main" and level == 1:          # the frontage lies over the outer four rows of a narrow road, where nothing leads out
        rows = {"n": lambda x, z: z < 4, "s": lambda x, z: z > 11, "w": lambda x, z: x < 4, "e": lambda x, z: x > 11}
        for (x, y, z), l in s.cells.items():
            name, part = B.short(l.state), B.split(l.state)[1].get("part")
            if not part or name not in B.BIG: continue
            for side in set("nsew") - set(s.open):
                beside = [(x + dx, z + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)) if (o := s.get(x + dx, y, z + dz)) and B.short(o) == name]
                if rows[side](x, z) and any(not rows[side](*b) for b in beside): r.error(f"{name} at {x},{y},{z} is half under the frontage in the {side}")
    marks = [p for p in s.cells if s.name(*p) == "spawn_marker"]
    if marks: r.error("spawn markers in a street: they belong in buildings")
    r.facts["to search"] = sum(1 for l in s.cells.values() if B.searchable(l.state))
    return r
