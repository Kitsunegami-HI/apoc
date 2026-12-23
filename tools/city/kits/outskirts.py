"""For what is no house: halls of tin, yards, fences, stacks, tents, trees, and what grows and lies about between them."""
import math
from lib import blocks as B
from lib.canvas import E, N, S, W, Canvas, Look, Place, mix, turned_xz
from streets.kit import stone, weed

SOIL, TURF = "town_soil", "town_turf"
EARTH = ("road_gravel_shoulder", TURF, SOIL)
LEAF, PINE, DYING = "town_leaves", "town_leaves_pine", "town_leaves_withered"


# ---- the ground ------------------------------------------------------------------------------------------------------------------------
def patch(c, x, z, size, what, of=None, box=None):
    """One patch of the ground in one shape round (x, z), out of what may be replaced."""
    x0, z0, x1, z1 = box or (0, 0, c.w - 1, c.d - 1)
    grow, done = [(x, z)], []
    while grow and len(done) < size:
        p = grow.pop(c.rng.randrange(len(grow)))
        if p in done or not (x0 <= p[0] <= x1 and z0 <= p[1] <= z1) or of and c.name(p[0], 0, p[1]) not in of: continue
        done.append(p); c.put(p[0], 0, p[1], what)
        grow += [(p[0] + 1, p[1]), (p[0] - 1, p[1]), (p[0], p[1] + 1), (p[0], p[1] - 1)]
    return done


def yard(c, x0, z0, x1, z1, base="road_gravel_shoulder", grass=.06, dirt=.08, cracks=0.):
    """Ground nobody has swept for years: `base` with patches of grass, bare earth and, on a hard one, cracks."""
    c.fill(x0, 0, z0, x1, 0, z1, base)
    area, box, r = (x1 - x0 + 1) * (z1 - z0 + 1), (x0, z0, x1, z1), c.rng
    for share, what, size in ((grass, TURF, 9), (dirt, SOIL, 6), (cracks, "road_cracked", 9)):
        for _ in range(round(area * share / size)): patch(c, r.randint(x0, x1), r.randint(z0, z1), size, what, (base,), box)
    if base in ("asphalt_road", "weathered_concrete"):
        for _ in range(max(1, round(area / 60))): patch(c, r.randint(x0, x1), r.randint(z0, z1), 4, "road_gravel_shoulder", (base, "road_cracked"), box)


def green(c, x0, z0, x1, z1, much=.2, tall=.25, bush=.1, on=None):
    """What grows on open ground: most of it low, some of it over a man's head, thick by what stands there and thin in the middle."""
    r = c.rng
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            under = c.name(x, 0, z)
            if (x, 1, z) in c.cells or under not in (on or EARTH): continue
            by = sum((x + dx, 1, z + dz) in c.cells and c.name(x + dx, 1, z + dz) not in ("weeds", "leaf_litter", "moss_carpet_patch") for dx, dz in B.STEP.values())
            if r.random() > much * (1.7 if by else .8) * (1.5 if under == TURF else 1): continue
            k = r.random()
            if k < tall and (x, 2, z) not in c.cells: c.big(x, 1, z, "silver_grass", r.choice(B.SIDES))
            elif k < tall + bush: c.put(x, 1, z, "shrub")
            else: c.put(x, 1, z, weed(r))


def litter(c, x0, z0, x1, z1, y=1, much=.06):
    """Papers, leaves and glass on a floor: one walks over them."""
    r = c.rng
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if (x, y, z) in c.cells or (x, y - 1, z) not in c.cells or not B.is_full(c.get(x, y - 1, z)) or r.random() > much: continue
            c.put(x, y, z, r.choice((f"scattered_papers[facing={r.choice(B.SIDES)}]", f"leaf_litter[facing={r.choice(B.SIDES)}]", f"broken_glass_debris[facing={r.choice(B.SIDES)}]", f"leaf_litter[facing={r.choice(B.SIDES)}]")))


def mound(c, x, z, r, high=2, y=1, what=None, top="roof_debris"):
    """A heap one can climb: full blocks inside, thinner towards the edge, loose pieces over all of it."""
    for dx in range(-r, r + 1):
        for dz in range(-r, r + 1):
            cx, cz = x + dx, z + dz
            far = max(0, math.hypot(dx, dz) + c.rng.uniform(-.4, .4))
            if far > r or not (0 <= cx < c.w and 0 <= cz < c.d): continue
            h = round(high * (1 - (far / (r + .6)) ** 1.5) - .2)
            for k in range(max(0, h)):
                if (cx, y + k, cz) not in c.cells: c.put(cx, y + k, cz, what or c.rng.choice(("weathered_concrete", "town_block_wall")))
            if (cx, y + max(0, h), cz) in c.cells or c.rng.random() > .85: continue
            c.put(cx, y + max(0, h), cz, f"{top}[facing={c.rng.choice(B.SIDES)}]" if top and c.rng.random() < .3 else stone(c.rng, .3))


