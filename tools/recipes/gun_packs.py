"""Writes the data that has other gun packs in the modpack: what of theirs is found, how it is made, and what it is worth.

    python -I -X utf8 tools/recipes/gun_packs.py [--was WAS] TACZ OUT PACK...

TACZ is TaCZ's own jar, and each PACK a gun pack's zip: read as data and never unpacked or run. OUT is the folder of the
mod of nothing but data that comes of it, apoc_gunpacks, which is written anew: in full beside it first, and put in its
place only if nothing is found wrong, so that a run that fails leaves OUT as it was. WAS, if given, is an apoc_gunpacks
written before (it may be OUT itself): what is found, pressed and fed differently from it is told. gun_packs.json, beside
this, says where each gun is found, how likely, and what cannot be told from the packs:

    packs        by namespace: how likely its guns are, next to the other packs', and in which tiers its attachments are found
    tiers        which guns are found with the old ones, the cold war's and the modern ones; the first that fits, and that has
                 containers rich enough
    feed         guns that take magazines, or do not, where apoc-guns would guess wrong; and those of another kind than theirs
    like         what a gun with no recipe, or no price for it, costs: as much as that one
    sizes        how many rounds a magazine holds, by calibre and kind, where the packs' guns hold oddly few
    sizes_before as sizes, of the families the packs' guns were in before their ammunition was folded into a calibre: those
                 are no more, but how likely the calibre's magazines are to be found goes by them. Only which sizes such a
                 family had counts there, not how many rounds they held
    rounds       what a round with no price costs
    big_bore     rounds made as apoc-guns makes the large calibres. Any other dearer than DEAR is only found
    penetration  how well a bullet of a calibre that is not TaCZ's gets through armour, as apoc-guns' penetration/tacz.json
    severing     how well a bullet that is not TaCZ's takes a limb off, as apoc-guns' severing/tacz.json: a sword 1. What is not
                 there takes nothing off, so each calibre has to be: 0 for what goes off. What burns or shocks need not
    colours      the colour of the magazines of a calibre that is not TaCZ's
    not_rounds   ammunition that is no cartridge: fuel, batteries, call-ins, missiles, arrows, nails, tokens. No special
                 round is pressed of it
    except       by special round: other calibres it is not pressed in, as making no sense there
    made_in      by special round that is made only in some calibres: those of the packs it is made in too
    left_on      the packs' recipes, not the gun smith table's, for what is in not_rounds, that are left as they are

calibres.json, beside this, says which ammunition is one calibre, as apoc-guns reads it (data/<namespace>/apoc_guns/calibre):
by the calibre's own ammunition, which every gun of the calibre takes, what other ammunition is the same thing under another
pack's name ("same"), and which of that becomes a special round of it rather than an ordinary one ("rounds"). Here as in the
game every gun takes its calibre's own, and all that is written of ammunition is of that. How likely a calibre's ammunition,
and each family of its magazines, is to be found goes by what was found while each gun took its pack's ammunition: as likely
as before. How many rounds a find gives does not: that goes by what one of the calibre's own is worth, and by the most of it
there is at a time (TaCZ's own list's, where it has the calibre), as for anything else that is found.

Guns keep their packs' recipes, which apoc-trade lets nobody use. Ammunition is pressed at apoc-guns' benches, that which some
gun takes; attachments and magazines are made as TaCZ's own are, by gun_recipes.py and magazines.py. The packs' own recipes
for ammunition, of any sort, are put out of the way but those left_on, and it fails if one is not.

apoc-guns' special pressings and round/slug.json are written here whole, in the place of its own, to say more calibres in
them. So whenever apoc-guns changes those files, this is to be run again, or the modpack keeps what they said before.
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
CALIBRES = CONFIG.with_name("calibres.json")
POOLS = ROOT / "apoc-raid" / "src" / "main" / "resources" / "data" / "apoc_raid" / "apoc_raid" / "loot_pool"
PRIZE = POOLS.parent / "loot_prize" / "tacz_rifles.json"
GUNS = ROOT / "apoc-guns" / "src" / "main" / "resources" / "data" / "apoc_guns" / "apoc_guns"
BIG_BORE = GUNS / "reloading" / "big_bore.json"
AMMO = re.compile(rf"(?:^|/)data/({PART})/index/ammo/({PART}(?:/{PART})*)\.json$")
RECIPE = re.compile(rf"(?:^|/)data/({PART})/recipes?/({PART}(?:/{PART})*)\.json$")
# The ammunition a recipe's result makes, as 1.20 writes it (nbt) or 1.21 (components, as an object or as SNBT).
MADE = re.compile(r'AmmoId\W+([a-z0-9_.-]+:[a-z0-9_./-]+)')
COMMENTS = re.compile(r'("(?:\\.|[^"\\])*")|//[^\n]*|/\*.*?\*/', re.S)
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


def indexes(packs):
    """What is in TaCZ's list of ammunition: by the ammunition's id, the text of each of its files there, the last pack's last."""
    out = {}
    for path in packs:
        with zipfile.ZipFile(path) as pack:
            for entry in pack.namelist():
                m = AMMO.search(entry)
                if m and not ELSEWHERE.search(entry) and pack.getinfo(entry).file_size <= BIGGEST:
                    out.setdefault(f"{m[1]}:{m[2]}", []).append(pack.read(entry).decode("utf-8-sig"))
    return out


