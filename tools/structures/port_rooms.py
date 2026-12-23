"""What stands in the rooms of the container port (build_container_port.py builds the shells and calls furnish()).

Coordinates are the port's own: X 0..159 from west to east, Z 0..159 from the land (north) to the sea, walk levels Y=1 (yard,
ground floors), 6, 11 and 16 above, -5 (utility level), -3 (holds), 2, 7, 12 and 17 (ship). A room's searched containers are set
here with its props, each with its loot marks; how many there are is pinned by the GameTests (134 open, 18 behind doors).
"""
from __future__ import annotations

from fitter import A, AIR, Fitter
from nbt_writer import loot_marks, tall_machine


# ---------------------------------------------------------------------------------------------------------------- the north side

def garage(f: Fitter) -> None:
    """Vehicle and boat repair (X7..28, Z14..28): a pilot boat was being patched for a way out that nobody took."""
    # Walls of concrete to the breast, sheet iron over it; a strip of windows under the roof
    f.skin("weathered_concrete", "quay_concrete", (6, 29), (1, 2), (13, 29))
    f.skin("weathered_concrete", "town_corrugated_rust", (6, 29), (3, 7), (13, 29))
    for x in (6, 29):
        for z in (13, 29):
            f.over("weathered_concrete", x, (1, 7), z)
    f.over("town_roof_felt", (7, 28), 7, (14, 28))
    f.windows("window_ribbon", (9, 26), 5, 13, "north", broken=(2, 3, 9, 14), boarded=(6, 12))
    f.windows("window_ribbon", 6, 5, (16, 26), "west", broken=(1, 7), boarded=(4,))
    f.windows("window_ribbon", (9, 26), 5, 29, "south", broken=(4, 11, 12), boarded=(8,))
    for x in (11, 24):
        f.put("roof_vent", x, 8, 19)
    f.put("exhaust_fan", 21, 4, 12, "north", state="off")
    # The two shutters: one stuck half way, one up
    f.put("roller_shutter", 29, 4, (16, 20), "east", state="closed")
    f.put("roller_shutter", 29, 3, (16, 20), "east", state="half")
    f.put("roller_shutter", 29, (1, 2), (16, 20), "east", state="open")
    f.put("roller_shutter", 29, (1, 4), (23, 26), "east", state="open")
    f.over("stencil_decal", 30, 3, 21, "east", face="wall", kind="2")
    f.over("stencil_decal", 30, 3, 22, "east", face="wall", kind="3")
    # The boat on its cradle under the hoist, staging along its side
    for z in (19, 22):
        f.put("pier_timber_planks", (10, 13), 1, z)
    f.w.place_fishing_skiff_wreck(11, 2, 19, "north", waterlogged=False)
    f.put("chain_hoist", 12, 5, 21, "south")
    f.put("steel_scaffolding", 14, 1, (20, 21))
    f.put("industrial_toolbox", 14, 1, 22, "east", loot_marks(base=20))
    f.put("wood_debris", 9, 1, 20, "east")
    f.put("fuel_jerrycan", 10, 1, 20, "west")
    f.put("cable_reel", 9, 1, 23, "south")
    # South wall: benches, under the window
    f.put("workbench_vise", (15, 17), 1, 28, "north")
    f.put("fire_extinguisher", 20, 2, 28, "north")
    f.put("marine_junction_cabinet", 18, 1, 28, "north", loot_marks(base=20))
    f.put("hardware_shelf", (19, 21), 1, 28, "north", condition="empty")
    f.put("bar_stool", 16, 1, 27, "south")
    # South-west: the parts cage, the best of the room at its back
    f.put("wire_mesh_fence", (7, 10), (1, 3), 24)
    f.put("wire_mesh_fence", 13, (1, 3), (24, 28))
    f.put("wire_mesh_fence", 12, 3, 24)
    f.put("wire_mesh_fence", 11, 3, 24)
    f.put("mechanical_parts_crate", 7, 1, 28, "north", loot_marks(base=20))
    f.put("cargo_rack", (8, 10), 1, 28, "north", condition="empty")
    f.put("cargo_rack", (7, 11), 2, 28, "north", condition="empty")
    f.put("cargo_rack", 11, 1, 28, "north", loot_marks(base=18), condition="stocked")
    f.put("paper_box_stack", 12, 1, 28, "north")
    f.put("cable_reel", 7, 1, 26, "east")
    # North-west: lockers and the day's coffee; north-east: oil and fuel
    f.put("crew_locker", 7, 1, 14, "south", loot_marks(base=18))
    f.put("mall_trash_bin", 8, 1, 14, "south")
    f.put("folding_table", (9, 10), 1, 14, "south")
    f.put("folding_chair", 9, 1, 15, "north")
    f.put("military_bulletin_board", 10, 2, 14, "south")
    f.put("oil_drum", (25, 27), 1, 14, "south")
    f.put("oil_drum", 26, 2, 14, "south")
    f.put("fuel_pipe_manifold", 28, 1, 14, "west")
    f.put("fuel_jerrycan", 24, 1, 14, "south")
    f.put("electric_breaker", 18, 2, 14, "south", state="on")
    f.put("bunker_wall_pipes", (19, 23), 3, 14, "south")
    # West wall: racks two high
    f.put("cargo_rack", 7, (1, 2), (17, 21), "east", condition="empty")
    f.put("crate_stack", 7, 1, 23)
    # The middle: a stripped generator on its pallet, and the forklift that never came back
    f.put("supply_pallet", (17, 18), 1, 24, "north")
    f.put("field_generator", 17, 1, 23, "north", state="broken")
    f.put("crate_stack", 19, 1, 24)
    f.put("oil_drum", 16, 1, 24, "north")
    f.w.place_forklift_wreck(22, 1, 18, "east")
    f.put("pallet_rack", (23, 27), 1, 28, "north", condition="empty")
    f.put("pallet_rack", (24, 25), 2, 28, "north", condition="loaded")
    f.put("pallet_jack", 24, 1, 26, "north")
    # Between the two shutters, and a trestle by the north wall
    f.put("crate_stack", 27, 1, (21, 22))
    f.put("crate_stack", 27, 2, 22)
    f.put("oil_drum", 26, 1, 22, "west")
    f.put("steel_scaffolding", (14, 15), 1, 16)
    f.put("wood_debris", 16, 1, 16, "north")
    f.put("ash_scorch_decal", (15, 16), 1, 18, "north")
    f.put("scattered_papers", 11, 1, 16, "north")
    f.put("concrete_rubble", 28, 1, 28, "north", size="medium")
    f.put("industrial_lamp", 15, 6, 17, "south", state="on")
    f.put("industrial_lamp", 21, 6, 25, "south", state="on")
    f.put("industrial_lamp", 26, 6, 17, "south", state="on")
    f.put("industrial_lamp", 9, 6, 26, "south", state="broken")


def weigh_office(f: Fitter) -> None:
    """The weighbridge clerk's hut (X47..57, Z21..25): two desks at the windows over the plate, a lorry still on it."""
    f.skin("weathered_concrete", "town_plaster_ochre", (46, 58), (1, 5), (20, 26))
    f.skin("town_plaster_ochre", "town_plaster_ochre_worn", (55, 58), (1, 3), (24, 26))
    f.over("quay_concrete", (46, 58), 0, (20, 26))
    f.over("town_roof_felt", (47, 57), 5, (21, 25))
    for x in range(46, 59):
        f.put("cornice", x, 5, 19, "north")
    f.windows("window_sliding", (48, 50), (2, 3), 20, "north", broken=(2, 3))
    f.windows("window_sliding", (54, 56), (2, 3), 20, "north", broken=(5,))
    f.windows("window_sliding", 46, (2, 3), (22, 24), "west", boarded=(2, 3))
    f.windows("window_sliding", 58, (2, 3), (22, 24), "east", broken=(0,))
    f.put("window_box_ac", 49, 1, 19, "north")
    f.put("electric_meter", 47, 1, 19, "north")
    f.put("downpipe", 58, (1, 4), 19, "north")
    f.desk(48, 1, 21, "south", chair=False)
    f.desk(49, 1, 21, "south", "radio_station")
    f.put("office_desk", 50, 1, 21, "south")
    f.put("office_desk", 54, 1, 21, "south")
    f.desk(55, 1, 21, "south")
    f.put("office_desk", 56, 1, 21, "south")
    f.put("customs_file_cabinet", 47, 1, 25, "north", loot_marks(base=20))
    f.put("steel_bookshelf", (48, 50), 1, 25, "north", condition="empty")
    f.put("water_dispenser_military", 51, 1, 25, "north")
    f.put("waiting_bench", (53, 54), 1, 25, "north")
    f.put("mall_trash_bin", 55, 1, 25, "north")
    f.put("paper_box_stack", 56, 1, 25, "north")
    f.put("industrial_toolbox", 57, 1, 25, "north", loot_marks(base=18))
    f.put("bunker_wall_clock", 52, 3, 25, "north", state="broken")
    f.put("military_bulletin_board", 57, 2, 21, "west")
    f.put("scattered_papers", 49, 1, 23, "north")
    f.put("scattered_papers", 55, 1, 24, "east")
    f.put("mall_ceiling_light", 49, 4, 23, "north", state="on")
    f.put("mall_ceiling_light", 55, 4, 23, "north", state="broken")
    # The plate, and the queue that ended there
    f.over("deck_plate", (44, 58), 0, (14, 18))
    f.over("quay_hazard_curb", (44, 58), 0, 13, "north")
    f.over("quay_hazard_curb", (44, 58), 0, 19, "south")
    f.put("standing_board", 45, 1, 20, "west")
    f.put("traffic_cone", [43, 59], 1, 14, "north")
    f.put("traffic_cone", 59, 1, 18, "north")


def gatehouse(f: Fitter) -> None:
    """The gate guard's house (X105..121, Z13..24): the duty room with its cage, and the bunk room behind the wall at X114."""
    f.over("quay_concrete", (104, 122), 0, (12, 25))
    f.over("town_roof_felt", (105, 121), 5, (13, 24))
    f.skin("weathered_concrete", "quay_concrete", (104, 122), 1, (12, 25))
    f.skin("weathered_concrete", "town_plaster_grey", (104, 122), (2, 5), (12, 25))
    f.skin("town_plaster_grey", "town_plaster_grey_worn", (117, 122), (2, 3), 25)
    f.skin("town_plaster_grey", "town_plaster_grey_worn", 122, (2, 4), (12, 16))
    f.windows("window_sliding", (117, 119), (2, 3), 25, "south", boarded=(0, 1, 2, 3), broken=(5,))
    f.windows("window_sliding", 122, (2, 3), (19, 21), "east", boarded=(4, 5), broken=(1,))
    f.windows("window_sliding", (107, 109), (2, 3), 25, "south", boarded=range(6))
    f.put("concrete_pilaster", [104, 122], (1, 4), 26, "south")
    f.put("cornice", [*range(104, 110), 120, 121, 122], 5, 26, "south")
    f.put("cornice", 123, 5, [*range(12, 23), 24, 25], "east")
    f.put("caged_ladder", 123, (1, 4), 23, "east")
    f.put("window_box_ac", 123, 1, 20, "east")
    f.put("electric_meter", 123, 2, 14, "east")
    f.put("stencil_decal", 111, 3, 26, "south", face="wall", kind="9")
    # Slits to shoot from
    for x in (107, 110, 117, 120):
        f.over(AIR, x, 2, 12)
    for z in (15, 22):
        f.over(AIR, 104, 2, z)
    f.wall("town_plaster_grey", 114, (1, 4), (13, 24), doors=[(18, 19)])
    # Duty room: the counter across the door, screens and rifles behind it
    f.put("reception_counter", (107, 110), 1, 16, "south")
    f.put("radio_station", 108, 2, 16, "north", state="on")
    f.put("scattered_papers", 110, 2, 16, "north")
    f.put("cctv_console", (108, 110), 1, 13, "south")
    f.put("swivel_chair", [108, 110], 1, 14, "north")
    f.put("equipment_crate", 105, 1, 13, "south", loot_marks(base=24))
    f.put("weapon_rack", 105, 2, 14, "east", display="rifle")
    f.put("weapon_rack", 105, 2, 16, "east", display="empty")
    f.put("first_aid_kit", 113, 1, 13, "south", loot_marks(base=20))
    f.put("steel_bookshelf", (111, 112), 1, 13, "south", condition="empty")
    f.put("security_camera", 113, 4, 13, "west", state="broken")
    f.put("military_bulletin_board", 113, 2, 16, "west")
    f.put("sandbag", 105, 1, 20, "west", layers="3", damaged="false")
    # The cage: somebody was held here when the gate fell
    f.put("rusted_iron_grate", [105, 106, 108, 109], (1, 3), 21)
    f.put("rusted_iron_grate", 107, 3, 21)
    f.put("rusted_iron_grate", 110, (1, 3), (21, 24))
    f.put("sleeping_bag", 105, 1, 24, "north")
    f.put("barracks_toilet", 109, 1, 24, "north")
    f.put("blood_decal", 107, 1, 22)
    f.put("blood_decal", 107, 1, 23)
    f.put("water_jerrycan", 106, 1, 24, "north")
    f.put("waiting_bench", 113, 1, (21, 22), "west")
    f.put("mall_trash_bin", 111, 1, 24, "north")
    # Bunk room
    for z in (13, 15, 17):
        f.bed("bunk_bed_frame", 121, 1, z, "east", 2)
    f.put("crew_locker", (115, 116), 1, 13, "south", loot_marks(base=20))
    f.put("steel_scaffolding", 117, 1, 13)
    f.put("mess_table", (117, 118), 1, 21, "north")
    f.put("mess_bench", (117, 118), 1, 20, "south")
    f.put("mess_bench", 117, 1, 22, "north")
    f.put("field_stove", 121, 1, 24, "north", state="off")
    f.put("canteen_counter", (119, 120), 1, 24, "north")
    f.put("barracks_washbasin", 121, 1, (21, 22), "west")
    f.put("ration_box", 118, 1, 24, "north", loot_marks(base=18))
    f.put("hazmat_rack", 115, 1, 24, "north")
    f.put("sleeping_bag", 118, 1, 17, "east")
    f.put("exit_sign", 113, 4, 24, "north", state="on")
    f.put("industrial_lamp", 109, 4, 18, "south", state="on")
    f.put("industrial_lamp", 107, 4, 23, "south", state="broken")
    f.put("industrial_lamp", 118, 4, 19, "south", state="on")
    # The roof: a post of sandbags over the road
    f.put("sandbag", (105, 109), 6, 12, "north", layers="3", damaged="false")
    f.put("sandbag", 104, 6, (13, 17), "west", layers="3", damaged="false")
    f.put("searchlight", 105, 6, 13, "north", state="on")
    f.put("comms_antenna", 120, 6, 23, "south")
    f.put("roof_vent", 117, 6, 17)
    f.put("ac_outdoor_unit", 111, 6, 22, "south")
    f.put("broadcast_speaker", 103, 4, 20, "west", state="on")
    f.put("downpipe", 121, (1, 5), 11, "north")