# ---- fences ------------------------------------------------------------------------------------------------------------------------------------
def fence(c, x0, z0, x1, z1, high=3, what="town_corrugated_rust", gaps=0, top=None):
    """A straight fence; `gaps` cells of it are a block or two lower. A thin one (corrugated_sheet, wire) looks to the side it is seen from."""
    out = [(x, z) for x in range(min(x0, x1), max(x0, x1) + 1) for z in range(min(z0, z1), max(z0, z1) + 1)]
    low = {c.rng.randrange(3, max(4, len(out) - 3)) for _ in range(gaps)}         # not at a corner, where one would fall between two fences
    for i, (x, z) in enumerate(out):
        h = high - (i in low or i - 1 in low) * c.rng.choice((1, 1, 2))
        for y in range(1, h + 1): c.put(x, y, z, what)
        if top and h == high: c.put(x, h + 1, z, top)


# ---- halls ---------------------------------------------------------------------------------------------------------------------------------------
def hall(c, x0, z0, x1, z1, eave, wall, plinth=None, roof="gable", tile="roof_tin_red", floor="weathered_concrete"):
    """Four walls of tin up to `eave` and a roof over them: `gable` (its end to the street), `long` (its slope to the street), `saw`
    (teeth four deep with glass in their upright side), `flat`. Gives the height of the ridge."""
    c.fill(x0, 0, z0, x1, 0, z1, floor)
    c.ring(x0, z0, x1, z1, 1, eave, wall)
    if plinth: c.ring(x0, z0, x1, z1, 1, 1, plinth)
    if roof == "gable": return c.gable_roof(x0, z0, x1, z1, eave + 1, "z", tile, end=wall)
    if roof == "long": return c.gable_roof(x0, z0, x1, z1, eave + 1, "x", tile, end=wall)
    if roof == "saw": return saw(c, x0, z0, x1, z1, eave + 1, wall, tile)
    c.flat_roof(x0, z0, x1, z1, eave + 1, deck="roof_tin_red" if tile == "roof_tin_red" else "town_roof_felt", rim=wall)
    return eave + 1


def saw(c, x0, z0, x1, z1, y, wall, tile="roof_tin_red", deep=4):
    """A works' roof: teeth that rise from the west, each with a strip of windows in its upright side to the east."""
    x = x0
    while x <= x1:
        n = min(deep, x1 - x + 1)
        for i in range(n):
            c.fill(x + i, y + i, z0, x + i, y + i, z1, f"{tile}_stairs[facing=east]")
            for z in (z0, z1): c.fill(x + i, y, z, x + i, y + i - 1, z, wall) if i else None
        last = x + n - 1
        for z in range(z0 + 1, z1):
            for h in range(1, n - 1): c.put(last, y + h, z, f"window_ribbon[facing=east,condition={c.rng.choice(('whole', 'broken', 'broken'))}]")
            c.put(last, y, z, wall)
        x += n
    return y + deep - 1


def holes(c, x0, z0, x1, z1, y0, y1, n=3, size=5, names=("roof_tin_red_stairs", "roof_tin_red", "roof_tin_red_slab", "roof_tile_grey_stairs")):
    """Sheets that have come off a roof: light comes in, and one may drop in."""
    cells = [k for k in c.cells if x0 <= k[0] <= x1 and z0 <= k[2] <= z1 and y0 <= k[1] <= y1 and c.name(*k) in names]
    for _ in range(n):
        if not cells: break
        grow, done = [c.rng.choice(sorted(cells))], []
        while grow and len(done) < size:
            k = grow.pop(c.rng.randrange(len(grow)))
            if k in done or k not in c.cells or c.name(*k) not in names or not (x0 <= k[0] <= x1 and z0 <= k[2] <= z1): continue
            done.append(k); c.put(*k, None); cells.remove(k)
            grow += [(k[0] + dx, k[1] + dy, k[2] + dz) for dx in (-1, 0, 1) for dy in (-1, 0, 1) for dz in (-1, 0, 1)]
    c.settle()


