"""Pages of every block of apoc_facility as it stands, sorted for the person who builds: docs/art/blocks/*.jpg.

    cd tools/art; uv run python -X utf8 ../preview/catalogue.py [pages ...]      needs Pillow, which that environment has
    python -X utf8 tools/preview/catalogue.py --check                            any Python: has every block its page?
    python -X utf8 tools/preview/catalogue.py --looks DIR                        any Python: block states in which every random look has a number

A new block goes into PAGES, once: one that is on no page stops the program. How it stands (how big, on a wall, under a ceiling, what goes with it) is read
where Openings.java reads it, from the Java and from openings.json; how many are put side by side follows from the parts its model shows beside its like, and
`*4x3x1` behind an id (wide, high, deep), or behind a heading for all under it, says it outright. What none of that can know is in the tables under PAGES."""
import argparse, fnmatch, itertools, json, math, os, re, subprocess, sys, tempfile
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS, JAVA = ROOT / "apoc-facility/src/main/resources/assets/apoc_facility", ROOT / "apoc-facility/src/main/java"
OUT = ROOT / "docs/art/blocks"
F = "apoc_facility:"

# file, title, [(heading, how many of each, ids)]
PAGES = [
    ("ground", "地面、路、楼梯", [
        ("车道", "4x1x4", """asphalt_road asphalt_slab road_cracked road_patched road_manhole road_line_white road_line_dashed road_line_edge road_line_yellow asphalt_yellow_line
            road_stop_line road_crossing road_gravel_shoulder"""),
        ("人行道和路边", "4x1x4", "sidewalk_paver sidewalk_paver_slab sidewalk_paver_stairs road_curb*4x1x1 gutter_grate*4x1x1 tactile_bars*4x1x2 tactile_dots*4x1x2"),
        ("土", "4x1x4", "town_turf town_soil cracked_mud ash_ground burnt_soil ash_cover"),
        ("雪地", "4x1x4", "snow_ground snow_drift snow_rock shore_ice"),
        ("屋里和码头的地", "4x1x4", """tatami town_wood_slab town_wood_stairs pier_timber_planks pier_timber_slab clinical_tile clinical_tile_slab clinical_tile_stairs cleanroom_floor_tile
            mall_terrazzo_tile mall_terrazzo_slab mall_terrazzo_stairs reinforced_architectural_floor reinforced_floor_plate deck_plate metal_catwalk quay_concrete quay_concrete_slab
            quay_concrete_stairs quay_hazard_curb steel_stairs escalator_stairs"""),
    ]),
    ("walls", "墙", [
        ("城镇的外墙", "4x3x1", """town_plaster_white town_plaster_white_worn town_plaster_grey town_plaster_grey_worn town_plaster_ochre town_plaster_ochre_worn town_tile_white town_tile_brown
            town_wood_siding burnt_siding town_corrugated_blue town_corrugated_rust corrugated_sheet town_block_wall"""),
        ("混凝土和加固的墙", "4x3x1", """weathered_concrete weathered_concrete_slab*4x1x3 weathered_concrete_stairs weathered_concrete_wall bunker_dado_concrete bunker_dado_concrete_stairs
            reinforced_bunker_concrete reinforced_architectural_wall reinforced_architectural_panel reinforced_armor_lining"""),
        ("商场、医院、实验室", "4x3x1", """mall_cladding_ivory mall_cladding_blue mall_cladding_green mall_cladding_red mall_cladding_yellow hospital_dado_tile hospital_dado_tile_stairs
            cleanroom_wall_panel cleanroom_dado_panel"""),
        ("布墙", "3x2x1", "military_tent_wall desert_tent_wall quarantine_tarp biohazard_banner_tarp"),
    ]),
    ("roofs", "屋顶、梁柱、收口，墙外和楼顶的东西", [
        ("屋顶和棚", "3x1x3", """roof_tile_grey roof_tile_grey_stairs roof_tile_grey_slab*3x1x1 roof_tin_red roof_tin_red_stairs roof_tin_red_slab*3x1x1 town_roof_felt concrete_canopy military_tent_roof
            desert_tent_roof quarantine_tarp_roof camouflage_net desert_camouflage_net"""),
        ("天花板", "4x1x4", "acoustic_ceiling_tile reinforced_architectural_ceiling reinforced_ceiling_beam highway_soffit"),
        ("梁和柱", "", """timber_post steel_post burnt_beam concrete_pilaster parking_bumper_column*1x3x1 reinforced_door_frame*1x3x1 highway_girder*4x1x1 gantry_steel_truss*3x2x1
            steel_scaffolding*2x2x2"""),
        ("收口和栏杆", "", """parapet_cap cornice town_fascia_red*4x1x1 town_fascia_stripes*4x1x1 highway_parapet*4x1x1 balcony_railing balcony_panel mall_glass_railing catwalk_railing"""),
        ("挂在墙外、摆在楼顶", "", """awning_red awning_green awning_blue downpipe wall_vent gas_meter electric_meter window_box_ac caged_ladder ac_outdoor_unit roof_vent tv_antenna satellite_dish
            rooftop_ac_unit rooftop_water_tank"""),
    ]),
    ("doors", "门、窗、帘", [
        ("门", "", """apartment_door shop_door_glass sliding_door_wood hospital_swing_door armory_grate_door ship_door heavy_bunker_door blast_airlock_door vault_steel_door shipping_container_door
            cleanroom_airlock_door hermetic_blast_door heavy_bulkhead_door safehouse_gate"""),
        ("卷帘门", "", "roller_shutter security_shutter security_shutter_top"),
        ("窗和玻璃", "", """window_sliding window_ribbon window_frosted shopfront_glass boarded_window shoji_screen mall_storefront_glass reinforced_security_glass*3x2x1 reinforced_viewport*2x1x1
            porthole rusted_iron_grate sawtooth_skylight"""),
        ("帘", "", "noren ward_curtain quarantine_strip_curtain"),
    ]),
    ("signs", "招牌、路牌、写字的", [
        ("横招牌", "", """shop_sign_cleaning shop_sign_izakaya shop_sign_books shop_sign_pharmacy shop_sign_ramen shop_sign_liquor shop_sign_electric shop_sign_cafe shop_sign_conbini
            shop_sign_gas shop_sign_barber shop_sign_greengrocer shop_sign_ironmonger shop_sign_clothes shop_sign_butcher shop_sign_bath koban_sign name_board substation_plate"""),
        ("竖招牌", "", """blade_sign_snack blade_sign_clinic blade_sign_hotel blade_sign_pachinko blade_sign_cleaning blade_sign_izakaya blade_sign_pharmacy blade_sign_books blade_sign_trade"""),
        ("店门口", "", "nobori standing_board lantern_red barber_pole mall_neon_sign"),
        ("路牌", "", "road_sign bus_stop_sign price_sign checkpoint_sign gantry_sign_green gantry_sign_blue"),
        ("墙面旧广告、楼号、喷漆", "", "wall_advert_soy wall_advert_ramune wall_advert_ironworks wall_number stencil_decal"),
        ("屋里的牌子", "", """exit_sign mall_wayfinding_sign hospital_wayfinding_sign port_wayfinding_sign military_sign briefing_board military_bulletin_board quarantine_notice_board
            caution_a_frame factory_safety_sign"""),
    ]),
    ("street", "街上的东西", [
        ("电线杆、路灯、红绿灯", "", """utility_pole_base utility_pole utility_pole_arms utility_pole_transformer overhead_wires service_drop street_lamp_head village_speaker signal_arm traffic_light"""),
        ("护栏和路障", "", "guardrail guard_pipe traffic_cone traffic_barrier jersey_barrier warning_post wire_mesh_fence wire_mesh_top"),
        ("机器和亭子", "", "drink_machine_red drink_machine_white drink_machine_blue post_box phone_booth fuel_pump guard_booth"),
        ("门口和路边", "", "mailbox_bank trash_bags trash_cage planter street_bench bus_shelter_seat bicycle greenhouse_hoop*1x1x3"),
        ("铁路", "", "rail_track*1x1x4 buffer_stop level_crossing_signal"),
    ]),
    ("snowrail", "雪国铁路", [
        ("老柴油车", "", "railcar_end railcar_door railcar_saloon"),
        ("铁轨、桥、电线杆", "", "rail_track_snow*1x1x4 rail_bridge*1x1x4 telegraph_pole telegraph_pole_arms telegraph_wires"),
        ("无人站", "", "halt_house halt_deck*4x1x2 station_board left_suitcase"),
        ("道口和雪路", "", "level_crossing_signal_snow snow_pole"),
    ]),
    ("tramstop", "末班车的站", [
        ("轨道和站台", "", "rail_track_water*1x1x4 platform_edge*5x1x1"),
        ("候车亭、灯、站名牌", "", "tram_shelter platform_lamp_post platform_lamp tram_stop_board corner_mirror"),
        ("架线", "", "catenary_post catenary_beam*5x1x1 catenary_hanger contact_wire"),
        ("落花", "", "fallen_petals"),
    ]),
    ("spring", "温泉", [
        ("池子", "4x1x4", "spring_stone spring_rock"),
        ("池边放着的", "", "bath_bucket clothes_basket"),
    ]),
    ("inn", "温泉旅馆", [
        ("雪压着的瓦顶", "3x1x3", "roof_snow roof_snow_stairs*3x1x1 roof_snow_slope*3x1x1 icicles*3x1x1"),
        ("墙和石头", "3x3x1", "inn_wall inn_wall_worn valley_stone valley_stone_stairs*3x1x1 valley_stone_slab*3x1x2"),
        ("木作", "", "timber_rail*3x1x1 shoji_door bamboo_fence*3x1x1"),
        ("门口", "", "karahafu_porch inn_sign"),
        ("街上", "", "chain_post gas_lamp gas_lamp_post*1x2x1 ice_fall*4x4x1"),
    ]),
    ("farm", "牧场和雪国公路", [
        ("谷仓和筒仓", "3x3x1", "barn_boards barn_boards_gaps silo_brick"),
        ("大门和塔顶", "", "barn_door silo_dome"),
        ("牛栏里", "", "cattle_stall*2x1x1 cow_name halter milk_can loose_hay*2x1x2"),
        ("院子里", "", "hay_roll pasture_fence*3x1x1 farm_tractor"),
        ("路面", "4x1x4", "snowed_road snowed_road_bare snowed_road_line"),
        ("路上", "", "snowplough snowed_car snow_fence*2x1x1 winter_sign"),
    ]),
    ("vehicles", "车和船", [
        ("小车", "", "kei_car kei_van kei_truck sedan_wreck"),
        ("大车和船", "", "box_truck_wreck ambulance army_truck bus_wreck forklift_wreck fishing_skiff_wreck"),
    ]),
    ("plants", "草木和枯木", [
        ("树", "", "town_trunk town_branch town_leaves town_leaves_pine town_leaves_withered garden_hedge*3x2x1 bare_trunk bare_branch charred_trunk charred_branch birch_trunk birch_branch snowy_leaves"),
        ("墙上的", "", "ivy ivy_hanging"),
        ("地上的", "", "weeds silver_grass shrub moss_carpet_patch*2x1x2 leaf_litter*2x1x2 dry_grass tall_dry_grass dead_reeds dry_bush twigs dwarf_bamboo"),
    ]),
    ("shrine", "神社和山路", [
        ("石头、石垣、参道", "4x3x1", """rough_rock dry_stone_wall dry_stone_wall_slab*4x1x3 dry_stone_wall_stairs shrine_stone shrine_stone_slab*4x1x3 shrine_stone_stairs"""),
        ("地", "4x1x4", "flagstone_path moss_ground slip_earth"),
        ("木作", "", "bark_roof*3x1x3 bark_roof_stairs bark_roof_slab*3x1x1 heavy_timber lattice_panel hokora"),
        ("鸟居、灯笼、石像", "", "torii stone_lantern stone_lantern_fallen jizo choishi offering_box ema_rack"),
        ("小桥", "", "wooden_footbridge"),
        ("墓", "", "gravestone grave_post spider_lily"),
    ]),
    ("wild", "山里：老树、人留下的、铁塔", [
        ("老树", "", "great_trunk great_trunk_top great_roots great_log great_stump tree_root fern"),
        ("石头", "", "boulder stone_rubble"),
        ("人留下的", "", "left_behind offering_set white_strip burnt_drum"),
        ("铁塔", "", "pylon_base pylon_body pylon_head steel_cable pylon_fallen_foot pylon_fallen_head"),
        ("火警瞭望塔", "", "fire_tower_legs fire_tower_top fire_bell"),
    ]),
    ("broken", "碎的、脏的", [
        ("碎石碎料", "", "concrete_rubble broken_slab rebar_burst roof_debris wood_debris broken_glass_debris scattered_papers fallen_door"),
        ("贴在墙上、地上", "", "surface_cracks bullet_holes rust_stain_decal ash_scorch_decal*2x1x2 blood_decal"),
    ]),
    ("home", "家里的家具", [
        ("榻榻米屋", "", "futon low_table floor_cushion tv_old tansu*1x2x1 shoe_rack laundry_rack"),
        ("厨房、浴室", "", "kitchen_counter kitchen_sink kitchen_stove home_fridge washing_machine bathtub_home toilet_home"),
        ("打包的", "", "cardboard_boxes magazine_rack paper_box_stack"),
    ]),
    ("shop", "店里的家具", [
        ("货架和柜台", "", """supermarket_shelf hardware_shelf electronics_shelf display_cooler chest_freezer display_showcase clothing_rack cash_register_counter"""),
        ("吃喝、理发、弹珠店", "", "izakaya_counter bar_stool food_court_table barber_chair pachinko_machine"),
        ("机器和别的", "", "vending_machine atm_kiosk commercial_safe shopping_cart security_eas_gate mall_trash_bin"),
    ]),
    ("office", "办公室和仓库", [
        ("办公室", "", """office_desk swivel_chair cubicle_partition photocopier steel_bookshelf crt_monitor cctv_console folding_chair folding_table waiting_bench server_rack"""),
        ("仓库", "", """pallet_rack cargo_rack industrial_shelf crate_stack*2x2x1 pallet_cargo supply_pallet pallet_jack workbench_vise industrial_toolbox mechanical_parts_crate cable_reel oil_drum
            fuel_jerrycan water_jerrycan rice_sack"""),
    ]),
    ("medical", "医院和实验室", [
        ("病房和诊室", "", """reception_counter hospital_ward_bed_head hospital_ward_bed_foot wheeled_gurney wheelchair scrub_sink xray_lightbox vital_monitor iv_stand crash_cart
            medical_file_cabinet medical_refrigerator pharmacy_glass_cabinet medicine_cabinet morgue_locker body_bag biohazard_bin ct_scanner"""),
        ("实验室", "", "bio_specimen_tank biosafety_cabinet bio_incubator lab_centrifuge lab_microscope_set cryo_dewar"),
        ("战地医院和隔离区", "", """field_operating_table military_hospital_bed_head military_hospital_bed_foot field_stretcher medical_screen autoclave_sterilizer first_aid_kit hazmat_rack
            decon_shower_frame hepa_air_scrubber retractable_belt_post"""),
    ]),
    ("military", "军事、武器、安保", [
        ("工事", "", """sandbag gabion_barrier czech_hedgehog razor_wire ballistic_shield_wall barrier_gate barrier_gate_pole infected_repeller"""),
        ("武器", "", """heavy_machine_gun grenade_launcher recoilless_rifle mortar auto_turret ark_aa_turret ark_aa_turret_underslung ark_aa_turret_part ordnance_rack weapon_rack weapon_case_left
            weapon_case_right ammo_crate ammo_shelf gun_workbench armor_stand_military"""),
        ("营房", "", """bunk_bed_frame steel_footlocker steel_wardrobe tall_locker_bottom tall_locker_top mess_table mess_bench canteen_counter field_stove water_dispenser_military ration_box
            barracks_washbasin barracks_toilet sleeping_bag"""),
        ("指挥和通讯", "", "tactical_map_table radio_station rugged_terminal comms_antenna broadcast_speaker bunker_wall_clock"),
        ("箱子和发电机", "", "equipment_crate transit_case field_generator trailer_generator safehouse_generator"),
        ("门禁、监控、消防", "", "keycard_reader emergency_exit_button security_camera infrared_sensor fire_extinguisher radiation_source toxic_gas_source"),
    ]),
    ("industry", "港口、船、机房", [
        ("集装箱和货", "", """shipping_container_red*3x3x1 shipping_container_blue*3x3x1 shipping_container_green*3x3x1 shipping_container_yellow*3x3x1 shipping_container_roof*3x1x3 reefer_wall*3x3x1
            reefer_unit shipping_crate export_supply_pallet contraband_case customs_file_cabinet cargo_net"""),
        ("码头", "", "mooring_bollard coiled_mooring_rope dock_rubber_fender dock_cargo_winch pier_piling fishing_net_pile fish_drying_rack life_ring_cabinet tetrapod conveyor_belt xray_tunnel"),
        ("船", "", "hull_plating*3x3x1 ship_console helm_wheel engine_control_panel marine_engine marine_junction_cabinet crew_locker crane_seat"),
        ("机房和管道", "", """transformer_unit switchgear_cabinet electric_breaker soviet_gauge_panel sump_pump pipe_large pipe_large_elbow pipe_valve fuel_pipe_manifold tank_shell*3x3x1 vent_duct
            vent_grate reinforced_vent_seal blast_vent_cluster bunker_wall_pipes bunker_cable_tray*1x1x3 magitech_conduit exhaust_fan chain_hoist ceiling_rail rail_motor warning_block*2x2x1"""),
        ("工厂和变电", "", "industrial_lathe stamping_press chemical_reactor insulator_frame transformer_leads cable_trench_grate rail_tank_car"),
    ]),
    ("sea", "海上和冰上", [
        ("浮在水上", "", "nav_buoy lifeboat"),
        ("冰", "4x1x4", "clear_ice thin_ice"),
        ("冰面上", "", "route_flag hand_air_pump float_lantern"),
        ("船上", "", "ship_name ship_name_large radiator watertight_hatch fuel_lattice*2x2x2"),
    ]),
    ("manor", "荒废的洋馆", [
        ("内墙", "", "manor_wallpaper*4x3x1 manor_wallpaper_worn*4x3x1 manor_wainscot*4x1x1 manor_cornice manor_portrait"),
        ("地板和天花板", "", "manor_floor*4x1x4 manor_ceiling*4x1x4 manor_ceiling_broken*4x1x3 manor_scraps manor_puddle*3x1x2"),
        ("门窗和帘子", "", "manor_doorway manor_glass_door manor_window manor_sash manor_shutter manor_curtain manor_curtain_rod"),
        ("楼梯和大厅", "", "manor_stairs manor_banister manor_carpet*4x1x3 manor_fireplace manor_mirror manor_chandelier manor_clock"),
        ("餐厅", "", "manor_dining_table manor_chair manor_sideboard"),
        ("书房和客厅", "", "manor_bookcase manor_desk manor_armchair manor_sofa manor_piano_marks"),
        ("台球室", "", "manor_billiard_table manor_cue_rack"),
        ("和室", "", "manor_fusuma manor_scroll manor_altar"),
        ("外墙和露台", "", """manor_stone*4x3x1 manor_stone_stairs manor_stone_slab*4x1x3 manor_trim*4x2x1 manor_trim_stairs manor_trim_slab*4x1x3
            manor_tile*4x1x4 manor_arch manor_balustrade*4x1x1 manor_rose"""),
        ("屋顶", "", "manor_slate*3x1x3 manor_slate_stairs manor_slate_slab*3x1x1 manor_chimney_pots manor_finial"),
    ]),
    ("lamps", "灯", [
        ("挂在顶上", "", "industrial_lamp high_bay_lamp mall_ceiling_light cleanroom_light_panel surgical_lamp"),
        ("立着的、贴墙的", "", "floodlight searchlight mast_pole mast_head lighthouse_beacon_lamp emergency_beacon port_warning_strobe light_point"),
    ]),
]

