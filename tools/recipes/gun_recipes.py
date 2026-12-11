"""Rewrites a TaCZ gun pack's recipes to want what is found in the ruins, at about what they cost now.

    python -I -X utf8 tools/recipes/gun_recipes.py PACK OUT

PACK is a gun pack's zip, or TaCZ's own jar, which is read as data and never unpacked or run. OUT is a folder of data:
OUT/<namespace>/recipe/<path>.json is written for the attachments in the pack, and for the guns of BLUEPRINTS that are in
it. Put in the resources of a mod or a data pack above TaCZ's own, they take the place of the pack's recipes; those for
what is in GONE_*, and for ammunition, are only in their way, so that there is none. Ammunition is pressed at apoc-guns'
reloading benches instead: OUT/<namespace>/apoc_guns/reloading/<path>.json says of what. They are all written for the
steel bench: which calibres the wooden one does is to be settled by hand. TaCZ's own are in apoc-guns already.

Every gun not in BLUEPRINTS is left as it is: apoc-trade prices guns by those recipes.

What the pack's own recipe costs, by the prices in docs/价值表, is what the new one is made to cost: first as much of what
is found as the rules below say, dearest first, then vanilla's materials for the rest. One that comes out more than a fifth
off, or wants something there is no price for, is reported, and the script fails.
"""

import argparse
import csv
import json
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PRICES = ROOT / "docs" / "价值表" / "原版和自带模块.csv"

# ---- the rules ------------------------------------------------------------------------------------------------------

# What is found goes into a recipe dearest first, so many at most, until SHARE of what it may cost is spent.
SHARE = 0.92
# The first thing on a list may go over that, so that a cheap scope still has its lens.
OVER = 1.1

FOUND = {
    "scope": [("optical_lens", 3), ("tool_set", 1), ("dry_batteries", 2), ("screw_tin", 2)],
    # Sights and scopes that do sums, or light up a reticle.
    "fire_control": [("optical_lens", 2), ("circuit_board", 2), ("electronic_parts", 2), ("dry_batteries", 2), ("screw_tin", 1)],
    # Those that see in the dark.
    "thermal": [("night_vision_tube", 1), ("electronic_parts", 2), ("dry_batteries", 2), ("screw_tin", 1)],
    "laser": [("circuit_board", 1), ("electronic_parts", 2), ("dry_batteries", 2), ("scrap_wiring", 2)],
    "muzzle": [("tool_set", 2), ("gun_oil", 2), ("screw_tin", 3)],
    "grip": [("tool_set", 1), ("gun_oil", 2), ("screw_tin", 3)],
    "stock": [("tool_set", 1), ("ballistic_fabric", 1), ("gun_oil", 1), ("screw_tin", 3)],
}
# Vanilla's for the rest, dearest first, so many at most.
FILLERS = {
    "scope": [("gold_ingot", 4), ("iron_ingot", 12), ("redstone", 4)],
    "fire_control": [("gold_ingot", 4), ("iron_ingot", 12), ("redstone", 4)],
    "thermal": [("gold_ingot", 4), ("iron_ingot", 12), ("redstone", 4)],
    "laser": [("iron_ingot", 12), ("redstone", 4)],
    "muzzle": [("gold_ingot", 12), ("iron_ingot", 12), ("copper_ingot", 4)],
    "grip": [("iron_ingot", 12), ("leather", 2), ("copper_ingot", 4)],
    "stock": [("iron_ingot", 12), ("leather", 2), ("copper_ingot", 4)],
    "gun": [("netherite_ingot", 4), ("gold_ingot", 64), ("iron_ingot", 256)],
}
# What looks through something has a pane of glass if it has no lens.
GLASS = ("scope", "fire_control")
# By the attachment's name, before its type: which list it goes by.
NAMED = [
    (r"(^|_)(ir|nv|thermal|flir)(_|$)", "thermal"),
    (r"xm157|xl50|uh1|exp3|eotech|holo|(^|_)55[0-9]($|_)", "fire_control"),
]
# The special guns that can be made, with a blueprint, and what of the ruins goes into each.
BLUEPRINTS = {
    "tacz:minigun": [("reactor_core", 4), ("radar_module", 4), ("mana_crystal", 4), ("circuit_board", 8), ("tool_set", 4)],
    "tacz:hm50b": [("reactor_core", 2), ("guidance_chip", 3), ("radar_module", 1), ("optical_lens", 4), ("tool_set", 4)],
    "tacz:rpg7": [("guidance_chip", 1), ("plastic_explosive", 1), ("circuit_board", 1)],
    "tacz:deagle_golden": [("mana_crystal", 1), ("gun_oil", 2)],
}

