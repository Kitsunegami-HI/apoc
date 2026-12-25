"""What stands between a street and what is beside it: garden walls with their gates, sheds, stalls, a shop that has grown out over its pavement, the fence of
an empty lot. It is what makes a street of sixteen a street of eight.

A frontage is drawn with the wall it belongs to in the west: x 0 is at that wall, x 3 at the asphalt, z runs along the street. On a wide road it has the row
along the wall alone, and what hangs over the pavement. The engine turns it to every side (`Frontage` in apoc-city).

A house has frontages made for it: `sides_of` finds where one comes out of it (`must`: these columns stay free from the wall to the road), where its shop
windows are (`seen`: nothing higher than a crate before them) and who has the shops behind it (`trades`: what is written before them is theirs). Houses of one
kind with the same doors and the same trades share theirs. For all else there are families, found by
the beginning of their names: `side` a wall without a door, `lot` an empty lot, `bank` a street or lot one level up, `ledge` one lower or no town at all, and
`corner`, laid over the square where two of them meet."""
import random, zlib

from lib import blocks as B, signs
from lib.canvas import AIR, E, N, S, W, Canvas
from kits.outskirts import DYING, LEAF, PINE, SOIL, TURF, tree
from .kit import stone, weed

DEEP = 4
ZONES = ((0, 5), (6, 9), (10, 15))      # things of several cells keep to one of these: a corner takes the first or the last away whole
KINDS = {"shop": "shop", "shops": "shop", "yokocho": "shop", "homes": "home", "offices": "office", "outskirts": "works"}
RUST, BLUE, WOOD = "town_corrugated_rust", "town_corrugated_blue", "town_wood_siding"
SLAB = "roof_tin_red_slab"
SHEETS = (SLAB, SLAB, SLAB, "roof_tile_grey_slab", "roof_tile_grey_slab", "weathered_concrete_slab", "town_wood_slab")
MOST_FINDS = 1


def kind_of(place): return KINDS[place.group.split("_")[0]]


