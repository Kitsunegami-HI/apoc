"""The stations of the last tram's dream (docs/instance-content.md, apoc-instance line/Station). In all of them an island platform lies between the track that leads on,
to the east, and the one that leads back; round about is water over one's ankles as far as one sees (apoc_instance:shallows, which the dimension lays everywhere).

y 0 is the cell the tracks lie in and the platform is cast in, so that one stands on y 1; y -1 is the water, and what is not drawn there is water.

What is to be done at each, where its boxes are and what is left behind on its platform is written beside the template, into its station file. Whoever is there
comes of apoc-raid's markers, and everything that is searched and every marker is asked for a way on foot.

Run from the repository root:  uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_dream.py [--check] [name...]
"""
from __future__ import annotations

from concurrent.futures import ProcessPoolExecutor
import gzip
import json
import math
from pathlib import Path
import sys

import build_stops as stops
from build_stops import AIR, CONCRETE, F, Stop, cherry, kit, roll, dice, split, waves
from nbt_writer import is_searchable_container, loot_marks, nbt_string
from wild.wild_kit import Feet

DATA = Path(__file__).resolve().parents[2] / "apoc-instance/src/main/resources/data/apoc_instance"
WIDE, MID, APART = 224, 112, 9
CASE = ("apoc_raid:loot_container", {"look": "suitcase"}, {"type": "apoc_raid:suitcase"})
kit.VANILLA |= {"apoc_instance:shallows", "minecraft:light", "minecraft:waxed_copper_bulb", "minecraft:waxed_weathered_copper_bulb", "minecraft:structure_block", "minecraft:mangrove_planks",
                "minecraft:mangrove_slab", "minecraft:stripped_mangrove_log", "minecraft:stripped_mangrove_wood", "minecraft:black_concrete", "minecraft:iron_bars"}


