"""A rough sketch of the prologue's street, to walk its first eight steps in; the real one comes later. From the repository's root:

    uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/prologue_street.py

A road from west to east in a hollow whose banks hide that there is nothing beyond. On it, from the west: the lorry on its side
one wakes in; a shut row of shops with one asleep against it; the quarantined building of apoc-facility, by whose upper floor
one gets round a wall across the road; its roadside clinic, with a surgery bed; and over the road from that a guard's room
with a yard behind it. The buildings are the scripts' of tools/structures, block for block, but for what is changed below.
One template, larger than a structure block saves: the game reads it all the same.

Heights: the ground is block y = 3, so one stands at 4, and both buildings' y = 0 is 3. Bedrock under it, barriers round it.
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/structures"))
import build_clinic  # noqa: E402
import build_quarantined_building  # noqa: E402
from nbt_writer import StructureBuilder, big, nbt_string  # noqa: E402

OUT = ROOT / "apoc-instance/src/main/resources/data/apoc_instance/structure/prologue/street.nbt"
WIDE, HIGH, DEEP = 160, 34, 64
GROUND, WALK = 3, 4
F = "apoc_facility:"
# The road, its two kerbs, and where each building's corner is.
ROAD = (44, 49)
HOUSE, CLINIC = (56, 10), (112, 16)


class Street(StructureBuilder):
    LARGEST = 160


def mark(b: Street, x: int, y: int, z: int, text: str) -> None:
    b.set(x, y, z, "minecraft:structure_block", {"mode": "data"}, {"id": nbt_string("minecraft:structure_block"), "mode": nbt_string("DATA"), "metadata": nbt_string(text)})


def box(b: Street, x: int, y: int, z: int, facing: str, look: str, kind: str) -> None:
    """A box of apoc-raid's to search, with what the prologue wants in it; on a wall for the first-aid one."""
    name = "apoc_raid:wall_container" if look == "first_aid" else "apoc_raid:loot_container"
    b.set(x, y, z, name, {"facing": facing} if look == "first_aid" else {"facing": facing, "look": look},
          {"id": nbt_string(name), "type": nbt_string(f"apoc_instance:prologue_{kind}")})


def bank(x: int, z: int) -> int:
    """How high the ground is over the road's: rising to the edges, the last of it too steep to climb."""
    edge = min(x, WIDE - 1 - x, z, DEEP - 1 - z)
    return 14 if edge <= 2 else max(0, 9 - edge)


def ground(b: Street) -> None:
    for x in range(WIDE):
        for z in range(DEEP):
            b.set(x, 0, z, "minecraft:bedrock")
            if x in (0, WIDE - 1) or z in (0, DEEP - 1):
                b.fill(x, 1, z, x, HIGH - 1, z, "minecraft:barrier")
                continue
            top = GROUND + bank(x, z)
            b.fill(x, 1, z, x, top - 1, z, "minecraft:dirt")
            b.set(x, top, z, F + "town_turf")
            b.clear_air(x, top + 1, z, x, HIGH - 1, z)
            if (x * 7 + z * 13) % 11 == 0 and bank(x, z) and bank(x, z) < 14:
                b.set(x, top + 1, z, F + "dry_grass")
    b.fill(9, GROUND, ROAD[0], WIDE - 10, GROUND, ROAD[1], F + "asphalt_road")
    b.fill(9, GROUND, 46, WIDE - 10, GROUND, 46, F + "road_line_dashed", {"facing": "east"})
    for z in (ROAD[0] - 1, ROAD[1] + 1):
        b.fill(9, GROUND, z, WIDE - 10, GROUND, z, F + "sidewalk_paver")


def lorry(b: Street) -> None:
    """On its side across the road, its load space to the west and its cab to the east; out by where the windscreen was."""
    shell, cab = F + "shipping_container_green", F + "hull_plating"
    b.fill(12, GROUND, 44, 20, GROUND + 4, 49, shell)
    b.fill(20, GROUND, 44, 24, GROUND + 4, 49, cab)
    b.clear_air(13, WALK, 45, 19, WALK + 2, 48)
    b.clear_air(21, WALK, 45, 23, WALK + 2, 48)
    b.clear_air(20, WALK, 46, 20, WALK + 1, 47)
    b.clear_air(24, WALK, 46, 24, WALK + 1, 47)
    b.set(17, WALK + 2, 47, F + "industrial_lamp", {"facing": "south", "state": "on"})
    b.set(22, WALK + 2, 46, F + "industrial_lamp", {"facing": "south", "state": "broken"})
    box(b, 17, WALK + 1, 45, "south", "first_aid", "bandages")
    for x, z in ((14, 47), (18, 48), (22, 45)):
        b.set(x, WALK, z, F + "scattered_papers", {"facing": "north"})
    b.set(14, WALK, 46, F + "blood_decal", {"amount": "1"})
    mark(b, 13, WALK, 46, "gate east")
    mark(b, 22, WALK, 47, "front_seat west")
    # What else was in the convoy.
    big(b, "bus_wreck", 38, WALK, 51, "east", over=True)
    big(b, "kei_van", 52, WALK, 48, "north")


