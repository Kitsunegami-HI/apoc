"""Danchi: slabs of flats on the wide roads, five storeys of concrete with balconies to the street, stairwells open between them, a number
on the gable. Two or three lots long. Most flats are bare, their doors open; a few were left as they were.

A slab is a row of modules fifteen wide: a flat, a stairwell, a flat (kits/homes.py has the letters). A flat is written with its door on the
right and turned round for the other side of the stairs."""
from kits.homes import BOARDS, CHAR, EARTH, UP, Home, weed
from lib import blocks as B
from lib.canvas import E, N, S, W, Place

TOWNS = {"homes": 9, "centre": 1}
STOREYS, WIDE = 5, 15
STEP, SLAB = "weathered_concrete_stairs", "weathered_concrete"

# rows z 2 to 10; what can be searched in them
FLATS = {
    "bare": [(""",,,,,
,,,,,
,,,,,
-----
k....
s....
v....
.....
.....""", 0), (""",,E,,
,,,,,
,,,,,
-----
k..E.
s....
v....
...K.
.....""", 0), (""",,,,,
,,,R,
,,,,,
-----
k....
s..W.
v....
.....
.G...""", 0)],
    "old": [("""t,,,n
,qq,,
,,,,,
==-=%
k....
s.l.h
v.u..
f....
.....""", 3), (""",,,,t
,l,u,
,u,,,
%=-==
k....
s....
v..K.
f....
.....""", 2)],
    "young": [("""BE,,,
,,,q,
,,,q,
%=-==
k...K
s....
v.l.n
f....
...u.""", 2), ("""n,,,m
,q,,,
,q,,,
==-==
k....
s.E..
v....
.....
w....""", 2)],
    "packed": [("""x,,,K
,,,,,
,,,x,
-----
k....
s.K..
v....
...K.
.....""", 2), (""",,,,K
,,,,,
,,,,,
-----
k....
s....
v.K..
f..K.
.....""", 1)],
    "burnt": [(""",,,,,
,W,,,
,,,,,
--%--
k....
s..W.
v....
.R...
.....""", 0)],
    "held": [("""ZZ,,x
,,,,,
,,,,,
=-=Z%
k....
s....
v..Z.
...Z.
Z...Z""", 1)],
}


def turned_round(rows): return [r[::-1] for r in rows]