def toll_plaza(f: Fitter) -> None:
    """Four lanes under the canopy (X64..95, Z9..14), a clerk's booth at each pair, the last cars still in them."""
    f.over("mall_cladding_blue", (64, 95), 5, [9, 14])
    f.big("checkpoint_sign", 76, 5, 8, "north")
    f.big("checkpoint_sign", 91, 5, 8, "north")
    for x in (72, 84):
        f.skin("quay_concrete", "mall_cladding_ivory", (x, x + 3), (2, 4), (10, 13))
        for side, facing in ((x, "west"), (x + 3, "east")):
            f.windows("window_sliding", side, (2, 3), 11, facing, broken=(1,) if side == 75 else ())
        f.put("customs_file_cabinet", x + 2, 1, 11, "south", loot_marks(base=18))
        f.desk(x + 1, 1, 11, "south", chair=False)
        f.put("industrial_lamp", x + 2, 3, 12, "south", state="on" if x == 72 else "broken")
        f.put("scattered_papers", x + 2, 1, 12, "north")
    # Booms: two down, two up
    for x, facing, poles, is_open in ((71, "south", (67, 70), "false"), (76, "north", (77, 79), "true"),
                                      (83, "south", (81, 82), "false"), (88, "north", (89, 92), "true")):
        f.put("barrier_gate", x, 1, 11, facing, open=is_open, powered="false")
        f.put("barrier_gate_pole", poles, 1, 11, facing, open=is_open)
    for x, z in ((66, 17), (70, 18), (79, 18), (86, 17), (94, 18)):
        f.put("jersey_barrier", x, 1, z, "north")
    f.put("sandbag", [78, 80], 1, 18, "north", layers="3", damaged="false")
    f.put("traffic_barrier", (81, 82), 1, 19, "north")
    f.put("traffic_cone", [65, 77, 88], 1, 8, "north")
    f.put("concrete_rubble", 95, 1, 12, "north", size="medium")
    f.put("traffic_cone", 84, 1, 21, "north")
    f.put("oil_drum", 77, 1, 21, "north")
    f.put("oil_drum", 78, 1, 22, "north")
    f.put("scattered_papers", 74, 1, 20, "north")
    for x in (66, 78, 82, 91):
        f.over("stencil_decal", x, 1, 5, "south", face="floor", kind="0")


def quarantine_tent(f: Fitter) -> None:
    """The bio-inspection lane between the gate and the gatehouse (X97..102, Z14..24): washed down, sorted, bagged."""
    f.over("quarantine_tarp_roof", (97, 102), 4, (14, 24), "south")
    f.over("quay_concrete", (97, 102), 0, (14, 24))
    f.put("quarantine_tarp", 97, (1, 3), (15, 23), "west", open="false")
    f.put("quarantine_tarp", 102, (1, 3), [15, 16, 17, 20, 21, 22, 23], "east", open="false")
    f.put("decon_shower_frame", (99, 100), 1, 19, "south")
    f.put("quarantine_strip_curtain", (98, 101), 2, [14, 24], "south")
    f.put("hepa_air_scrubber", 98, 1, 16, "east", state="on")
    f.put("folding_table", 101, 1, (15, 16), "west")
    f.put("vital_monitor", 101, 2, 15, "west", state="broken")
    f.put("biohazard_bin", 98, 1, 21, "east")
    f.put("body_bag", 98, 1, 22, "south")
    f.put("body_bag", 98, 1, 23, "south")
    f.put("medical_screen", 101, 1, 22, "west")
    f.put("wheeled_gurney", 101, 1, 23, "south")
    f.put("blood_decal", 99, 1, 21)
    f.put("blood_decal", 100, 1, 21)
    f.put("caution_a_frame", 100, 1, 26, "south")
    f.put("quarantine_notice_board", 103, 2, 16, "west")
    f.put("floodlight", 101, 1, 25, "north", state="on")


def watchtowers(f: Fitter) -> None:
    """The sharpshooters' decks at the two landward corners: a breastwork, a radio, a bedroll."""
    for x0, inner in ((4, 1), (148, -1)):
        x = lambda n: x0 + n if inner == 1 else x0 + 7 - n
        east, west = ("east", "west") if inner == 1 else ("west", "east")
        for n in range(1, 7):
            f.over("sandbag", x(n), 10, 3, "north", layers="3", damaged="true" if n == 4 else "false")
        for z in (5, 6, 7):
            f.over("sandbag", x(0), 10, z, west, layers="3", damaged="false")
        f.put("equipment_crate", x(1), 10, 9, "north", loot_marks(base=24))
        f.put("ammo_crate", x(5), 10, 4, "south", loot_marks(base=24))
        f.put("sleeping_bag", x(3), 10, 9, "north")
        f.put("folding_table", x(4), 10, 9, "north")
        f.put("radio_station", x(4), 11, 9, "north", state="broken" if inner == -1 else "on")
        f.put("folding_chair", x(4), 10, 8, "south")
        f.put("fuel_jerrycan", x(1), 10, 4, "south")
        f.put("bar_stool", x(3), 10, 4, "north")
        # At its foot: what was still to be carried up, and a breastwork for whoever guards the ladder
        f.put("crate_stack", x(1), 1, [4, 5])
        f.put("crate_stack", x(1), 2, 4)
        f.put("supply_pallet", x(3), 1, 4, "south")
        f.put("sandbag", x(0), 1, (6, 8), west, layers="3", damaged="false")
        f.put("sandbag", (min(x(2), x(4)), max(x(2), x(4))), 1, 10, "south", layers="3", damaged="false")
        f.put("oil_drum", x(6), 1, 4, "south")
        f.put("scattered_papers", x(4), 1, 7, "north")


def fuel_tanks(f: Fitter) -> None:
    """The two tanks of the bunded farm (X131..154, Z13..29): plated, piped, and with a stair to the walk between their tops."""
    for x in (133, 145):
        f.skin(["shipping_container_yellow", "shipping_container_red"], "tank_shell", (x, x + 7), (1, 10), (16, 25))
        f.put("stencil_decal", x + 2, 6, 15, "north", face="wall", kind="2" if x == 133 else "3")
        f.put("stencil_decal", x + 4, 6, 15, "north", face="wall", kind="9")
        f.put("stencil_decal", x + 5, 3, 26, "south", face="wall", kind="9")
        f.put("rust_stain_decal", x + 1, 8, 15, "north", face="wall")
        f.put("roof_vent", x + 3, 11, 20)
    f.put("caged_ladder", 148, (1, 10), 15, "north")
    # The wall that holds a spill, open at the road and between the tanks
    f.put("weathered_concrete", (131, 154), 1, 14)
    f.put("weathered_concrete", [131, 154], 1, (15, 27))
    f.put("weathered_concrete", [131, 132, 133, 134, 137, 138, 139, 140, 144, 145, 146, 147, 150, 151, 152, 153, 154], 1, 28)
    f.over(AIR, [141, 142, 143, 148], 1, 14)
    # Pipes from the tanks to the pumps
    for x in (136, 148):
        f.put("fuel_pipe_manifold", x, 1, 27, "south")
    f.put("pipe_large", (138, 140), 1, 26, axis="x")
    f.put("pipe_valve", 137, 1, 26, "south")
    f.put("oil_drum", [132, 133], 1, 27, "south")
    f.put("oil_drum", 153, 1, 15, "south")
    # The stair, up along the east tank to its roof and the walk
    f.stairs("steel_stairs", 153, 1, 26, "north", 10, under="gantry_steel_truss")
    f.over("quay_concrete", 153, 10, (15, 16))
    f.put("catwalk_railing", 153, 11, 15, "south")
    f.put("sandbag", (147, 148), 11, 16, "north", layers="3", damaged="false")
    f.put("sandbag", (135, 136), 11, 25, "south", layers="3", damaged="false")
    f.put("sleeping_bag", 146, 11, 18, "east")
    f.put("catwalk_railing", (141, 144), 11, 19, "south")
    f.put("catwalk_railing", (141, 144), 11, 22, "north")


# ------------------------------------------------------------------------------------------------ the customs house and its annex

def customs_shell(f: Fitter) -> None:
    """The four-storey customs house (X4..29, Z34..62): plaster, blue bands, a window strip on every floor and side."""
    x_all, z_all = (4, 29), (34, 62)
    f.skin("weathered_concrete", "town_plaster_white", x_all, (1, 15), z_all)
    f.skin("shipping_container_blue", "mall_cladding_blue", x_all, (1, 15), z_all)
    f.skin("town_plaster_white", "town_plaster_white_worn", (4, 9), (1, 3), (34, 34))
    f.skin("town_plaster_white", "town_plaster_white_worn", 29, (6, 9), (56, 62))
    f.skin("town_plaster_white", "town_plaster_white_worn", (22, 29), (11, 12), (62, 62))
    f.skin("town_plaster_white", "town_plaster_white_worn", 4, (1, 4), (52, 58))
    # The stair well through the first floor keeps its lip
    for y, first in ((2, True), (7, False), (12, False)):
        n, s = ((6, 11), (22, 27)), ((6, 11), (22, 27))
        for i, x in enumerate(n):
            f.windows("window_ribbon", x, (y, y + 1), 34, "north", broken=((3, 7) if i else (0, 5, 10)), boarded=((4,) if first else ()))
        for i, x in enumerate(s):
            f.windows("window_ribbon", x, (y, y + 1), 62, "south", broken=((2, 9) if i else (6,)), boarded=((0, 1, 2, 3) if first and i == 0 else ()))
        if not first:
            f.windows("window_ribbon", (14, 19), (y, y + 1), 34, "north", broken=(1, 8))
        for i, z in enumerate(((36, 40), (52, 55), (57, 60))):
            f.windows("window_ribbon", 29, (y, y + 1), z, "east", broken=((1, 6), (3,), (0, 5))[i], boarded=((), (), (2, 7))[i])
        if first or y == 7:
            f.windows("window_ribbon", 4, (y, y + 1), (35, 38), "west", broken=(2,), boarded=(5,))
    f.windows("window_ribbon", (14, 19), (12, 13), 62, "south", broken=(4, 5))
    f.windows("window_ribbon", 4, (7, 8), (56, 60), "west", broken=(3,))
    f.windows("window_ribbon", 4, (12, 13), (55, 57), "west", broken=(0, 1))
    # Before the vault on the third floor the strip is walled up
    f.windows("window_ribbon", (6, 11), (12, 13), 34, "north", boarded=range(12))
    f.windows("window_ribbon", (14, 16), (12, 13), 34, "north", boarded=range(6))
    # Piers, cornice, pipes
    for x in (4, 13, 20, 29):
        f.put("concrete_pilaster", x, (1, 14), 33, "north")
    for z in (41, 51, 56, 61):
        f.put("concrete_pilaster", 30, [1, 2, 3, 4, 6, 7, 8, 9, 10, 11, 12, 13, 14] if z == 51 else (1, 14), z, "east")
    f.put("cornice", (4, 29), 15, 33, "north")
    f.put("cornice", 30, 15, (34, 62), "east")
    f.put("cornice", (4, 29), 15, 63, "south")
    f.put("downpipe", 28, (1, 14), 33, "north")
    f.put("downpipe", 30, (1, 14), 35, "east")
    f.put("window_box_ac", [8, 24], 6, 33, "north")
    f.put("window_box_ac", 25, 11, 33, "north")
    f.put("window_box_ac", 30, 11, [53, 58], "east")
    f.put("ac_outdoor_unit", 27, 1, 33, "north")
    f.put("port_wayfinding_sign", 19, 3, 33, "north", symbol="customs")
    f.put("concrete_canopy", (14, 19), 4, 33, "north")
    f.put("concrete_canopy", (14, 19), 4, 32, "north")
    f.over("quay_concrete", (14, 19), 0, (31, 33))
    f.put("sandbag", [13, 20], 1, 31, "north", layers="3", damaged="false")
    f.put("sandbag", [12, 21], 1, 31, "north", layers="2", damaged="true")
    f.put("concrete_rubble", 22, 1, 32, "north", size="small")
    f.put("electric_meter", 24, 1, 33, "north")


def customs_ground(f: Fitter) -> None:
    """Ground floor (X5..28, Y1..4, Z35..61): the declaration hall and its scanner lane, the counter, the seizure room."""
    f.skin("quay_concrete", "mall_terrazzo_tile", (5, 28), 0, (35, 61))
    f.over("mall_terrazzo_tile", (15, 18), 0, 34)
    # Hall: a queue to the counter on the right, the gates ahead, the baggage lane on the left
    f.put("retractable_belt_post", [7, 9, 11], 1, 38, "east")
    f.put("retractable_belt_post", 13, 1, (37, 38), "south")
    f.put("standing_board", 14, 1, 36, "north")
    f.big("xray_tunnel", 20, 1, 37, "north")
    f.put("conveyor_belt", 21, 1, 36, "west")
    f.put("conveyor_belt", 21, 1, (40, 42), "west")
    f.put("security_eas_gate", [16, 18], 1, 38, "north")
    f.put("swivel_chair", 23, 1, 39, "west")
    f.put("waiting_bench", (25, 27), 1, 36, "south")
    f.put("waiting_bench", (25, 27), 1, 41, "north")
    f.put("mall_trash_bin", 28, 1, 39, "west")
    f.put("atm_kiosk", 28, 1, 37, "west", state="broken")
    f.put("quarantine_notice_board", 28, 2, 41, "west")
    f.put("military_bulletin_board", 28, 2, 43, "west")
    f.put("wheelchair", 24, 1, 38, "north")
    # The counter, turned round the clerks, and what they left
    f.put("reception_counter", (6, 14), 1, 41, "north")
    f.put("reception_counter", 14, 1, (42, 44), "east")
    f.put("mall_storefront_glass", [6, 7, 8, 10, 11, 12], 2, 41)
    f.put("crt_monitor", [9, 13], 2, 41, "south")
    f.put("crt_monitor", 14, 2, 43, "west")
    f.put("swivel_chair", [7, 9, 12], 1, 42, "north")
    f.desk(6, 1, 45, "north")
    f.desk(7, 1, 45, "north", None, chair=False)
    f.desk(10, 1, 45, "north", None, chair=False)
    f.desk(11, 1, 45, "north")
    f.put("customs_file_cabinet", (5, 8), 1, 48, "north", loot_marks(base=18))
    f.put("paper_box_stack", 11, 1, 48, "north")
    f.put("steel_bookshelf", (12, 13), 1, 48, "north", condition="empty")
    f.put("photocopier", 5, 1, 43, "east")
    f.put("scattered_papers", 8, 1, 44, "north")
    f.put("scattered_papers", 12, 1, 44, "east")
    f.put("scattered_papers", 9, 1, 47, "south")
    # Behind it the seizure room: benches where things were cut open, the good ones in the cage
    f.wall("town_plaster_white", (5, 14), (1, 4), 49, doors=[(9, 10)])
    f.wall("town_plaster_white", 14, (1, 4), (50, 61), doors=[(55, 56)])
    f.put("crew_locker", 5, 1, (51, 52), "east", loot_marks(base=18))
    f.put("industrial_shelf", 5, 1, (53, 55), "east", condition="empty")
    f.put("industrial_shelf", 5, 2, 54, "east", condition="empty")
    f.put("folding_table", (8, 10), 1, 53, "north")
    f.put("lab_microscope_set", 8, 2, 53, "north")
    f.put("folding_chair", 9, 1, 54, "north")
    f.put("crate_stack", (12, 13), 1, 51)
    f.put("crate_stack", 13, 2, 51)
    f.put("supply_pallet", 12, 1, 53, "north")
    f.put("rusted_iron_grate", (5, 9), (1, 3), 58)
    f.put("rusted_iron_grate", 10, (1, 3), [58, 61])
    f.put("rusted_iron_grate", 10, 3, (59, 60))
    f.put("contraband_case", 5, 1, 61, "north", loot_marks(base=22))
    f.put("contraband_case", 7, 1, 61, "north", loot_marks(base=22))
    f.put("crate_stack", 9, 1, 61)
    f.put("weapon_rack", 6, 2, 61, "north", display="smg")
    f.put("pallet_rack", (11, 13), 1, 61, "north", condition="loaded")
    f.put("pallet_rack", (11, 13), 2, 61, "north", condition="empty")
    f.put("scattered_papers", 11, 1, 56, "north")
    f.put("blood_decal", 12, 1, 56)
    f.put("blood_decal", 13, 1, 56)
    # South lobby: a last stand facing the bridge to the annex; the stair well down is railed
    f.wall("town_plaster_white", (16, 19), (1, 4), 51)
    f.put("military_bulletin_board", 17, 2, 50, "north")
    f.put("port_wayfinding_sign", 18, 2, 50, "north", symbol="customs")
    f.put("sandbag", (16, 18), 1, 57, "south", layers="3", damaged="false")
    f.put("sandbag", 19, 1, 57, "south", layers="2", damaged="true")
    f.put("cargo_rack", 20, 1, 61, "north", loot_marks(base=18), condition="stocked")
    f.put("shipping_crate", 21, 1, 61, "north", loot_marks(base=20))
    f.put("crate_stack", 15, 1, 59)
    f.put("catwalk_railing", 21, 1, (54, 59), "west")
    f.put("catwalk_railing", 24, 1, (54, 59), "east")
    f.put("catwalk_railing", (22, 23), 1, 53, "north")
    # The middle of the hall: benches back to back, a pallet that never cleared
    f.put("waiting_bench", (19, 22), 1, 44, "north")
    f.put("waiting_bench", (19, 22), 1, 45, "south")
    f.put("planter", [18, 23], 1, 44, "north")
    f.put("supply_pallet", (20, 21), 1, 49, "north")
    f.put("crate_stack", 21, 1, 48)
    f.put("wheelchair", 24, 1, 47, "west")
    f.put("planter", [14, 19], 1, 35, "north")
    f.put("waiting_bench", 28, 1, (52, 54), "west")
    f.put("mall_trash_bin", 28, 1, 55, "west")
    f.put("cargo_rack", 28, 1, (57, 58), "west", condition="empty")
    f.put("traffic_barrier", 26, 1, 60, "north")
    f.put("concrete_rubble", 28, 1, 61, "north", size="medium")
    f.put("blood_decal", (17, 18), 1, 54)
    f.put("blood_decal", 18, 1, 55)
    f.put("exit_sign", 15, 4, 57, "east", state="on")
    # Lamps: most of the hall works, the back flickers
    for x, z, state in ((8, 38, "on"), (17, 40, "on"), (25, 39, "broken"), (9, 44, "on"), (22, 46, "on"), (17, 55, "broken"), (26, 56, "on")):
        f.put("mall_ceiling_light", x, 4, z, "north", state=state)
    f.put("industrial_lamp", 10, 4, 55, "south", state="on")
    f.put("industrial_lamp", 7, 4, 60, "south", state="broken")


