"""What places, streets and screenshots measure, beside what is usual: a yardstick for the eye, not a gate; nothing is refused by it. It alone wants numpy and Pillow.

The usual is the middle, with what a tenth is under and what a tenth is over: for a place of all there are of its kind, each as often as it stands in a town (`measure all`), for a
street of twelve districts of each belt (`measure streets --many 12`; its views are a sample: two points more or less mean nothing), for a screenshot of ten streets of the towns as they
are. After a change on a large scale run those again and put the new numbers here. What they are for: docs/scene-content.md."""
import collections, random
import numpy as np
from PIL import Image
from . import blocks as B, picture, signs
from .canvas import turned_xz
from .looks import lab, shape, strong
from streets.kit import CARS

KINDS = {"shop": "shops", "shops": "shops", "yokocho": "shops", "homes": "homes", "offices": "offices", "outskirts": "outskirts"}
PLACE = {                       # (a tenth is under this, the middle, a tenth over this)
    "width of a house": dict(shops=(4, 7, 11), homes=(6, 9, 14), offices=(4, 9, 14), outskirts=(4, 7, 12)),
    "height of its front wall": dict(shops=(6, 11, 16), homes=(6, 8, 19), offices=(12, 25, 37), outskirts=(4, 8, 12)),
    "its storeys": dict(shops=(1, 2, 3), homes=(1, 2, 5), offices=(2, 4, 6), outskirts=(1, 1, 2)),
    "openings in the front, %": dict(shops=(22, 25, 30), homes=(6, 23, 29), offices=(21, 31, 41), outskirts=(9, 22, 41)),
    "largest blank of the front": dict(shops=(14, 20, 36), homes=(2, 7, 16), offices=(13, 32, 44), outskirts=(4, 9, 24)),
    "largest blank of a flank": dict(shops=(20, 36, 56), homes=(5, 21, 50), offices=(28, 50, 74), outskirts=(12, 20, 35)),
    "signs on the front": dict(shops=(1, 2, 3), homes=(0, 0, 0), offices=(0, 1, 3), outskirts=(0, 0, 1)),
    "strong colour in the front, %": dict(shops=(.3, 1.4, 3.1), homes=(0, .2, 2.5), offices=(.1, .5, 1.6), outskirts=(0, .4, 2.4)),
    "things to search on a lot": dict(shops=(5, 7, 8), homes=(3, 6, 8), offices=(5, 7, 7), outskirts=(3, 5, 7)),
    "furniture on 100 of a floor": dict(shops=(8, 20, 26), homes=(10, 14, 22), offices=(9, 20, 31), outskirts=(7, 18, 28)),
    "floor within 2 of furniture, %": dict(shops=(52, 86, 98), homes=(52, 70, 89), offices=(56, 80, 95), outskirts=(63, 87, 97))}
STREET = {
    "clear width at eye height": dict(main=(10, 19, 28), minor=(7, 9, 21), alley=(7, 11, 22)),
    "things on 16 blocks": dict(main=(6, 10, 15), minor=(8, 14, 21), alley=(7, 17, 25)),
    "longest stretch without cover": dict(main=(4, 9, 13), minor=(2, 3, 7), alley=(3, 5, 8)),
    "sky in a view, %": dict(main=(12, 23, 34), minor=(2, 17, 26), alley=(2, 12, 20)),
    "ground in a view, %": dict(main=(18, 22, 28), minor=(11, 18, 25), alley=(12, 18, 24)),
    "walls, sheds, decks in a view, %": dict(main=(17, 31, 46), minor=(28, 41, 53), alley=(30, 43, 54)),
    "green in a view, %": dict(main=(4, 8, 15), minor=(4, 11, 23), alley=(7, 12, 30)),
    "signs to read in a view": dict(main=(0, 1, 4), minor=(0, 0, 3), alley=(0, 1, 5))}
SHOT = {"sky, %": (9, 18, 30), "green, %": (8, 11, 20), "colour outside the sky, C*": (4.5, 4.9, 5.5), "strongest twentieth is over, C*": (12, 13, 14)}

WALLS = ("town_plaster", "town_tile", "town_wood_siding", "town_block_wall", "town_corrugated", "weathered_concrete", "quay_concrete", "clinical_tile", "mall_cladding", "burnt_siding",
         "town_fascia", "reinforced_architectural", "pier_timber_planks", "highway_soffit", "shipping_container")
