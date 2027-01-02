"""The stops of the last tram in the world (docs/instance-content.md, apoc-instance line/TramStops): a stretch of whole track, a platform beside it, and what each
of them is remembered by. In all of them the tram goes east, its platform is on its right, to the south; x 48 is the middle, where it comes to stand. Each comes
twice: as it is drawn, and mirrored, the tram going west with its platform on its left, and other things strewn about.

y 0 is the cell the track lies in and the platform is cast in, so that one stands on y 1; y -1 is the ground.

Where they stand apoc-land finds, as it does for its own places of the wild (its record ``Place``): ``PLACES`` here says what ground each wants, and all of its data
is written beside the templates. Without that mod there are none but by command.

Run from the repository root:  uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_stops.py [--check]
"""
from __future__ import annotations

from concurrent.futures import ProcessPoolExecutor
import gzip
import json
import math
from pathlib import Path
import re
import sys

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent / "city")]

from nbt_writer import is_searchable_container, loot_marks, nbt_int, nbt_string  # noqa: E402
from wild import wild_kit as kit  # noqa: E402
from wild.wild_kit import Tree, Wild, dice, roll, split, waves  # noqa: E402

DATA = HERE.parents[1] / "apoc-instance/src/main/resources/data"
OUT = DATA / "apoc_instance/structure/stop"
F = "apoc_facility:"
# Six spans of wire from the gantry at x 2 to that at x 98.
LONG, MID, SPAN = 100, 48, 16
# What of the game's own they show besides what the wild does: the cherry, and a bed of mud.
kit.VANILLA |= {"minecraft:cherry_leaves", "minecraft:short_grass", "minecraft:coarse_dirt", "minecraft:mud", "minecraft:dirt_path", "apoc_instance:tram_stop"}
CONCRETE, WATER, AIR = F + "weathered_concrete", "minecraft:water", "minecraft:air"