# Which looks to draw, where that is not one for each model of its own: by a pattern of ids, the first that fits.
LOOKS = {
    "contact_wire": ["at=0"],
    "stencil_decal": [f"face=wall,kind={n}" for n in range(10)], "wall_number": [f"face=wall,number={n}" for n in range(1, 10)],
    "surface_cracks": ["face=wall"], "bullet_holes": ["face=wall"], "rust_stain_decal": ["face=wall", "face=floor"], "rebar_burst": ["facing=up", "facing=north", "facing=down"],
    "blood_decal": [f"amount={n}" for n in (1, 2, 3)], "*_branch": [""], "ivy": ["south=true"],
    "town_trunk": ["axis=y", "axis=x"], "great_trunk": [f"kind={k}" for k in ("cedar", "roped", "dead", "burnt")], "*_trunk": ["axis=y,top=trunk", "axis=y,top=branch", "axis=y,top=broken", "axis=x,top=broken"],
    **{b: ["axis=y", "axis=x"] for b in ("timber_post", "steel_post", "burnt_beam", "pier_piling", "pipe_large", "heavy_timber")},
    "steel_cable": ["height=0,rise=0", "height=4,rise=0", "height=0,rise=4", "height=0,rise=8", "height=0,rise=9"],
    "ceiling_rail": ["mount=flush", "mount=suspended", "mount=drop", "mount=flush,broken=true"], "rail_motor": ["powered=true,broken=false,wall=false", "broken=true,wall=false", "powered=true,broken=false,wall=true"],
    "safehouse_gate": ["open=false,top=true", "open=true,top=true"], "mast_pole": ["foot=true"], "searchlight": ["state=on", "state=off", "state=broken"], "gas_lamp": ["state=off", "state=on", "state=broken"],
    **{b: ["broken=false", "broken=true"] for b in ("auto_turret", "heavy_machine_gun", "grenade_launcher", "recoilless_rifle", "mortar")},
}
# How they are put down, where that does not follow: "what x y z" a line, a-b from one to the other; $ is the block itself in the look drawn, $[a=b] with that changed.
LAID = {
    "road_line_edge": ["asphalt_road 0-3 0 0-3", "$ 0-3 0 1"], "road_stop_line": ["asphalt_road 0-3 0 0-3", "$ 0-3 0 1"], "road_manhole": ["asphalt_road 0-3 0 0-3", "$ 1 0 1"],
    **{b: ["asphalt_road 0-3 0 0-3", "$ 1 0 0-3"] for b in ("road_line_*", "asphalt_yellow_line")},
    **{f"town_plaster_{c}_worn": [f"town_plaster_{c} 0-3 0-2 0", "$ 1-2 0-1 0", "$ 0 0 0"] for c in ("white", "grey", "ochre")},
    "cleanroom_dado_panel": ["cleanroom_wall_panel 0-3 1-2 0", "$ 0-3 0 0"],
    "ark_aa_turret": ["minecraft:air 0 0 0", "$ 0 1 0"],        # its base fills the block below
    "mast_pole": ["$ 0 0 0", "$[foot=false] 0 1-2 0"], "mast_head": ["mast_pole[foot=true] 0 0 0", "$ 0 1 0"],
    "safehouse_gate": ["weathered_concrete 0 0-2 0", "weathered_concrete 4 0-2 0", "$[top=false] 1-3 0-1 0", "$ 1-3 2 0"],
    **{f"security_shutter[open={o}]": ["$ 0-2 0 0", f"security_shutter_top[open={o}] 0-2 1 0"] for o in ("false", "true")},
    "security_shutter_top[open=false]": ["security_shutter[open=false] 0-2 0 0", "$ 0-2 1 0"], "security_shutter_top": ["security_shutter[open=true] 0-2 0 0", "$ 0-2 1 0"],
    "tall_locker_top": ["tall_locker_bottom 0 0 0", "$ 0 1 0"], "bunk_bed_frame": ["$ 0 0-1 0-1"],
    "weapon_case_*": ["weapon_case_right 0 0 0", "weapon_case_left 1 0 0"],
    "barrier_gate[open=false]": ["$ 0 0 0", "barrier_gate_pole[open=false] 1-3 0 0"], "barrier_gate": ["$ 0 0 0", "barrier_gate_pole[open=true] 1-3 0 0"],
    "barrier_gate_pole[open=false]": ["barrier_gate[open=false] 0 0 0", "$ 1-3 0 0"], "barrier_gate_pole": ["barrier_gate[open=true] 0 0 0", "$ 1-3 0 0"],
    "wire_mesh_top": ["wire_mesh_fence[east=true] 0 0 0", "wire_mesh_fence[east=true,west=true] 1 0 0", "wire_mesh_fence[west=true] 2 0 0", "$ 0-2 1 0"],
    "utility_pole_base": ["$ 0 0 0", "utility_pole 0 1 0"], "utility_pole_arms": ["utility_pole 0 0-1 0", "$ 0 2 0"], "utility_pole_transformer": ["utility_pole 0 0 0", "$ 0 1 0", "utility_pole 0 2 0"],
    "overhead_wires": ["utility_pole 0 0 0", "utility_pole 0 0 4", "utility_pole_arms 0 1 0", "utility_pole_arms 0 1 4", "$ 0 1 1-3"],
    "white_strip": ["town_trunk[axis=y] 0 0-2 1", "$ 0 1 0"],
    "service_drop": ["town_plaster_grey 0-2 0-1 3", "$ 1 1 0-2"], "street_lamp_head": ["utility_pole 0 0-1 0", "$ 0 2 0"], "village_speaker": ["utility_pole 0 0 0", "$ 0 1 0"],
    "signal_arm": ["utility_pole 0 0-2 0", "$ 1-2 2 0", "traffic_light[kind=car] 3 2 0"], "traffic_light[kind=car]": ["utility_pole 0 0-2 0", "signal_arm 1-2 2 0", "$ 3 2 0"],
    "traffic_light": ["utility_pole 1 0-1 0", "$ 0 1 0"],
    "manor_banister[variant=1]": ["$ 0 0 0", "$ 1 1 0", "$ 2 2 0"],
    "platform_lamp_post": ["$ 0 0-2 0"], "platform_lamp": ["platform_lamp_post 0 0-2 0", "$ 0 3 0"], "platform_edge": ["$ 0-5 0 0", "weathered_concrete 0-5 0 1"],
    "catenary_post": ["$ 0 0-2 0"], "catenary_beam": ["catenary_post 0 0-3 0", "catenary_post 7 0-3 0", "$ 1-6 2 0"], "catenary_hanger": ["catenary_beam 0-4 1 0", "$ 2 0 0"],
    "fallen_petals[floats=true]": ["minecraft:water 0-1 0 0-1", "$ 0-1 1 0-1"],
    "contact_wire*": [f"$[at={n}] 0 0 {n}" for n in range(16)] + ["$ 0 0 16"],
    "chain_post[piece=post]": ["$ 0-1 0 0"], "chain_post": ["$ 0-4 0 0", "$[piece=post] 0 0 0", "$[piece=post] 2 0 0", "$[piece=post] 4 0 0"],
    "gas_lamp": ["gas_lamp_post 0 0-1 0", "$ 0 2 0"],
    **{f"shipping_container_{c}": ["$ 0-3 0-1 0-2", "shipping_container_roof 0-3 2 0-2"] for c in ("red", "blue", "green", "yellow")},
    "ivy": ["town_plaster_grey 0-2 0-2 1", "$ 0-2 0-2 0"], "blood_decal": ["$ 0 0 0"], "stencil_decal": ["weathered_concrete 0 0 1", "$ 0 0 0"],
    "wall_advert_soy": ["town_plaster_white 0-3 0-4 1", "$ 0 0 0"], "wall_advert_ramune": ["town_plaster_white 0-4 0-2 1", "$ 0 0 0"], "wall_advert_ironworks": ["town_corrugated_blue 0-8 0-1 1", "$ 0 0 0"], "transformer_leads": [f"transformer_unit[part={n}] {n % 2} {n // 2} 0" for n in range(4)] + ["$ 0 2 0"],
    **{f"{b}_trunk[axis=y,top={t}]": [f"{b}_trunk[axis=y,top=trunk] 0 0-1 0", "$ 0 2 0"] + ([f"{b}_branch[root=none,down=true,up=true] 0 3 0"] if t == "branch" else []) for b in ("bare", "charred") for t in ("trunk", "branch", "broken")},
    **{f"{b}_branch": [f"{b}_trunk[axis=y,top=trunk] 2 0-2 1"] + [f"$[root={r},{','.join(f'{w}=true' for w in ways.split())}] {at}" for r, ways, at in (("west", "west east", "3 1 1"), ("none", "west up east", "4 1 1"),
        ("none", "west", "5 1 1"), ("none", "down up", "4 2 1"), ("none", "down", "4 3 1"), ("east", "east west", "1 2 1"), ("none", "east up", "0 2 1"), ("none", "down", "0 3 1"))] for b in ("town", "bare", "charred")},
}
# What it is put on, where that is not said in the Java or in openings.json, or where a picture is better so ("free": nothing).
STANDS = {
    **{b: "ceiling" for b in ("lantern_red", "ivy_hanging", "industrial_lamp", "high_bay_lamp", "surgical_lamp", "chain_hoist", "bunker_cable_tray", "rail_motor[wall=false]")}, "rail_motor": "wall",
    **{b: "free" for b in ("acoustic_ceiling_tile", "reinforced_architectural_ceiling", "reinforced_ceiling_beam", "highway_soffit", "manor_ceiling*", "ark_aa_turret_underslung", "stencil_decal", "wall_advert_*", "ivy")},
}
# From where: yaw and pitch; else by what it stands on.
VIEW = {"blade_sign_*": (52, 12), "overhead_wires": (62, 22), "service_drop": (55, 22), "ark_aa_turret_underslung": (30, -15), "stencil_decal": (15, 10), "wall_advert_*": (20, 10), "ivy": (30, 15), "white_strip": (8, 12),
        "manor_piano_marks": (15, 60),
        **{b: (30, -35) for b in ("acoustic_ceiling_tile", "reinforced_architectural_ceiling", "reinforced_ceiling_beam", "highway_soffit", "manor_ceiling*")}}