OPENINGS = {"window_sliding", "window_ribbon", "window_frosted", "shopfront_glass", "mall_storefront_glass", "roller_shutter", "noren", "shop_door_glass", "apartment_door", "sliding_door_wood",
            "ship_door", "hospital_swing_door", "shoji_screen", "boarded_window"}
BUILT = (*WALLS, "reinforced_", "bunker_dado", "hospital_dado", "cleanroom_wall", "tank_shell", "gantry_steel", "utility_pole", "steel_scaffolding", "desert_tent_wall")
PARTS = OPENINGS | set("""timber_post steel_post burnt_beam pier_piling town_trunk town_soil wire_mesh_fence weathered_concrete_wall caged_ladder cubicle_partition medical_screen guardrail
 balcony_railing balcony_panel catwalk_railing mall_glass_railing highway_parapet downpipe gas_meter electric_meter barrier_gate""".split())
ON_A_WALL = ("shop_sign_", "blade_sign_", "wall_advert_", "nobori", "koban_sign", "name_board", "price_sign")
PLANTS = {"weeds", "moss_carpet_patch", "leaf_litter", "shrub", "silver_grass", "garden_hedge", "ivy", "ivy_hanging", "town_leaves", "town_leaves_pine", "town_leaves_withered", "town_turf"}
HEAPED = {"crate_stack", "cardboard_boxes", "paper_box_stack", "oil_drum", "pier_timber_planks"}
THINGS = HEAPED | set("""utility_pole_base traffic_cone traffic_barrier caution_a_frame jersey_barrier sandbag czech_hedgehog guard_pipe bicycle trash_cage trash_bags mall_trash_bin drink_machine_red
 drink_machine_white drink_machine_blue vending_machine planter standing_board nobori lantern_red road_sign bus_stop_sign post_box street_bench phone_booth traffic_light""".split())


def is_wall(n): return n is not None and n.startswith(WALLS) and (n == "town_block_wall" or not n.endswith(("_slab", "_stairs", "_wall")))


# ---- places --------------------------------------------------------------------------------------------------------------------------------------
class Side:
    """Sixteen blocks of one side of a place, looked at from outside: i from the left, y up, k in from the edge of the lot."""
    def __init__(self, p, side, lot):
        self.p, self.side, self.first, self.high, self.deep = p, side, 16 * lot, p.height, min(16, p.w if side in ("east", "west") else p.d)
        body = lambda n: is_wall(n) or n in OPENINGS
        self.plane, self.surf = {}, {}          # how far in the wall of a column stands; what it shows there
        for i in range(16):
            for k in range(self.deep):
                col = [body(self.name(i, y, k)) for y in range(1, 9)]
                if sum(col[:6]) >= 3 and any(col[2:6]) and any(col[3:]): self.plane[i] = k; break
        for i, k in self.plane.items():
            for y in range(1, self.high):
                n = next((n for q in range(max(0, k - 2), min(self.deep, k + 4)) if body(n := self.name(i, y, q))), None)
                if n: self.surf[i, y] = n
        self.top = {i: max(y for a, y in self.surf if a == i) for i in self.plane}

    def at(self, i, y, k):
        p, i = self.p, i + self.first
        return {"west": (k, y, i), "east": (p.w - 1 - k, y, p.d - 1 - i), "north": (p.w - 1 - i, y, k), "south": (i, y, p.d - 1 - k)}[self.side]

    def name(self, i, y, k): return self.p.name(*self.at(i, y, k))

    def houses(self):
        """The columns of each house: where the wall is of another material, or steps back by four, another begins; one less than three wide goes to its wider neighbour."""
        main, out = {}, []
        for i in self.plane:
            c = collections.Counter(n.removesuffix("_worn") for (a, _), n in self.surf.items() if a == i and is_wall(n) and not n.startswith(("burnt", "pier_timber", "town_fascia", "mall_cladding")))
            main[i] = c.most_common(1)[0][0] if c else None
        of = lambda h: next(iter(collections.Counter(main[i] for i in h if main[i]).most_common(1)), (None,))[0]
        goes_on = lambda a, b: a[-1] + 1 == b[0] and abs(self.plane[a[-1]] - self.plane[b[0]]) < 4
        for i in sorted(self.plane):
            if out and goes_on(out[-1], [i]) and (main[i] == main[i - 1] or None in (main[i], main[i - 1])): out[-1].append(i)
            else: out.append([i])
        while len(out) > 1 and (thin := next((h for h in out if len(h) < 3), None)):
            out.remove(thin)
            wide = max((h for h in out if h[-1] == thin[0] - 1 or h[0] == thin[-1] + 1), key=len, default=[])
            wide += thin; wide.sort()
        for k in range(len(out) - 1, 0, -1):            # one house with a post in it
            if goes_on(out[k - 1], out[k]) and of(out[k]) and of(out[k]) == of(out[k - 1]): out[k - 1] += out.pop(k)
        return out

    def before(self):
        """The cells of the wall that something stands or hangs before, and how many signs there are."""
        p, covered, signs = self.p, set(), set()
        for (side, n), c in p.hung.items():
            if side == self.side: covered |= {(16 * n + 15 - z - self.first, y) for _, y, z in c.cells}
        for i in range(16):
            for k in range(self.plane.get(i, min(6, self.deep))):
                for y in range(1, self.high):
                    c = self.at(i, y, k); n = p.name(*c)
                    if n is None: continue
                    covered.add((i, y))
                    if n.startswith(ON_A_WALL) and (n == "nobori" or B.split(p.get(*c))[1].get("facing") == self.side): signs.add(p._thing(c))
        return covered, len(signs)

    def blank(self, covered):
        """The largest rectangle of wall with no opening in it and nothing before it."""
        bare, high, best = {c for c, n in self.surf.items() if is_wall(n) and c not in covered}, [0] * 17, 0
        for y in range(1, self.high):
            high = [high[i] + 1 if (i, y) in bare else 0 for i in range(16)] + [0]
            for i in range(16):
                low, j = high[i], i
                while low: best = max(best, low * (j - i + 1)); j += 1; low = min(low, high[j])
        return best

    def strong(self):
        """How much of what one sees of it from over the way is of a strong colour, %."""
        first = lambda i, y: next((v for q in range(min(self.deep, self.plane[i] + 5)) if (s := self.p.get(*self.at(i, y, q))) and (v := strong(s)) is not None), None)
        got = [v for i in self.plane for y in range(1, self.top[i] + 1) if (v := first(i, y)) is not None]
        return 100 * sum(got) / max(1, len(got))