class Stop(Wild):
    """{@code track}: the middle of the track; the platform's edge lies two blocks south of it."""

    def __init__(self, n: int, deep: int, track: int, zero: int, top: int = 22, low: int = -4, wide: int = LONG, off: int = 0):
        """``n``: the drawing, 1 the mirrored one. ``zero``: the y that lies at the height apoc-land finds for it, that of the ground or of the water. ``off``: how far
        it goes on before x 0."""
        self.off = off
        super().__init__(wide, deep, top, low, 7 + 24 * n)
        self.track, self.zero, self.n = track, zero, n
        self.houses: list[int] = []                                     # where rows of the towns' houses begin, 16 deep
        if n: self.about = (wide - 1) / 2

    def x(self, x: int) -> int:
        return super().x(x + self.off)

    @property
    def xs(self) -> range:
        return range(-self.off, self.w - self.off)

    def rails(self, z: int, kind: str = "rail_track", x0: int = 0, x1: int = LONG - 1) -> None:
        for x in range(x0, x1 + 1):
            self.thing(kind, x, 0, z - 1, "east", over=True)

    def clock(self, up: int = 1) -> None:
        """What knows the hour; it lies {@code up} blocks under the track."""
        self.set(MID, -up, self.track, "apoc_instance:tram_stop", {"facing": "east", "platform": "right" if self.about is None else "left"},
                 {"id": nbt_string("apoc_instance:tram_stop"), "before": nbt_int(MID - 2), "after": nbt_int(LONG - MID - 2), "up": nbt_int(up)})

    def platform(self, x0: int, x1: int, deep: int, foot: bool = False) -> None:
        z = self.track + 2
        for x in range(x0, x1 + 1):
            self.set(x, 0, z, F + "platform_edge", {"facing": "north"})
            for k in range(1, deep):
                self.set(x, 0, z + k, CONCRETE)
                if foot:
                    self.fill(x, -2, z + k, x, -1, z + k, CONCRETE)

    def wires(self, *tracks: int) -> None:
        for z in tracks:
            for x in range(GANTRIES[0], GANTRIES[-1] + 1):
                self.set(x, 4, z, F + "contact_wire", {"facing": "west", "at": (x - GANTRIES[0]) % SPAN})

    def gantry(self, x: int, z0: int, z1: int, *tracks: int, foot0: int = 0, foot1: int = 0) -> None:
        for z, foot in ((z0, foot0), (z1, foot1)):
            for y in range(foot, 8):
                self.set(x, y, z, F + "catenary_post", {"facing": "north"})
        for z in range(z0 + 1, z1):
            self.set(x, 6, z, F + "catenary_beam", {"facing": "east"})
        for z in tracks:
            self.set(x, 5, z, F + "catenary_hanger", {"facing": "west"})

    def lamp(self, x: int, z: int, y: int = 1, high: int = 3, facing: str = "north") -> None:
        for i in range(high):
            self.set(x, y + i, z, F + "platform_lamp_post", {"facing": facing})
        self.set(x, y + high, z, F + "platform_lamp", {"facing": facing, "lit": "false"})

    def petals(self, middle: tuple[float, float], far: float, most: float) -> None:
        """Fewer, the further from the tree."""
        for x in self.xs:
            for z in range(self.d):
                d = math.hypot(x - middle[0], z - middle[1])
                if self.roll(x, z, 31) >= max(0.0, most * (1 - d / far)):
                    continue
                for y in range(4, -2, -1):
                    name, props, _ = self.get(x, y, z)
                    if name in (AIR, "minecraft:structure_void"):
                        continue
                    whole = name in (CONCRETE, F + "platform_edge", "minecraft:grass_block", F + "town_turf")
                    if (whole or name == WATER) and self.get(x, y + 1, z)[0] in (AIR, "minecraft:structure_void"):
                        self.set(x, y + 1, z, F + "fallen_petals", {"facing": ("north", "east", "south", "west")[int(4 * self.roll(x, z, 32))], "floats": "true" if name == WATER else "false"})
                    break

    def seen(self) -> dict:
        """Its rim as apoc-land wants it: how high one walks over what lies at its height. Where there is water at the edge nothing: there the land is left as it is."""
        def side(row, columns):
            wet = [any(self.cells[(x, y, z)][0] == WATER for y in range(self.sy)) for x, z in columns]
            return [None if h is None or w else h - self.zero for h, w in zip(row, wet)]
        r, w, d = self.rim(), range(self.w), range(self.d)
        return {"north": side(r["north"], [(x, 0) for x in w]), "east": side(r["east"], [(self.w - 1, z) for z in d]),
                "south": side(r["south"], [(x, self.d - 1) for x in w]), "west": side(r["west"], [(0, z) for z in d])}

    def searched(self, base: int) -> None:
        """All there is to search in it, for so much; of a thing of several blocks each, and raid reads the first."""
        for at, (name, props, nbt) in self.cells.items():
            if nbt is None and is_searchable_container(name, props): self.cells[at] = (name, props, loot_marks(base=base))


GANTRIES = range(2, LONG, SPAN)


def tall(w: Stop, x: int, y: int, z: int, name: str) -> None:
    if name == "silver_grass": w.thing(name, x, y, z, ("north", "east", "south", "west")[int(4 * w.roll(x, z, 9))])
    else: w.set(x, y, z, F + name, {"half": "lower"}), w.set(x, y + 1, z, F + name, {"half": "upper"})


