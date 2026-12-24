"""How many faces a chunk of the land has, by the blocks they are of: what a graphics card draws of it, about.

    uv run --project tools/art python tools/land/faces.py <folder of a save> <name>=<x>,<z> [...]

Counts the 13 by 13 chunks round each place, as {@code LandScenes} makes them ({@code apoc-land/run/saves}; its log says where each
look is). Only blocks of apoc-facility: the game's own ground hardly shows. No look is to have more than 8,500 on average, buildings
and all. Run it with the game shut."""
import io, json, re, struct, sys, zlib
from collections import Counter
from functools import cache
from pathlib import Path

import numpy as np

ASSETS = Path(__file__).resolve().parents[2] / "apoc-facility/src/main/resources/assets/apoc_facility"
ROUND, LOW, HIGH = 6, 32, 176
WAYS = {"north": (0, 0, -1), "east": (1, 0, 0), "south": (0, 0, 1), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
TURN = ["north", "east", "south", "west"]
FULL = re.compile(r"minecraft:.*(stone|dirt|deepslate|granite|diorite|andesite|tuff|gravel|_ore|sand|terracotta|calcite|grass_block)$|apoc_facility:(town_soil|town_turf|burnt_soil|ash_ground|cracked_mud|moss_ground|flagstone_path|slip_earth|rough_rock)$")


def tag(f, t):
    """One value of a save's own format."""
    r = f.read
    if t in (1, 2, 3, 4, 5, 6): n = (1, 2, 4, 8, 4, 8)[t - 1]; return struct.unpack(">" + "bhiqfd"[t - 1], r(n))[0]
    if t == 7: return r(tag(f, 3))
    if t == 8: return r(struct.unpack(">H", r(2))[0]).decode("utf8", "replace")
    if t == 9: of = r(1)[0]; return [tag(f, of) for _ in range(tag(f, 3))]
    if t == 10:
        out = {}
        while of := r(1)[0]: name = tag(f, 8); out[name] = tag(f, of)
        return out
    return np.frombuffer(r(tag(f, 3) * (4 if t == 11 else 8)), ">i4" if t == 11 else ">u8")


def blocks(save: Path, x: int, z: int):
    """The states round a place as numbers, and what each number is: (name, {property: value})."""
    known, table, side = {("minecraft:air", ()): 0}, [("minecraft:air", {})], 2 * ROUND + 1
    out, regions = np.zeros((16 * side, HIGH - LOW, 16 * side), np.int32), {}
    for i in range(side):
        for k in range(side):
            cx, cz = (x >> 4) - ROUND + i, (z >> 4) - ROUND + k
            at = cx >> 5, cz >> 5
            if at not in regions: regions[at] = (save / f"region/r.{at[0]}.{at[1]}.mca").read_bytes()
            b, head = regions[at], 4 * ((cx & 31) + (cz & 31) * 32)
            off = int.from_bytes(b[head:head + 3], "big") * 4096
            assert off, f"chunk {cx}, {cz} was not made"
            f = io.BytesIO(zlib.decompress(b[off + 5:off + 4 + int.from_bytes(b[off:off + 4], "big")])); f.read(1); tag(f, 8)
            for s in tag(f, 10)["sections"]:
                y = s["Y"] * 16 - LOW
                if y < 0 or y >= HIGH - LOW or "block_states" not in s: continue
                ids = []
                for e in s["block_states"]["palette"]:
                    key = e["Name"], tuple(sorted(e.get("Properties", {}).items()))
                    if key not in known: known[key] = len(table); table.append((key[0], dict(key[1])))
                    ids.append(known[key])
                data = s["block_states"].get("data")
                if data is None: out[16 * i:16 * i + 16, y:y + 16, 16 * k:16 * k + 16] = ids[0]; continue
                bits = max(4, (len(ids) - 1).bit_length()); per = 64 // bits; d = data.astype(np.uint64); all_ = np.zeros(len(d) * per, np.int32)
                for n in range(per): all_[n::per] = (d >> np.uint64(n * bits)) & np.uint64((1 << bits) - 1)
                out[16 * i:16 * i + 16, y:y + 16, 16 * k:16 * k + 16] = np.array(ids)[all_[:4096]].reshape(16, 16, 16).transpose(2, 0, 1)
    return out, table


@cache
def model(name: str) -> dict:
    """A model with what its parents have, those of ours."""
    path = ASSETS / f"models/{name.split(':')[-1]}.json"
    if not path.exists(): return {}
    its = json.loads(path.read_text(encoding="utf8")); parent = its.get("parent", "")
    return {**(model(parent) if parent.startswith("apoc_facility:") else {}), **its}


def fits(when: dict, props: dict) -> bool:
    if "OR" in when: return any(fits(w, props) for w in when["OR"])
    if "AND" in when: return all(fits(w, props) for w in when["AND"])
    return all(props.get(k) in str(v).split("|") for k, v in when.items())


def models(name: str, props: dict) -> list[tuple[str, int, float]]:
    """Which models a state is drawn with, by how many quarters each is turned, and how often it is this one of those to choose from."""
    state = json.loads((ASSETS / f"blockstates/{name}.json").read_text(encoding="utf8"))
    if "multipart" in state: of = [p["apply"] for p in state["multipart"] if fits(p.get("when", {}), props)]
    else: of = [v for k, v in state["variants"].items() if all(props.get(p.split("=")[0]) == p.split("=")[1] for p in k.split(",") if p)][:1]
    out = Counter()
    for v in of:
        choice = v if isinstance(v, list) else [v]
        for m in choice: out[m["model"], m.get("y", 0) // 90] += m.get("weight", 1) / sum(c.get("weight", 1) for c in choice)
    return [(*k, n) for k, n in out.items()]


def beside(a, way: str):
    """What lies on that side of each cell; its own at the edge."""
    d, out, here, there = WAYS[way], a.copy(), [slice(None)] * 3, [slice(None)] * 3
    for i, v in enumerate(d):
        if v: here[i], there[i] = (slice(None, -1), slice(1, None)) if v > 0 else (slice(1, None), slice(None, -1))
    out[tuple(here)] = a[tuple(there)]
    return out


def count(b, table) -> Counter:
    """Faces by block, in all."""
    full = np.array([bool(FULL.match(n)) for n, _ in table])[b]
    kinds = {n: i for i, n in enumerate(sorted({n for n, _ in table}))}
    kind = np.array([kinds[n] for n, _ in table])[b]
    free, near = {w: ~beside(full, w) for w in WAYS}, {w: beside(kind, w) for w in WAYS}
    faces = Counter()
    for i, (name, props) in enumerate(table):
        here = np.nonzero(b == i)
        if not name.startswith("apoc_facility:") or not len(here[0]): continue
        is_free, is_like = {w: a[here] for w, a in free.items()}, {w: a[here] == kinds[name] for w, a in near.items()}
        for path, turn, share in models(name.split(":")[1], props):
            m = model(path)
            to = lambda way: TURN[(TURN.index(way) + turn) % 4] if way in TURN else way

            def own(part: dict, where) -> int:
                """Those a neighbour's full cube hides are left out; the others the game draws wherever the block is."""
                culls = [q.get("cullface") for q in part.get("quads", [])] + [f.get("cullface") for e in part.get("elements", []) for f in e["faces"].values()]
                return sum(int((where & is_free[to(c)]).sum() if c else where.sum()) for c in culls)
            everywhere = np.ones(len(here[0]), bool)
            faces[name] += share * own(m, everywhere)
            for part in m.get("parts", []):
                where = everywhere
                for way, like in part.get("when", {}).items(): where = where & (is_like[to(way)] == like)
                faces[name] += share * own(part, where) / part.get("every", ["x", 1, 0])[1]
    return faces


def main() -> None:
    save, places = Path(sys.argv[1]), sys.argv[2:]
    for place in places:
        name, at = place.split("="); x, z = map(int, at.split(","))
        faces, chunks = count(*blocks(save, x, z)), (2 * ROUND + 1) ** 2
        print(f"{name}: {sum(faces.values()) / chunks:.0f} faces a chunk: " + ", ".join(f"{k.split(':')[1]} {v / chunks:.0f}" for k, v in faces.most_common(14)))


if __name__ == "__main__": main()