# A cartridge is brass and powder, as tags: what is in them, in apoc-guns' data, goes for either. By the cheapest.
BRASS, POWDER = ("#apoc_guns:cartridge_brass", "minecraft:copper_ingot"), ("#apoc_guns:propellant", "minecraft:gunpowder")
# Not to be made: what apoc-guns' own cartridges and magazines do is not to be had as an attachment.
GONE_ATTACHMENTS = r":ammo_mod_"
GONE_TYPES = {"extended_mag"}

# ---- prices ---------------------------------------------------------------------------------------------------------

# What a tag in a recipe comes to: the cheapest thing in it. Packs not made for 1.21 write forge: for c:.
TAGS = {
    "ingots/iron": "iron_ingot", "ingots/gold": "gold_ingot", "ingots/copper": "copper_ingot", "ingots/netherite": "netherite_ingot",
    "nuggets/iron": "iron_nugget", "nuggets/gold": "gold_nugget", "storage_blocks/iron": "iron_block", "storage_blocks/gold": "gold_block",
    "gems/diamond": "diamond", "gems/emerald": "emerald", "gems/lapis": "lapis_lazuli", "gems/amethyst": "amethyst_shard", "gems/quartz": "quartz",
    "gems/prismarine": "prismarine_crystals", "dusts/redstone": "redstone", "dusts/glowstone": "glowstone_dust", "gunpowders": "gunpowder",
    "gunpowder": "gunpowder", "glass_blocks": "glass", "glass": "glass", "glass_panes": "glass_pane", "leathers": "leather", "leather": "leather",
    "strings": "string", "string": "string", "rods/blaze": "blaze_rod", "rods/wooden": "stick", "ender_pearls": "ender_pearl", "slimeballs": "slime_ball",
    "slime_balls": "slime_ball", "obsidians": "obsidian", "obsidian": "obsidian", "stones": "stone", "cobblestones": "cobblestone", "nether_stars": "nether_star",
    "logs": "oak_log", "planks": "oak_planks", "wool": "white_wool", "coals": "coal",
}
STEP = 1.05  # apoc-trade: each step of crafting adds a twentieth
OFF = 0.2


class Unknown(Exception):
    pass


def prices():
    with open(PRICES, encoding="utf-8-sig", newline="") as f:
        return {row["ID"]: float(row["价值"]) for row in csv.DictReader(f) if row["价值"]}


def full(name):
    return name if ":" in name else "minecraft:" + name


def cost(material, price):
    """What one line of a recipe comes to: the cheapest of what will do."""
    of = material["item"]
    return min(each(one, price) for one in (of if isinstance(of, list) else [of])) * material.get("count", 1)


def each(of, price):
    if "tag" in of:
        space, path = full(of["tag"]).split(":", 1)
        if space not in ("c", "forge", "minecraft") or path not in TAGS:
            raise Unknown("#" + of["tag"])
        item = full(TAGS[path])
    elif "item" in of:
        item = full(of["item"])
    else:
        raise Unknown(json.dumps(of))
    if item not in price:
        raise Unknown(item)
    return price[item]


# ---- the pack -------------------------------------------------------------------------------------------------------

