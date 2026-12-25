"""What the big buildings on the wide roads share: shells, strips of windows, stairwells and lift shafts, roofs, and the rooms.

A room is a small canvas of its own, one storey high, y 0 where one walks, with its **aisle on the north side**: that row stays free, and
the door may be anywhere in it. `lay` sets a room into a building with the aisle on the side one wants. Rooms take their size from the
place they get, so every building can have every room."""
import random

from lib import blocks as B
from lib.canvas import E, N, S, W, Canvas

UP = 6
FLOOR, CEILING, INNER = "reinforced_architectural_floor", "acoustic_ceiling_tile", "reinforced_architectural_wall"
LAMP = "mall_ceiling_light"


# ---- shell --------------------------------------------------------------------------------------------------------------------------
def shell(c, x0, z0, x1, z1, n, wall, floor=FLOOR, ceiling=CEILING, ground="mall_terrazzo_tile", roof="town_roof_felt"):
    """Four walls and the floors of `n` storeys; the roof's deck is at 6 n."""
    c.fill(x0, 0, z0, x1, 0, z1, ground)
    c.ring(x0, z0, x1, z1, 1, UP * n, wall)
    for k in range(1, n + 1):
        c.fill(x0 + 1, UP * k, z0 + 1, x1 - 1, UP * k, z1 - 1, floor if k < n else roof)
        if ceiling: c.fill(x0 + 1, UP * k - 1, z0 + 1, x1 - 1, UP * k - 1, z1 - 1, ceiling)
    for a, b, d, e in ((x0, z0, x1, z0), (x0, z1, x1, z1), (x0, z0, x0, z1), (x1, z0, x1, z1)): c.note("closed", a, 1, b, d, UP * n, e)      # a sill is no room


def fates(r, n, weights=(("whole", 5), ("broken", 6), ("gone", 2), ("boarded", 1)), run=3):
    """How n panes side by side fared: alike in runs, for a stone or a storm takes more than one."""
    out = []
    names, w = zip(*weights)
    while len(out) < n: out += [r.choices(names, w)[0]] * r.randint(1, run)
    return out[:n]


GOOD = (("whole", 8), ("broken", 3), ("gone", 1))
BAD = (("whole", 2), ("broken", 6), ("gone", 4), ("boarded", 1))


def panes(c, x, y, z, facing, wide, high, fate, name="window_ribbon"):
    """Columns of panes in the wall, each with its own fate; `gone` is a hole one can shoot and climb through."""
    dx, dz = (1, 0) if facing in (N, S) else (0, 1)
    for i in range(wide):
        f = fate if isinstance(fate, str) else fate[i % len(fate)]
        for j in range(high):
            c.put(x + dx * i, y + j, z + dz * i, None if f == "gone" else f"{name}[facing={facing},condition={f}]")
            if f == "gone": c.__dict__.setdefault("holes", {})[x + dx * i, y + j, z + dz * i] = f"{name}[facing={facing},condition=broken]"


def mend(c):
    """Glass back into the holes high up that open on to a ledge, a cooler or an awning: whoever climbed out there could only fall to his death."""
    done = set()
    for (x, y, z), s in sorted(getattr(c, "holes", {}).items()):
        if c.get(x, y, z): continue
        if (x, y - 1, z) in done: c.put(x, y, z, s); done.add((x, y, z)); continue
        dx, dz = B.STEP[B.split(s)[1]["facing"]]
        for a in (-1, 0, 1):
            under = next((h for h in range(y, 0, -1) if B.boxes(c.get(x + dx + a * abs(dz), h, z + dz + a * abs(dx)) or B.AIR)), 0)
            if under > 6 and y - under < 8: c.put(x, y, z, s); done.add((x, y, z))


def inner(c, x0, z0, x1, z1, y, wall=INNER, gaps=(), high=4, dado=None):
    """An inner wall from floor to ceiling, its lower half in the paint `dado` if there is one. `gaps` are (along, what): a door's name
    (`:open` after it leaves it open), `open` for a doorway without one, `wide` for two cells, `hole` for a place broken through."""
    c.fill(x0, y, z0, x1, y + high - 1, z1, wall)
    if dado: c.fill(x0, y, z0, x1, y + 1, z1, dado)
    c.note("closed", x0, y + 2, z0, x1, y + high - 1, z1)          # a hole high in it is no room
    along = x0 != x1
    for at, what in gaps:
        cells = [(at, z0), (at + 1, z0)] if along else [(x0, at), (x0, at + 1)]
        c.__dict__.setdefault("gaps", []).append((cells[0][0], y, cells[0][1], along))
        if what in ("open", "wide", "hole"):
            for i, (x, z) in enumerate(cells[:1 if what == "open" else 2]): c.clear(x, y, z, x, y + (1 if what != "hole" else 2 - i), z)
        else:
            name, _, how = what.partition(":")
            c.door(cells[0][0], y, cells[0][1], S if along else E, name, "left", open=how == "open")


DOOR = "hospital_swing_door"


