"""Wooden apartment houses: two storeys of one-room flats let by the month, an iron stair and an iron gallery outside, a washing machine
by every door.

`along` stands along the street, its doors and gallery to the front; `across` turns its gable to the street and opens on a side yard."""
from kits.homes import Home, place, weed
from lib.canvas import E, N, S, W

TOWNS = {"homes": 14, "shops": 4}
TILE, TIN = "roof_tile_grey", "roof_tin_red"
POST = "iron_bars"                  # alone it is a thin steel post

# a flat of one room, rows from the back wall to the front: four wide, the door in the last row
ROOMS = {
    "lived": ("#2##", ",,,t", "qq,,", ",,u,", "=-=%", "f.%'", "s..c", "1i#0"),
    "tv": ("##2#", "n,,,", ",l,E", ",,u,", "=-=%", "k.%'", "s..c", "1i#0"),
    "bare": ("#2##", ",,,,", ",,,,", ",,,,", "---%", "..%'", "s..c", "1i#0"),
    "back": ("#i##", ",,,,", ",,,,", ",,,E", "---%", "..%'", "s.W'", "1i#0"),
    "packed": ("##2#", ",,,x", ",,,K", ",,,,", "=-=%", "k.%'", "s.K'", "1D#0"),
    "student": ("#2##", "B,,,", ",,qq", ",,E,", "---%", "k.%'", "s..c", "1i#0"),
    "held": ("#1##", "Z,,x", "qq,,", ",,,,", "=-=%", "k.%'", "s.Z'", "1i#0"),
}


def across_rows(names, y):
    """Three flats side by side, walls between them, as rows of sixteen; every second one turned round."""
    out = []
    for i in range(8):
        line = "#" if i in (0, 7) else "%"
        row = "#"
        for k, n in enumerate(names):
            r = ROOMS[n][i]
            row += (r[::-1] if k % 2 else r) + ("#" if i in (0, 7) or k == 2 else "%")
        out.append(row)
    return out