def shops(b: Street) -> None:
    """Shut, and nothing in them; against the front of the second one is asleep."""
    b.fill(28, WALK, 34, 46, WALK + 5, 42, F + "town_plaster_ochre")
    b.fill(28, WALK + 6, 34, 46, WALK + 6, 42, F + "weathered_concrete")
    for x0 in (30, 36, 42):
        b.fill(x0, WALK, 42, x0 + 2, WALK + 1, 42, F + "roller_shutter", {"facing": "south", "state": "closed"})
    # One who walks wakes it from eight blocks off: the axe is further, and so is where she says to stop.
    b.set(27, WALK, 43, F + "crate_stack")
    b.set(28, WALK, 43, F + "fire_extinguisher", {"facing": "south"})
    mark(b, 29, WALK, 43, "axe south")
    mark(b, 41, WALK, 43, "sleeper south")


def put_down(b: Street, building: StructureBuilder, corner: tuple[int, int]) -> None:
    for (x, y, z), (name, props, nbt) in building.cells.items():
        if name != "minecraft:structure_void":
            b.set(corner[0] + x, GROUND + y, corner[1] + z, name, props, nbt)


def house(b: Street) -> None:
    """The quarantined building: the flat on the left upstairs has its wall broken open, and its floor will not hold."""
    put_down(b, build_quarantined_building.build_variant("woodland"), HOUSE)

    def at(x: int, y: int, z: int) -> tuple[int, int, int]:
        return HOUSE[0] + x, GROUND + y, HOUSE[1] + z

    def fill(a: tuple[int, int, int], c: tuple[int, int, int], name: str, props: dict | None = None) -> None:
        b.fill(*at(*a), *at(*c), name, props)

    concrete, planks = F + "weathered_concrete", "minecraft:spruce_planks"
    # Nobody climbs it from without: the lowest of the scaffolding has been taken down.
    for x in range(2, 34):
        for z in range(3, 27):
            for y in range(1, 6):
                if b.get(*at(x, y, z))[0] == F + "steel_scaffolding":
                    b.set(*at(x, y, z), "minecraft:air")
    # Nor out by the roof: its hatch is closed.
    fill((20, 12, 12), (25, 12, 12), concrete)
    # The ward under the flat: shut off from the lobby, and full of what has come down before.
    fill((22, 2, 14), (26, 5, 22), "minecraft:air")
    fill((21, 2, 16), (21, 3, 16), concrete)
    for x, high in ((22, 3), (23, 2), (24, 1)):
        fill((x, 2, 15), (x, 1 + high, 17), concrete if x == 22 else "minecraft:cobblestone")
    b.set(*at(25, 2, 16), F + "concrete_rubble", {"facing": "south", "size": "medium"})
    b.set(*at(23, 5, 19), F + "industrial_lamp", {"facing": "south", "state": "on"})
    # Out of the ward to the east.
    fill((27, 2, 19), (28, 4, 20), "minecraft:air")
    fill((28, 1, 19), (28, 1, 20), concrete)
    box(b, *at(26, 2, 22), "north", "supply", "splints")
    mark(b, *at(25, 2, 20), "pit")
    # The flat, cleared, and the way out of it one is sent by: over boards and down to the ground on the far side.
    fill((21, 8, 15), (26, 11, 22), "minecraft:air")
    b.set(*at(23, 11, 20), F + "industrial_lamp", {"facing": "south", "state": "on"})
    fill((27, 8, 19), (28, 10, 20), "minecraft:air")
    fill((28, 7, 19), (29, 7, 20), planks)
    fill((30, 5, 19), (30, 5, 20), planks)
    fill((31, 3, 19), (31, 3, 20), planks)
    fill((32, 1, 19), (32, 1, 20), planks)
    mark(b, *at(24, 8, 18), "flat east")
    mark(b, *at(17, 1, 32), "tunnel north")


def wall_across(b: Street) -> None:
    """From one cliff to the other, but for the building: five blocks over the ground wherever that is."""
    x = HOUSE[0] + 27
    for z in range(3, DEEP - 3):
        if HOUSE[1] + 5 <= z <= HOUSE[1] + 24:
            continue
        top = GROUND + bank(x, z)
        b.fill(x, top + 1, z, x, top + 5, z, F + "weathered_concrete")
        b.set(x, top + 6, z, F + "razor_wire", {"facing": "east"})
    for z in (44, 48):
        b.set(x - 1, WALK, z, F + "jersey_barrier", {"facing": "west"})
    big(b, "kei_car", x - 6, WALK, 45, "west")


