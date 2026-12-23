"""Turns canvases into Lost Cities data: palettes, parts, buildings, multibuildings. Everything is named apoc_city:…"""
import json, os
from . import blocks as B
from .canvas import STOREY, Look

NS = "apoc_city"
OUT = f"{B.ROOT}/apoc-city/src/main/resources/data/{NS}/lostcities"
KINDS = ("parts", "palettes", "styles", "buildings", "multibuildings", "citystyles", "worldstyles", "variants", "scattered", "stuff", "../tags/lostcities/buildings", "../tags/lostcities/multibuildings",
         "../apoc_raid/loot_value")      # the last ones lie beside the folder of all the others

# Characters the engine asks for by name. They live in the style's palette and no place may use them.
SPACE, FILLER, BORDER, WALL, STREET, GRASS, RUBBLE, BARS, PIER, NOTHING = " ", "#", "%", "|", "=", "~", "}", "!", "$", "@"
RESERVED = set(" #%|=~}!$@\"\\")
_PLACE = [chr(c) for c in range(0x21, 0x7F) if chr(c) not in RESERVED] + [chr(c) for c in range(0xA1, 0x100) if c != 0xAD] \
    + [chr(c) for c in range(0x1E00, 0x1F00)] + [chr(c) for c in range(0xAC00, 0xD7A0)]
_STREET = [chr(c) for c in range(0x100, 0x250)] + [chr(c) for c in range(0x3B1, 0x3CA)] + [chr(c) for c in range(0x400, 0x483)] \
    + [chr(c) for c in range(0x48A, 0x530)] + [chr(c) for c in range(0x4E00, 0x9000)]


class Palette:
    """Gives each look a character, in the order they come."""

    def __init__(self, street=False):
        self.pool = _STREET if street else _PLACE
        self.chars = {}
        self.fixed = {}

    def char(self, look):
        if look is None: return SPACE
        if look not in self.chars: self.chars[look] = self.pool[len(self.chars)]
        return self.chars[look]

    def entry(self, char, look):
        e = {"char": char}
        if len(look.options) == 1:
            e["block"] = look.options[0][1]
        else:
            total, left, blocks = sum(w for w, _ in look.options), 128, []
            for w, s in look.options[:-1]:
                n = min(left - 1, max(1, round(128 * w / total)))
                left -= n
                blocks.append({"random": n, "block": s})
            blocks.append({"random": 1000, "block": look.options[-1][1]})
            e["blocks"] = blocks
        if look.tag: e["tag"] = json.loads(look.tag)
        return e

    def data(self):
        return {"palette": [e for e in self.fixed.values()] + [self.entry(c, l) for l, c in self.chars.items()]}


def rows(cells, palette, w=16, d=16, y0=0, y1=None, x0=0, z0=0):
    """The slices of a part: for each layer 16 strings, one a row of z."""
    return [["".join(palette.char(cells.get((x0 + x, y, z0 + z))) for x in range(w)) for z in range(d)] for y in range(y0, y1)]


def turned(canvas, quarter):
    """The cells of a canvas after quarter turns, with its new size. Shapes of stairs and fences go with them."""
    from .canvas import turned_xz
    joined = canvas.joined()
    out = {}
    for (x, y, z), l in canvas.cells.items():
        nx, nz = turned_xz(x, z, canvas.w, canvas.d, quarter)
        if len(l.options) == 1 and (x, y, z) in joined: l = Look([(1, joined[x, y, z])], l.tag)
        out[nx, y, nz] = l.turned(quarter)
    return out, (canvas.w, canvas.d) if quarter % 2 == 0 else (canvas.d, canvas.w)


