"""Where a crow puts its feet on apoc-facility's signs, poles, gates and wrecks: taken from the drawn models, because a block's shape
(what one bumps into) may end a few pixels over or under what one sees, and says nothing of a wire.

    python tools/mobs/crow_footholds.py

Reads the block tag #apoc_mobs:crow_perch and the models of apoc-facility, writes one file for each block of it to
apoc-mobs/src/main/resources/data/apoc_mobs/apoc_mobs/crow_foothold/. Run it again after one of those blocks is redrawn or the tag has
grown; what it wrote is not edited by hand. Blocks whose state is put together of several models (branches, nets) get no file: there the
shape is taken. No packages needed.
"""
import json, math, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "apoc-facility/src/main/resources/assets/apoc_facility"
DATA = ROOT / "apoc-mobs/src/main/resources/data/apoc_mobs"
OUT = DATA / "apoc_mobs/crow_foothold"
STEP, N = 0.5, 33                                                       # samples over the block's 16 x 16 sixteenths
LEAST = 8                                                               # a ledge has so many samples (two square sixteenths), a bolt has less
WIRES = ((-12, 14.95, 17, .3), (-3.5, 14.95, 20, .3), (19.5, 14.95, 22, .3), (28, 14.95, 16, .3))      # tools/art, street.py: x, height at a pole, sag, radius
CUSP = 4.4


def load(path): return json.loads(path.read_text(encoding="utf-8"))


def model(ref, seen={}):
    if ref not in seen:
        path = ASSETS / f"models/{ref.split(':')[-1]}.json"
        m = load(path) if ref.startswith("apoc_facility:") and path.exists() else {}
        if m and not any(k in m for k in ("elements", "parts", "quads")) and "parent" in m: m = {**model(m["parent"]), **m}
        seen[ref] = m
    return seen[ref]


def turned(p, rotation):
    o, a = rotation["origin"], math.radians(rotation["angle"])
    x, y, z = (p[i] - o[i] for i in range(3))
    c, s = math.cos(a), math.sin(a)
    if rotation["axis"] == "x": y, z = y * c - z * s, y * s + z * c
    elif rotation["axis"] == "y": x, z = x * c + z * s, -x * s + z * c
    else: x, y = x * c - y * s, x * s + y * c
    return [x + o[0], y + o[1], z + o[2]]


def faces(m):
    """Every face of the model as three or four corners; of its parts those shown with nothing of its kind above it."""
    def boxes(elements):
        for e in elements:
            a, b = e["from"], e["to"]
            c = [[(a, b)[i][0], (a, b)[j][1], (a, b)[k][2]] for i in (0, 1) for j in (0, 1) for k in (0, 1)]
            if "axis" in e.get("rotation", {}): c = [turned(p, e["rotation"]) for p in c]
            for f in ((0, 1, 3, 2), (4, 5, 7, 6), (0, 1, 5, 4), (2, 3, 7, 6), (0, 2, 6, 4), (1, 3, 7, 5)): yield [c[i] for i in f]
    for part in [m] + [p for p in m.get("parts", []) if p.get("when", {}).get("up") is not True]:
        yield from boxes(part.get("elements", []))
        for q in part.get("quads", []):
            if q.get("cullface") != "down": yield [p[:3] for p in q["points"]]     # what closes a thing from below is nothing to stand on


def heights(m):
    """The highest there is over each sample; None where there is nothing."""
    out = [[None] * N for _ in range(N)]
    for f in faces(m):
        for t in ([f[0], f[1], f[2]], [f[0], f[2], f[-1]]):
            (ax, ay, az), (bx, by, bz), (cx, cy, cz) = t
            d = (bz - cz) * (ax - cx) + (cx - bx) * (az - cz)
            x0, x1 = (max(0, math.ceil((min(ax, bx, cx) - .26) / STEP)), min(N - 1, math.floor((max(ax, bx, cx) + .26) / STEP)))
            z0, z1 = (max(0, math.ceil((min(az, bz, cz) - .26) / STEP)), min(N - 1, math.floor((max(az, bz, cz) + .26) / STEP)))
            for i in range(x0, x1 + 1):
                for k in range(z0, z1 + 1):
                    x, z = i * STEP, k * STEP
                    if abs(d) < 1e-6: y = max(ay, by, cy)               # seen from above it is a line
                    else:
                        u = ((bz - cz) * (x - cx) + (cx - bx) * (z - cz)) / d
                        v = ((cz - az) * (x - cx) + (ax - cx) * (z - cz)) / d
                        if u < -.1 or v < -.1 or u + v > 1.1: continue
                        u, v = min(1, max(0, u)), min(1, max(0, v))
                        y = u * ay + v * by + (1 - u - v) * cy
                    if out[i][k] is None or y > out[i][k]: out[i][k] = y
    return out


