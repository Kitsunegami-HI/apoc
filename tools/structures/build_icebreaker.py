"""Generate the icebreaker Yukishiro (icebreaker, 176x63x69, nine pieces; afloat in the frozen seas, apoc_facility:sea).

She is atomic, 156 long and 29 wide, and lies fast in the ice since the winter it began. Of her two reactors amidships the port one boiled dry: they threw its
hatch open, and all hands went down on the ice to saw blocks and tip them in. Those who could walk left with two of the boats. Seven stayed. One after
another kept the intake clear, under the ice, while another pumped him air, and set a flag for each turn done. The last of them let the sea in from below.
Nothing of this is written anywhere; nor is anybody told what broke, or where he went.

Two rules, to be seen after some minutes: on her deck, where no snow lies, the dose reaches (icebreaker_lines.SOURCE; a grating bears no snow, so she is decked with it
there); and she flares every four minutes. What is broken is the port plant and what it did, nothing else: the rest was laid up by people who had time.

Her outside, her decks with their walls, stairs, doors, windows and locked rooms, the waist with the reactor hall and what is under it are here and in
icebreaker_rooms.py; the rooms of the house in icebreaker_house.py, those below and aft in icebreaker_below.py. The waist is in functions of its own (``waist_``), and
in the third tile. What is left of her once the reactor has blown up is icebreaker_torn.py's: two templates beside her own, of the cells that are another then.

X -12..163, Y -11..51 (Y=0 is the layer of the sea ice), Z -38..30; see icebreaker_lines.py. Icebergs that stand where the template writes the sea's top layer are
cleared away by the structure type (``clear``), above and below.
"""
from __future__ import annotations

from collections import deque
import json
import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import icebreaker_below as below  # noqa: E402
import icebreaker_house as house  # noqa: E402
import icebreaker_lines as L  # noqa: E402
import icebreaker_rooms as R  # noqa: E402
import icebreaker_torn as torn  # noqa: E402
from icebreaker_rooms import A, AIR, CLEAR, DRIFT, GRATING, HOT_STONE, HULL, IVORY, LATTICE, NEXT, PLATE, RED, TANK, TRUSS, VOID, WALL, WATER, YELLOW, Yard, dice, noise  # noqa: E402
from jigsaw_writer import _write_sparse_nbt, export_jigsaw_tiles  # noqa: E402
from nbt_writer import FULL_CUBE_BLOCKS, OPP, ROOT, StructureBuilder, big, collides, loot_marks, nbt_compound, nbt_int, nbt_list, nbt_string  # noqa: E402
from room_kit import walk  # noqa: E402
from sea_kit import assert_all_in_reach, assert_tight  # noqa: E402

SEA, SHORE, THIN, HEAP = "minecraft:ice", A + "shore_ice", A + "thin_ice", A + "snow_ground"
CHAIN, POST = "minecraft:chain", A + "steel_post"
OUT = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}


# ------------------------------------------------------------------------------------------------------------------ hull and foredeck

def hull(w: Yard, ins: set) -> None:
    for x, y, z in ins:
        w.set(x, y, z, PLATE if y == L.sheer(x) else HULL)
    for y in range(0, 11):                                      # the stem post: from ahead one sees an edge
        w.set(int(L.stem(y)) - 1 if y < 10 else 0, y, 0, HULL)


def rail_line(ins: set) -> set[tuple[int, int]]:
    """The outermost blocks of her deck."""
    top = {(x, z) for x, y, z in ins if y == L.sheer(x)}
    return {(x, z) for x, z in top if any((x + a, z + b) not in top for a, b in NEXT)}