# ---- ways up -------------------------------------------------------------------------------------------------------------------------
def stairwell(c, x, z, first, last, toward=N, turn=E, wide=1, step="weathered_concrete_stairs", floor="weathered_concrete"):
    """Flights that turn, one over the other, from storey `first` to storey `last`. (x, z) is where one sets foot on them; they take four
    cells on `toward` and 2 `wide` across, and always come out where they began."""
    for k in range(first, last):
        c.stairs_u(x, UP * k + 1, z, toward, turn, step, floor, under=floor if k == first else None, wide=wide)


def lift(c, x0, z0, x1, z1, n, wall="weathered_concrete", side=S, shut=()):
    """A lift shaft two by two or so inside its walls, the cage gone, the fitter's ladder still there: a way up for a player. The doors on
    the side `side` have been forced on every storey but those in `shut`."""
    c.ring(x0 - 1, z0 - 1, x1 + 1, z1 + 1, 1, UP * n - 1, wall)
    c.clear(x0, 1, z0, x1, UP * n - 1, z1)
    for k in range(n):
        for i, x in enumerate(range(x0, x1 + 1)):
            z = z1 + 1 if side == S else z0 - 1
            if k in shut: c.fill(x, UP * k + 1, z, x, UP * k + 3, z, "reinforced_architectural_panel")
            elif i == 0: c.clear(x, UP * k + 1, z, x, UP * k + 3, z)
            else: c.fill(x, UP * k + 1, z, x, UP * k + 3, z, "reinforced_architectural_panel")
    c.ladder(x0, 1, z0, UP * n - 1, N if side == S else S)


def roof_house(c, x0, z0, x1, z1, y, wall, door, high=4):
    """The little house on the roof the stairs come up into. `door` is (x, z, side)."""
    c.fill(x0, y + 1, z0, x1, y + high, z1, wall)
    c.clear(x0 + 1, y + 1, z0 + 1, x1 - 1, y + high - 1, z1 - 1)
    x, z, side = door
    c.door(x, y + 1, z, side, "apartment_door", open=True)
    c.fill(x0, y + high, z0, x1, y + high, z1, "town_roof_felt")


RAILS = ("balcony_railing", "balcony_panel", "catwalk_railing", "mall_glass_railing", "parapet_cap")


HUNG = RAILS + ("concrete_pilaster", "window_box_ac", "awning_red", "awning_green", "awning_blue", "blade_sign_snack", "blade_sign_clinic", "blade_sign_hotel", "blade_sign_pachinko", "blade_sign_trade")


def ruin(c, x, y, z, r, rag=.5, bars=.4):
    """`crumble`, and after it: railings that lost what they stood on go too, and bars stick out of the broken edges of the slabs."""
    before = set(c.cells)
    for a, b, d in sorted(before):         # what hung on the wall below was swept off
        s = c.get(a, b, d)
        if s and b > UP and y - r - 8 < b < y and abs(a - x) < r + 2 and abs(d - z) < r + 2 and (a, b - 1, d) not in c.cells and B.short(s) in HUNG:
            for k in [k for k in list(c.cells) if c._thing(k) == c._thing((a, b, d))]: del c.cells[k]
    c.crumble(x, y, z, r, rag=rag)
    while True:
        loose = [(a, b, d) for a, b, d in c.cells if c.name(a, b, d) in RAILS and (a, b - 1, d) not in c.cells]
        if not loose: break
        for k in loose: del c.cells[k]
    c.settle()
    for a, b, d in sorted(before - set(c.cells)):
        if b % UP or b == 0 or c.rng.random() > bars: continue
        for side in B.SIDES:
            dx, dz = B.STEP[side]
            s = c.get(a - dx, b, d - dz)
            if s and B.is_full(s) and (a, b, d) not in c.cells:
                c.put(a, b, d, f"rebar_burst[facing={side}]"); c.note("float", a, b, d, a, b, d)