def customs_second(f: Fitter) -> None:
    """Second floor (Y6..9): the harbour dispatch with its server room, the infirmary, the crew's tea room."""
    plaster = "town_plaster_white"
    # Server room in the corner, behind glass
    f.wall(plaster, 12, (6, 9), (35, 38))
    f.wall(plaster, (5, 12), 9, 39)
    f.wall("mall_storefront_glass", (5, 12), (6, 8), 39, doors=[(10, 11, 3)])
    for x, state in ((5, "on"), (6, "broken"), (7, "on"), (8, "off")):
        f.put("server_rack", x, 6, 36, "south", state=state)
        f.put("server_rack", x, 7, 36, "south", state="off" if state == "on" else "on")
    f.put("marine_junction_cabinet", (10, 11), 6, 35, "south", loot_marks(base=20))
    f.put("bunker_cable_tray", (5, 9), 8, 37, "north")
    f.put("cable_reel", 9, 6, 38, "north")
    f.put("electric_breaker", 5, 7, 38, "east", state="broken")
    # Dispatch: screens under the north windows, two islands of desks, the chart of the roads between them
    f.put("cctv_console", (14, 19), 6, 35, "south")
    f.put("swivel_chair", [14, 16, 18], 6, 36, "north")
    f.put("radio_station", 21, 7, 35, "south", state="on")
    f.put("office_desk", (20, 22), 6, 35, "south")
    f.put("swivel_chair", 21, 6, 36, "north")
    f.put("customs_file_cabinet", (23, 24), 6, 35, "south", loot_marks(base=22))
    f.put("tactical_map_table", (16, 17), 6, (39, 40), "north")
    f.put("cubicle_partition", (20, 23), 6, 40, "north")
    f.desk(20, 6, 39, "north")
    f.desk(22, 6, 39, "north", None)
    f.desk(21, 6, 41, "south")
    f.desk(23, 6, 41, "south", None)
    f.put("paper_box_stack", 23, 6, 39, "north")
    f.put("cubicle_partition", (6, 9), 6, 43, "north")
    f.desk(6, 6, 42, "north")
    f.desk(8, 6, 42, "north", None)
    f.desk(7, 6, 44, "south")
    f.desk(9, 6, 44, "south", None, chair=False)
    f.put("steel_bookshelf", (5, 9), 6, 47, "north", condition="empty")
    f.put("paper_box_stack", 10, 6, 47, "north")
    f.put("crew_locker", (17, 18), 6, 47, "north", loot_marks(base=20))
    f.put("mall_trash_bin", 13, 6, 39, "north")
    f.put("briefing_board", 13, 7, 37, "east")
    f.put("bunker_wall_clock", 13, 8, 36, "east", state="on")
    f.put("water_dispenser_military", 28, 6, 38, "west")
    f.put("photocopier", 28, 6, 46, "west")
    f.put("paper_box_stack", 28, 6, 42, "west")
    f.put("scattered_papers", 19, 6, 42, "north")
    f.put("scattered_papers", 14, 6, 42, "east")
    f.put("scattered_papers", 10, 6, 41, "south")
    # The bridge head: whoever held the skybridge fell back behind this
    f.put("sandbag", 24, 6, (49, 50), "east", layers="3", damaged="false")
    f.put("sandbag", 24, 6, 51, "east", layers="2", damaged="true")
    f.put("crate_stack", 24, 6, 52)
    f.put("blood_decal", 22, 6, (49, 50))
    f.put("bullet_holes", 17, 7, 49, "south", face="wall")
    # Infirmary: two beds more beside the table under the lamp
    f.wall("hospital_dado_tile", 13, 6, (49, 61), doors=[(54, 55)])
    f.wall("clinical_tile", 13, (7, 9), (49, 61), doors=[(54, 55, 2)])
    f.skin(plaster, "hospital_dado_tile", (5, 12), 6, 48)
    f.over("clinical_tile", (5, 12), 5, (49, 61))
    f.w.place_military_bed(7, 6, 54, "east")
    f.w.place_military_bed(6, 6, 51, "west")
    f.w.place_military_bed(6, 6, 57, "west")
    f.put("vital_monitor", 5, 6, 53, "east", state="on")
    f.put("surgical_lamp", 7, 9, 54, "south", state="on")
    f.put("iv_stand", 5, 6, 52, "east")
    f.put("iv_stand", 8, 6, 56, "south")
    f.put("medical_screen", (6, 7), 6, 59, "north")
    f.put("medicine_cabinet", 9, 6, 61, "north", loot_marks(base=22))
    f.put("first_aid_kit", 11, 6, 61, "north", loot_marks(base=22))
    f.put("medical_refrigerator", 12, 6, 61, "north", loot_marks(base=24))
    f.put("scrub_sink", (9, 10), 6, 49, "south")
    f.put("autoclave_sterilizer", 12, 6, 49, "south")
    f.put("xray_lightbox", 12, 7, 52, "west", state="on")
    f.put("body_bag", 12, 6, 57, "north")
    f.put("body_bag", 12, 6, 59, "north")
    f.put("biohazard_bin", 8, 6, 61, "north")
    f.put("blood_decal", (8, 9), 6, 54)
    f.put("blood_decal", 9, 6, (55, 56))
    # Waiting outside it, and the tea room in the corner
    f.put("waiting_bench", 14, 6, (50, 52), "east")
    f.put("waiting_bench", 14, 6, (57, 59), "east")
    f.put("mall_trash_bin", 14, 6, 56, "east")
    f.wall(plaster, (19, 28), (6, 9), 54, doors=[(22, 23)])
    f.wall(plaster, 19, (6, 9), (55, 61), doors=[(57, 57)])
    f.put("kitchen_counter", [22, 23], 6, 61, "north")
    f.put("kitchen_sink", 24, 6, 61, "north")
    f.put("kitchen_stove", 25, 6, 61, "north")
    f.put("kitchen_counter", 26, 6, 61, "north")
    f.put("tv_old", 28, 6, 61, "west")
    f.put("food_court_table", [22, 25], 6, 58, "north")
    f.put("folding_chair", 21, 6, 58, "east")
    f.put("folding_chair", 25, 6, 59, "north")
    f.put("folding_chair", 25, 6, 57, "south")
    f.put("waiting_bench", 28, 6, (56, 58), "west")
    f.put("paper_box_stack", 20, 6, 61, "north")
    f.put("military_bulletin_board", 20, 7, 59, "east")
    f.put("broken_glass_debris", 24, 6, 57, "north")
    for x, y, z, state in ((17, 9, 37, "on"), (22, 9, 43, "on"), (8, 8, 41, "broken"), (15, 8, 45, "on"), (7, 8, 38, "on"),
                           (20, 9, 50, "on"), (16, 9, 58, "broken"), (24, 9, 57, "on")):
        f.put("mall_ceiling_light", x, y, z, "north", state=state)
    f.put("cleanroom_light_panel", 10, 9, [52, 58], "north", state="on")


def customs_third(f: Fitter) -> None:
    """Third floor (Y11..14): the archive on the landing, the way to the strong room, the director's office, the board room."""
    plaster = "town_plaster_white"
    # Archive: shelves back to back, boxes in the aisle
    for x, facing in ((18, "east"), (21, "west"), (22, "east")):
        f.put("steel_bookshelf", x, (11, 12), (36, 40), facing, condition="empty")
    f.put("paper_box_stack", 19, 11, 37, "north")
    f.put("paper_box_stack", 20, 11, 39, "east")
    f.put("paper_box_stack", 23, 11, 42, "north")
    f.put("paper_box_stack", (18, 19), 11, 42, "north")
    f.put("scattered_papers", 19, 11, 40, "north")
    f.put("scattered_papers", 20, 11, 36, "west")
    f.put("scattered_papers", 21, 11, 43, "south")
    f.put("photocopier", 17, 11, 35, "south")
    # Before the strong room: somebody tried its door
    f.put("sandbag", (17, 18), 11, 44, "east", layers="3", damaged="false")
    f.put("ash_scorch_decal", (10, 11), 11, 47, "north")
    f.put("bullet_holes", 9, 12, 46, "south", face="wall")
    f.put("fuel_jerrycan", 13, 11, 46, "south")
    f.put("supply_pallet", 7, 11, 46, "south")
    f.put("crate_stack", (5, 6), 11, 46)
    f.put("body_bag", 14, 11, 48, "west")
    f.put("blood_decal", 13, 11, 48)
    # Four desks for the clerks of the landing
    f.put("cubicle_partition", (21, 24), 11, 47, "north")
    for x in (21, 23):
        f.desk(x, 11, 46, "north")
        f.desk(x + 1, 11, 48, "south", "crt_monitor" if x == 21 else None)
    f.put("office_desk", [22, 24], 11, 46, "north")
    f.put("office_desk", [21, 23], 11, 48, "south")
    f.put("planter", 28, 11, 50, "west")
    # Director's office, glazed to the corridor
    f.wall("mall_storefront_glass", (5, 14), (11, 13), 51, doors=[(12, 13)])
    f.wall(plaster, (5, 14), 14, 51)
    f.wall(plaster, 15, (11, 14), (51, 61))
    f.put("office_desk", (8, 10), 11, 57, "south")
    f.put("crt_monitor", 8, 12, 57, "south")
    f.put("swivel_chair", 9, 11, 58, "north")
    f.put("waiting_bench", (7, 8), 11, 53, "south")
    f.put("low_table", (7, 8), 11, 54, "north")
    f.put("waiting_bench", 5, 11, (53, 55), "east")
    f.put("steel_bookshelf", (7, 10), 11, 61, "north", condition="empty")
    f.put("shipping_crate", 14, 11, 61, "north", loot_marks(base=24))
    f.put("export_supply_pallet", 13, 11, 60, "north", loot_marks(base=24))
    f.put("crew_locker", 5, 11, 61, "east", loot_marks(base=22))
    f.put("crate_stack", 12, 11, 61)
    f.put("briefing_board", 14, 12, 57, "west")
    f.put("planter", [5, 14], 11, 52, "south")
    f.over("mall_terrazzo_tile", (5, 14), 10, (52, 61))
    f.put("bunker_wall_clock", 14, 13, 55, "west", state="broken")
    f.put("scattered_papers", 10, 11, 59, "north")
    f.put("scattered_papers", 7, 11, 56, "east")
    f.put("scattered_papers", 11, 11, 55, "south")
    f.put("blood_decal", 9, 11, 59)
    # His secretary, in the corridor
    f.desk(17, 11, 55, "north")
    f.put("office_desk", 18, 11, 55, "north")
    f.put("steel_bookshelf", (16, 18), 11, 61, "north", condition="empty")
    f.put("waiting_bench", 16, 11, (57, 59), "east")
    # Board room: the plan of the new terminal still on the table
    f.wall(plaster, 20, (11, 14), (52, 61), doors=[(56, 57)])
    f.wall("mall_storefront_glass", (21, 28), (11, 13), 52, doors=[(23, 24)])
    f.wall(plaster, (21, 28), 14, 52)
    f.put("tactical_map_table", (23, 26), 11, (56, 57), "north")
    f.put("swivel_chair", [23, 26], 11, 55, "south")
    f.put("swivel_chair", [24, 25], 11, 58, "north")
    f.put("swivel_chair", 27, 11, 56, "west")
    f.put("planter", 28, 11, 53, "west")
    f.put("briefing_board", 28, 12, 56, "west")
    f.put("steel_bookshelf", (21, 22), 11, 61, "north", condition="empty")
    f.put("water_dispenser_military", 28, 11, 61, "west")
    f.put("scattered_papers", 25, 11, 59, "north")
    f.put("broken_glass_debris", 22, 11, 60, "north")
    # Dropped ceiling, with tiles down
    down = {(18, 46), (19, 46), (22, 49), (8, 54), (9, 54), (12, 59), (24, 54), (25, 59), (26, 59), (16, 53)}
    lit = {(18, 48): "on", (23, 47): "broken", (10, 48): "on", (9, 56): "on", (12, 53): "broken", (17, 57): "on", (24, 57): "on",
           (27, 54): "broken", (27, 43): "on", (20, 42): "on", (19, 37): "broken"}
    for (x, z), state in lit.items():
        f.put("mall_ceiling_light", x, 13, z, "north", state=state)
    for x in range(5, 29):
        for z in range(35, 62):
            if (x >= 23 and z <= 41) or (x, z) in down or (x, z) in f.keep or f.w.get(x, 14, z)[0] != AIR:
                continue
            f.put("acoustic_ceiling_tile", x, 14, z)
    f.put("broken_glass_debris", 25, 11, 50, "north")


def strong_room(f: Fitter) -> None:
    """The customs strong room (vault 1, X7..14, Y11..13, Z37..43), blue card: seized goods, sorted and ticketed."""
    ops = "apoc_facility:industrial_ops"
    f.put("customs_file_cabinet", 7, 11, 43, "east", loot_marks(base=28, lock=ops))
    f.put("industrial_toolbox", 14, 11, 37, "west", loot_marks(base=28, lock=ops))
    f.put("mechanical_parts_crate", 7, 11, 37, "south", loot_marks(base=30, lock=ops))
    f.put("contraband_case", 10, 11, 37, "south", loot_marks(base=32, lock=ops))
    f.put("cargo_rack", (8, 9), (11, 12), 37, "south", condition="empty")
    f.put("cargo_rack", (11, 12), (11, 12), 37, "south", condition="empty")
    f.put("cargo_rack", 7, (11, 12), (39, 41), "east", condition="empty")
    f.desk(13, 11, 42, "west")
    f.put("paper_box_stack", 14, 11, 43, "west")
    f.put("crate_stack", 14, 11, 40)
    f.put("folding_table", (10, 11), 11, 40, "north")
    f.put("scattered_papers", 10, 12, 40, "north")
    f.put("weapon_rack", 14, 12, 38, "west", display="empty")
    f.put("scattered_papers", 9, 11, 42, "north")
    f.put("industrial_lamp", 10, 13, 40, "south", state="on")