class Station(Stop):
    """{@code on}: the middle of the track that leads on; that which leads back lies to the south of the platform."""
    LARGEST = WIDE                                                      # only the game reads it

    def __init__(self, deep: int, on: int, top: int, seed: int):
        super().__init__(0, deep, on, 0, top, -1, WIDE)
        self.on, self.back = on, on + APART
        self.about = None
        self.worth = 15                                                  # what is searched, if nothing else is said (apoc-raid's base)
        self.boxes: list[str] = []
        self.lit = True                                                  # whether its lamps are on as one comes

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
            if state == "apoc_raid:spawn_marker": continue               # who is here is this station's own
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

    def case(self, x: int, y: int, z: int, facing: str) -> None:
        """Somebody's suitcase: raid's own, the only one that no snow lies on."""
        assert self.get(x, y, z)[0] in (AIR, kit.VOID), f"the case at {(x, y, z)} stands in {self.get(x, y, z)[0]}"
        self.set(x, y, z, AIR)
        self._swap(x, y, z, CASE[0], {"facing": facing, **CASE[1]}, CASE[2] | {"components": {"apoc_raid:loot": {"base": self.worth}}})

    def foe(self, x: int, z: int, y: int = 0, least: int = 1, most: int = 2, radius: int = 3) -> None:
        """Somebody is about there, asleep, from when they come in."""
        for up in (0, 1):                                                # a processor only gets to what is drawn
            assert self.get(x, y + up, z)[0] in (AIR, kit.VOID), f"somebody in {self.get(x, y + up, z)[0]} at {(x, y + up, z)}"
            self.set(x, y + up, z, AIR)
        self._swap(x, y, z, "apoc_raid:spawn_marker", {}, {"count": [least, most], "radius": radius, "reach": 128, "pool": "apoc_instance:dream"})
        self.markers.append({"at": (x, y + 1, z), "plan": (x, y, z)})

    def within(self, x0: int, z0: int, least: int = 1, most: int = 2) -> None:
        """The same in the house there: on one of its floors that one gets to."""
        self.asked = [*getattr(self, "asked", ()), (x0, z0, least, most)]

    def box(self, x: int, z: int, way: str) -> None:
        """A box of the power, that looks {@code way}: on a wall of its own in the water, its transformer by it, a red light over it that burns whatever else does."""
        o = 1 if way == "south" else -1                                 # from the wall to who stands before it
        for a in range(-3, 4):
            for b in range(-1, 3): self.set(x + a, -1, z + o * b, CONCRETE)
        for a in range(-1, 3): self.fill(x + a, 0, z, x + a, 2, z, F + "town_block_wall")
        self.set(x, 1, z + o, F + "electric_breaker", {"facing": way, "state": "off", "waterlogged": "false"})
        self.thing("switchgear_cabinet", x + 1, 0, z + o, way)
        self.thing("transformer_unit", x - 3, 0, z, way)
        self.set(x, 3, z, F + "town_block_wall"), self.set(x, 3, z + o, F + "emergency_beacon", {"facing": way, "state": "on", "waterlogged": "false"})
        self.boxes.append(f"box_{len(self.boxes) + 1}")
        self.mark(x, 0, z + o, f"{self.boxes[-1]} {way}")

    def asks(self) -> None:
        """A way on foot, from the platform, to all there is to search and to everybody; and out again from wherever one gets."""
        feet = Feet(self)
        # What is not drawn at the foot of it is water, and one walks there.
        bare = [at for at, cell in self.cells.items() if at[1] == 0 and cell[0] == kit.VOID]
        reeds = {at: cell for at, cell in self.cells.items() if cell[0] == F + "dead_reeds"}         # one goes through them
        for at in bare: self.cells[at] = ("minecraft:mud", {}, None)
        for at in reeds: self.cells[at] = (AIR, {}, None)
        walked, stuck = feet.walk([(MID, self.on + 3, 1)])
        _, stuck = feet.walk([(MID, self.on + 3, 1)], up=1.2, down=64)
        for x0, z0, least, most in getattr(self, "asked", ()):
            free = [(x, z, round(h)) for x in range(x0 + 3, x0 + 13) for z in range(z0 + 3, z0 + 13) for h in walked.get((x, z), ())
                    if 1 <= h <= 8 and abs(h - round(h)) < .01 and all(self.cells[(x, round(h) + up, z)][0] in (AIR, kit.VOID) for up in (0, 1))]
            assert free, f"nowhere for anybody in the house at {(x0, z0)}"
            x, z, h = free[int(len(free) * roll(dice(17, x0, 0, z0)))]
            self.foe(x, z, h - 1, least, most)
        for at in bare: self.cells[at] = (kit.VOID, {}, None)
        self.cells.update(reeds)
        near = lambda x, y, z, far: any(abs(h - y) <= 1.6 for a in range(-far, far + 1) for b in range(-far, far + 1) if abs(a) + abs(b) <= far for h in walked.get((x + a, z + b), ()))
        wrong = [f"no way to {name} at {at}" for at, (name, props, _) in self.cells.items() if is_searchable_container(name, props) and not near(*at, 2)]
        wrong += [f"no way to what raid puts at {at}" for at, name, _, _ in self.swaps if "loot" in name and not near(*at, 2)]
        wrong += [f"no way to the marker at {m['plan']}" for m in self.markers if not near(*m["at"], 1)]
        wrong += [f"one falls in at {at} and does not get out" for at in sorted(stuck)]
        assert not wrong, "\n  ".join([f"{len(wrong)} wrong:", *wrong[:20]])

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
    w.thing("tram_stop_board", 94, 1, p + 1, "north", variant="4")
    w.mark(126, 1, p + 2, "lost north")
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
    for x, z in ((66, 36), (84, 34), (104, 37), (122, 33), (142, 38), (56, 82), (78, 84), (98, 80), (140, 81), (162, 84)): w.within(x, z)
    for x, z in ((70, 56), (134, 53), (116, 82), (156, 78)): w.foe(x, z, 0, 1, 1)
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
    w.thing("tram_stop_board", 97, 1, p + 1, "north", variant="5")
    w.mark(120, 1, p + 2, "lost north")
    w.worth = 25
    w.case(124, 1, p + 2, "north"), w.case(110, 1, p + 3, "west")
    w.thing("drink_machine_blue", 127, 1, p + 3, "north")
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
    hx, hz = cx + 7, cz - 2                                             # a little shrine before the tree, its box, and what somebody brought there
    top = w.floor(hx, hz)
    w.set(hx, top + 1, hz, F + "offering_box", {"facing": "north"}), w.case(cx - 5, w.floor(cx - 5, cz - 3) + 1, cz - 3, "east")
    # Boats that lie where the water has left them, and what is in them.
    for bx, bz, way in ((74, 30, "east"), (168, 104, "south"), (186, 42, "west")):
        w.thing("fishing_skiff_wreck", bx, 0, bz, way, over=True)
        w.set(bx - 1, 0, bz, F + "fishing_net_pile", {"facing": "north"}), w.case(bx, 0, bz - 1, "north")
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
                    w.set(a, y, b, "minecraft:waxed_copper_bulb", {"lit": "false", "powered": "false"})
                else: w.set(a, y, b, "minecraft:gray_stained_glass")
    w.fill(x + 2, low - 3, z + 2, x + 4, low - 1, z + 4, F + worn)
    for k in range(3): w.set(x + wide - 3, low - 1 - k, z + deep - 3, "minecraft:iron_bars")