def foredeck(w: Yard, ins: set) -> None:
    for x, z in rail_line(ins):
        if x <= 37 and not (z > 0 and x in L.GAP):
            for h in range(L.sheer(x) + 1, (13 if x <= 8 else 12 if x <= 18 else 11 if x <= 28 else 10) + 1):
                w.set(x, h, z, HULL)
    for z in range(-2, 3):
        w.put("steel_stairs", 11, 10, z, "west", half="bottom", shape="straight")
        w.put("steel_stairs", 23, 9, z, "west", half="bottom", shape="straight")
    for z in range(-8, 9):                                      # the breakwater
        w.fill(17 + abs(z) // 3, 10, z, 17 + abs(z) // 3, 11 if abs(z) < 7 else 10, z, HULL)
    for z in (-3, 3):                                           # the windlasses
        w.fill(7, 11, z, 9, 11, z, TANK)
        w.put("dock_cargo_winch", 6, 11, z, "west")
        w.put("dock_cargo_winch", 10, 11, z, "east")
    for x, y, z in ((3, 11, -1), (3, 11, 1), (14, 10, -6), (14, 10, 6)):
        w.put("mooring_bollard", x, y, z, "north")
    for x, y, z in ((13, 10, 3), (15, 10, -4), (24, 9, -8), (33, 9, 9), (36, 9, -11)):
        w.put("coiled_mooring_rope", x, y, z, "north")
    # The hold's hatch, its cover on, and a derrick to each side of it, laid down.
    w.fill(25, 9, -5, 35, 9, 5, WALL)
    w.fill(25, 10, -5, 35, 10, 5, TANK)
    for z in (-8, 8):
        w.fill(30, 9, z, 30, 14, z, YELLOW)
        w.fill(22 if z < 0 else 23, 14, z, 29, 14, z, TRUSS)
        w.put("chain_hoist", 24, 13, z, "west")
        w.put("roof_vent", 26, 9, z + (1 if z > 0 else -1), "north")
    for y, z in ((9, 6), (9, 7), (10, 6)):
        w.put("crate_stack", 36, y, z, "west")


def stern(w: Yard, ins: set) -> None:
    """A notch for the bow of a ship in tow; half a pilot ladder hangs in it, its foot three blocks off the ice."""
    for x, z in rail_line(ins):
        if x >= 150 and abs(z) > 2:
            w.set(x, 9, z, HULL)
        elif 112 < x < 150:
            w.railing(x, 9, z, "south" if z < 0 else "north")
    for y in range(1, 10):
        for x in range(152, 156):
            for z in range(-2, 3):
                if x - 152 >= abs(z) - 1:
                    w.set(x, y, z, VOID)
    for z in range(-3, 4):
        for x in range(150, 156):
            if z != 0 and w.at(x, 8, z) != VOID and any(w.at(x + a, 8, z + b) == VOID for a, b in ((1, 0), (0, 1), (0, -1))):
                w.set(x, 9, z, HULL)
    for y in range(4, 9):
        w.put("minecraft:ladder", 152, y, 0, "east")
    for x, z in ((148, -9), (148, 9), (139, -11), (139, 11)):
        w.put("mooring_bollard", x, 9, z, "north")
    for x, z in ((147, -7), (141, 9), (137, -8)):
        w.put("coiled_mooring_rope", x, 9, z, "north")
    for z in (-3, 3):
        w.put("dock_cargo_winch", 145, 9, z, "east")


# ----------------------------------------------------------------------------------------------------------- the house and the after house

WALKED = {16}                                                   # only on this roof one walks round her: a grey edge there, red everywhere else
LONG_WINDOWS = {"大食堂", "图书廊", "冰情观测室"}
# How far apart the portholes of a room are, if not four blocks.
APART = {"厨房": 5, "更衣室": 6, "行李间": 7, "洗手间": 9, "手术室": 5, "录像室": 9, "病房": 3, "药房（连诊室）": 6, "通信室": 5, "风机室": 99, "机修间（连吊索库）": 5, "机库": 6, "船长室": 3}


def storeys(w: Yard) -> None:
    """Solid, storey by storey, her outer walls red (the bridge's ivory), and the rooms cut out of that."""
    for key, x0, x1, half, floor, roof in L.HOUSE + L.AFT:
        outer = IVORY if key == "B" else RED
        w.fill(x0, floor + 1, -half, x1, roof - 1, half, outer)
        w.fill(x0 + 1, floor + 1, -half + 1, x1 - 1, roof - 1, half - 1, IVORY)
        w.fill(x0, roof, -half, x1, roof, half, PLATE if roof in WALKED else outer)
        w.fill(x0 + 1, roof, -half + 1, x1 - 1, roof, half - 1, PLATE)
    R.cut_house(w, L.HOUSE + L.AFT)


def outer_doors(w: Yard) -> None:
    for key, x0, x1, half, floor, _ in L.HOUSE + L.AFT:
        for x, z, kind in R.DECK[key]["doors"]:
            if x0 <= x <= x1 and (x in (x0, x1) or abs(z) == half) and kind == "door":
                w.place_door(x, floor + 1, z, A + "ship_door", "west" if x == x0 else "east" if x == x1 else "north" if z < 0 else "south")


def window(w: Yard, x: int, y: int, z: int, out: str) -> None:
    """A porthole in the wall whose outside is to ``out``: it faces into the room. Four in ten have their lids down: she was laid up."""
    if w.at(x, y, z) in (RED, IVORY):
        w.put("porthole", x, y, z, OPP[out], lid="shut" if dice(x, y, z, 3).random() < 0.4 else "open")


def ribbon(w: Yard, cells, out: str) -> None:
    for x, y, z in cells:
        w.put("window_ribbon", x, y, z, out, condition="whole")


def windows(w: Yard) -> None:
    """By room: portholes, as many as it wants, or a long row of panes. The bridge has two rows all round."""
    for key, x0, x1, half, floor, _ in L.HOUSE[:-1] + L.AFT:
        y = floor + 2
        for name, a, b, c, e, kind, _ in R.DECK[key]["rooms"]:
            if not name or kind == "way" or a < x0 or b > x1:
                continue
            gap, r = APART.get(name, 4), dice(a, floor, c, 11)
            for z, out in ((-half, "north"), (half, "south")):
                if not (c <= -half + 3 if z < 0 else e >= half - 3):
                    continue
                if name in LONG_WINDOWS:
                    ribbon(w, [(x, y, z) for x in range(a + 1, b) if (x - a) % 7], out)
                    continue
                x = a + 1 + r.randrange(2)
                while x <= b - 1:
                    window(w, x, y, z, out)
                    x += gap + r.randrange(-1, 2)
            for x, out in ((x0, "west"), (x1, "east")):
                if not (a <= x0 + 2 if x == x0 else b >= x1 - 2):
                    continue
                if name in LONG_WINDOWS and x == x0:
                    ribbon(w, [(x, y, z) for z in range(c + 1, e) if (z - c) % 7], out)
                    continue
                z = max(c, -half + 1) + 1 + r.randrange(2)
                while z <= min(e, half - 1) - 1:
                    window(w, x, y, z, out)
                    z += gap + r.randrange(-1, 2)
    ribbon(w, [(39, y, z) for z in range(-14, 15) if z % 5 for y in (30, 31)], "west")
    for side, out in ((-1, "north"), (1, "south")):
        ribbon(w, [(x, y, side * 15) for x in range(41, 46) for y in (30, 31)], out)
        for x in (49, 52, 55, 58):
            window(w, x, 31, side * 11, out)
    for z in (-7, -4):
        window(w, 60, 31, z, "east")
    # The captain's cabin has two layers of steel behind its portholes: their lids are down.
    for x in range(40, 51):
        if w.at(x, 26, -11) == A + "porthole":
            w.put("porthole", x, 26, -11, "south", lid="shut")


def bridge(w: Yard) -> None:
    """Her wings stand out over the ice, on brackets."""
    w.fill(39, 28, -11, 60, 28, 11, IVORY)
    w.fill(38, 28, -15, 46, 28, 15, IVORY)
    w.fill(40, 28, -14, 45, 28, 14, PLATE)
    w.fill(40, 28, -10, 59, 28, 10, PLATE)
    w.fill(38, 33, -15, 46, 33, 15, IVORY)
    for s in (-1, 1):
        lo, hi = sorted((s * 11, s * 15))
        w.fill(39, 29, lo, 46, 32, hi, IVORY)
        lo, hi = sorted((s * 10, s * 14))
        w.clear_air(40, 29, lo, 45, 32, hi)
        for x in (40, 45):
            for k in range(4):
                for z in range(12, 15 - k):
                    w.set(x, 27 - k, s * z, RED)


def terraces(w: Yard) -> None:
    """Railings round every roof one gets to, and the way down behind the bridge, ladder by ladder, with the waist before one's eyes."""
    for y, x0, x1, half in ((17, 39, 76, 14), (21, 70, 73, 11), (25, 61, 69, 11), (34, 38, 60, 11)):
        for x in range(x0, x1 + 1):
            for z, facing in ((-half, "south"), (half, "north")):
                w.railing(x, y, z, facing)
        for z in range(-half + 1, half):
            w.railing(x1, y, z, "west")
    w.fill(61, 28, 7, 61, 28, 11, PLATE)
    for z in range(8, 12):
        w.railing(61, 29, z, "west")
    for x, z, y0, y1 in ((61, 7, 25, 28), (70, 9, 21, 24), (74, 9, 17, 20), (77, 9, 9, 16)):
        for y in range(y0, y1 + 1):
            w.put("caged_ladder", x, y, z, "east")
        w.set(x - 1, y1 + 1, z, VOID)


def tower(w: Yard) -> None:
    """The vent tower with the crow's nest, her mast on it; radar and aerials on the bridge; the after mast."""
    x0, x1, z0, z1, y0, y1 = L.TOWER
    w.fill(x0, y0 + 1, z0, x1, y1 - 1, z1, IVORY)
    for y in (36, 37, 38):
        for z in range(z0 + 1, z1):
            w.put("vent_grate", x0, y, z, "west")
            w.put("vent_grate", x1, y, z, "east")
        for x in range(x0 + 1, x1):
            w.put("vent_grate", x, y, z0, "north")
            w.put("vent_grate", x, y, z1, "south")
    for y in (26, 27):
        for z in (-1, 0, 1):
            w.put("vent_grate", x1, y, z, "east")
    w.fill(x0 - 1, y1, z0 - 1, x1 + 1, y1, z1 + 1, PLATE)
    for x in range(x0 - 1, x1 + 2):
        for z in range(z0 - 1, z1 + 2):
            if x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1):
                w.railing(x, y1 + 1, z, "south" if z == z0 - 1 else "north" if z == z1 + 1 else "east" if x == x0 - 1 else "west")
    for y in range(y0 + 1, y1 + 1):
        w.put("caged_ladder", x1 + 1, y, -2, "east")
    w.set(x1 + 1, y1 + 1, -2, VOID)
    w.fill(63, 41, -1, 65, 44, 1, IVORY)
    w.fill(63, 45, -1, 65, 45, 1, PLATE)
    w.fill(64, 45, 0, 64, 50, 0, POST, {"axis": "y"})
    w.fill(64, 46, -5, 64, 46, 5, TANK)
    w.fill(64, 48, -3, 64, 48, 3, TANK)
    w.put("comms_antenna", 64, 51, 0, "west")
    for z in (-5, 5):
        w.put("comms_antenna", 64, 47, z, "west")
    w.fill(47, 34, -1, 49, 35, 1, IVORY)                        # the radar
    w.set(48, 36, 0, IVORY)
    w.fill(48, 37, -3, 48, 37, 3, TANK)
    w.fill(55, 34, -8, 57, 35, -6, IVORY)
    w.put("comms_antenna", 56, 36, -7, "west")
    w.put("satellite_dish", 56, 34, 6, "south")
    w.put("roof_vent", 52, 34, 4, "north")
    w.fill(120, 19, 1, 122, 22, 3, IVORY)                       # aft: one stout pole, two yards on it
    w.fill(121, 23, 2, 121, 30, 2, TANK)
    for y, a, b in ((26, -1, 5), (29, 0, 4)):
        w.fill(121, y, a, 121, y, b, POST, {"axis": "z"})
        w.set(121, y, 2, TANK)
    w.put("comms_antenna", 121, 31, 2, "west")
    w.fill(115, 19, -5, 118, 21, -3, IVORY)
    w.fill(115, 22, -5, 118, 22, -3, PLATE)
    w.put("exhaust_fan", 119, 20, -4, "east", state="off")


