"""The icebreaker once her port reactor has blown up (build_icebreaker.py; dev.apoc.facility.reactor puts this in place of what stood there, until the map is made
new). Not a crater: the same ship, from the same numbers, with everything one has to tell from the ice thought of beforehand.

It went up and out to port. Her deck is open over the hall, its plates bent up round the hole; her side is out, and the plates of it lie from the hull to the ice, so that
one walks in over them; on what came down inside one climbs to the after platform. The wall of the fuel store is in, and what was locked in there is free. The jib that lay on
the ice, the net of ice, the plank, the gangway between the pits are gone. No glass is left in her, no snow within some thirty blocks; the ice round her is in floes. Lumps of
what was in the vessel lie about, and shine. Its lid is written by itself: it comes down later than the rest.
"""
from __future__ import annotations

import json
import math

import icebreaker_lines as L
from icebreaker_rooms import A, AIR, CLEAR, DRIFT, GRATING, HULL, IVORY, LATTICE, PLATE, RED, SIX_WAYS, TANK, TRUSS, VOID, WALL, WATER, Yard, dice, noise
from nbt_writer import FULL_CUBE_BLOCKS, ROOT
from room_kit import walk

SHORE, THIN, HEAP, NO_STEAM, SCORCH = A + "shore_ice", A + "thin_ice", A + "snow_ground", "minecraft:light", A + "ash_scorch_decal"
OUT = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}
# The middle of the pit. So far the ice is broken; so far no snow is left on her.
PIT, BROKEN, BARE = (94, 5), 30, 33
# Where the lid comes down, and how large it is; the lumps: how many, and how near and how far.
LID, ROUND, LUMPS, NEAR, FAR = (112, 24), 3.7, 11, 13, 58
# What hangs on a wall, by its facing; and what stands on the block under it.
HUNG = {A + k for k in ("rust_stain_decal", "bunker_wall_pipes", "military_sign", "soviet_gauge_panel", "electric_breaker", "fire_extinguisher", "life_ring_cabinet", "bunker_wall_clock",
                        "emergency_exit_button", "keycard_reader", "caged_ladder")}
STANDS = {A + k for k in ("catwalk_railing", "coiled_mooring_rope", "oil_drum", "crate_stack", "ash_scorch_decal", "roof_vent", "snow_drift")}
# Nothing here is touched: the source, and what its water is kept warm by.
SOURCE = L.SOURCE


def far(x: float, z: float) -> float:
    return math.hypot(x - PIT[0], z - PIT[1])


def wide(y: int, z: int) -> float:
    """Half the breadth of the hole in her side on that layer."""
    return 3.6 + 0.55 * y + (noise(z * 3, y * 3, 3, 201) - 0.5) * 1.6


def hole(x: int, z: int) -> float:
    """How far that place on her deck is inside the edge of the hole in it, in blocks; negative outside."""
    return 8.6 + (noise(x, z, 4, 202) - 0.5) * 3.4 - math.hypot((x - PIT[0]) / 1.12, z - PIT[1] - 0.6)


def gone(w: Yard, x: int, y: int, z: int) -> None:
    """Nothing is there any more; up to the sea's face that is water."""
    if (x, y, z) != SOURCE and w.at(x, y, z) != VOID:
        w.set(x, y, z, WATER if y <= 0 else AIR)


def wreck(x: int, y: int, z: int) -> str:
    return dice(x, y, z, 203).choice((WALL, WALL, PLATE, TANK, HULL))


# ------------------------------------------------------------------------------------------------------------------------ her waist

def deck(w: Yard) -> None:
    for x in range(78, 112):
        for z in range(-13, 15):
            inside = hole(x, z)
            if inside > 0:
                for y in range(7, 15):
                    if not (x >= 105 and y >= 9):
                        gone(w, x, y, z)
            elif inside > -1.7 and x < 105 and w.at(x, 8, z) != AIR and abs(z) < 14:
                # Its plates stand up round the hole, the highest right at the edge.
                n = noise(x, z, 2.4, 204)
                for y in range(9, 12):
                    gone(w, x, y, z)
                if n > 0.3:
                    w.set(x, 9, z, PLATE if n > 0.55 else WALL)
                if n > 0.52 and inside > -1:
                    w.set(x, 10, z, WALL)
    # The stack of ice, but for what lay furthest off.
    for x in range(92, 102):
        for z in range(-13, -3):
            for y in range(9, 12):
                if w.at(x, y, z) == SHORE and not (z <= -10 and y == 9 and noise(x, z, 2, 205) < 0.5):
                    gone(w, x, y, z)
    for x in (104, 105, 106):
        for z in (11, 12, 13):
            for y in (9, 10):
                if x < 106 or y > 9:
                    gone(w, x, y, z)