def cherry(w: Stop, x: int, y: int, z: int, luck: int) -> None:
    """An old cherry that leans out over the platform: a thick short trunk, limbs that go far, its flowers in layers."""
    t = Tree(w, (x, y, z), F + "town_trunk", F + "town_branch", "minecraft:cherry_leaves", None, 0, 0, luck, start=False)
    for dx, dz, high in ((0, 0, 6), (1, 0, 4), (0, 1, 3), (1, 1, 2), (-1, 0, 1), (0, -1, 2)):
        for k in range(high):
            t.put((x + dx, y + k, z + dz), t.trunk_)
    for k, (dx, dz) in enumerate(((0, -1), (-1, -1), (-1, -2))):
        t.put((x + dx, y + 5 + k, z + dz), t.trunk_)
    limbs = (((x, y + 4, z), (-6, 6, -4), 3), ((x, y + 5, z), (5, 6, -3), 3), ((x, y + 3, z), (-4, 5, 3), 3), ((x + 1, y + 3, z), (6, 5, 3), 3), ((x - 1, y + 7, z - 2), (-2, 8, -7), 3), ((x - 1, y + 7, z - 2), (3, 9, -5), 2), ((x, y + 5, z), (1, 7, 5), 3))
    for start, (dx, dy, dz), r in limbs:
        t.hold(start, (x + dx, y + dy, z + dz))
    for _, (dx, dy, dz), r in limbs:
        t.lump((x + dx, y + dy + 1, z + dz), r, .52, dice(luck, dx, dy, dz))
    for dx, dy, dz, r in ((-1, 9, -2, 4), (-3, 8, -5, 3), (2, 8, 1, 3), (-7, 6, 0, 3), (7, 7, -1, 3), (-5, 7, -8, 2), (4, 7, -7, 3), (-9, 5, -4, 2), (9, 5, 3, 2)):
        t.lump((x + dx, y + dy, z + dz), r, .5, dice(luck, dx, 9, dz))
    t.stand()