def fittings(w: Yard) -> None:
    """What hangs on her walls outside, each where somebody would have wanted it."""
    def on(name: str, x: int, y: int, z: int, facing: str, **props) -> None:
        dx, dz = OUT[facing]
        assert w.at(x - dx, y, z - dz) in FULL_CUBE_BLOCKS, f"{name} at {(x, y, z)} hangs from {w.at(x - dx, y, z - dz)}"
        assert w.free(x, y, z), f"{name} at {(x, y, z)}: {w.at(x, y, z)} is there"
        w.put(name, x, y, z, facing, **props)
    for x, y, z, facing in ((37, 10, -4, "west"), (37, 10, 13, "west"), (77, 10, -1, "east"), (111, 10, 3, "west"), (134, 10, 7, "east"), (48, 17, -12, "north"), (70, 17, -12, "north"),
                            (52, 17, 12, "south"), (70, 17, 12, "south")):
        on("life_ring_cabinet", x, y, z, facing)
    for x, y, z, facing in ((37, 11, 3, "west"), (37, 11, 10, "west"), (77, 11, 4, "east"), (77, 15, -8, "east"), (111, 11, 9, "west"), (111, 14, -4, "west"), (134, 10, -6, "east"),
                            (74, 18, -5, "east"), (74, 18, 6, "east"), (70, 22, 5, "east")):
        on("wall_vent", x, y, z, facing)
    for x, y, z, facing in ((37, 15, 1, "west"), (77, 15, 2, "east"), (111, 14, 4, "west"), (61, 27, -4, "east")):
        on("broadcast_speaker", x, y, z, facing, state="off")
    for x, y, z, facing in ((77, 10, -2, "east"), (134, 10, 5, "east")):
        on("fire_extinguisher", x, y, z, facing)
    for x, y, z, facing in ((77, 11, -3, "east"), (111, 11, -6, "west"), (134, 16, -7, "east")):
        on("port_warning_strobe", x, y, z, facing, state="off")
    for z in (-14, 14):                                         # one on each wing
        w.put("searchlight", 42, 34, z, "west", state="off")
    for x, y, z in ((71, 21, -8), (71, 21, 7), (64, 25, 9), (64, 25, -9)):
        w.put("roof_vent", x, y, z, "north")
    # At both ends of the hot deck the sign that hung there anyway.
    on("military_sign", 77, 10, -5, "east", symbol="radiation")
    on("military_sign", 111, 10, -5, "west", symbol="radiation")


def boats(w: Yard) -> None:
    """Two are left, to port. To starboard the davits are swung out and the falls hang down to the ice: that way they went."""
    for x in (43, 63):
        for xx in (x - 1, x + 5):
            w.fill(xx, 17, 12, xx, 20, 12, POST, {"axis": "y"})
            w.fill(xx, 21, 12, xx, 21, 14, POST, {"axis": "z"})
        big(w, "lifeboat", x, 17, 14, "west", over=True, variant="0", waterlogged="false")
    for x in (42, 46, 67, 71):
        w.fill(x, 17, -12, x, 20, -12, POST, {"axis": "y"})
        w.fill(x, 21, -17, x, 21, -12, POST, {"axis": "z"})
        w.fill(x, 3 if x < 60 else 6, -17, x, 20, -17, CHAIN, {"axis": "y"})


def pad(w: Yard) -> set[tuple[int, int]]:
    """The helicopter deck on its posts, over the mooring deck; the hangar stands open to it."""
    x0, x1, half, y = L.PAD
    cells = {(x, z) for x in range(x0, x1 + 1) for z in range(-half, half + 1) if abs(z) <= half - max(0, x - (x1 - 6)) * 0.75}
    for x, z in cells:
        r = math.hypot(x - L.CALL[0], z)
        letter = abs(z) in (3, 4) and abs(x - L.CALL[0]) <= 5 or abs(x - L.CALL[0]) <= 1 and abs(z) <= 4
        w.set(x, y, z, YELLOW if 8.6 <= r < 10.2 or letter else PLATE)
    for x, z in ((136, -11), (136, 11), (143, -12), (143, 12), (150, -8), (150, 8), (140, -6), (140, 6), (147, 0)):
        w.fill(x, 9, z, x, 11, z, POST, {"axis": "y"})
    for x, z in cells:
        if x > x0 and any((x + a, z + b) not in cells for a, b in ((1, 0), (0, 1), (0, -1))):
            w.set(x, 11, z, WALL)
    w.clear_air(133, 13, -5, 133, 17, 5)
    for z in (-6, 6):
        w.fill(133, 13, z, 133, 17, z, YELLOW)
    return cells


def names(w: Yard) -> None:
    """On both bows, and on the port quarter of her stern. Each is told by its lower left cell as the name itself looks out: the last letter's end."""
    side = L.half(30, 6) + 1
    big(w, "ship_name_large", 28, 6, -side, "north")
    big(w, "ship_name_large", 35, 6, side, "south")
    big(w, "ship_name_large", 156, 6, 3, "east")


# --------------------------------------------------------------------------------------------- the waist: all of it in functions that say so

def disc(cx: int, cz: int, r: float = 3.7) -> list[tuple[int, int, float]]:
    return [(x, z, math.hypot(x - cx, z - cz)) for x in range(cx - 3, cx + 4) for z in range(cz - 3, cz + 4) if math.hypot(x - cx, z - cz) <= r]


def tubes(w: Yard, x: int, y: int, z: int, high: int) -> None:
    w.fill(x, y, z, x, y + high - 1, z, A + "pipe_large", {"axis": "y"})


def point(p):
    return nbt_list(6, [float(v) for v in p])


def points(ps):
    return nbt_list(9, [point(p) for p in ps])


def reactor():
    """What the source has to know to blow up (dev.apoc.facility.reactor.ReactorData), from its own block: the bundle one can push, its head first; her horns; from where
    the blast is seen, over the deck and before her port side; the templates of what is left, both from the same corner; from where the lid flies to where."""
    def there(x: float, y: float, z: float):
        return point((x - L.SOURCE[0], y - L.SOURCE[1], z - L.SOURCE[2]))
    x, z, lo, hi = L.STUCK
    return nbt_compound({
        "stuck": nbt_list(9, [there(x, y, z) for y in range(hi, lo - 1, -1)]), "horns": nbt_list(9, [there(*at) for at in L.HORNS]),
        "seen": nbt_list(9, [there(94, 13, 5), there(94, 24, 5), there(94, 4, 18)]),
        "torn": nbt_string(A + "icebreaker/torn"), "lid": nbt_string(A + "icebreaker/torn_lid"), "corner": there(L.FOOT[0], L.LOW, L.FOOT[2]),
        "lid_from": there(102, 4, 5), "lid_to": there(torn.LID[0], 1, torn.LID[1]), "lid_round": torn.ROUND})


