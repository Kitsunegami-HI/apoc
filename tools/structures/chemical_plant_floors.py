"""The chemical plant's inside before anything stands in it: floors, stairs, galleries, strong rooms, walls between rooms, the tunnels.

One stands at 1 on the ground, at 7 on the upper floors, at 12 before the master control room and on the office's roof, at -1 in the
reactor pit, at 0 in the tanks' bund and the docks, at -5 underground. The gas is heavy and lies low: whatever is at 7 or over is clean.
The only stairs from the hall's floor to its galleries stand in it.
"""
from __future__ import annotations

from chemical_plant_shell import (
    BLOCKS, CONCRETE, GRATE, QUAY, RAIL, TRUSS, Face, Plant,
)
from fitter import A, AIR
from nbt_writer import DIR_VEC, OPP

PLASTER, PANEL, DADO = "town_plaster_white", "cleanroom_wall_panel", "cleanroom_dado_panel"
OPS, CUSTOMS, DIRECTOR = (f"{A}industrial_{k}" for k in ("ops", "customs", "director"))


def strong_room(p: Plant, box, door, facing: str, block: str, lock: str, reader, button, glass=None) -> None:
    """A room of two layers nobody breaks: its door, framed, the reader beside that and the button inside to get out by."""
    w = p.w
    w.build_architectural_vault(*box)
    if glass:
        w.carve_security_glass_window(*glass)
    x, y, z = door
    dx, _, dz = DIR_VEC[OPP[facing]]
    for k in (0, 1):
        for side in (-1, 0, 1):
            for up in (-1, 0, 1, 2):
                at = (x + dx * k + dz * side, y + up, z + dz * k + dx * side)
                if side == 0 and up in (0, 1):
                    w.set(*at, AIR)
                else:
                    w.set(*at, A + "reinforced_door_frame")
    w.place_door(x, y, z, A + block, facing, lock_categories=[lock], lock_mode="keycard")
    w.place_reader(*reader, [lock])
    w.set(*button[:3], A + "emergency_exit_button", {"facing": button[3], "powered": "false"})


def inner_windows(p: Plant, facing: str, plane: int, along, y: int, broken=()) -> None:
    """Sliding windows two high in a wall between rooms, front out of the room they belong to."""
    for a in along:
        for up in (y, y + 1):
            p.set("window_sliding", *((a, up, plane) if facing in ("north", "south") else (plane, up, a)), facing, condition="broken" if a in broken else "whole")


def rail_edges(p: Plant, y: int, cells: set[tuple[int, int]], leave=()) -> None:
    """A railing on every cell of a deck beside which there is nothing to stand on nor to walk into, but for ``leave``."""
    for x, z in sorted(cells):
        if (x, z) in leave or not p.is_air(x, y + 1, z):
            continue
        drop = {way for way, (dx, _, dz) in DIR_VEC.items()
                if (x + dx, z + dz) not in cells and p.is_air(x + dx, y, z + dz) and p.is_air(x + dx, y + 1, z + dz)}
        if drop & {"north", "south"} and drop & {"east", "west"}:  # a corner: a rail looks one way only, a post stops both
            p.set("steel_post", x, y + 1, z, axis="y")
            continue
        for way, (dx, _, dz) in DIR_VEC.items():
            to = (x + dx, z + dz)
            if to not in cells and p.is_air(to[0], y, to[1]) and p.is_air(to[0], y + 1, to[1]):
                back = (x - dx, z - dz)
                if back in cells or not p.is_air(back[0], y, back[1]):
                    p.set(RAIL, x, y + 1, z, OPP[way])
                    break


def box(x0: int, z0: int, x1: int, z1: int) -> set[tuple[int, int]]:
    return {(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)}


# --------------------------------------------------------------------------------------------------------------------- the hall

PIT = (57, 43, 87, 59)
# Cells of the galleries and the loft with a lamp under them: plate, for a lamp cannot hang on grating
OVER_LAMPS = {(54, 38), (72, 38), (86, 38), (70, 68), (102, 70), (108, 72)}


