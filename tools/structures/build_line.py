"""The stations of the last tram's dream (docs/instance-content.md). For now one, in grey: an island platform between the track
that leads on and the one that leads back, and a few houses of a town standing about on the dark level.

Run from the repository root:  python tools/structures/build_line.py
"""
from __future__ import annotations

from pathlib import Path

from nbt_writer import StructureBuilder, big, nbt_string

OUT = Path(__file__).resolve().parents[2] / "apoc-instance/src/main/resources/data/apoc_instance/structure/line"


class Station(StructureBuilder):
    LARGEST = 192       # only the game reads it

    def mark(self, x: int, y: int, z: int, what: str) -> None:
        self.set(x, y, z, "minecraft:structure_block", {"mode": "data"},
                 {"id": nbt_string("minecraft:structure_block"), "mode": nbt_string("DATA"), "metadata": nbt_string(what)})


LAMP = ("minecraft:waxed_copper_bulb", {"lit": "true", "powered": "false"})


def lamp_post(s: Station, x: int, z: int) -> None:
    s.fill(x, 2, z, x, 4, z, "minecraft:dark_oak_fence")
    s.set(x, 5, z, *LAMP)


def house(s: Station, x: int, z: int, w: int, d: int, floors: int, door: str, sunk: int = 0) -> None:
    """Grey walls, windows some of which are lit, a door to the platform's side; {@code sunk} floors of it are under the ground."""
    high = 4 * floors + 1 - 4 * sunk
    s.fill(x, 1, z, x + w - 1, high, z + d - 1, "minecraft:light_gray_concrete")
    s.clear_air(x + 1, 1, z + 1, x + w - 2, high - 1, z + d - 2)
    for y in range(4, high, 4):
        s.fill(x + 1, y, z + 1, x + w - 2, y, z + d - 2, "minecraft:spruce_planks")
        s.clear_air(x + 1, y, z + 1, x + 1, y, z + 3)
    for y in range(2, high, 4):
        for i in range(x + 2, x + w - 2, 3):
            for wall in (z, z + d - 1):
                lit = (i * 7 + y * 3 + wall) % 5 == 0
                s.fill(i, y, wall, i, y + 1, wall, "minecraft:yellow_stained_glass" if lit else "minecraft:gray_stained_glass")
                if lit:
                    s.set(i, y + 1, wall + (1 if wall == z else -1), "minecraft:light", {"level": "11"})
    s.fill(x - 1, high + 1, z - 1, x + w, high + 1, z + d, "minecraft:deepslate_tile_slab", {"type": "bottom"})
    at = x + w // 2
    wall = z + d - 1 if door == "south" else z
    s.clear_air(at, 1, wall, at, 2, wall)


def grey() -> Station:
    s = Station(160, 16, 72)
    on, back = 29, 38                                   # the middles of the two tracks; the platform lies between them
    for middle in (on, back):
        s.fill(0, 0, middle - 1, 159, 0, middle + 1, "minecraft:gravel")
        for x in range(160):
            big(s, "rail_track", x, 1, middle - 1, "east")
    s.fill(58, 1, on + 2, 102, 1, back - 2, "minecraft:smooth_stone")
    s.fill(58, 1, on + 2, 102, 1, on + 2, "minecraft:yellow_terracotta")
    s.fill(58, 1, back - 2, 102, 1, back - 2, "minecraft:yellow_terracotta")
    mid = (on + back) // 2
    for x in (60, 68, 92, 100):
        lamp_post(s, x, mid)
    # A roof over two benches, back to back.
    for x in (74, 86):
        s.fill(x, 2, mid, x, 5, mid, "minecraft:dark_oak_fence")
    s.fill(73, 6, mid - 2, 87, 6, mid + 3, "minecraft:spruce_slab", {"type": "bottom"})
    for x in range(76, 85):
        s.set(x, 2, mid, "minecraft:spruce_stairs", {"facing": "south", "half": "bottom"})
        s.set(x, 2, mid + 1, "minecraft:spruce_stairs", {"facing": "north", "half": "bottom"})
    for x in (76, 84):
        s.set(x, 5, mid, *LAMP)
    # The tree.
    s.fill(64, 2, mid, 64, 6, mid, "minecraft:cherry_log", {"axis": "y"})
    for x in range(61, 68):
        for z in range(mid - 3, mid + 4):
            for y in range(6, 10):
                if (x - 64) ** 2 + (z - mid) ** 2 + 2 * (y - 7) ** 2 <= 11 and s.get(x, y, z)[0] == "minecraft:structure_void":
                    s.set(x, y, z, "minecraft:cherry_leaves", {"persistent": "true", "distance": "1"})
    house(s, 20, 6, 11, 10, 2, "south")
    house(s, 48, 3, 13, 11, 3, "south", 1)
    house(s, 82, 8, 10, 9, 2, "south")
    house(s, 118, 4, 12, 12, 3, "south")
    house(s, 30, 54, 12, 10, 3, "north", 1)
    house(s, 66, 58, 10, 9, 2, "north")
    house(s, 104, 55, 13, 11, 2, "north")
    house(s, 138, 52, 10, 10, 3, "north", 1)
    s.mark(80, 2, on + 3, "gate north")
    s.mark(80, 2, on, "on east")                        # over the rails, in the middle of where the tram stands
    s.mark(80, 2, back, "back west")
    return s


if __name__ == "__main__":
    grey().write_nbt(OUT / "dream_grey.nbt")