def mirror(n: int, pond: bool = False) -> Stop:
    """Mikagami, the water's mirror: two tracks through water that covers one's ankles, as far as one sees; a mound with a cherry tree on it behind the platform.
    It lies off a shore, on a bank of its own that falls away at the edges; ``pond``: where there is none, in a water inland that reeds and grass stand round."""
    w = Stop(n, 66, 28, -1, low=-4, wide=112, off=6) if pond else Stop(n, 64, 26, -1, low=-7)
    t, far = w.track, w.track - 4
    mx, mz = w.w / 2 - .5 - w.off, w.d / 2 - .5
    def within(x: int, z: int) -> float:
        """How far inside its outline: 0 on it, 1 in the middle."""
        edge = min(x + w.off, w.w - 1 - w.off - x, z, w.d - 1 - z)
        round_ = 2.6 if pond else 4
        v = 1 - (abs(x - mx) / (w.w / 2 - 1)) ** round_ - (abs(z - mz) / (w.d / 2 - 1)) ** round_ + (waves(13 + n, x, z, 11) - .5) * (.9 if pond else .42)
        # Under the tracks it goes on to the very ends.
        return min(v, -1 if edge < 2 else v) if pond else max(v, .35) if min(abs(z - t), abs(z - far)) <= 2 else v
    wet = set()
    for x in w.xs:
        for z in range(w.d):
            v = within(x, z)
            if pond and v <= 0:                                         # the shore, as high as the water
                w.fill(x, w.low, z, x, -2, z, kit.UNDER), w.set(x, -1, z, kit.TOP)
            elif v > 0:
                bed = ("minecraft:gravel", "minecraft:gravel", "minecraft:gravel", "minecraft:gravel", "minecraft:coarse_dirt", "minecraft:mud")[int(6 * roll(dice(5, x, 0, z)))]
                top = -2 if pond or v > .34 else -3 if v > .22 else -4 if v > .12 else -5
                w.fill(x, w.low, z, x, top - 1, z, kit.UNDER), w.set(x, top, z, bed), w.fill(x, top + 1, z, x, -1, z, WATER)
                wet.add((x, z))
            else: continue                                              # the sea that is there
            for y in range(0, 12): w.set(x, y, z, AIR)
    ends = (-1, LONG) if pond else (0, LONG - 1)
    railed = {(x, z + k) for z in (t, far) for x in range(ends[0], ends[1] + 1) for k in (-1, 0, 1)}
    for z in (t, far):
        for x in range(ends[0], ends[1] + 1):
            dry = [k for k in (-1, 0, 1) if (x, z + k) not in wet]
            if not pond or not dry: w.thing("rail_track_water", x, 0, z - 1, "east", over=True)
            else:
                for k in dry: w.set(x, -1, z + k, "minecraft:gravel")
                w.thing("rail_track_water" if len(dry) < 2 else "rail_track", x, 0, z - 1, "east", over=True)
    w.platform(37, 60, 5, foot=True)
    # The mound: it rises out of the water behind the platform.
    cx, cz = 42, t + 13
    for x in range(LONG):
        for z in range(t + 7, w.d):
            h = 3.6 - math.hypot((x - cx) / 3.9, (z - cz) / 2.5) * 1.05 + (waves(3, x, z, 5) - .5) * .9
            if z == t + 7: h = min(h, .4)
            top = round(h) - 1
            if top < -1 or (x, z) not in wet or within(x, z) < .36 and top < 0: continue
            w.fill(x, w.low, z, x, top - 1, z, "minecraft:dirt")
            w.set(x, top, z, "minecraft:grass_block" if top >= 0 else "minecraft:gravel")
    cherry(w, cx, w.floor(cx, cz) + 1, cz, 11 + 2 * n)
    w.clock(2)
    w.thing("tram_shelter", 46, 1, t + 4, "north", lit="false")
    w.thing("tram_stop_board", 40, 1, t + 5, "north", variant="0")
    for x in (38, 44, 54, 59): w.lamp(x, t + 6)
    for x in range(37, 61):
        if w.free(x, 1, t + 6): w.set(x, 1, t + 6, F + "guard_pipe", {"facing": "north"})
    for x in (56, 57): w.set(x, 1, t + 5, F + "street_bench", {"facing": "north"})
    for x in GANTRIES: w.gantry(x, far - 3, t + 7, far, t, foot0=-2 if (x, far - 3) in wet else 0, foot1=0 if 30 < x < 60 or (x, t + 7) not in wet else -2)
    w.wires(t, far)
    for x in w.xs:
        for z in range(w.d):
            if any(w.get(x, y, z)[0] == "minecraft:grass_block" for y in (0, 1, 2)):
                r = w.roll(x, z, 1)
                if r < .12: w.strew("weeds", x, z, 4)
                elif .135 <= r < .24: w.strew("fern", x, z, 4)
                elif .24 <= r < .5: w.strew("minecraft:short_grass", x, z, 4)
            elif pond and w.get(x, -1, z)[0] == kit.TOP:                # round it the grass is high: it hides where the tracks end
                near, r = min(1.0, max(0.0, 1 + within(x, z) * 1.4)), w.roll(x, z, 1)
                if r < .34 * near and w.free(x, 0, z) and w.free(x, 1, z) and (x, z) not in railed: tall(w, x, 0, z, "silver_grass" if r < .12 * near else "tall_dry_grass")
                elif r < .6: w.strew("dry_grass" if r < .45 else "minecraft:short_grass", x, z, 0)
    for x, z in sorted(wet):                                            # reeds, in clumps, where the water has been left alone
        if w.get(x, -2, z)[0] in (WATER, "minecraft:structure_void") or w.get(x, -1, z)[0] != WATER or w.get(x, 0, z)[0] != AIR: continue
        shore = pond and within(x, z) < .3
        if abs(z - t) > 2 and abs(z - far) > 2 and waves(9 + n, x, z, 7) > (.5 if shore else .74) and w.roll(x, z, 3) < (.5 if shore else .3):
            w.set(x, -2, z, "minecraft:dirt"), w.set(x, -1, z, F + "dead_reeds", {"half": "lower", "waterlogged": "true"}), w.set(x, 0, z, F + "dead_reeds", {"half": "upper", "waterlogged": "false"})
    w.petals((cx + 3, cz - 6), 30, .8)
    return w


def pond(n: int) -> Stop:
    return mirror(n, True)