def hall_floors(p: Plant) -> None:
    x0, z0, x1, z1 = PIT
    # The pit: walls and floor of concrete, a striped edge
    p.fill(CONCRETE, x0 - 1, -2, z0 - 1, x1 + 1, -1, z1 + 1)
    for x in range(x0 - 1, x1 + 2):
        p.set("quay_hazard_curb", x, 0, z0 - 1, "north")
        p.set("quay_hazard_curb", x, 0, z1 + 1, "south")
    for z in range(z0, z1 + 1):
        p.set("quay_hazard_curb", x0 - 1, 0, z, "west")
        p.set("quay_hazard_curb", x1 + 1, 0, z, "east")
    p.air(x0, -1, z0, x1, 0, z1)
    p.flight((59, 60), -1, 58, "south", 2)
    p.flight((83, 84), -1, 44, "north", 2)
    for x in range(x0 - 1, x1 + 2):
        if x not in (59, 60, 61, 62) and not 66 <= x <= 69:
            p.set(RAIL, x, 1, z1 + 1, "south")
        if x not in (83, 84):
            p.set(RAIL, x, 1, z0 - 1, "north")
    for z in range(z0, z1 + 1):
        if not 48 <= z <= 52:
            p.set(RAIL, x0 - 1, 1, z, "west")
        p.set(RAIL, x1 + 1, 1, z, "east")

    # The galleries at 7: round three sides, the cross in the middle, the deck before the strong rooms in the south
    west, north, east = box(49, 40, 51, 77), box(49, 37, 91, 39), box(89, 40, 91, 77)
    cross = box(52, 57, 88, 60) | box(67, 40, 70, 71)
    south = box(52, 72, 70, 74) | box(52, 75, 65, 77) | box(59, 78, 65, 86) | box(61, 69, 62, 71)
    deck = west | north | east | cross | south
    for x, z in deck:
        if (x, z) in OVER_LAMPS:
            p.set("deck_plate", x, 6, z)
        elif p.is_air(x, 6, z):
            p.set(GRATE, x, 6, z, "east" if (x, z) in cross and 57 <= z <= 60 else "north")
    p.flight((61, 62), 1, 63, "south", 6)
    for k in range(6):
        for x in (60, 63):
            p.fill("wire_mesh_fence", x, 1 + k, 63 + k, x, 2 + k, 63 + k)
    for x in (60, 63):
        p.set("wire_mesh_fence", x, 7, 69)
    p.set(GRATE, 61, 6, 69, "north")
    # Posts: down to the pit's floor where that is under them
    for x, z in ((67, 45), (70, 45), (67, 56), (70, 56), (64, 57), (76, 57), (83, 57), (64, 60), (76, 60), (83, 60), (67, 66), (70, 66),
                 (59, 73), (52, 57), (88, 57), (52, 74), (70, 74), (89, 48), (89, 56), (89, 64), (89, 72), (51, 60), (51, 70), (60, 39), (80, 39)):
        for y in range(5, -3, -1):
            if not p.is_air(x, y, z) and p.w.get(x, y, z)[0] != A + RAIL:
                break
            p.set(TRUSS, x, y, z)

    # Two strong rooms, and the way up to the second
    strong_room(p, (49, 5, 78, 58, 11, 88), (58, 7, 83), "east", "vault_steel_door", OPS, (59, 8, 82, "east"), (56, 8, 84, "west"))
    strong_room(p, (66, 10, 74, 86, 16, 86), (66, 12, 80), "west", "blast_airlock_door", DIRECTOR, (65, 13, 79, "west"), (68, 13, 81, "east"),
                glass=(69, 13, 74, 83, 14, 75))
    for x, z in ((67, 75), (85, 75), (67, 85), (76, 85), (85, 85)):
        p.fill(TRUSS, x, 1, z, x, 9, z)
    p.flight((62, 63), 7, 74, "south", 5)
    landing = box(62, 79, 65, 82)
    for x, z in landing:
        p.set(GRATE, x, 11, z, "west")
    for z in (79, 82):
        p.fill(TRUSS, 65, 7, z, 65, 10, z) if z == 82 else None
    p.fill(TRUSS, 65, 1, 82, 65, 5, 82)
    p.fill(TRUSS, 62, 7, 82, 62, 10, 82)
    rail_edges(p, 11, landing, leave={(62, 79), (63, 79), (65, 80)})
    rail_edges(p, 6, deck, leave={(61, 69), (62, 69), (49, 44), (49, 45), (91, 72), (91, 73)})
    # Where one comes in from the bridges
    for x, z in ((51, 58), (51, 59), (52, 58), (52, 59), (88, 58), (88, 59), (89, 58), (89, 59), (68, 39), (69, 39), (68, 40), (69, 40), (68, 57),
                 (69, 57), (68, 60), (69, 60), (68, 72), (69, 72), (61, 72), (62, 72), (51, 73), (51, 74)):
        if p.w.get(x, 7, z)[0] == A + RAIL:
            p.air(x, 7, z, x, 7, z)

    # Walls of the ground floor's rooms. The wash-down room, under the first strong room
    p.fill(PANEL, 49, 1, 78, 58, 4, 78)
    p.fill(PANEL, 58, 1, 79, 58, 5, 91)
    p.fill(DADO, 49, 1, 78, 58, 1, 78)
    p.fill(DADO, 58, 1, 79, 58, 1, 91)
    p.fill(CONCRETE, 49, 5, 89, 57, 5, 91)
    p.fill("cleanroom_floor_tile", 49, 0, 79, 57, 0, 91)
    # Its two outer walls lined too, tiles to the breast
    p.fill(PANEL, 49, 1, 79, 49, 4, 91)
    p.fill(DADO, 49, 1, 79, 49, 1, 91)
    p.fill(PANEL, 50, 3, 91, 57, 4, 91)
    p.air(58, 1, 83, 58, 3, 84)
    # The dosing booth in the south-east corner
    p.fill("town_plaster_grey", 78, 1, 86, 91, 5, 86)
    p.fill("town_plaster_grey", 78, 1, 87, 78, 5, 91)
    p.fill(CONCRETE, 78, 5, 87, 91, 5, 91)
    p.fill("mall_terrazzo_tile", 79, 0, 87, 91, 0, 91)
    p.fill("town_plaster_grey", 91, 2, 87, 91, 4, 91)
    p.fill(BLOCKS, 91, 1, 87, 91, 1, 91)
    p.fill("town_plaster_grey", 79, 4, 91, 90, 4, 91)
    # Stairs to the pump room below, railed round
    p.flight((61, 62), -5, 84, "north", 6, "weathered_concrete_stairs")
    for z in range(80, 83):
        p.set(RAIL, 60, 1, z, "west")
        p.set(RAIL, 63, 1, z, "east")
    p.set(RAIL, 61, 1, 83, "south")
    p.set(RAIL, 62, 1, 83, "south")


