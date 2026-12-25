"""What makes a town of the parts: which streets, lots and buildings, how often, in which kinds of town.

A place says in `TOWNS` how often it comes among the lots of a kind: `shops`, `homes`, `centre` (offices, hotels, the town hall), `edge` (works, yards,
fields). A town is three belts of such lots, from the middle outwards; a belt is one `citystyle` of Lost Cities (apoc-city's `Land.style`)."""
import sys
from collections import Counter

from lib import blocks as B, check, export as X
from lib.canvas import E, N, S, W, Look, mix, look, turned_xz
from kits import outskirts
from streets import frontage, highway, kit, lots, roads
from streets.kit import ALLEY, MAIN, MINOR

KINDS = ("shops", "homes", "centre", "edge")
SIDES = (S, E, N, W)            # the side of a place that so many quarter turns bring to the south
CORE, RING = "_core", "_ring"

# often: how often such a town comes. Of each belt: what its lots are (parts of one), how many have a building (a little more in the end: of two open
# ones side by side one is built on), what comes more often there than it says itself (by the beginning of its name), and whether its smaller streets are lanes
TOWNS = {
    # an old shopping town: arcades and drinking alleys in the middle, shops among houses round them, gardens and workshops last
    "market": dict(often=5, belts={
        CORE: dict(of={"shops": 1}, built=.9, lanes=True, more={"shops_arcade": 2, "yokocho": 2, "shops_noodles": 1.5}),
        "": dict(of={"shops": .65, "homes": .35}, built=.88),
        RING: dict(of={"homes": .7, "edge": .3}, built=.8)}),
    # a station town: offices and hotels on the wide roads, the streets of bars behind them
    "station": dict(often=4, belts={
        CORE: dict(of={"centre": .75, "shops": .25}, built=.9, lanes=True, more={"yokocho": 3, "offices_koban": 1.5}),
        "": dict(of={"shops": .7, "homes": .2, "centre": .1}, built=.88),
        RING: dict(of={"homes": .65, "edge": .35}, built=.8)}),
    # a suburb of the sixties: blocks of flats round a row of shops, houses with gardens, fields
    "estate": dict(often=3, belts={
        CORE: dict(of={"homes": .7, "shops": .3}, built=.88, more={"homes_danchi": 6, "homes_apartment": 2, "homes_corner": 1.5, "shops_konbini": 2, "shops_clinic": 2, "shops_market": 2}),
        "": dict(of={"homes": .9, "shops": .1}, built=.86),
        RING: dict(of={"homes": .45, "edge": .55}, built=.78, more={"outskirts_fields": 2})}),
    # where the work was: terraces and bars for those who did it, sheds, yards, scrap
    "works": dict(often=3, belts={
        CORE: dict(of={"shops": .5, "edge": .3, "homes": .2}, built=.9, lanes=True, more={"homes_terrace": 3, "outskirts_workshop": 2, "outskirts_warehouse": 2, "yokocho": 2}),
        "": dict(of={"edge": .65, "homes": .25, "shops": .1}, built=.86, more={"outskirts_warehouse": 2, "outskirts_depot": 2, "homes_terrace": 2, "outskirts_fields": .2}),
        RING: dict(of={"edge": .85, "homes": .15}, built=.78, more={"outskirts_scrap": 1.5, "outskirts_warehouse": 1.5, "outskirts_fields": .5})}),
}
BELTS = {town + belt: b for town, t in TOWNS.items() for belt, b in t["belts"].items()}

# On the widest roads only: they are too high for a narrow street, or want the traffic.
WIDE = ("offices_strip", "offices_pencil", "offices_curtain", "offices_hotel", "offices_tower", "offices_townhall", "offices_carpark", "shops_petrol", "outskirts_petrol", "outskirts_deck", "outskirts_checkpoint")
# These stand in rows of the same.
ROWS = ("homes_danchi", "outskirts_warehouse")
# Where more is to be had than in a town at large (apoc-raid's `town` in loot_value/default.json), and whose things they are.
WORTH = {"shops_chemist": (1.5, "civil"), "shops_clinic": (1.5, "civil"), "offices_koban": (1.5, "civil"), "offices_bank": (1.5, "civil"),
         "outskirts_checkpoint": (1.2, "military"), "outskirts_camp": (1.2, "military")}