SEEN = {"floor": (30, 25), "wall": (30, 15), "ceiling": (30, -22), "ground": (30, 40), "decal": (15, 50)}
# Drawn by a renderer of their own in the game: the models that takes, at rest.
DRAWN = {**{b: [f"{b}_gun"] for b in ("heavy_machine_gun", "grenade_launcher", "recoilless_rifle")}, "mortar": ["mortar_tube"],
         **{f"ark_aa_turret{u}": [f"ark_aa_turret{u}_base", f"ark_aa_turret{u}_ball", "ark_aa_turret_seat", "ark_aa_turret_trunnion", "ark_aa_turret_barrel_l", "ark_aa_turret_barrel_r", f"ark_aa_turret{u}_glass"] for u in ("", "_underslung")}}
UNSEEN = {"ark_aa_turret_part": "炮台占的其余各格，看不见", "light_point": "只有光，看不见", "radiation_source": "看不见；创造模式拿着它才有黄框", "toxic_gas_source": "看不见；创造模式拿着它才有灰绿框；发低矮毒雾"}
# What is written on them.
SAYS = {
    "shop_sign_cleaning": "クリーニング", "shop_sign_izakaya": "居酒屋　炭火　焼鳥", "shop_sign_books": "本屋　新刊・文庫・雑誌", "shop_sign_pharmacy": "くすり", "shop_sign_ramen": "ラーメン",
    "shop_sign_liquor": "酒　地酒・ビール", "shop_sign_electric": "ヒカリ電器", "shop_sign_cafe": "喫茶　軽食", "shop_sign_conbini": "ミドリマート", "shop_sign_gas": "日ノ出石油", "shop_sign_barber": "理容",
    "shop_sign_greengrocer": "青果　やさい", "shop_sign_ironmonger": "金物　合鍵　刃物", "shop_sign_clothes": "洋品　婦人服　紳士服", "shop_sign_butcher": "精肉　牛　豚", "shop_sign_bath": "ゆ　松の湯", "koban_sign": "交番",
    "tram_stop_board": "みかがみ（水鏡）／いさりび（漁火）／うらまち（裏町）／きさらぎ（如月）／やみ（闇）／かたす（片す）／看不清的", "tram_shelter": "時刻表：只剩 0:00 終 一行；電車路線図；尋ね人",
    "blade_sign_snack": "スナック蘭", "blade_sign_clinic": "歯科　予約制", "blade_sign_hotel": "旅館みなと", "blade_sign_pachinko": "パチンコ", "blade_sign_cleaning": "クリーニング", "blade_sign_izakaya": "居酒屋よし乃",
    "blade_sign_pharmacy": "くすり　処方箋", "blade_sign_books": "本・文具　汐見堂", "nobori": "営業中／大売出し／ラーメン", "standing_board": "0 本日の定食（菜单）；1 没有字；2 本日休業", "lantern_red": "0 酒；1 没有字；2 ラーメン", "noren": "0 めし　そば；1 没有字；2 ゆ　男；3 ゆ　女",
    "blade_sign_trade": "中華そば／珈琲／地酒／電器／理容／青果／金物／洋品／精肉／たばこ／駄菓子／学習塾／会計事務所／貸室／バー／ホテル／駐車場／（医生的没有字）／中央商店会",
    "name_board": "郵便局／役場／第二中学校／汐見信用金庫／まるしお／たばこ／駄菓子／自動車整備／山川木材／汐見バス／ミナト運輸／槌音鉄工所／汐見精機／白波化学工業",
    "bus_stop_sign": "日ノ出町", "price_sign": "日ノ出石油", "checkpoint_sign": "検問所　立入禁止", "wall_advert_soy": "汐見醤油", "wall_advert_ramune": "ラムネ　冷えてます", "wall_advert_ironworks": "槌音鉄工所", "substation_plate": "汐見変電所",
    "utility_pole": "質店／内科／学習塾／歯科／日ノ出町", "mall_neon_sign": "カフェ",
    "ship_name": "夕凪／ゆきしろ／汐見", "ship_name_large": "ゆきしろ", "rice_sack": "米　30kg", "float_lantern": "はる／正一／ミツ／けんじ", "station_board": "おとなし／きつねざわ／ゆきむかえ／しおみ",
    "choishi": "三丁／二丁／一丁", "offering_box": "奉納", "gravestone": "先祖代々，只有洗过的那块看得清", "ema_rack": "字淋没了，只剩朝上的箭头",
}

