"""The stations of the last tram's dream (docs/instance-content.md, apoc-instance line/Station). In all of them an island platform lies between the track that leads on,
to the east, and the one that leads back; round about is water over one's ankles as far as one sees (apoc_instance:shallows, which the dimension lays everywhere).

y 0 is the cell the tracks lie in and the platform is cast in, so that one stands on y 1; y -1 is the water, and what is not drawn there is water.

Run from the repository root:  uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_dream.py [name...]
"""
from __future__ import annotations

from concurrent.futures import ProcessPoolExecutor
import json
import math
from pathlib import Path
import sys

import build_stops as stops
from build_stops import AIR, CONCRETE, F, Stop, cherry, kit, roll, dice, split, waves
from nbt_writer import is_searchable_container, loot_marks, nbt_string

DATA = Path(__file__).resolve().parents[2] / "apoc-instance/src/main/resources/data/apoc_instance"
WIDE, MID, APART = 224, 112, 9
kit.VANILLA |= {"apoc_instance:shallows", "minecraft:light", "minecraft:waxed_copper_bulb", "minecraft:waxed_weathered_copper_bulb", "minecraft:structure_block", "minecraft:mangrove_planks",
                "minecraft:mangrove_slab", "minecraft:stripped_mangrove_log", "minecraft:stripped_mangrove_wood", "minecraft:black_concrete", "minecraft:iron_bars"}


