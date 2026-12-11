"""Writes what apoc-raid has of apoc-guns' magazines: how they are made, what they are worth, and where they are found.

    python -I -X utf8 tools/recipes/magazines.py PACK...

Each PACK is a gun pack's zip, or TaCZ's own jar, which is read as data and never unpacked or run. Which magazines their
guns take, and how many rounds go in one, is worked out as apoc-guns does (dev.apoc.guns.magazine.Capacities) from them
all, so give all there are to be. Where one is found goes by where the guns that take it are: apoc-raid's lists of guns
found, loot_pool/tacz/*_guns.json. Whatever this wrote before is written over.
"""

import argparse
import csv
import json
import re
import shutil
import sys
import zipfile
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
from gun_recipes import BIGGEST, ELSEWHERE, PART, ROOT, STEP, prices, read_json

DATA = ROOT / "apoc-raid" / "src" / "main" / "resources" / "data" / "apoc_raid"
FEED = ROOT / "apoc-guns" / "src" / "main" / "resources" / "data" / "apoc_guns" / "apoc_guns" / "feed"
ROUNDS = ROOT / "docs" / "价值表" / "TaCZ.csv"
CONDITIONS = [{"type": "neoforge:mod_loaded", "modid": "apoc_guns"}]

# ---- the rules ------------------------------------------------------------------------------------------------------

SIZES = ("standard", "extended", "drum")
# One is made on a crafting table, of a round of its calibre, to fit it to, and of these. Kinds of magazine of one calibre
# are told apart by how much iron goes into them, so two that share one must not want the same.
IRON = {"pistol": 1, "smg": 2, "rifle": 2, "dmr": 3, "sniper": 3, "shotgun": 3, "mg": 4}
PARTS = {
    "standard": [("apoc_raid:screw_tin", 1)],
    "extended": [("apoc_raid:screw_tin", 1), ("apoc_raid:gun_oil", 1), ("apoc_raid:tool_set", 1)],
    "drum": [("apoc_raid:screw_tin", 1), ("apoc_raid:gun_oil", 1), ("apoc_raid:tool_set", 2)],
}
# How likely one is to be found, next to the other things of a sort, for each gun found there that takes it. Among weapons
# less so: one is cheap, and any there are leave less to buy guns with.
WEIGHT = {"ammo": 1.5, "weapon": 0.4}
TIMES = {"standard": 1, "extended": 0.3, "drum": 0.1}

# ---- the guns -------------------------------------------------------------------------------------------------------

NAME = re.compile(rf"(?:^|/)data/({PART})/(index|data)/guns/({PART}(?:/{PART})*)\.json$")
ID = re.compile(rf"{PART}:{PART}(?:/{PART})*")


def read_guns(packs):
    """The guns there are, and what their packs say of them, by id."""
    index, data = {}, {}
    for path in packs:
        with zipfile.ZipFile(path) as pack:
            for entry in sorted(pack.namelist(), key=lambda n: "compat_1_21_1/" in n):
                m = NAME.search(entry)
                if not m or ELSEWHERE.search(entry) or pack.getinfo(entry).file_size > BIGGEST:
                    continue
                (index if m[2] == "index" else data)[f"{m[1]}:{m[3]}"] = read_json(pack.read(entry).decode("utf-8-sig"))
    return {gun: (of["type"], data[of["data"]]) for gun, of in index.items() if of.get("data") in data}