# Only names that cannot lead out of the folder written to: what a file is called comes from the pack.
PART = r"[a-z0-9_-][a-z0-9_.-]*"
NAME = re.compile(rf"(?:^|/)data/({PART})/(recipes?|index/attachments)/({PART}(?:/{PART})*)\.json$")
# What a pack has for another Minecraft than this one.
ELSEWHERE = re.compile(r"(?:^|/)compat_(?!1_21_1/)")
BIGGEST = 1 << 20


def read_json(text):
    """Gun packs' JSON has comments in it, and commas too many. Quoted strings are left alone."""
    text = re.sub(r'("(?:\\.|[^"\\])*")|//[^\n]*|/\*.*?\*/', lambda m: m[1] or "", text, flags=re.S)
    text = re.sub(r'("(?:\\.|[^"\\])*")|,(\s*[}\]])', lambda m: m[1] or m[2], text, flags=re.S)
    return json.loads(text)


def read_pack(path):
    """The pack's recipes, and the types of its attachments, by id; and what could not be read."""
    recipes, types, bad = {}, {}, []
    with zipfile.ZipFile(path) as pack:
        # TaCZ for 1.21 reads what a pack has for it in compat_1_21_1 rather than what it has for others.
        for entry in sorted(pack.namelist(), key=lambda n: "compat_1_21_1/" in n):
            m = NAME.search(entry)
            if not m or ELSEWHERE.search(entry):
                continue
            space, kind, name = m.groups()
            # TaCZ's own jar has recipes of other sorts too.
            try:
                if pack.getinfo(entry).file_size > BIGGEST:
                    raise ValueError("too big")
                data = read_json(pack.read(entry).decode("utf-8-sig"))
            except ValueError as e:
                bad.append(f"{entry}: {e}")
                continue
            if kind == "index/attachments":
                types[f"{space}:{name}"] = data.get("type")
            elif str(data.get("type", "")).endswith("gun_smith_table_crafting"):
                recipes[f"{space}:{name}"] = data
    return recipes, types, bad


# ---- a recipe -------------------------------------------------------------------------------------------------------


def rule(attachment, types):
    name = attachment.split(":", 1)[1]
    for pattern, kind in NAMED:
        if re.search(pattern, name):
            return kind
    kind = types.get(attachment)
    if kind not in FOUND:
        raise Unknown(f"the type {kind} of {attachment}")
    return kind


def make(target, found, fillers, price, exact=False):
    """Things worth about target altogether: (id, count), those found first."""
    out, spent = [], 0.0
    for i, (name, most) in enumerate(found):
        item = "apoc_raid:" + name
        worth = price[item]
        n = most if exact else min(most, int((target * SHARE - spent) / worth))
        if n <= 0 and i == 0 and not exact and worth <= target * OVER:
            n = 1
        if n > 0:
            out.append((item, n))
            spent += n * worth
    if not out:
        item = "apoc_raid:" + min((name for name, _ in found), key=lambda name: price["apoc_raid:" + name])
        out, spent = [(item, 1)], price[item]
    for i, (name, most) in enumerate(fillers):
        item = full(name)
        worth, last = price[item], i == len(fillers) - 1
        left = target - spent
        n = min(most, round(left / worth) if last else int(left / worth))
        # A single one of something dear, when the rest can be made up of cheaper things, only clutters.
        if n > 0 and not (n == 1 and i == 0 and len(fillers) > 2):
            out.append((item, n))
            spent += n * worth
    return out, spent


def gone(kind, made, types):
    if kind == "ammo":
        return made.startswith("tacz:")  # apoc-guns presses that
    return kind == "attachment" and (re.search(GONE_ATTACHMENTS, made) or types.get(made) in GONE_TYPES)


def cartridge(recipe, target, price):
    """As many charges of powder as the pack wants, and brass for the rest."""
    powder = sum(m.get("count", 1) for m in recipe["materials"] if isinstance(m["item"], dict) and "gunpowder" in json.dumps(m["item"]))
    powder = powder or max(1, round(target / 5 / price[POWDER[1]]))
    brass = max(1, round((target - powder * price[POWDER[1]]) / price[BRASS[1]]))
    return [(BRASS[0], brass), (POWDER[0], powder)], brass * price[BRASS[1]] + powder * price[POWDER[1]]


