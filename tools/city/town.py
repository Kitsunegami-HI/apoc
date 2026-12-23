"""What makes a town of the parts: which streets, fronts, lots and buildings, how often, in which kinds of town.

A kind of town is one `citystyle` of Lost Cities. A place says in `TOWNS` how often it comes in each; a kind no place wants is left out."""
import sys

from lib import blocks as B, check, export as X
from lib.canvas import Look, mix, look
from kits import outskirts
from streets import fronts, highway, lots, roads
from streets.kit import ALLEY, MINOR

# kind: how often such a town comes; what stands on a lot that got no house; how many houses put something out over the pavement
KINDS = {
    "shops": dict(often=5, built=.88, fronts=.6),       # a street of shops with dwellings over them
    "homes": dict(often=4, built=.8, fronts=.25),       # houses with gardens
    "centre": dict(often=2, built=.92, fronts=.5),      # offices, hotels, the station front
    # no town of its own but the ring round every one (cityStyleAlternative in apoc_town.json): works, yards and fields among the last houses
    "edge": dict(often=0, built=.8, fronts=0., borrows=("homes", .5)),
}


def share(kind, towns):
    """How often a place comes in a kind of town: what it says itself, or else a part of what it says of the kind this one borrows from."""
    other, part = KINDS[kind].get("borrows", (kind, 1))
    return towns[kind] if kind in towns else towns.get(other, 0) * part


def fits(kind, towns):
    """Whether what lies on the street or an open lot of these kinds of town belongs in this one."""
    return kind in towns or KINDS[kind].get("borrows", (kind,))[0] in towns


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


def street_parts():
    """Everything of the streets, for pictures and for the check: (road or group, shape or group, canvas)."""
    out = [(k, shape, s) for k, shape, _, s in roads.streets()]
    out += [("highway", kind, s) for kind, _, s in highway.decks()] + [("highway", "span", highway.whole(s)) for *_, s in highway.decks() if hasattr(s, "below")]
    out += [("other", "connector", s) for s in connectors()] + [("other", "steps", s) for s in steps(MINOR) + steps(ALLEY) + [roads.flight()]]
    out += [("other", "bridge", s) for s in highway.bridges()] + [("other", "lot", s) for _, _, s in lots.lots()]
    return out + [("front", "front", before_wall(c)) for _, _, c in fronts.fronts()]


def connectors(): return [roads.connector(MINOR, i) for i in range(2)]
def steps(kind): return [roads.slope(kind, i) for i in range(2)]