def no_steam(w: Yard, x0: int, x1: int, z0: int, z1: int) -> None:
    """Water over hot stone steams where there is air over it: with shaders that looks like grey stones floating, and in the hall it hid the core. The game's unseen
    block is no air."""
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            name, props, _ = w.get(x, 0, z)                      # a sunken grating and thin ice have water in them, too
            if (name in (WATER, THIN) or props.get("waterlogged") == "true") and w.free(x, 1, z):
                w.set(x, 1, z, "minecraft:light", {"level": "0", "waterlogged": "false"})


def waist_plant(w: Yard) -> None:
    """The reactor hall, X 84..107, Z -9..9: the sea in it up to 0. To starboard the one vessel, shut; to port the other: its lid thrown aft, its wall towards the sea cock
    gone, and what was in it runs over the floor down to that. The source stands in its middle."""
    # Warm from below, so that it does not freeze under the open sky, nor who swims in it.
    w.fill(84, -7, -9, 107, -7, 9, HOT_STONE)
    w.fill(84, -6, -9, 107, 0, 9, WATER)
    cx, cz = L.POTS["starboard"]
    for x, z, _ in disc(cx, cz):
        w.fill(x, -6, z, x, 1, z, TANK)
    for a in (-1, 0, 1):
        for b in (-1, 0, 1):
            tubes(w, cx + a, 2, cz + b, 1 if (a + b) % 2 else 2)
    cx, cz = L.POTS["port"]
    for x, z, r in disc(cx, cz):
        rim = r > 2.6
        torn = rim and x > cx and z <= cz
        for y in range(-6, 1):
            if rim:
                w.set(x, y, z, WATER if torn and y <= -2 else TANK)
            else:
                w.set(x, y, z, LATTICE if L.CORE[0] <= y <= L.CORE[1] - (x > cx) - (x > cx and z < cz) else WATER)
        if rim:                                                 # the grating one walked round it on; aft the lid struck it down into the water
            w.put(GRATING, x, 1, z, "north") if x < cx + 2 else w.sunk(GRATING, x, 0, z, "north")
    for x, z in L.SPILL:
        w.set(x, -6, z, LATTICE)
    w.set(99, -5, 3, LATTICE)
    x, z, lo, hi = L.STUCK
    w.fill(x, lo, z, x, hi, z, LATTICE)
    a, b, c, e = L.FLOOD
    w.fill(a, L.KEEL, c, b, -7, e, WATER)
    w.fill(a, -8, e, a, -7, e, LATTICE)                         # one hangs in the mouth itself
    for x, y in L.LID.items():
        for lx, z, _ in disc(102, 5):
            if lx == x:
                w.set(x, y, z, TANK)
    for a, b, high in ((-1, -1, 2), (-1, 0, 1), (-1, 1, 2), (0, -1, 1), (0, 1, 1), (1, 0, 2), (1, 1, 1)):   # the same tubes as on the other; two of the nine are gone
        tubes(w, 102 + a, L.LID[102 + a] + 1, 5 + b, high)
    w.put("pipe_large", 100, 4, 7, None, axis="x")
    w.put("pipe_large", 98, 0, 8, None, axis="z")
    w.set(*L.SOURCE, A + "radiation_source", {"facing": "north", "waterlogged": "true"}, {
        "id": A + "radiation_source", "radius": float(L.RADIUS), "strength": L.QUIET,
        "flare": nbt_compound({**{k: nbt_int(20 * s) for k, s in L.ROUND.items()}, "strength": L.BRIGHT}),
        "glow": nbt_compound({"pit": point(L.GLOW["pit"]), "wide": L.GLOW["wide"], "high": float(L.GLOW["high"]), "pipes": points(L.GLOW["pipes"]), "hull": points(L.GLOW["hull"])}),
        "reactor": reactor()})
    no_steam(w, 84, 107, -9, 9)
    for x in range(89, 104):
        w.railing(x, 4, -1, "south")
        if x < 92 or x == 101:
            w.railing(x, 4, 1, "north")
    for z in (*range(-9, -1), *range(2, 10)):
        w.railing(88, 4, z, "west")
    for y in range(1, 8):
        w.put("caged_ladder", 107, y, 9, "north")
    w.put("watertight_hatch", 107, 8, 9, "north", half="top", open="false")


def waist_below(w: Yard) -> None:
    """Under her: the diver's stage on its chains, the sea cock's lid on its hinge, and to port the trough in which the plant's cooling water came out."""
    x0, x1, z0, z1, y = L.STAGE
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            w.sunk(GRATING, x, y, z, "north")
    for z in (z0, z1):
        w.sunk(CHAIN, x0, y + 1, z, None, axis="y")
    w.sunk("contraband_case", x1, y + 1, 0, "south", loot_marks(base=26))
    w.set(x1, y + 1, z1, LATTICE)
    w.set(x1, y - 1, z1, LATTICE)
    w.fill(L.FLOOD[1] + 1, -11, L.FLOOD[2], L.FLOOD[1] + 1, -9, L.FLOOD[3], HULL)
    x0, x1, out, floor = L.TROUGH
    for x in range(x0, x1 + 1):
        for z in range(L.half(x, floor) + 1, out + 1):
            w.set(x, floor, z, HOT_STONE)
            w.set(x, floor - 1, z, HULL)
        w.fill(x, floor, out + 1, x, floor + 1, out + 1, WALL)
    for x in (x0 - 1, x1 + 1):
        w.fill(x, floor, L.half(x, floor) + 1, x, floor + 1, out + 1, WALL)


def crane(w: Yard, x: int, z: int, to: int, base: int = 15) -> None:
    """On a post, turned to the bow; a ladder goes up behind it to the cab. What hangs from it is the last net of ice."""
    w.fill(x - 1, 9, z - 1, x + 1, base - 1, z + 1, YELLOW)
    w.fill(x - 2, base, z - 2, x + 3, base, z + 2, PLATE)
    w.fill(x - 2, base + 1, z - 2, x + 1, base + 3, z + 2, YELLOW)
    w.fill(x - 2, base + 4, z - 2, x + 1, base + 4, z + 2, PLATE)
    w.clear_air(x - 1, base + 1, z - 1, x, base + 3, z + 1)
    w.clear_air(x + 1, base + 1, z, x + 1, base + 2, z)
    ribbon(w, [(x - 2, base + 2, z + k) for k in (-1, 0, 1)], "west")
    ribbon(w, [(x - 1, base + 2, z - 2)], "north")
    R.crane_cab(w, x - 1, base + 1, z)
    for y in range(9, base + 1):
        w.put("caged_ladder", x + 2, y, z, "east")
    for zz, facing in ((z - 2, "south"), (z + 2, "north")):
        w.railing(x + 2, base + 1, zz, facing)
        w.railing(x + 3, base + 1, zz, facing)
    w.set(x + 3, base, z, VOID)                                 # the ladder's cage
    for zz in (z - 1, z + 1):
        w.railing(x + 3, base + 1, zz, "west")
    n, root = x - 3 - to, base + 4
    for k in range(n + 1):
        y = root + round(k * 6 / n)
        w.fill(x - 3 - k, y, z, x - 3 - k, y + 1, z, TRUSS)
    w.set(x - 2, root + 1, z, TRUSS)
    w.fill(x + 2, base + 3, z, x + 3, base + 3, z, TANK)
    w.fill(to, 18, z, to, root + 5, z, CHAIN, {"axis": "y"})
    w.fill(to - 1, 15, z - 1, to + 1, 16, z + 1, SHORE)
    w.put("chain_hoist", to, 17, z, "west")
    for k in (-1, 0, 1):
        for y in (15, 16):
            for dx, dz, facing in ((k, -2, "north"), (k, 2, "south"), (-2, k, "west"), (2, k, "east")):
                w.put("cargo_net", to + dx, y, z + dz, facing)