NONE = '{\n  "neoforge:conditions": [{ "type": "neoforge:false" }]\n}\n'


def write(out, id_, text, kind="recipe"):
    space, path = id_.split(":", 1)
    file = out / space / kind / (path + ".json")
    if not file.resolve().is_relative_to(out.resolve()):
        sys.exit(f"{id_} would be written outside {out}")
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(text, encoding="utf-8", newline="\n")


def rewrite(pack, out, price):
    """Returns what was written, each as (how, what it makes, what that cost, costs now, the difference, of what); and what was not."""
    recipes, types, bad = read_pack(pack)
    rows = []
    for id_, recipe in sorted(recipes.items()):
        result = recipe["result"]
        made = full(result.get("id", ""))
        kind = result.get("type")
        if kind == "ammo" and id_.startswith("tacz:"):
            continue  # apoc-guns takes TaCZ's own away
        if gone(kind, made, types):
            write(out, id_, NONE)
            rows.append(("gone", made, 0, 0, 0, []))
            continue
        if kind == "gun" and made not in BLUEPRINTS or kind not in ("gun", "attachment", "ammo"):
            continue
        try:
            target = sum(cost(m, price) for m in recipe["materials"])
            if kind == "gun":
                how = "blueprint"
                materials, spent = make(target, BLUEPRINTS[made], FILLERS["gun"], price, exact=True)
            elif kind == "ammo":
                how = "ammo"
                materials, spent = cartridge(recipe, target, price)
            else:
                how = rule(made, types)
                materials, spent = make(target, FOUND[how], FILLERS[how], price)
                if how in GLASS and all(item != "apoc_raid:optical_lens" for item, _ in materials):
                    materials.append(("minecraft:glass_pane", 1))
                    spent += price["minecraft:glass_pane"]
        except Unknown as e:
            bad.append(f"{id_}: no price, or rule, for {e}")
            continue
        off = spent / target - 1
        if abs(off) > OFF:
            bad.append(f"{id_}: {spent:g} rather than {target:g}")
        rows.append((how, made, target * STEP, spent * STEP, off, materials))
        if kind == "ammo":
            (brass, sheets), (powder, charges) = materials
            write(out, id_, NONE)
            only = {"neoforge:conditions": recipe["neoforge:conditions"]} if "neoforge:conditions" in recipe else {}
            write(out, id_, json.dumps({**only, "bench": "steel", "ammo": [made], "box": result.get("count", 1),
                                             "casing": {"of": {"tag": brass[1:]}, "count": sheets},
                                             "powder": {"of": {"tag": powder[1:]}, "count": charges}}, indent=2) + "\n", "apoc_guns/reloading")
            continue
        conditions = [{"type": "neoforge:mod_loaded", "modid": "tacz"}] + recipe.get("neoforge:conditions", [])
        lines = ",\n".join("    " + json.dumps({"item": {"tag": i[1:]} if i.startswith("#") else {"item": i}, "count": n}) for i, n in materials)
        write(out, id_,
              f'{{\n  "neoforge:conditions": {json.dumps(conditions)},\n'
              '  "type": "tacz:gun_smith_table_crafting",\n'
              f'  "materials": [\n{lines}\n  ],\n  "result": {json.dumps(result, ensure_ascii=False)}\n}}\n')
    return rows, bad


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("pack", type=Path)
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    rows, bad = rewrite(args.pack, args.out, prices())
    for how, made, was, now, off, materials in sorted(rows):
        what = ", ".join(f"{item.split(':', 1)[1]} x{n}" for item, n in materials)
        print(f"{how:12} {made:38} {was:8.2f} -> {now:8.2f} {off:+6.1%}  {what}")
    print(f"{len(rows)} recipes")
    for line in bad:
        print("! " + line, file=sys.stderr)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