def director_vault(f: Fitter) -> None:
    """The master control tower (vault 4, X9..20, Y16..20, Z48..58), gold card: screens over the whole port, and its best."""
    top = loot_marks(base=50, lock="apoc_facility:industrial_director")
    f.put("cctv_console", (11, 18), 16, 58, "north")
    f.put("swivel_chair", [12, 14, 17], 16, 57, "south")
    f.put("tactical_map_table", (13, 15), 16, (52, 53), "north")
    f.put("folding_chair", 12, 16, 52, "east")
    f.put("folding_chair", 16, 16, 53, "west")
    f.put("radio_station", 20, 17, 55, "west", state="on")
    f.put("office_desk", 20, 16, (54, 56), "west")
    f.put("swivel_chair", 19, 16, 55, "east")
    f.put("contraband_case", 9, 16, 49, "east", top)
    f.put("contraband_case", 9, 16, 51, "east", top)
    f.put("commercial_safe", 9, 16, 54, "east", top)
    f.put("equipment_crate", 9, 16, 57, "east", top)
    f.put("weapon_case_left", 20, 16, 49, "west", top)
    f.put("weapon_case_right", 20, 16, 50, "west")
    f.put("customs_file_cabinet", 20, 16, 57, "west", top)
    f.put("server_rack", (17, 18), (16, 17), 48, "south", state="on")
    f.put("weapon_rack", 20, 18, 49, "west", display="rifle")
    f.put("steel_bookshelf", 9, 16, (52, 53), "east", condition="empty")
    f.put("paper_box_stack", 9, 16, 55, "east")
    f.put("sleeping_bag", 11, 16, 49, "south")
    f.put("scattered_papers", 14, 16, 55, "north")
    f.put("scattered_papers", 11, 16, 53, "east")
    f.put("bunker_wall_clock", 11, 18, 48, "south", state="on")
    for x, z in ((14, 52), (18, 55), (11, 55)):
        f.put("industrial_lamp", x, 20, z, "south", state="on")


def customs_roof(f: Fitter) -> None:
    """The roof round the control tower (Y16): plant, water, a gun post over the yard."""
    f.skin("quay_concrete", "town_roof_felt", (5, 28), 15, (35, 61))
    f.big("rooftop_ac_unit", 6, 16, 37, "north")
    f.big("rooftop_ac_unit", 9, 16, 37, "north")
    f.put("roof_vent", [12, 14], 16, 36)
    f.put("roof_vent", 18, 16, 38)
    f.big("rooftop_water_tank", 25, 16, 45, "west")
    f.put("vent_duct", (6, 9), 16, 40, "north")
    f.put("satellite_dish", 26, 16, 36, "east")
    f.put("tv_antenna", 27, 16, 35, "south")
    f.put("ac_outdoor_unit", 23, 16, [48, 50], "east")
    f.put("sandbag", (24, 27), 16, 59, "south", layers="3", damaged="false")
    f.put("sandbag", 24, 16, 60, "west", layers="3", damaged="false")
    f.put("searchlight", 27, 16, 60, "south", state="on")
    f.put("oil_drum", 5, 16, 61, "south")
    f.put("supply_pallet", 25, 16, 57, "north")
    f.put("sleeping_bag", 26, 16, 57, "south")
    f.put("weeds", [6, 24], 16, 44, "north", variant="1")
    f.put("concrete_rubble", 5, 16, 45, "north", size="small")


def fire_escape(f: Fitter) -> None:
    """The west fire escape (X1..3) goes on past the second floor to the third and to the roof."""
    truss = "gantry_steel_truss"
    for y, z in ((6, 47), (11, 54)):
        f.stairs("steel_stairs", (2, 3), y, z, "south", 5, under=truss)
    f.over("quay_concrete", (1, 3), 5, (45, 46))
    f.over("quay_concrete", (1, 3), 10, (52, 53))
    f.over("quay_concrete", (1, 3), 15, (59, 60))
    f.over(truss, 1, (1, 4), 46)
    f.over(truss, 1, (1, 9), 53)
    f.over(truss, 1, (1, 14), 60)
    f.over(AIR, 4, (11, 13), (52, 53))
    f.over(AIR, 4, (16, 18), (59, 60))
    for y, zz in ((6, (45, 46)), (11, (52, 53)), (16, (59, 60))):
        f.put("catwalk_railing", 1, y, zz, "east")


def skyway(f: Fitter) -> None:
    """The closed bridge between the customs house and the screening annex (X12..20, Z62..65), on two floors."""
    f.skin("weathered_concrete", "town_plaster_white", (12, 20), (1, 9), (63, 64))
    f.over("mall_cladding_blue", [12, 20], [5, 9], (63, 64))
    f.over("town_roof_felt", (13, 19), 9, (63, 64))
    for x, facing in ((12, "west"), (20, "east")):
        f.windows("window_ribbon", x, (2, 3), (63, 64), facing, broken=(1,))
        f.windows("window_ribbon", x, (7, 8), (63, 64), facing, broken=(2,))
    # Half walls below, so that nobody looks through three halls at once
    f.wall("town_plaster_white", (13, 16), (1, 4), 62)
    f.wall("town_plaster_white", (16, 19), (1, 4), 65)
    f.put("quarantine_strip_curtain", (17, 19), 3, 62, "south")
    f.put("blood_decal", [14, 17], 1, 63)
    f.put("scattered_papers", 16, 6, 63, "north")
    f.put("mall_ceiling_light", 16, 8, 63, "north", state="broken")
    f.put("mall_ceiling_light", 17, 4, 63, "north", state="on")


def annex_shell(f: Fitter) -> None:
    """The screening annex (X4..29, Z65..86): a shed of sheet iron below, plastered rooms over it."""
    x_all, z_all = (4, 29), (65, 86)
    f.skin("weathered_concrete", "quay_concrete", x_all, (1, 2), z_all)
    f.skin("weathered_concrete", "town_corrugated_blue", x_all, (3, 4), z_all)
    f.skin("weathered_concrete", "town_plaster_white", x_all, (6, 8), z_all)
    for x in range(4, 30):
        for z in (65, 86):
            for y in (5, 9):
                if f.w.get(x, y, z)[0] == A + "weathered_concrete":
                    f.over("mall_cladding_ivory", x, y, z)
    for z in range(65, 87):
        for y in (5, 9):
            f.over("mall_cladding_ivory", [4, 29], y, z)
    f.over("town_roof_felt", (5, 28), 9, (66, 85))
    f.skin("town_plaster_white", "town_plaster_white_worn", (4, 10), 6, 86)
    f.skin("town_plaster_white", "town_plaster_white_worn", 29, (6, 8), (80, 86))
    for x, y in ((6, 4), (22, 4)):
        f.windows("window_ribbon", (x, x + 5), y, 86, "south", broken=(1,), boarded=(4,))
    f.windows("window_ribbon", 4, 4, (68, 83), "west", broken=(2, 3, 11), boarded=(7,))
    f.windows("window_ribbon", 29, 4, [67, 68, 69, 70, 71, 80, 81, 82, 83], "east", broken=(4, 7))
    for x0, x1 in ((6, 11), (14, 18), (21, 26)):
        f.windows("window_ribbon", (x0, x1), (7, 8), 86, "south", broken=(2, 7), boarded=(0, 1) if x0 == 6 else ())
    for z0, z1 in ((67, 71), (74, 78), (81, 84)):
        f.windows("window_ribbon", 4, (7, 8), (z0, z1), "west", broken=(3, 6))
        f.windows("window_ribbon", 29, (7, 8), (z0, z1), "east", broken=(0, 5))
    for x in (4, 13, 19, 29):
        f.put("concrete_pilaster", x, (1, 8), 87, "south")
    for z in (72, 79, 86):
        f.put("concrete_pilaster", 30, (1, 8), z, "east")
    f.put("cornice", 30, 9, (65, 86), "east")
    f.put("cornice", (4, 29), 9, 87, "south")
    f.put("downpipe", 5, (1, 8), 87, "south")
    f.put("downpipe", 30, (1, 8), 66, "east")
    f.put("window_box_ac", 30, 6, [69, 76], "east")
    f.put("window_box_ac", 24, 6, 87, "south")
    f.put("ac_outdoor_unit", 21, 1, 87, "south")
    f.put("stencil_decal", 30, 3, 73, "east", face="wall", kind="9")
    # Shutters: the lorry door down to the hip, the yard door up
    f.put("roller_shutter", (14, 18), 3, 86, "south", state="half")
    f.put("roller_shutter", (14, 18), (1, 2), 86, "south", state="open")
    f.put("roller_shutter", 29, (1, 3), (74, 77), "east", state="open")
    f.big("rooftop_ac_unit", 8, 10, 72, "south")
    f.big("rooftop_ac_unit", 24, 10, 80, "south")
    f.put("roof_vent", [12, 20], 10, 78)
    f.put("vent_duct", (10, 22), 10, 70, "north")


def annex_ground(f: Fitter) -> None:
    """Below (Y1..4): the freight scanner across the shed, the belt either side of it, the watchers' box in the corner."""
    f.big("xray_tunnel", 15, 1, 81, "west")
    f.put("conveyor_belt", [*range(7, 12), 13, 14, *range(18, 23)], 1, 80, "north")
    f.put("crate_stack", 9, 2, 80)
    f.put("paper_box_stack", 13, 2, 80, "north")
    # Watchers' box
    f.wall("town_plaster_white", (21, 28), (1, 4), 71, doors=[(23, 24)])
    f.wall("town_plaster_white", 21, (1, 4), (66, 70))
    f.over("mall_storefront_glass", (25, 27), (2, 3), 71)
    f.over("mall_storefront_glass", 21, (2, 3), (67, 69))
    f.put("office_desk", (25, 27), 1, 70, "north")
    f.put("crt_monitor", (25, 27), 2, 70, "north")
    f.put("swivel_chair", [25, 27], 1, 69, "south")
    f.put("customs_file_cabinet", 28, 1, (67, 68), "west", loot_marks(base=22))
    f.put("xray_lightbox", 24, 2, 66, "south", state="on")
    f.put("server_rack", 22, (1, 2), 66, "south", state="broken")
    f.put("scattered_papers", 26, 1, 67, "north")
    f.put("water_dispenser_military", 22, 1, 68, "east")
    # West side: what came off the belt
    f.put("shipping_crate", 5, 1, 74, "east", loot_marks(base=22))
    f.put("export_supply_pallet", 5, 1, 76, "east", loot_marks(base=22))
    f.put("contraband_case", 5, 1, 78, "east", loot_marks(base=26))
    f.put("crate_stack", 5, (1, 2), 75)
    f.put("supply_pallet", 5, 1, 77, "east")
    f.put("folding_table", (9, 10), 1, 73, "north")
    f.put("lab_microscope_set", 9, 2, 73, "north")
    f.put("folding_chair", 10, 1, 74, "north")
    f.put("crate_stack", 11, 1, 76)
    f.put("wood_debris", 10, 1, 76, "north")
    f.put("pallet_rack", (5, 10), 1, 66, "south", condition="loaded")
    f.put("pallet_rack", (5, 10), 2, 66, "south", condition="empty")
    f.put("cargo_rack", 5, (1, 2), (69, 71), "east", condition="empty")
    f.put("pallet_jack", 7, 1, 83, "east")
    f.put("crate_stack", [5, 6], 1, 84)
    f.put("crate_stack", 5, 2, 84)
    # The middle, seen from both ends
    f.put("supply_pallet", (12, 13), 1, 70, "north")
    f.put("crate_stack", 12, 1, 71)
    f.put("crate_stack", (19, 20), 1, 74)
    f.put("crate_stack", 20, 2, 74)
    f.put("cable_reel", 19, 1, 77, "north")
    f.put("sandbag", [13, 14, 18, 19], 1, 84, "south", layers="3", damaged="false")
    f.put("sandbag", 20, 1, 84, "south", layers="2", damaged="true")
    f.put("traffic_barrier", 25, 1, 77, "east")
    f.put("traffic_cone", 24, 1, 74, "north")
    f.put("caution_a_frame", 13, 1, 78, "north")
    f.put("stencil_decal", (15, 17), 1, 78, "north", face="floor", kind="6")
    f.put("port_wayfinding_sign", 11, 2, 66, "south", symbol="hazard")
    f.put("blood_decal", (22, 23), 1, 82)
    f.put("ash_scorch_decal", 12, 1, 82, "north")
    f.put("concrete_rubble", 25, 1, 79, "north", size="small")
    # The stair to the rooms over it, along the east wall
    f.stairs("quay_concrete_stairs", (27, 28), 1, 84, "north", 5, under="quay_concrete")
    f.put("catwalk_railing", 26, 6, (81, 83), "west")
    f.put("industrial_lamp", 24, 4, 68, "south", state="on")


def annex_second(f: Fitter) -> None:
    """Above (Y6..8): the canteen of the shift, their bunks and wash, the brokers' desks."""
    plaster = "town_plaster_white"
    f.over("mall_terrazzo_tile", (5, 26), 5, (66, 85))
    f.over("mall_terrazzo_tile", (27, 28), 5, (66, 79))
    f.wall(plaster, (5, 25), (6, 8), 76, doors=[(9, 10), (20, 21)])
    f.wall(plaster, 17, (6, 8), (77, 85), doors=[(80, 81)])
    # Canteen: the counter, two long tables, one of them turned over in the rush
    f.put("canteen_counter", (22, 27), 6, 68, "south")
    f.put("field_stove", (23, 24), 6, 66, "south", state="off")
    f.put("barracks_washbasin", (26, 27), 6, 66, "south")
    f.put("steel_scaffolding", 21, (6, 7), 66)
    f.put("cargo_rack", 28, 6, 74, "west", loot_marks(base=22), condition="stocked")
    f.put("cargo_rack", 28, 6, (71, 73), "west", condition="empty")
    for z in (68, 72):
        f.put("mess_table", (6, 10), 6, z, "north")
        f.put("mess_bench", (6, 9), 6, z - 1, "south")
        f.put("mess_bench", (7, 10), 6, z + 1, "north")
    f.put("mess_table", (20, 23), 6, 72, "north")
    f.put("mess_bench", (20, 22), 6, 73, "north")
    f.put("mess_bench", 23, 6, 71, "south")
    f.put("water_dispenser_military", 5, 6, 66, "east")
    f.put("military_bulletin_board", 12, 7, 75, "north")
    f.put("mall_trash_bin", 13, 6, 75, "north")
    f.put("paper_box_stack", 11, 6, 66, "south")
    f.put("wood_debris", 15, 6, 71, "north")
    f.put("blood_decal", (15, 16), 6, 73)
    f.put("sandbag", (13, 14), 6, 69, "north", layers="3", damaged="false")
    # Bunks and wash
    for z in (78, 80, 82):
        f.bed("bunk_bed_frame", 5, 6, z, "west", 2)
    f.put("crew_locker", 5, 6, 84, "east", loot_marks(base=22))
    f.put("industrial_toolbox", 8, 6, 85, "north", loot_marks(base=22))
    f.put("mess_bench", (9, 11), 6, 80, "north")
    f.put("barracks_washbasin", (12, 14), 6, 85, "north")
    f.put("barracks_toilet", 16, 6, 85, "north")
    f.put("medical_screen", 15, 6, 84, "east")
    f.put("clothing_rack", 12, 6, 77, "south")
    f.put("sleeping_bag", 13, 6, 82, "east")
    # Brokers
    f.put("cubicle_partition", (19, 22), 6, 81, "north")
    for x in (19, 21):
        f.desk(x, 6, 80, "north")
        f.put("office_desk", x + 1, 6, 80, "north")
        f.desk(x + 1, 6, 82, "south", None if x == 21 else "crt_monitor")
        f.put("office_desk", x, 6, 82, "south")
    f.put("steel_bookshelf", (19, 22), 6, 85, "north", condition="empty")
    f.put("photocopier", 23, 6, 85, "north")
    f.put("paper_box_stack", 18, 6, 85, "north")
    f.put("scattered_papers", 23, 6, 83, "north")
    f.put("scattered_papers", 20, 6, 78, "east")
    f.put("planter", 18, 6, 77, "south")
    for x, z, state in ((9, 70, "on"), (16, 71, "on"), (24, 70, "broken"), (10, 81, "broken"), (21, 79, "on"), (24, 83, "on")):
        f.put("mall_ceiling_light", x, 8, z, "north", state=state)


# --------------------------------------------------------------------------------------------------------------------- underground