def stacks(index):
    """How many of each ammunition stack."""
    return {ammo: read_json(texts[-1]).get("stack_size", 1) for ammo, texts in index.items()}


def unreadable(texts):
    """What is wrong with an ammunition's files in TaCZ's list, as TaCZ reads them: JSON, with comments, that names it and
    says how many stack. None if nothing is."""
    if not texts:
        return "there is none"
    for text in texts:
        try:
            data = json.loads(COMMENTS.sub(lambda m: m[1] or "", text))
        except ValueError as e:
            return f"one is not JSON: {e}"
        if not isinstance(data, dict) or not isinstance(data.get("name"), str) or not data["name"]:
            return "one has no name"
        if type(data.get("stack_size")) is not int or data["stack_size"] < 1:
            return f"one stacks {data.get('stack_size')!r}"
    return None


def pool(name):
    return json.loads((POOLS / name).read_text(encoding="utf-8"))


def calibres():
    """calibres.json; and what each ammunition that is folded into a calibre becomes, the calibre's own. Fails if a calibre's
    own is folded, or one is folded twice, or a round is said of what is not folded."""
    table = json.loads(CALIBRES.read_text(encoding="utf-8"))
    canon, bad = {}, []
    for ammo, of in table.items():
        for same in of["same"]:
            if same in table:
                bad.append(f"{same} is a calibre's own, and folded into {ammo}")
            elif same in canon:
                bad.append(f"{same} is folded into both {canon[same]} and {ammo}")
            canon[same] = ammo
        bad += [f"{same} would be a round of {ammo}, but is not folded into it" for same in of.get("rounds", {}) if same not in of["same"]]
    if bad:
        sys.exit("calibres.json: " + "; ".join(bad))
    return table, canon


def canonical(guns, canon):
    """The guns as apoc-guns has them: each takes its calibre's own ammunition, not what is folded into it."""
    return {gun: (kind, {**data, "ammo": canon[data["ammo"]]} if data.get("ammo") in canon else data) for gun, (kind, data) in guns.items()}


def naming(ids):
    """What finds any of ids in a text, as a whole id: eft:127x55_ps12 is not in eft:127x55_ps12a. Of none, nothing."""
    if not ids:
        return re.compile(r"(?!)")
    return re.compile(r"(?<![a-z0-9_.:/-])(?:" + "|".join(map(re.escape, sorted(ids, key=len, reverse=True))) + r")(?![a-z0-9_./-])")


def other_ammo_recipes(path):
    """A pack's recipes for ammunition that are not the gun smith table's (read_pack has those): on a crafting table, say. By
    id, what each makes, or "?" where that cannot be told. Read as TaCZ for 1.21 reads them: what a pack has for it in
    compat_1_21_1, rather than what it has for others."""
    out = {}
    with zipfile.ZipFile(path) as pack:
        for entry in sorted(pack.namelist(), key=lambda n: "compat_1_21_1/" in n):
            m = RECIPE.search(entry)
            if not m or ELSEWHERE.search(entry) or pack.getinfo(entry).file_size > BIGGEST:
                continue
            try:
                recipe = read_json(pack.read(entry).decode("utf-8-sig"))
            except ValueError:
                continue
            result = recipe.get("result") if isinstance(recipe, dict) else None
            id_ = f"{m[1]}:{m[2]}"
            if (isinstance(result, dict) and not str(recipe.get("type", "")).endswith("gun_smith_table_crafting")
                    and full(str(result.get("item") or result.get("id") or "")) == "tacz:ammo"):
                made = MADE.search(json.dumps(result))
                out[id_] = made[1] if made else "?"
            else:
                out.pop(id_, None)
    return out