def gate(c, x, y, z, facing, wide, high, left="open", right=None, frame=None):
    """A wide doorway with a shutter in one or two leaves: open, half (one row down), low (to the last row but one), shut, bent."""
    dx, dz = (1, 0) if facing in (N, S) else (0, 1)
    c.fill(x, y, z, x + dx * (wide - 1), y + high - 1, z + dz * (wide - 1), None)
    leaves = [(0, wide, left)] if right is None else [(0, wide // 2, left), (wide // 2, wide - wide // 2, right)]
    for a, w, how in leaves:
        down, state = {"open": (0, "closed"), "half": (1, "closed"), "low": (high - 1, "bent"), "shut": (high, "closed"), "bent": (high, "bent")}[how]
        c.shutter(x + dx * a, y, z + dz * a, facing, w, high, down, state)
    if frame:
        for a in (-1, wide): c.fill(x + dx * a, y, z + dz * a, x + dx * a, y + high, z + dz * a, frame)
        c.fill(x, y + high, z, x + dx * (wide - 1), y + high, z + dz * (wide - 1), frame)


def lean(c, x0, z0, x1, z1, y, up=N, tile="roof_tin_red", thick=False):
    """A roof of little slope, half a block up for each cell on; gives the row it ends in. `thick`: a block through, as a fallen floor is."""
    n = (z1 - z0 if up in (N, S) else x1 - x0) + 1
    for i in range(n):
        k = i if up in (S, E) else n - 1 - i
        a, b = ((x0, z0 + k), (x1, z0 + k)) if up in (N, S) else ((x0 + k, z0), (x0 + k, z1))
        if thick:
            c.fill(a[0], y + i // 2, a[1], b[0], y + i // 2, b[1], tile if i % 2 else f"{tile}_slab[type=bottom]")
            if i and not i % 2: c.fill(a[0], y + i // 2 - 1, a[1], b[0], y + i // 2 - 1, b[1], f"{tile}_slab[type=top]")
        else: c.fill(a[0], y + i // 2, a[1], b[0], y + i // 2, b[1], f"{tile}_slab[type={'top' if i % 2 else 'bottom'}]")
    return y + (n - 1) // 2


# ---- things ----------------------------------------------------------------------------------------------------------------------------------------------
def tent(c, x0, z0, x1, z1, wall="military_tent_wall", roof="military_tent_roof", door=None, torn=0, y=1, floor="pier_timber_planks"):
    """Canvas walls two high under a canvas roof. `door`: [(side, cell along it)]; `torn` leaves so many roof cells out. The tied-back
    flap of the army's tents leaves ten sixteenths, too little for some that come after a player: theirs has a strip curtain instead."""
    if floor: c.fill(x0 + 1, y - 1, z0 + 1, x1 - 1, y - 1, z1 - 1, floor)
    for yy in (y, y + 1):
        for x in range(x0, x1 + 1): c.put(x, yy, z0, f"{wall}[facing=north,open=false]"); c.put(x, yy, z1, f"{wall}[facing=south,open=false]")
        for z in range(z0 + 1, z1): c.put(x0, yy, z, f"{wall}[facing=west,open=false]"); c.put(x1, yy, z, f"{wall}[facing=east,open=false]")
    for side, i in door or [(S, (x0 + x1) // 2)]:
        x, z = {N: (i, z0), S: (i, z1), W: (x0, i), E: (x1, i)}[side]
        if wall == "quarantine_tarp":
            for yy in (y, y + 1): c.put(x, yy, z, f"{wall}[facing={side},open=true]")
        else: c.put(x, y, z, None); c.put(x, y + 1, z, f"quarantine_strip_curtain[facing={side}]")
    c.fill(x0, y + 2, z0, x1, y + 2, z1, f"{roof}[facing=south]")
    for _ in range(torn): c.put(c.rng.randint(x0 + 1, x1 - 1), y + 2, c.rng.randint(z0 + 1, z1 - 1), None)


def tree(c, x, z, high=5, r=2, leaf=LEAF, bare=0., y=1):
    """A trunk with a crown of a few round lumps, a bough to each of a big one; `bare` is how much of it has lost its leaves."""
    q = c.rng
    c.fill(x, y, z, x, y + high - 1, z, "town_trunk[axis=y]")
    if B.is_full(c.get(x, y - 1, z) or "stone"): c.put(x, y - 1, z, SOIL)
    lumps = [(x, y + high, z, r)]
    for a in range(3):
        t = a * 2.1 + q.random()
        lumps.append((x + round(math.cos(t) * r * .8), y + high - 1 + q.randint(-1, 1), z + round(math.sin(t) * r * .8), max(1, r - 1)))
    # by the edge of the lot it leans in, where it would else be cut off flat
    lumps = [(min(max(lx, lr), c.w - 1 - lr), ly, min(max(lz, lr), c.d - 1 - lr), lr) for lx, ly, lz, lr in lumps]
    for lx, ly, lz, lr in lumps[1:] if r > 2 else ():
        along, n = ((1, 0), lx - x) if abs(lx - x) >= abs(lz - z) else ((0, 1), lz - z)
        for k in range(1, abs(n) + 1):
            p = (x + along[0] * k * (1 if n > 0 else -1), y + high - 1 - (lr % 2), z + along[1] * k * (1 if n > 0 else -1))
            if not (0 <= p[0] < c.w and 0 <= p[2] < c.d) or p in c.cells: break
            c.put(*p, f"town_trunk[axis={'x' if along[0] else 'z'}]")
    for lx, ly, lz, lr in lumps:
        for dx in range(-lr, lr + 1):
            for dy in range(-lr, lr + 1):
                for dz in range(-lr, lr + 1):
                    p = (lx + dx, ly + dy, lz + dz)
                    if not (0 <= p[0] < c.w and 0 <= p[2] < c.d) or p in c.cells or p[1] < y + 2: continue
                    if math.dist((dx, dy * 1.25, dz), (0, 0, 0)) <= lr + .3 - q.random() * .6 and q.random() > bare: c.put(*p, leaf)
    loose(c, x - r - 3, z - r - 3, x + r + 3, z + r + 3)


def loose(c, x0, z0, x1, z1):
    """Leaves that hang on nothing after dice and the edge of the lot had their say."""
    leaf = {k for k in c.cells if x0 <= k[0] <= x1 and z0 <= k[2] <= z1 and c.name(*k) in (LEAF, PINE, DYING)}
    held = {k for k in leaf if any(n in c.cells and n not in leaf for n in c.beside(*k))}
    q = list(held)
    while q:
        for n in c.beside(*q.pop()):
            if n in leaf and n not in held: held.add(n); q.append(n)
    for k in leaf - held: c.cells.pop(k)


def pile(c, x0, z0, x1, z1, high, what, y=1, step=1):
    """Stacked timber, pipes, bricks: each layer a little shorter than the one under it, along its longer side."""
    for k in range(high):
        ax, az = (k * step if x1 - x0 >= z1 - z0 else 0), (k * step if z1 - z0 > x1 - x0 else 0)
        if x1 - ax < x0 + ax or z1 - az < z0 + az: return
        c.fill(x0 + ax, y + k, z0 + az, x1 - ax, y + k, z1 - az, what)


def skeleton(c, xs, zs, y0, y1, post="gantry_steel_truss"):
    for x in xs:
        for z in zs: c.fill(x, y0, z, x, y1, z, post)


# ---- the whole --------------------------------------------------------------------------------------------------------------------------------------------
def flip(c):
    """Left for right, with cars and signs in it: those stand where their mirror image would, themselves unchanged."""
    side = {E: W, W: E}
    out, plain, big = Canvas(c.w, c.d), Canvas(c.w, c.d), {}
    for k, l in c.cells.items():
        name = B.short(l.state)
        if name in B.BIG: big.setdefault(c._thing(k), []).append(k)
        else: plain.cells[k] = l
    out.cells = plain.mirrored().cells
    for (name, facing, *_), cells in big.items():
        state = B.split(c.get(*cells[0]))[1]
        props = ",".join(f"{a}={b}" for a, b in state.items() if a not in ("part", "facing"))
        out.big(c.w - 1 - max(k[0] for k in cells), min(k[1] for k in cells), min(k[2] for k in cells), f"{name}[{props}]" if props else name, side.get(facing, facing))
    out.notes = [(k, ((c.w - 1 - b[0], a[1], a[2]), (c.w - 1 - a[0], b[1], b[2]))) for k, (a, b) in c.notes]
    out.rng = c.rng
    return out


def weighty(p):
    """How many solid blocks each lot has over its ground within twenty: the test of a built town takes one of 256 or fewer for no building."""
    out = {}
    for (x, y, z), s in p.joined().items():
        if 1 <= y <= 20 and B.is_solid(s): out[x // 16, z // 16] = out.get((x // 16, z // 16), 0) + 1
    return {(i, j): out.get((i, j), 0) for i in range(p.lots[0]) for j in range(p.lots[1])}


def wild(p):
    """A place of one lot as it stands in open country: no pavement before it, its edges gone over into the grass of the land, which is another green."""
    c = Place(p.id, seed="wild", fronts=False)
    c.cells, c.notes = dict(p.cells), list(p.notes)
    r = c.rng
    for x in range(16): c.put(x, 0, 15, "road_gravel_shoulder" if r.random() < .3 else TURF)
    for i in range(16):
        for x, z in ((i, 0), (i, 15), (0, i), (15, i)):
            if c.name(x, 0, z) in EARTH and r.random() < .75: c.put(x, 0, z, "grass_block" if r.random() < .6 else TURF)
    green(c, 0, 15, 15, 15, much=.6, on=(*EARTH, "grass_block"))
    return c