# ---------------------------------------------------------------------------------------------------------------- the warehouse

def warehouse_floors(p: Plant) -> None:
    strong_room(p, (104, -1, 39, 120, 5, 51), (104, 1, 45), "west", "blast_airlock_door", CUSTOMS, (103, 2, 44, "west"), (106, 2, 46, "east"))
    p.fill(QUAY, 121, 0, 41, 121, 5, 47)  # between the strong room and the outer wall there would be a hole nobody gets out of
    loft = box(98, 68, 121, 81) | box(98, 43, 100, 67)
    for x, z in loft:
        if p.is_air(x, 6, z):  # plates where goods stand, grating where one walks
            if 103 <= x <= 110 and 74 <= z <= 80 or x < 103 and z > 74 or (x, z) in OVER_LAMPS:
                p.set("deck_plate", x, 6, z)
            else:
                p.set(GRATE, x, 6, z, "south")
    p.flight((110, 111), 1, 62, "south", 6)
    for x, z in ((104, 68), (117, 68), (104, 75), (111, 75), (100, 44), (100, 52), (100, 60)):
        p.fill(TRUSS, x, 1, z, x, 5, z)
    rail_edges(p, 6, loft, leave={(110, 68), (111, 68), (98, 72), (98, 73)})
    # The forwarding office below, the balance room over it
    ochre = "town_plaster_ochre"
    p.fill(ochre, 112, 1, 70, 121, 5, 70)
    p.fill(ochre, 112, 1, 71, 112, 5, 81)
    p.fill(CONCRETE, 112, 6, 70, 121, 6, 81)
    p.fill("mall_terrazzo_tile", 113, 0, 71, 121, 0, 81)
    p.fill(ochre, 121, 1, 71, 121, 5, 81)
    p.air(121, 1, 74, 121, 2, 74)
    p.fill(ochre, 113, 4, 81, 120, 5, 81)
    p.fill(PLASTER, 121, 7, 71, 121, 10, 81)
    p.fill(PLASTER, 112, 7, 70, 121, 10, 70)
    p.fill(PLASTER, 112, 7, 71, 112, 10, 81)
    p.fill(PLASTER, 113, 7, 81, 120, 10, 81)
    for x, z in [(122, z) for z in range(70, 82)] + [(x, 82) for x in range(113, 122)]:  # their glass gives on nothing now: boards
        for y in (9, 10):
            name, props, _ = p.w.get(x, y, z)
            if name == A + "window_ribbon":
                p.w.set(x, y, z, name, {**props, "condition": "boarded"})
    p.fill("acoustic_ceiling_tile", 112, 11, 70, 121, 11, 81)
    p.w.place_door(112, 1, 77, A + "apartment_door", "west")
    p.w.place_door(115, 1, 70, A + "apartment_door", "north")
    p.w.place_door(112, 7, 77, A + "heavy_bunker_door", "west")
    inner_windows(p, "west", 112, (72, 73, 74, 75), 2, broken=(73,))
    inner_windows(p, "west", 112, (72, 73, 74, 75), 8, broken=(75,))
    inner_windows(p, "north", 70, (117, 118, 119, 120), 2, broken=(118, 119))
    inner_windows(p, "north", 70, (117, 118, 119, 120), 8)
    # Down to those who came after
    p.flight((100, 101), -5, 78, "north", 6, "weathered_concrete_stairs")
    for z in range(74, 77):
        p.set(RAIL, 99, 1, z, "west")
        p.set(RAIL, 102, 1, z, "east")
    p.set(RAIL, 100, 1, 77, "south")
    p.set(RAIL, 101, 1, 77, "south")