def ours(folder):
    """Whether a folder is empty, or an apoc_gunpacks written before."""
    toml = folder / "META-INF" / "neoforge.mods.toml"
    return not any(folder.iterdir()) or toml.exists() and 'modId = "apoc_gunpacks"' in toml.read_text(encoding="utf-8")


def size_in(size, holds):
    """The size of a family that what is found of one of size is: the same, or the biggest smaller one it has."""
    return next(s for s in reversed(magazines.SIZES[:magazines.SIZES.index(size) + 1]) if s in holds)


def full_magazine(family, size, holds, weight, worth):
    """One of a family's magazines, full, as likely as weight."""
    ammo, kind = family
    return {"item": {"id": "apoc_guns:magazine", "components": {"apoc_guns:magazine": {"ammo": ammo, "kind": kind, "size": size}, "apoc_guns:loaded": [{"count": holds}]}},
            "weight": max(0.001, round(weight, 3)), "worth": worth[ammo, kind, size]}


def bench(pressing, big):
    return f"{pressing.get('bench', 'wooden')}{', big bore' if big else ''}"


def pressed(folders):
    """How each ammunition is pressed, by those files of apoc_guns/reloading that name it: the bench, and big bore if it is so."""
    out = {}
    for folder in folders:
        for file in sorted(folder.rglob("*.json")):
            pressing = json.loads(file.read_text(encoding="utf-8"))
            if "round" not in pressing and "gametest" not in file.parts:
                out.update({ammo: bench(pressing, file.stem == "big_bore") for ammo in pressing.get("ammo", [])})
    return out