def utility_level(f: Fitter) -> None:
    """The utility level (Y-5..-2): a pipe gallery along Z50..53 with half walls across it, the substation, the smugglers' store,
    and the pump gallery out to the sea wall."""
    concrete = "bunker_dado_concrete"
    # Pipes under the ceiling, trays over the walk
    f.put("pipe_large", (24, 133), -2, 50, axis="x")
    f.put("bunker_cable_tray", [x for x in range(26, 133) if x % 14 != 0 and x not in (79, 86)], -2, 53, "north")
    for a, b in ((36, 40), (66, 70), (90, 93), (120, 123)):
        f.wall(concrete, a, (-5, -2), (50, 51))
        f.wall(concrete, b, (-5, -2), (52, 53))
    f.put("rust_stain_decal", [30, 46, 60, 86, 100, 114, 128], -3, 50, "south", face="wall")
    f.over("pipe_valve", [33, 74, 97, 126], -2, 50, "south")
    f.put("electric_breaker", [44, 88, 118], -3, 53, "north", state="on")
    f.put("oil_drum", [25, 26, 45, 96, 130], -5, 53, "north")
    f.put("oil_drum", [26, 74, 116], -5, 50, "south")
    f.put("supply_pallet", (47, 48), -5, 50, "south")
    f.put("crate_stack", 48, -5, 51)
    f.put("crate_stack", [73, 74], -5, 53)
    f.put("crate_stack", 73, -4, 53)
    f.put("cable_reel", [31, 99], -5, 52, "north")
    f.put("steel_scaffolding", 87, (-5, -4), (52, 53))
    f.put("sandbag", 62, -5, (52, 53), "west", layers="3", damaged="false")
    f.put("sandbag", 111, -5, (52, 53), "west", layers="3", damaged="false")
    f.put("body_bag", 43, -5, 52, "east")
    f.put("concrete_rubble", 104, -5, 53, "north", size="medium")
    f.put("concrete_rubble", 54, -5, 53, "north", size="small")
    f.put("sleeping_bag", 129, -5, 50, "east")
    # Substation
    f.wall(concrete, (52, 62), (-5, -2), 49, doors=[(56, 58)])
    f.big("transformer_unit", 54, -5, 41, "south")
    f.big("transformer_unit", 57, -5, 41, "south")
    f.put("ash_scorch_decal", [56, 57], -5, 42, "north")
    f.put("field_generator", 59, -5, 41, "south", state="on")
    f.put("marine_junction_cabinet", 61, -5, 41, "south", loot_marks(base=26))
    f.put("electric_breaker", [55, 59], -3, 41, "south", state="on")
    f.put("wire_mesh_fence", (52, 54), (-5, -4), 43)
    f.big("switchgear_cabinet", 62, -5, 43, "west")
    f.big("switchgear_cabinet", 62, -5, 44, "west")
    f.big("switchgear_cabinet", 62, -5, 45, "west")
    f.put("mechanical_parts_crate", 62, -5, 47, "west", loot_marks(base=24))
    f.put("industrial_toolbox", 52, -5, 46, "east", loot_marks(base=24))
    f.put("soviet_gauge_panel", 52, -3, (45, 47), "east", state="on")
    f.put("workbench_vise", 52, -5, 48, "east")
    f.put("cable_reel", 54, -5, 48, "north")
    f.put("bunker_cable_tray", (52, 62), -2, 42, "north")
    f.put("caution_a_frame", 55, -5, 48, "south")
    f.put("fire_extinguisher", 60, -4, 48, "north")
    f.put("crate_stack", 61, -5, 48)
    # Smugglers' store, behind a wall that has no door on any plan
    f.wall(concrete, (100, 112), (-5, -2), 49, doors=[(105, 107)])
    f.put("contraband_case", [100, 102], -5, 41, "south", loot_marks(base=30))
    f.put("shipping_crate", 112, -5, 41, "west", loot_marks(base=26))
    f.put("export_supply_pallet", 112, -5, 46, "west", loot_marks(base=26))
    f.put("industrial_shelf", (104, 107), -5, 41, "south", condition="empty")
    f.put("industrial_shelf", (105, 106), -4, 41, "south", condition="empty")
    f.put("crate_stack", [109, 110], -5, 41)
    f.put("crate_stack", 109, -4, 41)
    f.put("crate_stack", 112, (-5, -4), 43)
    f.put("supply_pallet", 112, -5, 44, "west")
    f.put("folding_table", (102, 103), -5, 45, "north")
    f.put("folding_chair", [102, 103], -5, 46, "north")
    f.put("lantern_red", 103, -2, 45)
    f.put("sleeping_bag", 100, -5, [44, 46], "east")
    f.put("tv_old", 100, -5, 48, "east")
    f.put("weapon_rack", 108, -3, 41, "south", display="empty")
    f.put("bar_stool", 102, -5, 48, "north")
    f.put("medical_screen", 109, -5, 47, "east")
    f.put("barracks_toilet", 111, -5, 48, "north")
    f.put("scattered_papers", 104, -5, 47, "north")
    # Pump gallery to the sea wall
    f.put("pipe_large", 85, -2, (55, 81), axis="z")
    for z0, x0, x1 in ((60, 80, 82), (64, 83, 85), (73, 80, 82), (76, 83, 85)):
        f.wall(concrete, (x0, x1), (-5, -2), z0)
    f.put("sump_pump", 80, -5, [57, 58, 70, 71], "east")
    f.put("fuel_pipe_manifold", 80, -5, [62, 75], "east")
    f.put("bunker_wall_pipes", 80, -3, [57, 58, 62, 70, 71, 75], "east")
    f.put("soviet_gauge_panel", 85, -3, [62, 79], "west", state="broken")
    f.put("oil_drum", 85, -5, [61, 74, 75], "west")
    f.put("crate_stack", 84, -5, 70)
    f.put("crate_stack", 85, (-5, -4), 70)
    f.put("wood_debris", 81, -5, 79, "north")
    f.put("sandbag", (80, 81), -5, 78, "north", layers="3", damaged="false")
    f.put("moss_carpet_patch", [82, 83, 84], -5, 57, "north")


def substation_house(f: Fitter) -> None:
    """The blockhouse in the middle of the yard (X72..83, Z52..61): the port's switches round the way down."""
    f.skin("weathered_concrete", "quay_concrete", (72, 83), (1, 2), (52, 61))
    f.skin("weathered_concrete", "town_plaster_grey", (72, 83), (3, 4), (52, 61))
    f.over("town_roof_felt", (73, 82), 5, (53, 60))
    f.over(AIR, [74, 80], 2, [52, 61])
    f.over(AIR, [72, 83], 2, 54)
    for z in (57, 58, 59):
        f.big("switchgear_cabinet", 82, 1, z, "west")
    f.big("transformer_unit", 73, 1, 58, "east")
    f.put("marine_junction_cabinet", 73, 1, 55, "east", loot_marks(base=22))
    f.put("industrial_toolbox", 82, 1, 55, "west", loot_marks(base=22))
    f.put("electric_breaker", 73, 2, 56, "east", state="on")
    f.put("soviet_gauge_panel", 82, 3, 56, "west", state="on")
    f.put("catwalk_railing", 75, 1, (54, 59), "west")
    f.put("catwalk_railing", 78, 1, (54, 59), "east")
    f.put("catwalk_railing", (76, 77), 1, 53, "north")
    f.put("sandbag", [74, 79], 1, 60, "south", layers="3", damaged="false")
    f.put("cable_reel", 80, 1, 53, "south")
    f.put("fire_extinguisher", 82, 2, 53, "west")
    f.put("stencil_decal", 74, 3, 51, "north", face="wall", kind="9")
    f.put("stencil_decal", 79, 3, 62, "south", face="wall", kind="9")
    f.put("exhaust_fan", 84, 3, 57, "east", state="off")
    f.put("downpipe", 84, (1, 4), 53, "east")
    f.put("industrial_lamp", 80, 4, 57, "south", state="broken")
    # Planks from the skybridge onto its roof, and a post there
    f.over("pier_timber_planks", (79, 80), 5, 51)
    f.put("sandbag", (74, 77), 6, 61, "south", layers="3", damaged="false")
    f.put("sandbag", 82, 6, (58, 60), "east", layers="3", damaged="false")
    f.put("crate_stack", 73, 6, 58)
    f.put("roof_vent", 75, 6, 55)
    f.put("ac_outdoor_unit", 81, 6, 54, "south")


# ----------------------------------------------------------------------------------------------------------------------- the yard

def yard_containers(f: Fitter) -> None:
    """What the containers one can walk into carried; each says who opened it."""
    # A family's household, on its way out of the country
    f.put("paper_box_stack", 39, 1, (37, 38), "east")
    f.put("tv_old", 43, 1, 37, "south")
    f.put("low_table", 44, 1, 37, "south")
    f.put("sleeping_bag", 44, 1, 39, "east")
    f.put("paper_box_stack", 43, 1, 39, "north")
    # A workshop sold as scrap
    f.put("workbench_vise", (42, 43), 1, 53, "south")
    f.put("crate_stack", 39, (1, 2), 53)
    f.put("cable_reel", 39, 1, 55, "east")
    f.put("field_generator", 42, 1, 55, "north", state="broken")
    # Arms for somebody who never came
    f.put("crate_stack", 39, 1, (69, 71))
    f.put("crate_stack", 39, 2, 70)
    f.put("weapon_rack", 43, 2, 69, "south", display="empty")
    f.put("supply_pallet", 42, 1, 71, "north")
    # Machine parts
    f.put("pallet_rack", (58, 59), 1, 37, "south", condition="loaded")
    f.put("crate_stack", 52, (1, 2), 37)
    f.put("oil_drum", 52, 1, 39, "north")
    f.put("fuel_pipe_manifold", 55, 1, 37, "south")
    # Relief rations, half handed out
    f.put("paper_box_stack", [54, 55, 58, 59], 1, 77, "north")
    f.put("supply_pallet", 52, 1, 77, "north")
    f.put("folding_table", 52, 1, 75, "south")
    # A field dressing station
    f.put("iv_stand", 107, 1, 37, "west")
    f.put("medical_screen", 103, 1, 37, "south")
    f.put("wheeled_gurney", 107, 1, 38, "west")
    f.put("biohazard_bin", 100, 1, 37, "south")
    f.put("body_bag", 101, 1, 39, "west")
    f.put("blood_decal", (104, 106), 1, 38)
    f.put("emergency_beacon", 100, 3, 38, "east", state="on")
    # Somebody's hiding place
    f.put("sleeping_bag", 104, 1, 71, "west")
    f.put("bar_stool", 103, 1, 69, "south")
    f.put("crate_stack", 107, (1, 2), 70)
    f.put("fuel_jerrycan", 102, 1, 71, "north")
    f.put("mall_trash_bin", 101, 1, 71, "north")
    # Tools and hides
    f.put("crate_stack", 119, 1, (53, 55))
    f.put("supply_pallet", 116, 1, 55, "north")
    f.put("oil_drum", [115, 116], 1, 53, "south")
    # The two on the skybridge
    f.put("crate_stack", 39, (6, 7), 55)
    f.put("sleeping_bag", 45, 6, 55, "east")
    f.put("crate_stack", 119, 6, (54, 55))
    f.put("supply_pallet", 113, 6, 55, "north")
    # The yard guard's post
    f.put("sandbag", [90, 91, 95, 96], 1, 41, "south", layers="3", damaged="false")
    f.put("folding_chair", 93, 1, 37, "south")
    f.put("radio_station", 96, 1, 37, "south", state="broken")
    f.put("weapon_rack", 90, 2, 37, "south", display="rifle")
    f.put("sleeping_bag", 96, 1, 39, "west")
    f.put("industrial_lamp", 93, 3, 38, "south", state="broken")
    # A mechanic's box
    f.put("cargo_rack", 67, 1, (56, 58), "west", condition="empty")
    f.put("cable_reel", 66, 1, 60, "north")
    f.put("oil_drum", [66, 67], 1, 54, "south")
    # Clinic stores
    f.put("cargo_rack", (88, 89), 1, 69, "south", condition="empty")
    f.put("wheelchair", 85, 1, 70, "east")
    f.put("paper_box_stack", 92, 1, 69, "south")
    # A cache behind crates
    f.put("crate_stack", (65, 66), 1, 73)
    f.put("crate_stack", 65, 2, 73)
    f.put("supply_pallet", 69, 1, 73, "north")
    f.put("supply_pallet", 116, 1, 82, "north")
    f.put("crate_stack", [113, 119], 1, 82)
    f.put("wood_debris", 116, 1, 80, "north")
    # Along the lanes: things to stand behind
    f.put("jersey_barrier", (43, 45), 1, 46, "north")
    f.put("jersey_barrier", (110, 112), 1, 61, "north")
    f.put("jersey_barrier", 79, 1, (76, 78), "east")
    f.put("cable_reel", [59, 98, 109], 1, 63, "north")
    f.put("oil_drum", [60, 61], 1, 50, "north")
    f.put("oil_drum", [89, 90], 1, 75, "north")
    f.put("supply_pallet", [36, 72, 87], 1, 62, "north")
    f.put("crate_stack", [36, 37], 1, 61)
    f.put("crate_stack", 37, 2, 61)
    f.put("crate_stack", [110, 111], 1, 74)
    f.put("crate_stack", 87, 1, 49)
    f.put("concrete_rubble", [48, 81, 97], 1, 65, "north", size="medium")
    f.put("traffic_barrier", (73, 74), 1, 80, "north")
    f.put("czech_hedgehog", [45, 88], 1, 88, "north")
    f.put("scattered_papers", [55, 77, 101], 1, 47, "north")
    f.put("ash_scorch_decal", (91, 92), 1, 64, "north")
    f.put("fallen_door", 48, 1, 38, "north")