# ---- where one comes out of a house ------------------------------------------------------------------------------------------------------------
def side_of(cells, w, d, x0):
    """`must` and `seen` of the south side of what stands in the cells, over the 16 columns from x0. Their count runs from the east, as z does in the
    frontage when it is laid there. None if nobody comes out on that side."""
    hit = lambda x, y, z: (s := cells.get((x, y, z))) is not None and B.short(s) != "name_board" and any(b[4] > 3 for b in B.boxes(s))        # a name on the wall is in nobody's way
    open_ = lambda x, z: not hit(x, 1, z) and not hit(x, 2, z)
    edge = [i for i in range(16) if open_(x0 + i, d - 1) and (x0 + i, 0, d - 1) in cells]
    door, seen = set(), set()
    for i in edge:
        roofed = 0
        for z in range(d - 1, max(-1, d - 9), -1):
            x = x0 + i
            names = [B.short(s) for y in (1, 2) if (s := cells.get((x, y, z)))]
            if any(n.endswith("_door") or n in ("shop_door_glass", "sliding_door_wood") for n in names): door.add(i); break
            if not open_(x, z): break
            roofed = roofed + 1 if z < d - 2 and any(B.is_full(s) for y in range(3, 8) if (s := cells.get((x, y, z)))) else 0
            if roofed == 3: door.add(i); break
    for i in range(16):
        for z in range(d - 1, d - 5, -1):
            names = [B.short(s) for y in (1, 2) if (s := cells.get((x0 + i, y, z)))]
            if any(n in ("shopfront_glass", "roller_shutter", "noren", "mall_storefront_glass", "shop_door_glass") for n in names): seen.add(i)
            if any(n in ("shopfront_glass", "roller_shutter") for n in names) or not open_(x0 + i, z): break
    must = set()
    for run in runs(edge):
        got = [i for i in run if i in door]
        for part in runs(got): must |= set(part if len(part) < 4 else part[len(part) // 2 - 1:len(part) // 2 + 2])
        if not got: must |= set(run if len(run) < 3 else run[len(run) // 2 - 1:len(run) // 2 + 1])
    if not must: return None
    seen |= door - must
    return frozenset(15 - i for i in must), frozenset(15 - i for i in seen - must)


def runs(cells):
    """Cells in a row, as the pieces that hang together."""
    out = []
    for i in sorted(cells):
        if out and out[-1][-1] == i - 1: out[-1].append(i)
        else: out.append([i])
    return out


# ---- a strip of it -------------------------------------------------------------------------------------------------------------------------------
class Strip(Canvas):
    walked = False

    def __init__(self, name, must=(), seen=(), wide=False, trades=()):
        super().__init__(DEEP, 16, name)
        self.id, self.must, self.seen, self.wide, self.finds, self.meta = name, set(must), set(seen), wide, 0, {}
        self.trades = list(trades)

    def here(self, z): return {t for a, b, t, _ in self.trades if a <= z <= b}
    def trade(self, z): return next((t for a, b, t, _ in self.trades if a <= z <= b), None)

    def plate(self, z):
        """The name to hang out at a column: of the shop behind it that has none on its wall already, else of the street's shopkeepers."""
        return next((signs.blade(t) for a, b, t, shown in self.trades if a <= z <= b and not shown and signs.blade(t)), signs.STREET)

    def put(self, x, y, z, what, over=True):
        if 1 <= y <= (2 if self.wide else 3) and z in self.must and what is not None: return
        super().put(x, y, z, what, over)

    def find(self, x, y, z, what, way=E):
        """Something to search, or, where there is enough of that, a crate."""
        if self.finds < MOST_FINDS: self.finds += 1; self.put(x, y, z, B.facing(what, way))
        else: self.put(x, y, z, "crate_stack")

    def parts(self, low=None):
        """The stretches between the ways out, none over the edge of a zone: [(z0, z1)]; of `low` True those before shop windows, False the others."""
        out = []
        for a, b in ZONES:
            for run in runs(z for z in range(a, b + 1) if z not in self.must):
                shown = any(z in self.seen for z in run)
                if low is None or low == shown: out.append((run[0], run[-1]))
        return out

    def soil(self, x0, z0, x1, z1, *of):
        """Ground in patches of what is named, more of the first."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1): self.put(x, 0, z, of[min(len(of) - 1, int(self.rng.random() ** 2 * len(of)))])

    def grow(self, much=.4, xs=range(DEEP)):
        """What comes up where nobody walks: thick at the foot of things, thin in the open."""
        r = self.rng
        for x in xs:
            for z in range(16):
                if (x, 1, z) in self.cells or (x, 0, z) not in self.cells or not B.is_full(self.get(x, 0, z)): continue
                by = sum((x + dx, 1, z + dz) in self.cells and B.is_full(self.get(x + dx, 1, z + dz)) for dx, dz in B.STEP.values())
                if r.random() < much * (1.6 if by else .7): self.put(x, 1, z, weed(r))


# ---- lines along the road ------------------------------------------------------------------------------------------------------------------------
def line(s, how, x=3, zs=range(16)):
    """The edge of somebody's ground, open where one comes out."""
    r, zs = s.rng, [z for z in zs if z not in s.must]
    low = {z for z in zs if r.random() < .12}
    green = r.randrange(16), r.randint(3, 6)
    for z in zs:
        over = green[0] <= z < sum(green)
        if how == "block":
            s.fill(x, 1, z, x, 1 if z in low else 2, z, "town_block_wall")
            if over and z not in low: s.put(x, 3, z, LEAF); s.put(x - 1, 3, z, LEAF) if x and (x - 1, 3, z) not in s.cells else None
        elif how == "hedge": s.fill(x, 1, z, x, 1 if z in low else 2, z, "garden_hedge")
        elif how == "low": s.put(x, 1, z, "town_block_wall"); s.put(x, 2, z, "garden_hedge") if z not in low else None
        elif how == "tin": s.fill(x, 1, z, x, 2 if z in low else 3, z, RUST)
        elif how == "blue": s.fill(x, 1, z, x, 2 if z in low else 3, z, BLUE)
        elif how == "wood": s.fill(x, 1, z, x, 2, z, WOOD) if z not in low else s.put(x, 1, z, WOOD)
        elif how == "mesh":
            s.fill(x, 1, z, x, 2, z, "wire_mesh_fence")
            if over or r.random() < .3:
                for y in (1, 2)[:2 if over else 1]:
                    if (x - 1, y, z) not in s.cells: s.put(x - 1, y, z, "ivy[east=true,north=false,south=false,west=false,up=false]")


# ---- things that take the strip from the wall to the road ------------------------------------------------------------------------------------------
def roof(s, z0, z1, y=4, x0=0, x1=3, gone=.08):
    """Sheets, half a block lower at the road."""
    tile = s.rng.choice(SHEETS)
    for z in range(z0, z1 + 1):
        for x in range(x0, x1 + 1):
            if x < x1 or s.name(x, y - 1, z) or s.rng.random() > gone: s.put(x, y, z, f"{tile}[type={'top' if x < (x0 + x1 + 1) // 2 else 'bottom'}]")


def shed(s, z0, z1, wall=None):
    """A lean-to of tin against the house, its door to the road or gone."""
    r, wall = s.rng, wall or s.rng.choice((RUST, RUST, BLUE, WOOD))
    s.fill(0, 0, z0, 3, 0, z1, "weathered_concrete")
    for z in (z0, z1): s.fill(1, 1, z, 3, 3, z, wall)
    s.fill(3, 1, z0, 3, 3, z1, wall)
    door = r.randint(z0 + 1, z1 - 1)
    s.clear(3, 1, door, 3, 2, door)
    roof(s, z0, z1, 4, gone=.2)
    back = [z for z in range(z0 + 1, z1) if z != door] or [door]
    s.find(0, 1, r.choice(back), r.choice(("cardboard_boxes", "industrial_toolbox", "washing_machine", "cardboard_boxes")))
    for z in back:
        if (0, 1, z) not in s.cells: s.put(0, 1, z, r.choice(("oil_drum", "crate_stack", "wood_debris[facing=east]")))


def carport(s, z0, z1):
    """Two sheets on two posts, and what they kept the rain from."""
    r = s.rng
    s.fill(0, 0, z0, 3, 0, z1, "weathered_concrete")
    at, car, way = z0 + r.randint(0, z1 - z0 - 3), r.choice(("kei_car", "kei_car", "kei_van", "kei_truck")), r.choice((N, S))
    if s.finds < MOST_FINDS: s.big(1, 1, at, car, way); s.finds += 1
    else: s.put(1, 1, at, "crate_stack"); s.put(1, 1, at + 2, "oil_drum")
    for z in (z0, z1): s.fill(3, 1, z, 3, 3, z, "steel_post")
    roof(s, z0, z1, 4, gone=.3)


def machines(s, z0, z1, many=2):
    """Drink machines with their backs to a cupboard of tin, a bin beside them."""
    r = s.rng
    many = min(many, z1 - z0 + 1) if s.finds < MOST_FINDS else 0           # a pair of them is one thing to go to
    s.fill(0, 0, z0, 3, 0, z1, "weathered_concrete")
    s.fill(0, 1, z0, 1, 3, z1, r.choice((RUST, WOOD, "town_plaster_grey_worn")))
    roof(s, z0, z1, 4, 0, 2, gone=.1)
    for i, z in enumerate(range(z0, z1 + 1)):
        if i < many: s.big(2, 1, z, f"drink_machine_{r.choice(('red', 'white', 'blue'))}", E)
        elif i == many: s.put(2, 1, z, "mall_trash_bin[facing=east]")
        elif r.random() < .6: s.put(2, 1, z, r.choice(("crate_stack", "planter[facing=east]")))
    s.finds += many


def annex(s, z0, z1):
    """The shop, one room further out: a shutter that came half down, a counter behind it."""
    r, wall = s.rng, s.rng.choice((WOOD, "town_plaster_white_worn", "town_plaster_ochre_worn", "town_plaster_grey_worn"))
    s.fill(0, 0, z0, 3, 0, z1, "weathered_concrete")
    for z in (z0, z1): s.fill(0, 1, z, 3, 4, z, wall)
    s.fill(3, 4, z0, 3, 4, z1, r.choice(("town_fascia_red", "town_fascia_stripes", wall)))
    s.fill(0, 4, z0 + 1, 2, 4, z1 - 1, "town_roof_felt")
    way = r.randint(z0 + 1, z1 - 1)
    for z in range(z0 + 1, z1):
        down = 1 if z == way else r.choice((1, 2, 3))
        for row in range(down): s.put(3, 3 - row, z, f"roller_shutter[facing=east,state={'closed' if row < down - 1 else r.choice(('half', 'bent')) if down > 1 else 'closed'}]")
    back = list(range(z0 + 1, z1)); r.shuffle(back)
    s.find(0, 1, back[0], r.choice(("cardboard_boxes", "chest_freezer", "magazine_rack")))
    for z in back[1:]: s.put(0, 1, z, r.choice(("crate_stack", "izakaya_counter[facing=east]", "wood_debris[facing=east]")))


def stall(s, z0, z1):
    """Where one ate after work: a counter to the road under a low roof, in from its end."""
    r, wall = s.rng, s.rng.choice((RUST, BLUE, WOOD))
    s.trades.append((z0, z1, "izakaya", True))            # behind whatever shop
    s.fill(0, 0, z0, 3, 0, z1, "weathered_concrete")
    for x in (0, 1): s.fill(x, 1, z1, x, 2, z1, wall)
    for z in (z0, z1): s.fill(3, 1, z, 3, 2, z, "timber_post")
    s.fill(0, 3, z0, 3, 3, z1, f"{r.choice(SHEETS)}[type=bottom]")
    for i, z in enumerate(range(z0 + 1, z1)):
        s.put(2, 1, z, "izakaya_counter[facing=east]")
        if i % 2 == 0: s.put(3, 1, z, "bar_stool")
        s.put(0, 1, z, "kitchen_counter[facing=east]" if i == 0 else r.choice(("crate_stack", "oil_drum")))
    s.put(3, 2, z0 + 2, "lantern_red[facing=east,text=0]")


def bikes(s, z0, z1):
    r = s.rng
    s.fill(0, 0, z0, 3, 0, z1, "weathered_concrete")
    for z in range(z0, z1 + 1, 2): s.big(1, 1, z, "bicycle", r.choice((N, N, S))) if r.random() < .85 else None
    if z1 - z0 > 2:
        for z in (z0, z1): s.fill(3, 1, z, 3, 2, z, "steel_post") if (3, 1, z) not in s.cells else None
        s.fill(0, 3, z0, 3, 3, z1, f"{r.choice(SHEETS)}[type=bottom]")


def bins(s, z0, z1):
    """Where the street put its rubbish out on Tuesdays."""
    r, zs = s.rng, list(range(z0, z1 + 1))
    s.fill(0, 1, z0, 1, 2, z1, "town_block_wall")
    r.shuffle(zs)
    s.find(2, 1, zs[0], "trash_cage")
    for z in zs[1:]: s.put(2, 1, z, r.choice(("wood_debris[facing=east]", "standing_board[facing=east,text=1]", "oil_drum", "crate_stack", "shrub")))


def stacks(s, z0, z1):
    """What the works left out in the rain."""
    r = s.rng
    for z in range(z0, z1 + 1):
        what = r.choice(("crate_stack", "oil_drum", "oil_drum", "pier_timber_planks", "crate_stack"))
        s.put(0, 1, z, what); s.put(1, 1, z, r.choice((what, "wood_debris[facing=east]", None))) if r.random() < .7 else None
        if what in ("crate_stack", "pier_timber_planks") and r.random() < .5: s.put(0, 2, z, what)


def bough(s, z, high=None, leaf=None):
    """A tree between the wall and the road; over the wires' height it keeps to its own side."""
    r = s.rng
    s.put(1, 0, z, SOIL)
    tree(s, 1, z, high or r.choice((4, 5, 5, 6)), 2, leaf or r.choice((LEAF, LEAF, PINE, DYING)), .08)


def garden(s, z0, z1):
    """Behind a garden wall: washing, pots, a tree if there is room."""
    r = s.rng
    s.soil(0, z0, 2, z1, TURF, SOIL)
    if z1 - z0 >= 3 and r.random() < .4: bough(s, (z0 + z1) // 2)
    for z in range(z0, z1 + 1):
        if (0, 1, z) in s.cells or r.random() < .45: continue
        s.put(0, 1, z, r.choice(("ac_outdoor_unit[facing=east]", "planter[facing=east]", "laundry_rack[facing=east]", "shrub", "shrub", "oil_drum", "crate_stack")))
    for z in range(z0, z1 + 1):
        if (2, 1, z) not in s.cells and r.random() < .35: s.put(2, 1, z, "shrub")


def show(s, z0, z1):
    """Before a shop window: what was put out in the morning."""
    r = s.rng
    if z1 - z0 >= 1 and r.random() < .4: s.big(0, 1, z0, "bicycle", E); z0 += 2
    for z in range(z0, z1 + 1):
        if r.random() < .55: s.put(r.choice((0, 0, 1)), 1, z, r.choice(("crate_stack", "planter[facing=east]", board(s, z), "planter[facing=east]", "street_bench[facing=east]", "paper_box_stack[facing=east]")))


# ---- what is written before a shop: its own words, or none -----------------------------------------------------------------------------------------
# The words are no matter of `s.rng`: whatever they are, it goes on as before, so that the same things stand before two houses with different shops.
# Hence its throws below that nobody looks at: words were once drawn there.
def board(s, z):
    """A board on the pavement: the lunch where one eats, now and then "closed today" before another shop; else one the rain has washed."""
    t = s.trade(z)
    return "standing_board[facing=east,text=0]" if t in signs.EATS else "standing_board[facing=east,text=2]" if t in signs.SHOPS and random.Random(f"{s.id}/{z}").random() < .3 else "standing_board[facing=east,text=1]"


def flag(s, z):
    """A flag on a pole: noodles, a sale, "open". Where there is no shop its place stays empty."""
    t, x = s.trade(z), 0 if s.wide else 3
    s.rng.randrange(3)
    if t in signs.SHOPS: s.big(x, 1, z, f"nobori[text={2 if t == 'ramen' else 1 if t in signs.SELLS else 0}]", E)
    else: s.keep(x, 1, z)


def mast(s, z):
    """A shop's name on a post at the road, to be read as one comes along it."""
    if z in s.must or any((2, y, z) in s.cells or (3, y, z) in s.cells for y in range(1, 8)): return
    s.fill(2, 1, z, 2, 6, z, "steel_post"); s.big(3, 4, z, s.plate(z), E); s.rng.randrange(10)


def hung(s, many=2):
    """The same on a wide road, under the roof over the pavement, before shops alone. No two say the same."""
    said, at = {signs.STREET}, []
    for z in random.Random(f"{s.id}/names").sample(range(16), 16):
        sign = s.plate(z)
        if len(at) == many or sign in said or any(abs(z - a) < 5 for a in at) or (1, 6, z) not in s.cells or any((1, y, z) in s.cells for y in (3, 4, 5)): continue
        s.big(1, 3, z, sign, E); said.add(sign); at.append(z)


# ---- whole strips ------------------------------------------------------------------------------------------------------------------------------------
def fill(s, choice, line_=None, low=show, most=1):
    """Gives every stretch something: before windows `low`, else one of `choice` ((how often, how long it must be, what)), at most `most` of those that
    take the strip to the road; the rest has the line along the road and `line_`'s things behind it."""
    r, full = s.rng, 0
    parts = s.parts(False); r.shuffle(parts)
    taken = set()
    for a, b in parts:
        can = [(w, f) for w, long, f in choice if b - a + 1 >= long]
        if full < most and can and r.random() < .85:
            r.choices([f for _, f in can], [w for w, _ in can])[0](s, a, b); full += 1; taken |= set(range(a, b + 1))
    if line_: line(s, line_[0], zs=[z for z in range(16) if z not in taken and z not in s.seen])
    for a, b in parts:
        if a not in taken and line_: line_[1](s, a, b)
    for a, b in s.parts(True): low(s, a, b)


def home(s, _):
    r = s.rng
    s.soil(0, 0, 3, 15, "road_gravel_shoulder", TURF, SOIL)
    for z in s.must: s.fill(0, 0, z, 3, 0, z, "sidewalk_paver")
    fill(s, ((3, 4, carport), (3, 4, shed), (1, 3, bikes), (1.5, 2, machines), (1, 3, bins)), (r.choice(("block", "block", "block", "hedge", "low", "wood")), garden))
    s.grow(.5)


def shop(s, i):
    r, back = s.rng, not s.trades
    s.soil(0, 0, 3, 15, "sidewalk_paver", "sidewalk_paver", "weathered_concrete", "road_gravel_shoulder")
    fill(s, ((5, 5, annex), (4, 5, stall), (3, 2, machines), (2, 3, bikes), (1.5, 3, bins), (1, 5, shed)), None, most=2)
    for a, b in s.parts(False):
        if not any((x, 1, z) in s.cells for x in range(DEEP) for z in range(a, b + 1)): show(s, a, b)
    zs = [z for z in range(1, 15)]; r.shuffle(zs)
    for z in zs[:5]: mast(s, z) if not any(s.name(3, 4, k) for k in (z - 1, z, z + 1)) and not any("blade" in (s.name(3, 4, k) or "") for k in range(16)) else None
    # a roof on posts over what is left of the pavement
    for a, b in ZONES:
        if any((x, y, z) in s.cells for x in range(4) for y in (3, 4) for z in range(a, b + 1)) or r.random() < .35: continue
        posts = [z for z in (a, b) if z not in s.must and (3, 1, z) not in s.cells]
        if not posts: continue
        for z in posts: s.fill(3, 1, z, 3, 3, z, "steel_post")
        roof(s, a, b, 4, gone=.25)
        under = [z for z in range(a, b + 1) if z not in posts and z not in s.must and (3, 4, z) in s.cells and (3, 3, z) not in s.cells]
        if under: z = r.choice(under); s.put(3, 3, z, B.facing(signs.lantern(s.trade(z)), E))
    if r.random() < .6:
        free = [z for z in range(16) if z not in s.must and all((3, y, z) not in s.cells for y in (1, 2, 3))]
        if free: flag(s, r.choice(free))
    s.grow(.22)
    for z in range(16):         # of the back lanes one in three has a name in it
        if back and i and "blade" in (s.name(3, 4, z) or ""): s.clear(2, 1, z, 2, 6, z); s.clear(3, 4, z, 3, 6, z)


def office(s, _):
    r = s.rng
    s.soil(0, 0, 3, 15, "sidewalk_paver", "sidewalk_paver", "road_gravel_shoulder")
    fill(s, ((3, 3, bikes), (2, 2, machines), (1, 4, carport)), (r.choice(("low", "low", "hedge")), beds))
    s.grow(.35)


def beds(s, z0, z1):
    s.soil(1, z0, 2, z1, SOIL, TURF)
    if z1 - z0 >= 3 and s.rng.random() < .55: bough(s, (z0 + z1) // 2)
    for z in range(z0, z1 + 1):
        for x in (1, 2):
            if (x, 1, z) not in s.cells and s.rng.random() < .5: s.put(x, 1, z, "shrub")


def works(s, _):
    r = s.rng
    s.soil(0, 0, 3, 15, "road_gravel_shoulder", SOIL, TURF)
    fill(s, ((3, 4, shed), (2, 4, carport), (1, 2, machines)), (r.choice(("tin", "tin", "blue", "mesh", "block")), stacks))
    s.grow(.45)


def side(s, i):
    """Beside a wall that nobody comes out of."""
    r = s.rng
    s.soil(0, 0, 3, 15, "road_gravel_shoulder", TURF, "weathered_concrete", SOIL)
    fill(s, ((3, 4, shed), (3, 4, carport), (3, 2, machines), (2, 3, bikes), (1.5, 3, bins)), (("block", "tin", "hedge", "low", "block", "wood", "mesh", "blue")[i % 8], (garden, stacks)[i % 3 == 1]), most=2 if i % 2 else 1)
    s.grow(.5)


def lot(s, i):
    """The edge of an empty lot: what fenced it, a gap in that, and something tall."""
    r = s.rng
    s.soil(0, 0, 3, 15, TURF, SOIL, "road_gravel_shoulder")
    (billboard, stub, None, shed, None, stub, billboard, None)[i % 8] and (billboard, stub, None, shed, None, stub, billboard, None)[i % 8](s, 10, 15)
    taken = {z for z in range(10, 16) if any((3, y, z) in s.cells for y in (1, 2))}
    line(s, ("block", "tin", "block", "mesh", "hedge", "block", "blue", "wood")[i % 8], zs=[z for z in range(16) if z not in taken])
    if i % 8 in (2, 4, 7): bough(s, 13, 6)
    if i % 2: bough(s, 2, 5)
    for a, b in ((0, 4), (9, 12)):
        for z in range(a, b + 1):
            if (1, 1, z) not in s.cells and r.random() < .3 and z not in s.must: s.put(r.choice((0, 1, 2)), 1, z, r.choice(("shrub", stone(r), "shrub", "wood_debris[facing=east]")))
    s.grow(.7)


def billboard(s, z0, z1):
    """A board on a frame, above the fence: an advert nobody paid for since."""
    for z in (z0, z1): s.fill(2, 1, z, 2, 7, z, "gantry_steel_truss")
    s.fill(2, 4, z0 + 1, 2, 7, z1 - 1, "town_corrugated_rust"); s.fill(2, 3, z0 + 1, 2, 3, z1 - 1, "highway_girder")
    if s.rng.random() < .6: s.big(3, 4, z0, "wall_advert_ramune", E); s.rng.random() if z1 - z0 == 5 else None; s.rng.randrange(4)


def stub(s, z0, z1):
    """The corner of the house that stood here, two storeys of it."""
    r, wall = s.rng, s.rng.choice(("town_plaster_ochre_worn", "town_plaster_white_worn", "town_plaster_grey_worn", WOOD))
    s.fill(0, 0, z0, 3, 0, z1, "weathered_concrete")
    for z in range(z0, z1 + 1):
        high = (8, 7, 7, 5, 4, 2)[z1 - z] if z1 - z < 6 else 1
        s.fill(3, 1, z, 3, max(1, high - r.randint(0, 1)), z, wall)
    for x in range(3): s.fill(x, 1, z1, x, (4, 6, 7)[x] - r.randint(0, 1), z1, wall)
    s.window(3, 2, z1 - 2, E, 2, 1, "window_sliding", ["broken", "boarded"]); s.window(3, 5, z1 - 2, E, 2, 1, "window_sliding", "broken") if s.get(3, 6, z1 - 2) else None
    s.fill(2, 4, z1 - 2, 2, 4, z1 - 1, "town_wood_slab[type=top]")
    for z in range(z0, z1):
        if r.random() < .7: s.put(r.choice((0, 1, 2)), 1, z, stone(r, .3))


def bank(s, i):
    """The foot of the wall up to the next level: in steps, planted, with the drains of what is above."""
    r = s.rng
    s.note("float", 0, 3, 0, 0, 6, 15)
    s.soil(0, 0, 3, 15, SOIL, TURF, "road_gravel_shoulder")
    stoneish = ("town_block_wall", "weathered_concrete", "gabion_barrier", "town_block_wall")[i % 4]
    high, second = ((3, 1), (4, 2), (2, 1), (3, 2))[i % 4]
    for z in range(16):
        s.fill(0, 1, z, 0, high, z, stoneish); s.put(0, high, z, TURF if r.random() < .75 else SOIL)
        s.fill(1, 1, z, 1, high if i % 2 else second + (high > 2), z, stoneish)
        s.fill(2, 1, z, 2, second, z, stoneish); s.put(2, second, z, TURF if r.random() < .75 else SOIL) if second > 1 or r.random() < .8 else None
    for x in (0, 1, 2):
        for z in range(16):
            y = max(k for k in range(9) if (x, k, z) in s.cells) + 1
            under = s.name(x, y - 1, z)
            if r.random() < (.75 if under in (TURF, SOIL) else .25): s.put(x, y, z, r.choice(("shrub", "shrub", "garden_hedge" if x < 2 else "shrub", weed(r), weed(r))))
    for z in r.sample((2, 5, 8, 11, 14), 2):
        for y in range(high + 1, 7): s.put(0, y, z, "downpipe[facing=east]")
    for _ in range(3):
        a, b = r.randrange(16), r.randint(2, 5)
        for z in range(a, min(16, a + b)):
            for y in range(r.randint(high + 1, 5), 7):
                if (0, y, z) not in s.cells: s.put(0, y, z, "ivy[west=true,north=false,south=false,east=false,up=false]")
    if i % 2 == 0: tree(s, 1, r.choice((4, 11)), 3, 2, r.choice((LEAF, PINE)), .05, y=(high if i % 2 else second + (high > 2)) + 1)
    s.grow(.5, (3,))


def ledge(s, i):
    """The edge of the town, or of its upper streets: a rail, a hedge, a tree or two, and a gap to go through."""
    r = s.rng
    s.soil(0, 0, 3, 15, TURF, SOIL, "road_gravel_shoulder")
    s.fill(0, 0, 6, 3, 0, 9, "road_gravel_shoulder")
    how = ("rail", "hedge", "block", "rail")[i % 4]
    for z in range(16):
        if z in s.must: continue
        if how == "rail": s.put(1, 1, z, "guardrail[facing=west]")
        elif how == "hedge": s.fill(1, 1, z, 1, 2 if r.random() < .7 else 1, z, "garden_hedge")
        else: s.fill(1, 1, z, 1, 2 if r.random() < .8 else 1, z, "town_block_wall")
    if i % 2: bough(s, 2, 5)
    if i % 4 != 1: bough(s, 13, 6)
    for z in (*range(0, 5), *range(11, 16)):
        for x in (0, 2, 3):
            if (x, 1, z) not in s.cells and r.random() < .3: s.put(x, 1, z, "shrub" if r.random() < .6 else weed(r))
    s.grow(.5)


def corner(s, i):
    """Where two frontages meet at a bend, what both had there gives way: a bit of open ground from both walls to the road, a tree or machines in the angle."""
    r = s.rng
    s.w = s.d = 6
    keep = lambda x, z: x <= 3 or z <= 3
    for x in range(6):
        for z in range(6):
            if not keep(x, z): continue
            s.put(x, 0, z, r.choice((TURF, TURF, SOIL, "road_gravel_shoulder")) if x <= 3 and z <= 3 or min(x, z) < 3 else "sidewalk_paver")
            for y in range(1, 9 if x and z else 5): s.put(x, y, z, "cave_air")          # what hangs on the walls higher up stays
    if i == 0: s.put(1, 1, 1, None); bough_at(s, 1, 1)
    elif i == 1:
        s.fill(0, 1, 0, 1, 3, 1, "town_plaster_grey_worn"); s.fill(0, 4, 0, 2, 4, 1, f"{SLAB}[type=bottom]"); s.big(2, 1, 0, "drink_machine_red", E); s.big(2, 1, 1, "drink_machine_white", E)
    elif i == 2: s.put(0, 1, 0, "crate_stack"); s.put(1, 1, 0, "trash_cage[facing=south]"); s.put(0, 1, 1, "standing_board[facing=east,text=1]"); s.put(2, 1, 1, "shrub"); s.put(1, 1, 2, "shrub")
    else: bough_at(s, 2, 1); s.put(0, 1, 0, "shrub"); s.put(0, 1, 2, "town_block_wall"); s.put(0, 1, 1, "town_block_wall")
    for x in range(6):
        for z in range(6):
            if keep(x, z) and s.name(x, 1, z) == "cave_air" and r.random() < .35: s.put(x, 1, z, weed(r))


def bough_at(s, x, z):
    """A tree of its own making: `tree` leaves alone what is there, and there is air."""
    c = Canvas(6, 6, f"{s.id}/tree"); c.put(x, 0, z, SOIL); tree(c, x, z, 5, 2, LEAF if s.rng.random() < .6 else PINE, .06)
    for (cx, cy, cz), l in c.cells.items():
        if cy <= 8 and (cx <= 3 or cz <= 3): s.cells[cx, cy, cz] = l


# ---- wide roads: a row along the wall, and what hangs over the pavement ---------------------------------------------------------------------------------
def row(s, things, much):
    r = s.rng
    z = 1
    while z < 15:
        if z in s.must: z += 1; continue
        if r.random() > much: z += r.randint(1, 3); continue
        what = r.choice(things)
        if what == "bicycle":
            if z + 1 < 15 and z + 1 not in s.must: s.big(0, 1, z, "bicycle", E); z += 2
        elif what == "machine":
            if s.finds < MOST_FINDS and z not in s.seen: s.finds += 1; s.big(0, 1, z, f"drink_machine_{r.choice(('red', 'white', 'blue'))}", E)
        elif what == "trash_cage":
            if s.finds < MOST_FINDS: s.finds += 1; s.put(0, 1, z, "trash_cage[facing=east]")
        elif what == "nobori": flag(s, z)
        else: s.put(0, 1, z, B.facing(board(s, z) if what == "standing_board" else what, E))
        z += r.choice((1, 1, 2, 3))


def wide_shop(s, i):
    row(s, ("machine", "standing_board", "planter", "bicycle", "crate_stack", "nobori", "street_bench", "planter"), .75)
    if getattr(s, "over", True) and (roof := (arcade, awnings, None)[i % 3]): roof(s); hung(s)


def wide_office(s, i): row(s, ("planter", "bicycle", "standing_board", "street_bench", "machine", "planter"), .5)
def wide_home(s, i): row(s, ("bicycle", "planter", "trash_cage", "shrub", "shrub", "machine"), .55)
def wide_works(s, i): row(s, ("oil_drum", "crate_stack", "shrub", "trash_cage", "crate_stack"), .55)


def wide_side(s, i):
    row(s, ("machine", "shrub", "bicycle", "crate_stack", "trash_cage", "shrub", "oil_drum", "standing_board"), .7)
    if i % 2:
        s.note("float", 0, 4, 4, 1, 4, 8)
        for z in range(4, 9): s.put(0, 4, z, f"{SLAB}[type=bottom]"); s.put(1, 4, z, f"{SLAB}[type=bottom]") if z != 6 else None


def wide_lot(s, i):
    how = ("tin", "block", "mesh", "blue")[i % 4]
    line(s, how if how != "mesh" else "low", x=0)
    if i % 2: s.fill(0, 4, 2, 0, 6, 5, RUST) if how == "tin" else None


def wide_bank(s, i):
    r = s.rng
    s.note("float", 0, 3, 0, 0, 6, 15)
    for z in range(16):
        s.put(0, 1, z, "town_block_wall"); s.put(0, 2, z, "garden_hedge" if r.random() < .5 else "shrub") if r.random() < .8 else None
    for z in r.sample(range(1, 15), 2):
        for y in range(3, 7): s.put(0, y, z, "downpipe[facing=east]")
    for _ in range(4):
        a, b = r.randrange(16), r.randint(2, 5)
        for z in range(a, min(16, a + b)):
            for y in range(r.randint(3, 5), 7):
                if (0, y, z) not in s.cells: s.put(0, y, z, "ivy[west=true,north=false,south=false,east=false,up=false]")


def wide_ledge(s, i):
    for z in range(16):
        if z not in s.must: s.put(0, 1, z, "guardrail[facing=west]" if i % 2 else "garden_hedge")


def arcade(s):
    """The roof of a shopping street, six up; lanterns under it."""
    r = s.rng
    s.note("float", 0, 3, 0, 2, 6, 15)
    gone = r.randint(2, 9)
    for z in range(0, 13):
        for x in range(3):
            if z in (gone, gone + 1) or (z in (gone - 1, gone + 2) and x == 2): continue
            s.put(x, 6, z, f"{SLAB}[type={'top' if x < 2 else 'bottom'}]")
    for z in (2, 8):
        if s.name(1, 6, z): s.put(1, 5, z, "lantern_red[facing=east,text=1]")


def awnings(s):
    r = s.rng
    s.note("float", 0, 3, 0, 1, 6, 15)
    tile = r.choice((SLAB, "roof_tile_grey_slab"))
    gone = {r.randrange(1, 12)}
    for z in range(1, 13):
        if z in gone: continue
        for x in range(2): s.put(x, 6, z, f"{tile}[type={'top' if x < 1 else 'bottom'}]")


# ---- all of them ----------------------------------------------------------------------------------------------------------------------------------------
LANE = {"home": home, "shop": shop, "office": office, "works": works}
WIDE = {"home": wide_home, "shop": wide_shop, "office": wide_office, "works": wide_works}
FAMILIES = {"lane": {"side": (side, 16), "lot": (lot, 8), "bank": (bank, 8), "ledge": (ledge, 8), "corner": (corner, 4)},
            "main": {"side": (wide_side, 8), "lot": (wide_lot, 4), "bank": (wide_bank, 4), "ledge": (wide_ledge, 2)}}
GAPS = ((7, 8), (3, 4), (11, 12), (5, 6))
VERSIONS = {"lane": 3, "main": 2}


def families():
    """Those for no one house: [(width, what, Strip)]"""
    out = []
    for width, of in FAMILIES.items():
        for what, (f, many) in of.items():
            for i in range(many):
                gap = GAPS[i % 4] if what == "lot" else range(6, 10) if what == "ledge" else ()
                if what == "lot" and i % 8 in (0, 1, 3, 5, 6): gap = GAPS[i % 2 * 1] if width == "lane" else gap
                s = Strip(f"front/{what}_{width}_{i + 1}", gap, wide=width == "main")
                f(s, i); s.done(); s.must = set(); out.append((width, what, s))
    return out


def trades_on(place, q, lot):
    """Who has the shops behind a frontage, by its columns: ((first z, last z, trade, whether its blade hangs on the wall there), …). On the back and the flanks nobody, but
    round a corner the shop that stands at it."""
    who = [t for t in signs.of(place) if t.y0 == 1 and t.z1 >= place.d - 2] if kind_of(place) == "shop" else []
    if who and q == {E: 1, W: 3}.get(place.corner): return ((0, 15, (max if q == 1 else min)(who, key=lambda t: t.x0).trade, False),)
    if q: return ()
    blades = {(signs.named(l.state), x) for (x, *_), l in place.cells.items() if B.short(l.state).startswith("blade")}
    shown = lambda t: any(n == t.trade and t.x0 <= x <= t.x1 for n, x in blades)
    return tuple(sorted((max(0, 15 - t.x1 + 16 * lot), min(15, 15 - t.x0 + 16 * lot), t.trade, shown(t)) for t in who if t.x0 < 16 * lot + 16 and t.x1 >= 16 * lot))


def sides(place):
    """`side_of` for each of the four sides of a place and each lot along it, with `trades_on`: [[(must, seen, trades) or None]], by the quarter turns that bring the side south."""
    from lib.export import turned
    out = []
    for q in range(4):
        cells, (w, d) = turned(place, q)
        flat = {c: l.one(c) for c, l in cells.items()}
        out.append([got and (*got, trades_on(place, q, i)) for i in range(w // 16) for got in [side_of(flat, w, d, 16 * i)]])
    return out


def of_house(kind, must, seen, trades, width, over=True, many=1):
    """Those for a house of one kind with these ways out and these trades: [Strip]; one more where `many` houses ask for them."""
    of = f"_{zlib.crc32(repr(trades).encode()) & 0xffff:04x}" if trades else ""
    code = "".join("dw"[z in seen] if z in must or z in seen else "-" for z in range(16))
    out = []
    for i in range(VERSIONS[width] - (many < 3)):
        name = f"front/of/{kind}_{width}{'' if over or width == 'lane' else '_bare'}_{sum(1 << z for z in must):04x}{sum(1 << z for z in seen):04x}{of}_{i + 1}"
        s = Strip(name, must, seen, wide=width == "main", trades=trades); s.over = over
        s.rng = random.Random(f"{kind}/{width}/{code}/{i}")
        (LANE if width == "lane" else WIDE)[kind](s, i); s.done()
        out.append(s)
    return out


def check(s, r):
    """What the checker looks for in them: things whole, nothing in the air, and one gets from every door to the road."""
    from lib import check as C
    stands = s
    if s.wide:          # the pavement under it is the street's
        stands = Canvas(DEEP, 16); stands.cells, stands.notes = {(x, 0, z): (s.cells.get((x, 0, z)) or C.look("sidewalk_paver")) for x in range(DEEP) for z in range(16)} | s.cells, s.notes
    C.things(stands, r); C.holds(stands, r)
    for z in s.must:
        for x in range(DEEP):
            for y in (1, 2):
                got = s.get(x, y, z)
                if got and B.boxes(got): r.error(f"{s.id}: {B.short(got)} in the way out at {x},{y},{z}")
    if any(y > 8 for _, y, _ in s.cells): r.error(f"{s.id} is higher than eight")
    C.words(s, r, lambda x, z: s.here(z))
    got = [B.short(l.state) for l in s.cells.values() if B.searchable(l.state)]
    if len(got) > MOST_FINDS and not (len(got) == 2 and all(n.startswith("drink_machine") for n in got)): r.error(f"{s.id} has {len(got)} things to search: {', '.join(got)}")