def waist_deck(w: Yard, ins: set) -> None:
    """X 77..111 of the main deck: the hatches, the plank they tipped the ice from, the pile of covers, the crane that held the net and the one that fell, and a stack
    of ice nobody tipped in, from the hatch to the starboard rail: over it, slowly, or round it by the pit."""
    for x, z in rail_line(ins):
        if 77 <= x <= 112 and not (z > 0 and 83 <= x <= 88):
            w.railing(x, 9, z, "south" if z < 0 else "north")
    x0, x1, z0, z1 = L.HATCH["starboard"]
    w.fill(x0, 7, z0, x1, 7, z1, HULL)
    aft = x1
    x0, x1, z0, z1 = L.HATCH["port"]
    w.fill(x0, 7, z0, x1, 8, z1, AIR)
    # Its coaming; on the side to the house they took it away. Aft one of its covers still lies on it.
    w.fill(x0, 9, z0 - 1, aft + 1, 9, z0 - 1, GRATING, {"facing": "north"})
    w.fill(x0, 9, z1 + 1, aft + 1, 9, z1 + 1, GRATING, {"facing": "north"})
    w.fill(x1 + 1, 9, z0, aft + 1, 9, z1, GRATING, {"facing": "north"})
    for x, z in L.PLANK:
        w.put(GRATING, x, 8, z, "east")
    w.fill(104, 9, 11, 110, 9, 13, TANK)                        # the others, dragged aft
    w.fill(105, 10, 11, 110, 10, 13, TANK)
    crane(w, 107, 5, 95)
    # The other: its post bent over the rail, its jib down in the thin ice.
    w.fill(82, 9, 8, 84, 13, 10, YELLOW)
    w.fill(82, 14, 8, 84, 14, 9, PLATE)
    w.fill(82, 13, 11, 84, 14, 12, YELLOW)
    ribbon(w, [(83, 13, 12)], "south")
    for k in range(12):
        x, y, z = round(84 + k * 7 / 12), 13 - k, 12 + k
        w.fill(x, y, z, x + 1, y, z, TRUSS)
        w.fill(x, max(1, y - 1), z, x + 1, max(1, y - 1), z, TRUSS)
    for x in range(94, 100):
        for z in range(-13, -4):
            high = 3 if 95 <= x <= 98 and z <= -6 else 2 if noise(x, z, 3, 8) < 0.62 else 1
            w.fill(x, 9, z, x, 8 + high, z, SHORE)
    for z in (-12, -11):
        for x in (93, 100):
            w.set(x, 9, z, SHORE)
        for x in (94, 99):
            w.set(x, 11, z, VOID)
    for x, z, facing in ((79, -13, "south"), (102, -12, "south"), (110, -12, "west"), (79, 12, "north")):
        w.put("coiled_mooring_rope", x, 9, z, facing)
    w.put("crate_stack", 78, 9, 11, "north")
    w.put("crate_stack", 78, 10, 11, "north")
    w.put("oil_drum", 79, 9, 11, "north")
    w.put("roof_vent", 80, 9, -5, "north")
    w.put("roof_vent", 109, 9, -4, "north")


# ----------------------------------------------------------------------------------------------------------------------- snow on her

def snow(w: Yard) -> None:
    """Where the dose reaches, what lies open to the sky is grating, which bears no snow, with a plate under it where there is a room; everywhere else snow lies
    on her, a little deeper in the lee."""
    tops: dict[tuple[int, int], tuple[int, str]] = {}
    for (x, y, z), (name, _, _) in w.cells.items():
        if name != AIR and 0 <= x <= 156 and y > tops.get((x, z), (-99,))[0]:
            tops[x, z] = (y, name)
    for (x, z), (y, name) in sorted(tops.items()):
        if y < 8 or name in (TRUSS, WATER, SHORE, HEAP, DRIFT) or name not in FULL_CUBE_BLOCKS and name != GRATING:
            continue
        if L.hot((x, y + 1, z)):
            if name in (PLATE, HULL, WALL, TANK) and y <= 11:
                w.put(GRATING, x, y, z, "north")
                if w.at(x, y - 1, z) == AIR:
                    w.set(x, y - 1, z, WALL)
            continue
        if name == GRATING or (x, y, z) == L.CALL:
            continue
        lee = any(not w.free(x + a, y + 1, z + b) for a, b in NEXT)
        w.put(DRIFT, x, y + 1, z, layers=str(1 + int(1.7 * noise(x, z, 6, 23)) + (int(2.6 * noise(x, z, 5, 24)) if lee else 0)))


def swept(w: Yard) -> None:
    """No drift at the head and the foot of a stair, nor before a door: a stride of snow there and one bumps one's head."""
    for (x, y, z), (name, props, _) in list(w.cells.items()):
        if name == A + "steel_stairs" and props["half"] == "bottom":
            dx, dz = OUT[props["facing"]]
            near = ((x - dx, y, z - dz), (x + dx, y + 1, z + dz))
        elif name.endswith("_door") and props.get("half") == "lower":
            near = tuple((x + a, y, z + b) for a, b in NEXT)
        else:
            continue
        for at in near:
            if w.at(*at) == DRIFT:
                w.set(*at, AIR)


def icicles(w: Yard, cells: set[tuple[int, int]]) -> None:
    """Under the bridge's wings and the edge of the helicopter deck; and rust down her port side, where nothing freezes."""
    def hang(x: int, y: int, z: int) -> None:
        if w.free(x, y, z) and w.at(x, y + 1, z) in FULL_CUBE_BLOCKS and not L.hot((x, y, z)):
            w.put("icicles", x, y, z, "north", size=dice(x, y, z, 31).choice(("small", "medium", "large")))
    for x in range(38, 47):
        for z in (-15, 15):
            hang(x, 27, z)
    for x, z in sorted(cells):
        if x > L.PAD[0] and any((x + a, z + b) not in cells for a, b in ((1, 0), (0, 1), (0, -1))) and dice(x, z, 33).random() < 0.7:
            hang(x, 10, z)
    for x in range(80, 109):
        r, z = dice(x, 35), L.half(x, 6) + 1
        for y in range(r.randrange(3, 7), 8) if r.random() < 0.5 else ():
            if w.free(x, y, z) and w.at(x, y, z - 1) == HULL:
                w.put("rust_stain_decal", x, y, z, "south", face="wall")


# --------------------------------------------------------------------------------------------------------------- under water, and the ice

