"""The glass box of the eighties: a curtain wall of green glass and tin panels, half of it on the pavement by now, over an arcade of columns.

A lobby to two lifts of which only the shaft is left, a stairwell beside it, one large room to a floor and the washrooms behind."""
from kits import offices as O
from lib.canvas import E, N, S, W, Place

TOWNS = {"centre": 5, "shops": 1}

LOOKS = [
    dict(n=6, panel="mall_cladding_blue", side="weathered_concrete", floors=("islands", "seminar", "booths", "servers", "stripped"), bill="town_corrugated_rust", lost=.32),
    dict(n=5, panel="reinforced_architectural_panel", side="tank_shell", floors=("booths", "canteen", "islands", "archive"), bill=None, lost=.45),
    dict(n=6, panel="mall_cladding_green", side="weathered_concrete", floors=("meeting", "islands", "stripped", "booths", "squat"), bill="mall_cladding_red", lost=.4, ruin=True),
]
SIDE = {"islands": "head", "seminar": "lockers", "booths": "pantry", "servers": "store", "stripped": "toilets", "canteen": "pantry", "archive": "toilets", "meeting": "head", "squat": "store"}
GLASS = "reinforced_security_glass"


def places():
    for i, look in enumerate(LOOKS):
        p = Place(f"offices_curtain_{i + 1}", seed=i, about="an office block of glass over an arcade", fronts=False)
        r, n = p.rng, look["n"]
        O.shell(p, 0, 2, 15, 14, n, look["side"])
        p.fill(0, 0, 0, 15, 0, 1, "road_gravel_shoulder")
        front(p, look, n)
        for k in range(n):
            y = 6 * k + 1
            # stairwell in the north-east corner, the lifts beside it, a small room west of them
            O.inner(p, 11, 3, 11, 7, y, "weathered_concrete", gaps=((7, "open"),))
            if k:
                O.inner(p, 1, 8, 14, 8, y, gaps=((4 + k % 2, "wide"), (2, "open" if k % 2 else O.DOOR), (13, "hole" if k == 3 else O.DOOR + ":open")), dado="bunker_dado_concrete" if k % 2 else None)
                O.inner(p, 6, 3, 6, 7, y); p.clear(6, y, 7, 6, y + 1, 7)
                what = look["floors"][k - 1]
                O.lay(p, getattr(O, SIDE[what]), 1, 3, 5, 7, y, S)
                O.lay(p, getattr(O, what), 1, 9, 14, 13, y, N, on=1 if k == 1 else 0)
                p.window(1, y + 2, 2, N, 2, 1, "window_frosted", ["whole", "broken"]); O.panes(p, 4, y + 2, 2, N, 2, 2, O.fates(r, 2, O.GOOD), "window_sliding")
                O.panes(p, 0, y + 1, 10, W, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding"); O.panes(p, 15, y + 1, 10, E, 3, 2, O.fates(r, 3, O.GOOD), "window_sliding")
        O.stairwell(p, 12, 6, 0, n, N, E)
        O.lift(p, 8, 3, 9, 4, n, shut=(2,) if n > 4 else ())
        lobby(p, i)
        roof(p, look, n, i)
        O.flanks(p, 0, 2, 15, 13, n, look["side"], advert=((E, "mall_cladding_ivory"), None, (W, "mall_cladding_yellow"))[i])
        if look.get("ruin"):
            O.ruin(p, 0, 6 * n - 5, 13, 6.4); p.rubble(1, 9, 6, 13, y=6 * n - 11, much=.4, big=.15); p.rubble(0, 15, 5, 15, much=.7, big=.4)
        p.note("closed", 0, 7, 14, 15, 6 * n - 1, 14)       # the ledge where a pane is gone
        O.unblock(p); O.trim(p, 7)
        yield p


def front(p, look, n):
    """Four rows of glass and two of panels to a storey. Panes fell singly and in sheets; behind a lost panel the slab shows."""
    r = p.rng
    for k in range(1, n):
        y = 6 * k + 1
        for x in range(0, 16):
            for j in range(4): p.put(x, y + j, 14, GLASS)
            for j in (4, 5): p.put(x, y + j, 14, look["panel"] if r.random() > .1 else "weathered_concrete")
            p.put(x, 6 * k, 14, look["panel"])
        holes = round(16 * 4 * look["lost"] / 6)
        for _ in range(holes):
            x, j, w, h = r.randrange(16), r.choice((0, 0, 1, 2)), r.choice((1, 2, 2, 3, 4)), r.choice((2, 3, 4, 4))
            for a in range(x, min(16, x + w)):
                for b in range(j, min(4, j + h)): p.put(a, y + b, 14, None)
        if k == n - 1:
            for x in range(16): p.put(x, y + 4, 14, look["panel"])
    # the arcade: the ground floor stands back behind columns
    p.clear(0, 1, 13, 15, 4, 14); p.fill(0, 0, 13, 15, 0, 14, "sidewalk_paver"); p.fill(0, 5, 12, 15, 5, 14, "highway_soffit"); p.fill(0, 5, 14, 15, 5, 14, look["panel"])
    for x in (0, 5, 10, 15): p.fill(x, 1, 14, x, 4, 14, "town_tile_white" if look["side"] == "tank_shell" else "weathered_concrete")
    p.fill(0, 1, 12, 15, 4, 12, "town_plaster_white" if look["side"] == "tank_shell" else "weathered_concrete")
    O.panes(p, 2, 1, 12, S, 5, 4, O.fates(r, 5, O.BAD), "shopfront_glass"); O.panes(p, 9, 1, 12, S, 5, 4, O.fates(r, 5, O.BAD), "shopfront_glass")
    p.clear(7, 1, 12, 8, 4, 12); p.doors(7, 1, 12, S, "shop_door_glass", open=True); p.window(7, 3, 12, S, 2, 2, "shopfront_glass", ["broken", "whole"])


def lobby(p, i):
    r = p.rng
    # the desk, benches, what stood about; the way to the lifts between two walls
    O.inner(p, 1, 8, 5, 8, 1, "town_tile_brown", gaps=((3, "apartment_door:open"),)); O.inner(p, 6, 3, 6, 8, 1, "town_tile_brown")
    O.lay(p, O.store if i % 2 else O.lockers, 1, 3, 5, 7, 1, S, find=2)
    p.door(4, 1, 2, N, "apartment_door", open=i == 0); p.clear(4, 1, 3, 4, 2, 4)
    for x in (9, 10, 11): p.put(x, 1, 9, "reception_counter[facing=south]")
    p.put(10, 2, 9, "crt_monitor[facing=north]"); p.back(1, 1, 10, W, "waiting_bench"); p.back(1, 1, 11, W, "waiting_bench"); p.put(3, 1, 11, "waiting_bench[facing=north]"); p.put(4, 1, 11, "waiting_bench[facing=north]")
    p.back(14, 1, 11, E, "mailbox_bank"); p.back(14, 2, 10, E, "military_bulletin_board"); p.put(6, 1, 10, "planter[facing=south]"); p.put(1, 1, 9, "mall_trash_bin")
    p.back(7, 3, 6, W, "exit_sign[state=broken]")
    for x in (3, 8, 12): p.put(x, 4, 10, f"{O.LAMP}[state=off]")
    for x, z in ((5, 10), (12, 11), (8, 10), (9, 6)): p.put(x, 1, z, f"{r.choice(('scattered_papers', 'broken_glass_debris'))}[facing=east]")
    # under the arcade: machines, a stand of bicycles, glass from above
    p.back(0, 1, 13, N, "drink_machine_red" if i % 2 else "drink_machine_blue"); p.big(12, 1, 13, "bicycle", S); p.put(9, 1, 14, "standing_board[facing=south,text=1]") if i == 1 else None
    for x in (2, 4, 6, 9, 11, 13): p.put(x, 1, 15, f"broken_glass_debris[facing={r.choice((N, E, S, W))}]")
    p.back(1, 1, 1, S, "ac_outdoor_unit"); p.back(2, 1, 1, S, "ac_outdoor_unit"); p.put(8, 1, 1, "trash_cage[facing=north]"); p.back(13, 1, 1, S, "electric_meter")
    p.marker(8, 7, 11, chance=.25)


def roof(p, look, n, i):
    y = 6 * n
    O.parapet(p, 0, 2, 15, 14, y + 1, look["side"])
    O.roof_house(p, 7, 2, 15, 8, y, look["side"], (12, 8, S))
    p.clear(12, y + 1, 3, 13, y + 3, 7); p.stairs_u(12, y - 5, 6, N, E, "weathered_concrete_stairs", "weathered_concrete")
    p.fill(8, y, 3, 9, y, 4, "weathered_concrete"); p.fill(8, y + 1, 3, 10, y + 3, 7, look["side"])        # the winding room over the lifts is full
    p.big(1, y + 1, 4, "rooftop_ac_unit", S); p.big(4, y + 1, 4, "rooftop_ac_unit", S); p.put(2, y + 1, 8, "roof_vent"); p.put(5, y + 1, 8, "satellite_dish[facing=south]")
    p.big(9, y + 5, 4, "rooftop_water_tank", S); p.put(14, y + 5, 3, "tv_antenna[facing=south]")
    if look["bill"]: O.billboard(p, 2, 13, y, 12, 5, look["bill"], gone=(4, 5, 11) if i == 0 else (12, 13))
