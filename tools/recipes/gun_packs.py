"""Writes the data that has other gun packs in the modpack: what of theirs is found, how it is made, and what it is worth.

    python -I -X utf8 tools/recipes/gun_packs.py TACZ OUT PACK...

TACZ is TaCZ's own jar, and each PACK a gun pack's zip: read as data and never unpacked or run. OUT is the folder of the
mod of nothing but data that comes of it, apoc_gunpacks, which is written anew. gun_packs.json, beside this, says where each
gun is found, how likely, and what cannot be told from the packs:

    packs     by namespace: how likely its guns are, next to the other packs', and in which tiers its attachments are found
    tiers     which guns are found with the old ones, the cold war's and the modern ones; the first that fits, and that has
              containers rich enough
    feed      guns that take magazines, or do not, where apoc-guns would guess wrong; and those of another kind than theirs
    like      what a gun with no recipe, or no price for it, costs: as much as that one
    sizes     how many rounds a magazine holds, by calibre and kind, where the packs' guns hold oddly few
    rounds    what a round with no price costs
    big_bore  rounds made as apoc-guns makes the large calibres. Any other dearer than DEAR is only found

Guns keep their packs' recipes, which apoc-trade lets nobody use. Ammunition is pressed at apoc-guns' benches, that which some
gun takes; attachments and magazines are made as TaCZ's own are, by gun_recipes.py and magazines.py.
"""

import argparse
import json
import re
import shutil
import sys
import zipfile
from fnmatch import fnmatchcase
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import gun_recipes
import magazines
from gun_recipes import BIGGEST, ELSEWHERE, NONE, PART, ROOT, STEP, Unknown, cartridge, cost, full, prices, read_json, read_pack, write

CONFIG = Path(__file__).resolve().with_suffix(".json")
POOLS = ROOT / "apoc-raid" / "src" / "main" / "resources" / "data" / "apoc_raid" / "apoc_raid" / "loot_pool"
PRIZE = POOLS.parent / "loot_prize" / "tacz_rifles.json"
BIG_BORE = ROOT / "apoc-guns" / "src" / "main" / "resources" / "data" / "apoc_guns" / "apoc_guns" / "reloading" / "big_bore.json"
AMMO = re.compile(rf"(?:^|/)data/({PART})/index/ammo/({PART}(?:/{PART})*)\.json$")
TIERS = ("old", "cold_war", "modern")
# All the packs' things of a tier together are this likely, next to TaCZ's own there.
SHARE = 0.6
# A round that costs more than this cannot be made, unless big_bore has it.
DEAR = 5
# The most a container there can have to spend, by tier: behind a base's blue card door, and a bunker's purple one, with luck.
MOST = {"old": 454, "cold_war": 454, "modern": 1228}
TOML = '''modLoader = "lowcodefml"
loaderVersion = "[1,)"
license = "All Rights Reserved"

[[mods]]
modId = "apoc_gunpacks"
version = "0.1.0"
displayName = "苍穹方舟 枪包数据"
description = "让整合包里的枪包搜得到、造得了、有价钱。由 tools/recipes/gun_packs.py 生成。"
''' + "".join(f'''
[[dependencies.apoc_gunpacks]]
modId = "{mod}"
type = "required"
versionRange = "[0.1.0,)"
ordering = "AFTER"
side = "BOTH"
''' for mod in ("apoc_raid", "apoc_guns"))


def fits(id_, patterns):
    return any(fnmatchcase(id_, pattern) for pattern in patterns)


def item(id_, kind):
    of, key = {"gun": ("tacz:modern_kinetic_gun", "GunId"), "ammo": ("tacz:ammo", "AmmoId"), "attachment": ("tacz:attachment", "AttachmentId")}[kind]
    return of, {"minecraft:custom_data": {key: id_}}


def special(id_, kind, value):
    of, data = item(id_, kind)
    return {"item": {"items": of, "predicates": data}, "value": value}


def stacks(packs):
    """How many of each ammunition stack."""
    out = {}
    for path in packs:
        with zipfile.ZipFile(path) as pack:
            for entry in pack.namelist():
                m = AMMO.search(entry)
                if m and not ELSEWHERE.search(entry) and pack.getinfo(entry).file_size <= BIGGEST:
                    out[f"{m[1]}:{m[2]}"] = read_json(pack.read(entry).decode("utf-8-sig")).get("stack_size", 1)
    return out