def is_furniture(s):
    """What one bumps into that is no wall, door, window, partition, post, rail or stair."""
    n = B.short(s)
    return bool(B.boxes(s)) and n not in PARTS and not n.startswith(BUILT) and not n.endswith(("_stairs", "_slab"))


def furnished(cells, storey, least=11):
    """Of the rooms of a storey, none of less than `least` cells: how many cells of the floor have furniture on them, on 100; and how many of the free ones have some within two
    cells in the same room. As tools/structures/README.md counts the set buildings. None if it has no such room."""
    done, floor, things, near = set(), 0, 0, 0
    for piece in storey:
        free, full, q = {c: y for c, (y, _) in piece.items()}, set(), [(c, y) for c, (y, _) in piece.items()]
        while q:
            (x, z), y = q.pop()
            for c in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
                if c in free or c in full or c in done or (c[0], y, c[1]) not in cells or not is_furniture(cells.get((c[0], y + 1, c[1]), B.AIR)): continue
                if any((c[0], k, c[1]) in cells for k in range(y + 3, y + 12)): full.add(c); q.append((c, y))
        if len(free) + len(full) < least: continue
        done |= full; floor += len(free) + len(full); things += len(full)
        for c in free:
            got = {c}
            for _ in range(2): got |= {(x + i, z + k) for x, z in got for i in (-1, 0, 1) for k in (-1, 0, 1)} & (free.keys() | full)
            near += bool(got & full)
    return floor and (100 * things / floor, 100 * near / max(1, floor - things)) or None