def fishing(n: int) -> Stop:
    """Isaribi, the fires on the water: a platform that looks over its one track at the sea. Nobody gets off here but to look."""
    w = Stop(n, 56, 26, -2, low=-7)
    t = w.track
    for x in range(LONG):
        for z in range(w.d):
            for y in range(-1, 12): w.set(x, y, z, AIR)
            if z <= t - 4:                                              # the sea, two blocks lower than the track; it gets deeper
                down = -3 if z > t - 9 else max(-6, -4 - (t - 9 - z) // 4)
                w.fill(x, w.low, z, x, down - 1, z, "minecraft:stone"), w.set(x, down, z, "minecraft:gravel"), w.fill(x, down + 1, z, x, -2, z, WATER)
            else:
                w.fill(x, w.low, z, x, -2, z, kit.UNDER), w.set(x, -1, z, "minecraft:gravel" if z <= t + 1 else kit.TOP)
        w.fill(x, w.low, t - 3, x, -1, t - 3, F + "quay_concrete"), w.fill(x, w.low, t - 4, x, -2, t - 4, F + "quay_concrete")      # the wall the track lies behind
        w.set(x, 0, t - 3, F + "weathered_concrete_slab", {"type": "bottom"})
    for x in range(2, LONG - 3, 3):                                     # what breaks the waves
        for row in (0, 1):
            if w.roll(x, row, 5) < (.92 if row == 0 else .55): w.thing("tetrapod", x + row, -2, t - 7 - 2 * row, ("north", "east", "south", "west")[int(4 * w.roll(x, row, 6))], over=True)
    w.rails(t)
    w.platform(36, 60, 5)
    w.clock()
    w.thing("tram_shelter", 45, 1, t + 4, "north", lit="false")
    w.thing("tram_stop_board", 39, 1, t + 5, "north", variant="1")
    w.thing("corner_mirror", 36, 1, t + 3, "west")
    for x in (37, 43, 58): w.lamp(x, t + 6)
    w.thing("drink_machine_blue", 52, 1, t + 6, "north")
    for x in (54, 55): w.set(x, 1, t + 5, F + "street_bench", {"facing": "north"})
    for x in range(36, 61):
        if w.free(x, 1, t + 6) and not 50 <= x <= 53: w.set(x, 1, t + 6, F + "guard_pipe", {"facing": "north"})
    for z in range(t + 2, t + 6): w.set(61, 0, z, F + "weathered_concrete_stairs", {"facing": "west", "half": "bottom", "shape": "straight"})
    # A path, a road behind it, and what stands along that.
    for x in range(LONG):
        whole = min(1.0, (min(x, LONG - 1 - x) + 1) / 12)               # at both ends the grass has it back
        for z in range(t + 14, t + 20):
            if w.roll(x, z, 4) < whole: w.set(x, -1, z, F + "asphalt_road")
        w.set(x, 0, t + 13, F + "guardrail", {"facing": "south"}) if not 59 <= x <= 63 and 5 < x < LONG - 6 else None
    for z in range(t + 7, t + 14): w.fill(60, -1, z, 62, -1, z, "minecraft:dirt_path")
    w.fill(60, -1, t + 2, 62, -1, t + 7, "minecraft:dirt_path")
    w.thing("kei_truck", 70, 0, t + 15, "east", paint=str(1 + n))
    w.thing("village_speaker", 64, 0, t + 9, "north")
    for x, z in ((26, t + 5), (27, t + 7), (67, t + 6)): w.set(x, 0, z, F + "fishing_net_pile", {"facing": "north"})
    for x in range(8, LONG, 24):
        w.set(x, 0, t + 12, F + "utility_pole_base", {"facing": "north", "band": "false"})
        for y in range(1, 7): w.set(x, y, t + 12, F + "utility_pole", {"facing": "north", "sheet": "0"})
    for x in GANTRIES: w.gantry(x, t - 2, t + (7 if 34 < x < 62 else 4), t)
    w.wires(t)
    for x in range(LONG):
        for z in range(t + 2, w.d):
            n = w.roll(x, z, 1)
            if w.get(x, -1, z)[0] == kit.TOP and w.get(x, 0, z)[0] == AIR:
                thick = waves(6, x, z, 8)
                if n < .3 * thick + .08: w.strew("dry_grass", x, z, 0)
                elif n < .5 * thick + .2: w.strew("minecraft:short_grass", x, z, 0)
                elif n < .5 * thick + .24: w.strew("weeds", x, z, 0)
    w.thing("nav_buoy", 66, -2, 5, "north", over=True, state="on")
    w.searched(15)
    return w


def backstreet(n: int) -> Stop:
    """Uramachi, the street at the back: the track goes between two rows of houses, near enough to hang washing out over it. All of them have been left."""
    import city as towns                                                # tools/city: the houses are those of the towns
    w = Stop(n, 50, 22, -1)                                              # a strip of plain ground all round, for the land to come to
    t = w.track
    for x in range(LONG):
        for z in range(w.d):
            w.fill(x, -4, z, x, -2, z, kit.UNDER), w.set(x, -1, z, "minecraft:gravel" if abs(z - t) <= 1 else F + "sidewalk_paver" if 18 <= z < t + 7 else kit.TOP)
            for y in range(0, 12): w.set(x, y, z, AIR)
    def house(name: str, x0: int, z0: int, quarter: int) -> None:
        p = towns.find(name)[0]
        assert p.lots == (1, 1), name
        from lib.canvas import Canvas
        c = Canvas(16, 16); c.paste(p, 0, 0, 0, quarter)
        for (x, y, z), cell in sorted(c.cells.items()):
            if y > w.top: continue
            state, props = split(cell.state if ":" in cell.state else F + cell.state)
            if state.startswith("apoc_raid:"):                          # another mod's: into the processors (wild_kit)
                w.set(x0 + x, y - 1, z0 + z, AIR), w._swap(x0 + x, y - 1, z0 + z, state, props, json.loads(cell.tag) if cell.tag else {})
            else: w.set(x0 + x, y - 1, z0 + z, state, props)
    w.houses = [2, 32]
    with w.flipped(None):                                               # the houses are never mirrored: there are enough of them
        for k, name in enumerate(NORTH[n]): house(name, 2 + 16 * k, 2, 0)
        for k, name in enumerate(SOUTH[n]): house(name, 2 + 16 * k, 32, 2)
    w.rails(t)
    w.platform(36, 60, 5)
    w.clock()
    w.thing("tram_shelter", 45, 1, t + 4, "north", lit="false")
    w.thing("tram_stop_board", 39, 1, t + 5, "north", variant="2")
    for x in range(36, 61): w.set(x, 0, t + 3, F + "tactile_dots", {"facing": "north"})
    w.thing("drink_machine_red", 51, 1, t + 6, "north"), w.thing("drink_machine_white", 52, 1, t + 6, "north")
    w.set(54, 1, t + 6, F + "post_box", {"facing": "north"})
    for x in (37, 43, 58): w.lamp(x, t + 6)
    for x in range(36, 61):
        if w.free(x, 1, t + 6) and not 50 <= x <= 55: w.set(x, 1, t + 6, F + "guard_pipe", {"facing": "north"})
    for x0, x1, way in ((35, 35, "east"), (61, 61, "west")):
        for z in range(t + 2, t + 6): w.set(x0, 0, z, F + "weathered_concrete_stairs", {"facing": way, "half": "bottom", "shape": "straight"})
    for x in range(LONG):                                               # a fence of pipe on the far side, grass along its foot
        if x % 32 not in (14, 15, 16): w.set(x, 0, t - 3, F + "guard_pipe", {"facing": "north"})
        for z in (t - 4, t - 2, t + 7, t + 8, t + 2, t + 3):
            if w.get(x, 0, z)[0] == AIR and w.roll(x, z, 2) < .22: w.strew("weeds", x, z, 0)
    for x in GANTRIES: w.gantry(x, t - 2, t + (7 if 33 < x < 62 else 3), t)
    w.wires(t)
    w.searched(10)
    return w


NORTH = (("homes_house_gabled_1", "homes_terrace_nagaya_2", "homes_house_verandah_1", "homes_house_pair_1", "homes_terrace_blocks_1", "homes_house_nineties_2"),
         ("homes_house_bungalow_1", "homes_house_gabled_2", "homes_terrace_nagaya_1", "homes_house_verandah_2", "homes_house_lodger_2", "homes_house_pair_1"))
SOUTH = (("homes_house_lodger_1", "homes_house_bungalow_2", "homes_terrace_nagaya_1", "homes_house_gabled_2", "homes_house_pair_2", "homes_house_verandah_3"),
         ("homes_terrace_blocks_1", "homes_house_verandah_1", "homes_house_nineties_2", "homes_terrace_nagaya_2", "homes_house_gabled_1", "homes_house_bungalow_2"))
STOPS = {"mirror": mirror, "pond": pond, "fishing": fishing, "backstreet": backstreet}
DRAWINGS = 2
GRASS, MIST, HILLS, DEAD, FLATS = (f"#apoc_land:{land}" for land in ("wild_grass", "mist_wood", "cedar_hills", "dead_wood", "cracked_flats"))
SHORE = "#apoc_instance:stop_shore"
# What ground each wants, and where: apoc-land's record Place, but for what the templates know. The shore only has to be theirs, in the middle and at the corners: it draws nothing itself.
PLACES = {
    "mirror": {"weights": {GRASS: 2, MIST: 2, HILLS: 2, DEAD: 2, FLATS: 3, SHORE: 1}, "seat": "water", "site": {"type": "level", "slope": 7, "water": {"least": .7, "most": 1, "deep": 16}}, "view": ((48, 1.6, 31), (48, 0, 0), 70)},
    "pond": {"weights": {GRASS: 2, MIST: 1, DEAD: 2, FLATS: 5, SHORE: 1}, "seat": "low", "site": {"type": "level", "slope": 12, "water": {"most": .3, "deep": 2}}, "view": ((48, 1.6, 33), (48, 0, 0), 70)},
    "fishing": {"weights": {GRASS: 3, MIST: 3, HILLS: 3, DEAD: 3, FLATS: 2, SHORE: 1}, "seat": "water", "site": {"type": "level", "slope": 9, "water": {"least": .2, "most": .5, "deep": 24}, "open": {"side": "north", "from": 1, "to": 40, "wet": True}},
                "view": ((48, 1.6, 31), (48, 0, 0), 70)},
    "backstreet": {"weights": {GRASS: 3, MIST: 3, HILLS: 3, DEAD: 3, SHORE: 1}, "site": {"type": "level", "slope": 15, "town": 200}},
}
# How much there is to find, of what sort (raid's loot_value).
WORTH = {"mirror": .7, "pond": .7, "fishing": .7, "backstreet": .7}
LAND = {"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_land"}]}