def flanks(c, x0, z0, x1, z1, n, wall, sides=(W, E, N), band=None, advert=None, name="window_sliding", much=.8):
    """What the sides and the back show to a street that runs past them. Call it when the rooms are in: windows go one over the other
    wherever the wall is blind and nothing stands before it inside. `band` draws the edge of each floor in the wall, `advert` leaves
    a painted hoarding on one side, its colour gone in places."""
    r = random.Random(f"sides of {wall} {x1} {z1} {n}")      # dice of its own: what is broken off afterwards stays as it was
    walls, blind = (wall, wall + "_worn"), (wall, wall + "_worn", "window_frosted")
    for side in sides:
        dx, dz = B.STEP[side]
        lane = side in (W, E)
        fix = {W: x0, E: x1, N: z0, S: z1}[side]
        at = lambda i: (fix, i) if lane else (i, fix)
        a, b = (z0, z1) if lane else (x0, x1)
        name_at = lambda i, y: c.name(at(i)[0], y, at(i)[1])
        if band:
            for k in range(1, n + 1):
                for i in range(a, b + (0 if lane else 1)):
                    if name_at(i, 6 * k) in walls: c.put(at(i)[0], 6 * k, at(i)[1], band)
        if advert and side == advert[0] and n > 3:
            for i in range(a + 3, a + 8):
                for y in range(6 * n - 8, 6 * n - 2):
                    if name_at(i, y) in walls and r.random() < .93: c.put(at(i)[0], y, at(i)[1], advert[1])
        for i in range(a, b + 1):          # a plinth, and small windows high up in the ground floor
            if name_at(i, 1) in walls: c.put(at(i)[0], 1, at(i)[1], "quay_concrete" if "concrete" in wall else "weathered_concrete")
        i = a + 2 + r.randrange(2)
        while i < b - 2:
            clear = all(name_at(j, 3) in walls for j in range(i - 1, i + 3)) and all((at(j)[0] - dx, 3, at(j)[1] - dz) not in c.cells for j in (i, i + 1))
            if clear and r.random() < .7: c.window(*((fix, 3, i) if lane else (i, 3, fix)), side, 2, 1, "window_frosted", [r.choice(("whole", "broken")) for _ in range(2)]); i += 3
            i += 1

        def fits(i, k):
            for j in (i, i + 1):
                x, z = at(j)
                for h in (2, 3):
                    y = 6 * k + h
                    if name_at(j, y) not in blind or (x - dx, y, z - dz) in c.cells: return False
            return all(name_at(j, 6 * k + h) in blind for j in (i - 1, i + 2) for h in (2, 3))
        can = {i: [k for k in range(1, n) if fits(i, k)] for i in range(a + 2, b - 2)}
        for i in sorted(can, key=lambda i: (-len(can[i]), i)):
            if len(can[i]) * 2 < n - 1 or any(abs(i - o) < 4 for o in c.__dict__.setdefault("lit", {}).get(side, ())): continue
            c.lit.setdefault(side, []).append(i)
            for k in can[i]:
                if r.random() < much:
                    for j in (i - 1, i + 2):          # the small frosted ones give way to it
                        for h in (2, 3):
                            if name_at(j, 6 * k + h) == "window_frosted": c.put(at(j)[0], 6 * k + h, at(j)[1], wall)
                    x, z = at(i)
                    panes(c, x, 6 * k + 2, z, side, 2, 2, fates(r, 2, (("whole", 6), ("broken", 4), ("boarded", 1)), 2), name)


def pipe(c, x, z, y0, y1, wall, name="downpipe"):
    """A pipe down a wall, where nothing else hangs."""
    for y in range(y0, y1 + 1):
        if (x, y, z) not in c.cells: c.back(x, y, z, wall, name)


def ivy(c, x0, x1, y, z, long=3, much=.5, side=S):
    """Strands hanging from a ledge at y + 1, in tufts, along x or, on the sides, along z from x0 to x1."""
    for i in range(x0, x1 + 1):
        x, zz = (i, z) if side in (N, S) else (z, i)
        if c.rng.random() > much or (x, y + 1, zz) not in c.cells: continue
        for k in range(c.rng.randint(1, long)):
            if (x, y - k, zz) in c.cells or y - k < 1: break
            c.put(x, y - k, zz, f"ivy_hanging[facing={side}]")


def billboard(c, x0, x1, y, z, high, sheet, gone=()):
    """A hoarding on a roof, its sheets of tin on a frame of steel; the columns in `gone` have blown off."""
    for x in range(x0, x1 + 1):
        if (x - x0) % 4 == 0 or x == x1: c.fill(x, y, z - 1, x, y + high, z - 1, "gantry_steel_truss")
        for i in range(high):
            if x not in gone: c.put(x, y + 1 + i, z, sheet)
    for i in (1, high): c.fill(x0, y + i, z - 1, x1, y + i, z - 1, "gantry_steel_truss")
    c.note("closed", x0, y + 1, z - 1, x1, y + high, z)


def parapet(c, x0, z0, x1, z1, y, wall, cap=True, rail=None):
    """The upstand round a flat roof, with a cap or a railing on it."""
    c.ring(x0, z0, x1, z1, y, y, wall)
    for x in range(x0, x1 + 1):
        for z, side in ((z0, N), (z1, S)):
            if rail: c.back(x, y + 1, z, side, rail)
            elif cap: c.put(x, y + 1, z, f"parapet_cap[facing={side}]")
    for z in range(z0 + 1, z1):
        for x, side in ((x0, W), (x1, E)):
            if rail: c.back(x, y + 1, z, side, rail)
            elif cap: c.put(x, y + 1, z, f"parapet_cap[facing={side}]")


# ---- rooms ---------------------------------------------------------------------------------------------------------------------------
def lay(c, room, x0, z0, x1, z1, y, aisle=N, **how):
    """Fill the box (its inner cells) with a room, the free row on the side `aisle`."""
    w, d = x1 - x0 + 1, z1 - z0 + 1
    k = B.SIDES.index(aisle)
    if k % 2: w, d = d, w
    got = room(w, d, c.rng, **how)
    got.note("closed", 0, 1, 0, got.w - 1, 3, got.d - 1)      # on top of a rack or a desk is no room of its own
    c.paste(got, x0, y, z0, k)
    return got