def through_containers(f: Fitter) -> None:
    """The containers one can walk through or round a corner in, ashore and on deck. Nothing in them is searched: each is a way
    from one lane to the next, and says who went through it before. One can always pass."""
    # Ashore. A bed made up out of the wind
    f.big("futon", 36, 1, 28, "west")
    f.put("low_table", 38, 1, 28, "south")
    f.put("floor_cushion", 39, 1, 28, "west")
    f.put("mall_trash_bin", 34, 1, 28, "south")
    f.put("lantern_red", 37, 3, 28)
    # Bicycles for abroad
    f.big("bicycle", 64, 1, 29, "south")
    f.big("bicycle", 68, 1, 29, "south")
    f.put("crate_stack", 63, 1, 30)
    f.put("wood_debris", 65, 1, 30, "north")
    # Shut with crates in the middle: he slept on one side, his drums stood on the other
    f.put("sleeping_bag", 87, 1, 30, "west")
    f.put("fuel_jerrycan", 87, 1, 29, "west")
    f.put("oil_drum", [89, 90], 1, 29, "south")
    f.put("supply_pallet", 91, 1, 30, "north")
    f.put("rust_stain_decal", 90, 1, 30, "north", face="floor")
    # Somebody was asked questions here
    f.put("folding_chair", 65, 1, 38, "south")
    f.put("blood_decal", 65, 1, 39)
    f.put("blood_decal", 66, 1, 40)
    f.put("folding_table", 64, 1, 37, "south")
    f.put("bullet_holes", 65, 2, 37, "south", face="wall")
    f.put("body_bag", 66, 1, 37, "west")
    f.put("industrial_lamp", 65, 3, 39, "south", state="broken")
    f.put("crate_stack", 64, 1, (43, 44))
    # An office, shipped to a branch that never opened
    f.put("office_desk", 83, 1, (38, 39), "east")
    f.put("crt_monitor", 83, 2, 38, "east")
    f.put("photocopier", 83, 1, 41, "east")
    f.put("steel_bookshelf", 85, 1, (42, 43), "west", condition="empty")
    f.put("swivel_chair", 85, 1, 38, "south")
    f.put("paper_box_stack", 83, 1, 43, "east")
    f.put("scattered_papers", 84, 1, 40, "west")
    # Fittings for a hotel
    f.put("toilet_home", (53, 54), 1, 44, "south")
    f.put("bathtub_home", 57, 1, 45, "north")
    f.put("crate_stack", 55, 1, 44)
    f.put("broken_glass_debris", 56, 1, 44, "north")
    # Nets
    f.put("fishing_net_pile", 52, 1, [55, 58], "east")
    f.put("coiled_mooring_rope", 54, 1, 56, "west")
    f.put("fish_drying_rack", 54, 1, 59, "west")
    f.put("crate_stack", 52, 1, 57)
    # The dockers ate here
    f.put("field_stove", 58, 1, 66, "south", state="off")
    f.put("water_jerrycan", 57, 1, 66, "south")
    f.put("folding_table", 59, 1, 67, "west")
    f.put("bar_stool", 58, 1, 68, "north")
    f.put("bar_stool", 59, 1, 68, "north")
    f.put("paper_box_stack", 53, 1, 66, "south")
    f.put("lantern_red", 58, 3, 67)
    # Barbers' chairs
    f.put("barber_chair", 87, 1, [55, 56, 58], "east")
    f.put("crate_stack", 89, (1, 2), 59)
    f.put("paper_box_stack", 89, 1, 55, "west")
    f.put("broken_glass_debris", 88, 1, 57, "north")
    # Those who waited for the ship slept here
    f.put("sleeping_bag", [101, 103, 106], 1, 54, "south")
    f.put("sleeping_bag", 104, 1, 56, "north")
    f.put("laundry_rack", 102, 1, 56, "north")
    f.put("water_jerrycan", 105, 1, 54, "south")
    f.put("mall_trash_bin", 107, 1, 56, "north")
    f.put("lantern_red", 104, 3, 55)
    # Air conditioners
    f.put("ac_outdoor_unit", (51, 53), 1, 82, "south")
    f.put("ac_outdoor_unit", 55, 1, 84, "north")
    f.put("crate_stack", 56, 1, 84)
    f.put("pallet_jack", 56, 1, 82, "west")
    # A cargo that ran out
    f.put("oil_drum", 75, 1, (67, 68), "east")
    f.put("oil_drum", 77, 1, [70, 71], "west")
    f.put("caution_a_frame", 76, 1, 66, "north")
    f.put("rust_stain_decal", [75, 76], 1, 69, "north", face="floor")
    f.put("rust_stain_decal", 76, 1, 70, "west", face="floor")
    f.put("supply_pallet", 75, 1, 72, "east")
    f.put("emergency_beacon", 77, 3, 68, "west", state="broken")
    # One listened from here to what the port's guard said
    f.put("folding_table", 99, 1, 80, "west")
    f.put("radio_station", 99, 2, 80, "west", state="on")
    f.put("folding_chair", 98, 1, 80, "east")
    f.put("sleeping_bag", 99, 1, 82, "west")
    f.put("crate_stack", 94, 1, 80)
    f.put("lantern_red", 98, 3, 81)
    # On the quay, half unloaded
    f.put("crate_stack", 72, (2, 3), 95)
    f.put("supply_pallet", 73, 2, 95, "south")
    f.put("crate_stack", 76, 2, 96)
    f.put("paper_box_stack", 75, 2, 95, "south")
    # On deck. Two who had paid for the crossing
    f.big("futon", 69, 2, 117, "east")
    f.put("sleeping_bag", 64, 2, 117, "west")
    f.put("water_jerrycan", 67, 2, 117, "south")
    f.put("mall_trash_bin", 69, 2, 119, "north")
    f.put("lantern_red", 67, 4, 118)
    # Lashing gear
    f.put("cable_reel", 64, 2, 128, "south")
    f.put("coiled_mooring_rope", 65, 2, 130, "north")
    f.put("chain_hoist", 66, 4, 129, "north")
    f.put("crate_stack", 68, (2, 3), 128)
    # What the engineers were to block the beaches with
    f.put("czech_hedgehog", 78, 2, 110, "north")
    f.put("czech_hedgehog", 80, 2, 110, "east")
    f.put("sandbag", (82, 83), 2, 112, "north", layers="3", damaged="false")
    f.put("supply_pallet", 79, 2, 112, "north")
    # Last season's coats
    f.put("clothing_rack", (90, 91), 2, 137, "south")
    f.put("clothing_rack", 94, 2, 139, "north")
    f.put("paper_box_stack", [93, 95], 2, 137, "south")
    f.put("wood_debris", 92, 2, 139, "north")
    # The two who held it, as long as they did
    f.put("sandbag", [76, 77], 2, 128, "north", layers="3", damaged="true")
    f.put("body_bag", 78, 2, 130, "south")
    f.put("blood_decal", 77, 2, (129, 130))
    f.put("bullet_holes", 76, 3, [127, 130], "east", face="wall")
    f.put("bullet_holes", 78, 3, 129, "west", face="wall")
    # Pumps
    f.put("sump_pump", 95, 2, [119, 120], "east")
    f.put("fuel_pipe_manifold", 97, 2, 122, "west")
    f.put("workbench_vise", 95, 2, 123, "east")
    f.put("cable_reel", 97, 2, 118, "west")
    # Beds for a hospital
    f.put("hospital_ward_bed_head", 106, 2, 120, "west")
    f.put("hospital_ward_bed_foot", 107, 2, 120, "west")
    f.put("medical_screen", 105, 2, 120, "south")
    f.put("wheelchair", 109, 2, 122, "north")
    f.put("iv_stand", 104, 2, 122, "north")
    f.put("crate_stack", 109, 2, 120)
    # The watch below played cards
    f.put("low_table", 105, 2, 131, "north")
    f.put("floor_cushion", 105, 2, 130, "south")
    f.put("floor_cushion", 105, 2, 132, "north")
    f.put("floor_cushion", 104, 2, 131, "east")
    f.put("crate_stack", 110, 2, 130)
    f.put("mall_trash_bin", 104, 2, 130, "south")
    f.put("lantern_red", 105, 4, 131)


def rail_spur(f: Fitter) -> None:
    """The goods siding (X122..126, Z34..84): two flat wagons, one with its box on it, one that was being unloaded under fire."""
    f.over("road_gravel_shoulder", (122, 126), 0, (34, 84))
    f.put("buffer_stop", (123, 125), 1, 34, "south")
    f.put("buffer_stop", (123, 125), 1, 84, "north")
    bogies = {z for z0 in (35, 66) for z in (z0 + 1, z0 + 2, z0 + 9, z0 + 10)}
    for z in range(35, 84):
        if z in bogies:
            f.put("gantry_steel_truss", (123, 125), 1, z)
        else:
            f.big("rail_track", 123, 1, z, "north")
    for z0 in (35, 66):
        f.put("deck_plate", (122, 126), 2, (z0, z0 + 11))
    # Wagon 1: a box still sealed. Wagon 2: a load half thrown off, and a man behind it
    f.over("shipping_container_green", (122, 126), (3, 6), (36, 45))
    f.over(AIR, (123, 125), (4, 5), (37, 44))
    f.over("shipping_container_roof", (122, 126), 6, (36, 45))
    f.put("crate_stack", [123, 124], 3, 67)
    f.put("crate_stack", 124, 4, 67)
    f.put("cable_reel", 125, 3, 69, "east")
    f.put("crate_stack", 123, 3, 72)
    f.put("supply_pallet", (124, 125), 3, 74, "north")
    f.put("sandbag", 122, 3, (69, 71), "west", layers="3", damaged="false")
    f.put("crate_stack", (124, 125), 3, 76)
    f.put("crate_stack", 121, 1, 71)
    f.put("crate_stack", 127, 1, 73)
    f.put("wood_debris", 120, 1, 72, "north")
    f.put("blood_decal", 123, 3, 70)
    f.put("warning_post", [121, 127], 1, [35, 83], "north")


def warehouse_shell(f: Fitter) -> None:
    """The bonded warehouse (X130..155, Z34..62): sheet iron on a concrete foot, light from a strip under the eaves."""
    x_all, z_all = (130, 155), (34, 62)
    f.skin("weathered_concrete", "quay_concrete", x_all, (1, 2), z_all)
    f.skin("weathered_concrete", "mall_cladding_ivory", x_all, 3, z_all)
    f.skin("weathered_concrete", "town_corrugated_blue", x_all, (4, 11), z_all)
    f.over("town_roof_felt", (131, 154), 11, (35, 61))
    f.windows("window_ribbon", (133, 152), 9, 34, "north", broken=(2, 3, 11, 17), boarded=(7,))
    f.windows("window_ribbon", (133, 152), 9, 62, "south", broken=(5, 6, 14), boarded=(10, 11))
    f.windows("window_ribbon", 130, 9, (37, 59), "west", broken=(1, 8, 9, 19), boarded=(14,))
    f.windows("window_ribbon", 155, 9, (37, 59), "east", broken=(4, 12, 13))
    for x in (134, 144, 152):
        f.put("roof_vent", x, 12, 42)
    f.big("rooftop_ac_unit", 138, 12, 54, "south")
    f.put("vent_duct", (140, 146), 12, 54, "north")
    for x in (130, 140, 148, 155):
        f.put("concrete_pilaster", x, (1, 10), 63, "south")
        f.put("concrete_pilaster", x, (1, 10), 33, "north")
    for z in (36, 45, 53, 60):
        f.put("concrete_pilaster", 129, (1, 10), z, "west")
    f.put("downpipe", 129, (1, 10), 61, "west")
    f.put("downpipe", 153, (1, 10), 33, "north")
    f.put("exhaust_fan", [135, 151], 6, 33, "north", state="off")
    f.put("exhaust_fan", 129, 6, 41, "west", state="off")
    f.put("electric_meter", 129, 2, 54, "west")
    for z, kind in ((46, "4"), (52, "5")):
        f.put("stencil_decal", 129, 3, z, "west", face="wall", kind=kind)
    f.put("stencil_decal", 147, 3, 63, "south", face="wall", kind="3")
    f.put("concrete_canopy", (141, 147), 5, 63, "south")
    # Shutters: the yard door up, the south one stuck half way
    f.put("roller_shutter", 130, (1, 4), (47, 51), "west", state="open")
    f.put("roller_shutter", (142, 146), 4, 62, "south", state="closed")
    f.put("roller_shutter", (142, 146), 3, 62, "south", state="half")
    f.put("roller_shutter", (142, 146), (1, 2), 62, "south", state="open")


def warehouse(f: Fitter) -> None:
    """Inside (X131..154, Z35..61, Y1..10): aisles of pallet racks to fight through, the broker's loft, a way over the strong room."""
    # Racks three high; the goods worth a search are at the aisles' ends
    for y, how in ((1, "loaded"), (2, "loaded"), (3, "empty")):
        f.put("pallet_rack", (144, 152), y, 50, "north", condition=how)
        f.put("pallet_rack", (144, 152), y, 51, "south", condition="empty" if y == 2 else how)
        f.put("pallet_rack", (148, 153), y, 56, "north", condition=how)
        f.put("pallet_rack", (144, 153), y, 57, "south", condition=how if y != 1 else "empty")
        f.put("pallet_rack", 135, y, (36, 43), "west", condition=how)
        f.put("pallet_rack", 136, y, (36, 43), "east", condition="loaded" if y == 1 else "empty")
    f.put("hardware_shelf", 145, 1, 56, "north", loot_marks(base=24), condition="stocked")
    f.put("electronics_shelf", 146, 1, 56, "north", loot_marks(base=26), condition="stocked")
    f.put("pallet_cargo", 147, 1, 56, "north", loot_marks(base=24))
    f.put("crate_stack", 144, 1, 56)
    for z in (42, 44, 52, 54):
        f.put("cargo_rack", 131, 1, z, "east", loot_marks(base=22), condition="stocked")
        f.put("cargo_rack", 131, 2, z, "east", condition="empty")
    f.put("cargo_rack", 131, (1, 2), [*range(36, 42), 43, 45, 53, 55, 56, 57], "east", condition="empty")
    tall_machine(f.w, "display_cooler", 154, 1, 54, "west", loot_marks(base=24))
    f.put("paper_box_stack", 154, 1, 53, "west")
    f.put("crate_stack", 154, 1, 52)
    f.put("supply_pallet", 154, 1, 48, "west")
    f.put("crate_stack", (152, 153), 1, 60)
    f.put("crate_stack", 153, (2, 3), 60)
    # Under the loft and in the north-west bay
    f.put("supply_pallet", (138, 139), 1, 41, "north")
    f.put("crate_stack", (138, 139), 1, 42)
    f.put("crate_stack", 139, 2, 42)
    f.put("pallet_jack", 138, 1, 45, "north")
    f.put("steel_scaffolding", 133, 1, 45)
    f.put("crate_stack", (137, 138), 1, 53)
    f.put("crate_stack", 137, 2, 53)
    f.put("cable_reel", 142, 1, 53, "north")
    f.put("sandbag", (142, 143), 1, 59, "south", layers="3", damaged="false")
    f.put("sandbag", 146, 1, 59, "south", layers="2", damaged="true")
    f.put("catwalk_railing", 133, 1, (54, 59), "west")
    f.put("catwalk_railing", 136, 1, (54, 59), "east")
    f.put("catwalk_railing", (134, 135), 1, 53, "north")
    f.put("conveyor_belt", (149, 151), 1, 54, "north")
    f.put("crate_stack", 150, 2, 54)
    f.put("scattered_papers", 147, 1, 54, "north")
    f.put("wood_debris", [143, 151], 1, 48, "north")
    f.put("blood_decal", (144, 145), 1, 60)
    f.put("stencil_decal", (132, 134), 1, 47, "east", face="floor", kind="6")
    f.put("fire_extinguisher", 140, 2, 39, "west")
    # The broker's loft
    f.put("catwalk_railing", (133, 140), 6, 47, "south")
    f.put("customs_file_cabinet", 131, 6, 47, "east", loot_marks(base=24))
    f.put("office_desk", (133, 136), 6, 52, "north")
    f.put("crt_monitor", [133, 135], 7, 52, "north")
    f.put("swivel_chair", [133, 136], 6, 51, "south")
    f.put("steel_bookshelf", 131, 6, (51, 52), "east", condition="empty")
    f.put("planter", 137, 6, 52, "north")
    f.put("scattered_papers", 134, 6, 50, "north")
    # and over to the strong room's roof, where the rest of the seized goods were put
    f.over("quay_concrete", (141, 143), 5, (47, 49))
    f.over("steel_stairs", (141, 142), 6, 47, "north", half="bottom", shape="straight")
    f.put("catwalk_railing", (141, 143), 6, 49, "north")
    f.put("supply_pallet", (148, 150), 7, 40, "north")
    f.put("crate_stack", (148, 149), 7, 41)
    f.put("crate_stack", 149, 8, 41)
    f.put("crate_stack", (152, 154), 7, 36)
    f.put("crate_stack", 153, 8, 36)
    f.put("cargo_rack", (144, 147), 7, 35, "south", condition="empty")
    f.put("sandbag", (147, 149), 7, 45, "south", layers="3", damaged="false")
    f.put("sleeping_bag", 152, 7, 44, "west")
    f.put("oil_drum", 154, 7, 45, "west")
    f.put("industrial_lamp", 133, 4, 49, "south", state="on")
    f.put("industrial_lamp", 139, 4, 50, "south", state="broken")
    for x, z, state in ((137, 48, "on"), (147, 48, "on"), (137, 57, "broken"), (147, 57, "on"), (133, 39, "on"), (147, 40, "on")):
        f.put("high_bay_lamp", x, 10, z, state=state)


def seizure_vault(f: Fitter) -> None:
    """The seizure vault (vault 3, X143..152, Y1..4, Z37..44), purple card: goods held against a fine that nobody will pay."""
    lock = "apoc_facility:industrial_customs"
    f.put("contraband_case", 152, 1, 37, "west", loot_marks(base=40, lock=lock))
    f.put("contraband_case", 152, 1, 39, "west", loot_marks(base=42, lock=lock))
    f.put("commercial_safe", 152, 1, 41, "west", loot_marks(base=42, lock=lock))
    f.put("customs_file_cabinet", 152, 1, 43, "west", loot_marks(base=38, lock=lock))
    f.put("export_supply_pallet", 145, 1, 44, "north", loot_marks(base=38, lock=lock))
    f.put("pallet_rack", (147, 150), 1, 37, "south", condition="loaded")
    f.put("pallet_rack", (147, 150), 2, 37, "south", condition="empty")
    f.put("pallet_rack", (147, 150), 1, 44, "north", condition="loaded")
    f.put("pallet_rack", (147, 150), 2, 44, "north", condition="empty")
    f.put("folding_table", (147, 148), 1, (40, 41), "north")
    f.put("lab_microscope_set", 147, 2, 40, "north")
    f.put("crate_stack", 144, 1, 44)
    f.put("weapon_rack", 145, 2, 37, "south", display="rifle")
    f.put("scattered_papers", 149, 1, 42, "north")
    f.put("industrial_lamp", 147, 4, 40, "south", state="on")


