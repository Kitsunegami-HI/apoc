"""Terraced houses: narrow homes wall to wall under one long roof, their doors a step from the pavement.

`nagaya` is the old kind of boards and plaster, two storeys, four wide inside. `blocks` is the public housing of the sixties: two storeys
of concrete blocks, a small front garden each. One of the row has always gone its own way: burnt, fallen in, boarded up."""
from kits.homes import Home, place, weed
from lib.canvas import E, N, S, W

TOWNS = {"homes": 14, "shops": 6}
TILE, TIN = "roof_tile_grey", "roof_tin_red"

# four wide inside, back to front; the ground floor and the one over it. The stair climbs along the right-hand wall, north, from z 8 to z 5
DOWN = {
    "lived": ("i1##", ".'%b", ".:'c", "s..%", "k..o", "f..o", "=-=o", ",,,o", ",u,.", ",ln_", "33#S"),
    "packed": ("D1##", ".'%b", ".:'c", "s..%", "k..o", "...o", "=-=o", ",,,o", ",,,K", "x,,_", "33#i"),
    "bare": ("i1##", ".'%'", ".:'c", "s..%", "k..o", "...o", "--=o", ",,,o", ",,,,", ",E,_", "33#i"),
    "held": ("i1##", ".'%b", ".:'c", "s..%", "k..o", "Z..o", "=-=o", ",,,o", ",,,,", "x,,_", "33#S"),
}
OVER = {
    "lived": ("#2##", ",,,.", ",qq.", ",,,.", "=-=.", ",,.o", ",,.o", ",,.o", ",m.o", "t,,.", "3:3#"),
    "packed": ("#2##", ",,,.", ",,,.", ",K,.", "=-=.", ",,.o", ",,.o", ",,.o", ",,.o", ",,x.", "3:3#"),
    "bare": ("#2##", ",,,.", ",,,.", ",,,.", "---.", ",,.o", ",,.o", ",,.o", ",,.o", ",,E.", "33:#"),
    "held": ("#1##", "Z,x.", ",qq.", ",,,.", "=-=.", ",,.o", ",,.o", ",,.o", ",,.o", ",,,.", "3:3#"),
}