def under_water(w: Yard) -> None:
    """Three screws and the rudder; the intakes: the port one full of ice, the one to starboard scraped bright; and a line to that from the hole."""
    for cx, cz in ((139, -8), (139, 8), (143, 0)):
        for x in range(cx - 8, cx):
            if w.at(x, -6, cz) == VOID:
                w.sunk("pipe_large", x, -6, cz, None, axis="x")
        for y in range(-8, -3):
            for z in range(cz - 2, cz + 3):
                if (abs(y + 6) == abs(z - cz) or y == -6 or z == cz) and w.at(cx, y, z) == VOID:
                    w.set(cx, y, z, TANK)
    for y in range(-7, 1):
        for x in range(146, 150):
            if w.at(x, y, 0) == VOID:
                w.set(x, y, 0, HULL)
    for x in range(117, 122):
        for y in (-4, -3):
            s = L.half(x, y)
            if x in (117, 121):
                w.set(x, y, -s - 1, WALL)
                w.set(x, y, s + 1, WALL)
            else:
                w.sunk("rusted_iron_grate", x, y, -s - 1)
                w.set(x, y, s + 1, "minecraft:packed_ice")
    # It hangs slack from beside the hole, and is made fast at the grate.
    s = -L.half(118, -3) - 1
    z = L.HOLE[2] + 2
    for k in range(s - z):
        w.sunk("steel_cable", 117, -2 - (0 if k in (0, s - z - 1) else 1), z + k, "north" if k < 1 else "south", height="0", rise="8" if k in (0, s - z - 1) else "0")


def off_hull(x: int, z: int) -> float:
    """How far from her side at the waterline."""
    b = L.half(min(155, x), 0) if x >= 10 else -1
    return abs(z) - b if b >= 0 and x <= 155 else math.hypot(max(0, 10 - x, x - 155), max(0, abs(z) - 4))


def hers(x: int, z: int) -> bool:
    """Whether the ice there is hers: what is round her, where they worked, the warm side, the lane. The rest of the template's square is left to the sea."""
    x0, x1, z0, z1 = L.FOOT
    if not (x0 <= x <= x1 and z0 <= z <= z1):
        return False
    n = noise(x, z, 8, 71) - 0.5
    near = off_hull(x, z) < 12 + 9 * n
    work = z < 0 and 44 + 8 * n < x < 147 + 8 * n and (z > -36 + 8 * n or any(abs(x - a) + abs(z - b) < 5 for a, b in L.PANES))
    warm = z > 0 and math.hypot(x - L.SOURCE[0], z - L.SOURCE[2]) < 26 + 5 * n
    lane = x > 150 and abs(z) < 21 + 4 * n
    return near or work or warm or lane or z > 0 and abs(x - 102) < 6 + 2 * n


def ice(w: Yard, ins: set) -> None:
    """The layer at 0. What grew by itself is blue; what they walked and cut on, and what she pushed up, is white: both hold. On the warm side there is water, then
    thin ice, then clear; and astern the lane she came by."""
    x0, x1, out, _ = L.TROUGH
    for x in range(L.FOOT[0], L.FOOT[1] + 1):
        for z in range(L.FOOT[2], L.FOOT[3] + 1):
            if (x, 0, z) in ins or w.at(x, 0, z) != VOID or not hers(x, z):
                continue
            n, o = noise(x, z) - 0.5, off_hull(x, z)
            kind = SEA
            if o < 5 + n * 9 or -34 < z < 0 and 80 < x < 142 and noise(x, z, 4, 41) + noise(x, z, 13, 42) > 1.14:
                kind = SHORE
            if z > 0:
                d = L.far((x, 1, z)) + n * 2.2
                t0, t1, far = L.TONGUE
                if d < 20.5 or t0 + n * 2 <= x <= t1 + n * 2 and z <= far + n * 3:
                    kind = CLEAR
                if d < 18.6:
                    kind = THIN
                if x0 <= x <= x1 and L.half(x, 0) < z <= out - (n > 0.1):
                    kind = WATER
            if x > 150 and abs(z) <= 14 + (noise(x, 0 if z > 0 else 99, 5, 3) - 0.5) * 3 and (x > 155 or o > 0):
                kind = THIN if noise(x, z, 6, 5) < 0.62 else CLEAR
            w.set(x, 0, z, kind, {"cracks": "0"} if kind == THIN else {})
    no_steam(w, x0, x1, 1, out)


def work_on_the_ice(w: Yard) -> None:
    """Where they cut the ice for the pit: squares frozen over again, thin, and ribs of white between them; they left off anywhere. The pump by its hole, a box to sit on, a
    flag for each turn at it, ten to a row, the later the more askew. And six panes of clear ice, a body long."""
    cut = [(88 + c * 3, -23 - r * 3) for r in range(4) for c in range(8) if not (r == 3 and c in (0, 4, 5, 6, 7) or r == 2 and c == 7)]
    for x, z in cut:
        w.fill(x - 1, 0, z - 2, x + 2, 0, z + 1, SHORE)
    for x, z in cut:
        w.fill(x, 0, z - 1, x + 1, 0, z, THIN, {"cracks": "0"})
    a, b, c, e = L.HOLE
    w.fill(a - 1, 0, c - 1, b + 1, 0, e + 1, SHORE)
    w.fill(a, 0, c, b, 0, e, THIN, {"cracks": "2"})
    big(w, "hand_air_pump", 116, 1, -20, "north")
    w.put("crate_stack", 116, 1, -23, "south")
    r = dice(4, 41)
    for k in range(L.FLAGS):
        row, col = divmod(k, 10)
        jog = 1 if row > 5 and r.random() < 0.25 else 0
        w.put("route_flag", 119 + col, 1, -18 - row - jog, r.choice(("west", "north") if row > 4 else ("west",)), make="torn" if r.random() < 0.06 else "whole")
    for x in (117, 118):
        w.put("route_flag", x, 1, -25, "west", make="bare")
    for x, z in L.PANES:
        w.fill(x, 0, z - 1, x, 0, z, CLEAR)
    a, b, z = L.SIXTH
    w.fill(a, 0, z, b, 0, z, CLEAR)
    w.put("route_flag", b + 1, 1, z - 1, "west", make="whole")
    x, z = L.WAY_OUT[0]
    w.set(x, 0, z, SEA)
    w.put("route_flag", x, 1, z, "north", make="whole")


def pressed_up(w: Yard, ins: set) -> None:
    """Heaps of slabs along her sides and along the lane, no kerb; by the port bow one of them reaches the gap in her bulwark, and up there it is two wide. None on the
    warm side, nor where they worked."""
    ship = {at for at in w.cells if at[1] >= 1}

    def lay(x: int, z: int, high: float) -> None:
        if (x, 0, z) in ins or (x, 1, z) in ship or w.at(x, 0, z) in (THIN, CLEAR, WATER, VOID):
            return
        full, part = divmod(max(0, round(high * 8)), 8)
        for y in range(1, full + 1):
            if (x, y, z) not in ship:
                w.set(x, y, z, SHORE if noise(x * 3, z * 3 + y, 2, 15) < 0.55 else "minecraft:packed_ice" if noise(x * 3, z * 3 + y, 2, 16) < 0.5 else HEAP)
        if part and (x, full + 1, z) not in ship and w.free(x, full + 1, z):
            w.put(DRIFT, x, full + 1, z, layers=str(part))

    for x in range(L.FOOT[0], 156):
        for z in range(-26, 28):
            off = off_hull(x, z) - 1
            if not 0 <= off <= 10 or z > 0 and 74 < x < 112 or z < 0 and 44 < x < 142:
                continue
            tall, small = 7 if x < 30 else 3.6, noise(x, z, 2.2, 12)
            high = tall * max(0.12, noise(x, z, 11, 11) - 0.36) * 1.8 - off * 0.7 + (small - 0.5) * 2
            if z > 0 and 17 <= x <= 34:                         # from her deck's edge: she leans out over the ice here
                out = max(0, z - L.half(x, L.DECK) - 1)
                high = max(high, 8.0 - out if x in (25, 26) else 8.4 - out * 0.95 - abs(x - 25.5) * 1.05 + (small - 0.5) * 1.8)
            if z < 0 and 24 <= x <= 39:                         # her name is over it
                high = min(high, 3 + small)
            lay(x, z, high)
    for x in range(156, L.FOOT[1] + 1):
        for side in (-1, 1):
            for a in range(15, 23):
                lay(x, side * a, 3.4 * max(0.12, noise(x, side * a, 11, 11) - 0.3) * 1.9 - abs(a - 17) * 0.8 + (noise(x, side * a, 2.2, 12) - 0.5) * 2.2)