def before_wall(c):
    """A front on a wall, for a picture."""
    from streets.kit import Street
    s = Street(c.id, MINOR, "straight")
    s.fill(0, 0, 0, 15, 0, 15, "sidewalk_paver"); s.fill(0, 1, 0, 3, 14, 15, "town_plaster_grey"); s.paste(c, 4, 0, 0)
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
            sets[key]["stair"] = [self.part(s, swept=True) for s in steps(road)] if key != "main" else sets["minor"]["stair"]
            sets[key]["full"] = sets[key]["none"]
            lacks = {"straight", "end", "bend", "t", "none", "all"} - set(sets[key])
            if lacks: raise SystemExit(f"{key} roads have no {', '.join(sorted(lacks))}")
        return sets

    def part(self, s, y0=0, cut=False, swept=False):
        """A street canvas as a part with the characters of the style. The engine leaves the land standing where it is one block over the
        road: `swept` takes that layer away."""
        shaped = s.joined()
        cells = {k: Look([(1, shaped[k])], l.tag) if k in shaped and len(l.options) == 1 else l for k, l in s.cells.items()}
        slices = X.rows(cells, self.street, w=s.w, d=s.d, y0=y0, y1=s.height)
        if cut: slices = [[r.replace(X.SPACE, X.NOTHING) for r in z] for z in slices]
        if swept: slices[1] = [r.replace(X.SPACE, X.NOTHING) for r in slices[1]]
        sort = lambda v: "boolean" if isinstance(v, bool) else "integer" if isinstance(v, int) else "char" if len(v) == 1 else "string"
        meta = [{"key": k, sort(v): v} for k, v in getattr(s, "meta", {}).items()]
        return self.pack.part(s.id, slices, meta=meta)

    def highways(self):
        kinds = {}
        for kind, weight, s in highway.decks():
            r = check.street(s)
            under = getattr(s, "below", None)
            if under: r.errors += check.street(highway.whole(s)).errors
            if r.errors: self.bad += len(r.errors); print("\n".join(r.lines())); continue
            if under: s.meta["under"] = self.part(under, y0=1, cut=True)
            kinds.setdefault(kind, []).extend(times(weight, self.part(s, cut=True)))
        c = highway.piers(); c.id = "highway/piers"
        return kinds, self.part(c)

    def buildings(self):
        """Each place in its four directions; a list of (kind of town, weight, id) for one chunk and for more."""
        one, more, palettes = [], [], {}
        for p in self.places:
            made = X.building(self.pack, p, palettes, p.group)
            for kind in p.towns:
                if kind not in KINDS: raise SystemExit(f"{p.id}: there is no kind of town {kind}")
            for kind in KINDS:
                w = share(kind, p.towns)
                if not w: continue
                if p.lots == (1, 1): one.append((kind, w, made["south"]))
                elif p.lots[0] == p.lots[1]: more.append((kind, w, made["south"]))
                else: more += [(kind, w / 2, made[s]) for s in ("south", "east")]       # the engine turns one only to a side where it takes the same lots
        wild = [(p.wild, p.id, X.building(self.pack, outskirts.wild(p), palettes, p.group, wild=True)) for p in self.places if getattr(p, "wild", 0)]
        X.write_palettes(self.pack, palettes)
        return one, more, wild

    def wayside(self, wild):
        """The lone buildings between the towns: at most one in a square of `areasize` chunks, on ground that is level enough."""
        earth = self.pack.part("wild/earth", [[self.street.char(look("dirt")) * 16] * 16])
        dry = {"excluding": ["#minecraft:is_ocean", "#minecraft:is_river", "#minecraft:is_beach"]}
        return {"areasize": 12, "chance": 0.5, "weightnone": 0, "list": [
            {"name": self.pack.add("scattered", name, {"buildings": sorted(made.values()), "supportpart": earth, "terrainheight": "average", "terrainfix": "repeatslice", "heightoffset": -1}),
             "weight": w, "maxheightdiff": 4, "biomes": dry} for w, name, made in wild]}

    def make(self):
        sets, (decks, piers) = self.streets(), self.highways()
        small = [self.part(s) for s in highway.bridges() if s.part == "small"]
        wide = [self.part(s) for s in highway.bridges() if s.part == "wide"]
        flight = self.part(roads.flight(), y0=1)
        out = [(w, towns, self.part(c, y0=1)) for w, towns, c in fronts.fronts()]
        bare = [(w, towns, self.part(s)) for w, towns, s in lots.lots()]
        one, more, wild = self.buildings()
        lone = {"scattered": self.wayside(wild)} if wild else {}
        pick = lambda items: [{"factor": round(float(w), 4), "value": v} for w, v in items]
        styles = []
        for kind, k in KINDS.items():
            here = [(w, v) for t, w, v in one if t == kind]
            if not here: continue
            wide_ones = [(w, v) for t, w, v in more if t == kind]
            if not wide_ones:       # the engine asks every kind of town for one of several lots and breaks without: one of one lot
                wide_ones = [(1, self.pack.add("multibuildings", f"single/{kind}", {"dimx": 1, "dimz": 1, "buildings": [[max(here)[1]]]}))]
            self.pack.add("citystyles", kind, {
                "style": f"{X.NS}:town",
                "generalblocks": {"ironbars": X.BARS, "glowstone": X.FILLER, "leaves": X.SPACE, "rubbledirt": X.RUBBLE},
                "buildingsettings": {"minfloors": 1, "maxfloors": 12, "mincellars": 0, "maxcellars": 0, "buildingchance": k["built"]},
                "streetblocks": {"border": X.BORDER, "wall": X.WALL, "street": X.STREET, "streetbase": X.STREET, "streetvariant": X.STREET, "width": 8,
                                 "frontchance": k["fronts"], "fountainchance": 0.0,
                                 "parts": sets["minor"], "largeparts": sets["main"], "tertiaryparts": sets["alley"]},
                "parkblocks": {"parkchance": 1.0, "parkborder": False, "parkelevation": False, "parkstreetthreshold": 99, "elevation": X.GRASS, "grass": X.GRASS},
                "corridorblocks": {"corridorchance": 0.0, "roof": X.FILLER, "glass": X.FILLER},
                "railblocks": {"railmain": X.FILLER},
                "sphereblocks": {"glass": X.FILLER, "border": X.FILLER, "inner": X.FILLER},
                "selectors": {
                    "buildings": pick(here),
                    "multibuildings": pick(wide_ones),
                    "bridges": pick([(1, v) for v in small]), "largebridges": pick([(1, v) for v in wide]),
                    "fronts": pick([(w, v) for w, towns, v in out if fits(kind, towns)]),
                    "parks": pick([(w, v) for w, towns, v in bare if fits(kind, towns)]),
                    "stairs": pick([(1, flight)]), "fountains": pick([(1, flight)]), "raildungeons": [],
                }})
            if k["often"]: styles.append({"factor": float(k["often"]), "citystyle": f"{X.NS}:{kind}"})
        self.pack.add("palettes", "streets", self.street.data())
        self.pack.add("styles", "town", {"randompalettes": [[{"factor": 1.0, "palette": f"{X.NS}:streets"}]]})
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