# --------------------------------------------------------------------------------------------------------------- the boiler house

def boiler_floors(p: Plant) -> None:
    grey = "town_plaster_grey"
    p.fill(grey, 102, 1, 23, 121, 8, 23)
    p.fill(BLOCKS, 102, 1, 23, 121, 1, 23)
    p.air(112, 1, 23, 115, 4, 23)
    p.fill(grey, 110, 1, 24, 110, 8, 30)
    p.fill(BLOCKS, 110, 1, 24, 110, 1, 30)
    p.w.place_door(110, 1, 28, A + "heavy_bunker_door", "east")


# -------------------------------------------------------------------------------------------------------------------- the office

def office_floors(p: Plant) -> None:
    wall = lambda x0, z0, x1, z1, y=1, high=5, name=PLASTER: p.fill(name, x0, y, z0, x1, y + high - 1, z1)
    # Ground floor: lockers and showers west, the sick bay and the dispatchers in the middle, stairs and lobby east
    wall(20, 97, 20, 115)
    wall(11, 105, 19, 105)
    wall(21, 104, 33, 104)
    wall(33, 97, 33, 103)
    wall(21, 108, 31, 108)
    wall(31, 109, 31, 115)
    wall(34, 104, 41, 104)
    p.w.place_door(20, 1, 107, A + "apartment_door", "west")
    p.w.place_door(26, 1, 104, A + "hospital_swing_door", "north")
    p.w.place_door(27, 1, 108, A + "apartment_door", "south")
    p.air(35, 1, 104, 38, 3, 104)
    p.air(15, 1, 105, 15, 2, 105)
    inner_windows(p, "north", 108, (22, 23, 24, 29, 30), 2, broken=(24, 29))
    # Upper floor: a passage between glass walls, the laboratory north, three rooms south
    wall(23, 104, 41, 104, 7, 4, PANEL)
    wall(23, 108, 41, 108, 7, 4, PANEL)
    wall(33, 97, 33, 103, 7, 4, PANEL)
    wall(27, 109, 27, 115, 7, 4, PANEL)
    wall(34, 109, 34, 115, 7, 4, PANEL)
    wall(11, 109, 22, 109, 7, 4, PLASTER)
    for x0, x1, z in ((23, 41, 104), (23, 41, 108)):
        p.fill(DADO, x0, 7, z, x1, 7, z)
    p.fill("cleanroom_floor_tile", 23, 6, 97, 32, 6, 103)
    p.fill("cleanroom_floor_tile", 28, 6, 109, 33, 6, 115)
    p.fill("mall_terrazzo_tile", 23, 6, 104, 41, 6, 108)
    p.w.place_door(28, 7, 104, A + "heavy_bunker_door", "north")
    for x in (24, 31, 38):
        p.w.place_door(x, 7, 108, A + "heavy_bunker_door", "south")
    p.air(36, 7, 104, 37, 9, 104)
    inner_windows(p, "south", 104, (25, 26, 30, 31, 32), 8, broken=(26, 30))
    inner_windows(p, "north", 108, (28, 29, 33, 35, 36, 40), 8, broken=(35,))
    strong_room(p, (11, 5, 97, 22, 11, 108), (22, 7, 106), "east", "vault_steel_door", OPS, (23, 8, 107, "east"), (20, 8, 105, "west"))

    # The stairs: up to the bridge, on up to the roof, and down
    p.flight((37, 38), 1, 103, "north", 6)
    p.flight((40, 41), -5, 103, "north", 6, "weathered_concrete_stairs")
    p.fill("town_roof_felt", 34, 11, 97, 41, 11, 103)
    p.flight((40, 41), 7, 98, "south", 5)
    for z in (99, 100, 101):
        p.set(RAIL, 39, 1, z, "west")
        p.set(RAIL, 36, 7, z, "west")
        p.set(RAIL, 39, 7, z, "east")
        p.set(RAIL, 39, 12, z, "west")
    for x in (40, 41):
        p.set(RAIL, x, 1, 102, "south")
    for x in (37, 38):
        p.set(RAIL, x, 7, 102, "south")