def along(k, wall="town_plaster_ochre", tile=TIN, ground=("lived", "back", "packed"), upper=("tv", "bare", "student"), low=None, fence="town_block_wall", yard="bikes", stair=E, fell=None):
    """Its long side to the street: three doors down, three up, a gallery of iron plates before them under the eaves."""
    c = Home(seed=f"along {k}", wall=wall, fence=(fence,))
    blank = " " * 16
    g = [blank] + across_rows(ground, 0)
    walk = {1: "/" * 16, 2: "/" * 16}
    g += [walk[1], walk[2], blank, blank]
    g += ["HHHHHHH//HHHHHHH" if stair == E else "HHHHHHH//HHHHHHH", blank, "P" * 16]
    g[14] = "p" * 16
    c.plan("\n".join(g), wall=low or wall)
    u = [blank] + across_rows(upper, 4) + [blank] * 7
    c.plan("\n".join(u), 4)
    c.lid("\n".join(u), 8)
    # gallery
    for x in range(16):
        for z in (9, 10): c.put(x, 4, z, "metal_catwalk")
    for x in range(16): c.back(x, 5, 10, S, "catwalk_railing")
    for x in (0, 5, 10, 15): c.fill(x, 1, 10, x, 3, 10, POST); c.fill(x, 5, 10, x, 7, 10, POST)
    # the stair, along the front of the gallery
    if stair == E:
        c.stairs(14, 1, 11, W, 4, 1, "steel_stairs"); c.put(10, 4, 11, "metal_catwalk"); c.put(9, 4, 11, "metal_catwalk")
        ends = (9, 10)
    else:
        c.stairs(1, 1, 11, E, 4, 1, "steel_stairs"); c.put(5, 4, 11, "metal_catwalk"); c.put(6, 4, 11, "metal_catwalk")
        ends = (5, 6)
    c.put(9 if stair == E else 6, 5, 10, None)
    for x in ends: c.back(x, 5, 11, S, "catwalk_railing")
    side = ends[0] if stair == E else ends[1]
    c.fill(side, 1, 11, side, 3, 11, POST)
    # the roof: one long slope over rooms and gallery, or two
    c.roof(0, 1, 15, 10, 8, "low", tile, "x", courses=2, ends=0)
    # by the doors
    for storey, names in ((0, ground), (4, upper)):
        for i, n in enumerate(names):
            x0 = i * 5 + 1
            wet = x0 + (1 if i % 2 else 2)
            if n == "lived" or storey and i == 0: c.put(wet, storey + 1, 9, "washing_machine[facing=south]")
            elif n != "held": c.put(wet, storey + 1, 9, ("paper_box_stack", "planter", "planter")[(k + i + storey) % 3] + "[facing=south]")
            c.back(x0 + (1 if i % 2 else 2), storey + 3, 9, N, "electric_meter") if (i + k) % 2 else c.back(wet, storey + 3, 9, N, "gas_meter")
            if n in ("lived", "tv", "held"): c.back(x0 + (3 if i % 2 else 0), storey + 2, 9, N, "window_box_ac") if storey else None
    c.back(5, 2, 9, N, "mailbox_bank")
    for x in (0, 15): c.pipe(x, 11, 1, 7, N) if not any((x, y, 11) in c.cells for y in range(1, 8)) else None
    q = c.rng
    if yard == "bikes":
        for x in ((1, 4) if stair == E else (9, 12)): c.big(x, 1, 12, "bicycle", E)
        c.put(11 if stair == E else 3, 1, 12, "trash_cage[facing=north]")
    elif yard == "car":
        for x in range(9, 13): c.clear(x, 1, 13, x, 1, 14)
        c.big(1 if stair == E else 11, 1, 12, "kei_car", E)
    else:
        for x in range(1, 7): c.put(x + (0 if stair == E else 8), 1, 12, q.choice(("shrub", "planter[facing=south]", weed(q))))
    for x in (3, 13): c.back(x, 6, 0, S, "window_box_ac")
    if fell:
        c.crumble(*fell); c.clear(12, 8, 7, 15, 11, 11); c.fall(int(fell[0]) - 4, 1, min(15, int(fell[0]) + 4), 12, 1, .55); c.fall(int(fell[0]) - 4, 1, min(15, int(fell[0]) + 4), 9, 5, .35)
    c.creep(0, 1, 15, 8, N, 7, 3, 16); c.creep(0, 1, 15, 8, W if stair == E else E, 7, 2, 14)
    c.age(12); c.litter((0, 4)); c.grow(.5); c.flanks((0, 4), long=3)
    return c


