"""The highest things in a town: a tower that was going up when it ended, its scaffold still before it and the crane on top, and one that was
finished once and has lost its upper corner.

Below they are houses like others, with rooms to search. The bare floors above are seen through from one side to the other: nothing there but
what the builders left, and the view, for whoever wants to shoot from it or be shot at."""
from kits import offices as O
from lib import blocks as B, signs
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 2.5, "shops": .3}
RAW = "weathered_concrete"

LOOKS = [
    dict(kind="site", n=8, clad=3, wall="town_tile_white", crane=True, floors=("showroom", "islands")),
    dict(kind="broken", n=9, clad=9, wall="quay_concrete", floors=("islands", "booths", "seminar", "archive", "stripped", "squat", "stripped", "stripped")),
    dict(kind="site", n=6, clad=2, wall="town_tile_brown", crane=False, floors=("showroom",)),
]


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_tower_{i + 1}", seed=i, about="a tower, never finished or broken off", fronts=False)
        r, n, clad, wall = p.rng, look["n"], look["clad"], look["wall"]
        site = look["kind"] == "site"
        O.shell(p, 1, 1, 14, 12, n, wall, ground="mall_terrazzo_tile" if not site else RAW)
        p.fill(0, 0, 0, 15, 0, 0, "road_gravel_shoulder"); p.fill(0, 0, 0, 0, 0, 14, "road_gravel_shoulder"); p.fill(15, 0, 0, 15, 0, 14, "road_gravel_shoulder"); p.fill(1, 0, 13, 14, 0, 14, "road_gravel_shoulder" if site else "sidewalk_paver")
        for k in range(1, n): walls(p, look, k) if k < clad else frame(p, k, n)
        if site: p.fill(1, 6 * n, 1, 14, 6 * n, 12, RAW)
        # the core at the back: stairs, the shaft, a room for the pipes
        O.stairwell(p, 2, 5, 0, n, N, E)
        for k in range(n):
            y = 6 * k + 1
            w = RAW if site else "town_plaster_white"
            p.fill(4, y, 2, 4, y + 4 - (k >= clad), 5, RAW)
            if k < clad:
                O.inner(p, 4, 6, 13, 6, y, w, gaps=((11, "open"),) if k else ((9, "open"),), dado="bunker_dado_concrete" if k % 2 and not site else None)
        O.lift(p, 6, 3, 7, 4, n, wall=RAW, side=S, shut=())
        for k in range(n): p.clear(6, 6 * k + 1, 6, 6, 6 * k + 2, 6)
        for k in range(1, n):
            y = 6 * k + 1
            if k >= clad: bare(p, y, k, n); continue
            what = look["floors"][k - 1]
            if what == "showroom": showroom(p, y)
            else: O.lay(p, getattr(O, what), 2, 7, 13, 11, y, N, on=1 if k == 1 else 0)
            O.lay(p, (O.toilets, O.pantry, O.toilets, O.store)[k % 4], 9, 2, 13, 5, y, S, **({"find": 1} if k % 2 else {}))
            p.fill(8, y, 2, 8, y + 3, 5, RAW)
        O.mend(p)
        (site_ground if site else lobby)(p, look, i)
        p.trades = [] if site else signs.upstairs(look["floors"], 1, 14)
        O.unblock(p)
        top(p, look)
        O.flanks(p, 1, 1, 14, 12, clad, wall, (W, E, N) if site else (W, N), band=RAW if site else None)
        if site: scaffold(p, n if i else 7, i)
        else:
            y = 6 * n
            O.ruin(p, 15, y, 13, 11.5, rag=.45, bars=.5); O.ruin(p, 9, y + 2, 14, 8, rag=.5, bars=.5)
            p.rubble(6, 9, 12, 11, y=y - 17, much=.5, big=.2); p.rubble(5, 13, 15, 15, much=.8, big=.6); p.rubble(15, 6, 15, 12, much=.8, big=.6)
        p.marker(5, 13, 9, chance=.25)
        O.trim(p, 8)
        yield p


def walls(p, look, k):
    """The storeys that got their skin: a band of windows to the street, smaller ones behind."""
    r, y = p.rng, 6 * k + 1
    kind = O.GOOD if k < 6 else O.BAD
    O.panes(p, 2, y + 1, 12, S, 12, 3, O.fates(r, 12, kind, 3), "window_ribbon")
    if look["kind"] == "broken":
        for x in (5, 10): p.fill(x, y + 1, 12, x, y + 3, 12, look["wall"])
        O.panes(p, 14, y + 1, 7, E, 5, 3, O.fates(r, 5, kind, 3), "window_ribbon"); O.panes(p, 1, y + 1, 7, W, 5, 3, O.fates(r, 5, kind, 3), "window_ribbon")
    else: O.panes(p, 14, y + 1, 8, E, 3, 2, O.fates(r, 3, kind, 2), "window_sliding"); O.panes(p, 1, y + 1, 8, W, 3, 2, O.fates(r, 3, kind, 2), "window_sliding")
    O.panes(p, 10, y + 1, 1, N, 2, 2, O.fates(r, 2, kind), "window_sliding"); p.window(2, y + 2, 1, N, 1, 1, "window_frosted", "broken")