# ------------------------------------------------------------------------------------------------------------- under the ground

TUNNELS = {
    "cables": [(36, 97, 38, 103), (36, 104, 44, 109)],
    "south west": [(37, 94, 64, 96)],
    "first link": [(60, 91, 62, 93)],
    "pumps": [(56, 85, 68, 91)],
    "valves": [(69, 88, 79, 90)],
    "sump": [(80, 84, 92, 91)],
    "drain": [(93, 88, 97, 90)],
    "second link": [(76, 91, 78, 93)],
    "south east": [(76, 94, 116, 96)],
    "third link": [(98, 91, 100, 93)],
    "den": [(98, 79, 111, 90)],
}


def tunnels(p: Plant) -> None:
    """The pipe level (floor -6, one stands at -5, four high): a gallery along the south from the office to the pump well, another along
    the north through the pumps and the sump, three links between them. Carved after the rooms over it, whose floors it leaves alone."""
    rooms = [r for some in TUNNELS.values() for r in some]
    for x0, z0, x1, z1 in rooms:
        for y in range(-6, 0):
            for x in range(x0 - 1, x1 + 2):
                for z in range(z0 - 1, z1 + 2):
                    if p.w.get(x, y, z)[0] == A + "town_soil":
                        p.set(CONCRETE, x, y, z)
    for x0, z0, x1, z1 in rooms:
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                for y in range(-5, -1):
                    if p.w.get(x, y, z)[0] == A + CONCRETE:
                        p.air(x, y, z, x, y, z)
    # Wherever a cut shows the ground, as beside the stairs, it is lined
    for (x, y, z), (name, _, _) in list(p.w.cells.items()):
        if name == A + "town_soil" and any(p.is_air(x + dx, y, z + dz) for dx, _, dz in DIR_VEC.values()):
            p.set(CONCRETE, x, y, z)