def place(name: str, drawn: list[Stop]) -> dict:
    its, one = PLACES[name], drawn[0]
    out = {"neoforge:conditions": [{"type": "apoc_land:land"}], "size": "long", "weights": its["weights"], "site": its["site"],
           "parts": [{"templates": [{"id": f"apoc_instance:stop/{name}/{n}", **({"processors": f"apoc_instance:stop/{name}/{n}"} if w.swaps else {}), "rim": w.seen()} for n, w in enumerate(drawn)], "seat": its.get("seat", "one"), "ground": one.zero - one.low + 1}]}
    if "view" in its:
        eye, to, wide = its["view"]
        # Of both drawings: the middle of the one is not that of the other.
        out["views"] = [{"from": [x, eye[1] - one.zero, eye[2]], "to": [x, to[1] - one.zero, to[2]], "wide": wide} for x in (eye[0] + one.off, one.w - 1 - eye[0] - one.off)]
    return out


def files(drawn: dict[str, list[Stop]]) -> dict[Path, dict]:
    ours, ids = DATA / "apoc_instance", [f"apoc_instance:stop_{name}" for name in drawn]
    tag = {"values": [{"id": id, "required": False} for id in ids]}
    return {**{ours / f"apoc_land/place/stop_{name}.json": place(name, ws) for name, ws in drawn.items()},
            **{ours / f"worldgen/structure/stop_{name}.json": LAND | {"type": "apoc_land:place", "place": f"apoc_instance:stop_{name}", "biomes": "#minecraft:is_overworld", "step": "surface_structures",
                                                                      "spawn_overrides": {}, "terrain_adaptation": "none"} for name in drawn},
            **{ours / f"worldgen/processor_list/stop/{name}/{n}.json": {"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_facility"}]} | w.processors() for name, ws in drawn.items() for n, w in enumerate(ws) if w.swaps},
            ours / "worldgen/structure_set/stops.json": LAND | {"structures": [{"structure": id, "weight": 1} for id in ids], "placement": {"type": "minecraft:random_spread", "spacing": 1, "separation": 0, "salt": 20270102}},
            ours / "apoc_raid/loot_value/stops.json": LAND | {"structures": {id: {"value": WORTH[id[19:]], "theme": "apoc_raid:civil"} for id in ids}},
            # The towns' edges are grown over before these are built: what hung on a hill that is cut back for them would stay in the air.
            DATA / "apoc_city/tags/worldgen/structure/kept_clear.json": tag,
            DATA / "apoc_raid/tags/worldgen/structure/renewed.json": tag, DATA / "apoc_ark/tags/worldgen/structure/unnamed.json": tag}