def place(p):
    """{what is measured: [its values]}, by the names in PLACE."""
    cells = p.joined()
    out, floors = collections.defaultdict(list), picture.storeys(p, cells)
    for lot in range(p.lots[0]):
        s = Side(p, "south", lot)
        if len(s.plane) < 4: continue
        covered, signs = s.before()
        whole = sum(s.top.values())
        out["openings in the front, %"].append(100 * (whole - sum(map(is_wall, s.surf.values()))) / whole)
        out["largest blank of the front"].append(s.blank(covered)); out["signs on the front"].append(signs); out["strong colour in the front, %"].append(s.strong())
        for h in s.houses():
            tops, room = sorted(s.top[i] for i in (h[1:-1] if len(h) > 4 else h)), [s.at(i, 0, k)[::2] for i in h[1:-1] or h for k in range(s.plane[i] + 1, min(s.deep, s.plane[i] + 9))]
            out["width of a house"].append(len(h)); out["height of its front wall"].append(tops[len(tops) // 2])
            out["its storeys"].append(max(1, sum(sum(c in piece for piece in storey for c in room) >= .2 * len(room) for storey in floors)))
    for side in ("west", "east"):
        for lot in range(p.lots[1]):
            s = Side(p, side, lot)
            if len(s.plane) >= 4: out["largest blank of a flank"].append(s.blank(s.before()[0]))
    for much, near in filter(None, (furnished(cells, storey) for storey in floors)): out["furniture on 100 of a floor"].append(much); out["floor within 2 of furniture, %"].append(near)
    out["things to search on a lot"].append(sum(any(B.searchable(s) for _, s in l.options) for l in p.cells.values()) / (p.lots[0] * p.lots[1]))
    return out


# ---- streets -------------------------------------------------------------------------------------------------------------------------------------
def rays(grid, shapes, eye, way, w=160, h=90, fov=70, far=112):
    """What one sees from there: for each ray the number of the state it meets, 0 for the sky, and in which cell."""
    f = np.array(way, float) / np.linalg.norm(way); r = np.cross(f, (0, 1, 0)); r /= np.linalg.norm(r); k = np.tan(np.radians(fov / 2))
    a, b = np.meshgrid(((np.arange(w) + .5) / w * 2 - 1) * k * w / h, (1 - (np.arange(h) + .5) / h * 2) * k)
    d = (f + a[..., None] * r + b[..., None] * np.cross(r, f)).reshape(-1, 3); d /= np.linalg.norm(d, axis=1, keepdims=True)
    hit, cell, live, t = np.zeros(len(d), int), np.zeros((len(d), 3), int), np.arange(len(d)), .35
    while t < far and len(live):
        p = eye + d[live] * t; c = np.floor(p).astype(int)
        s = np.where(((c >= 0) & (c < grid.shape)).all(1), grid[tuple(np.clip(c, 0, np.array(grid.shape) - 1).T)], 0)
        on = shapes[(s, *((p - c) * 16).astype(int).T)]
        hit[live[on]], cell[live[on]] = s[on], c[on]
        live = live[~on]; t += min(.3, .05 + .004 * t)
    return hit, cell


class District:
    """A made-up piece of town as numbers: which state is in each cell, and of each state its shape and what it counts as."""
    def __init__(self, belt, seed, places):
        cells, self.plan, self.roads, who = picture.made_up(belt, seed, places)
        self.cells = {c: s for c, s in cells.items() if min(c) >= 0 and c[1] < 64 and B.short(s) != "spawn_marker"}
        self.states = [B.AIR, *sorted(set(self.cells.values()))]; number = {s: i for i, s in enumerate(self.states)}
        self.grid = np.zeros((16 * len(self.plan[0]) + 1, 64, 16 * len(self.plan) + 1), int)
        for c, s in self.cells.items(): self.grid[c] = number[s]
        self.homes = np.array([[who.get((x, z)) is not None for z in range(len(self.plan) + 1)] for x in range(len(self.plan[0]) + 1)])
        self.shapes = np.array([shape(s) if i else np.zeros((16, 16, 16), bool) for i, s in enumerate(self.states)])
        of = lambda what: np.array([what(B.short(s), s) for s in self.states], bool)
        self.green, self.sign = of(lambda n, s: n in PLANTS), of(lambda n, s: n.startswith(ON_A_WALL) or n in ("standing_board", "lantern_red", "noren") and signs.says(s) is not None)
        self.thin = of(lambda n, s: n in CARS or n.startswith(("utility_pole", "overhead_wires", "street_lamp", "traffic_light", "gantry")))
        self.wall = of(lambda n, s: is_wall(n) or n.startswith(("highway", "roof_t")) or n.endswith(("_slab", "_stairs")) or n in OPENINGS | {"timber_post", "steel_post", "wire_mesh_fence", "weathered_concrete_wall"})
        chest = of(lambda n, s: s != B.AIR and (n not in PLANTS or n == "garden_hedge") and max((b[4] for b in B.boxes(s)), default=0) >= 12)
        self.low, self.high = chest[self.grid[:, 1]], chest[self.grid[:, 2]]

    def straights(self):
        """The stretches of street that lead straight on between two lots, but for those under a highway: (x, z, the axis along it)."""
        at = lambda x, z: self.plan[z][x] if 0 <= z < len(self.plan) and 0 <= x < len(self.plan[0]) else "+"
        for x, z in self.roads:
            sides = {"x": at(x - 1, z) + at(x + 1, z), "z": at(x, z - 1) + at(x, z + 1)}
            for along, across in ("xz", "zx"):
                if "." not in sides[along] and sides[across] == ".." and not self.grid[16 * x + 8, 12:14, 16 * z + 8].any(): yield x, z, along

    def stretch(self, x, z, along):
        """One of them."""
        x0, z0, n, edge = 16 * x, 16 * z, 0, 3 if self.roads[x, z] == "main" else 4            # how many rows on each side are not the roadway
        box = {(x, y, z): s for x in range(16) for y in range(1, 12) for z in range(16) if (s := self.cells.get((x0 + x, y, z0 + z)))}
        heap = lambda *c: c in box and B.short(box[c]) in HEAPED
        for (x, y, z), s in box.items():
            name, p = B.short(s), B.split(s)[1]
            if p.get("part", "0") != "0" or p.get("half") == "upper": continue
            if name in HEAPED: n += not (heap(x - 1, y, z) or heap(x, y, z - 1) or heap(x, y - 1, z))         # those side by side are one
            else: n += name in THINGS or name in CARS or name.startswith(("blade_sign", "shop_sign"))
        low, high = (self.low, self.high) if along == "x" else (self.low.T, self.high.T)
        if along == "z": x0, z0 = z0, x0
        gap = most = 0
        for i in [*range(16)] * 2: gap = 0 if low[x0 + i, z0 + edge:z0 + 16 - edge].any() else gap + 1; most = max(most, gap)
        first = lambda i, zs: next((r for r, z in enumerate(zs) if 0 <= z < low.shape[1] and low[x0 + i, z] and high[x0 + i, z]), None)
        ways = [(first(i, range(z0 + 7, z0 - 13, -1)), first(i, range(z0 + 8, z0 + 28))) for i in range(16)]
        return {"things on 16 blocks": [n], "longest stretch without cover": [most], "clear width at eye height": [a + b for a, b in ways if None not in (a, b)]}

    def view(self, lot, d):
        """What there is to be seen along a street from a lot of it, looking the way `d`; nothing if there is no place to stand."""
        x0, z0 = 16 * lot[0] + 8, 16 * lot[1] + 8
        free = lambda x, z: all(B.short(self.cells.get((x + a, y, z + b), "weeds")) in PLANTS for a in (-1, 0, 1) for b in (-1, 0, 1) for y in (1, 2, 3))
        x, z = next(((x, z) for o in (2, -2, 1, -1, 0, 3, -3) for back in (7, 5, 3, 1) if free(x := x0 - d[0] * back + abs(d[1]) * o, z := z0 - d[1] * back + abs(d[0]) * o)), (None, None))
        if x is None: return {}
        hit, c = rays(self.grid, self.shapes, np.array((x + .5, 2.62, z + .5)), (20 * d[0], 1.5, 20 * d[1]))
        green, up, signs = self.green[hit], c[:, 1] > 0, collections.Counter()
        for s, (x, y, z) in zip(hit[self.sign[hit]], c[self.sign[hit]]):
            name, p = B.short(self.states[s]), B.split(self.states[s])[1]
            w, h, deep = B.BIG.get(name, (1, 1, 1)); n = int(p.get("part", 0)); nx, nz = turned_xz(n % w, n // w // h, w, deep, B.SIDES.index(p.get("facing", "north")))
            signs[name, x - nx, y - n // w % h, z - nz] += 1
        share = lambda on: [100 * (on & (hit > 0)).mean()]
        return {"sky in a view, %": [100 * (hit == 0).mean()], "ground in a view, %": share(~up & ~green), "green in a view, %": share(green),
                "walls, sheds, decks in a view, %": share(up & ~green & ~self.thin[hit] & (self.wall[hit] | self.homes[c[:, 0] // 16, c[:, 2] // 16])), "signs to read in a view": [sum(n >= .001 * len(hit) for n in signs.values())]}


# ---- screenshots ---------------------------------------------------------------------------------------------------------------------------------
def shot(path):
    """The sky is what is of the colour of the brightest in the topmost rows; green what is greenish, not grey and not a speck."""
    a = np.asarray(Image.open(path).convert("RGB")); c = lab(a); h, w = a.shape[:2]
    top = c[:30].reshape(-1, 3); sky = (np.abs(c - np.median(top[top[:, 0] >= np.percentile(top[:, 0], 70)], 0)) < (9, 5, 6)).all(-1)
    much, hue = np.hypot(c[..., 1], c[..., 2]), np.degrees(np.arctan2(c[..., 2], c[..., 1])) % 360
    green = (hue > 97) & (hue < 160) & (much > 9) & (c[..., 0] < 74) & ~sky
    green &= np.asarray(Image.fromarray((green * 255).astype(np.uint8)).resize((w // 4, h // 4), Image.BOX).resize((w, h), 0)) > 90
    rest = much[~sky] if (~sky).any() else much
    return {"sky, %": [100 * sky.mean()], "green, %": [100 * green.mean()], "colour outside the sky, C*": [float(np.median(rest))], "strongest twentieth is over, C*": [float(np.percentile(rest, 95))]}


# ---- said ----------------------------------------------------------------------------------------------------------------------------------------
def middle(values, weights=None):
    """The value a tenth is under, the middle one, and the one a tenth is over."""
    v, w = np.asarray(values, float), np.asarray(weights or [1] * len(values), float)
    o = np.argsort(v); c = np.cumsum(w[o]) / w.sum()
    return [v[o][min(len(v) - 1, np.searchsorted(c, q))] for q in (.1, .5, .9)]


def table(name, got, said, weights=None, one=False):
    """A line for each measure: what it is here, what is usual, and an arrow where it is over or under that. Of `one` thing every value, of many the middle and the tenths."""
    say = lambda v: f"{v:.1f}" if round(v, 1) % 1 and v < 10 else f"{v:.0f}"
    print(f"{name}\n  {'':34}{'here':>20}    usual")
    for k, (low, mid, high) in said.items():
        if not got.get(k): print(f"  {k:34}{'-':>20}"); continue
        a, m, b = middle(got[k], weights and weights[k])
        here = [float(say(v)) for v in (got[k] if one else [m])]
        off = ("^" if max(here) > high else "") + ("v" if min(here) < low else "")
        print(f"  {k:34}{' '.join(map(say, got[k])) if one else f'{say(m)} ({say(a)} to {say(b)})':>20} {off:2} {say(mid)} ({say(low)} to {say(high)})")


def usual(what, kind): return {k: v[kind] for k, v in what.items()}
def of_places(found): return [(f"{p.id}, {k}", place(p), usual(PLACE, k), None, True) for p in found for k in [KINDS[p.group.split("_")[0]]]]
def of_shots(paths): return [(f, shot(f), SHOT, None, True) for f in paths]


def of_all(places):
    """All places of each kind together, each as often as it stands in a town."""
    import town
    often, got = collections.Counter(), {kind: (collections.defaultdict(list), collections.defaultdict(list)) for kind in dict.fromkeys(KINDS.values())}
    for one in (True, False):
        for belt in town.BELTS:
            for name, n in town.shares(belt, [p for p in places if (p.lots == (1, 1)) == one]).items(): often[name] += n * town.TOWNS[belt.split("_")[0]]["often"] * (1 if one else .3)
    for p in places:
        values, weights = got[KINDS[p.group.split("_")[0]]]
        for k, v in place(p).items(): values[k] += v; weights[k] += [often[p.id]] * len(v)
    return [(kind, values, usual(PLACE, kind), weights) for kind, (values, weights) in got.items()]


def of_streets(belts, many, places, views=5):
    """`many` made-up districts of each belt together, by the width of the road."""
    out = {k: collections.defaultdict(list) for k in ("main", "minor", "alley")}
    for belt in belts:
        for seed in range(100, 100 + many):
            d = District(belt, seed, places)
            spots = [(c, way) for c in d.roads for way in B.STEP.values() if all((c[0] + way[0] * i, c[1] + way[1] * i) in d.roads for i in range(1, 4))]
            for c, got in [(s[:2], d.stretch(*s)) for s in d.straights()] + [(c, d.view(c, way)) for c, way in random.Random(seed).sample(spots, min(views, len(spots)))]:
                for k, v in got.items(): out[d.roads[c]][k] += v
    return [(f"{road}: {len(got['things on 16 blocks'])} stretches of 16, {len(got['sky in a view, %'])} views", got, usual(STREET, road)) for road, got in out.items() if got]