def one_of(place, names): return place.group in names


def shares(belt, places):
    """How often each of these comes in a belt, against the others: what it says of a kind of lot, as a part of all that say so, times how much of the belt is of that kind."""
    b, all_ = BELTS[belt], {k: sum(p.towns.get(k, 0) for p in places) for k in KINDS}
    more = lambda p: next((v for k, v in b.get("more", {}).items() if p.id.startswith(k)), 1)
    return {p.id: 100 * more(p) * sum(part * p.towns.get(k, 0) / all_[k] for k, part in b["of"].items() if all_[k]) for p in places}


def fits(belt, kinds):
    """How well what hangs before a house or lies on an open lot belongs in a belt; among works and fields it is as among homes."""
    return sum(part for k, part in BELTS[belt]["of"].items() if (k if k != "edge" else "homes") in kinds)


# what the engine asks for by character
GROUND = {
    X.SPACE: look("air"),
    X.NOTHING: look("cave_air"),                          # air that is set, where a part has to cut something free
    X.FILLER: look("weathered_concrete"),
    X.BORDER: look("weathered_concrete"),
    X.WALL: mix((3, None), (2, "weathered_concrete_wall")),   # along the edge of a street over lower ground: a broken balustrade
    X.STREET: look("asphalt_road"),
    X.GRASS: lots.EARTH,
    X.RUBBLE: mix((3, None), (2, "concrete_rubble[size=small,facing=north]"), (1, "concrete_rubble[size=medium,facing=east]")),
    X.BARS: look("rebar_burst[facing=north]"),
    X.PIER: look("weathered_concrete"),
}


STREETS = f"{X.NS}:streets"


def street_parts():
    """Everything of the streets, for pictures and for the check: (road or group, shape or group, canvas)."""
    out = [(k, shape, s) for k, shape, _, s in roads.streets()]
    out += [("highway", kind, s) for kind, _, s in highway.decks()] + [("highway", "span", highway.whole(s)) for *_, s in highway.decks() if hasattr(s, "below")]
    out += [("other", "connector", s) for s in connectors()] + [("other", "steps", s) for s in steps(MINOR) + steps(ALLEY) + steps(MAIN) + [roads.flight()]]
    out += [("other", "bridge", s) for s in highway.bridges()] + [("other", "lot", s) for _, _, s in lots.lots()]
    out += [("front", f"{what}_{width}", before_wall(c)) for width, what, c in frontage.families() if what != "corner"]
    houses = (("home", (7,), (), ()), ("home", (3, 12), (), ()), ("shop", (6, 7), (3, 4, 5, 8, 9), ((0, 7, "ramen", False), (8, 15, "liquor", False))), ("shop", (1, 14), (2, 3, 12, 13), ((0, 4, "tobacco", False), (4, 9, "cafe", False), (9, 15, "electric", True))),
              ("shop", (7, 8), (), ()), ("office", (7, 8), (5, 6, 9, 10), ()), ("works", (6, 7, 8), (), ()))
    return out + [("front", f"{kind}_{width}", before_wall(c)) for kind, *way in houses for width in ("lane", "main") for c in frontage.of_house(kind, *way, width, many=9)]


def connectors(): return [roads.connector(MINOR, i) for i in range(2)]
def steps(kind): return [roads.slope(kind, i) for i in range(2)]


def before_wall(c):
    """A frontage on a wall, for a picture."""
    from streets.kit import Street
    s = Street(c.id, MINOR, "straight")
    s.fill(0, 0, 0, 15, 0, 15, "asphalt_road"); s.fill(4, 0, 0, 6, 0, 15, "sidewalk_paver")
    if not c.id.startswith(("front/lot", "front/ledge")): s.fill(1, 1, 0, 3, 6 if "bank" in c.id else 11, 15, "town_plaster_grey"); s.fill(1, 1, 0, 3, 6, 15, "weathered_concrete") if "bank" in c.id else None
    s.cells.update({(x + 4, y, z): l for (x, y, z), l in c.cells.items()})
    s.walked = False
    return s


