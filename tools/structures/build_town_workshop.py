"""The ironworks by the road, ``town_workshop`` (T1, 36 x 16 x 32, one template): a hall of blue tin with its gable to the
street and a raised roof over the middle for light and smoke, an office leaning on it, a yard behind.

**What happened.** They mend the engines of the fishing boats. The last one stands in the middle of the hall, half open under the
hoist: it was to be ready in the morning. Three men work here: three lockers, three cushions round the table. Two put their boots on and
went. The third stayed at it and slept in the loft; his boots stand by his bed.

One comes in under the bent shutter or by the open bay, by the office from the street, by the back door from the yard, through broken panes,
or up the ladder beside the office and over its roof into the loft. Nothing is locked. Twelve things to search.

    uv run --no-project --python 3.14 python -B -X utf8 tools/structures/build_town_workshop.py
"""
from __future__ import annotations

from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from factory_kit import AIR, Site, dice, export  # noqa: E402
from nbt_writer import loot_marks  # noqa: E402
from room_kit import Rooms, assert_all_in_reach, count  # noqa: E402

BLUE, RUST, WHITE = "town_corrugated_blue", "town_corrugated_rust", "town_plaster_white"
CONCRETE, GRAVEL, SOIL, TIN = "weathered_concrete", "road_gravel_shoulder", "town_soil", "roof_tin_red"
SPAWN_MARKERS = [
    (14, 1, 9),   # under the loft, behind the engine
    (15, 1, 4),   # the yard behind
]
CONTAINERS = 12