def made(name: str, n: int) -> Stop:
    w, sea = STOPS[name](n), PLACES[name].get("seat") == "water"
    # Nothing stands where the tram goes, before or behind, but what hangs over her; and one steps out of her doors onto the platform.
    way = [(x, y, z) for x in range(LONG) for z in range(w.track - 1, w.track + 2) for y in range(1, 4)] + [(x, y, w.track + 2) for x in range(MID - 7, MID + 8) for y in range(1, 4)]
    stands = {at: w.get(*at)[0] for at in way if w.get(*at)[0] not in kit.AIR_LIKE and w.get(*at)[0] != F + "fallen_petals"}
    assert not stands, f"{name} {n}: in the tram's way {stands}"
    try: w.check(water=sea, walls=kit.HORIZONTAL if sea else (), name=f"{name} {n}")      # where the ground falls away in the water nothing has to follow it
    except AssertionError as e:
        # The towns' houses are asked by tools/city what they have to be.
        first, *wrong = str(e).split("\n  ")
        wrong = [one for one in wrong if not any(z0 <= int(re.search(r"\(-?\d+, -?\d+, (-?\d+)\)", one)[1]) < z0 + 16 for z0 in w.houses)]
        assert not wrong, "\n  ".join([first, *wrong])
    return w


def main() -> None:
    sys.path.insert(0, str(HERE.parents[1]))
    from tools.land.places import text
    check = "--check" in sys.argv[1:]
    with ProcessPoolExecutor(8) as all_:
        of = [[all_.submit(made, name, n) for n in range(DRAWINGS)] for name in STOPS]
        drawn = {name: [w.result() for w in ws] for name, ws in zip(STOPS, of)}
    stale = []
    for name, ws in drawn.items():
        for n, w in enumerate(ws):
            at, blocks = OUT / f"{name}/{n}.nbt", len([c for c in w.cells.values() if c[0] != "minecraft:structure_void"])
            before = gzip.decompress(at.read_bytes()) if at.exists() else None
            new = at.with_suffix(".new")
            new.parent.mkdir(parents=True, exist_ok=True)
            w.write_nbt(new)
            if before == gzip.decompress(new.read_bytes()): new.unlink()
            else:
                stale.append(at)
                new.unlink() if check else new.replace(at)
            print(name, n, (w.w, w.top - w.low + 1, w.d), blocks, "blocks")
    for at, doc in files(drawn).items():
        if at.exists() and at.read_text(encoding="utf-8") == text(doc): continue
        stale.append(at)
        if not check: at.parent.mkdir(parents=True, exist_ok=True), at.write_text(text(doc), encoding="utf-8", newline="\n")
    assert not check or not stale, "not what build_stops.py writes: " + ", ".join(map(str, stale))
    print(len(stale), "files written")


if __name__ == "__main__":
    main()