def ledge(m):
    """The highest place with room for two feet, by its middle: (foot, the way it runs or None); None if there is none in this block."""
    h = heights(m)
    cells = [(h[i][k], i, k) for i in range(2, N - 2) for k in range(2, N - 2) if h[i][k] is not None]
    for y in sorted({round(c[0], 1) for c in cells}, reverse=True):
        on = [c for c in cells if y - .6 <= c[0] <= y + .05]
        if len(on) < LEAST: continue
        mx, mz = sum(c[1] for c in on) / len(on), sum(c[2] for c in on) / len(on)
        _, i, k = min(on, key=lambda c: (c[1] - mx) ** 2 + (c[2] - mz) ** 2)
        top = max(c[0] for c in on if abs(c[1] - i) <= 1 and abs(c[2] - k) <= 1)
        # How far the ledge goes on from there each way.
        def run(di, dk):
            n = 0
            while any(abs(c[1] - i - di * (n + 1)) + abs(c[2] - k - dk * (n + 1)) == 0 for c in on): n += 1
            return n
        wide, deep = (run(1, 0) + run(-1, 0) + 1) * STEP, (run(0, 1) + run(0, -1) + 1) * STEP
        along = None if min(wide, deep) > 7 or max(wide, deep) < 1.3 * min(wide, deep) else "x" if wide > deep else "z"
        return [i * STEP, round(top, 2), k * STEP], along
    return None


def states(block):
    """(properties that count, ledge) of every state that faces north, stands upright and holds no water."""
    variants = load(ASSETS / f"blockstates/{block}.json").get("variants")
    if variants is None: return None
    out = []
    for key, v in variants.items():
        when = dict(p.split("=") for p in key.split(",") if "=" in p)
        if when.pop("facing", "north") != "north" or when.get("axis", "y") != "y" or when.pop("waterlogged", "false") != "false": continue
        found = ledge(model((v[0] if isinstance(v, list) else v)["model"]))
        out.append((when, found))
    # Leave out what makes no difference: a car's paint, a sign's writing.
    for p in sorted({p for when, _ in out for p in when}):
        by = {}
        for when, found in out: by.setdefault(tuple(sorted((k, w) for k, w in when.items() if k != p)), []).append(found)
        if all(all(f == fs[0] for f in fs) for fs in by.values()): out = [(dict(k), fs[0]) for k, fs in by.items()]
    return [(when, found) for when, found in out if found]


def number(v): return f"{v:g}"


def write(block, spots, mirrored=False):
    rows = []
    for when, along, feet in spots:
        fields = []
        if when: fields.append('"when": {' + ", ".join(f'"{k}": "{v}"' for k, v in when.items()) + "}")
        if along: fields.append(f'"along": "{along}"')
        lists = ["[" + ", ".join("[" + ", ".join(map(number, f)) + "]" for f in row) + "]" for row in feet]
        fields.append('"feet": [' + (",\n      ".join(lists) if len(lists) > 1 else lists[0]) + "]")
        rows.append("    {" + ", ".join(fields) + "}")
    text = '{\n  "block": "apoc_facility:' + block + '",\n' + ('  "mirrored": true,\n' if mirrored else "") + '  "spots": [\n' + ",\n".join(rows) + "\n  ]\n}\n"
    json.loads(text)
    (OUT / f"{block}.json").write_text(text, encoding="utf-8", newline="\n")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.json"): old.unlink()
    hang = lambda top, sag, z: top - 4 * sag * ((z - CUSP) % 256 / 256) * (1 - (z - CUSP) % 256 / 256)
    by_hand = {
        # The wires hang in a bow from pole to pole, sixteen blocks; one foothold in each block on each of the four.
        "overhead_wires": ([({}, "z", [[[x, round(hang(top, sag, n * 16 + 8) + r * .85, 2), 8] for x, top, sag, r in WIRES] for n in range(16)])], True),
        # On the crossarm, between the insulators.
        "utility_pole_arms": ([({}, "x", [[[-8, 12.2, 4.4], [2, 12.2, 4.4], [14.5, 12.2, 4.4], [24, 12.2, 4.4]]])], True),
        "service_drop": ([({}, "z", [[[8, 10.15, 4], [8, 10.15, 12]]])], False),
    }
    none = []
    for v in load(DATA / "tags/block/crow_perch.json")["values"]:
        if not isinstance(v, dict): continue
        block = v["id"].split(":")[1]
        if block in by_hand:
            write(block, *by_hand[block])
            continue
        found = states(block)
        if not found: none.append(block + (" (several models)" if found is None else " (no ledge)"))
        else: write(block, [(when, along, [[foot]]) for when, (foot, along) in found])
    print("by their shape:", ", ".join(none) or "-")


if __name__ == "__main__": sys.exit(main())