def ground(w: Site) -> None:
    """The road, what is paved before the hall, and gravel round it that gives out: beyond it is whatever land the place stands in."""
    # The road comes from nowhere any more: its ends break up, sooner on the far side.
    for x in range(0, 36):
        for z in range(24, 29):
            end = min(x, 35 - x) - (z == 28) * 2 - (z == 24)
            if end < 6 and dice(x // 2, z, 5) * 6 > end:
                continue
            w.put(x, 0, z, GRAVEL if end < 6 and dice(x, z, 6) < .5 else "asphalt_road")
    paved = lambda *cells: [(x, 0, z) for x, z in cells if w.get(x, 0, z)[0] == "apoc_facility:asphalt_road"]
    w.patch("road_cracked", *paved((8, 26), (9, 26), (9, 27), (10, 27), (8, 27), (9, 25), (22, 25), (23, 25), (23, 26), (24, 26), (24, 25), (27, 28), (28, 28), (28, 27), (14, 28), (15, 28)))
    w.patch("road_patched", *paved((16, 25), (17, 25), (16, 26), (17, 26), (18, 26)))
    for x in range(7, 29):
        if x % 3 and w.get(x, 0, 26)[0] == "apoc_facility:asphalt_road":
            w.put(x, 0, 26, "road_line_dashed east")
    # Before the hall, and under it.
    w.box(5, 0, 19, 31, 0, 23, CONCRETE)
    w.box(6, 0, 6, 24, 0, 19, CONCRETE)
    w.box(25, 0, 8, 31, 0, 18, CONCRETE)
    for x in range(8, 16):                                              # what the lathes run on, from the breaker between the bays
        w.put(x, 0, 17, f"cable_trench_grate north variant={int(x == 11)}")
    w.patch("road_cracked", (6, 0, 22), (7, 0, 22), (7, 0, 23), (6, 0, 23), (8, 0, 23), (24, 0, 21), (25, 0, 21), (25, 0, 22), (26, 0, 22), (15, 0, 23), (16, 0, 23))
    w.patch("gutter_grate north", (12, 0, 23), (20, 0, 23), (28, 0, 23))
    for x, z in ((31, 23), (31, 22), (5, 23), (5, 19), (31, 19)):
        w.put(x, 0, z, GRAVEL)
    # Gravel all round and the yard behind, bare earth in it where the scrap lay.
    w.frayed(1, 0, 34, 23, GRAVEL, deep=3)
    earth = ((9, 4), (10, 4), (10, 3), (11, 3), (11, 4), (20, 3), (21, 3), (21, 4), (22, 4), (27, 4), (28, 4), (28, 5), (4, 12), (4, 13), (3, 13), (33, 14), (33, 15))
    w.patch(SOIL, *((x, 0, z) for x, z in earth if w.get(x, 0, z)[0].endswith(GRAVEL)))


def hall(w: Site) -> None:
    """Tin on a frame, on a foot of blocks; x 7..23, z 7..18 inside."""
    w.ring(6, 1, 6, 24, 7, 19, BLUE)
    w.ring(6, 1, 6, 24, 1, 19, "town_block_wall")
    w.clear_air(7, 1, 7, 23, 8, 18)
    w.clear_air(12, 9, 7, 18, 11, 18)
    # The roof: up from the eaves, flat, and a raised middle whose sides are glass.
    # At the back the wall ends under the roof; to the street it stands up before it, a block wider than the hall, and hides the eaves.
    for x, y, side in ((5, 7, "east"), (6, 8, "east"), (7, 9, "east"), (11, 12, "east"), (19, 12, "west"), (23, 9, "west"), (24, 8, "west"), (25, 7, "west")):
        for z in range(6, 19):
            if x != 25 or z < 8:                                        # over the office one walks there
                w.put(x, y, z, f"{TIN}_stairs {side} half=bottom shape=straight")
    w.box(8, 9, 6, 10, 9, 18, TIN), w.box(20, 9, 6, 22, 9, 18, TIN), w.box(12, 12, 6, 18, 12, 18, TIN)
    for x, side in ((11, "west"), (19, "east")):
        w.box(x, 9, 6, x, 11, 18, BLUE)
        w.windows(x, 10, (7, 18), f"window_ribbon {side}", "wwbwwnwbbwww" if x == 11 else "wbbwwwwnwwbw")
    w.box(7, 8, 6, 23, 8, 6, BLUE), w.box(11, 9, 6, 19, 11, 6, BLUE)
    w.box(5, 1, 19, 5, 7, 19, BLUE), w.box(25, 1, 19, 25, 7, 19, BLUE), w.put(5, 1, 19, "town_block_wall"), w.put(25, 1, 19, "town_block_wall")
    w.box(5, 8, 19, 25, 9, 19, BLUE), w.box(10, 10, 19, 20, 12, 19, BLUE)
    for x in range(5, 26):
        w.put(x, 13 if 10 <= x <= 20 else 10, 19, "parapet_cap south")
    for x, z in ((13, 9), (17, 15)):
        w.put(x, 13, z, "roof_vent north")
    w.box(9, 10, 9, 9, 14, 9, "pipe_large axis=y"), w.put(9, 15, 9, "roof_vent north")    # the flue of the forge that was here before the lathes
    w.patch(RUST, *((6, y, z) for y, z in ((5, 8), (6, 8), (6, 9), (5, 9), (2, 17), (3, 17), (2, 18), (3, 18))), (22, 6, 19), (23, 6, 19), (23, 5, 19), (23, 7, 19), (6, 7, 19), (6, 6, 19), (5, 6, 19), (5, 7, 19), (24, 2, 19), (24, 3, 19), (25, 3, 19),
            (18, 12, 19), (20, 10, 19), (20, 12, 19), (19, 12, 19), (20, 11, 19), (23, 9, 19), (24, 9, 19), (24, 8, 19), (17, 6, 6), (18, 6, 6), (18, 5, 6), (17, 5, 6), (24, 6, 13), (24, 7, 13), (24, 7, 14), of=BLUE)
    # The gable to the street: two bays in a frame of concrete, a strip of windows over them, and the name.
    w.box(9, 1, 19, 21, 6, 19, CONCRETE)
    w.clear_air(10, 1, 19, 13, 4, 19), w.clear_air(17, 1, 19, 20, 4, 19)
    w.box(10, 4, 19, 13, 4, 19, "roller_shutter south state=closed"), w.box(10, 3, 19, 13, 3, 19, "roller_shutter south state=bent")
    w.box(17, 4, 19, 20, 4, 19, "roller_shutter south state=open")
    w.windows((10, 20), (7, 8), 19, "window_ribbon south", "wbnwwbbwnwb")
        # The side to the west and the back.
    w.windows(6, (4, 5), (12, 17), "window_ribbon west", "wwbnbw")
    w.windows((13, 18), (7, 8), 6, "window_ribbon north", "wbwwnb")
    w.windows((20, 22), (2, 3), 6, "window_ribbon north", "bwn")
    w.clear_air(10, 1, 6, 10, 2, 6), w.place_door(10, 1, 6, "apoc_facility:ship_door", "north")
    # Two trusses under the roof; the rail of the hoist goes from wall to post.
    for z in (10, 16):
        w.box(7, 8, z, 23, 8, z, "gantry_steel_truss")
    w.box(7, 6, 13, 21, 6, 13, "gantry_steel_truss")
    w.box(21, 1, 13, 21, 5, 13, "steel_post axis=y")


def loft(w: Site) -> None:
    """Along the back wall, one stands there at y 6: a flight by the office's wall, a door onto the office's roof."""
    w.box(7, 5, 7, 23, 5, 10, "pier_timber_planks")
    for x in (12, 17):
        w.box(x, 1, 10, x, 4, 10, "steel_post axis=y")
    for i in range(5):
        w.put(23, 1 + i, 15 - i, "steel_stairs north half=bottom shape=straight")
    w.box(7, 6, 10, 22, 6, 10, "catwalk_railing north")
    w.clear_air(16, 6, 10, 17, 6, 10)                                   # where things were let down to the hall
    w.clear_air(24, 6, 9, 24, 7, 9), w.place_door(24, 6, 9, "apoc_facility:ship_door", "east")


def office(w: Site) -> None:
    """Plaster on blocks, x 26..30 and z 9..17 inside: the room to the street, and the one behind where they ate."""
    w.box(25, 1, 8, 31, 5, 18, WHITE)
    w.clear_air(26, 1, 9, 30, 3, 17)
    w.box(26, 4, 9, 30, 4, 17, "acoustic_ceiling_tile"), w.box(25, 5, 9, 30, 5, 17, "town_roof_felt")
    w.patch(f"{WHITE}_worn", (31, 2, 9), (31, 3, 9), (31, 2, 10), (31, 3, 10), (31, 4, 10), (31, 3, 16), (31, 4, 16), (31, 4, 17), (31, 3, 17), (27, 5, 18), (28, 5, 18), (28, 4, 18), (29, 4, 18), of=WHITE)
    for x in range(26, 32):
        w.put(x, 6, 18, "parapet_cap south"), w.put(x, 6, 8, "parapet_cap north")
    for z in range(9, 18):
        if z != 14:
            w.put(31, 6, z, "parapet_cap east")
    w.box(32, 1, 14, 32, 6, 14, "caged_ladder east")
    # Through from the hall, in from the street, and the wall between the two rooms.
    w.clear_air(24, 1, 17, 25, 2, 17), w.place_door(24, 1, 17, "apoc_facility:hospital_swing_door", "west")
    w.clear_air(29, 1, 18, 29, 2, 18), w.place_door(29, 1, 18, "apoc_facility:sliding_door_wood", "south")
    w.box(26, 1, 12, 30, 3, 12, WHITE)
    w.clear_air(28, 1, 12, 28, 2, 12), w.place_door(28, 1, 12, "apoc_facility:sliding_door_wood", "south")
    w.windows((26, 27), (2, 3), 18, "window_sliding south", "wb")
    w.windows(31, 2, (15, 16), "window_sliding east", "wb")
    w.windows((27, 28), 2, 8, "window_frosted north", "wb")
    w.box(26, 0, 9, 30, 0, 11, "tatami north"), w.box(26, 0, 13, 30, 0, 17, "mall_terrazzo_tile")


def outside(w: Site) -> None:
    # The front: the name, painted on the tin, what hangs on the walls, the lorry they fetched parts with.
    w.big(19, 10, 20, "wall_advert_ironworks south")
    w.box(10, 5, 20, 13, 5, 20, "concrete_canopy south"), w.put(18, 5, 20, "rust_stain_decal south face=wall"), w.put(20, 5, 20, "surface_cracks south face=wall")
    w.put(14, 3, 20, "factory_safety_sign south symbol=overhead_crane"), w.put(16, 2, 20, "electric_meter south")
    w.box(5, 1, 11, 5, 6, 11, "downpipe west"), w.box(5, 1, 18, 5, 6, 18, "downpipe west")
    for x, z in ((9, 21), (14, 21), (21, 21)):
        w.put(x, 1, z, "warning_post south")
    w.big(6, 1, 23, "kei_truck west paint=0", loot_marks(base=16))
    w.big(31, 1, 19, "drink_machine_blue south", loot_marks(base=14))
    w.put(25, 1, 19, "planter south"), w.put(26, 1, 19, "planter south")
    w.put(23, 1, 20, "oil_drum north"), w.put(24, 1, 21, "crate_stack east")
    # To the west: stock that never came in, the fan over the lathes with its rust, the pole and the wire from it.
    w.box(4, 1, 9, 4, 1, 14, "pipe_large axis=z"), w.box(5, 1, 9, 5, 1, 14, "pipe_large axis=z"), w.box(5, 2, 10, 5, 2, 14, "pipe_large axis=z")
    w.put(5, 4, 9, "exhaust_fan west state=off"), w.put(5, 3, 9, "rust_stain_decal west face=wall")
    w.put(3, 1, 17, "utility_pole_base east band=true")
    w.box(3, 2, 17, 3, 9, 17, "utility_pole east sheet=0"), w.put(3, 3, 17, "utility_pole east sheet=4")
    w.put(3, 9, 17, "utility_pole_transformer north"), w.put(3, 10, 17, "utility_pole_arms east")
    w.put(4, 6, 17, "service_drop west"), w.put(5, 6, 17, "service_drop west")
    w.put(8, 4, 5, "exhaust_fan north state=broken"), w.put(8, 3, 5, "rust_stain_decal north face=wall"), w.put(22, 5, 5, "wall_vent north")
    # Behind: a fence of tin sheets, some gone, one down, a gap at either end, and what they kept for its iron.
    for x in range(6, 31):
        high = {13: 2, 14: 0, 15: 1, 22: 2, 23: 2, 27: 1}.get(x, 3)
        if high:
            w.box(x, 1, 1, x, high, 1, "corrugated_sheet north")
    w.box(6, 1, 2, 6, 3, 2, "corrugated_sheet west"), w.box(30, 1, 2, 30, 2, 2, "corrugated_sheet east"), w.box(31, 1, 7, 31, 3, 7, "corrugated_sheet north")
    w.put(14, 1, 2, "roof_debris south")
    # What has grown up since: along the feet of the walls and the edges, never in the bays.
    w.climb("east", (5, 1, 7), (5, 2, 7), (5, 3, 7), (5, 4, 7), (5, 5, 7), (5, 6, 7), (5, 1, 8), (5, 2, 8), (5, 3, 8), (5, 1, 16), (5, 2, 16), (5, 3, 16))
    w.climb("north", (23, 2, 20), (23, 3, 20), (23, 4, 20), (23, 5, 20), (24, 1, 20), (24, 2, 20), (24, 3, 20), (30, 1, 19), (30, 2, 19), (30, 3, 19), (30, 4, 19), (31, 4, 19), (31, 3, 19))
    w.climb("west", (32, 1, 9), (32, 2, 9), (32, 3, 9), (32, 1, 10), (32, 2, 10), (32, 1, 17), (32, 2, 17))
    w.climb("south", (12, 1, 5), (12, 2, 5), (12, 3, 5), (12, 4, 5), (13, 1, 5), (13, 2, 5), (26, 1, 7), (26, 2, 7), (27, 1, 7))
    w.grass((2, 21), (3, 21), (2, 20), (4, 22), (33, 21), (33, 20), (32, 22), (3, 8), (2, 9), (33, 11), (33, 12), (32, 7), (31, 5), (32, 24), (4, 24), (28, 2), (29, 2), (8, 2), (12, 2))
    w.weeds((4, 19), (5, 20), (32, 19), (33, 17), (13, 23), (17, 23), (26, 23), (27, 21), (24, 23), (4, 7), (3, 11), (8, 3), (18, 5), (31, 4), (25, 2), (33, 8), (7, 28), (29, 25), (30, 27), (11, 5))
    for x, z in ((3, 20), (32, 11), (27, 3), (9, 2), (24, 2)):
        w.put(x, 1, z, "shrub north")
    for x, z in ((19, 23), (12, 24), (29, 20)):
        w.put(x, 1, z, "leaf_litter north")
    w.put(21, 1, 25, "moss_carpet_patch east"), w.put(6, 1, 21, "moss_carpet_patch north")


def furnish(w: Site) -> None:
    bays = [(x, 1, z) for x in (*range(10, 14), *range(17, 21)) for z in (17, 18, 20, 21)]
    r = Rooms(w, markers=SPAWN_MARKERS, keep=bays + [(23, 1, 16), (23, 1, 17), (22, 6, 10), (23, 6, 10), (23, 6, 9), (31, 6, 14), (30, 6, 14)])

    # The hall: the engine under the hoist, taken apart from its near end; what came off it laid out in the order it goes back.
    w.big(12, 1, 14, "marine_engine west")
    r.set("chain_hoist", 14, 5, 13, "south")
    r.put("pipe_large_elbow south", 11, 1, 16), r.put("supply_pallet south", 12, 1, 16), r.put("sump_pump south", 13, 1, 16), r.put("mechanical_parts_crate south", 14, 1, 16, loot_marks(base=17))
    r.put("pipe_valve east", 15, 1, 16), r.put("industrial_toolbox north", 16, 1, 16, loot_marks(base=18)), r.put("pipe_large axis=x", 17, 1, 16), r.put("pipe_valve north", 18, 1, 15)
    r.put("floodlight east state=on", 10, 1, 12), r.put("floodlight south state=broken", 17, 1, 11)
    # Two lathes under the west windows, turning towards the light, and the grate their cables lie under.
    r.put("industrial_lathe east", 7, 1, 12), r.put("industrial_lathe east", 7, 1, 15)
    r.put("folding_table east", 7, 1, 17)
    r.put("industrial_shelf north condition=empty x2", 7, 1, 18), r.put("fuel_jerrycan north", 8, 1, 18)
    # Between the bays: the breaker, the clock, what one reaches for in a fire.
    r.set("electric_breaker", 15, 2, 18, "north", state="off"), r.set("bunker_wall_clock", 15, 4, 18, "north", state="off")
    r.set("fire_extinguisher", 14, 1, 18, "north")
    r.put("industrial_shelf north condition=empty x2", 22, 1, 18), r.put("oil_drum north", 21, 1, 18)
    # Under the loft: benches along the back wall, with the shelves of small stuff over them.
    r.put("hardware_shelf south condition=stocked", 7, 1, 7, loot_marks(base=16)), r.put("industrial_shelf south condition=empty", 8, 1, 7), r.put("industrial_shelf south condition=empty", 8, 2, 7)
    r.row("workbench_vise south", 12, 1, 7, 14, 7), r.put("crate_stack south", 15, 1, 7)
    r.set("first_aid_kit", 15, 2, 7, "south", loot_marks(base=18))
    r.set("soviet_gauge_panel", 14, 3, 7, "south", state="off"), r.set("electric_breaker", 12, 3, 7, "south", state="off")
    for y, x0, x1 in ((1, 19, 23), (2, 21, 23)):                        # bar and pipe, by length; the broken pane over it is a way in
        for x in range(x0, x1 + 1):
            r.put("pipe_large axis=x", x, y, 7)
    r.row("pipe_large axis=x", 20, 1, 8, 23, 8)
    r.put("industrial_shelf east condition=collapsed", 7, 1, 9)
    r.put("fuel_jerrycan south", 7, 1, 10), r.put("cable_reel east", 23, 1, 10), r.put("crate_stack west", 23, 1, 11), r.put("paper_box_stack west", 23, 1, 12)
    r.lamps(4, [(10, 9), (15, 9), (21, 9)], broken=[(15, 9)])
    # Up on the walls and under the roof.
    for x in range(8, 23):                                              # pipes from corner to corner: under the loft, behind the lathes, up the office's wall
        r.set("bunker_wall_pipes", x, 4, 7, "south")
    for z in range(8, 19):
        r.set("bunker_wall_pipes", 7, 3, z, "east")
    for z in range(11, 19):
        r.set("bunker_wall_pipes", 23, 7, z, "west")
    r.set("soviet_gauge_panel", 23, 5, 17, "west", state="off"), r.set("electric_breaker", 23, 4, 18, "west", state="broken"), r.set("factory_safety_sign", 23, 5, 15, "west", symbol="hard_hat")
    r.set("exhaust_fan", 23, 6, 16, "west", state="off"), r.set("rust_stain_decal", 23, 5, 16, "west", face="wall"), r.set("life_ring_cabinet", 23, 3, 17, "west")
    for x, how in ((9, "on"), (15, "off"), (20, "broken")):
        r.set("high_bay_lamp", x, 7, 16, "north", state=how)
    for x in range(12, 16):
        r.set("bunker_cable_tray", x, 7, 10, "east")
    # The floor: where one walks, where one does not, and thirty years of oil.
    for z in range(11, 16):
        r.stencil("stripes", 11, 1, z, "east")
    r.stencil("walk", 19, 1, 17, "north")
    for x, z in ((9, 13), (9, 16), (19, 13), (15, 11)):
        r.set("rust_stain_decal", x, 1, z, "north", face="floor")
    r.put("pallet_jack west", 21, 1, 15), r.put("supply_pallet west", 20, 1, 14), r.put("cable_reel south", 19, 1, 10)
    r.set("broken_glass_debris", 8, 1, 14, "east"), r.set("leaf_litter", 13, 1, 17, "north"), r.set("leaf_litter", 18, 1, 18, "west")
    r.set("scattered_papers", 14, 1, 17, "east")

    # The loft: what came off boats and was never fetched, and under the window his bed.
    r.lamps(8, [(9, 8), (21, 8)], broken=[(21, 8)])
    r.put("crate_stack south x2", 8, 6, 7), r.put("crate_stack south", 9, 6, 7), r.put("shipping_crate south", 10, 6, 7, loot_marks(base=19)), r.put("paper_box_stack south", 11, 6, 7)
    r.put("industrial_shelf east condition=empty", 7, 6, 9), r.put("fishing_net_pile south", 7, 6, 7), r.put("fuel_jerrycan east", 7, 6, 8)
    r.put("futon east", 15, 6, 7), r.put("left_behind south thing=bowl", 16, 6, 7), r.put("left_behind south thing=lantern", 13, 6, 7), r.put("left_behind east thing=work_boots", 13, 6, 8)
    r.put("paper_box_stack south", 19, 6, 7), r.put("sump_pump south", 20, 6, 7), r.put("coiled_mooring_rope south", 21, 6, 7), r.put("supply_pallet north", 12, 6, 9)
    r.put("industrial_shelf south condition=empty x2", 22, 6, 7), r.put("industrial_shelf west condition=empty", 23, 6, 7), r.put("coiled_mooring_rope west", 20, 6, 9), r.put("supply_pallet west", 9, 6, 9)
    r.set("bunker_wall_clock", 23, 7, 8, "west", state="off"), r.set("wall_vent", 7, 7, 8, "east")
    r.set("broken_glass_debris", 18, 6, 7, "south"), r.set("leaf_litter", 18, 6, 8, "south")

    # The room to the street: whoever came in with something broken stood here.
    for z in (13, 14, 15):
        r.put("locker east", 26, 1, z, loot_marks(base=15 + (z == 15)))
    r.put("customs_file_cabinet west", 30, 1, 13, loot_marks(base=20)), r.put("desk west bare", 30, 1, 15), r.put("swivel_chair west", 29, 1, 15)
    r.set("bunker_wall_clock", 26, 3, 14, "east", state="off"), r.put("mall_trash_bin west", 30, 1, 17), r.put("tactical_map_table west", 30, 1, 14), r.put("cubicle_partition east", 26, 1, 16), r.set("electric_breaker", 30, 2, 17, "west", state="off")
    r.set("scattered_papers", 29, 1, 16, "east"), r.set("broken_glass_debris", 27, 1, 17, "north")
    r.lamps(3, [(28, 15)], broken=[(28, 15)])
    # Where they ate, the three of them.
    r.put("low_table south", 28, 1, 10)
    for x, z, to in ((27, 10, "east"), (29, 10, "west"), (28, 9, "south")):
        r.put(f"floor_cushion {to}", x, 1, z)
    r.put("tv_old west", 30, 1, 9)
    r.put("kitchen_sink east", 26, 1, 9), r.put("kitchen_counter east", 26, 1, 10)
    r.set("left_behind", 30, 1, 11, "west", thing="lunch_box"), r.set("left_behind", 27, 1, 11, "south", thing="paper_cup")
    r.set("exhaust_fan", 26, 3, 9, "east", state="off"), r.set("bunker_wall_clock", 30, 3, 10, "west", state="broken"), r.set("electric_meter", 30, 2, 11, "west")
    r.lamps(3, [(28, 10)])

    # On the office's roof: washing nobody took in.
    r.put("rooftop_water_tank east", 27, 6, 15)
    r.put("laundry_rack south", 28, 6, 11), r.put("tv_antenna south", 26, 6, 11), r.put("ac_outdoor_unit south", 29, 6, 9)

    # The yard behind.
    r.put("trailer_generator south state=off", 18, 1, 3), r.put("industrial_toolbox south", 19, 1, 3, loot_marks(base=17)), r.put("fuel_jerrycan south", 17, 1, 2)
    r.put("fishing_skiff_wreck east waterlogged=false", 26, 1, 4), r.put("oil_drum south", 10, 1, 2)
    r.put("oil_drum south", 11, 1, 2), r.put("roof_debris south", 20, 1, 5), r.put("pallet_rack south condition=empty", 22, 1, 2), r.put("supply_pallet south", 21, 1, 2)
    r.put("pipe_large axis=x", 8, 1, 5), r.put("wood_debris east", 7, 1, 4)
    r.done()


def build() -> Site:
    w = Site(0, 35, 0, 15, 0, 31)
    ground(w)
    w.clear_air(3, 1, 2, 32, 15, 27)
    hall(w), loft(w), office(w), outside(w), furnish(w)
    w.check()
    way_in = (18, 1, 26)
    unlocked, locked = w.audit(locked_seeds=[], entrance_seed=way_in, unlocked_targets=[
        (18, 1, 17), (12, 1, 17), (10, 1, 9),                          # both bays, before the back door
        (28, 1, 14), (29, 1, 11), (20, 1, 4),                           # the office, the room behind it, the yard
        (18, 6, 9), (26, 6, 10)])                                       # the loft, the office's roof
    assert_all_in_reach(w.cells, w.get, [way_in], w._has_support)
    for name, room in {"hall": (7, 1, 7, 23, 18), "loft": (7, 6, 7, 23, 10), "office": (26, 1, 13, 30, 17), "back room": (26, 1, 9, 30, 11)}.items():
        print(f"  {name}: {count(w, *room)}")
    assert (unlocked, locked) == (CONTAINERS, 0), f"{unlocked} to search and {locked} locked, not {CONTAINERS} and 0"
    return w


if __name__ == "__main__":
    export(build(), "town_workshop", SPAWN_MARKERS)