def slab(name, modules, wall, looks, seed, rail="balcony_railing", lot=2, ways=(2,)):
    """`looks`: a word for each flat, from the ground up, west to east. `ways`: the storeys where a man can go along the balconies from one
    stairwell to the next, the screen between them kicked out."""
    c = Home(16 * lot, 16, f"danchi {name}", wall, inner="town_plaster_white", boards="weathered_concrete", fence=("town_block_wall",))
    q, wide = c.rng, WIDE * modules
    flats = [f for m in range(modules) for f in ((m * WIDE + 1, False), (m * WIDE + 10, True))]
    stairs = [m * WIDE + 7 for m in range(modules)]
    chosen, seen = {}, {}
    for i, (level, k) in enumerate((l, k) for l in range(STOREYS) for k in range(len(flats))):
        kind = looks[level].split()[k]
        chosen[level, k] = kind, FLATS[kind][(seen.setdefault(kind, seed)) % len(FLATS[kind])][0].split("\n")
        seen[kind] += 1
    for level in range(STOREYS):
        y = level * UP
        art = [list(" " * c.w) for _ in range(16)]
        line = lambda z, x, text: art[z].__setitem__(slice(x, x + len(text)), list(text))
        for z in range(1, 12): line(z, 0, "#" + " " * (wide - 1) + "#")
        for m, sx in enumerate(stairs):
            mine = (level + m) % 2                                # whose the bath behind the stairs is
            for z, text in zip(range(1, 12), ("%0#%", "%b'%", "%w'%", "%c'%", "%%%%", "%oo%", "%oo%", "%oo%", "%__%", "%__%", "#--#")):
                if z == 1: text = "#0##"
                if not level and z in (6, 7, 8): text = "%__%"
                line(z, sx - 1, text)
            line(3, sx + (2 if mine else -1), ":"); line(2, sx, "b'"[::-1] if mine else "b'"); line(4, sx, "c'"[::-1] if mine else "c'"); line(3, sx, "'w"[::-1] if mine and q.random() < .3 else "''")
        for k, (x, back) in enumerate(flats):
            kind, rows = chosen[level, k]
            turn = turned_round if back else list
            for z, r in zip(range(2, 11), turn(rows)): line(z, x, r)
            line(1, x, turn(["#2#1#" if level or kind == "old" and k % 3 else "#2#D#"])[0])
            line(11, x, turn(["3:33#" if (k + level) % 3 else "33:1#"])[0])
            line(9, x - 1 if back else x + 5, "D" if kind in ("old", "young") else "d")
            if back and k < len(flats) - 1:
                for z in range(1, 12): line(z, x + 5, "#" if z in (1, 11) else "%")
        if not level:
            for x in range(c.w):
                art[14][x], art[15][x] = "H" if x % 15 not in (4, 5, 7, 8, 11) else " ", "P"
            for sx in stairs:
                for z in (12, 13, 14): line(z, sx - (z > 12), "pp" if z == 12 else "pppp")
        c.plan("\n".join("".join(r) for r in art), y, )
    top = STOREYS * UP
    c.fill(0, top, 1, wide, top, 11, "town_roof_felt")
    # stairwells, from the street to the roof
    for m, sx in enumerate(stairs):
        for level in range(STOREYS):
            y = level * UP
            c.clear(sx, y + 1, 6, sx + 1, y + UP, 8)
        for level in range(STOREYS):
            y = level * UP
            c.stairs(sx, y + 1, 8, N, 2, 1, STEP, head=2); c.fill(sx, y + 2, 6, sx + 1, y + 2, 6, SLAB)
            c.stairs(sx + 1, y + 3, 7, S, 2, 1, STEP, head=2)
            if level:
                c.clear(sx, y + 1, 11, sx + 1, y + 3, 11)
                for x in (sx, sx + 1): c.put(x, y + 3, 11, wall) if level < 9 else None; c.back(x, y + 1, 11, S, "balcony_panel")
        # the house over its head
        c.ring(sx - 1, 5, sx + 2, 11, top + 1, top + 3, wall); c.fill(sx, top, 9, sx + 1, top, 10, SLAB); c.clear(sx, top + 1, 6, sx + 1, top + 3, 10)
        c.fill(sx - 1, top + 4, 5, sx + 2, top + 4, 11, "town_roof_felt")
        c.door(sx + 2, top + 1, 9, E, "apartment_door", "left", True); c.window(sx, top + 2, 11, S, 2, 1, "window_frosted", ["whole", "broken"])
        for x in range(sx - 1, sx + 3): c.put(x, top + 5, 11, "parapet_cap[facing=south]"); c.put(x, top + 5, 5, "parapet_cap[facing=north]")
        if m == seed % modules: c.big(sx, top + 5, 7, "rooftop_water_tank", S); c.ladder(sx - 2, top + 1, 7, top + 4, E)
        # the way in
        for x in range(sx - 1, sx + 3): c.put(x, 4, 12, "concrete_canopy[facing=south]")
        c.back(sx + 2, 2, 12, N, "mailbox_bank"); c.put(sx + 2, 1, 12, "planter[facing=south]") if m else c.put(sx - 1, 1, 12, "trash_bags[facing=south]"); c.back(sx - 1, 2, 12, N, "electric_meter")
        for level in range(1, STOREYS): c.put(sx, level * UP + 1, 9, f"stencil_decal[facing=south,kind={min(5, level + 2)}]") if level < 4 else None
    # roof: an upstand, what stands on it
    for x in range(0, wide + 1):
        for z, side in ((1, N), (11, S)):
            if (x, top + 1, z) not in c.cells: c.put(x, top + 1, z, f"parapet_cap[facing={side}]")
    for z in range(2, 11): c.put(0, top + 1, z, "parapet_cap[facing=west]"); c.put(wide, top + 1, z, "parapet_cap[facing=east]")
    for k, (x, back) in enumerate(flats): c.put(x + 2, top + 1, 3 + k % 3, ("tv_antenna[facing=south]", "roof_vent", "satellite_dish[facing=south]")[k % 3]); c.put(x + 1 + k % 2, top + 1, 8, "roof_vent") if k % 2 else None
    # balconies
    for level in range(1, STOREYS + 1):
        y = level * UP
        spans = [(0, 6)] + [(m * WIDE + 9, m * WIDE + 21) for m in range(modules - 1)] + [(wide - 6, wide)]
        for a, b in spans:
            for x in range(a, b + 1):
                for z in (12, 13): c.put(x, y, z, "concrete_canopy[facing=south]")
                if level == STOREYS: continue
                k = (x % WIDE)
                if k in (0, 1, 5, 6, 9, 10, 14): c.put(x, y + 1, 13, wall)
                else: c.back(x, y + 1, 13, S, rail)
            if level == STOREYS: continue
            c.note("closed", a, y + 2, 13, b, y + 3, 13)
            c.back(a, y + 1, 12, W, rail); c.back(b, y + 1, 12, E, rail)
            if b - a > 8 and level not in ways: c.back(a + 6, y + 1, 12, W, "balcony_panel")
        for k, (x, back) in enumerate(flats):
            if level == STOREYS: continue
            kind = chosen[level, k][0]
            if level in ways and 0 < k < len(flats) - 1 or kind == "burnt": continue
            if kind in ("old", "young", "held") or q.random() < .3: c.put(x + (3 if back else 1), y + 1, 12, "laundry_rack[facing=south]")
            if kind != "bare" or q.random() < .5: c.put(x + (4 if back else 0), y + 1, 12, "ac_outdoor_unit[facing=south]")
            if q.random() < .4: c.put(x + 2, y + 1, 13, "satellite_dish[facing=south]") if (x + 2, y + 1, 13) not in c.cells else c.put(x + 2, y + 2, 13, None)
            if kind == "held":
                for dx in range(5): c.put(x + dx, y + 1, 12, "sandbag[facing=south,layers=3]") if dx % 2 == 0 and (x + dx, y + 1, 12) not in c.cells else None
    for (level, k), (kind, _) in chosen.items():
        if kind == "burnt": char(c, flats[k][0], level * UP)
    for x in (0, wide):
        for level in range(STOREYS - 2): c.window(x, level * UP + 2, 3, E if x else W, 1, 1, "window_frosted", q.choice(("whole", "broken")))
    for x in [sx - 2 for sx in stairs] + [sx + 3 for sx in stairs]: c.pipe(x, 0, 1, top, S)
    c.age(16 * modules, 7, top + 3)
    return c, flats, stairs