def frame(p, k, n):
    """Columns and slabs, begun walls of block here and there, a rail along some of the edges."""
    r, y = p.rng, 6 * k + 1
    p.clear(1, y, 1, 14, y + 5, 12); p.fill(1, y - 1, 1, 14, y - 1, 12, RAW)
    p.ring(1, 1, 14, 12, y + 4, y + 4, RAW)
    for x in (1, 5, 10, 14):
        for z in (1, 12): p.fill(x, y, z, x, y + 4, z, RAW)
    for x in (1, 14): p.fill(x, y, 6, x, y + 4, 6, RAW)
    p.fill(2, y, 1, 4, y + 4 - (k == n - 1), 1, "town_block_wall")
    for x in range(6, 10): p.fill(x, y, 1, x, y + r.randint(0, 3), 1, "town_block_wall")
    for a, b in ((2, 4), (6, 9), (11, 13)):
        roll = r.random()
        for x in range(a, b + 1):
            if roll < .3: p.fill(x, y, 12, x, y + r.randint(0, 1), 12, "town_block_wall")
            elif roll < .8: p.back(x, y, 12, S, "catwalk_railing")
    for z in list(range(2, 6)) + list(range(7, 12)):
        if z < 6: p.fill(1, y, z, 1, y + 2, z, "town_block_wall")
        if (z + k) % 5: p.back(14, y, z, E, "catwalk_railing"); p.back(1, y, z, W, "catwalk_railing") if z > 6 else None
    for x in range(11, 14): p.back(x, y, 1, N, "catwalk_railing")


def bare(p, y, k, n):
    r = p.rng
    things = [("sandbag[facing=south,layers=3]", "sandbag[facing=south,layers=2]"), ("crate_stack", "wood_debris[facing=east]"), ("pipe_large[axis=x]", "pipe_large[axis=x]", "pipe_large[axis=x]"), ("town_block_wall", "town_block_wall"), ("cable_reel[facing=west]",), ("oil_drum", "oil_drum"), ("hardware_shelf[condition=collapsed,facing=south]",), ("folding_table[facing=north]", "folding_chair[facing=west]")]
    r.shuffle(things)
    for (x, z), row in zip(((4, 9), (10, 8), (7, 10), (11, 4)), things):
        for j, t in enumerate(row): p.put(x + j, y, z, t)
    if k == n - 2: p.put(12, y, 10, "industrial_toolbox[facing=west]")
    if k == n - 3: p.put(3, y, 8, "mechanical_parts_crate[facing=south]"); p.put(9, y, 11, "steel_footlocker[facing=north]"); p.put(10, y, 11, "sleeping_bag[facing=west]"); p.put(11, y, 11, "sandbag[facing=south,layers=3]"); p.put(9, y, 9, "field_stove[facing=south,state=off]")
    for x, z in ((9, 9), (3, 11), (12, 7)): p.put(x, y, z, f"{r.choice(('scattered_papers', 'leaf_litter', 'wood_debris'))}[facing=south]") if (x, y, z) not in p.cells else None
    if k % 2: p.fill(8, y, 7, 8, y + 3, 7, "steel_scaffolding")


def showroom(p, y):
    """What the flats and floors would have looked like: the model on its table, benches, a kitchen nobody cooked in."""
    p.fill(2, y - 1, 7, 13, y - 1, 11, "pier_timber_planks")
    p.fill(6, y, 9, 8, y, 9, "folding_table[facing=north]"); p.put(6, y + 1, 9, "paper_box_stack[facing=south]"); p.put(8, y + 1, 9, "crt_monitor[facing=north]"); p.back(4, y + 1, 7, N, "briefing_board"); p.back(5, y + 1, 7, N, "military_bulletin_board")
    p.put(2, y, 9, "reception_counter[facing=east]"); p.put(2, y, 10, "reception_counter[facing=east]"); p.back(2, y, 11, W, "medical_file_cabinet"); p.back(13, y, 8, E, "kitchen_counter"); p.back(13, y, 9, E, "kitchen_sink"); p.back(13, y, 10, E, "kitchen_stove"); p.big(13, y, 11, "home_fridge", W)
    for x in (10, 11): p.put(x, y, 11, "waiting_bench[facing=north]")
    p.put(4, y, 11, "planter[facing=south]"); p.put(4, y, 9, "scattered_papers[facing=east]"); p.put(9, y, 8, "scattered_papers[facing=north]"); p.put(5, y + 3, 9, f"{O.LAMP}[state=broken]"); p.put(10, y + 3, 9, f"{O.LAMP}[state=off]")