def pool(name):
    return json.loads((POOLS / name).read_text(encoding="utf-8"))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("tacz", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("pack", type=Path, nargs="+")
    args = parser.parse_args()
    config = json.loads(CONFIG.read_text(encoding="utf-8"))
    price, rounds = prices(), {**magazines.worth_of_rounds(), **config["rounds"]}
    own = {m[1]: float(row["价值"]) for row in gun_recipes.csv.DictReader(magazines.ROUNDS.open(encoding="utf-8-sig", newline="")) if row["价值"] and (m := re.search(r'GunId:"(.+)"', row["ID"]))}
    guns = {gun: of for gun, of in magazines.read_guns(args.pack).items() if gun.split(":")[0] in config["packs"]}
    complaints = [f"{ns}: no such guns" for ns in config["packs"] if not any(gun.startswith(ns + ":") for gun in guns)]

    if args.out.exists():
        toml = args.out / "META-INF" / "neoforge.mods.toml"
        if any(args.out.iterdir()) and not (toml.exists() and 'modId = "apoc_gunpacks"' in toml.read_text(encoding="utf-8")):
            sys.exit(f"{args.out} is something else")
        shutil.rmtree(args.out)
    data = args.out / "data"
    stack = stacks([args.tacz, *args.pack])
    magazines.DATA = data / "apoc_gunpacks"

    # What the packs' own recipes cost; attachments' written anew.
    worth, boxes, attachments = {}, {}, {}
    for pack in args.pack:
        recipes, _, _ = read_pack(pack)
        rows, bad = gun_recipes.rewrite(pack, data, price)
        complaints += [line for line in bad if not re.search(r"^[^:]+:(ammo|gun)/", line)]
        attachments.update({made: now for how, made, _, now, *_ in rows if how not in ("gone", "ammo", "blueprint")})
        for id_, recipe in recipes.items():
            kind, made, count = recipe["result"].get("type"), full(recipe["result"].get("id", "")), recipe["result"].get("count", 1)
            if kind == "ammo":
                write(data, id_, NONE)
            try:
                each = sum(cost(m, price) for m in recipe["materials"])
            except Unknown:
                continue
            if kind == "gun":
                worth[made] = min(worth.get(made, 1e9), round(each * STEP, 2))
            elif kind == "ammo" and not made.startswith("tacz:"):
                rounds[made], boxes[made] = round(each * STEP / count, 2), (recipe, each, count)
    for folder in data.glob("*/apoc_guns/reloading"):
        shutil.rmtree(folder)
    for folder in list(data.iterdir()):
        if folder.name not in config["packs"]:
            complaints.append(f"a pack has recipes in {folder.name}, which are left as they are")
            shutil.rmtree(folder)
    for gun in guns:
        for pattern, other in config["like"].items():
            if gun not in worth and fnmatchcase(gun, pattern):
                worth[gun] = own.get(other) or worth.get(other)
    complaints += [f"{gun}: no price" for gun in guns if not worth.get(gun)]
    guns = {gun: of for gun, of in guns.items() if worth.get(gun)}
    takes = {}
    for gun, (_, of) in guns.items():
        takes.setdefault(of["ammo"], []).append(gun)
    complaints += [f"{ammo}: no price, for {', '.join(of)}" for ammo, of in takes.items() if ammo not in rounds]

    # Ammunition, at the benches.
    for ammo, of in takes.items():
        if ammo not in boxes or ammo in config["big_bore"] or rounds[ammo] > DEAR:
            continue
        recipe, each, count = boxes[ammo]
        ((brass, sheets), (powder, charges)), _ = cartridge(recipe, each, price)
        wooden = any(guns[gun][0] in ("pistol", "smg", "shotgun") for gun in of)
        only = {"neoforge:conditions": recipe["neoforge:conditions"]} if "neoforge:conditions" in recipe else {}
        write(data, ammo, json.dumps({**only, "bench": "wooden" if wooden else "steel", "ammo": [ammo], "box": count, "casing": {"of": {"tag": brass[1:]}, "count": sheets},
                                      "powder": {"of": {"tag": powder[1:]}, "count": charges}}, indent=2) + "\n", "apoc_guns/reloading")
    write(data, "apoc_gunpacks:big_bore", json.dumps({**json.loads(BIG_BORE.read_text(encoding="utf-8")), "ammo": [a for a in config["big_bore"] if a in takes]}, indent=2) + "\n", "apoc_guns/reloading")
    found_only = sorted(ammo for ammo in takes if ammo.split(":")[0] != "tacz" and ammo in rounds and ammo not in config["big_bore"] and (ammo not in boxes or rounds[ammo] > DEAR))

    # Which magazines they take; those TaCZ's own guns do hold what they do without the packs.
    feed, named = config["feed"], []
    for guns_of, says in [(feed["magazine"], {"magazine": True}), (feed["loose"], {"magazine": False})] + [(of, {"magazine": True, "kind": kind}) for kind, of in feed["kind"].items()]:
        named.append({**says, "guns": sorted(gun for gun in guns if fits(gun, guns_of))})
    base = magazines.families(magazines.read_guns([args.tacz]))
    everything = magazines.families(magazines.read_guns([args.tacz, *args.pack]), named)
    for family in base:
        everything[family] = everything[family][0], base[family][1]
    for family, holds in config["sizes"].items():
        ammo, kind = family.split(" ")
        if (ammo, kind) in everything:
            everything[ammo, kind] = everything[ammo, kind][0], dict(zip(magazines.SIZES, holds))
    magazine_recipes, magazine_worth = magazines.plan(everything, rounds, price)
    new = {key: value for key, value in magazine_worth.items() if key[:2] not in base}
    for name, recipe in magazine_recipes.items():
        which = recipe["result"]["components"]["apoc_guns:magazine"]
        if (which["ammo"], which["kind"]) not in base:
            magazines.write(f"recipe/magazine/{name}.json", **recipe)
    for i, one in enumerate(named):
        magazines.write(f"apoc_guns/feed/{i + 1}.json", **one)
    for (ammo, kind), (_, holds) in everything.items():
        magazines.write(f"apoc_guns/magazine/{ammo.replace(':', '_')}_{kind}.json", ammo=ammo, kind=kind, **{size: holds.get(size, 0) for size in magazines.SIZES})

    # What is found where.
    tier = {gun: next(t for t in TIERS if fits(gun, config["tiers"][t])) for gun in guns}
    # One too dear for any container there is found with the next ones up.
    for t, up in zip(TIERS, TIERS[1:]):
        tier.update({gun: up for gun in guns if tier[gun] == t and worth[gun] > MOST[t]})
    likely = {gun: config["packs"][gun.split(":")[0]]["likely"] for gun in guns}
    for t in TIERS:
        builtin, there = pool(f"tacz/{t}_guns.json"), [gun for gun in guns if tier[gun] == t]
        if not there:
            continue
        total = sum(likely[gun] for gun in there)
        weigh = sum(e.get("weight", 10) for e in builtin["items"]) * SHARE / total
        own_weight = builtin["items"][0].get("weight", 10)

        def entry(id_, kind, weight, value, **more):
            of, components = item(id_, kind)
            return {"item": {"id": of, "components": components}, **more, "weight": round(weight, 3), "worth": value}

        magazines.write(f"apoc_raid/loot_pool/{t}_guns.json", structures=builtin["structures"], sort="weapon",
                        items=[entry(gun, "gun", likely[gun] * weigh, worth[gun]) for gun in sorted(there, key=worth.get)])
        ammo_there = pool(f"tacz/{t}_ammo.json")
        known = {e["item"]["components"]["minecraft:custom_data"]["AmmoId"] for e in ammo_there["items"]}
        fresh = {ammo: sum(likely[gun] for gun in of if tier[gun] == t) for ammo, of in takes.items() if ammo in rounds and ammo not in known}
        fresh = {ammo: n for ammo, n in fresh.items() if n}
        weigh_ammo = sum(e.get("weight", 10) for e in ammo_there["items"]) * SHARE / (sum(fresh.values()) or 1)
        magazines.write(f"apoc_raid/loot_pool/{t}_ammo.json", structures=builtin["structures"], sort="ammo",
                        items=[entry(ammo, "ammo", min(10, n * weigh_ammo), rounds[ammo], max=min(stack.get(ammo, 1), 30 if rounds[ammo] < 2 else 12 if rounds[ammo] < DEAR else 4))
                               for ammo, n in sorted(fresh.items(), key=lambda e: rounds[e[0]])])
        for sort, weight in magazines.WEIGHT.items():
            have = {(w["ammo"], w["kind"]) for e in pool(f"magazines/{t}_{sort}.json")["items"] for w in [e["item"]["components"]["apoc_guns:magazine"]]}
            items = []
            for family, (of, holds) in everything.items():
                n = sum(likely[gun] * weigh / own_weight for gun in of if tier.get(gun) == t)
                if n and family not in have:
                    items += magazines.found(family, holds, n, weight, magazine_worth)
            magazines.write(f"apoc_raid/loot_pool/{t}_magazines_{sort}.json", structures=builtin["structures"], sort=sort, items=[{**e, "weight": max(0.001, e["weight"])} for e in items])
        there = {made: now for made, now in attachments.items() if t in config["packs"].get(made.split(":")[0], {}).get("attachments", [])}
        if there:
            magazines.write(f"apoc_raid/loot_pool/{t}_attachments.json", structures=builtin["structures"], sort="weapon",
                            items=[entry(made, "attachment", 0.05 * config["packs"][made.split(":")[0]]["likely"], round(now, 2)) for made, now in sorted(there.items(), key=lambda e: e[1])])

    # Those too dear for a bunker's purple room turn up there by chance, as the dearest of TaCZ's own do.
    dear = sorted((gun for gun in guns if worth[gun] > MOST[tier[gun]]), key=worth.get)
    if dear:
        prize = json.loads(PRIZE.read_text(encoding="utf-8"))
        magazines.write("apoc_raid/loot_prize/guns.json", locks=prize["locks"], sort=prize["sort"], chance=prize["chance"],
                        items=[{"item": {"id": of, "components": components}} for of, components in (item(gun, "gun") for gun in dear)])

    # A pack may keep its things off TaCZ's benches for its own, which may be of no use in this Minecraft.
    write(data, "tacz:default", '{\n  "whitelist": ["^.*$"],\n  "blacklist": ["tacz:test"]\n}\n', "recipe_filters")
    magazines.write("apoc_trade/value/guns.json", special=[special(gun, "gun", worth[gun]) for gun in sorted(guns)])
    magazines.write("apoc_trade/value/ammo.json", special=[special(ammo, "ammo", rounds[ammo]) for ammo in sorted(takes) if ammo in rounds and not ammo.startswith("tacz:")])
    magazines.write("apoc_trade/value/magazines.json", special=magazines.values(new))
    (args.out / "META-INF").mkdir(parents=True)
    (args.out / "META-INF" / "neoforge.mods.toml").write_text(TOML, encoding="utf-8", newline="\n")
    (args.out / "pack.mcmeta").write_text('{\n  "pack": { "description": "苍穹方舟 枪包数据", "pack_format": 48 }\n}\n', encoding="utf-8", newline="\n")

    for t in TIERS:
        there = [gun for gun in guns if tier[gun] == t]
        print(f"{t}: {len(there)} guns")
    print("only by chance: " + (", ".join(f"{gun} {worth[gun]:g}" for gun in dear) or "none"))
    print(f"{len(attachments)} attachments; {sum(1 for a in takes if not a.startswith('tacz:'))} kinds of ammunition; {len(new)} new magazines")
    print("only found, not made: " + (", ".join(f"{ammo} {rounds[ammo]:g}" for ammo in found_only) or "none"))
    by = {}
    for family, (of, holds) in everything.items():
        for gun in of:
            if gun in guns:
                by.setdefault(f"{family[0]} {family[1]} {'/'.join(map(str, holds.values()))}", []).append(gun)
    for family, of in by.items():
        print(f"  {family}: {' '.join(of)}")
    fed = {gun for of in by.values() for gun in of}
    print("  without magazines: " + " ".join(sorted(set(guns) - fed)))
    for line in complaints:
        print("! " + line, file=sys.stderr)


if __name__ == "__main__":
    main()
