"""Writes the looks of the land (apoc-land): what each is, the biomes of the game it takes, its weather and colours, ground, plants and trees.

    python tools/land/land.py            writes apoc-land/src/main/resources; run twice, the second time changes nothing

One look is a dict below. What is generated is not edited by hand."""
import json, os

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "apoc-land", "src", "main", "resources")
F = "apoc_facility:"


def state(name, **with_):
    return {"Name": name if ":" in name else F + name, **({"Properties": with_} if with_ else {})}


def grow(name, weight=1, any=(), cells=None, **with_):
    out = {"block": name if ":" in name else F + name}
    if weight != 1: out["weight"] = weight
    if with_: out["with"] = with_
    if any: out["any"] = list(any)
    if cells: out["cells"] = cells
    return out


SILVER = grow("silver_grass", any=["facing"], cells=[{"part": "0"}, {"part": "1"}])
WEEDS, SHRUB, LITTER, MOSS = grow("weeds", any=["variant", "facing"]), grow("shrub"), grow("leaf_litter"), grow("moss_carpet_patch")
DEAD_BUSH = grow("minecraft:dead_bush")
LEAVES, PINE, WITHERED, TRUNK = state("town_leaves"), state("town_leaves_pine"), state("town_leaves_withered"), state("town_trunk")


def patch(block, patch, chance): return {"block": state(block), "patch": patch, "chance": chance}
def cover(things, patch=8, chance=0.0, fill=.8, rest=0.0): return {"things": things if isinstance(things, list) else [things], "patch": patch, "chance": chance, "fill": fill, "rest": rest}


def stand(shape, every, chance, lowest, highest, leaves=(), rest=0.0, wide=48, trunk=TRUNK):
    return {"shape": shape, "trunk": trunk, "leaves": list(leaves), "every": every, "chance": chance, "rest": rest, "wide": wide, "lowest": lowest, "highest": highest}


GREY = {"sky": "#a3b0b4", "fog": "#b7bfbc", "water": "#5b6d64", "water_fog": "#27312c", "grass": "#7f8a68", "foliage": "#74805f"}

def haze(colour, visibility, falloff, sky, night=.1, grade=None, **more):
    return {**({"grade": grade} if grade else {}), "haze": {"color": colour, "visibility": visibility, "falloff": falloff, "sky": sky, "indoor": 8, "indoor_density": .4}, "night": night, **more}


# The air over each (apoc-fx's atmospheres): how far one sees at the height of the sea, and how fast it clears above: mist lies in the valleys.
AIR = {
    "wild_grass": haze("#c0c8c3", 512, 60, .35),
    "mist_wood": haze("#b8c3be", 190, 44, .6),
    "cedar_hills": haze("#b1bdb9", 200, 50, .6),
    "dead_wood": haze("#aca79b", 210, 60, .6, grade={"saturation": .85, "wash": "#8f897c", "wash_amount": .05}),
    "cracked_flats": haze("#c8cdc7", 160, 14, .45),
    "ash_waste": haze("#978f86", 150, 90, .85, grade={"saturation": .75, "wash": "#847c72", "wash_amount": .08},
                      particles=[{"shape": "flake", "color": "#57524c", "alpha": .8, "size": [.03, .06], "count": 900, "radius": 16, "fall": .35, "wind": 1, "flutter": .6},
                                 {"shape": "flake", "color": "#8a847b", "alpha": .35, "size": [.08, .2], "count": 60, "radius": 14, "fall": .25, "wind": .9, "flutter": 1}],
                      wind={"direction": 250, "speed": .8, "gust": .4, "gust_period": 260}),
}

# What is heard there now and then besides its wind (tools/audio, land.py), and how likely in each tick.
HEARD = {"mist_wood": ("drip", .012), "cedar_hills": ("wood", .003), "dead_wood": ("wood", .005)}

