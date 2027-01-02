"""The stops of the last tram in the world (docs/instance-content.md, apoc-instance line/TramStops): a stretch of whole track, a platform beside it, and what each
of them is remembered by. In all of them the tram goes east, its platform is on its right, to the south; x 48 is the middle, where it comes to stand.

y 0 is the cell the track lies in and the platform is cast in, so that one stands on y 1; y -1 is the ground.

Run from the repository root:  uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_stops.py [stop…]
"""
from __future__ import annotations

import math
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE), str(HERE.parent / "city")]

from nbt_writer import big, nbt_byte, nbt_int, nbt_string  # noqa: E402
from wild.wild_kit import Tree, Wild, dice, roll, split, waves  # noqa: E402

OUT = HERE.parents[1] / "apoc-instance/src/main/resources/data/apoc_instance/structure/stop"
F = "apoc_facility:"
LONG, MID, SPAN = 96, 48, 16
CONCRETE, WATER, AIR = F + "weathered_concrete", "minecraft:water", "minecraft:air"


class Stop(Wild):
    """{@code track}: the middle of the track; the platform's edge lies two blocks south of it."""

    def __init__(self, deep: int, track: int, top: int = 22, low: int = -4, dice_: int = 7):
        super().__init__(LONG, deep, top, low, dice_)
        self.track = track

    def rails(self, z: int, kind: str = "rail_track", x0: int = 0, x1: int = LONG - 1) -> None:
        for x in range(x0, x1 + 1):
            self.thing(kind, x, 0, z - 1, "east", over=True)

    def clock(self, up: int = 1) -> None:
        """What knows the hour; it lies {@code up} blocks under the track."""
        self.set(MID, -up, self.track, "apoc_instance:tram_stop", {"facing": "east", "platform": "right"},
                 {"id": nbt_string("apoc_instance:tram_stop"), "before": nbt_int(MID - 2), "after": nbt_int(LONG - MID - 2), "up": nbt_int(up)})

    def platform(self, x0: int, x1: int, deep: int, foot: bool = False) -> None:
        z = self.track + 2
        for x in range(x0, x1 + 1):
            self.set(x, 0, z, F + "platform_edge", {"facing": "north"})
            for k in range(1, deep):
                self.set(x, 0, z + k, CONCRETE)
                if foot:
                    self.fill(x, -2, z + k, x, -1, z + k, CONCRETE)

    def wires(self, *tracks: int, first: int = 0) -> None:
        for z in tracks:
            for x in range(LONG):
                self.set(x, 4, z, F + "contact_wire", {"facing": "west", "at": (x - first) % SPAN})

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
        for x in range(self.w):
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

    def write(self, name: str) -> None:
        OUT.mkdir(parents=True, exist_ok=True)
        self.write_nbt(OUT / f"{name}.nbt")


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