def well_head(p: Plant) -> None:
    """The pump well's house (X112..119, Z86..93) beside the docks: block walls, a tin roof, the stairs down in it."""
    p.ring(BLOCKS, 112, 1, 86, 119, 4, 93)
    p.fill(QUAY, 112, 0, 86, 119, 0, 93)
    p.air(113, 1, 87, 118, 4, 92)
    p.fill("town_roof_felt", 112, 5, 86, 119, 5, 93)
    for x in range(112, 120):
        p.set("parapet_cap", x, 6, 86, "north")
        p.set("parapet_cap", x, 6, 93, "south")
    for z in range(87, 93):
        p.set("parapet_cap", 112, 6, z, "west")
        p.set("parapet_cap", 119, 6, z, "east")
    p.set("roof_vent", 116, 6, 89, "north")
    s, w = Face(p.f, "south", 93, "well south"), Face(p.f, "west", 112, "well west")
    e, n = Face(p.f, "east", 119, "well east"), Face(p.f, "north", 86, "well north")
    w.door(87, 1, "heavy_bunker_door")
    e.windows(89, 91, 2, 3, "window_sliding", broken=.6)
    s.windows(114, 117, 3, 3, "window_ribbon", broken=.5, boarded=.3)
    s.hang("vent_grate", 113, 2)
    s.hang("bunker_wall_pipes", (114, 115, 116, 117), 1)
    n.hang("exhaust_fan", 115, 3, state="off")
    n.hang("downpipe", 118, (1, 4))
    w.hang("factory_safety_sign", 89, 2, symbol="high_voltage")
    e.ivy(92, 1, 3)
    s.ivy(118, 1, 4)
    p.flight((115, 116), -5, 93, "north", 6, "weathered_concrete_stairs")
    for z in (89, 90, 91):
        p.set(RAIL, 114, 1, z, "west")
        p.set(RAIL, 117, 1, z, "east")
    for x in (115, 116):
        p.set(RAIL, x, 1, 92, "south")


def duty_hut(p: Plant) -> None:
    """The loaders' duty room (X50..58, Z20..27) by the end of the siding: plaster, a flat tin roof, a window to each side."""
    ochre = "town_plaster_ochre"
    p.fill(CONCRETE, 50, 0, 20, 58, 0, 27)
    p.ring(ochre, 50, 1, 20, 58, 4, 27)
    p.ring(CONCRETE, 50, 1, 20, 58, 1, 27)
    p.air(51, 1, 21, 57, 4, 26)
    p.fill("town_roof_felt", 50, 5, 20, 58, 5, 27)
    for z in range(20, 28):
        for x in (49, 59):
            p.set("roof_tin_red_slab", x, 5, z, type="bottom")
    n, s = Face(p.f, "north", 20, "hut north"), Face(p.f, "south", 27, "hut south")
    e, w = Face(p.f, "east", 58, "hut east"), Face(p.f, "west", 50, "hut west")
    n.windows(52, 54, 2, 3, "window_sliding", broken=.4)
    s.windows(54, 56, 2, 3, "window_sliding", broken=.3, boarded=.3)
    w.windows(23, 24, 2, 3, "window_sliding", broken=.9)
    e.door(24, 1, "apartment_door")
    for face, a in ((n, 57), (s, 52)):
        face.patch(ochre, ochre + "_worn", a, 3, 4)
    n.hang("downpipe", 57, (1, 4))
    n.hang("electric_meter", 51, 2)
    s.hang("ac_outdoor_unit", 51, 1)
    e.hang("factory_safety_sign", 22, 2, symbol="hard_hat")
    s.ivy(57, 1, 4)


def stages(p: Plant) -> list:
    return [hall_floors, warehouse_floors, boiler_floors, office_floors, well_head, duty_hut, tunnels]