def top(p, look):
    n, y = look["n"], 6 * look["n"]
    if look["kind"] == "broken":
        O.parapet(p, 1, 1, 14, 12, y + 1, look["wall"]); O.roof_house(p, 1, 1, 5, 7, y, RAW, (4, 7, S), high=3); p.clear(2, y + 1, 2, 4, y + 2, 6); p.stairs_u(2, y - 5, 5, N, E, "weathered_concrete_stairs", RAW)
        p.fill(2, y + 1, 2, 3, y + 2, 2, None); p.big(9, y + 1, 3, "rooftop_ac_unit", S); p.put(3, y + 4, 3, "comms_antenna")
        return
    # columns and iron waiting for the next floor, the core one step ahead, the crane
    for x in (1, 5, 10, 14):
        for z in (1, 12): h = p.rng.randint(1, 3); p.fill(x, y + 1, z, x, y + h, z, RAW); p.put(x, y + h + 1, z, "rebar_burst[facing=up]")
    for z in range(2, 6): p.fill(4, y + 1, z, 4, y + 3 - z % 2, z, RAW)
    for x in (5, 6, 7, 8): p.fill(x, y + 1, 2, x, y + 1 + x % 3, 2, RAW)
    for x in range(6, 10): p.back(x, y + 1, 12, S, "catwalk_railing")
    p.fill(9, y + 1, 9, 11, y + 1, 9, "pier_piling[axis=x]"); p.put(3, y + 1, 9, "crate_stack"); p.put(4, y + 1, 9, "wood_debris[facing=south]"); p.put(12, y + 1, 10, "mechanical_parts_crate[facing=west]")
    p.note("closed", 1, y + 2, 1, 14, y + 6, 12)
    if look["crane"]:
        t = "gantry_steel_truss"
        p.fill(11, y + 1, 4, 11, y + 8, 4, t)
        for h in range(1, 7): p.back(11, y + h, 5, N, "caged_ladder")
        p.fill(10, y + 6, 4, 12, y + 6, 6, "metal_catwalk"); p.put(11, y + 6, 5, "caged_ladder[facing=south]"); p.put(11, y + 6, 4, t)
        for x in (10, 11, 12): p.back(x, y + 7, 6, S, "catwalk_railing")
        p.fill(0, y + 7, 4, 15, y + 7, 4, t); p.fill(14, y + 6, 4, 15, y + 6, 4, RAW); p.put(12, y + 7, 5, "crane_seat[facing=west]"); p.put(3, y + 6, 4, "chain_hoist[facing=south]"); p.fill(2, y + 4, 4, 4, y + 4, 4, "pier_piling[axis=x]"); p.put(9, y + 8, 4, t); p.put(13, y + 8, 4, t)
        p.note("float", 1, y + 3, 3, 5, y + 7, 5); p.note("closed", 0, y + 5, 3, 9, y + 9, 5); p.note("closed", 13, y + 7, 3, 15, y + 9, 5); p.note("closed", 9, y + 7, 4, 15, y + 10, 4)
    else:
        for x, z in ((8, 7), (9, 7)): p.put(x, y + 1, z, "pallet_cargo[facing=south]") if x == 8 else p.put(x, y + 1, z, "sandbag[facing=south,layers=3]")


def scaffold(p, floors, i):
    """Frames before the front with boards at every floor; some of it came down."""
    r = p.rng
    for k in range(floors):
        y = 6 * k + 1
        for x in range(1, 15):
            if k and ((i == 0 and k > 4 and x > 9) or (i and k > 3 and x < 6)): continue
            up = (x - 1) % 4 == 0 or x == 14
            if up: p.fill(x, y if k else 1, 14, x, y + 4, 14, "steel_scaffolding")
            if k and ((x * 7 + k * 5) % 11 or up): p.put(x, y - 1, 13, "pier_timber_slab[type=top]")
            if k: p.put(x, y - 1, 14, "steel_scaffolding")
            if k and not up: p.back(x, y, 14, S, "catwalk_railing")
        if k:           # a way out on to the boards from each floor
            x = 7 if k % 2 else 3
            if k < 3 and p.name(x, y, 12) not in ("", None): p.clear(x, y, 12, x, y + 2, 12)
    p.note("closed", 1, 1, 14, 14, 6 * floors + 2, 14)


