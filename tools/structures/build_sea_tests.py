"""Generate what the GameTests put out to sea (structure/gametest, not in the jar); each is also the least there is of its kind to copy from.

  - wreck: a coaster on the bed, all of her under water: a hold that is flooded, with a breach in her side and a pocket of air under its deck, and behind a
    door a hold that is dry.
  - long_hull: a hull 150 long and 31 wide in a template of 160x48, four pieces; what a ship of that length needs to be put up (apoc_facility:sea).
  - jetty: a platform on legs of several kinds, which the game takes down to the bed.
  - buoy: a mark a building sets round about it; and stake: one it has on the bed under it.
  - apoc-mobs' sea: a tank of sea water, fourteen deep, to try in what lives in it; and bay: a wider one, seven deep, for what swims in circles.
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from jigsaw_writer import VoxelWorld, export_jigsaw_tiles  # noqa: E402
from nbt_writer import ROOT, StructureBuilder  # noqa: E402
from sea_kit import AIR, Lines, assert_all_in_reach, assert_tight, flood, hull, save  # noqa: E402

A = "apoc_facility:"
DATA = ROOT / "apoc-facility/src/main/resources/data/apoc_facility"
PAINT = {"bottom": "mall_cladding_red", "boot": "mall_cladding_red", "side": "mall_cladding_blue", "deck": "deck_plate"}


def wreck() -> VoxelWorld:
    """X 1..40, Z 1..13, her keel (Y -6) two blocks deep in the ground, whose top is Y -5; the sea may be 14 deep over it, or more."""
    lines = Lines(40, 13, draught=6, side=3, sheer=(1, 0), rake=4, entry=9, run=8)
    w = VoxelWorld(0, 41, -6, 7, 0, 14)
    ship = hull(w, 1, 0, 7, lines, PAINT)
    # A bulkhead with a ship's door in it; aft of it she is dry
    for x, y, z in ship.inside:
        if x == 21:
            w.set(x, y, z, A + "hull_plating")
        elif y == -5:
            w.set(x, y, z, A + "deck_plate")
    w.place_door(21, -4, 7, A + "ship_door", "west")
    # What the dry hold is there to show: things with thin sides, and what can have water in its own cell
    for k in range(2):
        w.set(30 + k, -4 + k, 9, A + "steel_stairs", {"facing": "east", "half": "bottom", "shape": "straight"})
    w.fill(32, -4, 8, 34, -3, 10, A + "tank_shell")
    w.set(24, -4, 9, A + "steel_footlocker", {"facing": "west"})
    w.set(28, -4, 4, A + "crew_locker", {"facing": "south"})
    for z in (1, 13):
        w.set(26, -2, z, A + "porthole", {"facing": "south" if z == 1 else "north"})
    # The flooded one: what is in it, then its breach, then the water. Two layers of air stay under the deck.
    w.set(12, -4, 9, A + "contraband_case", {"facing": "north"})
    w.set(17, -4, 5, A + "steel_stairs", {"facing": "west", "half": "bottom", "shape": "straight"})
    w.set(16, -4, 5, A + "tank_shell")
    breach = [at for at in ship.shell if at[0] in (15, 16) and at[2] > 7 and at[1] in (-3, -4)]
    for at in breach:
        w.set(*at, AIR)
    wet = flood(w, breach, 0)
    assert len(wet) > 100 and max(at[0] for at in wet) < 21
    # Nothing of her is dry on the outside: the sea is over all of it.
    assert_tight(w, w.max_y)
    w.afloat = True
    top = 9                                          # fourteen blocks of water over the ground
    reached = assert_all_in_reach(w, [(15, top, 14)], top, bed=-4, breath=20, dive=8)
    assert (w.audit(locked_seeds=[], entrance_seed=(24, -4, 7), unlocked_targets=[(24, -4, 7), (33, -2, 9)], reached=reached)) == (3, 0)
    return w


def long_hull() -> None:
    """X 0..159, Z 0..47, the waterline Y 0; her bow is to the west, five blocks in, and she is 150 long."""
    lines = Lines(150, 31, draught=7, side=7, sheer=(3, 1), rake=15, entry=44, run=34)
    w = VoxelWorld(0, 159, -8, 12, 0, 47)
    ship = hull(w, 5, 0, 23, lines, PAINT, decks=[(-6, "deck_plate"), (1, "deck_plate")])
    for wall in (39, 80, 119):                       # watertight, a block off the seams
        for x, y, z in ship.inside:
            if x == wall:
                w.set(x, y, z, A + "hull_plating")
    # Open water in the middle of the ice: a hole by her side, kept so by what the template says of it
    w.fill(60, 0, 44, 62, 0, 46, "minecraft:water")
    assert_tight(w, 0)
    w.auto_connect_blocks()
    export_jigsaw_tiles(
        w,
        active_tiles=[(k, 0, 0) for k in range(4)],
        root_tile=(2, 0, 0),
        tile_bounds_fn=lambda tx, ty, tz: (tx * 40, -8, 0, 40, 21, 48),
        tile_of_fn=lambda x, y, z: (x // 40, 0, 0),
        struct_dir=DATA / "structure/gametest/long_hull",
        pool_dir=DATA / "worldgen/template_pool/gametest/long_hull",
        pool_prefix="apoc_facility:gametest/long_hull",
        processor_dir=None,
        processor_prefix="apoc_facility:gametest/long_hull",
        # Not in her middle: her lane goes further out astern than her ice does at the bow.
        anchor_name="long_hull_anchor",
        anchor_local_pos=(20, 0, 24),
        start_ground_level=8,
        spawn_markers=[],
        surgery_beds=[],
        ruin_breaches=0,
        include_ruined=False,
    )


def jetty() -> VoxelWorld:
    """20x20, its boards two over the water, on five legs of a block or a post and one that is none."""
    w = VoxelWorld(0, 19, -2, 2, 0, 19)
    w.fill(0, 2, 0, 19, 2, 19, A + "pier_timber_planks")
    for x, z, leg, props in ((1, 1, "quay_concrete", {}), (18, 1, "pipe_large", {"axis": "y"}), (1, 18, "pier_piling", {"axis": "y"}), (18, 18, "mall_cladding_yellow", {}),
                             (10, 10, "rough_rock", {}), (5, 10, "gantry_steel_truss", {})):
        for y in range(-2, 2):
            wet = {"waterlogged": "true"} if leg == "pipe_large" and y <= 0 else {}
            w.set(x, y, z, A + leg, {**props, **wet})
    return w


def buoy() -> StructureBuilder:
    """3x5x3, its lowest layer three blocks under the top of the water."""
    b = StructureBuilder(3, 5, 3)
    b.fill(1, 0, 1, 1, 1, 1, "minecraft:chain", {"axis": "y", "waterlogged": "true"})
    b.fill(0, 2, 0, 2, 3, 2, A + "tank_shell")
    b.set(1, 4, 1, A + "steel_post", {"axis": "y"})
    # Which way it is turned
    b.set(1, 3, 0, A + "mall_cladding_red")
    return b


def stake() -> StructureBuilder:
    b = StructureBuilder(1, 1, 1)
    b.set(0, 0, 0, "minecraft:gold_block")
    return b


def sea() -> StructureBuilder:
    """21x24x21: a bed of sandstone (Y 0), the water over it to Y 14 behind glass, and nine blocks of air."""
    b = StructureBuilder(21, 24, 21)
    b.clear_air(0, 0, 0, 20, 23, 20)
    b.fill(0, 0, 0, 20, 14, 20, "minecraft:glass")
    b.fill(0, 0, 0, 20, 0, 20, "minecraft:sandstone")
    b.fill(1, 1, 1, 19, 14, 19, "minecraft:water")
    return b


def bay() -> StructureBuilder:
    """37x14x37: as sea, the water to Y 7."""
    b = StructureBuilder(37, 14, 37)
    b.clear_air(0, 0, 0, 36, 13, 36)
    b.fill(0, 0, 0, 36, 7, 36, "minecraft:glass")
    b.fill(0, 0, 0, 36, 0, 36, "minecraft:sandstone")
    b.fill(1, 1, 1, 35, 7, 35, "minecraft:water")
    return b


if __name__ == "__main__":
    save("gametest/wreck", [wreck()], level=-5)
    long_hull()
    save("gametest/jetty", [jetty()])
    buoy().save("gametest", "buoy")
    stake().save("gametest", "stake")
    sea().save("gametest", "sea", module="mobs")
    bay().save("gametest", "bay", module="mobs")