LOOKS = {
    "wild_grass": dict(
        name=("Wild grassland", "荒草野"),
        biomes="plains sunflower_plains meadow savanna savanna_plateau windswept_savanna mushroom_fields",
        climate=(True, .75, .5), colours=GREY,
        ground=dict(top="town_turf", patches=[patch("town_soil", 11, .35)], under="town_soil", depth=2),
        cover=[cover(SILVER, 15, .5, .7), cover(WEEDS, 6, .5, .6, .1), cover(SHRUB, 18, .2, .25)],
        trees=[stand("broadleaf", 16, .14, 4, 6, [LEAVES, LEAVES, WITHERED], .02, 96), stand("dead", 16, .05, 4, 7)]),
    "mist_wood": dict(
        name=("Misty wood", "雾林"),
        biomes="forest cherry_grove",
        climate=(True, .7, .8), colours=GREY | {"sky": "#9fabac", "fog": "#aeb8b4"},
        ground=dict(top="town_turf", patches=[patch("town_soil", 9, .5)], under="town_soil", depth=2),
        cover=[cover(LITTER, 7, .6, .6), cover(SHRUB, 8, .45, .45, .01), cover(WEEDS, 5, .5, .6, .07), cover(MOSS, 9, .3, .7)],
        trees=[stand("broadleaf", 6, .9, 5, 9, [LEAVES] * 6 + [WITHERED], .35, 40), stand("dead", 11, .3, 5, 9, [WITHERED]), stand("log", 13, .3, 3, 6)]),
    "cedar_hills": dict(
        name=("Cedar hills", "雾杉岭"),
        biomes="birch_forest taiga old_growth_pine_taiga old_growth_spruce_taiga windswept_forest",
        climate=(True, .7, .8), colours=GREY | {"sky": "#98a5a8", "fog": "#a9b4b1"},
        ground=dict(top="town_soil", patches=[patch("town_turf", 12, .4)], under="town_soil", depth=2),
        cover=[cover(MOSS, 8, .5, .8), cover(LITTER, 9, .5, .45), cover([SHRUB, WEEDS], 9, .3, .3, .02)],
        trees=[stand("cedar", 5, .95, 11, 19, [PINE], .45, 44), stand("stump", 12, .3, 1, 2), stand("log", 14, .25, 4, 7)]),
    "dead_wood": dict(
        name=("Dead wood", "枯林"),
        biomes="dark_forest old_growth_birch_forest flower_forest jungle sparse_jungle bamboo_jungle",
        climate=(True, .65, .4), colours=GREY | {"sky": "#a39f97", "fog": "#aba79c", "grass": "#8a8468", "foliage": "#85795c"},
        ground=dict(top="town_soil", patches=[patch("town_turf", 14, .15), patch("minecraft:coarse_dirt", 9, .3)], under="town_soil", depth=2),
        cover=[cover(LITTER, 8, .7, .7, .08), cover(DEAD_BUSH, 12, .3, .15, .015), cover(WEEDS, 9, .2, .3)],
        trees=[stand("dead", 5, .8, 4, 11, [WITHERED], .3, 44), stand("log", 9, .4, 3, 6), stand("stump", 8, .35, 1, 3)]),
    "cracked_flats": dict(
        name=("Cracked flats", "龟裂滩"),
        biomes="swamp mangrove_swamp",
        climate=(True, .8, .4), colours=GREY | {"sky": "#adb3b0", "fog": "#bcc1bb", "water": "#5e6455", "water_fog": "#2c2f26"},
        ground=dict(top="minecraft:packed_mud", patches=[patch("town_soil", 12, .5)], under="town_soil", depth=2),
        cover=[cover(SILVER, 9, .3, .5), cover(DEAD_BUSH, 14, .3, .1, .01), cover(WEEDS, 7, .2, .4)],
        trees=[stand("dead", 13, .35, 3, 6, rest=.05), stand("log", 15, .2, 3, 5)]),
    "ash_waste": dict(
        name=("Ash waste", "灰烬荒地"),
        biomes="desert badlands eroded_badlands wooded_badlands",
        climate=(False, .95, 0), colours=GREY | {"sky": "#8d867e", "fog": "#978f86", "water": "#54534c", "water_fog": "#242320", "grass": "#7d7666", "foliage": "#766d5b"},
        ground=dict(top="minecraft:gravel", patches=[patch("minecraft:tuff", 13, .45)], under="minecraft:tuff", depth=4),
        cover=[cover(DEAD_BUSH, 16, .3, .06, .004)],
        trees=[stand("dead", 9, .55, 2, 7, rest=.04, wide=64), stand("stump", 7, .3, 1, 2)]),
}

# What the game strews on those lands and is not to come any more: its bright trees, flowers and grass, and its wells.
STRIP = """patch_tall_grass patch_tall_grass_2 patch_sunflower trees_plains flower_plains patch_grass_plain flower_meadow trees_meadow trees_savanna
flower_warm patch_grass_savanna trees_windswept_savanna flower_default patch_grass_normal mushroom_island_vegetation forest_flowers trees_birch_and_oak
patch_grass_forest trees_birch flower_cherry trees_cherry patch_large_fern trees_taiga patch_grass_taiga_2 patch_grass_taiga patch_berry_common
patch_dead_bush trees_old_growth_pine_taiga trees_old_growth_spruce_taiga trees_windswept_forest patch_grass_badlands dark_forest_vegetation birch_tall
flower_forest_flowers trees_flower_forest flower_flower_forest bamboo_light trees_jungle patch_grass_jungle vines patch_melon trees_sparse_jungle
patch_melon_sparse bamboo bamboo_vegetation trees_swamp flower_swamp trees_mangrove patch_dead_bush_2 patch_cactus_desert patch_dead_bush_badlands
patch_cactus_decorated trees_badlands patch_pumpkin patch_waterlily desert_well""".split()