def free(c, x0, z0, x1, z1, y):
    """Nothing in the way here: before a door that was set after the room."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for b in (y + 1, y):
                if (x, b, z) in c.cells:
                    one = c._thing((x, b, z))
                    for k in [k for k in list(c.cells) if abs(k[0] - x) < 5 and abs(k[2] - z) < 5 and c._thing(k) == one]: del c.cells[k]


def unblock(c):
    """Whatever a room put right before a way through its wall goes. Call it when all rooms are in."""
    for x, y, z, along in getattr(c, "gaps", ()):
        for d in (-1, 1):
            a, b = (x, z + d) if along else (x + d, z)
            for h in (y, y + 1):
                s = c.get(a, h, b)
                if s and (B.short(s) in B.FLOOR or not B.is_full(s)) and B.kind(s) != "stairs" and "hinge=" not in s: free(c, a, b, a, b, y)


def desk(c, x, z, facing, screen=.7, chair=.8, y=0):
    """A desk one sits at from the side `facing`."""
    r = c.rng
    dx, dz = B.STEP[facing]
    c.put(x, y, z, f"office_desk[facing={facing}]")
    if r.random() < screen: c.put(x, y + 1, z, f"crt_monitor[facing={facing}]")
    if r.random() < chair and 0 <= x + dx < c.w and 0 <= z + dz < c.d and (x + dx, y, z + dz) not in c.cells:
        c.put(x + dx, y, z + dz, f"swivel_chair[facing={r.choice((B.opposite(facing),) * 3 + (E, W, facing))}]")


def litter(c, many=.12, what=("scattered_papers", "scattered_papers", "broken_glass_debris", "leaf_litter"), z0=0):
    """What lies on a floor. It is thin: nobody trips over it."""
    r = c.rng
    for x in range(c.w):
        for z in range(z0, c.d):
            if (x, 0, z) not in c.cells and r.random() < many: c.put(x, 0, z, f"{r.choice(what)}[facing={r.choice(B.SIDES)}]")


def lamps(c, dx=4, dz=3, x=1, z=1, on=0):
    """Panels under the ceiling, dead; the `on`-th of them, counted from 1, still flickers."""
    n = 0
    for zz in range(z, c.d, dz):
        for xx in range(x, c.w, dx):
            n += 1
            if c.rng.random() < .8 or n == on: c.put(xx, 3, zz, f"{LAMP}[state={'broken' if n == on else 'off'}]")


def new(w, d, r): return Canvas(w, d, r.random())


def files(c, x, z, wall, many=1, find=1):
    """Cabinets side by side along a wall; `find` of them hold something, the rest are boxes of paper."""
    dx, dz = (1, 0) if wall in (N, S) else (0, 1)
    for i in range(many):
        c.back(x + dx * i, 0, z + dz * i, wall, "medical_file_cabinet" if i < find else "paper_box_stack")


def islands(w, d, r, find=1, on=0):
    """Desks back to back in islands, the head's desk at the end, a copier: the common office."""
    c = new(w, d, r)
    z = 2
    while z + 1 < d:
        x = 1
        while x < w - 1:
            for i in range(3):
                if x + i < w - 1:
                    if r.random() < .92: desk(c, x + i, z, N)
                    if r.random() < .92: desk(c, x + i, z + 1, S)
            x += 4
        z += 5
    files(c, w - 1, d - 1, S, 1, find)
    c.back(0, 0, d - 1, S, "photocopier")
    if w > 6: c.back(w // 2, 1, 0, N, "briefing_board")
    lamps(c, 4, 3, 2, 1, on); litter(c)
    return c


def booths(w, d, r, find=1, on=0):
    """Booths along the windows and along the back of the aisle, partitions between them."""
    c = new(w, d, r)
    for z, look in ((d - 1, N), (2, S)) if d > 5 else ((d - 1, N),):
        for x in range(w):
            if x % 3 == 2:
                if r.random() < .85: c.put(x, 0, z, "cubicle_partition[facing=east]")
            elif x % 3 == 0: desk(c, x, z, look, .6, 1)
            elif r.random() < .5: c.back(x, 0, z, B.opposite(look), "paper_box_stack") if look == N else c.put(x, 0, z, "paper_box_stack[facing=south]")
    if d > 5:
        for x in range(w):
            if x % 7 != 6 and (x, 0, 1) not in c.cells: c.put(x, 0, 1, "cubicle_partition[facing=north]") if x % 3 != 2 else None
    files(c, w - 1, 3 if d > 4 else 1, E, 1, find)
    lamps(c, 4, 3, 1, 1, on); litter(c, .15)
    return c


def meeting(w, d, r, find=0, on=0):
    """One long table, chairs pushed back in a hurry, the plan still on the board."""
    c = new(w, d, r)
    z = d // 2
    a, b = 2, max(2, w - 3)
    for x in range(a, b + 1):
        c.put(x, 0, z, "folding_table[facing=north]")
        for dz, f in ((-1, S), (1, N)):
            if 0 < z + dz < d and r.random() < .75: c.put(x, 0, z + dz, f"folding_chair[facing={f if r.random() < .8 else r.choice(B.SIDES)}]")
    if r.random() < .7: c.put(r.randint(a, b), 1, z, "scattered_papers[facing=east]")
    c.back(w - 1, 1, z, E, "briefing_board")
    if find: c.back(w - 1, 0, d - 1, E, "transit_case")
    c.back(0, 0, d - 1, W, "planter")
    lamps(c, 4, 4, 2, 2, on); litter(c, .08)
    return c


def archive(w, d, r, find=1, on=0):
    """Shelves of files in rows, most of them cleared, boxes on the floor where they were gone through."""
    c = new(w, d, r)
    spots = []
    for x in range(1, w, 3):
        for z in range(1, d - 1 if d > 4 else d):
            for i, side in ((0, W), (1, E)):
                if x + i < w: spots.append((x + i, z, B.opposite(side)))
    full = set(r.sample(range(len(spots)), min(find, len(spots))))
    for i, (x, z, side) in enumerate(spots):
        if i not in full and r.random() < .1: c.put(x, 0, z, f"paper_box_stack[facing={B.opposite(side)}]"); continue
        for y in range(2):
            c.back(x, y, z, side, f"steel_bookshelf[condition={'stocked' if i in full and y == 0 else 'empty'}]")
    lamps(c, 3, 3, 0, 1, on); litter(c, .25, ("scattered_papers",))
    return c


def canteen(w, d, r, find=2, on=0):
    """Tables with trays still on them, a counter, machines."""
    c = new(w, d, r)
    for x in range(2, w - 2, 3):
        for z in range(2, d - 1, 3):
            c.put(x, 0, z, "food_court_table[facing=north]")
            for dx, f in ((-1, E), (1, W)):
                if r.random() < .8: c.put(x + dx, 0, z, f"folding_chair[facing={f if r.random() < .75 else r.choice(B.SIDES)}]")
    c.big(w - 1, 0, 1, "drink_machine_white", W)
    if d > 3: c.back(w - 1, 0, 2, E, "vending_machine[state=broken]") if find > 1 else None
    for x in range(0, w - 2):
        if x < 4: c.back(x, 0, d - 1, S, ("kitchen_sink", "kitchen_counter", "kitchen_stove", "kitchen_counter")[x])
    lamps(c, 4, 3, 1, 1, on); litter(c, .1, ("scattered_papers", "leaf_litter"))
    return c


def head(w, d, r, find=2, on=0):
    """The head's own room: a desk with its back to the light, a safe, a bench for those who had to wait."""
    c = new(w, d, r)
    x = w // 2
    c.put(x, 0, d - 2, "office_desk[facing=south]"); c.put(x - 1, 0, d - 2, "office_desk[facing=south]"); c.put(x, 0, d - 1, "swivel_chair[facing=east]")
    c.put(x - 1, 1, d - 2, "crt_monitor[facing=south]")
    if find: c.back(w - 1, 0, d - 1, S, "commercial_safe")
    if find > 1: c.back(0, 0, d - 1, W, "customs_file_cabinet")
    c.back(w - 1, 0, 1, E, "waiting_bench"); c.back(0, 0, 1, W, "steel_bookshelf[condition=empty]"); c.back(0, 1, 1, W, "steel_bookshelf[condition=empty]")
    c.back(w - 1, 1, 2 if d > 3 else 1, E, "bunker_wall_clock[state=off]")
    lamps(c, 4, 3, 1, 1, on); litter(c, .1)
    return c


def servers(w, d, r, find=1, on=0):
    """Racks that were gutted for their copper, cables from the ceiling."""
    c = new(w, d, r)
    for x in range(1, w, 3):
        for z in range(1, d - (d > 4)):
            if r.random() < .85:
                c.put(x, 0, z, f"server_rack[facing=west,state={'broken' if r.random() < .5 else 'off'}]")
                if r.random() < .7: c.put(x, 1, z, "server_rack[facing=west,state=off]")
    if find: c.back(w - 1, 0, d - 1, E, "electronics_shelf[condition=stocked]")
    c.back(w - 1, 1, 0, N, "electric_breaker[state=broken]")
    for z in range(d): c.put(0, 3, z, "bunker_cable_tray[facing=north]")
    litter(c, .1, ("scattered_papers", "broken_glass_debris"))
    return c


def stripped(w, d, r, find=0, on=0):
    """Nothing left, and one sees it from the door: the ceiling down in places, cables, one chair."""
    c = new(w, d, r)
    c.put(r.randrange(1, w - 1), 0, r.randrange(1, d), f"swivel_chair[facing={r.choice(B.SIDES)}]")
    for _ in range(max(2, w * d // 14)):
        x, z = r.randrange(w), r.randrange(1, d)
        if (x, 0, z) not in c.cells: c.put(x, 0, z, f"roof_debris[facing={r.choice(B.SIDES)}]")
    litter(c, .1)
    return c


def seminar(w, d, r, find=1, on=0):
    """Rows of tables before a board: a cram school, a training room."""
    c = new(w, d, r)
    for x in range(1, w - 3, 2):
        for z in range(1, d):
            if z % 3 == 0 and d > 4: continue
            if r.random() < .88: c.put(x + 1, 0, z, "folding_table[facing=east]")
            if r.random() < .8: c.put(x, 0, z, f"folding_chair[facing={E if r.random() < .8 else r.choice(B.SIDES)}]")
    for z in range(1, d - 1): c.back(w - 1, 1, z, E, "briefing_board" if z % 2 else "military_bulletin_board")
    c.put(w - 1, 0, d - 1, "office_desk[facing=east]") if d > 3 else None
    if find: c.back(0, 0, d - 1, W, "crew_locker")
    lamps(c, 4, 3, 2, 1, on); litter(c, .12, ("scattered_papers",))
    return c


def store(w, d, r, find=2, on=0):
    """Goods nobody sent out: racks, crates, boxes."""
    c = new(w, d, r)
    for x in range(w):
        k = r.random()
        if k < .4: c.back(x, 0, d - 1, S, "pallet_rack[condition=loaded]"); c.back(x, 1, d - 1, S, f"pallet_rack[condition={r.choice(('empty', 'loaded'))}]")
        elif k < .6: c.put(x, 0, d - 1, "crate_stack"); c.put(x, 1, d - 1, "crate_stack") if r.random() < .5 else None
        elif k < .8: c.back(x, 0, d - 1, S, "paper_box_stack")
    if d > 3:
        for x in range(2, w - 1, 3): c.put(x, 0, d // 2, r.choice(("crate_stack", "paper_box_stack[facing=west]", "pallet_rack[condition=empty,facing=west]")))
    free = [(x, z) for x in range(w) for z in range(1, d) if (x, 0, z) not in c.cells]
    for i in range(find):
        if free: x, z = free.pop(r.randrange(len(free))); c.put(x, 0, z, f"cardboard_boxes[facing={r.choice(B.SIDES)}]")
    lamps(c, 5, 3, 2, 1, on); litter(c, .06, ("scattered_papers",))
    return c


def lockers(w, d, r, find=2, on=0):
    """Where the staff changed."""
    c = new(w, d, r)
    for x in range(w):
        if x < find or r.random() < .3: c.back(x, 0, d - 1, S, "tall_locker_bottom" if x < find else "crew_locker" if False else "steel_bookshelf[condition=empty]"); c.back(x, 1, d - 1, S, "tall_locker_top" if x < find else "steel_bookshelf[condition=empty]")
    c.put(min(w - 1, 2), 0, 1, "mess_bench[facing=north]") if d > 2 else None
    lamps(c, 4, 3, 1, 1, on); litter(c, .1)
    return c


def toilets(w, d, r, find=0, on=0):
    """Cubicles along the back wall, basins beside the door."""
    c = new(w, d, r)
    for x in range(0, w, 2):
        c.back(x, 0, d - 1, S, "barracks_toilet")
        if x + 1 < w: c.fill(x + 1, 0, d - 1, x + 1, 1, d - 1, "cleanroom_wall_panel")
    if d > 2: c.back(w - 1, 0, 1, E, "barracks_washbasin")
    c.put(w // 2, 3, d // 2, f"{LAMP}[state={'broken' if on else 'off'}]")
    return c


def pantry(w, d, r, find=1, on=0):
    """Where the tea was made."""
    c = new(w, d, r)
    for i, name in enumerate(("kitchen_sink", "kitchen_counter", "kitchen_stove")[:w - 1]): c.back(i, 0, d - 1, S, name)
    if find: c.big(w - 1, 0, d - 1, "home_fridge", N)
    if d > 3 and w > 3: c.put(1, 0, 1, "folding_table[facing=north]"); c.put(2, 0, 1, "folding_chair[facing=west]")
    c.put(w // 2, 3, d // 2, f"{LAMP}[state=off]")
    return c


def flat(w, d, r, find=2, on=0):
    """Someone lived here, behind the office: mats, bedding, a chest of drawers. It needs a floor of mats: see `mats`."""
    c = new(w, d, r)
    c.big(1, 0, d - 2, "futon", N)
    if find: c.back(w - 1, 0, d - 1, S, "tansu")
    if find > 1: c.back(w - 1, 0, 1, E, "shoe_rack")
    c.put(w // 2 + 1, 0, d // 2, "low_table"); c.put(w // 2, 0, d // 2, "floor_cushion")
    c.back(0, 0, d - 1, S, "tv_old") if w > 4 else None
    return c


def squat(w, d, r, find=2, on=0):
    """Somebody held out here for a while: sacks before the windows, a stove, bedding, tins."""
    c = new(w, d, r)
    for x in range(w):
        if x % 4 != 2: c.put(x, 0, d - 1, f"sandbag[facing=south,layers={r.choice((2, 3, 3))}]")
    c.put(1, 0, d - 3, "sleeping_bag[facing=north]") if d > 3 else None
    c.put(3, 0, d - 3 if d > 3 else 1, "field_stove[facing=south,state=off]"); c.put(4, 0, 1, "water_jerrycan"); c.put(w - 2, 0, 1, "ration_box") if find else None
    c.put(w - 1, 0, 1, "crate_stack"); c.back(w - 1, 0, 2, E, "steel_footlocker") if find > 1 else None
    c.put(w // 2, 0, 2 if d > 3 else 1, "folding_table[facing=north]"); c.put(w // 2 + 1, 0, 2 if d > 3 else 1, "folding_chair[facing=west]")
    litter(c, .12, ("scattered_papers", "leaf_litter"))
    return c


def dentist(w, d, r, find=2, on=0):
    """Two chairs, a screen between them, a cabinet with what is left in it."""
    c = new(w, d, r)
    for x in range(2, w - 2, 4): c.put(x, 0, d - 2, "barber_chair[facing=north]"); c.back(x + 1, 0, d - 1, S, "scrub_sink")
    for x in range(4, w - 1, 4): c.put(x, 0, d - 2, "medical_screen[facing=east]")
    if find: c.back(0, 0, d - 1, W, "medicine_cabinet")
    if find > 1: c.back(w - 1, 0, d - 1, E, "medical_file_cabinet")
    c.put(w - 1, 0, 1, "waiting_bench[facing=west]"); c.put(0, 0, 1, "reception_counter[facing=east]") if d > 4 else None
    lamps(c, 4, 3, 2, 2, on); litter(c, .1)
    return c


def snack(w, d, r, find=2, on=0):
    """A bar of eight seats, the bottles gone."""
    c = new(w, d, r)
    for x in range(1, w - 1):
        c.put(x, 0, d - 3 if d > 4 else d - 2, "izakaya_counter[facing=north]")
        if r.random() < .7: c.put(x, 0, d - 4 if d > 4 else d - 3, "bar_stool")
    if d > 4:
        for x in range(1, w - 2): c.back(x, 0, d - 1, S, ("kitchen_sink", "kitchen_counter", "steel_bookshelf[condition=empty]")[x % 3])
        if find: c.big(w - 2, 0, d - 1, "home_fridge", N)
    if find > 1: c.back(0, 0, 1, W, "cardboard_boxes")
    for x in range(2, w - 1, 3): c.put(x, 3, 1, "lantern_red[facing=south]")
    litter(c, .12, ("broken_glass_debris", "scattered_papers"))
    return c


def counters(w, d, r, find=2, on=0):
    """Where one drew a number: benches, a counter from wall to wall with a way through, desks and files behind it."""
    c = new(w, d, r)
    z = 3 if d > 5 else 2
    for x in range(w):
        if x not in (1, w - 2): c.put(x, 0, z, "reception_counter[facing=north]")
        if x % 3 == 0 and x not in (1, w - 2): c.put(x, 1, z, "mall_storefront_glass") if r.random() < .5 else c.put(x, 1, z, "crt_monitor[facing=south]")
        if d > 5 and x % 4 in (2, 3) and 1 < x < w - 2: c.put(x, 0, 1, "waiting_bench[facing=south]")
    for x in range(2, w - 2, 2):
        if r.random() < .8: c.put(x, 0, z + 1, f"swivel_chair[facing={r.choice((S, E, W))}]")
    for x in range(1, w - 1, 3):
        if d > z + 3: desk(c, x, d - 2, S, .5, 0); desk(c, x + 1, d - 2, S, .3, 0) if x + 1 < w - 1 else None
    files(c, 0, d - 1, S, 1, min(1, find))
    if find > 1: c.back(w - 1, 0, d - 1, E, "customs_file_cabinet")
    lamps(c, 4, 3, 2, 1, on); litter(c, .14, ("scattered_papers", "scattered_papers", "leaf_litter"))
    return c


def assembly(w, d, r, find=1, on=0):
    """Rows of seats before a platform with a long desk: where the town was talked over, and at the end where it was given up."""
    c = new(w, d, r)
    for z in range(1, d): c.put(w - 1, 0, z, "pier_timber_slab[type=bottom]"); c.put(w - 2, 0, z, "pier_timber_slab[type=bottom]")
    for z in range(2, d - 1): c.put(w - 4, 0, z, "folding_table[facing=west]") if z % 4 else None
    for x in range(1, w - 6, 2):
        for z in range(1, d):
            if z != d // 2 and r.random() < .82: c.put(x, 0, z, f"folding_chair[facing={E if r.random() < .8 else r.choice(B.SIDES)}]")
    c.back(w - 1, 2, d // 2, E, "bunker_wall_clock[state=off]")
    if find: c.back(0, 0, d - 1, W, "transit_case")
    lamps(c, 5, 4, 2, 1, on); litter(c, .1, ("scattered_papers",))
    return c


def schoolroom(w, d, r, find=1, on=0):
    """Desks in rows before the board, which hangs on the east wall; some pushed together, one before the door."""
    c = new(w, d, r)
    for x in range(1, w - 2, 2):
        for z in range(1, d):
            if z % 3 == 0: continue
            if r.random() < .85: c.put(x + 1, 0, z, "folding_table[facing=east]")
            if r.random() < .8: c.put(x, 0, z, f"folding_chair[facing={E if r.random() < .75 else r.choice(B.SIDES)}]")
    c.put(w - 1, 0, d - 1, "office_desk[facing=east]") if w % 2 else None
    if find: c.back(0, 0, d - 1, W, "crew_locker")
    lamps(c, 4, 3, 1, 1, on); litter(c, .12, ("scattered_papers", "scattered_papers", "leaf_litter"))
    return c


def laboratory(w, d, r, find=1, on=0):
    """Benches with taps, glass on the floor, a cupboard of bottles."""
    c = new(w, d, r)
    for x in range(1, w - 1, 3):
        for z in range(2, d - 1):
            c.put(x, 0, z, "clinical_tile_slab[type=top]" if z % 3 else "scrub_sink[facing=east]")
        c.put(x, 1, 2, "lab_microscope_set[facing=west]") if r.random() < .6 else None
        for z in (2, d - 2): c.put(x + 1, 0, z, "bar_stool") if r.random() < .8 else None
    if find: c.back(w - 1, 0, d - 1, E, "pharmacy_glass_cabinet[condition=stocked]")
    for x in range(0, w - 2, 2): c.back(x, 0, d - 1, S, "steel_bookshelf[condition=empty]"); c.back(x, 1, d - 1, S, "steel_bookshelf[condition=empty]")
    lamps(c, 4, 3, 1, 1, on); litter(c, .16, ("broken_glass_debris", "scattered_papers"))
    return c


# ---- shops on the ground -------------------------------------------------------------------------------------------------------------
def shelves(w, d, r, find=1, on=0, name="supermarket_shelf"):
    """Shelves in rows across, most of them bare, a till by the door."""
    c = new(w, d, r)
    spots = [(x, z) for x in range(1, w - 1) if x % 3 != 0 or w < 6 for z in range(2, d - 1, 2)]
    full = set(r.sample(spots, min(find, len(spots))))
    for x, z in spots:
        if r.random() < .85 or (x, z) in full: c.put(x, 0, z, f"{name}[facing=south,condition={'stocked' if (x, z) in full else r.choice(('empty', 'empty', 'collapsed'))}]")
    litter(c, .15); lamps(c, 4, 3, 1, 1, on)
    return c


def books(w, d, r, find=2, on=0):
    c = new(w, d, r)
    for x in range(w):
        c.back(x, 0, d - 1, S, "steel_bookshelf[condition=empty]"); c.back(x, 1, d - 1, S, "steel_bookshelf[condition=empty]")
    for x in range(1, w - 1, 2):
        for z in range(2, d - 2, 2): c.put(x, 0, z, f"magazine_rack[facing=south]") if (x + z) % 5 == 0 and find else c.put(x, 0, z, "steel_bookshelf[facing=south,condition=empty]")
    litter(c, .3, ("scattered_papers",)); lamps(c, 4, 3, 1, 1, on)
    return c


def cafe(w, d, r, find=1, on=0):
    c = new(w, d, r)
    for x in range(1, w - 1, 3):
        c.put(x, 0, 1 if d < 5 else 2, "low_table" if False else "food_court_table[facing=north]")
        c.put(x + 1, 0, 1 if d < 5 else 2, "folding_chair[facing=west]")
    for x in range(w - 1): c.put(x, 0, d - 2, "izakaya_counter[facing=north]") if d > 4 and x > 0 else None
    c.big(w - 1, 0, d - 1, "home_fridge", N) if find else None
    c.back(1, 0, d - 1, S, "kitchen_stove"); c.back(2, 0, d - 1, S, "kitchen_sink"); lamps(c, 4, 3, 1, 1, on); litter(c, .12)
    return c


EMPTIED = {"steel_bookshelf": "steel_bookshelf[condition=empty]", "medical_file_cabinet": "paper_box_stack", "customs_file_cabinet": "paper_box_stack", "crew_locker": "steel_bookshelf[condition=empty]",
           "magazine_rack": "steel_bookshelf[condition=empty]", "supermarket_shelf": "supermarket_shelf[condition=collapsed]", "cardboard_boxes": "wood_debris", "ration_box": None, "mailbox_bank": None,
           "transit_case": "scattered_papers", "shoe_rack": None, "trash_bags": "leaf_litter", "tansu": "wood_debris", "steel_footlocker": "wood_debris", "trash_cage": None}


def trim(p, most):
    """No more than `most` things to search in a place: what is over is found emptied, here and there in the house."""
    got = [k for k, l in sorted(p.cells.items()) if B.searchable(l.state)]
    p.rng.shuffle(got)
    left = len(got)
    for k in got:
        if left <= most: return
        name = p.name(*k)
        if name in EMPTIED:
            new_ = EMPTIED[name]
            p.put(*k, new_ and B.facing(new_, B.split(p.get(*k))[1].get("facing", N))); left -= 1