def gangway(w: Yard, ins: set) -> None:
    """The landing and three steps before her side door, and the snow the wind has heaped there with one long tail aft: up that everybody walks, a block a step at most."""
    a, b = L.LANDING
    w.fill(a, 8, -16, b, 8, -15, GRATING, {"facing": "north"})
    for k in range(3):
        for z in (-16, -15):
            w.put("steel_stairs", b + 1 + k, 8 - k, z, "west", half="bottom", shape="straight")
    for x in range(a, b):
        w.railing(x, 9, -16, "south")
    w.railing(a, 9, -15, "east")
    for x in (a, b):
        w.fill(x, 7, -16, x, 7, -15, HULL)
        w.set(x, 6, -15, HULL)

    def drift(x: int, off: int) -> float:
        c = 0 if x < 47 or x > 104 else 5.4 * (x - 47) / 13 if x < 60 else 5.4 if x <= 66 else 5.4 * (1 - (x - 66) / 38) ** 1.15
        if c <= 0:
            return 0
        wide = 1.2 + 1.55 * c * (0.8 + 0.5 * noise(x, 0, 11, 31))
        high = c * math.exp(-max(0, (off - 3) / wide) ** 1.7)
        return high if off <= 3 and x >= 62 else high + min(1, c / 3) * ((noise(x, -off, 6, 21) - 0.5) * 1.3 + (noise(x, -off, 2.2, 22) - 0.5) * 0.12)
    for x in range(46, 106):
        for z in range(-32, -14):
            if (x, 0, z) in ins or w.at(x, 0, z) in (VOID, THIN):
                continue
            high = drift(x, -14 - z)
            full, part = divmod(max(0, round(high * 8)), 8)
            for y in range(1, full + 1):
                if w.free(x, y, z):
                    w.set(x, y, z, HEAP)
            if part and w.free(x, full + 1, z):
                w.put(DRIFT, x, full + 1, z, layers=str(part))


# --------------------------------------------------------------------------------------------------------------------------- put together

def build() -> Yard:
    x0, x1, z0, z1 = L.FOOT
    w = Yard(x0, x1, L.LOW, L.TOP, z0, z1)
    ins = L.solid()
    hull(w, ins)
    R.carve_hull(w, ins)
    foredeck(w, ins)
    storeys(w)
    bridge(w)
    R.vaults(w)
    R.stairs(w)
    waist_plant(w)
    waist_deck(w, ins)
    R.doors(w)
    outer_doors(w)
    windows(w)
    landing = pad(w)
    stern(w, ins)
    terraces(w)
    tower(w)
    fittings(w)
    boats(w)
    names(w)
    R.faces(w, ins)
    R.sanitary_pass(w)
    R.port_passage(w)
    R.starboard_passage(w)
    R.pump_room(w)
    R.fuel_store(w)
    R.waist_platforms(w)
    R.crows_nest(w)
    house.furnish(w)
    below.furnish(w)
    under_water(w)
    waist_below(w)
    R.bell(w)
    snow(w)
    icicles(w, landing)
    ice(w, ins)
    work_on_the_ice(w)
    gangway(w, ins)
    pressed_up(w, ins)
    swept(w)
    return w


# --------------------------------------------------------------------------------------------------------------- what has to be so of her

ICE_BESIDE = (100, 1, -34)                                      # on the ice to starboard, off the drift's tail
# In each room that is no passage, by her decks; and who comes over the ice, two blocks tall and no climber, gets to these.
ON_FOOT = {"the changing room": (57, 9, -12), "the foredeck": (30, 9, -9), "the waist": (79, 9, -10), "the pit": (89, 9, 3), "the plank": (91, 9, 5), "the workshop": (114, 9, -6),
           "the hangar": (114, 13, 0), "the helicopter deck": (140, 13, 5), "the bridge": (42, 29, 6), "the captain's door": (45, 25, 0), "the gate": (81, 4, 0),
           "the bolt": (109, 4, -12), "the turbine hall": (120, -6, 0), "the steering gear": (137, 4, 3), "the motors": (143, -1, 3), "the diesels": (50, -6, 0), "the fore hold": (30, -1, 5)}
SWIMS = (("the hole", (113, 0, -20), "the bell", (113, -8, -19)), ("the bell", (113, -8, -19), "the pump room", (112, -7, -4)), ("the pump room", (112, -7, -4), "the hall", (98, 0, 0)))


def swum(w: Yard, a, b) -> int:
    """How many blocks from ``a`` to ``b`` through water alone, but for the two ends."""
    far, todo = {a: 0}, deque([a])
    while todo:
        at = todo.popleft()
        if at == b:
            return far[at]
        for d in R.SIX_WAYS:
            n = tuple(at[i] + d[i] for i in range(3))
            if n not in far and (n == b or w.at(*n) == WATER or w.at(*n) == VOID and w.in_bounds(*n) and n[1] < 0):
                far[n] = far[at] + 1
                todo.append(n)
    raise AssertionError(f"no way through the water from {a} to {b}")


def on(at) -> set[tuple[int, int, int]]:
    """There, or on the snow that lies there: what looks for a way takes the thinnest layer for a block."""
    return {at, (at[0], at[1] + 1, at[2])}