class Pack:
    """All the files, held until they are written together."""

    def __init__(self):
        self.files = {}
        self._parts = {}

    def add(self, kind, name, data):
        if (kind, name) in self.files: raise ValueError(f"two {kind} are called {name}")
        self.files[kind, name] = data
        return f"{NS}:{name}"

    def part(self, name, slices, palette=None, meta=None):
        """A part; one that is the same as an earlier one gives that one's name back."""
        data = {"xsize": len(slices[0][0]), "zsize": len(slices[0])}
        if palette: data["refpalette"] = palette
        if meta: data["meta"] = meta
        data["slices"] = slices
        key = json.dumps(data, ensure_ascii=False)
        if key not in self._parts: self._parts[key] = self.add("parts", name, data)
        return self._parts[key]

    def text(self, kind, data):
        if kind != "parts": return json.dumps(data, ensure_ascii=False, indent=1) + "\n"
        head = {k: v for k, v in data.items() if k != "slices"}
        lines = ["  [" + ", ".join(json.dumps(r, ensure_ascii=False) for r in s) + "]" for s in data["slices"]]
        return "{" + json.dumps(head, ensure_ascii=False)[1:-1] + ',\n "slices": [\n' + ",\n".join(lines) + "\n ]}\n"

    def write(self, out=OUT):
        """Writes what changed and removes what is no longer made. Test data in gametest/ folders is not ours to touch."""
        lacks = {(name, one) for (kind, name), data in self.files.items() if kind == "parts" for m in data.get("meta", ()) for one in str(m.get("string", "")).split(",")
                 if one.startswith(f"{NS}:") and ("parts", one[len(NS) + 1:]) not in self.files}
        if lacks: raise SystemExit("parts name others that are not there: " + ", ".join(f"{a} {b}" for a, b in sorted(lacks)))
        out = out.replace("\\", "/")
        at = lambda kind: os.path.normpath(f"{out}/{kind}").replace("\\", "/")
        want = {f"{at(kind)}/{name}.json": self.text(kind, data) for (kind, name), data in self.files.items()}
        new = gone = 0
        for path, text in want.items():
            if os.path.exists(path) and open(path, encoding="utf-8").read() == text: continue        # whatever ends its lines
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path + ".new", "w", encoding="utf-8", newline="\n") as f: f.write(text)
            os.replace(path + ".new", path)
            new += 1
        have = {p.replace("\\", "/") for k in KINDS for r, _, fs in os.walk(at(k)) for p in (os.path.join(r, f) for f in fs) if p.endswith(".json")}
        for path in sorted(have - set(want)):
            if "/gametest/" in path: continue
            os.remove(path); gone += 1
        for k in KINDS:
            for r, ds, fs in os.walk(at(k), topdown=False):
                if not os.listdir(r): os.rmdir(r)
        return new, gone, len(want)


def air_part(pack):
    """The part over every roof: nothing."""
    return pack.part("air", [[SPACE * 16] * 16])


def building(pack, place, palettes, group, wild=False, fronts=None):
    """A place in its four directions. Gives the (id, size) of each: single buildings, or multibuildings for several lots.

    The engine adds a part of its own above the last floor, and where it breaks a building's top off it breaks all above the
    last floor. So each building claims one empty storey more than it has, and what is broken off is air: ruins are drawn, not diced.

    `fronts`: gives what the ground floor of a lot is to say of itself: what stands before it in the streets (see `streets/frontage.py`).

    `wild`: for the open country, where there is no level ground: all that is empty in it is cut free. There the engine asks each part
    for its palette, not the building."""
    made, whole = {}, f"wild/{place.id}" if wild else place.id
    floors = (place.height + STOREY - 1) // STOREY + 1
    top = air_part(pack)
    for q, side in enumerate(("south", "west", "north", "east")):
        cells, (w, d) = turned(place, q)
        pal = palettes.setdefault((group, side), Palette())
        name = f"{group}_{side}"
        lots = {}
        for lx in range(w // 16):
            for lz in range(d // 16):
                parts = []
                for f in range(floors):
                    s = rows(cells, pal, y0=f * STOREY, y1=(f + 1) * STOREY, x0=16 * lx, z0=16 * lz)
                    if wild: s = [[r.replace(SPACE, NOTHING) for r in z] for z in s]
                    while len(s) > 1 and all(r.strip() == "" for r in s[-1]): s.pop()
                    spot = f"/{lx}{lz}" if place.lots != (1, 1) else ""
                    empty = all(r.strip() == "" for r in s[0]) and len(s) == 1
                    meta = fronts(q, lx, lz) or None if fronts and not f else None
                    parts.append({"floor": f, "part": top if empty else pack.part(f"{whole}/{side}{spot}_{f}", s, palette=f"{NS}:{name}" if wild else None, meta=meta)})
                data = {"refpalette": f"{NS}:{name}", "filler": FILLER, "rubble": RUBBLE, "minfloors": floors, "maxfloors": floors,
                        "mincellars": 0, "maxcellars": 0, "overrideFloors": True, "allowDoors": False, "allowFillers": False,
                        "parts": [{"top": True, "part": top}] + parts}
                bid = f"{whole}_{side}" if place.lots == (1, 1) else f"{whole}_{side}/lot_{lx}{lz}"
                lots[lx, lz] = pack.add("buildings", bid, data)
        if place.lots == (1, 1):
            made[side] = lots[0, 0]
        else:
            made[side] = pack.add("multibuildings", f"{whole}_{side}", {"dimx": w // 16, "dimz": d // 16,
                "buildings": [[lots[x, z] for z in range(d // 16)] for x in range(w // 16)]})
    return made


def write_palettes(pack, palettes):
    for (group, side), p in palettes.items(): pack.add("palettes", f"{group}_{side}", p.data())