def mirror() -> Stop:
    """Mikagami, the water's mirror: two tracks through water that covers one's ankles, as far as one sees; a mound with a cherry tree on it behind the platform."""
    w = Stop(56, 20)
    t, far = w.track, w.track - 4
    for x in range(LONG):
        for z in range(w.d):
            bed = ("minecraft:gravel", "minecraft:gravel", "minecraft:gravel", "minecraft:clay", "minecraft:mossy_cobblestone", "minecraft:dirt")[int(6 * roll(dice(5, x // 2, 0, z // 2)))]
            w.set(x, -3, z, "minecraft:dirt"), w.set(x, -2, z, bed), w.set(x, -1, z, WATER)
            for y in range(0, 12): w.set(x, y, z, AIR)
    w.rails(t, "rail_track_water"), w.rails(far, "rail_track_water")
    w.platform(37, 60, 5, foot=True)
    # The mound: it rises out of the water behind the platform.
    cx, cz = 42, t + 13
    for x in range(LONG):
        for z in range(t + 7, w.d):
            h = 3.6 - math.hypot((x - cx) / 3.9, (z - cz) / 2.5) * 1.05 + (waves(3, x, z, 5) - .5) * .9
            if z == t + 7: h = min(h, .4)
            top = round(h) - 1
            if top < -1: continue
            w.fill(x, -2, z, x, top - 1, z, "minecraft:dirt")
            w.set(x, top, z, "minecraft:grass_block" if top >= 0 else "minecraft:gravel")
    cherry(w, cx, w.floor(cx, cz) + 1, cz, 11)
    w.clock(2)
    w.thing("tram_shelter", 46, 1, t + 4, "north", lit="false")
    w.thing("tram_stop_board", 40, 1, t + 5, "north", variant="0")
    for x in (38, 44, 54, 59): w.lamp(x, t + 6)
    for x in range(37, 61):
        if w.free(x, 1, t + 6): w.set(x, 1, t + 6, F + "guard_pipe", {"facing": "north"})
    w.set(57, 1, t + 5, F + "street_bench", {"facing": "north"}), w.set(56, 1, t + 5, F + "street_bench", {"facing": "north"})
    for x in range(0, LONG, SPAN): w.gantry(x + 2, far - 3, t + 7, far, t, foot0=-2, foot1=-2 if not 30 < x + 2 < 60 else 0)
    w.wires(t, far, first=2)
    for x in range(LONG):
        for z in range(w.d):
            if w.get(x, 0, z)[0] in ("minecraft:grass_block",) or w.get(x, 1, z)[0] == "minecraft:grass_block" or w.get(x, 2, z)[0] == "minecraft:grass_block":
                n = w.roll(x, z, 1)
                if n < .24: w.strew("weeds" if n < .12 else "silver_grass" if n < .135 else "fern", x, z, 4) if n >= .135 or n < .12 else None
                elif n < .5: w.strew("minecraft:short_grass", x, z, 4)
    for x in range(LONG):                                               # reeds, in clumps, where the water has been left alone
        for z in range(w.d):
            if w.get(x, -1, z)[0] == WATER and w.get(x, 0, z)[0] == AIR and abs(z - t) > 2 and abs(z - far) > 2 and waves(9, x, z, 7) > .74 and w.roll(x, z, 3) < .3:
                w.set(x, -2, z, "minecraft:dirt"), w.set(x, -1, z, F + "dead_reeds", {"half": "lower", "waterlogged": "true"}), w.set(x, 0, z, F + "dead_reeds", {"half": "upper", "waterlogged": "false"})
    w.petals((cx + 3, cz - 6), 30, .8)
    return w


def fishing() -> Stop:
    """Isaribi, the fires on the water: a platform that looks over its one track at the sea. Nobody gets off here but to look."""
    w = Stop(56, 26)
    t = w.track
    shore = lambda x: t - 5 - round((waves(4, x, 0, 9) - .5) * 1.6)
    for x in range(LONG):
        for z in range(w.d):
            for y in range(-1, 12): w.set(x, y, z, AIR)
            if z <= t - 4:                                              # the sea, two blocks lower than the track; it gets deeper
                down = -3 if z > t - 9 else -4
                w.set(x, -4, z, "minecraft:stone")
                if down == -3: w.set(x, -3, z, "minecraft:gravel")
                else: w.set(x, -3, z, WATER)
                w.set(x, -2, z, WATER)
            else:
                w.fill(x, -4, z, x, -2, z, "minecraft:dirt"), w.set(x, -1, z, "minecraft:gravel" if z <= t + 1 else F + "town_turf")
        w.fill(x, -3, t - 3, x, -1, t - 3, F + "quay_concrete"), w.fill(x, -4, t - 4, x, -2, t - 4, F + "quay_concrete")      # the wall the track lies behind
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
    for z in range(t + 2, t + 7): w.set(61, 0, z, F + "weathered_concrete_stairs", {"facing": "west", "half": "bottom", "shape": "straight"})
    # A path, a road behind it, and what stands along that.
    for x in range(LONG):
        for z in range(t + 14, t + 20): w.set(x, -1, z, F + "asphalt_road")
        w.set(x, 0, t + 13, F + "guardrail", {"facing": "south"}) if not 59 <= x <= 63 else None
    for z in range(t + 7, t + 14): w.fill(60, -1, z, 62, -1, z, "minecraft:dirt_path")
    w.fill(60, -1, t + 2, 62, -1, t + 7, "minecraft:dirt_path")
    w.thing("kei_truck", 70, 0, t + 15, "east", paint="1")
    w.thing("village_speaker", 64, 0, t + 9, "north")
    for x, z in ((26, t + 5), (27, t + 7), (67, t + 6)): w.set(x, 0, z, F + "fishing_net_pile", {"facing": "north"})
    for x in range(8, LONG, 24):
        w.set(x, 0, t + 12, F + "utility_pole_base", {"facing": "north", "band": "false"})
        for y in range(1, 7): w.set(x, y, t + 12, F + "utility_pole", {"facing": "north", "sheet": "0"})
    for x in range(0, LONG, SPAN): w.gantry(x + 2, t - 2, t + (7 if 34 < x + 2 < 62 else 4), t, foot0=0)
    w.wires(t, first=2)
    for x in range(LONG):
        for z in range(t + 2, w.d):
            n = w.roll(x, z, 1)
            if w.get(x, -1, z)[0] == F + "town_turf" and w.get(x, 0, z)[0] == AIR:
                thick = waves(6, x, z, 8)
                if n < .3 * thick + .08: w.strew("dry_grass", x, z, 0)
                elif n < .5 * thick + .2: w.strew("minecraft:short_grass", x, z, 0)
                elif n < .5 * thick + .24: w.strew("weeds", x, z, 0)
    w.thing("nav_buoy", 66, -2, 5, "north", over=True, state="on")
    return w


def backstreet() -> Stop:
    """Uramachi, the street at the back: the track goes between two rows of houses, near enough to hang washing out over it. All of them have been left."""
    import city as towns                                                # tools/city: the houses are those of the towns
    w = Stop(46, 20)
    t = w.track
    for x in range(LONG):
        for z in range(w.d):
            w.fill(x, -4, z, x, -2, z, "minecraft:dirt"), w.set(x, -1, z, "minecraft:gravel" if abs(z - t) <= 1 else F + "sidewalk_paver" if 16 <= z < t + 7 else F + "town_soil")
            for y in range(0, 12): w.set(x, y, z, AIR)
    def house(name: str, x0: int, z0: int, quarter: int) -> None:
        p = towns.find(name)[0]
        assert p.lots == (1, 1), name
        from lib.canvas import Canvas
        c = Canvas(16, 16); c.paste(p, 0, 0, 0, quarter)
        for (x, y, z), cell in sorted(c.cells.items()):
            if y > w.top: continue
            state, props = split(cell.state if ":" in cell.state else F + cell.state)
            w.set(x0 + x, y - 1, z0 + z, state, props)
    for k, name in enumerate(NORTH): house(name, 16 * k, 0, 0)
    for k, name in enumerate(SOUTH): house(name, 16 * k, 30, 2)
    w.rails(t)
    w.platform(36, 60, 5)
    w.clock()
    w.thing("tram_shelter", 45, 1, t + 4, "north", lit="false")
    w.thing("tram_stop_board", 39, 1, t + 5, "north", variant="2")
    for x in range(36, 61): w.set(x, 1, t + 3, F + "tactile_dots", {"facing": "north"})
    w.thing("drink_machine_red", 51, 1, t + 6, "north"), w.thing("drink_machine_white", 52, 1, t + 6, "north")
    w.set(54, 1, t + 6, F + "post_box", {"facing": "north"})
    for x in (37, 43, 58): w.lamp(x, t + 6)
    for x in range(36, 61):
        if w.free(x, 1, t + 6) and not 50 <= x <= 55: w.set(x, 1, t + 6, F + "guard_pipe", {"facing": "north"})
    for x0, x1, way in ((35, 35, "east"), (61, 61, "west")):
        for z in range(t + 2, t + 7): w.set(x0, 0, z, F + "weathered_concrete_stairs", {"facing": way, "half": "bottom", "shape": "straight"})
    for x in range(LONG):                                               # a fence of pipe on the far side, grass along its foot
        if x % 32 not in (14, 15, 16): w.set(x, 0, t - 3, F + "guard_pipe", {"facing": "north"})
        for z in (t - 4, t - 2, t + 7, t + 8, t + 2, t + 3):
            if w.get(x, 0, z)[0] == AIR and w.roll(x, z, 2) < .22: w.strew("weeds", x, z, 0)
    for x in range(0, LONG, SPAN): w.gantry(x + 2, t - 2, t + (7 if 34 < x + 2 < 62 else 3), t)
    w.wires(t, first=2)
    return w


NORTH = ("homes_house_gabled_1", "homes_terrace_nagaya_2", "homes_house_verandah_1", "homes_house_pair_1", "homes_terrace_blocks_1", "homes_house_nineties_2")
SOUTH = ("homes_house_lodger_1", "homes_house_bungalow_2", "homes_terrace_nagaya_1", "homes_house_gabled_2", "homes_house_pair_2", "homes_house_verandah_3")
STOPS = {"mirror": mirror, "fishing": fishing, "backstreet": backstreet}

if __name__ == "__main__":
    for name in sys.argv[1:] or STOPS:
        w = STOPS[name]()
        w.write(name)
        print(name, (w.w, w.top - w.low + 1, w.d), len([c for c in w.cells.values() if c[0] != "minecraft:structure_void"]), "blocks")