def cold_terminal(f: Fitter) -> None:
    """The cold boxes (X134..154, Z67..72) and their yard: one of vaccines, one that took the dead when the power went."""
    f.over("deck_plate", (135, 142), 0, (69, 71))
    f.over("deck_plate", (146, 153), 0, (69, 71))
    f.put("medical_refrigerator", 135, 1, 69, "south", loot_marks(base=26))
    tall_machine(f.w, "display_cooler", 142, 1, 69, "south", loot_marks(base=24))
    f.put("cargo_rack", (136, 141), 1, 69, "south", condition="empty")
    f.put("cargo_rack", (137, 140), 2, 69, "south", condition="empty")
    f.put("cryo_dewar", 135, 1, 71, "east")
    f.put("supply_pallet", 142, 1, 71, "west")
    f.put("cleanroom_light_panel", 138, 3, 70, "north", state="on")
    f.put("export_supply_pallet", 146, 1, 69, "south", loot_marks(base=24))
    f.put("shipping_crate", 153, 1, 69, "south", loot_marks(base=24))
    f.put("morgue_locker", (148, 151), (1, 2), 69, "south")
    f.put("body_bag", [147, 152], 1, 69, "north")
    f.put("body_bag", 146, 1, 71, "east")
    f.put("body_bag", 153, 1, 71, "west")
    f.put("wheeled_gurney", 152, 1, 71, "west")
    f.put("blood_decal", (148, 149), 1, 71)
    f.put("cleanroom_light_panel", 150, 3, 70, "north", state="broken")
    f.big("reefer_unit", 133, 1, 71, "west")
    f.big("reefer_unit", 155, 1, 69, "east")
    # A third one, sealed, set down across the yard
    f.put("reefer_wall", (145, 154), (1, 3), (82, 86))
    f.over("shipping_container_roof", (145, 154), 4, (82, 86))
    f.big("reefer_unit", 144, 1, 85, "west")
    # Outside: the plant that kept them cold, and a wash place
    f.put("trailer_generator", 144, 1, 75, "south", state="broken")
    f.put("fuel_jerrycan", 145, 1, 75, "south")
    f.put("cable_reel", 147, 1, 76, "north")
    f.put("jersey_barrier", (133, 135), 1, 79, "north")
    f.put("jersey_barrier", (147, 150), 1, 78, "north")
    f.put("supply_pallet", (138, 139), 1, 82, "north")
    f.put("crate_stack", 138, 1, 83)
    f.put("crate_stack", (143, 144), 1, 81)
    f.put("crate_stack", 143, 2, 81)
    f.put("pallet_jack", 141, 1, 79, "west")
    f.put("body_bag", [152, 153], 1, 75, "south")
    f.put("body_bag", 153, 1, 77, "south")
    f.put("biohazard_bin", 154, 1, 74, "west")
    f.put("quarantine_notice_board", 153, 2, 73, "south")
    f.put("floodlight", 133, 1, 74, "east", state="on")


# ------------------------------------------------------------------------------------------------------------ the quay and the ship

def quay_side(f: Fitter) -> None:
    """The pilots' slip (X14..23, Z90..136), the quay (Z90..101) and what stands up on the cranes."""
    f.put("crate_stack", [15, 16], 1, 108)
    f.put("crate_stack", 15, 2, 108)
    f.put("fishing_net_pile", 22, 1, [106, 122], "west")
    f.put("oil_drum", [21, 22], 1, 112, "north")
    f.put("fuel_jerrycan", 20, 1, 112, "north")
    f.put("crate_stack", (18, 19), 1, 121)
    f.put("coiled_mooring_rope", 16, 1, 126, "east")
    f.put("sandbag", (17, 20), 1, 129, "south", layers="3", damaged="false")
    f.put("blood_decal", 19, 1, 127)
    f.put("wood_debris", 17, 1, 115, "north")
    f.put("stencil_decal", (28, 33), 2, 91, "north", face="floor", kind="6")
    # The quay: a load set down in a hurry, and shelter between the cranes
    f.put("crate_stack", (57, 58), 2, 93)
    f.put("crate_stack", 57, 3, 93)
    f.put("supply_pallet", (56, 57), 2, 98, "north")
    f.put("cable_reel", 86, 2, 98, "north")
    f.put("crate_stack", (124, 125), 2, 98)
    f.put("crate_stack", 124, 3, 98)
    f.put("jersey_barrier", (64, 67), 2, 96, "north")
    f.put("jersey_barrier", (115, 117), 2, 98, "north")
    f.put("floodlight", [63, 120], 2, 100, "south", state="on")
    f.put("oil_drum", [130, 131, 132], 2, 92, "north")
    f.put("pallet_jack", 60, 2, 97, "north")
    f.put("fishing_net_pile", 28, 2, 98, "east")
    f.put("crate_stack", (148, 149), 2, 99)
    # Under crane 1 its slings and what it last set down, under crane 2 the fitters' corner
    f.put("crate_stack", (42, 43), 2, 93)
    f.put("crate_stack", 42, 3, 93)
    f.put("supply_pallet", 44, 2, 93, "south")
    f.put("coiled_mooring_rope", 40, 2, 93, "south")
    f.put("cable_reel", 46, 2, 97, "west")
    f.put("oil_drum", [45, 46], 2, 99, "north")
    f.put("wood_debris", 41, 2, 98, "north")
    f.put("sandbag", (40, 41), 2, 100, "south", layers="3", damaged="false")
    f.put("workbench_vise", (104, 105), 2, 93, "south")
    f.put("cable_reel", 107, 2, 93, "south")
    f.put("steel_scaffolding", 110, (2, 3), 95)
    f.put("supply_pallet", 109, 2, 98, "west")
    f.put("crate_stack", 110, 2, 98)
    f.put("sandbag", (105, 106), 2, 100, "south", layers="3", damaged="false")
    f.put("rust_stain_decal", 106, 2, 95, "north", face="floor")
    # Crane 1: the winch house everybody knows of
    lock = "apoc_facility:industrial_ops"
    f.put("industrial_toolbox", 40, 16, 98, "south", loot_marks(base=28, lock=lock))
    f.put("marine_junction_cabinet", 42, 16, 98, "south", loot_marks(base=30, lock=lock))
    f.put("mechanical_parts_crate", 40, 16, 101, "north", loot_marks(base=28, lock=lock))
    f.big("switchgear_cabinet", 41, 16, 98, "south")
    f.put("electric_breaker", 43, 17, 98, "south", state="on")
    f.put("workbench_vise", (42, 43), 16, 101, "north")
    f.put("cable_reel", 44, 16, 98, "west")
    f.put("industrial_lamp", 42, 19, 99, "south", state="on")
    f.put("catwalk_railing", (38, 48), 16, 91, "south")
    # Crane 2: the driver's cab, glazed towards the ship
    f.windows("window_ribbon", (104, 109), (17, 18), 100, "south", broken=(2, 9))
    f.windows("window_ribbon", 103, (17, 18), (95, 98), "west", broken=(5,))
    f.windows("window_ribbon", 110, (17, 18), (97, 98), "east", broken=(0,))
    f.put("crane_seat", 106, 16, 98, "south")
    f.put("engine_control_panel", (104, 105), 16, 99, "north")
    f.put("rugged_terminal", 107, 16, 99, "north", state="broken")
    f.put("industrial_toolbox", 105, 16, 94, "south", loot_marks(base=24))
    f.put("marine_junction_cabinet", 108, 16, 94, "south", loot_marks(base=24))
    f.put("electric_breaker", 106, 17, 94, "south", state="on")
    f.put("fire_extinguisher", 104, 17, 94, "south")
    f.put("sleeping_bag", 104, 16, 96, "west")
    f.put("scattered_papers", 107, 16, 96, "north")
    f.put("industrial_lamp", 107, 18, 97, "south", state="broken")
    f.put("catwalk_railing", (102, 112), 16, 91, "south")


def ship_shell(f: Fitter) -> None:
    """The freighter's plating inside, her bridge glass and portholes, and the doors to the wings and the engine room."""
    # Below deck: ribbed plating on the inner faces; no container undersides over one's head
    f.skin("mall_cladding_red", "hull_plating", (45, 125), (-3, 0), [109, 141])
    f.skin("mall_cladding_red", "hull_plating", [45, 125], (-3, 0), (110, 140))
    f.over("deck_plate", (46, 124), -4, (110, 140))
    f.skin(["shipping_container_red", "shipping_container_blue", "shipping_container_green", "shipping_container_yellow"],
           "deck_plate", (46, 124), 1, (108, 142))
    # Superstructure: portholes below, glass round the bridge
    for y in (3, 8, 13):
        for z in (112, 120, 128, 132, 136):
            f.over("porthole", 130, y, z, "east")
            f.over("porthole", 143, y, z, "west")
        for x in (132, 135, 138, 141):
            f.over("porthole", x, y, 110, "south")
            f.over("porthole", x, y, 140, "north")
    for y in (6, 11, 16, 21):
        for x in range(130, 144):
            f.over("mall_cladding_blue", x, y, [110, 140])
        for z in range(110, 141):
            f.over("mall_cladding_blue", [130, 143], y, z)
    f.over("deck_plate", (130, 136), 16, [110, 140])
    f.w.place_door(143, 2, 122, "apoc_facility:ship_door", "east")
    f.put("catwalk_railing", 147, 2, (113, 137), "west")
    f.put("catwalk_railing", (144, 147), 2, 112, "south")
    f.put("catwalk_railing", (144, 147), 2, 138, "north")
    f.put("dock_cargo_winch", 145, 2, 118, "east")
    f.put("coiled_mooring_rope", 145, 2, [115, 131], "east")
    f.put("mooring_bollard", 146, 2, [120, 128], "east")
    f.put("crate_stack", 144, 2, (134, 135))
    f.put("oil_drum", 144, 2, 126, "east")
    f.put("sleeping_bag", 145, 2, 136, "west")
    f.put("life_ring_cabinet", 144, 3, 124, "east")
    f.windows("window_ribbon", 130, (18, 19), (112, 138), "west", broken=(6, 7, 21, 33, 40), boarded=(14, 15))
    f.windows("window_ribbon", 143, (18, 19), (114, 136), "east", broken=(8, 30))
    f.windows("window_ribbon", (136, 141), (18, 19), 110, "north", broken=(3,))
    f.windows("window_ribbon", (136, 141), (18, 19), 140, "south", broken=(6, 7))
    f.w.place_door(133, 17, 110, "apoc_facility:ship_door", "north")
    f.w.place_door(133, 17, 140, "apoc_facility:ship_door", "south")
    f.put("catwalk_railing", (130, 136), 17, 108, "south")
    f.put("catwalk_railing", (130, 136), 17, 142, "north")
    f.put("catwalk_railing", 130, 17, [109, 141], "east")
    f.put("catwalk_railing", 136, 17, [109, 141], "west")
    f.put("searchlight", 131, 17, 109, "north", state="on")
    f.put("searchlight", 131, 17, 141, "south", state="on")
    f.put("life_ring_cabinet", 129, 3, [113, 119], "west")
    f.put("life_ring_cabinet", [132, 138], 13, 109, "north")
    f.put("life_ring_cabinet", [132, 138], 13, 141, "south")
    f.put("rust_stain_decal", 129, 9, [114, 128, 137], "west", face="wall")
    f.put("rust_stain_decal", 129, 14, [122, 131], "west", face="wall")
    # The way up out of the engine room: along the keel under the store, and up to the mess
    f.over(AIR, (125, 142), (-3, -1), (111, 112))
    f.over("deck_plate", (125, 142), -4, (111, 112))
    f.skin("mall_cladding_red", "hull_plating", (126, 143), (-3, -1), [110, 113])
    f.stairs("steel_stairs", (141, 142), -3, 113, "south", 5, under="hull_plating")
    f.put("industrial_lamp", 133, -1, 111, "south", state="on")
    f.put("bunker_wall_pipes", (127, 131), -2, 112, "north")
    f.put("fire_extinguisher", 137, -2, 112, "north")
    f.put("oil_drum", 129, -3, 111, "south")


def holds(f: Fitter) -> None:
    """The two holds (X46..72 and X74..102, Z110..140, Y-3..0): boxes and nets to fight round, a stowaways' camp in the first."""
    def box(x0, z0, x1, z1, colour, through=False):
        f.put(f"shipping_container_{colour}", (x0, x1), (-3, -2), (z0, z1))
        f.put("shipping_container_roof", (x0, x1), -1, (z0, z1))
        if through:
            f.over(AIR, (x0, x1), (-3, -2), (z0 + 1, z1 - 1))

    box(47, 112, 56, 116, "red")
    box(47, 120, 56, 123, "blue", through=True)
    box(47, 129, 56, 133, "green")
    box(65, 117, 71, 121, "yellow")
    box(65, 129, 71, 133, "red", through=True)
    f.put("shipping_crate", 46, -3, 118, "east", loot_marks(base=28))
    f.put("export_supply_pallet", 46, -3, 126, "east", loot_marks(base=28))
    f.put("contraband_case", 46, -3, 140, "north", loot_marks(base=32))
    f.put("crate_stack", (65, 66), (-3, -2), (124, 125))
    f.put("crate_stack", 65, -1, 124)
    f.put("crate_stack", (58, 59), -3, 120)
    f.put("crate_stack", 58, -2, 120)
    f.put("supply_pallet", (68, 69), -3, 112, "north")
    f.put("crate_stack", 69, -3, 111)
    f.put("cargo_net", (47, 52), (-3, -1), 117, "south")
    f.put("cargo_net", (66, 70), (-3, -1), 128, "north")
    f.put("oil_drum", [46, 47], -3, 110, "south")
    f.put("oil_drum", 72, -3, [118, 119, 131], "west")
    f.put("cable_reel", 63, -3, 116, "north")
    # The stowaways: bedding along the hull behind the green box
    f.put("sleeping_bag", [48, 50, 52], -3, 140, "north")
    f.put("field_stove", 54, -3, 140, "north", state="off")
    f.put("water_jerrycan", 55, -3, 140, "north")
    f.put("crate_stack", 56, -3, (139, 140))
    f.put("medical_screen", 47, -3, 138, "south")
    f.put("folding_table", (50, 51), -3, 137, "north")
    f.put("scattered_papers", 53, -3, 138, "north")
    f.put("blood_decal", (57, 58), -3, 126)
    f.put("caution_a_frame", 58, -3, 128, "west")
    # The second
    box(76, 117, 85, 121, "green", through=True)
    box(89, 117, 99, 121, "blue")
    box(76, 129, 85, 133, "yellow")
    box(89, 129, 99, 133, "red", through=True)
    f.put("cargo_rack", 82, -3, 140, "north", loot_marks(base=28), condition="stocked")
    f.put("export_supply_pallet", 84, -3, 140, "north", loot_marks(base=28))
    f.put("cargo_rack", (78, 81), -3, 140, "north", condition="empty")
    f.put("cargo_rack", (78, 80), -2, 140, "north", condition="empty")
    f.put("crate_stack", (92, 93), (-3, -2), (125, 126))
    f.put("crate_stack", 94, -3, 125)
    f.put("crate_stack", (87, 88), (-3, -2), (111, 112))
    f.put("crate_stack", (87, 88), -3, 137)
    f.put("crate_stack", 88, -2, 137)
    f.put("crate_stack", 81, -3, (124, 125))
    f.put("supply_pallet", (78, 80), -3, 112, "north")
    f.put("supply_pallet", (91, 92), -3, 139, "north")
    f.put("cargo_net", (90, 97), (-3, -1), 116, "north")
    f.put("cargo_net", (77, 84), (-3, -1), 134, "south")
    f.put("pallet_jack", 88, -3, 123, "east")
    f.put("cable_reel", [75, 101], -3, 119, "north")
    f.put("oil_drum", 102, -3, [130, 131], "west")
    f.put("oil_drum", 74, -3, [118, 132], "east")
    f.put("coiled_mooring_rope", 97, -3, 136, "north")
    f.put("wood_debris", 86, -3, 128, "north")
    f.put("rust_stain_decal", [56, 66, 80, 98], -2, 110, "south", face="wall")
    for x, z, state in ((50, 118, "on"), (69, 115, "broken"), (52, 136, "broken"), (69, 136, "on"),
                        (81, 114, "on"), (99, 116, "on"), (58, 118, "broken"), (81, 137, "broken"), (98, 137, "on")):
        f.put("industrial_lamp", x, 0, z, "south", state=state)