def check(w: Yard) -> dict:
    """Everything the plan says of her that a script can see."""
    w.auto_connect_blocks()
    assert_tight(w, 0)
    # Three doors stand in clear ice: whoever has a pick gets in, and has to get at what is there.
    iced = {(x, d["stand"] + k, z): w.get(x, d["stand"] + k, z) for d in L.DECKS for x, z, kind in d["doors"] if kind == "ice" for k in (0, 1)}
    for at in iced:
        w.set(*at, AIR)
    reached = assert_all_in_reach(w, [ICE_BESIDE], 0)
    vaults = [(50, 4, -8), (105, 4, -7), (127, 4, -7), (45, 25, -6)]
    free, locked = w.audit(locked_seeds=vaults, entrance_seed=ICE_BESIDE, unlocked_targets=[], allow_radiation=True, reached=reached)
    want = (BOXES + house.BOXES + below.BOXES, 4 + house.LOCKED + below.LOCKED)
    assert (free, locked) == want, f"{free} boxes and {locked} behind locks, not {want}"
    house.check(w, reached)
    for at, there in iced.items():
        w.set(*at, *there[:2])
    for d in L.DECKS:
        for name, x0, x1, z0, z1, kind, _ in d["rooms"]:
            if name and kind not in ("lock", "wet", "void"):
                there = {at for at in reached if x0 <= at[0] <= x1 and z0 <= at[2] <= z1 and at[1] == d["stand"]}
                assert there, f"{name} on {d['key']} cannot be got into"
    walked = walk(w.get, [ICE_BESIDE], w._has_support)
    for name, at in ON_FOOT.items():
        assert on(at) & walked, f"Nobody walks from the ice to {name}, {at}"
    below.check(w, walked)
    # The clean lanes, wherever one stands in them; and that the line is where it should be.
    for name, cells in {"the starboard passage": [(x, 4, z) for x in range(72, 112) for z in (-13, -12, -11)], "the starboard rail": [(x, 9, z) for x in range(77, 112) for z in range(-13, -6)],
                        "the pump room": [(x, -6, z) for x in range(111, 118) for z in range(-10, -2)]}.items():
        most = max(map(L.worst, cells))
        assert most == 0, f"In {name} the dose is {most}"
    assert all(L.dose((x, 4, z)) > 0 for x in (84, 86, 88) for z in (-2, 0, 5)) and L.worst((105, 4, -7)) == 0
    # Aft along the starboard rail without a dose: over the stack of ice, and only over it.
    def shunned(x: int, y: int, z: int):
        return ("minecraft:stone", {}, None) if L.DECK < y < L.DECK + 6 and L.hot((x, 9 if y == 10 else y, z)) else w.get(x, y, z)
    start, end = on((79, 9, -10)), on((111, 9, -6))
    assert end & walk(shunned, start, lambda x, y, z: y > L.DECK and w._has_support(x, y, z)), "there is no clean way over her deck"
    assert not end & walk(shunned, start, lambda x, y, z: y > L.DECK and w.at(x, y - 1, z) not in (SHORE, A + "catwalk_railing") and w._has_support(x, y, z)), "one need not climb the ice for it"
    for (x, y, z), (name, _, _) in w.cells.items():
        if name in (DRIFT, A + "icicles"):
            assert not L.hot((x, y, z)), f"{name} at {(x, y, z)}, where the dose reaches"
    # Nothing open to the sky inside the ring bears the game's own snow, and no open water of hers freezes.
    bare = json.loads((ROOT / "apoc-facility/src/main/resources/data/minecraft/tags/block/snow_layer_cannot_survive_on.json").read_text(encoding="utf-8"))["values"]
    tops: dict[tuple[int, int], int] = {}
    for (x, y, z), (name, props, _) in w.cells.items():
        if name == WATER or collides(name, props):
            tops[x, z] = max(y, tops.get((x, z), -99))
    deck = {(x, z) for x, y, z in L.solid() if y == L.DECK}
    for (x, z), y in tops.items():
        name = w.at(x, y, z)
        if name == WATER:
            under = next(k for k in range(1, 40) if w.at(x, y - k, z) not in (WATER, VOID))
            assert under <= 8 and w.at(x, y - under, z) in (HOT_STONE, LATTICE), f"The water at {(x, y, z)} freezes: {under} under it there is {w.at(x, y - under, z)}"
        elif name in FULL_CUBE_BLOCKS and L.hot((x, y + 1, z)) and (x, z) in deck:
            assert name in bare, f"Snow will lie at {(x, y + 1, z)} on {name}, where the dose reaches"
    lengths = {f"{a} to {b}": swum(w, p, q) for a, p, b, q in SWIMS}
    # Along the axes: the longest, thirty, is 25 as one swims, 13 seconds for who takes his time; he has 15.
    assert max(lengths.values()) <= 30, f"One drowns on the way: {lengths}"
    return lengths


def blown(w: Yard) -> tuple[dict, dict]:
    """The cells that are another once the reactor has blown up, and those of its lid on the ice."""
    after = Yard(w.min_x, w.max_x, w.min_y, w.max_y, w.min_z, w.max_z)
    after.cells = dict(w.cells)
    where = torn.tear(after, L.solid())
    after.auto_connect_blocks()
    assert_tight(after, 0)
    print("blown up:", torn.check(w, after, where))
    return torn.changed(w, after), torn.lid(after)


BOXES = 13                                                      # of the rooms icebreaker_rooms.py does; the others count their own


def tile_of(x: int, y: int, z: int) -> tuple[int, int, int]:
    return (x + 12) // 44, int(y > 36), int(z > -18)


def tile_bounds(tx: int, ty: int, tz: int) -> tuple[int, int, int, int, int, int]:
    return -12 + 44 * tx, 37 if ty else L.LOW, -17 if tz else -38, 44, 15 if ty else 48, 48 if tz else 21


def flag() -> StructureBuilder:
    """One of the flags that go off from her bow, on a block of ice: the structure type sets them out beyond her template."""
    b = StructureBuilder(1, 2, 1)
    b.set(0, 0, 0, SHORE)
    b.set(0, 1, 0, A + "route_flag", {"facing": "north", "make": "whole"})
    return b


def six(data: Path) -> None:
    """Those on the bed under her: one block, of water, which with apoc-raid there is a marker that brings one sunken and brings it just there; and that her structure
    has it under her where icebreaker_lines says. They come long before anybody is near enough for the reactor to blow up: afterwards none does, till she is new."""
    b = StructureBuilder(1, 1, 1)
    b.set(0, 0, 0, WATER)
    b.save("icebreaker", "six")
    marker = {"at": [0, 0, 0], "state": {"Name": "apoc_raid:spawn_marker", "Properties": {"waterlogged": "true"}}, "nbt": {"pool": "apoc_mobs:sunken", "count": 1, "radius": 0, "reach": 128}}
    (data / "worldgen/processor_list/icebreaker/six.json").write_text(
        '{\n  "processors": [\n    {"processor_type": "apoc_facility:other_mods", "blocks": [\n      ' + json.dumps(marker) + "\n    ]}\n  ]\n}\n", encoding="utf-8", newline="\n")
    under = [o for o in json.loads((data / "worldgen/structure/icebreaker.json").read_text(encoding="utf-8"))["outlying"] if o.get("bed")]
    assert [(o["x"] - 12, o["z"] - 38) for o in under] == L.SIX, f"Her structure has them at {under}"


def main() -> None:
    w = build()
    print(check(w))
    data = ROOT / "apoc-facility/src/main/resources/data/apoc_facility"
    meta = export_jigsaw_tiles(
        w,
        active_tiles=sorted({tile_of(*at) for at in w.cells}),
        root_tile=(2, 0, 1),
        tile_bounds_fn=tile_bounds,
        tile_of_fn=tile_of,
        struct_dir=data / "structure/icebreaker",
        pool_dir=data / "worldgen/template_pool/icebreaker",
        pool_prefix="apoc_facility:icebreaker",
        processor_dir=data / "worldgen/processor_list/icebreaker",
        processor_prefix="apoc_facility:icebreaker",
        # Not in her middle: with the flags before her and the lane astern she goes as far one way from here as the other, which is as far as the game sees.
        anchor_name="icebreaker_anchor",
        anchor_local_pos=(ANCHOR[0] + 12 - 88, ANCHOR[1] - L.LOW, ANCHOR[2] + 17),
        start_ground_level=-L.LOW,
        spawn_markers=house.MARKERS + below.MARKERS,
        surgery_beds=house.SURGERY_BEDS,
        ruin_breaches=0,
        include_ruined=False,
        other_mods=[(*L.CALL, {"Name": "apoc_raid:pickup_beacon"}, None), (*RELIC, {"Name": "apoc_anomaly:relic_marker"}, {"chance": 0.6}), *house.OTHER_MODS],
    )
    flag().save("icebreaker", "flag")
    six(data)
    x0, x1, z0, z1 = L.FOOT
    for name, cells in zip(("torn", "torn_lid"), blown(w)):
        assert not any(nbt for _, _, nbt in cells.values()), "what is left of her holds no data"
        _write_sparse_nbt(data / f"structure/icebreaker/{name}.nbt", x1 - x0 + 1, L.TOP - L.LOW + 1, z1 - z0 + 1,
                          {(x - x0, y - L.LOW, z - z0): cell[:2] for (x, y, z), cell in cells.items()}, {})
    print(len(w.cells), "cells in", len(meta), "pieces:", ", ".join(f"{m['tile']} {m['blocks']}" for m in meta))


ANCHOR = (84, 6, 0)
# On the lid of the vessel that is whole, beside its tubes.
RELIC = (96, 2, -5)

if __name__ == "__main__":
    main()