def hanging() -> Station:
    """Under the town that hangs: overhead there is another, the wrong way up, and its windows look down."""
    w = Station(132, 61, 76, 7)
    w.lit, w.worth = False, 20
    w.line(90, 134)
    p = w.on + 3
    w.thing("tram_shelter", 104, 1, p + 1, "north", lit="false")
    w.thing("tram_stop_board", 96, 1, p + 1, "north", variant="3")
    for x in (93, 101, 119, 131): w.lamp(x, p + 2)
    w.set(119, 4, p + 2, F + "platform_lamp", {"facing": "north", "lit": "true"})      # one that has gone on burning
    w.mark(121, 1, p + 2, "lost north")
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
    w.box(56, 46, "south"), w.box(168, 50, "south"), w.box(126, 112, "north")
    for x, z in ((78, 30), (140, 26), (70, 88), (132, 90)): w.within(x, z)
    for x, z in ((60, 54), (164, 56), (122, 104), (112, 84)): w.foe(x, z, 0, 1, 1)
    for x in range(40, 196, 24): w.pole(x, 52), w.pole(x + 11, 80)
    return w


# What is to be done at each, what o'clock it is there, what its contents are worth beside others (raid's loot_value), what is left behind once it is done.
STATIONS = {
    "sunken": (sunken, {"fight": "clear", "hour": 18000}, .8, (25, 5)),
    "offing": (offing, {"fight": "hold", "seconds": 100, "hour": 13100}, 1.0, (30, 5)),
    "hanging": (hanging, {"fight": "relight", "hour": 22350}, 1.0, (30, 5)),
}
OURS = {"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_facility"}]}      # of its blocks: without it there is none


def made(name: str) -> tuple[Station, dict[str, dict]]:
    draw, says, _, (base, more) = STATIONS[name]
    w = draw()
    w.asks()
    for at, (block, props, nbt) in list(w.cells.items()):
        if nbt is None and is_searchable_container(block, props): w.cells[at] = (block, props, loot_marks(base=w.worth))
    rails = {"platform": "right", "before": 100, "after": 100}
    files = {
        f"worldgen/template_pool/line/{name}.json": {"fallback": "minecraft:empty", "elements": [{"weight": 1, "element": {
            "element_type": "minecraft:single_pool_element", "location": f"apoc_instance:line/{name}", "projection": "rigid", "processors": f"apoc_instance:line/{name}" if w.swaps else "minecraft:empty"}}]},
        f"apoc_instance/instance/line_{name}.json": {"name": {"translate": f"apoc_instance.instance.line_{name}"}, "building": f"apoc_instance:line/{name}", "setting": "dream", "tier": 1, "most_players": 64, "gate": "gate", "empty_minutes": 5},
        f"apoc_instance/station/{name}.json": {"instance": f"apoc_instance:line_{name}", "on": {"at": "on", **rails}, "back": {"at": "back", **rails}, **says, **({"boxes": w.boxes} if w.boxes else {}),
                                               "lost": {"at": "lost", "block": {"Name": CASE[0], "Properties": {"facing": "north", **CASE[1]}}, "nbt": CASE[2], "base": base, "more": more}, "air": f"apoc_instance:dream_{name}"},
    }
    if w.swaps: files[f"worldgen/processor_list/line/{name}.json"] = w.processors()
    return w, files


def main() -> None:
    check = "--check" in sys.argv[1:]
    names = [a for a in sys.argv[1:] if a != "--check"] or list(STATIONS)
    with ProcessPoolExecutor(3) as all_: drawn = dict(zip(names, all_.map(made, names)))
    stale = []
    def put(at: Path, text: str) -> None:
        if at.exists() and at.read_text(encoding="utf-8") == text: return
        stale.append(at)
        if not check: at.parent.mkdir(parents=True, exist_ok=True), at.write_text(text, encoding="utf-8", newline="\n")
    for name, (w, files) in drawn.items():
        at = DATA / f"structure/line/{name}.nbt"
        new = at.with_suffix(".new")
        w.write_nbt(new)
        if at.exists() and gzip.decompress(at.read_bytes()) == gzip.decompress(new.read_bytes()): new.unlink()
        else:
            stale.append(at)
            new.unlink() if check else new.replace(at)
        for path, doc in files.items(): put(DATA / path, json.dumps(OURS | doc, indent=2, ensure_ascii=False) + "\n")
        finds = sum(is_searchable_container(c[0], c[1]) for c in w.cells.values()) + sum("loot" in s[1] for s in w.swaps)
        print(f"{name}: {(w.w, w.top - w.low + 1, w.d)}, {sum(c[0] != kit.VOID for c in w.cells.values())} blocks, {finds} to search, {len(w.markers)} markers")
    put(DATA / "apoc_raid/loot_value/line.json", json.dumps({"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": "apoc_raid"}], "structures": {
        f"apoc_instance:line_{name}": {"value": value, "theme": "apoc_raid:civil"} for name, (_, _, value, _) in STATIONS.items()}}, indent=2) + "\n")
    assert not check or not stale, "not what build_dream.py writes: " + ", ".join(map(str, stale))
    print(len(stale), "files written")


if __name__ == "__main__":
    main()