def clinic(b: Street) -> None:
    put_down(b, build_clinic.build_variant("woodland"), CLINIC)

    def at(x: int, y: int, z: int) -> tuple[int, int, int]:
        return CLINIC[0] + x, GROUND + y, CLINIC[1] + z

    mark(b, *at(20, 1, 19), "clinic west")
    b.set(*at(16, 2, 12), "minecraft:air")
    mark(b, *at(16, 2, 12), "lobby north")
    mark(b, *at(18, 3, 14), "window south")
    box(b, *at(16, 2, 10), "south", "supply", "dressings")
    # What is for her when she is burnt, on the wall by the window to the pharmacy; she lies on the porch then.
    box(b, *at(19, 3, 10), "south", "first_aid", "burn_dressings")
    mark(b, *at(16, 2, 17), "porch south")
    # In the bay a surgery bed in place of the field table, and a kit in the corner by its foot.
    b.set(*at(24, 2, 12), "apoc_medical:surgery_bed", {"facing": "west", "part": "head"})
    b.set(*at(25, 2, 12), "apoc_medical:surgery_bed", {"facing": "west", "part": "foot"})
    box(b, *at(27, 2, 14), "north", "supply", "surgery_kit")
    mark(b, *at(23, 2, 11), "bay south")


def guard_room(b: Street) -> None:
    """Over the road from the clinic: a room with its door gone, and behind it a yard, walled, that they come in to at the far end."""
    x0, x1, z0, z1, wall, block = 119, 127, 51, 57, F + "town_plaster_grey", F + "town_block_wall"
    end = 150
    # Level ground for both, cut into the bank.
    b.fill(x0, GROUND, z0, end, GROUND, z1, F + "town_soil")
    b.clear_air(x0, WALK, z0, end, WALK + 7, z1)
    b.fill(x0, WALK, z0, x1, WALK + 2, z1, wall)
    b.fill(x0, WALK + 3, z0, x1, WALK + 3, z1, F + "weathered_concrete")
    b.clear_air(x0 + 1, WALK, z0 + 1, x1 - 1, WALK + 2, z1 - 1)
    b.fill(x0 + 1, GROUND, z0 + 1, x1 - 1, GROUND, z1 - 1, F + "weathered_concrete")
    b.clear_air(122, WALK, z0, 122, WALK + 1, z0)
    b.clear_air(x1, WALK, 54, x1, WALK + 1, 54)
    b.fill(124, WALK + 1, z0, 125, WALK + 1, z0, F + "mall_storefront_glass")
    b.set(123, WALK + 2, 54, F + "industrial_lamp", {"facing": "south", "state": "on"})
    b.set(125, WALK, 56, F + "office_desk", {"facing": "north"})
    b.set(125, WALK + 1, 56, F + "crt_monitor", {"facing": "north"})
    b.set(125, WALK, 55, F + "swivel_chair", {"facing": "south"})
    b.set(120, WALK, 52, F + "crew_locker", {"facing": "south"})
    b.set(124, WALK, 56, F + "scattered_papers", {"facing": "north"})
    for x, z, amount in ((121, 55, "3"), (122, 54, "1")):
        b.set(x, WALK, z, F + "blood_decal", {"amount": amount})
    mark(b, 121, WALK, 54, "guard west")
    # The yard: walls either side of it, and one across that has a gap in it; past that is where they come from.
    for z in (z0, z1):
        b.fill(x1 + 1, WALK, z, end, WALK + 2, z, block)
    b.fill(end, WALK, z0, end, WALK + 2, z1, block)
    b.fill(137, WALK, z0, 137, WALK + 2, z1, block)
    b.clear_air(137, WALK, 53, 137, WALK + 2, 55)
    b.set(137, WALK + 2, 53, block)
    b.set(136, WALK, 52, F + "concrete_rubble", {"facing": "west", "size": "medium"})
    b.set(131, WALK, 56, F + "crate_stack")
    b.set(133, WALK, 52, F + "oil_drum", {"facing": "south"})
    mark(b, 141, WALK, 54, "yard west")
    # Down the road from the porch, for the one that runs up to it.
    mark(b, 146, WALK, 46, "far_road west")


def main() -> None:
    b = Street(WIDE, HIGH, DEEP)
    ground(b)
    lorry(b)
    shops(b)
    house(b)
    clinic(b)
    guard_room(b)
    wall_across(b)
    # It is put up in nothing: the air need not be said.
    for pos, (name, _, _) in b.cells.items():
        if name == "minecraft:air":
            b.cells[pos] = ("minecraft:structure_void", {}, None)
    b.write_nbt(OUT)


if __name__ == "__main__":
    main()