def middle(numbers):
    return sorted(numbers)[len(numbers) // 2]


def families(guns):
    """By calibre and kind: the guns that take one another's magazines, and how many rounds each size holds, those there are."""
    said = [json.loads(file.read_text(encoding="utf-8")) for file in sorted(FEED.glob("*.json"))]
    found = {}
    for gun, (kind, data) in sorted(guns.items()):
        rounds, extended, reload = data.get("ammo_amount", 0), data.get("extended_mag_ammo_amount") or [], data.get("reload", {})
        fed = reload.get("type", "magazine") == "magazine" and not reload.get("infinite", False)
        takes = fed and "loop" not in (data.get("script_param") or {}) and bool(extended) and extended[-1] > rounds
        for one in said:
            if gun in one["guns"]:
                takes, kind = one["magazine"] and fed, one.get("kind", kind)
        if takes:
            found.setdefault((data["ammo"], kind), []).append((gun, rounds, extended or [rounds]))
    out = {}
    for family, of in sorted(found.items()):
        holds = [middle([rounds for _, rounds, _ in of]), middle([e[0] for *_, e in of]), middle([e[-1] for *_, e in of])]
        out[family] = [gun for gun, *_ in of], {size: n for i, (size, n) in enumerate(zip(SIZES, holds)) if i == 0 or n > max(holds[:i])}
    return out


# ---- what is written ------------------------------------------------------------------------------------------------


def wants(kind, size):
    return [("minecraft:iron_ingot", IRON[kind])] + PARTS[size]


def lines(entries):
    return "[\n" + ",\n".join("    " + json.dumps(e) for e in entries) + "\n  ]"


def write(path, **fields):
    file = DATA / path
    file.parent.mkdir(parents=True, exist_ok=True)
    body = ",\n".join(f"  {json.dumps(k)}: {lines(v) if isinstance(v, list) and len(v) > 1 else json.dumps(v)}" for k, v in fields.items())
    file.write_text('{\n  "neoforge:conditions": ' + json.dumps(CONDITIONS) + ",\n" + body + "\n}\n", encoding="utf-8", newline="\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("pack", type=Path, nargs="+")
    args = parser.parse_args()
    price = prices()
    with open(ROUNDS, encoding="utf-8-sig", newline="") as f:
        rounds = {m[1]: float(row["价值"]) for row in csv.DictReader(f) if row["价值"] and (m := re.fullmatch(r'tacz:ammo \{AmmoId:"(.+)"\}', row["ID"]))}

    everything = families(read_guns(args.pack))
    bad = [f"{ammo} {kind}" for ammo, kind in everything if not ID.fullmatch(ammo) or kind not in IRON or ammo not in rounds]
    if bad:
        sys.exit("of these magazines there is no telling how they are made, or what a round of theirs is worth: " + ", ".join(bad))

    values, worth, made, recipes = [], {}, {}, {}
    for (ammo, kind), (guns, holds) in everything.items():
        for size in holds:
            which = {"ammo": ammo, "kind": kind, "size": size}
            name = f"{ammo.removeprefix('tacz:').replace(':', '_').replace('/', '_')}_{kind}_{size}"
            parts = wants(kind, size)
            recipe = (ammo, tuple(sorted(parts)))
            if recipe in made or name in recipes or sum(n for _, n in parts) + 1 > 9:
                sys.exit(f"{name} cannot be made of {parts}: that is too much for a crafting table, or {made.get(recipe, name)} is")
            made[recipe] = name
            worth[ammo, kind, size] = round((sum(n * price[item] for item, n in parts) + rounds[ammo]) * STEP, 2)
            values.append({"item": {"items": "apoc_guns:magazine", "components": {"apoc_guns:magazine": which}}, "value": worth[ammo, kind, size]})
            calibre = {"type": "neoforge:components", "items": "tacz:ammo", "components": {"minecraft:custom_data": {"AmmoId": ammo}}}
            recipes[name] = {"type": "minecraft:crafting_shapeless", "category": "equipment", "group": "apoc_raid:magazine",
                             "ingredients": [calibre] + [{"item": item} for item, n in parts for _ in range(n)],
                             "result": {"id": "apoc_guns:magazine", "count": 1, "components": {"apoc_guns:magazine": which}}}
    for folder in ("recipe/magazine", "apoc_raid/loot_pool/magazines"):
        shutil.rmtree(DATA / folder, ignore_errors=True)
    for name, recipe in recipes.items():
        write(f"recipe/magazine/{name}.json", **recipe)
    write("apoc_trade/value/magazines.json", special=values)

    for file in sorted((DATA / "apoc_raid" / "loot_pool" / "tacz").glob("*_guns.json")):
        pool = json.loads(file.read_text(encoding="utf-8"))
        there = {e["item"]["components"]["minecraft:custom_data"]["GunId"] for e in pool["items"]}
        for sort, weight in WEIGHT.items():
            items = []
            for (ammo, kind), (guns, holds) in everything.items():
                n = len(there.intersection(guns))
                for size in holds if n else ():
                    full = {"apoc_guns:magazine": {"ammo": ammo, "kind": kind, "size": size}, "apoc_guns:loaded": [{"count": holds[size]}]}
                    items.append({"item": {"id": "apoc_guns:magazine", "components": full}, "weight": round(n * weight * TIMES[size], 3), "worth": worth[ammo, kind, size]})
            if items:
                write(f"apoc_raid/loot_pool/magazines/{file.stem.removesuffix('_guns')}_{sort}.json", structures=pool["structures"], sort=sort, items=items)

    for (ammo, kind), (guns, holds) in everything.items():
        print(f"{ammo:16} {kind:8}", *(f"{size} {n} = {worth[ammo, kind, size]:g};" for size, n in holds.items()), f"({len(guns)} guns)")
    print(f"{len(values)} magazines")


if __name__ == "__main__":
    main()
