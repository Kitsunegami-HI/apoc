"""Generate the oyster rafts (oyster_raft, 34x13x26, one piece, three dressings; afloat, apoc_facility:sea).

Three rafts of timber on oil drums, planks from one to the next, and on the middle one a shed of rusty tin. Somebody was in the middle of a
day's work: a long table to open oysters at, two stools, a heap of shells by each, one high and one low. Under the rafts hang the ropes they grow on,
twelve; eleven trail off with the current, and one hangs straight down, taut. At its end, six blocks under, is a sealed case that has nothing to do with oysters.
Which rope it is differs from dressing to dressing. Four things to search, one spawn marker, no locks.

X 0..33, Y -6..6 (Y=0 is the top block of the water), Z 0..25. The deck is half a block over the water; from the water one gets up at the landings.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fitter import Fitter  # noqa: E402
from jigsaw_writer import VoxelWorld  # noqa: E402
from nbt_writer import loot_marks  # noqa: E402
from sea_kit import assert_all_in_reach, assert_tight, save  # noqa: E402

A, AIR = "apoc_facility:", "minecraft:air"
# In the shed, three times in ten.
MARKERS = [(17, 2, 10, {"chance": 0.3})]
# The rafts: from x to x, from z to z. Nobody laid them out with a ruler.
RAFTS = [(1, 10, 3, 24), (12, 21, 0, 25), (23, 32, 1, 21)]
# Where the ropes are tied, four to a raft.
ROPES = [(4, 6), (7, 11), (4, 16), (7, 21), (15, 2), (18, 3), (15, 20), (18, 22), (26, 4), (29, 9), (26, 14), (29, 18)]
TAUT = (3, 6, 9)


def raft(w: VoxelWorld, x0: int, x1: int, z0: int, z1: int) -> None:
    """Beams along and across with open water between them, a drum under every other crossing."""
    along, across = range(x0, x1 + 1, 3), [*range(z0, z1 - 2, 5), z1]
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            if x in along or z in across:
                w.set(x, 1, z, A + "pier_timber_slab", {"type": "bottom"})
    for i, x in enumerate(along):
        for k, z in enumerate(across):
            if (i + k) % 2 == 0 or i in (0, 3):
                w.set(x, 0, z, A + "oil_drum", {"facing": "north" if k % 2 else "east", "waterlogged": "true"})


def rope(w: VoxelWorld, x: int, z: int, taut: bool) -> None:
    """From under its beam: straight down, or off to the south with the others (steel_cable: RopeBlock)."""
    def length(y: int, zz: int, rise: int) -> None:
        w.set(x, y, zz, A + "steel_cable", {"facing": "north", "height": "0", "rise": str(rise), "waterlogged": "true"})
    if taut:
        for y in range(0, -6, -1):
            length(y, z, 9)
        w.set(x, -6, z, A + "contraband_case", {"facing": "south", "waterlogged": "true"}, loot_marks(base=26))
        # Made fast behind it: the case is lower than its cell.
        w.set(x, -6, z - 1, A + "steel_cable", {"facing": "south", "height": "3", "rise": "9", "waterlogged": "true"})
    else:
        length(0, z, 9)
        for k in range(3):
            length(-1 - k, z + k, 8)
        length(-4, z + 3, 8)


def landing(w: VoxelWorld, x: int, z0: int, z1: int) -> None:
    for z in range(z0, z1 + 1):
        w.set(x, 0, z, A + "pier_timber_slab", {"type": "top", "waterlogged": "true"})


def shed(w: VoxelWorld) -> None:
    """X 13..20, Z 6..12 on the middle raft's boarded part; the floor is Y=1."""
    w.fill(12, 1, 5, 21, 1, 18, A + "pier_timber_planks")
    w.clear_air(12, 2, 5, 21, 4, 18)
    w.fill(13, 2, 6, 20, 4, 12, A + "town_corrugated_rust")
    w.fill(13, 5, 6, 20, 5, 8, A + "town_corrugated_rust")
    w.clear_air(14, 2, 7, 19, 4, 11)
    w.clear_air(14, 5, 7, 19, 5, 8)
    # A lean-to roof, lower to the south
    w.fill(12, 6, 5, 21, 6, 8, A + "roof_tin_red")
    w.fill(12, 5, 9, 21, 5, 13, A + "roof_tin_red")
    for x in (12, 21):
        w.fill(x, 5, 5, x, 5, 8, AIR)
    w.place_door(15, 2, 12, "minecraft:spruce_door", "south")


def furnish(w: VoxelWorld) -> None:
    f = Fitter(w, [m[:3] for m in MARKERS])
    # The table, with whoever sat at its two ends, and what each had done
    f.put("folding_table", (16, 18), 2, 8, "south")
    f.put("bar_stool", [15, 19], 2, 8, "south")
    f.put("stone_rubble", 15, 2, 7, "south", size="large")
    f.put("stone_rubble", 19, 2, 7, "south", size="small")
    f.put("bath_bucket", 18, 3, 8, "south")
    f.put("water_jerrycan", 16, 2, 7, "south")
    f.put("chest_freezer", 14, 2, 9, "east", loot_marks(base=12))
    f.put("industrial_toolbox", 14, 2, 10, "east", loot_marks(base=14))
    f.put("fishing_net_pile", 19, 2, 11, "west")
    f.windows("window_sliding", 20, (3, 4), (9, 10), "east", broken=(1,))
    f.over("minecraft:lantern", 17, 4, 10, hanging="true", waterlogged="false")
    # On the boards outside
    f.put("shipping_crate", 20, 2, 14, "south", loot_marks(base=12))
    f.put("crate_stack", 21, 2, 14)
    f.put("life_ring_cabinet", 18, 3, 13, "south")
    f.put("fish_drying_rack", [13, 14], 2, 18, "south")
    f.put("fishing_net_pile", 21, 2, 17, "west")
    f.put("coiled_mooring_rope", 12, 2, 15, "east")
    f.put("oil_drum", 12, 2, [6, 7], "west")
    f.put("mooring_bollard", [12, 21], 2, 18, "south")
    f.done()


def build(dressing: int) -> VoxelWorld:
    w = VoxelWorld(0, 33, -6, 6, 0, 25)
    w.afloat = True
    for one in RAFTS:
        raft(w, *one)
    # Planks from raft to raft
    for x, z in ((11, 8), (11, 9), (11, 18), (22, 11), (22, 12), (22, 6)):
        w.set(x, 1, z, A + "pier_timber_slab", {"type": "bottom"})
    landing(w, 0, 12, 14)
    landing(w, 33, 9, 11)
    landing(w, 11, 24, 25)
    shed(w)
    furnish(w)
    for i, (x, z) in enumerate(ROPES):
        assert w.get(x, 1, z)[0] == A + "pier_timber_slab", f"The rope at {(x, z)} hangs from nothing"
        rope(w, x, z, i == TAUT[dressing])
    assert_tight(w, 0)
    reached = assert_all_in_reach(w, [(0, 0, 0)], 0)
    searched = w.audit(locked_seeds=[], entrance_seed=(12, 2, 16), unlocked_targets=[(17, 2, 10), (16, 2, 16), (1, 2, 24), (32, 2, 1)], reached=reached)
    assert searched == (4, 0), f"Expected 4 things to search, got {searched}"
    return w


if __name__ == "__main__":
    save("oyster_raft", [build(n) for n in range(len(TAUT))], MARKERS)