def char(c, x, y):
    """One flat that burned out: black inside, its glass gone, soot up the wall over its windows."""
    q, patch = c.rng, {}
    for cx in range(x - 1, x + 6):
        for cz in range(1, 12):
            for cy in range(y, y + 7):
                name = c.name(cx, cy, cz)
                if name is None or cy > y + UP and cz != 11: continue
                if name.startswith(("window", "shoji", "broken_glass")): c.put(cx, cy, cz, None); continue
                if name not in (c.wall, c.worn, c.inner, "weathered_concrete", "tatami", BOARDS): continue
                if cz == 11 and (cx in (x - 1, x + 5) or cy > y + UP + 1 and q.random() < .5): continue
                spot = (cx // 2, cy // 2, cz // 2)
                patch.setdefault(spot, q.random())
                if cz in (1, 11): c.put(cx, cy, cz, CHAR if any((cx, k, cz) not in c.cells for k in range(cy - 1, max(y, cy - 4), -1)) else c.worn)      # boards burn, concrete only blackens over a window
                elif patch[spot] < .85: c.put(cx, cy, cz, CHAR)
    for cx in range(x, x + 5):
        for cz in range(2, 11):
            if (cx, y + 1, cz) not in c.cells and q.random() < .4: c.put(cx, y + 1, cz, f"ash_scorch_decal[facing={q.choice(B.SIDES)}]")


def broken(c, x, y, z, r, foot):
    """A bite out of the slab, bars standing out of the edge, and the heap below it: `foot` is where it lies (x0, z0, x1, z1)."""
    q = c.rng
    c.crumble(x, y, z, r, rag=.5)
    c.note("closed", max(0, int(x - r) - 2), int(y - r), 1, min(c.w - 1, int(x + r) + 2), int(y + r) + 4, 1)          # the top of the broken wall
    edge = [(cx, cy, cz) for (cx, cy, cz) in c.cells if cy and cy % UP == 0 and c.name(cx, cy, cz) in ("weathered_concrete", "tatami", "town_roof_felt") and ((cx - x) ** 2 + (cy - y) ** 2 + (cz - z) ** 2) ** .5 < r + 2]
    for cx, cy, cz in edge:
        for side, (dx, dz) in B.STEP.items():
            n = (cx + dx, cy, cz + dz)
            if n not in c.cells and 0 <= n[0] < c.w and 0 <= n[2] < c.d and (cx + dx, cy - 1, cz + dz) not in c.cells and q.random() < .4: c.put(*n, f"rebar_burst[facing={side}]"); break
    for cx, cy, cz in edge:
        if (cx, cy + 1, cz) not in c.cells and q.random() < .35: c.put(cx, cy + 1, cz, f"concrete_rubble[size={q.choice(('small', 'medium'))},facing={q.choice(B.SIDES)}]")
    x0, z0, x1, z1 = foot
    c.rubble(x0, z0, x1, z1, 1, .7, .35)


def finish(c, wide):
    q = c.rng
    c.sod()
    for x in range(c.w):
        for z in (12, 13):
            if (x, 1, z) not in c.cells and c.name(x, 0, z) in (c.earth, *EARTH) and q.random() < .5: c.put(x, 1, z, weed(q))
    c.litter(tuple(UP * i for i in range(STOREYS)), .04)
    c.grow(.5, .2)


def numbered(p, c, number, wide):
    """The slab laid on its lots with its number painted on the gables, as high as a storey. The number hangs in the cell before the wall: where the lots
    are one wider than the slab, one gable has it; where they are two wider, both."""
    aside = 1 if c.w - wide > 2 or number % 2 else 0          # the slab moved one to the east, so that the west gable has room before it
    p.paste(c.cut(0, 0, c.w - 1 - aside, 15), aside, 0, 0)
    if aside: p.paste(c.cut(c.w - 1, 0, c.w - 1, 15), 0, 0, 0)
    for x, side, wall in ((aside - 1, W, aside), (wide + aside + 1, E, wide + aside)):
        if not 0 <= x < p.w: continue
        digits = str(number) if side == W else str(number)[::-1]          # who looks east has the north on his left
        for z, d in zip((6,) if len(digits) == 1 else (5, 7), digits):
            if all(B.is_full(p.get(wall, y, z + k) or "air") for y in (16, 17, 18) for k in (-1, 0, 1)): p.put(x, 17, z, f"wall_number[face=wall,facing={side},number={d}]")
    return aside


def places():
    looks = [      # name, modules, number, wall, flats from the ground up, railing, what fell: a point, a size, where it lies
        ("1", 2, 3, "town_plaster_white", ("old bare bare bare", "bare young bare packed", "bare bare old bare", "packed bare bare bare", "bare bare held bare"), "balcony_railing", None),
        ("2", 2, 8, "town_plaster_ochre", ("bare bare packed bare", "bare bare bare old", "young bare burnt bare", "bare packed bare bare", "bare old bare bare"), "balcony_panel", None),
        ("3", 2, 5, "town_plaster_grey", ("bare old bare bare", "bare bare packed bare", "bare young bare bare", "old bare bare bare", "bare bare bare bare"), "balcony_railing", (29, 20, 7, 9.5, (23, 12, 31, 15))),
        ("4", 3, 2, "town_plaster_white", ("bare old bare bare packed bare", "bare bare bare bare bare young", "old bare bare bare bare bare", "bare packed bare bare bare bare", "bare bare bare bare old bare"), "balcony_railing", (23, 20, 7, 10, (15, 12, 30, 15))),
        ("5", 3, 12, "town_plaster_grey", ("bare bare old bare bare bare", "packed bare bare bare young bare", "bare bare burnt bare bare bare", "bare old bare bare bare packed", "bare bare bare held bare bare"), "balcony_panel", None),
    ]
    for i, (name, modules, number, wall, flats, rail, fell) in enumerate(looks):
        c, at, stairs = slab(name, modules, wall, flats, i, rail, modules, (4,) if fell and modules == 2 else (1 + i % 4, 4) if fell else (1 + i % 4,))
        if fell: broken(c, *fell)
        finish(c, WIDE * modules)
        p = Place(f"homes_danchi_{name}", (modules, 1), seed=i, about="a slab of flats, five storeys, stairwells open to the street", fronts=False)
        aside = numbered(p, c, number, WIDE * modules)
        p.marker(stairs[-1] + aside, 5, 10, chance=.2)
        yield p