def times(weight, name):
    """The street lists know no weights: a name stands in them as often as it should come."""
    return [name] * max(1, round(weight))


class Town:
    def __init__(self, places, quiet=False):
        self.pack, self.street, self.bad, self.quiet = X.Pack(), X.Palette(street=True), 0, quiet
        for c, l in GROUND.items(): self.street.fixed[c] = self.street.entry(c, l)
        self.places = places
        self.sides = {p.id: frontage.sides(p) for p in places}
        self.asked = Counter((frontage.kind_of(p), *k) for p in places for side in self.sides[p.id] for k in side if k)
        self.fronts_ = {}

    def front(self, p):
        """What the ground floors of a place say of the streets beside them: for each side of the world one comes out on, the frontages it may have there."""
        def of(q, lx, lz):
            out, (w, d) = [], p.lots if q % 2 == 0 else p.lots[::-1]
            for k in range(4):
                i, last = turned_xz(lx, lz, w, d, k)
                if last != (d if k % 2 == 0 else w) - 1: continue
                letter, got = B.turn_side(S, -k)[0], self.sides[p.id][(q + k) % 4][i]
                if hung := p.hung.get((SIDES[(q + k) % 4], i)): out.append({"key": f"wall_{letter}", "string": self.part(hung)})
                if got: out += [{"key": f"{width}_{letter}", "string": ",".join(self.frontages(frontage.kind_of(p), *got, width, p.fronts))} for width in frontage.VERSIONS]
            return out
        return of

    def frontages(self, kind, must, seen, trades, width, over):
        many = self.asked[kind, must, seen, trades]
        if width == "main": seen = frozenset()
        else: over = True
        key = kind, must, seen, trades, width, over
        if key not in self.fronts_:
            self.fronts_[key] = [self.strip(s) for s in frontage.of_house(kind, must, seen, trades, width, over, many)]
        return self.fronts_[key]

    def strip(self, s):
        r = check.Report(s.id)
        frontage.check(s, r)
        if r.errors: self.bad += len(r.errors); print("\n".join(r.lines()))
        return self.part(s)

    def streets(self):
        """The three widths. A version that fails the check, or is too full, stays out as long as its shape has another."""
        sets = {"minor": {}, "main": {}, "alley": {}}
        for key, shape, weight, s in roads.streets():
            r = check.street(s)
            if r.errors: self.bad += len(r.errors)
            if r.errors or r.heavy and not self.quiet: print("\n".join(r.lines()))
            if r.errors or r.heavy: continue
            sets[key].setdefault(shape, []).extend(times(weight, self.part(s, swept=True)))
        joins = [self.part(s) for s in connectors()]
        for key, road in (("minor", MINOR), ("main", MINOR), ("alley", ALLEY)):
            sets[key]["connector"] = joins
            sets[key]["stair"] = [self.part(s, swept=True) for s in steps(MAIN if key == "main" else road)]
            sets[key]["full"] = sets[key]["none"]
            lacks = {"straight", "end", "bend", "t", "none", "all"} - set(sets[key])
            if lacks: raise SystemExit(f"{key} roads have no {', '.join(sorted(lacks))}")
        for s in kit.all_lines(): self.part(s)
        return sets

    def part(self, s, y0=0, cut=False, swept=False):
        """A street canvas as a part with the characters of the style. The engine leaves the land standing where it is one block over the
        road: `swept` takes that layer away."""
        shaped = s.joined()
        cells = {k: Look([(1, shaped[k])], l.tag) if k in shaped and len(l.options) == 1 else l for k, l in s.cells.items()}
        slices = X.rows(cells, self.street, w=s.w, d=s.d, y0=y0, y1=max(y0 + 1, s.height))
        if cut: slices = [[r.replace(X.SPACE, X.NOTHING) for r in z] for z in slices]
        if swept: slices[1] = [r.replace(X.SPACE, X.NOTHING) for r in slices[1]]
        sort = lambda v: "boolean" if isinstance(v, bool) else "integer" if isinstance(v, int) else "char" if len(v) == 1 else "string"
        meta = [{"key": k, sort(v): v} for k, v in getattr(s, "meta", {}).items()]
        return self.pack.part(s.id, slices, palette=STREETS, meta=meta)

    def highways(self):
        # two of the piers may have come out alike, and then are one part
        kinds, piers = {}, {f"{X.NS}:{c.id}": self.part(c) for c in highway.piers()}
        for kind, weight, s in highway.decks():
            r = check.street(s)
            under = getattr(s, "below", None)
            if under: r.errors += check.street(highway.whole(s)).errors
            if r.errors: self.bad += len(r.errors); print("\n".join(r.lines())); continue
            if under: s.meta["under"] = self.part(under, y0=1, cut=True)
            s.meta["piers"] = piers[s.meta["piers"]]
            kinds.setdefault(kind, []).extend(times(weight, self.part(s, cut=True)))
        return kinds, next(iter(piers.values()))

    def buildings(self):
        """Each place in its four directions; for one chunk and for more, a list of (weight, id) for each belt."""
        palettes, made = {}, {}
        for p in self.places:
            if set(p.towns) - set(KINDS): raise SystemExit(f"{p.id}: there are no such lots as {', '.join(set(p.towns) - set(KINDS))}")
            made[p.id] = X.building(self.pack, p, palettes, p.group, fronts=self.front(p))
        single, several = [p for p in self.places if p.lots == (1, 1)], [p for p in self.places if p.lots != (1, 1)]
        one = {b: [(w, made[p.id]["south"]) for p in single if (w := shares(b, single)[p.id])] for b in BELTS}
        # the engine turns one only to a side where it takes the same lots
        more = {b: [v for p in several if (w := shares(b, several)[p.id]) for v in ([(w, made[p.id]["south"])] if p.lots[0] == p.lots[1] else [(w / 2, made[p.id][s]) for s in ("south", "east")])] for b in BELTS}
        self.tags(single, several, made)
        wild = [(p.wild, p.id, X.building(self.pack, outskirts.wild(p), palettes, p.group, wild=True)) for p in self.places if getattr(p, "wild", 0)]
        X.write_palettes(self.pack, palettes)
        self.worth(made, {name: ids for _, name, ids in wild})
        return one, more, wild

    def tags(self, single, several, made):
        """What the lots go by (`Lots` in apoc-city)."""
        ids = lambda places: {"values": sorted(v for p in places for v in made[p.id].values())}
        self.pack.add("../tags/lostcities/buildings", "wide_road", ids(p for p in single if one_of(p, WIDE)))
        self.pack.add("../tags/lostcities/multibuildings", "wide_road", ids(p for p in several if one_of(p, WIDE)))
        self.pack.add("../tags/lostcities/multibuildings", "in_rows", ids(p for p in several if one_of(p, ROWS)))
        for side, hand in ((W, "left"), (E, "right")): self.pack.add("../tags/lostcities/buildings", f"corner_{hand}", ids(p for p in single if p.corner == side))

    def worth(self, made, wild):
        """What there is to be had in some of the buildings, and in every lone one: to the raid mod that one stands in the wilds."""
        worth = lambda p, ids: {v: {"value": WORTH[p.group][0], "theme": f"apoc_raid:{WORTH[p.group][1]}"} for v in sorted(ids.values())}
        out = {}
        for p in self.places:
            if p.group in WORTH: out |= worth(p, made[p.id])
            if p.id in wild: out |= worth(p, wild[p.id]) if p.group in WORTH else {v: {"value": 1, "theme": "apoc_raid:civil"} for v in sorted(wild[p.id].values())}
        self.pack.add("../apoc_raid/loot_value", "towns", {"structures": out})

    def wayside(self, wild):
        """The lone buildings between the towns: at most one in a square of `areasize` chunks, on ground that is level enough."""
        earth = self.pack.part("wild/earth", [[self.street.char(look("dirt")) * 16] * 16], palette=STREETS)
        dry = {"excluding": ["#minecraft:is_ocean", "#minecraft:is_river", "#minecraft:is_beach"]}
        return {"areasize": 12, "chance": 0.5, "weightnone": 0, "list": [
            {"name": self.pack.add("scattered", name, {"buildings": sorted(made.values()), "supportpart": earth, "terrainheight": "average", "terrainfix": "repeatslice", "heightoffset": -1}),
             "weight": w, "maxheightdiff": 4, "biomes": dry} for w, name, made in wild]}

    def make(self):
        sets, (decks, piers) = self.streets(), self.highways()
        small = [self.part(s) for s in highway.bridges() if s.part == "small"]
        wide = [self.part(s) for s in highway.bridges() if s.part == "wide"]
        flight = self.part(roads.flight(), y0=1)
        for *_, c in frontage.families(): self.strip(c)
        bare = [(w, towns, self.part(s)) for w, towns, s in lots.lots()]
        one, more, wild = self.buildings()
        lone = {"scattered": self.wayside(wild)} if wild else {}
        pick = lambda items: [{"factor": round(float(w), 4), "value": v} for w, v in items]
        styles = []
        for kind, k in BELTS.items():
            here, wide_ones = one[kind], more[kind]
            if not here or not wide_ones: raise SystemExit(f"{kind} has no lots of one chunk, or none of several: the engine asks for both and breaks without")
            self.pack.add("citystyles", kind, {
                "style": f"{X.NS}:town",
                "generalblocks": {"ironbars": X.BARS, "glowstone": X.FILLER, "leaves": X.SPACE, "rubbledirt": X.RUBBLE},
                "buildingsettings": {"minfloors": 1, "maxfloors": 12, "mincellars": 0, "maxcellars": 0, "buildingchance": k["built"]},
                "streetblocks": {"border": X.BORDER, "wall": X.WALL, "street": X.STREET, "streetbase": X.STREET, "streetvariant": X.STREET, "width": 8,
                                 "frontchance": 0.0, "fountainchance": 0.0,
                                 "parts": sets["alley" if k.get("lanes") else "minor"], "largeparts": sets["main"], "tertiaryparts": sets["alley"]},
                "parkblocks": {"parkchance": 1.0, "parkborder": False, "parkelevation": False, "parkstreetthreshold": 99, "elevation": X.GRASS, "grass": X.GRASS},
                "corridorblocks": {"corridorchance": 0.0, "roof": X.FILLER, "glass": X.FILLER},
                "railblocks": {"railmain": X.FILLER},
                "sphereblocks": {"glass": X.FILLER, "border": X.FILLER, "inner": X.FILLER},
                "selectors": {
                    "buildings": pick(here),
                    "multibuildings": pick(wide_ones),
                    "bridges": pick([(1, v) for v in small]), "largebridges": pick([(1, v) for v in wide]),
                    "parks": pick([(w * fits(kind, towns), v) for w, towns, v in bare if fits(kind, towns)]),
                    "stairs": pick([(1, flight)]), "fronts": pick([(1, flight)]), "fountains": pick([(1, flight)]), "raildungeons": [],
                }})
            if kind in TOWNS: styles.append({"factor": float(TOWNS[kind]["often"]), "citystyle": f"{X.NS}:{kind}"})
        # The engine copies a style's palette for every chunk it plans, in the wilds too, and keeps it for minutes: it has only what the engine asks
        # for itself. The parts of the streets name the other, which is many hundred characters long.
        self.pack.add("palettes", "town", {"palette": list(self.street.fixed.values())})
        self.pack.add("palettes", "streets", self.street.data())
        self.pack.add("styles", "town", {"randompalettes": [[{"factor": 1.0, "palette": f"{X.NS}:town"}]]})
        self.pack.add("worldstyles", "town", {
            "outsidestyle": f"{X.NS}:town", "bridgesupport": X.PIER, "highwaysupport": X.PIER, "highwaysupportpart": piers,
            "settings": {"railwayavoidance": "ignore", "railpartheight6": 1},
            "multisettings": {"areasize": 10, "minimum": 2, "maximum": 8, "correctstylefactor": 0.8, "attempts": 60},
            "parts": {"highways": decks},
            "citybiomemultipliers": [{"multiplier": 0.0, "biomes": {"if_any": ["#minecraft:is_ocean"]}}, {"multiplier": 0.2, "biomes": {"if_any": ["#minecraft:is_river"]}}],
            **lone,
            "citystyles": styles})
        return self.pack, self.bad


def pack(places):
    return Town(places, quiet=True).make()