def engine_room(f: Fitter) -> None:
    """The engine room (X104..124, Z110..140): two diesels and their shafts, a walk between them, the boards at the after end."""
    for z in (117, 130):
        f.big("marine_engine", 109, -3, z + 2, "west")
        f.put("pipe_large", (115, 124), -3, z + 1, axis="x")
        f.put("pipe_large", (104, 124), 0, z + 1, axis="x")
    f.put("engine_control_panel", 124, -3, [*range(122, 128)], "west")
    f.put("swivel_chair", 123, -3, 124, "east")
    f.put("soviet_gauge_panel", 124, -1, (122, 127), "west", state="on")
    f.big("switchgear_cabinet", 124, -3, 114, "west")
    f.big("switchgear_cabinet", 124, -3, 115, "west")
    f.put("field_generator", 118, -3, 111, "south", state="on")
    f.put("fuel_pipe_manifold", 121, -3, 111, "south")
    f.put("oil_drum", (113, 114), -3, 111, "south")
    f.put("oil_drum", 113, -2, 111, "south")
    f.put("sump_pump", (105, 106), -3, 111, "south")
    f.put("bunker_wall_pipes", [*range(105, 113)], -1, 110, "south")
    f.put("mechanical_parts_crate", 112, -3, 140, "north", loot_marks(base=28))
    f.put("marine_junction_cabinet", 116, -3, 140, "north", loot_marks(base=28))
    f.put("industrial_toolbox", 120, -3, 140, "north", loot_marks(base=28))
    f.put("workbench_vise", (117, 119), -3, 140, "north")
    f.put("cargo_rack", (113, 115), (-3, -2), 140, "north", condition="empty")
    f.put("cable_reel", 123, -3, 139, "north")
    f.put("supply_pallet", 118, -3, 136, "north")
    f.put("crate_stack", 119, -3, 136)
    f.put("ash_scorch_decal", (116, 117), -3, 133, "north")
    f.put("steel_scaffolding", 108, (-3, -2), 122)
    f.put("wood_debris", 116, -3, 122, "north")
    f.put("exit_sign", 124, 0, 112, "west", state="on")
    for x, z, state in ((114, 113, "on"), (122, 120, "on"), (110, 137, "broken"), (120, 137, "on")):
        f.put("industrial_lamp", x, 0, z, "south", state=state)
    f.put("emergency_beacon", 104, -1, 129, "east", state="on")


def crew_house(f: Fitter) -> None:
    """The crew's house (X131..142, Z111..139): galley and mess on the deck, cabins on two decks over it, the bridge on top."""
    steel = "tank_shell"
    # Deck 1: the mess, with its galley aft
    f.wall(steel, (131, 142), (2, 5), 126, doors=[(134, 135)])
    f.put("crew_locker", [132, 134], 2, 111, "south", loot_marks(base=24))
    f.put("ration_box", 136, 2, 111, "south", loot_marks(base=22))
    f.put("steel_scaffolding", (137, 138), 2, 111)
    for z in (114, 121):
        f.put("mess_table", (136, 138), 2, z, "north")
        f.put("mess_bench", (136, 138), 2, z - 1, "south")
        f.put("mess_bench", (136, 137), 2, z + 1, "north")
    f.put("tv_old", 142, 2, 125, "west")
    f.put("waiting_bench", 131, 2, (120, 122), "east")
    f.put("water_dispenser_military", 131, 2, 125, "east")
    f.put("military_bulletin_board", 137, 3, 125, "north")
    f.put("canteen_counter", (131, 133), 2, 128, "south")
    f.put("kitchen_counter", 131, 2, [130, 131, 134], "east")
    f.put("kitchen_stove", 131, 2, 132, "east")
    f.put("kitchen_sink", 131, 2, 133, "east")
    f.put("kitchen_counter", 131, 2, 135, "east")
    f.put("steel_scaffolding", (133, 135), 2, 139)
    f.put("paper_box_stack", [133, 134], 3, 139, "north")
    f.put("steel_scaffolding", 136, (2, 3), 139)
    f.put("oil_drum", 137, 2, 139, "north")
    f.put("hazmat_rack", 138, 2, 139, "north")
    f.put("mall_trash_bin", 131, 2, 137, "east")
    f.put("broken_glass_debris", 134, 2, 131, "north")
    f.put("blood_decal", 135, 2, (127, 129))
    f.put("fire_extinguisher", 137, 3, 127, "south")
    for x, z, state in ((134, 114, "on"), (138, 118, "on"), (134, 124, "broken"), (134, 131, "on"), (138, 136, "on")):
        f.put("industrial_lamp", x, 5, z, "south", state=state)

    # Decks 2 and 3: cabins to port and starboard of the passage, west of a bulkhead
    def cabins(y):
        f.wall(steel, 136, (y, y + 3), (111, 122), doors=[(113, 113, 2), (119, 119, 2)])
        f.wall(steel, 136, (y, y + 3), (126, 139), doors=[(129, 129, 2), (135, 135, 2)])
        for z in (116, 122, 126, 132):
            f.wall(steel, (131, 135), (y, y + 3), z)
        for z, state in ((113, "on"), (119, "broken"), (129, "on"), (136, "broken")):
            f.put("industrial_lamp", 133, y + 3, z, "south", state=state)
        for z, state in ((113, "broken"), (131, "on")):
            f.put("industrial_lamp", 138, y + 3, z, "south", state=state)

    cabins(7)
    f.put("customs_file_cabinet", 131, 7, 111, "south", loot_marks(base=28))
    f.put("contraband_case", 131, 7, 115, "east", loot_marks(base=30))
    f.desk(133, 7, 111, "south")
    f.put("steel_bookshelf", (134, 135), 7, 115, "north", condition="empty")
    f.put("scattered_papers", 134, 7, 113, "north")
    f.put("ash_scorch_decal", 132, 7, 114, "north")
    for z in (118, 121, 127, 131):
        f.bed("bunk_bed_frame", 131, 7, z, "west", 2)
    f.put("steel_scaffolding", 135, 7, 121)
    f.put("folding_table", 134, 7, 117, "south")
    f.put("fuel_jerrycan", 135, 7, 127, "south")
    f.put("clothing_rack", 134, 7, 131, "north")
    for z in (134, 138):
        f.bed("bunk_bed_frame", 131, 7, z, "west", 2)
    f.put("folding_table", (133, 134), 7, 139, "north")
    f.put("sleeping_bag", 134, 7, 137, "north")
    f.put("blood_decal", (133, 134), 7, 124)
    # Wash place and lounge along the passage
    f.put("barracks_washbasin", (138, 140), 7, 111, "south")
    f.put("barracks_toilet", 142, 7, [112, 114], "west")
    f.put("medical_screen", 142, 7, 113, "south")
    f.put("waiting_bench", 142, 7, (136, 138), "west")
    f.put("low_table", 140, 7, 137, "west")
    f.put("tv_old", 139, 7, 139, "north")
    f.put("mall_trash_bin", 142, 7, 139, "west")
    for y, z in ((7, 131), (12, 123), (17, 116)):
        f.put("catwalk_railing", 139, y, (z, z + 3), "west")
        f.put("catwalk_railing", (140, 141), y, z + 4, "south")
    f.put("sandbag", (137, 138), 7, 128, "south", layers="3", damaged="false")

    cabins(12)
    # Sick bay
    f.put("medicine_cabinet", 131, 12, 113, "east", loot_marks(base=28))
    f.put("wheeled_gurney", 133, 12, 111, "west")
    f.put("iv_stand", 135, 12, 111, "south")
    f.put("scrub_sink", 131, 12, 111, "south")
    f.put("medical_screen", 132, 12, 115, "north")
    f.put("body_bag", 134, 12, 115, "west")
    f.put("blood_decal", (133, 134), 12, 113)
    # Mate, chief engineer, and the captain aft
    f.bed("bunk_bed_frame", 131, 12, 118, "west", 1)
    f.desk(134, 12, 121, "north")
    f.put("steel_scaffolding", 131, 12, 121)
    f.bed("bunk_bed_frame", 131, 12, 128, "west", 1)
    f.put("steel_bookshelf", (133, 134), 12, 131, "north", condition="empty")
    f.put("folding_table", 131, 12, 131, "north")
    f.put("first_aid_kit", 131, 12, 135, "east", loot_marks(base=26))
    f.over("mall_terrazzo_tile", (131, 135), 11, (133, 139))
    f.bed("bunk_bed_frame", 131, 12, 138, "west", 1)
    f.desk(134, 12, 139, "north", None)
    f.put("office_desk", 133, 12, 139, "north")
    f.put("steel_bookshelf", (131, 132), 12, 133, "south", condition="empty")
    f.put("planter", 135, 12, 133, "south")
    f.put("tactical_map_table", 131, 12, (123, 125), "east")
    f.put("scattered_papers", 133, 12, 124, "north")
    f.put("waiting_bench", 142, 12, (128, 130), "west")
    f.put("life_ring_cabinet", 142, 13, 126, "west")
    f.put("crate_stack", (137, 138), 12, 139)

    # The bridge: consoles under the glass, the helm in their middle, the chart table behind
    f.put("ship_console", 131, 17, [*range(113, 123), *range(126, 138)], "east")
    f.put("helm_wheel", 132, 17, 124, "east")
    f.put("swivel_chair", 133, 17, [118, 130], "west")
    f.put("tactical_map_table", (136, 137), 17, (123, 125), "north")
    f.put("folding_chair", 138, 17, 124, "west")
    f.put("server_rack", 142, 17, (126, 128), "west", state="broken")
    f.put("office_desk", 142, 17, (130, 132), "west")
    f.put("radio_station", 142, 18, 131, "west", state="on")
    f.put("rugged_terminal", 142, 18, 130, "west", state="broken")
    f.put("swivel_chair", 141, 17, 131, "east")
    f.put("contraband_case", 142, 17, 139, "west", loot_marks(base=34))
    f.put("steel_bookshelf", (138, 140), 17, 139, "north", condition="empty")
    f.put("waiting_bench", (138, 140), 17, 111, "south")
    f.put("scattered_papers", 135, 17, 127, "north")
    f.put("scattered_papers", 134, 17, 116, "east")
    f.put("broken_glass_debris", 132, 17, 119, "north")
    f.put("blood_decal", (133, 134), 17, 123)
    f.put("bunker_wall_clock", 134, 19, 111, "south", state="broken")
    for z, state in ((114, "on"), (124, "broken"), (133, "on")):
        f.put("industrial_lamp", 135, 20, z, "south", state=state)


def main_deck(f: Fitter) -> None:
    """The weather deck keeps its lanes between the boxes; only the ship's own gear is added at the rails."""
    f.put("life_ring_cabinet", [48, 72, 97, 112], 3, 108, "south")
    f.put("life_ring_cabinet", [47, 84, 104, 122], 3, 142, "north")
    f.put("coiled_mooring_rope", [58, 126], 2, 109, "south")
    f.put("coiled_mooring_rope", [59, 113], 2, 141, "north")
    f.put("dock_cargo_winch", 40, 4, 133, "east")
    f.put("mooring_bollard", 34, 4, [116, 134], "west")
    f.put("roof_vent", [74, 98], 2, 141)
    f.put("oil_drum", [72, 73], 2, 109, "south")
    f.put("crate_stack", 115, 2, 126)
    f.put("supply_pallet", 115, 2, 124, "north")
    f.put("blood_decal", (72, 73), 2, 124)
    f.put("rust_stain_decal", [70, 90, 110], 3, 108, "south", face="wall")


def lanes(f: Fitter) -> None:
    """Breaks above eye height across the long straight ways, so that none can be held from one end to the other."""
    # The forecourt behind the wall: boxes left by the last convoy, gabions of the checkpoint
    for x0, x1, z0, z1, colour in ((38, 47, 5, 8, "green"), (106, 115, 3, 6, "red")):
        f.put(f"shipping_container_{colour}", (x0, x1), (1, 3), (z0, z1))
        f.put("shipping_container_roof", (x0, x1), 4, (z0, z1))
    f.big("guard_booth", 60, 1, 6, "north")
    for x, z in ((28, (2, 4)), (50, (2, 3)), (98, (6, 7)), (124, (2, 5)), (134, (6, 9)), (18, (7, 9)), (80, (2, 4)),
                 (92, (2, 3)), (24, (9, 11))):
        f.put("gabion_barrier", x, (1, 2), z, "east")
    # The west road, the lane before the warehouse, the strip behind it
    for x, z in (((31, 32), 32), ((32, 34), 51), ((31, 32), 68), ((33, 34), 74), ((127, 128), 32), ((127, 128), 64), (128, 76),
                 (156, 45), (157, 57), (156, 70), (157, 82)):
        f.put("gabion_barrier", x, (1, 2), z, "north")
    for x, z in ((88, (29, 30)), (87, (32, 34)), (110, (31, 33)), (46, (63, 64)), (62, (26, 27)), (84, (26, 27)), (104, (86, 87)), (122, (86, 87)), (57, 47), (80, (46, 47)), (118, (46, 47)), (62, 51)):
        f.put("crate_stack", x, (1, 2), z)
    f.put("crate_stack", 23, (1, 2), 110)
    f.put("crate_stack", 14, (1, 2), 119)
    # On the skybridge: screens of crates, one side then the other
    for x, z in ((54, (48, 49)), (60, (49, 50)), (86, (49, 50)), (91, (48, 49)), (106, (48, 49)), (111, (49, 50))):
        f.put("crate_stack", x, (6, 7), z)
    # In the holds, off the line of the doors
    for x, z in ((68, (135, 136)), (78, (126, 127)), (90, (135, 136)), (62, (122, 123)), (75, (114, 115)), (101, (113, 114))):
        f.put("crate_stack", x, (-3, -2), z)
    f.put("crate_stack", 82, (2, 3), (134, 135))
    f.put("crate_stack", 112, (2, 3), 136)


def port_wall(f: Fitter) -> None:
    """The customs wall round the port: piers, weeds and warnings, so that it is not one grey band."""
    for x in [*range(8, 62, 9), *range(98, 158, 9)]:
        f.put("concrete_pilaster", x, (1, 3), 0, "north")
    for x in (12, 40, 58, 102, 130, 150):
        f.put("ivy", x, (1, 3), 0, "north")
    f.put("stencil_decal", [63, 96], 2, 0, "north", face="wall", kind="9")
    f.put("weeds", [6, 21, 47, 104, 121, 139], 1, 2, "north", variant="1")


def furnish(w, markers) -> None:
    f = Fitter(w, markers)
    for room in (garage, weigh_office, gatehouse, toll_plaza, quarantine_tent, watchtowers, fuel_tanks,
                 customs_shell, customs_ground, customs_second, customs_third, strong_room, director_vault, customs_roof, fire_escape,
                 skyway, annex_shell, annex_ground, annex_second, utility_level, substation_house,
                 yard_containers, through_containers, rail_spur, warehouse_shell, warehouse, seizure_vault, cold_terminal,
                 quay_side, ship_shell, holds, engine_room, crew_house, main_deck, lanes, port_wall):
        room(f)
    f.done()