def nagaya(k, who=("lived", "bare", "packed"), wall="town_wood_siding", walls=None, tile=TILE, roofs=None, burnt=None, fell=None):
    """Three homes in a row of boards and plaster, a long roof of tiles, a small roof over the doors, pots by the steps."""
    c = Home(seed=f"nagaya {k}", wall=wall, inner="town_plaster_white" if wall != "town_plaster_white" else "town_wood_siding")
    walls = walls or (wall,) * 3
    z0 = 2
    def rowsof(what):
        out = []
        for i in range(11):
            r = "#"
            for u, n in enumerate(who):
                part = what[n][i]
                r += (part if what is DOWN else part) + ("#" if i in (0, 10) or u == 2 else "%")
            out.append(r)
        return out
    blank = " " * 16
    g = ["HHHH  HHHHH  HHH".replace("H", " "), blank] + rowsof(DOWN) + ["pppppppppppppppp", "p" * 16, "P" * 16]
    c.plan("\n".join(g), turn={"o": S})
    u = [blank, blank] + rowsof(OVER) + [blank] * 3
    c.plan("\n".join(u), 4, turn={"m": W}); c.lid("\n".join(u), 8)
    for i in range(3):
        x = i * 5 + 1
        c.up(x + 3, 9, N)
        c.rail(x + 2, 7, x + 2, 9, 5, E, gone=())
        # each front its own
        if walls[i] != wall: c.swap(x - (0 if i else 1), 5, 12, x + 3, 7, 12, wall, walls[i])
    c.roof(0, 2, 15, 12, 8, "gable", tile, "x", ends=0)
    # the small roof along the street, over the doors, and what stands under it
    for x in range(16): c.put(x, 4, 13, f"{tile}_stairs[facing=north]")
    for i, other in enumerate(roofs or ()):         # who could pay for a new roof has one
        for part in ("_stairs[facing=north]", "_stairs[facing=south]", "_slab"):
            if other != tile: c.swap(i * 5 + (1 if i else 0), 4, 0, i * 5 + 5, 16, 15, tile + part, other + part)
    for i, n in enumerate(who):
        x = i * 5 + 1
        c.back(x, 5, 13, S, "balcony_railing"); c.back(x + 1, 5, 13, S, "balcony_railing"); c.back(x + 2, 5, 13, S, "balcony_railing")
        if n == "lived": c.back(x + 3, 6, 13, N, "window_box_ac")
        c.back(x + 2, 3, 13, N, "electric_meter" if i % 2 else "gas_meter")
        c.put(x + 2, 1, 13, ("planter[facing=south]", "trash_bags[facing=south]", "planter[facing=south]")[(i + k) % 3])
    for x in (0, 15): c.pipe(x, 13, 1, 3)
    c.put(1, 1, 1, "ac_outdoor_unit[facing=north]"); c.put(11, 1, 0, "oil_drum"); c.put(8, 1, 0, "laundry_rack[facing=north]")
    if burnt is not None:
        x = burnt * 5
        c.burn(x + 1, 2, x + 4, 12, (x + 3, 4, 8), 8, 5.5)
    if fell: c.crumble(*fell); c.fall(int(fell[0]) - 3, 3, min(14, int(fell[0]) + 3), 13, 1, .45); c.fall(int(fell[0]) - 3, 3, min(14, int(fell[0]) + 3), 11, 5, .3)
    c.creep(0, 2, 15, 12, N, 7, 3, 16)
    c.age(12); c.litter((0, 4)); c.grow(.5); c.flanks((0, 4))
    return c


FRONT = {      # the public housing: the ground floor, back to front, and the floor over it
    "lived": ("1i0#", "s.:c", "v..o", "=-=o", ",,.o", "l,_o", "33S#"), "packed": ("1i0#", "s.:c", "k..o", "=-=o", ",K.o", ",,_o", "33i#"),
    "bare": ("1i0#", "s.:c", "...o", "-=-o", ",,.o", ",,_o", "33i#"), "held": ("1i0#", "s.:c", "k..o", "=-=o", ",,.o", "x,_o", "11i#"),
}
ABOVE = {
    "lived": ("#2##", "t,,.", ",,,o", "qq,o", ",,,o", ",m,o", "3:3#"), "packed": ("#2##", "x,,.", ",,Ko", ",,,o", ",,,o", ",,,o", "3:3#"),
    "bare": ("#2##", ",,,.", ",E,o", ",,,o", ",,,o", ",,,o", "33:#"), "held": ("#1##", "Z,x.", ",,,o", "qq,o", ",,,o", ",,,o", "3:3#"),
}