def cranes(w: Yard) -> None:
    """The one that lay over the rail has lost its jib to the ice, the other its hook, its net and the outer half."""
    for (x, y, z), (name, _, _) in list(w.cells.items()):
        if name == TRUSS and (80 <= x <= 94 and z >= 11 and y <= 14 or x < 101 and z == 5 and y >= 17):
            gone(w, x, y, z)
        elif 92 <= x <= 97 and 3 <= z <= 7 and y >= 15 or 82 <= x <= 84 and 11 <= z <= 12 and y >= 13:
            gone(w, x, y, z)
    for y in range(16, 20):
        w.set(101, y, 5, "minecraft:chain", {"axis": "y"})
    for k in range(9):
        w.set(70 + k, 1, 22 + k // 3, TRUSS)


def side(w: Yard) -> None:
    """The hole in her port side, through both walls of the passage, and what was her side on the water before it."""
    for y in range(1, 9):
        for z in range(10, 16):
            for x in range(80, 109):
                off = abs(x - PIT[0]) - wide(y, z)
                if off < 0:
                    gone(w, x, y, z)
                elif z == 15 and off < 1.6 and y < 8 and noise(x * 2, y * 2, 3, 206) > 0.35:
                    w.set(x, y, z, HULL if off < 0.8 else WALL)
                    if off < 0.8 and noise(x * 2, y * 2, 3, 207) > 0.5:
                        w.set(x, y, 16, WALL)
    for z in range(15, 25):
        for x in range(88, 101):
            ragged = 4.2 - 0.12 * (z - 15) + (noise(x, z, 2.5, 208) - 0.5) * 2.2 - abs(x - 93.5)
            if ragged > 0:
                w.set(x, 0, z, WALL if noise(x, z, 5, 209) > 0.4 else HULL)
                w.set(x, 1, z, WALL if ragged < 0.9 and noise(x, z, 2, 210) > 0.62 else AIR)
            elif w.at(x, 1, z) != VOID and z > 16:
                gone(w, x, 1, z)


def hall(w: Yard) -> None:
    cx, cz = L.POTS["port"]
    # The vessel: a stump on the side to the house, the rest of it all over the hall.
    for x in range(cx - 4, cx + 5):
        for z in range(cz - 4, cz + 5):
            r = math.hypot(x - cx, z - cz)
            if r > 4.4:
                continue
            for y in range(-6, 3):
                name = w.at(x, y, z)
                if r > 2.6:
                    if not (x < cx - 1 and y <= -3 - (z > cz) and name == TANK):
                        gone(w, x, y, z)
                elif not (name == LATTICE and (y == -6 or y == -5 and dice(x, z, 211).random() < 0.45)):
                    gone(w, x, y, z)
    # Its lid with the tubes that stood on it, and what else lay there and stood on the platforms to that side.
    for x in range(84, 108):
        for z in range(-2, 10):
            for y in range(1, 8):
                name = w.at(x, y, z)
                bolted = x == 84 and name not in (AIR, A + "oil_drum") or x == 107 and z == 9 and name == A + "caged_ladder"
                if name != AIR and not bolted and not (y == 3 and name != TANK) and not (z < 2 and x < 88):
                    gone(w, x, y, z)
    for (x, y, z), (name, props, nbt) in list(w.cells.items()):
        if x == 84 and 4 <= y <= 6 and 2 <= z <= 9 and "state" in props:
            w.set(x, y, z, name, {**props, "state": "broken"}, nbt)
    # The gangway between the pits, and the corner of the front platform by this one.
    for x in range(86, 104):
        for z in range(-1, 10):
            if z <= 1 and 90 + (z == 1) <= x <= 99 + (z == -1) or z >= 3 and x <= 88 and x - 85 + (z - 3) * 0.6 > 1.4:
                gone(w, x, 3, z)
                gone(w, x, 4, z)
    for x, z in ((90, 0), (100, 0)):
        w.put(GRATING, x, 2, z, "east")
    # What came down again: up over it to the after platform.
    for x in range(97, 104):
        for z in range(4, 10):
            top = {97: 0, 98: 0, 99: 1, 100: 1, 101: 2, 102: 2, 103: 3}[x] - (0 if z >= 7 else round((7 - z) * 0.9 + noise(x, z, 2, 212)))
            for y in range(-6, top + 1):
                if noise(x * 2, z * 2 + y, 2, 213) < 0.86 or y == top:
                    w.set(x, y, z, wreck(x, y, z))
    spilt = [(x, z) for x in range(85, 97) for z in range(-1, 10) if w.at(x, -6, z) == WATER and w.at(x, -5, z) == WATER]
    for x, z in dice(214).sample(spilt, 10):
        w.set(x, -6, z, LATTICE)
    for x in range(84, 108):
        for z in range(-9, 10):
            if w.at(x, 1, z) == NO_STEAM and w.at(x, 0, z) != WATER:
                w.set(x, 1, z, AIR)
            if w.at(x, 0, z) == WATER and w.at(x, 1, z) == AIR:
                w.set(x, 1, z, NO_STEAM, {"level": "0", "waterlogged": "false"})


def store(w: Yard) -> None:
    """The fuel store, X 103..106, Z -8..-5: the wall to the gangway is in, beside its door, and a corner of that to the hall. The door has held, in its frame: raid puts back no
    gate with a lock, so none may go."""
    for y in range(4, 7):
        for z in (-4, -3):
            for x in range(101 + (y == 6), 104):
                gone(w, x, y, z)
        for z in (-6, -5):
            for x in (101, 102):
                if y < 6 or z == -5:
                    gone(w, x, y, z)
    for x in (102, 103):                                        # the foot of it lies before the hole, from the gangway to the sill
        w.set(x, 3, -2, WALL)
    w.set(101, 4, -4, HULL)


def scoured(w: Yard) -> None:
    """What the blast did to all that looked at it: no snow, the red paint off to the steel, soot; and no window whole in all of her."""
    for (x, y, z), (name, props, nbt) in list(w.cells.items()):
        d = far(x, z)
        if y >= 9 and abs(z) <= 16 and 0 <= x <= 156:
            if name in (DRIFT, HEAP) and d < BARE + (noise(x, z, 6, 215) - 0.5) * 8:
                gone(w, x, y, z)
            elif name in (RED, IVORY) and x in (39, 69, 73, 76, 112) and math.hypot(d, y - 10) < 31 and noise(z * 2, y * 2, 3.2, 216) > 0.62:
                w.set(x, y, z, WALL)
        if name == A + "window_ribbon" and props.get("condition") == "whole":
            w.set(x, y, z, name, {**props, "condition": "broken"}, nbt)
        elif name == A + "porthole" and props.get("lid") == "open" and y >= 9:
            w.set(x, y, z, AIR)
    for x in range(78, 112):
        for z in range(-13, 14):
            # Soot in streaks, away from the pit.
            streak = noise(math.atan2(z - PIT[1], x - PIT[0]) * 9, 0, 1, 217)
            if w.at(x, 9, z) == AIR and w.at(x, 8, z) in FULL_CUBE_BLOCKS and streak > 0.56 and dice(x, z, 217).random() < 0.9 - far(x, z) * 0.035:
                w.put(SCORCH, x, 9, z, dice(x, z, 218).choice(tuple(OUT)))


def unhang(w: Yard) -> None:
    """What hung on a wall that is gone, or stood on such a floor; and halves of doors."""
    again = True
    while again:
        again = False
        for (x, y, z), (name, props, _) in list(w.cells.items()):
            if not (76 <= x <= 113 and 1 <= y <= 24):
                continue
            if name in HUNG and props.get("face", "wall") == "wall":
                a, b = OUT[props["facing"]]
                lost = w.free(x - a, y, z - b)
            elif name in STANDS or name in HUNG:
                lost = w.free(x, y - 1, z) or w.at(x, y - 1, z) == NO_STEAM
            elif name.endswith("_door") and "half" in props:
                lost = w.at(x, y + (1 if props["half"] == "lower" else -1), z) != name
            else:
                continue
            if lost:
                gone(w, x, y, z)
                again = True


# --------------------------------------------------------------------------------------------------------------------------- the ice

def floe(x: int, z: int) -> tuple[tuple[int, int], float]:
    """Which floe that place is of, and how far it is from the next, in blocks: smaller ones near the pit."""
    cell = 5 if far(x, z) < 20 else 7
    near = []
    for i in range(math.floor(x / cell) - 1, math.floor(x / cell) + 2):
        for j in range(math.floor(z / cell) - 1, math.floor(z / cell) + 2):
            r = dice(i, j, cell, 219)
            near.append((math.hypot(x + 0.5 - (i + r.random()) * cell, z + 0.5 - (j + r.random()) * cell), i, j))
    near.sort()
    return near[0][1:], near[1][0] - near[0][0]


def open_water(x: int, z: int) -> bool:
    # She stood between it and the ice to starboard. To port the template ends before the cracks would: they grow finer towards its edge.
    d = far(x, z) * 1.12 if z < 0 else max(far(x, z), z)
    if d > BROKEN or 90 <= x <= 97 and z > 14:                  # her side lies there, and beyond it one floe that holds
        return False
    which, gap = floe(x, z)
    return gap < 2.5 - 1.5 * (d - 14) / (BROKEN - 14) or d < 27 and dice(*which, 220).random() < 0.6 - d * 0.02


def floes(w: Yard, ins: set) -> None:
    """The sea's layer round her. Where the template writes nothing the ice is the sea's own: there only the cracks are written."""
    x0, x1, z0, z1 = L.FOOT
    for x in range(max(x0, PIT[0] - BROKEN), min(x1, PIT[0] + BROKEN) + 1):
        for z in range(z0, z1 + 1):
            name = w.at(x, 0, z)
            if (x, 0, z) in ins or name in (WALL, HULL) or name not in (VOID, WATER, "minecraft:ice", SHORE, THIN, CLEAR):
                continue
            if open_water(x, z):
                w.set(x, 0, z, WATER)
                for y in range(1, 8):
                    if y == 1 or w.at(x, y, z) in (SHORE, HEAP, DRIFT, "minecraft:packed_ice"):
                        w.set(x, y, z, AIR)
            elif name == THIN and far(x, z) < BROKEN:
                w.set(x, 0, z, SHORE if dice(x, z, 221).random() < 0.6 else THIN, {} if dice(x, z, 221).random() < 0.6 else {"cracks": "2"})
            elif name in ("minecraft:ice", SHORE, CLEAR) and far(x, z) < 27 and not (88 <= x <= 99 and z > 14) and w.free(x, 1, z) and floe(x, z)[1] < 3 and noise(x, z, 3, 222) > 0.72:
                w.set(x, 1, z, SHORE)                           # pushed up on the edge of the next
            if name == WATER and w.at(x, 0, z) != WATER:
                w.set(x, 1, z, AIR)
    x0, x1, out, _ = L.TROUGH
    for x in range(x0, x1 + 1):
        for z in range(15, out + 1):
            if w.at(x, 0, z) == WATER and w.free(x, 1, z):
                w.set(x, 1, z, NO_STEAM, {"level": "0", "waterlogged": "false"})


def lumps(w: Yard) -> list[tuple[int, int, int]]:
    """Some of what was in the vessel, on ice and decks: none in another's sight of three blocks, nor where one has to pass."""
    tops: dict[tuple[int, int], int] = {}
    for (x, y, z), (name, _, _) in w.cells.items():
        if name not in (AIR, NO_STEAM) and y > tops.get((x, z), -99):
            tops[x, z] = y
    places = sorted((x, y + 1, z) for (x, z), y in tops.items()
                    if NEAR <= far(x, z) <= FAR and 0 <= y <= 13 and w.at(x, y, z) in FULL_CUBE_BLOCKS and w.at(x, y, z) not in (WATER, CLEAR) and not (89 <= x <= 98 and z > 9)
                    and math.hypot(x - LID[0], z - LID[1]) > 7)
    dice(223).shuffle(places)
    out: list[tuple[int, int, int]] = []
    for ashore in (True, False):                                # half of them on the ice, the others aboard
        for at in places:
            if len(out) < (LUMPS + 1) // 2 * (1 if ashore else 2) - (not ashore) and (at[1] <= 3) == ashore and all(math.dist(at, o) > 9 for o in out):
                out.append(at)
    for at in out:
        w.set(*at, LATTICE)
    return out


def tear(w: Yard, ins: set) -> list[tuple[int, int, int]]:
    """Makes of her as she lies there what is left of her; where the lumps are."""
    deck(w)
    cranes(w)
    side(w)
    hall(w)
    store(w)
    scoured(w)
    unhang(w)
    floes(w, ins)
    return lumps(w)


def lid(w: Yard) -> dict:
    """The vessel's lid on the ice, one edge through it, some of its tubes still on it, water round it: its cells alone."""
    out: dict = {}
    for x in range(LID[0] - 6, LID[0] + 7):
        for z in range(LID[1] - 6, LID[1] + 7):
            r, y = math.hypot(x - LID[0], z - LID[1]), 0 if x < LID[0] - 1 else 1
            if z > L.FOOT[3]:
                continue
            if r <= ROUND:
                for k in range(0, 5):
                    out[x, k, z] = (AIR, {}, None)
                out[x, 0, z] = (WATER, {}, None)
                out[x, y, z] = (TANK, {}, None)
            elif r <= ROUND + 0.7 + noise(x, z, 2, 224) * 1.6:
                out[x, 0, z] = (WATER, {}, None)
                out[x, 1, z] = (AIR, {}, None)
    for a, b, high in ((-1, -1, 2), (0, 1, 1), (1, 0, 2), (1, 1, 1)):
        x, z = LID[0] + a, LID[1] + b
        for k in range(high):
            out[x, (0 if x < LID[0] - 1 else 1) + 1 + k, z] = (A + "pipe_large", {"axis": "y"}, None)
    return out


def changed(was: Yard, now: Yard) -> dict:
    """The cells that are another than they were."""
    out = {at: cell for at, cell in now.cells.items() if was.cells.get(at) != cell}
    lost = {at for at in was.cells if at not in now.cells}
    assert not lost, f"What is written of the ship and no more of the wreck: {sorted(lost)[:4]}"
    return out


def check(was: Yard, w: Yard, where: list) -> dict:
    """In from the ice over her own side, up to the after platform and into the store: on foot, as an infected walks."""
    assert w.cells[SOURCE] == was.cells[SOURCE], "the source has been touched"
    walked = walk(w.get, [(93, 1, 21)], w._has_support)
    for name, at in {"the hall": (93, 1, 11), "the after platform": (105, 4, 3), "the store": (103, 4, -5), "before its lockers": (105, 4, -7)}.items():
        assert at in walked, f"Nobody walks in from the ice to {name}, {at}"
    for at in ((86, 4, 6), (103, 4, 1), (107, 4, 6)):
        assert "crate" in was.at(*at) or "case" in was.at(*at), f"There was no box at {at}"
        assert w.at(*at) == AIR, f"The box at {at} is still there"
    for at in ((106, 4, -8), (106, 4, -7), (106, 4, -6), (104, 4, -8), (81, 4, 13), (104, 4, 12)):
        assert w.cells[at] == was.cells[at], f"The box at {at} has not stayed as it was"
    whole = [at for at, (name, props, _) in w.cells.items() if name == A + "window_ribbon" and props["condition"] == "whole" or name == A + "porthole" and props["lid"] == "open" and at[1] >= 9]
    assert not whole, f"A window is whole at {whole[:3]}"
    assert LUMPS - 1 <= len(where) <= LUMPS + 1, f"{len(where)} lumps"
    tag = json.loads((ROOT / "apoc-raid/src/main/resources/data/apoc_raid/tags/block/not_renewed.json").read_text(encoding="utf-8"))["values"]
    lasting = {v if isinstance(v, str) else v["id"] for v in tag}
    for at, (name, _, _) in changed(was, w).items():
        assert was.at(*at) not in lasting or name == was.at(*at), f"The {was.at(*at)} at {at} is gone, and nobody would put it back"
    # In half a multi-block nobody believes.
    for (x, y, z), (name, props, _) in w.cells.items():
        if "part" in props and (x, y, z) in was.cells:
            for a, b, c in SIX_WAYS:
                n = (x + a, y + b, z + c)
                if was.get(*n)[0] == name and was.get(*n)[1].get("facing") == props.get("facing") and was.get(*n)[1].get("part") != props["part"]:
                    assert w.get(*n)[0] == name, f"Half of the {name} at {(x, y, z)} is gone"
    return {"changed": len(changed(was, w)), "lumps": where}