# ------------------------------------------------------------------------------------------------------------------------------------------ what there is


def read(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def there():
    return sorted(p.stem for p in (ASSETS / "blockstates").glob("*.json"))


def first(table, id, state=""):
    """What a table says of a block, by its first key that fits: an id with *, or one with some of its state too."""
    props = split(state)
    for key, value in table.items():
        name, _, some = key.partition("[")
        if fnmatch.fnmatchcase(id, name.split(":")[-1]) and split(some.rstrip("]")).items() <= props.items():
            return value
    return None


def split(state):
    return dict(kv.split("=") for kv in state.split(",") if kv)


def join(id, props):
    return F + id + ("[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]" if props else "")


def pages():
    """[(file, title, [(heading, [(id, how many)])])]; stops if a block has no page, or two, or is not there."""
    out, had, ids = [], [], there()
    for name, title, groups in PAGES:
        got = []
        for heading, many, blocks in groups:
            got.append((heading, [(b.split("*")[0], b.partition("*")[2] or many) for b in blocks.split()]))
            had += [b for b, _ in got[-1][1]]
        out.append((name, title, got))
    wrong = [f"{b}: on no page. Put it into PAGES of tools/preview/catalogue.py" for b in ids if b not in had] + [f"{b}: there is no such block" for b in had if b not in ids]
    wrong += [f"{b}: on two pages" for b in sorted({b for b in had if had.count(b) > 1})]
    if wrong:
        sys.exit("\n".join(wrong))
    return out


def made():
    """How big the big ones are, what each is put on and what goes with it, as Openings.java reads them."""
    said = read(ROOT / "tools/preview/openings.json")
    size, stands = {}, {}
    wall = re.compile(r'\b(?:panel|wallLamp)\("([a-z0-9_]+)"|\b(?:loose|container)\("([a-z0-9_]+)", true|"([a-z0-9_]+)",\s*\(\) -> new (?:HorizontalPropBlock|PowerStateBlock)\([\w.]+, true')
    for p in sorted(JAVA.rglob("*.java")):
        java = p.read_text(encoding="utf-8")
        for m in wall.finditer(java): stands[m[1] or m[2] or m[3]] = "wall"
        for m in re.finditer(r'"([a-z0-9_]+)",\s*\(\) -> new \w+\([\w.]*CEILING_PANEL', java): stands[m[1]] = "ceiling"
        for m in re.finditer(r'\b(?:big|bigContainer)\("([a-z0-9_]+)", *(\d+), *(\d+), *(\d+)', java): size[m[1]] = tuple(map(int, m.groups()[1:]))
    on = {k: "floor" if how == "free" else how for k, how in said["stands"].items()}      # what is only looked at from below as well stands on the ground here
    return {**size, **{k: tuple(v) for k, v in said["size"].items()}}, {**STANDS, **on, **stands}, said["with"]


def numbered(to):
    """Block states in which each of the looks the game picks by the place has a number of its own, `look`; for a job's "roots", before the repository."""
    to = Path(to) / "assets/apoc_facility/blockstates"
    to.mkdir(parents=True, exist_ok=True)
    for id in there():
        data = read(ASSETS / f"blockstates/{id}.json")
        if any(isinstance(m, list) for m in data.get("variants", {}).values()):
            data = {"variants": {f"{k},look={n}".strip(","): one for k, m in data["variants"].items() for n, one in enumerate(m if isinstance(m, list) else [m])}}
        elif most := max((len(p["apply"]) for p in data.get("multipart", []) if isinstance(p["apply"], list)), default=0):
            also = lambda when, n: {"AND": [when, {"look": str(n)}]} if {"OR", "AND"} & set(when) else {**when, "look": str(n)}
            data = {"multipart": [q for p in data["multipart"] for q in ([{"when": also(p.get("when", {}), n), "apply": p["apply"][n % len(p["apply"])]} for n in range(most)] if isinstance(p["apply"], list) else [p])]}
        else: continue
        (to / f"{id}.json").write_text(json.dumps(data), encoding="utf-8")


def model(name):
    """A model with what it takes from its parents."""
    out = {}
    while name and name.startswith(F):
        m = read(ASSETS / f"models/{name[len(F):]}.json")
        out = {**m, **out}
        name = m.get("parent")
    return out


def cells(id, w, h, d):
    """The parts a big one has: all of its box, or of a hollow one (a gate) those its shape file names."""
    path = ASSETS / f"shapes/{id}.json"
    return (read(path) if path.exists() else {}).get("cells") or range(w * h * d)


REST = {"facing": "north", "part": "0", "hinge": "left", "shape": "straight", "type": "bottom", "row": "bottom", "col": "left"}     # one of a kind is enough


def looks(id):
    """[(state as in the block state file, the values it has alone, how many looks the place picks from)] of a block, one for each model."""
    data = read(ASSETS / f"blockstates/{id}.json")
    want, out = first(LOOKS, id), {}
    parts = [int(n) for key in data.get("variants", {}) if (n := split(key).get("part"))]
    rest = {**REST, "part": str(min(parts, default=0))}
    if "multipart" in data:
        return [(s, s, len(picks(join(id, split(s))))) for s in want or [""]]
    for key, v in data["variants"].items():
        p, all_ = split(key), v if isinstance(v, list) else [v]
        fit = next((w for w in want or () if split(w).items() <= p.items()), None)
        if p.get("half") in ("upper", "top") or any(p.get(k, r) not in (r, split(fit or "").get(k)) for k, r in rest.items()): continue
        if want is not None:
            if fit and fit not in out: out[fit] = [p, p, all_]
        else:
            m = json.dumps(all_)
            if m in out: out[m][1] = {k: v for k, v in out[m][1].items() if p[k] == v}
            else: out[m] = [p, p, all_]
    many = {k: {o[0].get(k) for o in out.values()} for k in next(iter(out.values()))[0]}
    order = (lambda i: want.index(i[0])) if want is not None else lambda i: 0
    return [(",".join(f"{k}={v}" for k, v in p.items()), ",".join(f"{k}={v}" for k, v in own.items() if len(many[k]) > 1), len({m["model"] for m in all_}))
            for _, (p, own, all_) in sorted(out.items(), key=order)]


# ------------------------------------------------------------------------------------------------------------------------------------------ how it stands


def joins(id, state):
    """Along which ways parts of its model show or not with its like beside it."""
    v = read(ASSETS / f"blockstates/{id}.json").get("variants", {}).get(state)
    ways = set()
    for part in model((v[0] if isinstance(v, list) else v)["model"]).get("parts", []) if v else []:
        ways |= {"y" if s in ("up", "down") else "z" if s in ("north", "south") else "x" for s in part.get("when", {})} | set(part.get("every", "")[:1])
    return ways


def whole(id, state, size, along):
    """The block with all that belongs to it: the parts of a big one, the other half of a door, what openings.json puts with it."""
    p = split(state)
    if "part" in p:
        if id not in size: sys.exit(f'how big is {id}? Say it in "size" of tools/preview/openings.json')
        w, h, d = size[id]
        out = [(join(id, {**p, "part": n}), n % w, n // w % h, n // w // h) for n in cells(id, w, h, d)]
    elif p.get("half") == "lower":
        out = [(join(id, {**p, "half": h}), 0, y, 0) for y, h in enumerate(("lower", "upper"))]
    elif "row" in p:
        side = "col" if "col" in p else "hinge"
        out = [(join(id, {**p, "row": r, side: s}), x, y, 0) for x, s in enumerate(("left", "center", "right") if side == "col" else ("left", "right")) for y, r in enumerate(("bottom", "middle", "top"))]
    else:
        out = [(join(id, p), 0, 0, 0)]
    return out + [(s, *at) for s, *at in first(along, id, state) or []]


def laid(id, state, many, size, along):
    """[(state, x, y, z)]: the block as it is put down, alone or beside its like."""
    if lines := first(LAID, id, state):
        out = {}
        for line in lines:
            what, *at = line.split()
            one = whole(id, ",".join(f"{k}={v}" for k, v in {**split(state), **split(what[2:-1])}.items()), size, {}) if what[0] == "$" else [(what if ":" in what else F + what, 0, 0, 0)]
            for at in itertools.product(*(range(int(a.split("-")[0]), int(a.split("-")[-1]) + 1) for a in at)): out.update({(at[0] + x, at[1] + y, at[2] + z): s for s, x, y, z in one})
        return [(s, *at) for at, s in out.items()]
    data = read(ASSETS / f"blockstates/{id}.json")
    if "multipart" in data and re.search(r'"(east|west)": "(true|low)', text := json.dumps(data)):     # a fence: a row that says where it goes on
        yes, no = ("low", "none") if '"low"' in text else ("true", "false")
        return [(join(id, {**split(state), "north": no, "south": no, "west": yes if x else no, "east": yes if x < 2 else no, **({"up": str(x != 1).lower()} if yes == "low" else {})}), x, 0, 0) for x in range(3)]
    one = whole(id, state, size, along)
    span = [1 + max(b[i] for b in one) for i in (1, 2, 3)]
    if many:
        n = tuple(map(int, many.split("x")))
    else:
        ways = joins(id, state) if len(one) == 1 else set()
        if ways and "axis" in split(state): ways = {split(state)["axis"]}
        n = (3 if "x" in ways else 1, 1 if "y" not in ways else 2 if "x" in ways else 3, 3 if "z" in ways and "x" not in ways and "y" not in ways else 1)
    if id.endswith("_stairs"):                                      # a flight of them, rising away from the one who looks
        return [(join(id, {**split(state), "facing": "south"}), x, y, y) for x in range(3) for y in range(3)]
    return [(s, x + i * span[0], y + j * span[1], z + k * span[2]) for i in range(n[0]) for j in range(n[1]) for k in range(n[2]) for s, x, y, z in one]


def picks(state):
    """Its random looks that differ: {number: how much of all it is}."""
    def share(all_):
        n = {m["model"]: n for n, m in reversed(list(enumerate(all_)))}
        return {n[k]: sum(m.get("weight", 1) for m in all_ if m["model"] == k) / sum(m.get("weight", 1) for m in all_) for k in sorted(n, key=n.get)}
    if not state.startswith(F): return {0: 1}
    id, _, props = state[len(F):].rstrip("]").partition("[")
    data = read(ASSETS / f"blockstates/{id}.json")
    if "multipart" in data:
        return share(max((p["apply"] for p in data["multipart"] if isinstance(p["apply"], list)), key=len, default=[{"model": ""}]))
    for key, v in data["variants"].items():
        if split(key).items() <= split(props).items():
            return share(v if isinstance(v, list) else [v])
    return {0: 1}


def varied(blocks, n=0):
    """The same with the random looks mixed as they are in the world, `n` for the first. In a field of them one that comes less than once in eight is there once."""
    many, had = Counter(s for s, *_ in blocks), Counter()
    def look(s, at):
        of = picks(s)
        if len(of) == 1: return s
        rare = [i for i in of if of[i] < 1 / 8 and many[s] > 7]
        usual, had[s] = [i for i in of if i not in rare], had[s] + 1
        i = {many[s] * (k + 1) // (len(rare) + 1): i for k, i in enumerate(rare)}.get(had[s], usual[(n + at) % len(usual)])
        return f"{s.rstrip(']')}{',' if '[' in s else '['}look={i}]"
    return [(look(s, 7 * x + 3 * y + 5 * z), x, y, z) for s, x, y, z in blocks]


# --------------------------------------------------------------------------------------------------------------------------------------------- pictures
APART, WIDE, GAP = 48, 1600, 12                                     # blocks between two things in the scene; pixels
STEPS = (150, 110, 92, 76, 64, 56, 48, 42, 36, 32, 28)              # pixels a block
PAGE, TILE, INK, SAID, NAME = "#f3f3ef", "#c4c7c1", "#1d211f", "#2c5268", "#6b706c"
FONT = "C:/Windows/Fonts/NotoSansSC-VF.ttf"


def aim(yaw, pitch):
    y, p = math.radians(yaw), math.radians(pitch)
    d = (-math.sin(y) * math.cos(p), -math.sin(p), math.cos(y) * math.cos(p))
    n = math.hypot(d[0], d[2])
    right = (-d[2] / n, 0, d[0] / n)
    return right, (right[1] * d[2] - right[2] * d[1], right[2] * d[0] - right[0] * d[2], right[0] * d[1] - right[1] * d[0])


def preview(job, to):
    path = Path(to) / "job.json"
    path.write_text(json.dumps(job), encoding="utf-8")
    bash = "C:/Program Files/Git/bin/bash.exe"
    p = subprocess.run([bash if os.path.exists(bash) else "bash", (ROOT / "tools/preview/preview.sh").as_posix(), path.as_posix()], capture_output=True, text=True, encoding="utf-8", errors="replace")
    if p.returncode or "missing:" in p.stdout: sys.exit(p.stdout[-2000:] + p.stderr[-2000:])


def backdrop(how, blocks, x0):
    """What it stands on, hangs on, hangs from: plain, with a line round every block."""
    at = [[b[i] for b in blocks] for i in (1, 2, 3)]
    (ax, bx), (ay, by), (az, bz) = ((min(a), max(a)) for a in at)
    ax, bx, plain, out = ax + x0, bx + x0, "catalogue:plain", []
    if "floor" in how: out.append({"fill": plain, "from": [ax - 12, ay - 1, az - 12], "to": [bx + 12, ay - 1, bz + 16]})
    if "wall" in how: out.append({"fill": plain, "from": [ax - 8, ay - (0 if "floor" in how else 7), bz + 1], "to": [bx + 8, by + 8, bz + 1]})
    if "ceiling" in how: out.append({"fill": plain, "from": [ax - 5, by + 1, az - 8], "to": [bx + 5, by + 1, bz + 8]})
    return out


def cards(page, known):
    """[(heading, [(id, [words under it], [look])])]; a look is what `draw` needs for one picture."""
    size, stands, along = known
    out = []
    for heading, blocks in page:
        out.append((heading, []))
        for id, many in blocks:
            if id in UNSEEN:
                out[-1][1].append((id, [UNSEEN[id]], []))
                continue
            got, seen = looks(id), []
            for state, own, n in got:
                put = laid(id, state, many, size, along)
                solo = len(got) == 1 and len(put) in (1, math.prod(size.get(id, (1,)))) and n > 1
                for k in range(min(n, 4) if solo else 1):
                    how = (first(stands, id, state) or split(state).get("face") or "floor").split()
                    seen_as = "decal" if "face=floor" in state else "ground" if re.fullmatch("[2-9]x1x[2-9]", many) else next((h for h in how if h in SEEN and h != "floor"), "floor")
                    seen.append({"blocks": varied(put, k), "how": how, "view": first(VIEW, id, state) or SEEN[seen_as], "says": own.split(",") if own else [], "room": 330 if len(put) > 30 and id in size else 209 if many else 246})
            words = ["×".join(map(str, size[id]))] if id in size else []
            if id in SAYS: words.append(f"写着：{SAYS[id]}")
            if (n := max(n for *_, n in got)) > 1: words.append(f"随机 {n} 种")
            row = 8 if len(seen) > 12 else len(seen)                # one of very many looks goes over several lines
            out[-1][1].extend((id, words, seen[i:i + row]) for i in range(0, len(seen), row))
    return out


def draw(name, page, known, names, tmp):
    from PIL import Image, ImageDraw, ImageFont
    groups = cards(page, known)
    all_ = [k for _, g in groups for *_, seen in g for k in seen]
    roots, scene, shots = [tmp.as_posix(), ROOT.as_posix()], [], []
    for i, k in enumerate(all_):
        k["x"], k["y"] = i * APART, 0 if "floor" in k["how"] else 8
        k["blocks"] = [(s, x, y + k["y"], z) for s, x, y, z in k["blocks"]]
        scene.append({"blocks": [list(b) for b in k["blocks"]], "at": [k["x"], 0, 0]})
        lo, hi = ([f(b[j] for b in k["blocks"]) for j in (1, 2, 3)] for f in (min, max))
        k["mid"] = [k["x"] + (lo[0] + hi[0] + 1) / 2, (lo[1] + hi[1] + 1) / 2, (lo[2] + hi[2] + 1) / 2]
        k["wide"] = int((math.dist(lo, [h + 1 for h in hi]) + 3) * 16)
        shots.append({"out": (tmp / f"{i}.png").as_posix(), "yaw": k["view"][0], "pitch": k["view"][1], "width": k["wide"], "height": k["wide"], "scale": 16, "centre": k["mid"], "clear": True, "light": False, "ss": 1})
    # Once without what it stands on, small, to see how much room it takes; and once as it is to be.
    preview({"roots": roots, "scene": scene, "shots": shots}, tmp)
    for i, k in enumerate(all_):
        box = Image.open(tmp / f"{i}.png").getchannel("A").point(lambda a: 255 if a > 20 else 0).getbbox()
        if box is None: sys.exit(f"{k['blocks'][0][0]}: there is nothing to see of it")
        k["box"] = [(box[0] - k["wide"] / 2) / 16 - .16, (k["wide"] / 2 - box[3]) / 16 - .12, (box[2] - k["wide"] / 2) / 16 + .16, (k["wide"] / 2 - box[1]) / 16 + .12]
    shots, n = [], 0
    for _, g in groups:
        for *_, seen in g:
            if not seen: continue
            w, h = max(k["box"][2] - k["box"][0] for k in seen), max(k["box"][3] - k["box"][1] for k in seen)
            room = max(150, min(seen[0]["room"], (WIDE - 2 * GAP) / len(seen) - GAP))
            scale = next((s for s in STEPS if w * s <= room and h * s <= 250 and (s < 150 or max(w, h) < 1.3)), STEPS[-1])
            for k in seen:
                u0, w0, u1, w1 = k["box"]
                right, up = aim(*k["view"])
                k["size"] = round((u1 - u0) * scale), round((w1 - w0) * scale)
                shots.append({"out": (tmp / f"{n}.png").as_posix(), "yaw": k["view"][0], "pitch": k["view"][1], "width": k["size"][0], "height": k["size"][1], "scale": scale, "clear": True, "ss": 3,
                              "centre": [m + right[j] * (u0 + u1) / 2 + up[j] * (w0 + w1) / 2 for j, m in enumerate(k["mid"])], "sun": [.35, .8, -.5] if k["view"][1] > 0 else [.3, -.6, -.7], "ambient": .62 if "ceiling" not in k["how"] else .85})
                scene += backdrop(k["how"], k["blocks"], k["x"])
                k["file"], n = tmp / f"{n}.png", n + 1
    preview({"roots": roots, "scene": scene, "shots": shots}, tmp)

    def font(n, weight):
        f = ImageFont.truetype(FONT, n)
        f.set_variation_by_axes([weight])
        return f
    big, small, name_, head = font(22, 700), font(19, 500), font(19, 400), font(30, 700)
    im = Image.new("RGB", (WIDE, 20000), PAGE)
    d = ImageDraw.Draw(im)

    def broken(words, room):
        """An id in lines no wider than that, broken after an underscore."""
        lines = [""]
        for part in re.findall(r"[^_]+_?", words):
            if lines[-1] and d.textlength(lines[-1] + part, font=big) > room: lines.append("")
            lines[-1] += part
        return lines
    y = GAP
    for heading, g in groups:
        d.text((GAP, y - 4), heading, font=head, fill=INK)
        d.line((GAP * 2 + d.textlength(heading, font=head), y + 20, WIDE - GAP, y + 20), fill="#c9cac4", width=2)
        y += 46
        rest = []
        for id, words, seen in g:
            for k in seen: k["cell"] = max(k["size"][0], *(round(d.textlength(s, font=small)) + 6 for s in k["says"] or [""]))
            while sum(k["cell"] + 6 for k in seen) - 6 > WIDE - 2 * GAP:         # too many for one row: some above, the rest with the name
                n = next(n for n in range(len(seen), 0, -1) if sum(k["cell"] + 6 for k in seen[:n]) - 6 <= WIDE - 2 * GAP)
                rest.append((WIDE - 2 * GAP, [], [], seen[:n]))
                seen = seen[n:]
            wide = sum(k["cell"] + 6 for k in seen) - 6
            room = max(wide, 176)
            lines, under = broken(id, room), [names.get(id, '')]
            for w in words:
                if d.textlength(f"{under[-1]}  {w}", font=name_) > room: under.append(w)
                else: under[-1] += "  " + w
            rest.append((round(max(wide, *(d.textlength(s, font=big) for s in lines), *(d.textlength(s, font=name_) for s in under))), lines, under, seen))
        while rest:                                                 # row by row, each filled with the next that still go in
            row, x = [], GAP
            for card in list(rest):
                if x + card[0] <= WIDE - GAP or not row:
                    row.append((x, card))
                    rest.remove(card)
                    x += card[0] + 18
            tall, foot = max((k["size"][1] for _, c in row for k in c[3]), default=40), 0
            for left, (_, lines, words, seen) in row:
                at = left
                for k in seen:
                    w, h = k["size"]
                    tile = Image.new("RGBA", (w, h), TILE)
                    tile.alpha_composite(Image.open(k["file"]).convert("RGBA"))
                    im.paste(tile.convert("RGB"), (at + (k["cell"] - w) // 2, y + tall - h))
                    for i, s in enumerate(k["says"]): d.text((at + k["cell"] / 2, y + tall + 2 + 22 * i), s, font=small, fill=SAID, anchor="ma")
                    at += k["cell"] + 6
                under = tall + 6 + 22 * max((len(k["says"]) for k in seen), default=0)
                for i, s in enumerate(lines): d.text((left, y + under + 25 * i), s, font=big, fill=INK)
                for i, s in enumerate(words): d.text((left, y + under + 25 * len(lines) + 4 + 23 * i), s, font=name_, fill=NAME)
                foot = max(foot, under + 25 * len(lines) + 4 + 23 * len(words) if lines else under - 12)
            y += foot + 22
    OUT.mkdir(parents=True, exist_ok=True)
    im.crop((0, 0, WIDE, y)).save(OUT / f"{name}.jpg", quality=72, optimize=True)
    print(f"{name}.jpg: {sum(len(g) for _, g in groups)} blocks, {len(all_)} pictures, {WIDE}x{y}, {(OUT / f'{name}.jpg').stat().st_size // 1024} KB")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("pages", nargs="*", help=" ".join(n for n, *_ in PAGES))
    p.add_argument("--check", action="store_true", help="only ask whether every block has its page")
    p.add_argument("--looks", metavar="DIR", help="write block states in which every random look has a number")
    a = p.parse_args()
    if a.looks:
        numbered(a.looks)
        return print(f'In a job: "roots": ["{Path(a.looks).resolve().as_posix()}", "{ROOT.as_posix()}"], and a state is then x[facing=north,look=1].')
    all_ = pages()
    if a.check: return print(f"{sum(len(b) for *_, g in all_ for _, b in g)} blocks, each on a page")
    if wrong := set(a.pages) - {n for n, *_ in all_}: sys.exit(f"no such page: {' '.join(sorted(wrong))}")
    from PIL import Image
    known, names = made(), {k.split(".")[-1]: v for k, v in read(ASSETS / "lang/zh_cn.json").items() if k.startswith("block.apoc_facility.")}
    with tempfile.TemporaryDirectory(prefix="apoc-catalogue-") as t:
        tmp = Path(t)
        numbered(tmp)
        for id, models in DRAWN.items():
            data = read(ASSETS / f"blockstates/{id}.json")
            data = {"multipart": data.get("multipart", []) + [{**({"when": {"facing": "north", "broken": "false"}} if "multipart" in data else {}), "apply": {"model": f"{F}block/{m}"}} for m in models]}
            (tmp / f"assets/apoc_facility/blockstates/{id}.json").write_text(json.dumps(data), encoding="utf-8")
        for kind in ("blockstates", "models", "textures"): (tmp / "assets/catalogue" / kind).mkdir(parents=True)
        (tmp / "assets/catalogue/blockstates/plain.json").write_text('{"variants": {"": {"model": "catalogue:plain"}}}')
        (tmp / "assets/catalogue/models/plain.json").write_text(json.dumps({"textures": {"all": "catalogue:plain"}, "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "shade": False,
            "faces": {f: {"texture": "#all", "cullface": f} for f in ("down", "up", "north", "south", "west", "east")}}]}))
        im = Image.new("RGB", (32, 32), "#c9ccc6")
        im.paste("#b4b8b1", (0, 0, 32, 1)); im.paste("#b4b8b1", (0, 0, 1, 32))
        im.save(tmp / "assets/catalogue/textures/plain.png")
        for name, _, page in all_:
            if not a.pages or name in a.pages: draw(name, page, known, names, tmp)


if __name__ == "__main__":
    main()