def blocks(k, who=("lived", "bare", "packed"), wall="town_block_wall", front="town_plaster_grey", yards=("hut", "green", "car"), fell=None):
    """Public housing of concrete blocks: three homes, a flat roof, and a yard before each with what its people built there themselves."""
    c = Home(seed=f"blocks {k}", wall=front, fence=("town_block_wall",))
    def rowsof(what):
        return ["#" + "".join(what[n][i] + ("#" if i in (0, 6) or u == 2 else "%") for u, n in enumerate(who)) for i in range(7)]
    blank = " " * 16
    yard = ["H" + "   pH" * 3] * 5
    g = [blank, blank] + rowsof(FRONT) + yard + ["H" + "HH pH".replace(" ", "H") * 3, "P" * 16]
    c.plan("\n".join(g))
    u = [blank, blank] + rowsof(ABOVE) + [blank] * 7
    c.plan("\n".join(u), 4)
    c.fill(0, 8, 2, 15, 8, 8, "town_roof_felt")
    for x in range(16): c.put(x, 8, 9, "concrete_canopy[facing=south]"); c.put(x, 8, 1, "concrete_canopy[facing=north]")
    q = c.rng
    for i, (n, what) in enumerate(zip(who, yards)):
        x = i * 5 + 1
        c.up(x + 3, 7, N); c.rail(x + 2, 5, x + 2, 7, 5, E)
        for dx in range(4): c.put(x + dx, 4, 9, "concrete_canopy[facing=south]"); c.back(x + dx, 5, 9, S, "balcony_railing" if i % 2 == 0 else "balcony_panel")
        c.put(x + (0 if i % 2 else 2), 5, 9, None); c.back(x + (0 if i % 2 else 2), 5, 9, S, "balcony_railing" if i % 2 == 0 else "balcony_panel")
        c.put(x + 3, 5, 9, "ac_outdoor_unit[facing=south]")
        c.back(x + 3, 3, 9, N, ("gas_meter", "electric_meter")[i % 2]); c.back(x - 1, 2, 9, N, "electric_meter") if i else None
        c.put(x + 1, 9, 3 + i, ("tv_antenna[facing=south]", "roof_vent", "satellite_dish[facing=south]")[i])
        if what == "hut":
            sheet = ("town_corrugated_rust", "town_corrugated_blue")[k % 2]
            c.fill(x, 1, 13, x + 1, 3, 13, sheet); c.fill(x, 1, 10, x + 1, 3, 10, "town_wood_siding"); c.fill(x, 1, 11, x, 3, 12, sheet)
            c.carport(x, 10, x + 2, 13, 4, TIN); c.put(x + 1, 1, 11, "washing_machine[facing=east]" if n == "lived" else "crate_stack"); c.put(x + 1, 1, 12, "oil_drum")
            for z in (10, 13): c.put(x + 2, 4, z, None)
        elif what == "car":
            for dx in range(0, 4): c.clear(x + dx, 1, 14, x + dx, 1, 14); c.put(x + dx, 0, 14, "weathered_concrete")
            for z in range(10, 14):
                for dx in range(3): c.put(x + dx, 0, z, "weathered_concrete")
            c.big(x, 1, 10, "kei_car", S)
        else:
            c.trees.append((x + 1, 11)); c.put(x, 1, 10, "laundry_rack[facing=south]"); c.put(x + 2, 1, 13, "shrub")
    if fell: c.crumble(*fell); c.rubble(max(0, int(fell[0]) - 3), 9, min(14, int(fell[0]) + 3), 13, 1, .5, .3); c.fall(max(1, int(fell[0]) - 4), 4, min(14, int(fell[0]) + 3), 8, 1, .3)
    for x, z in c.trees: c.clear(x, 1, z, x, 3, z); c.tree(x, z, 6, 2)
    c.creep(0, 2, 15, 8, N, 7, 3, 16)
    c.age(10); c.litter((0, 4)); c.grow(.6, .2); c.flanks((0, 4))
    return c


def places():
    looks = [
        ("nagaya", nagaya, dict(), dict(who=("held", "bare", "lived"), wall="town_plaster_ochre", walls=("town_plaster_ochre", "town_corrugated_rust", "town_wood_siding"), tile=TIN, roofs=(TIN, TILE, TIN)), dict(who=("packed", "bare", "lived"), wall="town_plaster_white", burnt=1)),
        ("blocks", blocks, dict(), dict(who=("bare", "held", "lived"), front="town_plaster_white", yards=("car", "hut", "green")), dict(who=("lived", "packed", "bare"), front="town_plaster_ochre", yards=("green", "hut", "green"), fell=(14, 8, 8, 5))),
    ]
    foes = {"nagaya_2": (8, 5, 5), "blocks_2": (2, 5, 5)}
    for name, house, *them in looks:
        for i, look in enumerate(them): yield place(f"homes_terrace_{name}_{i + 1}", house(i + 1, **look), i, house.__doc__, foe=foes.get(f"{name}_{i + 1}"))