def written(out):
    """What an apoc_gunpacks has, of what is told against another: what of each ammunition and magazine is found, by tier,
    and of ammunition the most at a time and what each is worth; how many rounds each family's magazines hold; which guns are
    said to take magazines; how ammunition is pressed; what it is worth; and its copies of apoc-guns' own files."""
    data = out / "data" / "apoc_gunpacks"
    files = lambda path: json.loads((data / path).read_text(encoding="utf-8")) if (data / path).exists() else {"items": [], "special": []}
    has = {"ammo": {}, "each": {}, "magazines": {}}
    for t in TIERS:
        ammo = files(f"apoc_raid/loot_pool/{t}_ammo.json")["items"]
        has["ammo"][t] = {e["item"]["components"]["minecraft:custom_data"]["AmmoId"]: e["weight"] for e in ammo}
        has["each"][t] = {e["item"]["components"]["minecraft:custom_data"]["AmmoId"]: (e.get("max"), e.get("worth")) for e in ammo}
        for sort in magazines.WEIGHT:
            has["magazines"][t, sort] = {(w["ammo"], w["kind"], w.get("size", "standard")): e["weight"] for e in files(f"apoc_raid/loot_pool/{t}_magazines_{sort}.json")["items"]
                                         for w in [e["item"]["components"]["apoc_guns:magazine"]]}
    has["sizes"] = {}
    for file in sorted((data / "apoc_guns" / "magazine").glob("*.json")):
        one = json.loads(file.read_text(encoding="utf-8"))
        has["sizes"][one["ammo"], one["kind"]] = {size: one[size] for size in magazines.SIZES if one.get(size)}
    has["feeds"] = [{k: v for k, v in json.loads(file.read_text(encoding="utf-8")).items() if k != "neoforge:conditions"}
                    for file in sorted((data / "apoc_guns" / "feed").glob("*.json"), key=lambda f: int(f.stem) if f.stem.isdigit() else 0)]
    has["pressed"] = pressed([folder for folder in (out / "data").glob("*/apoc_guns/reloading") if folder.parent.parent.name != "apoc_guns"])
    has["values"] = {e["item"]["predicates"]["minecraft:custom_data"]["AmmoId"]: e["value"] for e in files("apoc_trade/value/ammo.json")["special"]}
    mine = out / "data" / "apoc_guns"
    has["copies"] = {file.relative_to(mine).as_posix(): file.read_text(encoding="utf-8") for file in sorted(mine.rglob("*.json"))} if mine.exists() else {}
    return has


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--was", type=Path, help="an apoc_gunpacks written before, to tell what changes from it")
    parser.add_argument("tacz", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("pack", type=Path, nargs="+")
    args = parser.parse_args()
    if args.out.exists() and not ours(args.out):
        sys.exit(f"{args.out} is something else")
    # Written in full beside OUT, and put in its place only once nothing is found wrong: a run that fails leaves OUT as it was.
    work = args.out.with_name(args.out.name + ".new")
    if work.exists():
        if not ours(work):
            sys.exit(f"{work} is something else")
        shutil.rmtree(work)
    try:
        generate(args, work)
    except BaseException:
        shutil.rmtree(work, ignore_errors=True)
        raise
    if args.out.exists():
        shutil.rmtree(args.out)
    work.rename(args.out)


def generate(args, out):
    """Writes apoc_gunpacks into out, which is not there yet; fails if anything written is wrong. Says what it wrote."""
    config = json.loads(CONFIG.read_text(encoding="utf-8"))
    table, canon = calibres()
    price, rounds = prices(), {**magazines.worth_of_rounds(), **config["rounds"]}
    own = {m[1]: float(row["价值"]) for row in gun_recipes.csv.DictReader(magazines.ROUNDS.open(encoding="utf-8-sig", newline="")) if row["价值"] and (m := re.search(r'GunId:"(.+)"', row["ID"]))}
    # The guns as their packs have them, and as apoc-guns has them: each of a calibre takes the calibre's own ammunition.
    took = {gun: of for gun, of in magazines.read_guns(args.pack).items() if gun.split(":")[0] in config["packs"]}
    guns = canonical(took, canon)
    complaints = [f"{ns}: no such guns" for ns in config["packs"] if not any(gun.startswith(ns + ":") for gun in guns)]

    # What is folded into a calibre is no more, but for calibres.json. Nothing else may say it (but sizes_before, of what was),
    # nor any gun take it. The calibre's own must be one TaCZ can read: else what is folded into it is lost, stored
    # ammunition and all.
    index = indexes([args.tacz, *args.pack])
    bad = [f"{ammo}: {wrong}" for ammo in table if (wrong := unreadable(index.get(ammo)))]
    if bad:
        sys.exit("of these calibres' own ammunition TaCZ has nothing it can read: " + "; ".join(bad))
    said = [*(family.split(" ")[0] for family in config["sizes"]), *config["big_bore"], *config["rounds"], *config["penetration"], *config["severing"], *config["colours"],
            *config["not_rounds"], *(a for of in config["except"].values() for a in of), *(a for of in config["made_in"].values() for a in of)]
    bad = sorted({a for a in said if a in canon})
    if bad:
        sys.exit("gun_packs.json names what is folded into a calibre: " + ", ".join(f"{a} (now {canon[a]})" for a in bad))
    bad = [f"{gun} {of['ammo']}" for gun, (_, of) in guns.items() if of.get("ammo") in canon]
    if bad:
        sys.exit("these guns take what is folded into a calibre: " + ", ".join(bad))
    armour = json.loads((GUNS / "penetration" / "tacz.json").read_text(encoding="utf-8"))
    bad = [ammo for ammo in table if ammo not in armour and ammo not in config["penetration"]]
    if bad:
        sys.exit("gun_packs.json says nothing of how well these calibres get through armour: " + ", ".join(bad))
    bad = sorted({ammo for ammo in [*table, *config["penetration"]] if ammo not in config["severing"]} - set(json.loads((GUNS / "severing" / "tacz.json").read_text(encoding="utf-8"))))
    if bad:
        sys.exit("gun_packs.json says nothing of how well these calibres take a limb off: " + ", ".join(bad))
    # apoc-guns' special rounds as the packs have them: made in their calibres too, where some are made only in some.
    kinds = {f"apoc_guns:{file.stem}": json.loads(file.read_text(encoding="utf-8")) for file in sorted((GUNS / "round").glob("*.json"))}
    widened = {}
    for kind, more in config["made_in"].items():
        if not kinds.get(kind, {}).get("ammo"):
            sys.exit(f"gun_packs.json makes {kind} in more calibres, but it is made in all there are, or is no round")
        widened[kind] = {**kinds[kind], "ammo": kinds[kind]["ammo"] + [a for a in more if a not in kinds[kind]["ammo"]]}
    kinds.update(widened)
    # And how they are pressed, as this mod has apoc-guns press them: not of what is no cartridge, nor where one makes no
    # sense.
    copies = {}
    for file in sorted((GUNS / "reloading").glob("*.json")):
        pressing = json.loads(file.read_text(encoding="utf-8"))
        if "round" in pressing:
            pressing["except"] = list(dict.fromkeys(pressing.get("except", []) + config["not_rounds"] + config["except"].get(pressing["round"], [])))
            copies[f"apoc_guns:{file.stem}"] = pressing
    bad = sorted(set(config["except"]) - {pressing["round"] for pressing in copies.values()})
    if bad:
        sys.exit("gun_packs.json says where these are not pressed, but apoc-guns presses no such special round: " + ", ".join(bad))
    # A special round is not to be had of a calibre where its pressings say it makes no sense, not even by folding.
    pressings = lambda kind: [p for p in copies.values() if p["round"] == kind]
    pressed_in = lambda kind, ammo: not pressings(kind) or any((not p.get("ammo") or ammo in p["ammo"]) and ammo not in p["except"] for p in pressings(kind))
    bad = [f"{same} {kind}" for ammo, of in table.items() for same, kind in of.get("rounds", {}).items()
           if kind not in kinds or kinds[kind].get("ammo") and ammo not in kinds[kind]["ammo"] or not pressed_in(kind, ammo)]
    if bad:
        sys.exit("calibres.json makes these special rounds, that there are none of, or none of in their calibre, or that are not pressed in it "
                 "as making no sense there: " + ", ".join(bad))
    paths = {}
    for ammo, of in table.items():
        if of["same"] and paths.setdefault(ammo.split(":", 1)[1], ammo) != ammo:
            sys.exit(f"{ammo} and {paths[ammo.split(':', 1)[1]]} would be written to one file of apoc_guns/calibre")

    was = written(args.was) if args.was else None
    out.mkdir(parents=True)
    (out / "META-INF").mkdir()
    (out / "META-INF" / "neoforge.mods.toml").write_text(TOML, encoding="utf-8", newline="\n")
    (out / "pack.mcmeta").write_text('{\n  "pack": { "description": "苍穹方舟 枪包数据", "pack_format": 48 }\n}\n', encoding="utf-8", newline="\n")
    data = out / "data"
    stack = stacks(index)
    magazines.DATA = data / "apoc_gunpacks"

    # What the packs' own recipes cost; attachments' written anew. Theirs for ammunition, of any sort, put out of the way: but
    # those gun_packs.json leaves on.
    worth, boxes, attachments, packs_ammo, left_on = {}, {}, {}, [], {}
    for pack in args.pack:
        recipes, _, _ = read_pack(pack)
        rows, bad = gun_recipes.rewrite(pack, data, price)
        complaints += [line for line in bad if not re.search(r"^[^:]+:(ammo|gun)/", line)]
        attachments.update({made: now for how, made, _, now, *_ in rows if how not in ("gone", "ammo", "blueprint")})
        for id_, made in other_ammo_recipes(pack).items():
            if id_ in config["left_on"]:
                left_on[id_] = made
            else:
                write(data, id_, NONE)
                packs_ammo.append(id_)
        for id_, recipe in recipes.items():
            kind, made, count = recipe["result"].get("type"), full(recipe["result"].get("id", "")), recipe["result"].get("count", 1)
            if kind == "ammo":
                write(data, id_, NONE)
                packs_ammo.append(id_)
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
    took = {gun: of for gun, of in took.items() if gun in guns}
    takes, took_ammo = {}, {}
    for gun, (_, of) in guns.items():
        takes.setdefault(of["ammo"], []).append(gun)
    for gun, (_, of) in took.items():
        took_ammo.setdefault(of["ammo"], []).append(gun)
    complaints += [f"{ammo}: no price, for {', '.join(of)}" for ammo, of in takes.items() if ammo not in rounds]
    bad = sorted({canon[ammo] for ammo in took_ammo if ammo in canon and ammo in rounds and canon[ammo] not in rounds})
    if bad:
        sys.exit("these calibres' own ammunition has no price, and what is folded into it is found: " + ", ".join(bad))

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
    # Special rounds, as apoc-guns presses them, in this mod in the place of its own: not of what is no cartridge, nor where
    # one makes no sense; and made in more calibres, where gun_packs.json says. This mod comes after apoc-guns, so these win.
    for id_, pressing in copies.items():
        write(data, id_, json.dumps(pressing, indent=2) + "\n", "apoc_guns/reloading")
    for kind, made in widened.items():
        write(data, kind, json.dumps(made, indent=2) + "\n", "apoc_guns/round")
    # Which ammunition is one calibre, for apoc-guns to fold; how well what is not TaCZ's gets through armour; what colour its magazines are.
    for ammo, of in table.items():
        if of["same"]:
            says = {"ammo": ammo, "same": of["same"], **({"rounds": of["rounds"]} if of.get("rounds") else {})}
            write(data, "apoc_gunpacks:" + ammo.split(":", 1)[1], "{\n" + ",\n".join(f"  {json.dumps(k)}: {json.dumps(v)}" for k, v in says.items()) + "\n}\n", "apoc_guns/calibre")
    magazines.write("apoc_guns/penetration/gunpacks.json", **config["penetration"])
    magazines.write("apoc_guns/severing/gunpacks.json", **config["severing"])
    colours = out / "assets" / "apoc_gunpacks" / "apoc_guns" / "calibres.json"
    colours.parent.mkdir(parents=True)
    colours.write_text("{\n" + ",\n".join(f"  {json.dumps(a)}: {json.dumps(c)}" for a, c in config["colours"].items()) + "\n}\n", encoding="utf-8", newline="\n")

    # Which magazines they take; those TaCZ's own guns do hold what they do without the packs.
    feed, named = config["feed"], []
    for guns_of, says in [(feed["magazine"], {"magazine": True}), (feed["loose"], {"magazine": False})] + [(of, {"magazine": True, "kind": kind}) for kind, of in feed["kind"].items()]:
        named.append({**says, "guns": sorted(gun for gun in guns if fits(gun, guns_of))})
    read = magazines.read_guns([args.tacz, *args.pack])
    base = magazines.families(canonical(magazines.read_guns([args.tacz]), canon))
    everything = magazines.families(canonical(read, canon), named)
    # And as they were while each gun took its pack's ammunition: what is found of their magazines goes by these.
    before = magazines.families(read, named)
    bad = [f"{family} (sizes)" for family in config["sizes"] if tuple(family.split(" ")) not in everything]
    bad += [f"{family} (sizes_before)" for family in config["sizes_before"] if tuple(family.split(" ")) not in before]
    if bad:
        sys.exit("gun_packs.json says how many rounds the magazines of families there are none of hold: " + ", ".join(bad))
    for families, sizes in ((everything, config["sizes"]), (before, {**config["sizes"], **config["sizes_before"]})):
        for family in base:
            families[family] = families[family][0], base[family][1]
        for family, holds in sizes.items():
            ammo, kind = family.split(" ")
            if (ammo, kind) in families:
                families[ammo, kind] = families[ammo, kind][0], dict(zip(magazines.SIZES, holds))
    bad = [f"{ammo} {kind}" for ammo, kind in everything if ammo in canon]
    if bad:
        sys.exit("these magazines are of what is folded into a calibre: " + ", ".join(bad))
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
        # Ammunition: as likely as when each gun took its pack's own, which was more of all but TaCZ's, of which there is
        # enough already. What there was of what is now folded is found of its calibre's own, TaCZ's or not; so many at a
        # time as TaCZ's own list has of it there, or else as many as of anything that is worth as much.
        ammo_there = pool(f"tacz/{t}_ammo.json")
        known = {e["item"]["components"]["minecraft:custom_data"]["AmmoId"]: e.get("max") for e in ammo_there["items"]}
        fresh = {ammo: sum(likely[gun] for gun in of if tier[gun] == t) for ammo, of in took_ammo.items() if ammo in rounds and ammo not in known}
        fresh = {ammo: n for ammo, n in fresh.items() if n}
        weigh_ammo = sum(e.get("weight", 10) for e in ammo_there["items"]) * SHARE / (sum(fresh.values()) or 1)
        found = {}
        for ammo, n in fresh.items():
            found[canon.get(ammo, ammo)] = found.get(canon.get(ammo, ammo), 0) + min(10, n * weigh_ammo)
        magazines.write(f"apoc_raid/loot_pool/{t}_ammo.json", structures=builtin["structures"], sort="ammo",
                        items=[entry(ammo, "ammo", weight, rounds[ammo], max=known.get(ammo) or min(stack.get(ammo, 1), 30 if rounds[ammo] < 2 else 12 if rounds[ammo] < DEAR else 4))
                               for ammo, weight in sorted(found.items(), key=lambda e: rounds[e[0]])])
        # Magazines likewise: as much of a calibre's family as there was of all that are now it, of each size it has.
        for sort, weight in magazines.WEIGHT.items():
            have = {(w["ammo"], w["kind"]) for e in pool(f"magazines/{t}_{sort}.json")["items"] for w in [e["item"]["components"]["apoc_guns:magazine"]]}
            found = {}
            for family, (of, holds) in before.items():
                n = sum(likely[gun] * weigh / own_weight for gun in of if tier.get(gun) == t)
                if n and family not in have:
                    into = canon.get(family[0], family[0]), family[1]
                    for size in holds:
                        key = into, size_in(size, everything[into][1])
                        found[key] = found.get(key, 0) + n * weight * magazines.TIMES[size]
            magazines.write(f"apoc_raid/loot_pool/{t}_magazines_{sort}.json", structures=builtin["structures"], sort=sort,
                            items=[full_magazine(family, size, everything[family][1][size], n, magazine_worth)
                                   for (family, size), n in sorted(found.items(), key=lambda e: (e[0][0], magazines.SIZES.index(e[0][1])))])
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

    # A pack's recipe for ammunition must be put out of the way: a gun smith table's, or a crafting table's, would make what is
    # folded, a stack of the calibre's at a time, or a load of a special round, out of the benches' reach. Those left on may
    # only make what is no cartridge. And nothing written may say what is folded, but which calibre it is folded into.
    bad = []
    for id_ in packs_ammo:
        space, path = id_.split(":", 1)
        file = data / space / "recipe" / (path + ".json")
        if not file.exists() or {"type": "neoforge:false"} not in json.loads(file.read_text(encoding="utf-8")).get("neoforge:conditions", []):
            bad.append(id_)
    if bad:
        sys.exit("these packs' recipes for ammunition are not put out of the way: " + ", ".join(bad))
    bad = [f"{id_} (no recipe of theirs for ammunition but the gun smith table's)" for id_ in config["left_on"] if id_ not in left_on]
    bad += [f"{id_} (makes {made})" for id_, made in left_on.items() if made not in config["not_rounds"]]
    if bad:
        sys.exit("gun_packs.json leaves on what is not a pack's recipe for what is no cartridge: " + ", ".join(bad))
    folded, table_files = naming(canon), data / "apoc_gunpacks" / "apoc_guns" / "calibre"
    bad = [f"{file.relative_to(out).as_posix()} ({m[0]})" for file in sorted(out.rglob("*")) if file.is_file() and table_files not in file.parents
           for m in [folded.search(file.read_text(encoding="utf-8"))] if m]
    if bad:
        sys.exit("these name what is folded into a calibre: " + ", ".join(bad))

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
    report(out, table, canon, rounds, took_ammo, everything, before, read, guns, was)
    for line in complaints:
        print("! " + line, file=sys.stderr)


def report(out, table, canon, rounds, took_ammo, everything, before, read, guns, was):
    """What the calibres change: of what is found, what it costs, where it is pressed, and what magazines are fed."""
    now = written(out)
    print(f"calibres: {sum(1 for of in table.values() if of['same'])} of {len(table)} have ammunition folded into them, "
          f"{len(canon)} kinds of it, {sum(len(of.get('rounds', {})) for of in table.values())} of which become special rounds")
    print("prices of what guns took that is folded, before and now:")
    for ammo in sorted(a for a in took_ammo if a in canon):
        print(f"  {ammo} {rounds.get(ammo, '-')} -> {canon[ammo]} {rounds.get(canon[ammo], '-')}  (guns: {len(took_ammo[ammo])})")
    print("new families of magazines: " + (", ".join(f"{a} {k} {'/'.join(map(str, h.values()))}" for (a, k), (_, h) in everything.items() if (a, k) not in before) or "none"))

    print("how likely ammunition is to be found (its weight in the lists), by calibre and tier: TaCZ's own lists + this mod's" + (", before -> now" if was else ""))
    theirs = {t: {} for t in TIERS}
    for t in TIERS:
        for e in pool(f"tacz/{t}_ammo.json")["items"]:
            a = e["item"]["components"]["minecraft:custom_data"]["AmmoId"]
            theirs[t][canon.get(a, a)] = theirs[t].get(canon.get(a, a), 0) + e.get("weight", 10)
    off = []
    for t in TIERS:
        then = {}
        for a, w in (was["ammo"][t] if was else {}).items():
            then[canon.get(a, a)] = then.get(canon.get(a, a), 0) + w
        for a in sorted(set(now["ammo"][t]) | set(then), key=lambda a: (a not in table, a)):
            repo, new, old = theirs[t].get(a, 0), now["ammo"][t].get(a, 0), then.get(a, 0)
            line = f"  {t:8} {a:32} {repo:g} + {new:g}" if not was else f"  {t:8} {a:32} {repo:g} + {old:g} = {repo + old:g} -> {repo:g} + {new:g} = {repo + new:g}"
            if was and abs(new - old) > 0.001 * (1 + sum(1 for b in was["ammo"][t] if canon.get(b, b) == a)):
                line += "  !"
                off.append(f"{a} {t}")
            print(line)
    if not was:
        print("  (with --was, as against what was written before)")
        return
    # Not how many rounds: a container buys what it holds with what it has to spend, so a find of something dearer gives
    # fewer; and no more than the most there is at a time.
    print("what one find of this mod's lists gives at most, by what is folded into it, before -> now (most x worth of one), where that changes:")
    for t in TIERS:
        for a, (most, each) in sorted(now["each"][t].items()):
            then = [(b, *of) for b, of in sorted(was["each"][t].items()) if canon.get(b, b) == a]
            if any((m, w) != (most, each) for _, m, w in then):
                print(f"  {t:8} {a:32} " + ", ".join(f"{b} {m}x{w:g}" for b, m, w in then) + f" -> {most}x{each:g}")

    # Magazines found, by the family the guns of each are now in.
    old_families = magazines.families(read, was["feeds"])
    for family, (of, holds) in old_families.items():
        old_families[family] = of, was["sizes"].get(family, holds)
    now_family = {gun: family for family, (of, _) in everything.items() for gun in of}

    def moved(family):
        to = {now_family[gun] for gun in old_families.get(family, ([], {}))[0] if gun in now_family}
        return to.pop() if len(to) == 1 else (canon.get(family[0], family[0]), family[1])

    print("how likely magazines are to be found, by tier, sort and family (that the guns of each are in now), of all sizes: TaCZ's own lists + this mod's, before -> now")
    for t in TIERS:
        for sort in magazines.WEIGHT:
            repo, old, new = {}, {}, {}
            for e in pool(f"magazines/{t}_{sort}.json")["items"]:
                w = e["item"]["components"]["apoc_guns:magazine"]
                repo[w["ammo"], w["kind"]] = repo.get((w["ammo"], w["kind"]), 0) + e["weight"]
            for (a, k, _), w in was["magazines"][t, sort].items():
                old[moved((a, k))] = old.get(moved((a, k)), 0) + w
            for (a, k, _), w in now["magazines"][t, sort].items():
                new[a, k] = new.get((a, k), 0) + w
            for family in sorted(set(old) | set(new)):
                r, o, n = repo.get(family, 0), old.get(family, 0), new.get(family, 0)
                line = f"  {t:8} {sort:6} {family[0] + ' ' + family[1]:40} {r:g} + {o:g} = {r + o:g} -> {r:g} + {n:g} = {r + n:g}"
                if abs(o - n) > 0.003 * (1 + sum(1 for (a, k, _) in was["magazines"][t, sort] if moved((a, k)) == family)):
                    line += "  !"
                    off.append(f"{family[0]} {family[1]} {t} {sort}")
                print(line)

    print("benches, of what guns took, before -> now (of the calibre's own):")
    mine_pressed = pressed([GUNS / "reloading"])
    for ammo in sorted(took_ammo):
        to = canon.get(ammo, ammo)
        then = was["pressed"].get(ammo) or mine_pressed.get(ammo) or ("found only" if ammo in was["values"] else "-")
        later = now["pressed"].get(to) or mine_pressed.get(to) or ("found only" if to in now["values"] else "-")
        if then != later or to != ammo:
            print(f"  {ammo} {then} -> {to} {later}")
    # This mod's copies of apoc-guns' own files take their place: one that changes may be one that apoc-guns changed since.
    print("copies of apoc-guns' own files (in data/apoc_guns), before -> now: " + (", ".join(
        f"{path} {'new' if path not in was['copies'] else 'gone' if path not in now['copies'] else 'changed'}"
        for path in sorted(set(was["copies"]) | set(now["copies"])) if was["copies"].get(path) != now["copies"].get(path)) or "the same"))

    print("magazines of pack guns that change, before -> now, by family:")
    moves = {}
    for gun in sorted(guns):
        then, later = (next((f"{a} {k} {'/'.join(map(str, h.values()))}" for (a, k), (of, h) in families.items() if gun in of), "none") for families in (old_families, everything))
        if then != later:
            moves.setdefault((then, later), []).append(gun)
    for (then, later), of in moves.items():
        print(f"  {then} -> {later}: {' '.join(of)}")
    print("magazines already made of a family that is folded: what a full one of each size becomes")
    for (ammo, kind), holds in sorted(was["sizes"].items()):
        if ammo not in canon:
            continue
        into = canon[ammo], kind
        if into not in everything:
            print(f"  {ammo} {kind}: there is no {into[0]} {kind}, so they stay as they are and are emptied by hand")
            continue
        sizes = everything[into][1]
        for size, n in holds.items():
            to = size if sizes.get(size, 0) >= n else next((s for s in magazines.SIZES if sizes.get(s, 0) >= n), magazines.SIZES[max(magazines.SIZES.index(s) for s in sizes)])
            print(f"  {ammo} {kind} {size} {n} -> {into[0]} {kind} {to} {sizes[to]}" + (f"  over-full by {n - sizes[to]}" if n > sizes[to] else ""))
    if off:
        print("! not as likely to be found as before: " + ", ".join(off), file=sys.stderr)


if __name__ == "__main__":
    main()