EARTH = "grass_block calcite dirt coarse_dirt podzol mycelium rooted_dirt mud muddy_mangrove_roots sand red_sand sandstone red_sandstone #terracotta".split()
GROUND = ["town_turf", "town_soil"] + ["minecraft:" + b for b in "grass_block dirt coarse_dirt podzol gravel tuff packed_mud mud".split()]

# On top of the game's own land, as the yards of buildings have it too; and all that nature has on top: what else is there was built.
TOPS = "grass_block podzol mycelium sand red_sand".split()
NATURAL = ["#minecraft:" + t for t in "overworld_carver_replaceables logs leaves".split()] + ["#apoc_land:ground"] + ["minecraft:" + b for b in "ice blue_ice snow_block moss_block clay lava magma_block obsidian mossy_cobblestone cactus melon pumpkin bamboo brown_mushroom_block red_mushroom_block mushroom_stem".split()]


def write(path, data):
    path = os.path.join(ROOT, *path.split("/")); text = json.dumps(data, ensure_ascii=False, indent=2) + "\n"
    if os.path.exists(path) and open(path, encoding="utf-8").read() == text: return 0
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f: f.write(text)
    return 1


def main():
    n, D = 0, "data/apoc_land/"
    names = {"en_us": {}, "zh_cn": {}}
    for id, l in LOOKS.items():
        biomes = ["minecraft:" + b for b in l["biomes"].split()]
        n += write(f"{D}tags/worldgen/biome/{id}.json", {"values": biomes})
        g = l["ground"]
        n += write(f"{D}apoc_land/look/{id}.json", {"biomes": f"#apoc_land:{id}", "ground": {"top": state(g["top"]), "patches": g["patches"], "under": state(g["under"]), "depth": g["depth"]}, "cover": l["cover"], "trees": l["trees"], "air": f"apoc_land:{id}"})
        n += write(f"assets/apoc_land/apoc_fx/atmosphere/{id}.json", AIR[id])
        rain, warm, wet = l["climate"]
        n += write(f"{D}neoforge/biome_modifier/{id}.json", {
            "type": "apoc_land:land", "biomes": f"#apoc_land:{id}", "climate": {"rain": rain, "temperature": warm, "downfall": wet}, "colours": l["colours"],
            **({"air": l["air"]} if "air" in l else {}), "wind": f"apoc_land:air.{id}",
            **({"sound": {"sound": f"apoc_land:{HEARD[id][0]}", "tick_chance": HEARD[id][1]}} if id in HEARD else {}), "without": ["creature"], "strip": "#apoc_land:bright"})
        for b in biomes:
            for i, lang in enumerate(names): names[lang]["biome." + b.replace(":", ".")] = l["name"][i]
    n += write(f"{D}tags/worldgen/placed_feature/bright.json", {"values": ["minecraft:" + f for f in STRIP]})
    n += write(f"{D}tags/block/earth.json", {"values": ["#minecraft:" + b[1:] if b[0] == "#" else "minecraft:" + b for b in EARTH]})
    n += write(f"{D}tags/block/tops.json", {"values": ["minecraft:" + b for b in TOPS]})
    n += write(f"{D}tags/block/natural.json", {"values": NATURAL})
    n += write(f"{D}tags/block/ground.json", {"values": [b if ":" in b else F + b for b in GROUND]})
    for f in ("ground", "cover"):
        n += write(f"{D}worldgen/configured_feature/{f}.json", {"type": f"apoc_land:{f}", "config": {}})
        n += write(f"{D}worldgen/placed_feature/{f}.json", {"feature": f"apoc_land:{f}", "placement": []})
    # Added by one rule for all: the game wants all features in one order in every biome, and other mods' rules may come between two of ours.
    n += write(f"{D}tags/worldgen/biome/land.json", {"values": [f"#apoc_land:{id}" for id in LOOKS]})
    n += write(f"{D}neoforge/biome_modifier/land.json", {"type": "apoc_land:land", "biomes": "#apoc_land:land", "add": {"local_modifications": "apoc_land:ground", "vegetal_decoration": "apoc_land:cover"}})
    loud = lambda name, volume, **more: {"name": f"apoc_land:{name}", "volume": volume, **more}
    n += write("assets/apoc_land/sounds.json", {
        **{f"air.{id}": {"sounds": [loud(f"air/{id}", .8, stream=True)]} for id in LOOKS},
        "drip": {"sounds": [loud(f"drop{i}", .35) for i in range(1, 6)]},
        "wood": {"sounds": [loud(f"creak{i}", .3) for i in range(1, 6)] + [loud(f"snap{i}", .35) for i in range(1, 5)]}})
    for lang, of in names.items(): n += write(f"assets/minecraft/lang/{lang}.json", of)
    print(n, "written")


if __name__ == "__main__": main()