def across(k, wall="town_plaster_white", tile=TILE, rooms=("lived", "back", "tv", "bare"), fence=("town_block_wall", "town_block_wall"), left="lived", yard="shed", low=None):
    """Its gable to the street, the doors to a side yard; the stair comes down at the front."""
    c = Home(seed=f"across {k}", wall=wall, fence=fence)
    flat = {"lived": ("t,,%c'0", ",qq%%:#", ",,,-..i", ",u,=.k1", "n,,=.s#"), "back": (",,,%c'0", ",,,%%:#", ",,,-..i", ",,,-.k1", ",E,-.s#"), "tv": ("m,,%c'0", ",,,%%:#", ",,,-..i", "nl,=.k1", ",u,=.f#"),
            "bare": (",,,%c'0", ",,,%%:#", ",R,-..i", ",,,=.k1", ",,,=.s#"), "held": ("ZZ,%c'0", ",,,%%:#", ",,,-..i", "qq,=.k1", ",,x=.s#")}
    def storey(north, south, y):
        gap = " " * 8
        out = [" " * 16, ("#1i#" if north == "back" and not y else "#12#") + "##0#" + gap]
        out += ["#" + r + gap for r in flat[north]] + ["#%%%%%%#" + gap] + ["#" + r + gap for r in reversed(flat[south])]
        return out + ["#22##1##" + gap, " " * 16, " " * 16]
    g = storey(rooms[0], rooms[1], 0)
    for z in range(1, 14): g[z] = g[z][:8] + "//" + g[z][10:]
    for z in range(1, 13): g[z] = g[z][:15] + "H"
    g[0] = g[0][:10] + "HHHHHH"
    g[13] = g[13][:10] + "  /HHH"
    g[14] = "p" * 16; g[15] = "P" * 16
    c.plan("\n".join(g), wall=low or wall); u = storey(rooms[2], rooms[3], 4); c.plan("\n".join(u), 4); c.lid("\n".join(u), 8)
    for z in range(1, 14):
        for x in (8, 9): c.put(x, 4, z, "metal_catwalk")
        if z != 9: c.back(9, 5, z, E, "catwalk_railing")
    c.back(8, 5, 1, N, "catwalk_railing"); c.back(8, 5, 13, S, "catwalk_railing")
    for z in (1, 5, 8, 13): c.fill(9, 1, z, 9, 3, z, POST); c.fill(9, 5, z, 9, 7, z, POST)
    c.stairs(10, 1, 13, N, 4, 1, "steel_stairs"); c.put(10, 4, 9, "metal_catwalk"); c.back(10, 5, 9, E, "catwalk_railing"); c.fill(10, 1, 9, 10, 3, 9, POST)
    c.roof(0, 1, 9, 13, 8, "gable", tile, "z", over=0, ends=0)
    c.back(8, 2, 7, W, "mailbox_bank"); c.back(8, 3, 6, W, "electric_meter"); c.back(8, 3, 3, W, "gas_meter"); c.back(8, 7, 6, W, "electric_meter")
    c.put(8, 1, 12, "washing_machine[facing=east]"); c.put(8, 5, 2, "planter[facing=east]"); c.put(8, 5, 11, "paper_box_stack[facing=east]")
    for x, y in ((3, 6), (3, 2)): c.back(x, y, 14, N, "window_box_ac")
    c.pent(1, 2, 8, 14, tile) if False else None
    c.pipe(7, 14, 1, 7)
    q = c.rng
    if yard == "shed":
        c.carport(11, 1, 14, 3, 3, TIN, posts=((11, 3), (14, 3))); c.big(12, 1, 1, "bicycle", S); c.big(14, 1, 1, "bicycle", S); c.put(11, 1, 1, "cardboard_boxes[facing=south]")
        c.tree(13, 9, 6, 2)
    else:
        c.big(12, 1, 7, "kei_truck", S); c.put(14, 1, 3, "oil_drum"); c.put(13, 1, 2, "wood_debris[facing=south]")
    c.put(12, 1, 13, None); c.creep(0, 1, 7, 13, N, 7, 2, 18); c.creep(0, 1, 7, 13, S, 6, 1, 14)
    c.age(12); c.litter((0, 4)); c.grow(.5); c.flanks((0, 4))
    return c


def places():
    looks = [
        ("along", along, dict(), dict(wall="town_corrugated_blue", low="town_plaster_grey", ground=("back", "tv", "lived"), upper=("held", "packed", "bare"), stair=W, yard="car", tile=TILE),
         dict(wall="town_wood_siding", ground=("back", "lived", "bare"), upper=("student", "tv", "bare"), yard="green", fell=(15, 8, 5, 6.5))),
        ("across", across, dict(), dict(wall="town_wood_siding", tile=TIN, rooms=("held", "bare", "bare", "lived"), yard="truck", fence=("town_block_wall",))),
    ]
    foes = {"along_2": (7, 1, 6), "along_3": (2, 5, 3), "across_2": (2, 5, 4)}
    for name, house, *them in looks:
        for i, look in enumerate(them): yield place(f"homes_apartment_{name}_{i + 1}", house(i + 1, **look), i, house.__doc__, foe=foes.get(f"{name}_{i + 1}"))