def site_ground(p, look, i):
    """Behind the hoarding: a hall without glass, the site office, where the men changed."""
    r = p.rng
    p.clear(2, 1, 12, 13, 4, 12)
    for x in (5, 10): p.fill(x, 1, 12, x, 4, 12, RAW)
    p.fill(11, 1, 12, 13, 2, 12, "town_block_wall"); O.panes(p, 14, 2, 8, E, 3, 2, "gone"); p.clear(1, 1, 9, 1, 3, 10)
    p.fill(8, 1, 2, 8, 4, 5, RAW); O.lay(p, O.lockers, 9, 2, 13, 5, 1, S, find=1); p.door(12, 1, 1, N, "apartment_door", open=True); O.free(p, 12, 2, 12, 3, 1)
    p.put(3, 1, 9, "crate_stack"); p.put(3, 1, 10, "crate_stack"); p.put(4, 1, 10, "pallet_cargo[facing=south]"); p.put(8, 1, 8, "folding_table[facing=north]"); p.put(9, 1, 8, "folding_table[facing=north]"); p.put(9, 1, 7, "folding_chair[facing=south]"); p.put(8, 2, 8, "scattered_papers[facing=south]"); p.back(10, 2, 7, N, "briefing_board")
    p.put(12, 1, 8, "industrial_toolbox[facing=west]"); p.put(12, 1, 10, "town_block_wall"); p.put(13, 1, 10, "town_block_wall"); p.put(12, 2, 10, "town_block_wall"); p.put(7, 1, 10, "sandbag[facing=south,layers=2]"); p.put(6, 1, 8, "wood_debris[facing=west]")
    # the hoarding, its gate gone; on the pavement what kept people out
    for x in range(0, 16):
        if x not in (7, 8, 9): p.fill(x, 1, 15, x, 2, 15, "corrugated_sheet[facing=south]")
    p.put(6, 1, 13, "traffic_barrier[facing=west]"); p.put(10, 1, 13, "caution_a_frame[facing=south]")
    p.put(0, 1, 8, "oil_drum"); p.put(0, 1, 4, "pipe_large[axis=z]"); p.put(0, 1, 5, "pipe_large[axis=z]"); p.put(15, 1, 6, "field_generator[facing=west,state=broken]"); p.put(15, 1, 10, "weeds[variant=2]"); p.put(3, 1, 0, "wood_debris[facing=south]")


def lobby(p, look, i):
    r, wall = p.rng, look["wall"]
    for x in (1, 5, 10, 14): p.fill(x, 1, 13, x, 5, 13, wall)
    p.fill(1, 5, 13, 14, 5, 13, wall); p.fill(1, 6, 13, 14, 6, 13, wall)
    for x in range(1, 15): p.put(x, 7, 13, "parapet_cap[facing=south]")
    O.panes(p, 2, 1, 12, S, 12, 4, O.fates(r, 12, (("broken", 4), ("whole", 2), ("gone", 1)), 3), "shopfront_glass"); p.clear(7, 1, 12, 8, 2, 12); p.doors(7, 1, 12, S, "shop_door_glass", open=True)
    O.panes(p, 14, 2, 8, E, 3, 2, O.fates(r, 3, O.BAD), "window_ribbon"); p.fill(8, 1, 2, 8, 4, 5, RAW); O.lay(p, O.archive, 9, 2, 13, 5, 1, S, find=1); p.door(13, 1, 1, N, "apartment_door", open=True); O.free(p, 13, 2, 13, 3, 1)
    for x in (10, 11, 12): p.put(x, 1, 8, "reception_counter[facing=south]")
    p.put(11, 1, 7, "swivel_chair[facing=east]"); p.put(10, 2, 8, "crt_monitor[facing=north]"); p.put(2, 1, 8, "waiting_bench[facing=east]"); p.put(2, 1, 9, "waiting_bench[facing=east]"); p.put(2, 1, 11, "planter[facing=south]"); p.put(13, 1, 11, "planter[facing=west]"); p.big(13, 1, 10, "drink_machine_red", W)
    p.put(5, 1, 9, "security_eas_gate[facing=south]"); p.put(7, 1, 9, "security_eas_gate[facing=south]"); p.keep(12, 2, 7); p.back(2, 2, 7, N, "mailbox_bank") if (2, 1, 6) in p.cells else None
    p.put(6, 1, 11, "broken_glass_debris[facing=east]"); p.put(9, 1, 10, "roof_debris[facing=east]"); p.put(4, 4, 9, f"{O.LAMP}[state=broken]"); p.put(9, 4, 9, f"{O.LAMP}[state=off]")
    p.put(0, 1, 5, "trash_cage[facing=west]"); p.put(0, 1, 9, "ac_outdoor_unit[facing=west]"); p.put(3, 1, 15, "planter[facing=south]"); p.put(3, 1, 0, "ac_outdoor_unit[facing=north]")