class Station(Stop):
    """{@code on}: the middle of the track that leads on; that which leads back lies to the south of the platform."""
    LARGEST = WIDE                                                      # only the game reads it

    def __init__(self, deep: int, on: int, top: int, seed: int):
        super().__init__(0, deep, on, 0, top, -1, WIDE)
        self.on, self.back = on, on + APART
        self.about = None

    def mark(self, x: int, y: int, z: int, what: str) -> None:
        self.set(x, y, z, "minecraft:structure_block", {"mode": "data"}, {"id": nbt_string("minecraft:structure_block"), "mode": nbt_string("DATA"), "metadata": nbt_string(what)})

    def line(self, x0: int, x1: int, skip=()) -> None:
        """Both tracks from end to end, the platform from ``x0`` to ``x1``, and what hangs over them."""
        for z in (self.on, self.back): self.rails(z, "rail_track_water", 0, WIDE - 1)
        for x in range(x0, x1 + 1):
            self.set(x, 0, self.on + 2, F + "platform_edge", {"facing": "north"})
            self.set(x, 0, self.back - 2, F + "platform_edge", {"facing": "south"})
            for z in range(self.on + 3, self.back - 2): self.set(x, 0, z, CONCRETE)
        for x, way in ((x0 - 1, "east"), (x1 + 1, "west")):
            for z in range(self.on + 2, self.back - 1): self.set(x, 0, z, F + "weathered_concrete_stairs", {"facing": way, "half": "bottom", "shape": "straight"})
        gantries = range(MID % 16, WIDE, 16)
        for x in gantries:
            if x not in skip: self.gantry(x, self.on - 3, self.back + 3, self.on, self.back)
        for z in (self.on, self.back):
            for x in range(gantries[0], gantries[-1] + 1): self.set(x, 4, z, F + "contact_wire", {"facing": "west", "at": (x - gantries[0]) % 16})
        self.mark(MID, 1, self.on + 3, "gate north"), self.mark(MID, 1, self.on, "on east"), self.mark(MID, 1, self.back, "back west")

    def house(self, name: str, x0: int, z0: int, quarter: int = 0, sunk: int = 0, lit: int = 0) -> None:
        """A house of the towns on ground of 16 by 16, ``sunk`` so many blocks; behind ``lit`` in ten of its windows there is light."""
        import city as towns
        from lib.canvas import Canvas
        p = towns.find(name)[0]
        assert p.lots == (1, 1), name
        c = Canvas(16, 16); c.paste(p, 0, 0, 0, quarter)
        cells = {(x, y - 1 - sunk, z): cell for (x, y, z), cell in c.cells.items() if -1 <= y - 1 - sunk <= self.top}
        inside = []
        for (x, y, z), cell in sorted(cells.items()):
            state, props = split(cell.state if ":" in cell.state else F + cell.state)
            if y < 0 and (state == AIR or "turf" in state or "soil" in state or "paver" in state or state.startswith("minecraft:grass")): continue       # the water stands there
            if state.startswith("apoc_raid:"):
                self.set(x0 + x, y, z0 + z, AIR), self._swap(x0 + x, y, z0 + z, state, props, json.loads(cell.tag) if cell.tag else {})
            else:
                self.set(x0 + x, y, z0 + z, state, props)
                if "window" in state: inside.append((x, y, z))
        for x, y, z in inside:
            # By rooms, not by panes.
            if roll(dice(41, x0 + x // 5, y // 4, z0 + z // 5)) * 10 >= lit: continue
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                at = (x + 2 * dx, y, z + 2 * dz)
                if dx * (7.5 - x) + dz * (7.5 - z) > 2 and (at not in cells or cells[at].state.split(":")[-1] == "air"):
                    self.set(x0 + at[0], y, z0 + at[2], "minecraft:light", {"level": "14", "waterlogged": "false"})

    def pole(self, x: int, z: int, high: int = 7, facing: str = "north") -> None:
        self.set(x, 0, z, F + "utility_pole_base", {"facing": facing, "band": "false"})
        for y in range(1, high): self.set(x, y, z, F + "utility_pole", {"facing": facing, "sheet": "0"})

    def reeds(self, seed: int, over: float, near) -> None:
        for x in range(WIDE):
            for z in range(self.d):
                if self.get(x, 0, z)[0] in (AIR, kit.VOID) and self.get(x, -1, z)[0] == kit.VOID and abs(z - self.on) > 2 and abs(z - self.back) > 2 and near(x, z) and waves(seed, x, z, 7) > over and self.roll(x, z, 3) < .3:
                    self.set(x, 0, z, F + "dead_reeds", {"half": "lower", "waterlogged": "false"}), self.set(x, 1, z, F + "dead_reeds", {"half": "upper", "waterlogged": "false"})


def sunken() -> Station:
    """The drowned town: its houses stand about in the water, some down to their upper floor; in a few windows there is light."""
    w = Station(132, 61, 40, 3)
    w.line(88, 136)
    p = w.on + 3
    w.thing("tram_shelter", 104, 1, p + 1, "north", lit="true")
    w.thing("tram_stop_board", 94, 1, p + 1, "north", variant="0")
    for x in (91, 100, 120, 132): w.lamp(x, p + 2)
    for x in (91, 100, 120, 132): w.set(x, 4, p + 2, F + "platform_lamp", {"facing": "north", "lit": "true"})
    w.thing("drink_machine_red", 123, 1, p + 3, "north"), w.thing("drink_machine_white", 124, 1, p + 3, "north")
    for x in (127, 128): w.set(x, 1, p + 2, F + "street_bench", {"facing": "north"})
    for name, x, z, quarter, sunk, lit in (
            ("homes_house_gabled_1", 66, 36, 0, 0, 3), ("homes_terrace_nagaya_2", 84, 34, 0, 0, 0), ("homes_house_pair_1", 104, 37, 0, 0, 4), ("homes_house_nineties_2", 122, 33, 0, 4, 5), ("homes_house_verandah_1", 142, 38, 0, 0, 0),
            ("homes_house_lodger_1", 164, 34, 0, 0, 3), ("homes_house_bungalow_1", 44, 30, 0, 3, 0), ("homes_terrace_blocks_1", 76, 12, 0, 3, 3), ("homes_house_gabled_2", 98, 8, 0, 4, 2), ("homes_house_lodger_2", 132, 11, 0, 0, 3),
            ("homes_house_pair_2", 20, 40, 0, 4, 4), ("homes_house_gabled_2", 192, 30, 0, 4, 4),
            ("homes_house_lodger_2", 56, 82, 2, 0, 3), ("homes_house_verandah_3", 78, 84, 2, 0, 0), ("homes_terrace_nagaya_1", 98, 80, 2, 0, 3), ("homes_house_gabled_1", 120, 85, 2, 4, 5), ("homes_house_pair_2", 140, 81, 2, 0, 3),
            ("homes_house_bungalow_2", 162, 84, 2, 0, 2), ("homes_house_nineties_2", 88, 106, 2, 4, 4), ("homes_terrace_blocks_1", 112, 108, 2, 3, 0), ("homes_house_verandah_1", 148, 105, 2, 3, 3), ("homes_house_lodger_1", 28, 88, 2, 4, 3),
            ("homes_house_gabled_1", 186, 96, 2, 3, 3)):
        w.house(name, x, z, quarter, sunk, lit)
    for x in range(40, 196, 24):
        w.pole(x, 54), w.pole(x + 11, 78)
    w.thing("phone_booth", 139, 0, 55, "south")
    w.thing("kei_truck", 96, 0, 53, "east", paint="1"), w.thing("kei_car", 150, 0, 76, "west")
    w.thing("bicycle", 118, 0, 55, "south")
    w.thing("drink_machine_blue", 121, 0, 53, "south")
    w.reeds(9, .76, lambda x, z: 12 < x < 212)
    return w


def gate(w: Station, x: int, z0: int, z1: int, high: int) -> None:
    """A torii over both tracks, its posts two thick, as at a shrine that stands in the sea."""
    post, beam = "minecraft:stripped_mangrove_wood", "minecraft:mangrove_planks"
    for z in (z0, z1):
        out = -1 if z == z0 else 1
        w.fill(x, 0, min(z, z + out), x + 1, high + 1, max(z, z + out), post, {"axis": "y"})
        w.fill(x, 0, min(z, z + out), x + 1, 0, max(z, z + out), "minecraft:black_concrete")
        for dx in (-3, 4):
            w.fill(x + dx, 0, z, x + dx, 5, z, post, {"axis": "y"}), w.set(x + dx, 0, z, "minecraft:black_concrete")
        for y in (2, 4): w.fill(x - 3, y, z, x + 4, y, z, beam)
        w.fill(x, 0, z, x + 1, high, z, post, {"axis": "y"})
    w.fill(x, high - 3, z0 - 4, x + 1, high - 3, z1 + 4, beam)
    w.fill(x, high - 2, (z0 + z1) // 2, x + 1, high, (z0 + z1) // 2 + 1, beam)
    w.fill(x - 1, high + 1, z0 - 5, x + 2, high + 1, z1 + 5, beam)
    w.fill(x - 1, high + 2, z0 - 6, x + 2, high + 2, z1 + 6, "minecraft:black_concrete")
    for z in (z0 - 7, z1 + 7): w.fill(x - 1, high + 3, z, x + 2, high + 3, z, "minecraft:black_concrete")
    for z in (z0 - 6, z1 + 6): w.fill(x - 1, high + 2, z, x + 2, high + 3, z, "minecraft:black_concrete")


def offing(**_) -> Station:
    """The shrine in the offing: nothing but water on all sides, a great torii the tram comes in under, a cherry, and the lanterns that were set afloat for the dead."""
    w = Station(132, 61, 30, 5)
    x = 148
    w.line(92, 132, skip=(144,))
    p = w.on + 3
    gate(w, x, w.on - 4, w.back + 4, 17)
    w.thing("tram_shelter", 104, 1, p + 1, "north", lit="true")
    w.thing("tram_stop_board", 97, 1, p + 1, "north", variant="0")
    for lx in (94, 101, 118, 130): w.lamp(lx, p + 2), w.set(lx, 4, p + 2, F + "platform_lamp", {"facing": "north", "lit": "true"})
    for bx in (121, 122): w.set(bx, 1, p + 2, F + "street_bench", {"facing": "north"})
    # The islet with the tree, as at Mikagami.
    cx, cz = 100, w.back + 15
    for ix in range(cx - 16, cx + 17):
        for iz in range(w.back + 5, w.d):
            h = 3.4 - math.hypot((ix - cx) / 3.9, (iz - cz) / 2.7) * 1.05 + (waves(3, ix, iz, 5) - .5) * .9
            top = round(h) - 1
            if top < 0: continue
            w.fill(ix, -1, iz, ix, top - 1, iz, "minecraft:dirt"), w.set(ix, top, iz, "minecraft:grass_block")
    cherry(w, cx, w.floor(cx, cz) + 1, cz, 11)
    for ix in range(cx - 16, cx + 17):
        for iz in range(w.back + 5, w.d):
            if any(w.get(ix, y, iz)[0] == "minecraft:grass_block" for y in range(4)):
                r = w.roll(ix, iz, 1)
                if r < .1: w.strew("weeds", ix, iz, 4)
                elif r < .4: w.strew("minecraft:short_grass", ix, iz, 4)
    # Two rows of stone lanterns out to the gate, and further.
    for lx in range(140, 216, 12):
        for z in (w.on - 7, w.back + 7):
            if abs(lx - x) > 5: w.thing("stone_lantern", lx, 0, z, "north", condition="whole")
    says = ("haru", "kenji", "mitsu", "shoichi", "blank", "lit")
    for lx in range(6, WIDE - 6):
        for z in range(4, w.d - 4):
            thick = waves(21, lx, z, 17)
            if thick < .52 or w.roll(lx, z, 8) >= .05 * (thick - .5) * 6 or min(abs(z - w.on), abs(z - w.back)) < 3: continue
            if any(w.get(lx + a, y, z + b)[0] not in (AIR, kit.VOID) for a in (-1, 0, 1) for b in (-1, 0, 1) for y in (-1, 0)): continue
            w.set(lx, 0, z, F + "float_lantern", {"facing": ("north", "east", "south", "west")[int(4 * w.roll(lx, z, 9))], "frozen": "false", "says": "lit" if w.roll(lx, z, 11) < .4 else says[int(6 * w.roll(lx, z, 10))]})
    w.thing("phone_booth", 72, 0, 40, "south")
    w.petals((cx + 3, cz - 6), 30, .8)
    return w


WALLS = (("town_tile_white", "town_plaster_white_worn"), ("town_tile_brown", "town_tile_brown"), ("town_plaster_grey", "town_plaster_grey_worn"), ("weathered_concrete", "weathered_concrete"), ("town_plaster_ochre", "town_plaster_ochre_worn"))


def hang(w: Station, x: int, z: int, wide: int, deep: int, floors: int, foot: int, n: int) -> None:
    """A block of flats upside down: its street at ``foot``, its roof below."""
    wall, worn = WALLS[int(5 * roll(dice(77, n, 0, 0)))]
    low = foot - 3 * floors
    w.fill(x - 2, foot + 1, z - 2, x + wide + 1, foot + 1, z + deep + 1, F + "sidewalk_paver")
    w.fill(x - 1, foot + 2, z - 1, x + wide, foot + 2, z + deep, "minecraft:dirt")
    for a in range(x, x + wide):
        for b in range(z, z + deep):
            edge = a in (x, x + wide - 1) or b in (z, z + deep - 1)
            w.set(a, low, b, CONCRETE)
            if edge: w.set(a, low - 1, b, F + wall)                       # the parapet
            if not edge: continue
            along = a - x if b in (z, z + deep - 1) else b - z
            long = wide if b in (z, z + deep - 1) else deep
            for y in range(low + 1, foot + 1):
                up = foot - y                                            # from its street
                pane = up % 3 == 1 and 0 < along < long - 1 and along % 3 != 0
                if not pane: w.set(a, y, b, F + (worn if roll(dice(5, a, y, b)) < .3 else wall))
                elif roll(dice(6 + n, (a - x) // 3 if b in (z, z + deep - 1) else 40 + b // 3, up // 3, b == z or a == x)) < .2:
                    w.set(a, y, b, "minecraft:waxed_copper_bulb", {"lit": "true", "powered": "false"})
                else: w.set(a, y, b, "minecraft:gray_stained_glass")
    w.fill(x + 2, low - 3, z + 2, x + 4, low - 1, z + 4, F + worn)
    for k in range(3): w.set(x + wide - 3, low - 1 - k, z + deep - 3, "minecraft:iron_bars")


def hanging() -> Station:
    """Under the town that hangs: overhead there is another, the wrong way up, and its windows look down."""
    w = Station(132, 61, 76, 7)
    w.line(90, 134)
    p = w.on + 3
    w.thing("tram_shelter", 104, 1, p + 1, "north", lit="false")
    w.thing("tram_stop_board", 96, 1, p + 1, "north", variant="3")
    for x in (93, 101, 119, 131): w.lamp(x, p + 2)
    w.set(119, 4, p + 2, F + "platform_lamp", {"facing": "north", "lit": "true"})
    for x in (122, 123): w.set(x, 1, p + 2, F + "street_bench", {"facing": "north"})
    w.dead(127, 1, p + 2, 8, limbs=[(-1, 3, 0), (-2, 3, 0), (-2, 4, 0), (-3, 4, 0), (-3, 5, 0), (1, 5, 0), (2, 5, 0), (2, 6, 0), (3, 6, 0), (3, 7, 0), (0, 6, -1), (0, 6, -2), (0, 7, -2), (0, 4, 1), (0, 5, 1), (-1, 7, 0), (-1, 8, 0), (-2, 8, 0), (1, 8, 0), (1, 9, 0)])
    n = 0
    for gx in range(10, WIDE - 24, 20):
        for gz in range(4, w.d - 18, 21):
            n += 1
            a, b, c = (roll(dice(91, gx, k, gz)) for k in range(3))
            near = math.hypot(gx + 7 - MID, gz + 7 - 66)
            if a < .2: continue
            wide, deep = 9 + int(6 * b), 9 + int(5 * c)
            foot = 66 + int(8 * waves(33, gx, gz, 40)) - 2
            most = (foot - (26 if near < 34 else 16)) // 3
            hang(w, gx + int(4 * c), gz + int(3 * b), wide, deep, max(4, min(most, 5 + int(11 * a))), foot, n)
    for name, x, z, quarter, sunk, lit in (("homes_house_gabled_2", 78, 30, 0, 0, 0), ("homes_house_lodger_1", 140, 26, 0, 0, 0), ("homes_house_nineties_2", 70, 88, 2, 0, 0), ("homes_house_pair_1", 132, 90, 2, 0, 0),
                                           ("homes_terrace_nagaya_2", 108, 24, 0, 3, 0), ("homes_house_gabled_1", 100, 96, 2, 4, 0), ("homes_house_lodger_2", 36, 40, 0, 4, 0), ("homes_house_verandah_1", 178, 84, 2, 4, 0)):
        w.house(name, x, z, quarter, sunk, lit)
    for x in range(40, 196, 24): w.pole(x, 52), w.pole(x + 11, 80)
    return w


STATIONS = {"sunken": (sunken, 18000, "apoc_instance:dream_sunken"), "offing": (offing, 13100, "apoc_instance:dream_offing"), "hanging": (hanging, 22350, "apoc_instance:dream_hanging")}


def write(name: str) -> str:
    draw, hour, air = STATIONS[name]
    w = draw()
    for at, (block, props, nbt) in list(w.cells.items()):
        if nbt is None and is_searchable_container(block, props): w.cells[at] = (block, props, loot_marks(base=15))
    out = DATA / f"structure/line/{name}.nbt"
    w.write_nbt(out)
    def put(path: str, doc: dict) -> None:
        # Of apoc-facility's blocks: without it there is none.
        at, doc = DATA / path, {"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_facility"}]} | doc
        at.parent.mkdir(parents=True, exist_ok=True), at.write_text(json.dumps(doc, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    if w.swaps: put(f"worldgen/processor_list/line/{name}.json", w.processors())
    put(f"worldgen/template_pool/line/{name}.json", {"fallback": "minecraft:empty", "elements": [{"weight": 1, "element": {
        "element_type": "minecraft:single_pool_element", "location": f"apoc_instance:line/{name}", "projection": "rigid", "processors": f"apoc_instance:line/{name}" if w.swaps else "minecraft:empty"}}]})
    put(f"apoc_instance/instance/line_{name}.json", {"name": {"translate": f"apoc_instance.instance.line_{name}"}, "building": f"apoc_instance:line/{name}", "setting": "dream", "tier": 1, "most_players": 64, "gate": "gate", "empty_minutes": 5})
    rails = {"platform": "right", "before": 100, "after": 100}
    put(f"apoc_instance/station/{name}.json", {"instance": f"apoc_instance:line_{name}", "on": {"at": "on", **rails}, "back": {"at": "back", **rails}, "seconds": 100, "hour": hour, **({"air": air} if air else {})})
    return f"{name}: {(w.w, w.top - w.low + 1, w.d)}, {sum(c[0] != kit.VOID for c in w.cells.values())} blocks, {out.stat().st_size // 1024} KB"


def main() -> None:
    with ProcessPoolExecutor(3) as all_:
        for line in all_.map(write, sys.argv[1:] or STATIONS): print(line)


if __name__ == "__main__":
    main()
