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
WEEDS, SHRUB, LITTER, MOSS, FERN = grow("weeds", any=["variant", "facing"]), grow("shrub"), grow("leaf_litter"), grow("moss_carpet_patch"), grow("fern", any=["variant"])
HALVES = [{"half": "lower"}, {"half": "upper"}]
TALL, REEDS = grow("tall_dry_grass", cells=HALVES), grow("dead_reeds", cells=HALVES)
DRY, BUSH, TWIGS, ASH = (grow(b, any=["facing"]) for b in ("dry_grass", "dry_bush", "twigs", "ash_cover"))
LEAVES, PINE, WITHERED, TRUNK = state("town_leaves"), state("town_leaves_pine"), state("town_leaves_withered"), state("town_trunk")
BARE, CHARRED, BIRCH = state("bare_trunk"), state("charred_trunk"), state("birch_trunk")
SNOWY, DRIFT, SASA = state("snowy_leaves"), state("snow_drift", layers="1"), grow("dwarf_bamboo", any=["facing"])
BRANCH = {"town_trunk": state("town_branch"), "bare_trunk": state("bare_branch"), "charred_trunk": state("charred_branch"), "birch_trunk": state("birch_branch")}


def patch(block, patch, chance, where=None):
    """{@code where}: "steep", on the edges of steps where the land is steep, and down them: rock that shows, moss that hangs over."""
    return {"block": state(block), "patch": patch, "chance": chance, **({"where": where} if where else {})}


def paths(block, apart, wide, step=None, worn=0.0): return {"block": state(block), "apart": apart, "wide": wide, **({"step": state(step)} if step else {}), **({"worn": worn} if worn else {})}


def cover(things, patch=8, chance=0.0, fill=.8, rest=0.0, on=(), near=None, at=None):
    """{@code on}: the only ground it is on; {@code near}: blocks and how near to one of them it keeps; {@code at}: only on the
    "edge" of the land's steps or at their "foot". A hillside is steps of whole blocks: what grows there breaks their lines."""
    return {"things": things if isinstance(things, list) else [things], "patch": patch, "chance": chance, "fill": fill, "rest": rest, **({"on": [F + b for b in on]} if on else {}), **({"near": {"blocks": near[0], "within": near[1]}} if near else {}), **({"at": at} if at else {})}


def stand(shape, every, chance, lowest, highest, leaves=(), rest=0.0, wide=48, trunk=TRUNK):
    return {"shape": shape, "trunk": trunk, "branch": BRANCH[trunk["Name"][len(F):]], "leaves": list(leaves), "every": every, "chance": chance, "rest": rest, "wide": wide, "lowest": lowest, "highest": highest}


def fallen(every, chance, lowest, highest, trunk):
    """What lies in a wood: every other one a mere log, the rest whole trees that came down."""
    return [stand("log", every, chance / 2, lowest, highest, trunk=trunk), stand("fallen", every, chance / 2, 5, 9, trunk=trunk)]


def old(shape, kind, every, chance, lowest, highest, leaves=(), trunk=TRUNK, bare=.55, room=2, first=None, before=None):
    """An old tree, wider than a block: "great" a conifer, "elder" a broad one, "snag" one that is dead and broken off. {@code kind}: of which parts it is put together
    (tools/structures/wild/old_woods.py), {@code first} the lowest length of its trunk, if that is another; none: four trunks in a square. No other tree stands within {@code room}
    of its ground. {@code before}: what lies before it."""
    part = lambda what, k: f"apoc_land:pieces/old_{what}_{k}"
    return {**stand(shape, every, chance, lowest, highest, leaves, chance, trunk=trunk), "bare": bare, "room": room, **({"before": before} if before else {}),
            **({"parts": {"roots": part("roots", kind), **({"first": part("trunk", first)} if first else {}), "trunk": part("trunk", kind), **({"top": part("top", kind)} if shape != "elder" else {})}} if kind else {})}


def strewn(names, every, chance, slope=2, room=2):
    """Single things of several blocks. They are to be come upon: a look has three kinds at most, and from four places of five one sees one or none (LandScenes counts it)."""
    return {"templates": ["apoc_land:pieces/" + n for n in names.split()], "every": every, "chance": chance, "rest": chance, "slope": slope, "room": room}


GREY = {"sky": "#a3b0b4", "fog": "#b7bfbc", "water": "#5b6d64", "water_fog": "#27312c", "grass": "#7f8a68", "foliage": "#74805f"}

# What is left of the light at night: blue, and more of it on the haze than on the clouds, so that a wood stands black before it.
NIGHT, NIGHT_SKY = "#38404f", "#333847"


def haze(colour, visibility, falloff, sky, night=NIGHT, grade=None, **more):
    return {**({"grade": grade} if grade else {}), "haze": {"color": colour, "visibility": visibility, "falloff": falloff, "sky": sky, "indoor": 8, "indoor_density": .4}, "night": night, **more}


# The air over each (apoc-fx's atmospheres): how far one sees at the height of the sea, and how fast it clears above.
# The sky is overcast everywhere: haze's last number is how much of it is covered where there are no clouds, under a shader pack.
# What drifts in the air is as light as the haze: by night the down of the grass is not to be seen.
def clouds(dark, light, cover, amount=.9, night=NIGHT_SKY, shade=0.0):
    """{@code shade}: how far the open land is lighter and darker under them, in patches that go over it."""
    return {"dark": dark, "light": light, "cover": cover, "amount": amount, "night": night, **({"shade": shade} if shade else {})}


def mist(colour, density, height, patch, cover, day, night=1, pool="never", drift=.3, far=None):
    """On the ground in patches; {@code pool}: when it fills the low ground; {@code far}: there is none further off (96, if it says nothing). Nothing here can hide a man 30 off by more than half (MistMath)."""
    return {"color": colour, "density": density, "height": height, "patch": patch, "cover": cover, "drift": drift, **({"far": far} if far else {}), "day": day, "night": night, "pool": pool}


def flakes(colour, alpha, size, count, radius, fall, **more): return {"shape": "flake", "color": colour, "alpha": alpha, "size": size, "count": count, "radius": radius, "fall": fall, **more}


MOTES = flakes("#cdd3c4", .4, [.012, .03], 160, 12, .02, flutter=.6, roofed=False)
# Magic in the air: few, to be noticed and not counted.
SPARKS = flakes("#86d8c8", 1, [.02, .045], 36, 20, -.03, blend="add", flutter=1, roofed=False, pulse=.9, halo=.25, above=3)
ASHES = {"saturation": .8, "wash": "#c9c096", "wash_amount": .06}
AIR = {
    "wild_grass": haze("#c0c8c3", 512, 60, .9, particles=[flakes("#d8d4c0", .8, [.03, .06], 80, 14, .06, wind=1, flutter=.7)],
                       wind={"direction": 290, "speed": 1.1, "gust": .5, "gust_period": 220}, clouds=clouds("#a0acb1", "#e2e8e8", .55, shade=1), mist=mist("#dbe2de", .12, .7, 46, .35, .4, pool="dawn")),
    "mist_wood": haze("#b8c3be", 220, 44, .94, particles=[MOTES, SPARKS | {"day": 0}], clouds=clouds("#a5b2b4", "#eaefee", .5), mist=mist("#d6dfdb", .14, .8, 34, .5, .8, pool="always")),
    "cedar_hills": haze("#b1bdb9", 230, 50, .93, particles=[MOTES], clouds=clouds("#a1aeb1", "#e8eeed", .5), mist=mist("#d2dcd8", .12, .9, 40, .5, .9, pool="always")),
    "dead_wood": haze("#a8a6ad", 250, 40, .93, grade={"saturation": .85, "wash": "#8b8894", "wash_amount": .06, "exposure": -.1}, clouds=clouds("#6b707d", "#ccd1db", .6, night="#21242b"), mist=mist("#e0d9f0", .4, .7, 26, .45, 1)),
    "cracked_flats": haze("#c8cdc7", 260, 16, .92, clouds=clouds("#59656d", "#b4bfc3", .62, .95, shade=.5), mist=mist("#e4e8e4", .45, .8, 22, .38, .9)),
    "ash_waste": haze("#d8cfa8", 210, 90, .95, night="#383838", grade=ASHES, particles=[flakes("#57524c", .8, [.03, .06], 900, 16, .35, wind=1, flutter=.6), flakes("#8a847b", .35, [.08, .2], 60, 14, .25, wind=.9, flutter=1)],
                      wind={"direction": 250, "speed": .8, "gust": .4, "gust_period": 260}, clouds=clouds("#9c916e", "#eddfb4", .5, night="#383838", shade=.5), mist=mist("#e8dfbd", .12, .8, 60, .35, 1, .6, drift=1.6)),
}
# Looks within a look, which come with their own ground: the grove of old cedars, the fen that glows. {@code hush}: the wind goes.
AIR["cedar_grove"] = AIR["cedar_hills"] | haze("#a9bab0", 240, 50, .93, grade={"tint": "#f1f8f2", "saturation": 1.05, "exposure": -.2}, particles=[MOTES, SPARKS], mist=mist("#c2d3ca", .12, .9, 40, .65, .9, pool="always"), hush=.8)
AIR["seep_fen"] = AIR["cracked_flats"] | {"particles": [SPARKS | {"day": .3}], "mist": mist("#c4d6cf", .07, .6, 30, .5, 1)}
# And the air of single places (4.4.3 of the wild's specification), over a look's and as whole as it.
AIR["shrine"] = AIR["cedar_grove"] | {"mist": AIR["cedar_grove"]["mist"] | {"density": .06}}
AIR["yard"] = haze("#7b7a90", 210, 70, .9, grade={"saturation": .9, "wash": "#7276a2", "wash_amount": .08}, particles=[flakes("#a9d4e6", 1, [.02, .045], 40, 16, -.3, blend="add", flutter=.8, halo=.25)],
                   flash={"per_minute": 1, "brightness": .25, "color": "#cfc8ff"}, clouds=clouds("#3a3e54", "#9c97ac", .62, .95), mist=mist("#a9a3ba", .1, .7, 44, .45, 1))
AIR["lake"] = haze("#b6c0c1", 260, 60, .93, clouds=clouds("#89959c", "#ccd5d8", .55), mist=mist("#dbe4e2", .1, .9, 48, .5, 1, pool="always"), hush=.8)

# The snow country: a white sky low over a white land, fine snow always in the air, and the wind held down, the more the further in. On the heights it is let go.
SNOWS = {"saturation": .92, "tint": "#f3f6fa"}
AIR["snow_field"] = haze("#cdd6da", 400, 70, .93, grade=SNOWS, particles=[flakes("#f4f7f8", .9, [.02, .05], 260, 16, .16, wind=1, flutter=.7)],
                         wind={"direction": 300, "speed": .7, "gust": .5, "gust_period": 300}, clouds=clouds("#98a5ae", "#dbe3e7", .68), mist=mist("#e4ebee", .1, .6, 60, .35, .7, pool="dawn", drift=.9), hush=.4)
AIR["snow_wood"] = haze("#bfcacf", 200, 42, .94, grade=SNOWS, particles=[flakes("#f4f7f8", .9, [.02, .045], 170, 14, .13, wind=.4, flutter=.9)],
                        clouds=clouds("#95a2aa", "#d8e0e4", .62), mist=mist("#dbe4e8", .13, .9, 40, .5, .9, pool="always"), hush=.65)
AIR["high_snow"] = haze("#b9c5cc", 260, 130, .95, grade=SNOWS, particles=[flakes("#f4f7f8", .85, [.02, .05], 620, 18, .2, wind=1, flutter=.5)],
                        wind={"direction": 300, "speed": 2.1, "gust": .5, "gust_period": 160}, clouds=clouds("#76838d", "#c9d2d8", .7), mist=mist("#dfe7eb", .12, .7, 52, .4, 1, drift=2))

# The seas. The haze lies on the water and is thin a few storeys up (its falloff): of a ship far off one sees the masts and not the waterline. No low ground, so nothing pools.
# On the open sea a dark sky, light only along the edge of it, and spray in the air; a bank of fog here and there within it; over the ice a lighter one, and the light comes from below.
# The game's ice is bluer than anything else we have, and violet by night: so the ice takes more of the colour out than any land does.
AIR["grey_sea"] = haze("#bac5c7", 420, 40, .9, grade={"saturation": .92, "tint": "#f2f6f5"}, particles=[flakes("#dfe6e6", .35, [.01, .025], 90, 14, .05, wind=1, flutter=.5)],
                       wind={"direction": 300, "speed": 1.6, "gust": .4, "gust_period": 260}, clouds=clouds("#72828a", "#bdcacd", .64, .92), mist=mist("#d3dcdc", .09, 1.4, 56, .35, .6, drift=1.2, far=160))
AIR["fog_bank"] = haze("#c2cbca", 150, 12, .95, grade=AIR["grey_sea"]["grade"], wind={"direction": 300, "speed": .4, "gust": .4, "gust_period": 260}, clouds=clouds("#9ba8ac", "#c8d1d1", .5, .6), mist=mist("#d3dcdc", .2, 2, 40, .75, 1, drift=.4, far=160))
AIR["ice_sea"] = haze("#c6d0d5", 320, 30, .92, grade={"saturation": .75, "tint": "#f6f8f3"}, particles=[flakes("#f4f7f8", .9, [.015, .035], 200, 16, .1, wind=1, flutter=.8)],
                      wind={"direction": 300, "speed": 1.2, "gust": .5, "gust_period": 300}, clouds=clouds("#7e8f9d", "#c8d1d9", .66, .92), mist=mist("#e0e8ec", .14, 1.1, 44, .4, .5, drift=.6, far=160))

# What is heard there now and then besides its wind (tools/audio, land.py), and how likely in each tick.
HEARD = {"snow_wood": ("snowfall", .004), "snow_field": ("ice", .0012), "mist_wood": ("drip", .012), "cedar_hills": ("wood", .003), "dead_wood": ("wood", .005)}

LOOKS = {
    "wild_grass": dict(
        name=("Wild grassland", "荒草野"),
        biomes="plains sunflower_plains meadow savanna savanna_plateau windswept_savanna mushroom_fields",
        climate=(True, .75, .5), colours=GREY,
        ground=dict(top="town_turf", patches=[patch("rough_rock", 5, .22, "steep"), patch("town_soil", 13, .16)], paths=paths("town_soil", 46, 2.6), under="town_soil", depth=2),
        # Fields as high as a man, and between them grass to the knee.
        cover=[cover(TALL, 48, .95, 1.0, .02, ["town_turf"]), cover(TALL, 27, .75, .95, 0, ["town_turf"]), cover(WEEDS, 7, .5, .5, .06, at="foot"), cover(DRY, 8, .5, .5, .1, at="edge"), cover(SILVER, 19, .2, .5), cover(DRY, 12, .8, .75, .3, ["town_turf"]), cover(WEEDS, 7, .4, .4, .03), cover([SHRUB, BUSH], 18, .2, .2), cover(DRY, 6, .3, .25, .02)],
        trees=[stand("broadleaf", 16, .12, 4, 6, [LEAVES, LEAVES, WITHERED], .02, 96), stand("dead", 16, .09, 5, 9, trunk=BARE)],
        pieces=[strewn("phone_in_the_field", 224, .35, 2)]),
    "mist_wood": dict(
        name=("Misty wood", "雾林"),
        biomes="forest cherry_grove flower_forest jungle sparse_jungle bamboo_jungle",
        climate=(True, .7, .8), colours=GREY | {"sky": "#bcc6c5", "fog": "#aeb8b4"},
        ground=dict(top="town_turf", patches=[patch("rough_rock", 5, .3, "steep"), patch("moss_ground", 8, .7, "steep"), patch("town_soil", 9, .5)], under="town_soil", depth=2),
        cover=[cover([FERN, WEEDS], 8, .7, .6, .08, at="foot"), cover(LITTER, 6, .5, .6, .12, at="foot"), cover([MOSS, MOSS, WEEDS], 7, .5, .55, .08, at="edge"),
               cover(LITTER, 7, .6, .6), cover(TWIGS, 9, .5, .2, .02), cover(SHRUB, 8, .45, .45, .01), cover(WEEDS, 5, .5, .6, .07), cover(MOSS, 9, .3, .7)],
        trees=[stand("broadleaf", 6, .9, 5, 9, [LEAVES] * 6 + [WITHERED], .35, 40), stand("dead", 11, .3, 5, 10, [WITHERED], trunk=BARE), *fallen(13, .4, 3, 6, BARE),
               old("elder", "cedar", 100, .75, 14, 17, [LEAVES], room=5)],
        pieces=[strewn("stones_mossy_0 stones_mossy_1 stones_mossy_2", 104, .75), strewn("lying_mossy_0 lying_mossy_1 lying_mossy_2", 126, .75), strewn("wayside_jizo", 176, .6, 1)]),
    "cedar_hills": dict(
        name=("Cedar hills", "雾杉岭"),
        biomes="birch_forest taiga old_growth_pine_taiga old_growth_spruce_taiga windswept_forest windswept_hills windswept_gravelly_hills",
        climate=(True, .7, .8), colours=GREY | {"sky": "#b8c3c4", "fog": "#a9b4b1"},
        ground=dict(top="town_soil", patches=[patch("rough_rock", 5, .32, "steep"), patch("moss_ground", 9, .95, "steep"), patch("moss_ground", 4, .3, "steep"), patch("town_turf", 12, .4)], under="town_soil", depth=2),
        cover=[cover(FERN, 9, .8, .6, .13, at="foot"), cover([LITTER, LITTER, TWIGS], 6, .5, .5, .1, at="foot"), cover([MOSS, MOSS, WEEDS], 7, .7, .65, .18, at="edge"),
               cover(MOSS, 8, .5, .8), cover(TWIGS, 7, .6, .3, .04), cover(LITTER, 9, .5, .45), cover([SHRUB, WEEDS], 9, .3, .3, .02)],
        # Pillars: one sees far between them.
        trees=[stand("cedar", 5, .86, 15, 24, [PINE], .4, 44), stand("stump", 12, .3, 1, 2, trunk=BARE), *fallen(13, .5, 4, 7, BARE),
               old("great", "cedar", 92, .75, 25, 33, [PINE], room=4)],
        pieces=[strewn("stones_mossy_0 stones_mossy_1 stones_mossy_2", 104, .75), strewn("lying_mossy_0 lying_mossy_1 lying_mossy_2", 126, .75), strewn("wayside_jizo", 176, .6, 1)],
        within=[{"look": "apoc_land:cedar_grove", "wide": 72, "over": .66}]),
    # Within them, a quarter of them: an old grove nobody has ever cut in. Its trees stand apart and are bare far up, thin ones between them, hardly a young one;
    # moss and fern; and here and there an old path of flagstones. In every other grove or third the god's own tree, and before it a cup that is full.
    "cedar_grove": dict(
        ground=dict(top="moss_ground", patches=[patch("rough_rock", 5, .3, "steep"), patch("town_soil", 7, .45)], paths=paths("flagstone_path", 128, 3.0, "shrine_stone_stairs", .3), under="town_soil", depth=2),
        cover=[cover(FERN, 9, .9, .7, .2, at="foot"), cover([MOSS, MOSS, FERN], 7, .7, .6, .15, at="edge"), cover(FERN, 7, .7, .6, .04, ["moss_ground"]), cover(LITTER, 8, .5, .4, .04), cover(TWIGS, 9, .4, .2, .02)],
        trees=[old("great", "cedar", 112, .6, 30, 34, [PINE], room=5, first="roped", before=grow("offering_set", kind="cup")), old("great", "cedar", 16, .85, 25, 34, [PINE], bare=.58),
               old("great", None, 12, .75, 23, 29, [PINE], bare=.6, room=1), stand("cedar", 6, .66, 17, 25, [PINE], .5, 40), stand("log", 16, .3, 3, 6, rest=.1, trunk=BARE)],
        pieces=[strewn("lying_mossy_0 lying_mossy_2", 104, .5)]),
    "dead_wood": dict(
        name=("Dead wood", "枯林"),
        biomes="dark_forest old_growth_birch_forest",
        climate=(True, .65, .4), colours=GREY | {"sky": "#a19fa8", "fog": "#a9a6ae", "grass": "#827f6c", "foliage": "#7d7462"},
        ground=dict(top="town_soil", patches=[patch("rough_rock", 5, .3, "steep"), patch("moss_ground", 9, .45, "steep"), patch("town_turf", 14, .3)], under="town_soil", depth=2),
        cover=[cover([LITTER, LITTER, TWIGS], 6, .6, .6, .15, at="foot"), cover(DRY, 8, .6, .6, .14, at="foot"), cover([DRY, MOSS], 7, .6, .6, .12, at="edge"),
               cover(LITTER, 8, .6, .6, .05), cover(TWIGS, 6, .7, .45, .08), cover(DRY, 11, .55, .7, .03), cover(BUSH, 12, .35, .22, .012), cover(WEEDS, 9, .15, .3)],
        trees=[stand("spar", 11, .4, 11, 18, trunk=BARE), stand("leaning", 16, .3, 7, 11, trunk=BARE), stand("dead", 6, .8, 5, 13, [WITHERED], .35, 44, BARE), *fallen(9, .45, 3, 6, BARE), stand("stump", 8, .35, 1, 3, trunk=BARE),
               old("snag", "dead", 128, .8, 14, 20, trunk=BARE, bare=.45, room=4)],
        pieces=[strewn("lying_grey_0 lying_grey_1", 140, .75)]),
    "cracked_flats": dict(
        name=("Cracked flats", "龟裂滩"),
        biomes="swamp mangrove_swamp",
        climate=(True, .8, .4), colours=GREY | {"sky": "#adb3b0", "fog": "#bcc1bb", "water": "#5e6455", "water_fog": "#2c2f26"},
        ground=dict(top="cracked_mud", patches=[patch("town_soil", 7, .65, "steep"), patch("town_soil", 14, .35)], under="town_soil", depth=2),
        cover=[cover(DRY, 8, .6, .6, .12, at="foot"), cover([BUSH, TWIGS], 9, .4, .25, .03, at="foot"), cover(DRY, 7, .45, .45, .04, at="edge"),
               cover(REEDS, 11, .8, .9, 0, near=("minecraft:water", 5)), cover(DRY, 9, .6, .7, .1, ["town_soil"]), cover(BUSH, 14, .3, .1, .006), cover(TWIGS, 12, .3, .15, .004), cover(DRY, 13, .3, .3)],
        trees=[stand("dead", 13, .4, 4, 8, rest=.06, trunk=BARE), *fallen(15, .25, 3, 5, BARE)]),
    "ash_waste": dict(
        name=("Ash waste", "灰烬荒地"),
        biomes="desert badlands eroded_badlands wooded_badlands",
        climate=(False, .95, 0), colours=GREY | {"sky": "#cfc8a2", "fog": "#cfc8a2", "water": "#54534c", "water_fog": "#242320", "grass": "#7d7666", "foliage": "#766d5b"},
        # No rock shows here nor on the flats: what we have is mossy, and the game's is as coarse as no other ground.
        ground=dict(top="ash_ground", patches=[patch("burnt_soil", 10, 1, "steep"), patch("burnt_soil", 7, .6, "steep"), patch("burnt_soil", 15, .4)], under="burnt_soil", depth=4),
        cover=[cover(ASH, 7, .7, .9, .3, ["burnt_soil"], at="foot"), cover([DRY, DRY, TWIGS, BUSH], 9, .5, .45, .05, at="foot"), cover(DRY, 8, .3, .35, .02, at="edge"),
               cover(ASH, 7, .7, .8, .1, ["burnt_soil"]), cover(DRY, 9, .5, .5, .02), cover(BUSH, 16, .3, .06, .003), cover(TWIGS, 11, .3, .15, .004)],
        # A burnt wood: its conifers stand yet, one in eight of them leans.
        trees=[stand("leaning", 16, .36, 7, 12, rest=.02, wide=80, trunk=CHARRED), stand("spar", 7, .55, 11, 20, rest=.03, wide=80, trunk=CHARRED), stand("dead", 16, .4, 3, 10, rest=.06, wide=64, trunk=CHARRED),
               stand("stump", 7, .3, 1, 2, trunk=CHARRED), *fallen(12, .5, 2, 5, CHARRED),
               old("snag", "burnt", 136, .75, 14, 20, trunk=CHARRED, bare=.5, room=5)],
        pieces=[strewn("stones_grey_0 stones_grey_1 stones_grey_2", 144, .75), strewn("lying_burnt_0 lying_burnt_1", 168, .75)]),
    # The north in winter. It stays as cold as the game has it, each biome by itself. Most of it is nothing at all: white, and a line of trees far off.
    "snow_field": dict(
        name=("Snowfield", "雪原"),
        biomes="snowy_plains ice_spikes snowy_beach",
        climate=None, colours=GREY | {"sky": "#b9c4ca", "fog": "#c6cfd3", "water": "#33454e", "water_fog": "#141d22"},
        ground=dict(top="snow_ground", patches=[patch("town_soil", 4, .3, "steep"), patch("snow_rock", 5, .2, "steep")], under="snow_ground", depth=2, rock="snow_rock"),
        cover=[cover(REEDS, 13, .8, .8, 0, near=("minecraft:water", 5)), cover(SASA, 10, .24, .4, .01, at="foot"), cover(DRY, 8, .34, .4, .03, at="edge"),
               cover(TALL, 34, .3, .4, 0), cover(SASA, 17, .16, .65), cover(SILVER, 19, .09, .4), cover(DRY, 11, .34, .36, .01), cover([BUSH, BUSH, TWIGS], 15, .2, .12, .002)],
        trees=[stand("birch", 8, .44, 8, 14, wide=120, trunk=BIRCH), stand("fir", 10, .2, 7, 14, [SNOWY], 0, 88), stand("birch", 40, .28, 9, 13, rest=.28, trunk=BIRCH), stand("dead", 26, .1, 4, 8, rest=.06, trunk=BARE)],
        pieces=[strewn("stones_grey_0 stones_grey_1 stones_grey_2", 160, .6)],
        shelf={"block": state("shore_ice"), "wide": 1.7}, drift=DRIFT),
    "snow_wood": dict(
        name=("Snowbound wood", "雪林"),
        biomes="snowy_taiga grove",
        climate=None, colours=GREY | {"sky": "#b2bdc3", "fog": "#bac4c9", "water": "#33454e", "water_fog": "#141d22"},
        ground=dict(top="snow_ground", patches=[patch("snow_rock", 5, .3, "steep"), patch("town_soil", 5, .3, "steep"), patch("town_soil", 6, .16)], under="snow_ground", depth=2, rock="snow_rock"),
        cover=[cover(REEDS, 13, .6, .7, 0, near=("minecraft:water", 4)), cover([SASA, SASA, DRY], 9, .34, .45, .03, at="foot"), cover([DRY, SASA], 7, .36, .4, .04, at="edge"),
               cover(SASA, 11, .42, .65, .01), cover([LITTER, TWIGS], 6, .5, .5, .05, ["town_soil"]), cover(TWIGS, 9, .4, .12, .01), cover(BUSH, 10, .35, .16, .01)],
        trees=[stand("fir", 6, .8, 8, 18, [SNOWY], .26, 44), stand("birch", 8, .5, 9, 15, rest=.16, wide=56, trunk=BIRCH), stand("stump", 13, .25, 1, 2, trunk=BARE), *fallen(15, .3, 4, 7, BARE)],
        pieces=[strewn("lying_grey_0 lying_grey_1", 140, .6), strewn("stones_grey_0 stones_grey_1 stones_grey_2", 128, .6)],
        shelf={"block": state("shore_ice"), "wide": 2.0}, drift=DRIFT),
    "high_snow": dict(
        name=("High snow", "雪岭"),
        biomes="snowy_slopes frozen_peaks jagged_peaks",
        climate=None, colours=GREY | {"sky": "#a9b5bd", "fog": "#b3bfc6", "water": "#33454e", "water_fog": "#141d22"},
        ground=dict(top="snow_ground", patches=[patch("snow_rock", 15, .85, "steep"), patch("snow_rock", 5, .3, "steep"), patch("snow_rock", 12, .1)], under="snow_ground", depth=3, rock="snow_rock"),
        cover=[cover([DRY, BUSH], 10, .2, .2, .01, at="foot"), cover(DRY, 12, .16, .2, .002)],
        trees=[stand("fir", 13, .3, 4, 8, [SNOWY], .02, 64), stand("dead", 24, .16, 3, 6, rest=.03, trunk=BARE)],
        pieces=[strewn("stones_grey_0 stones_grey_1 stones_grey_2", 96, .7, 3)],
        shelf={"block": state("shore_ice"), "wide": 2.4}, drift=DRIFT),
}

# The seas have their air, the colour of their water and their weather, and are the game's own in all else: nothing is laid, grown or taken there, and there is no wind of theirs yet.
# The water is given as it has to be for the world's tone (apoc-facility, tone/world.json) to make of it what is meant: #475960 of the open sea's, #36454c of the black one under the ice; #1c2124 and
# #14191c of what one sees far off in it, a grey the game makes as light as it can be in half a minute (its own is a bright blue then).
SEAS = {
    "grey_sea": dict(biomes="ocean deep_ocean cold_ocean deep_cold_ocean lukewarm_ocean deep_lukewarm_ocean warm_ocean", colours={"sky": "#a9b7bc", "fog": "#b7c1c4", "water": "#4750be", "water_fog": "#232056"},
                     # One block in seven of it.
                     within=[{"look": "apoc_land:fog_bank", "wide": 200, "over": .75}]),
    "fog_bank": dict(),
    # As cold as the shallow one is, all over: the game leaves half of that and all of the deep one too warm to freeze, and there it rains. So it is one sheet of ice, with black water under it.
    "ice_sea": dict(biomes="frozen_ocean deep_frozen_ocean", climate={"rain": True, "temperature": 0.0, "downfall": .5, "temperature_modifier": "none"}, colours={"sky": "#b9c4ca", "fog": "#c6cfd3", "water": "#343f9a", "water_fog": "#161945"}),
}

# What the game strews on those lands and is not to come any more: its bright trees, flowers and grass, its wells and mossy rocks.
STRIP = """patch_tall_grass patch_tall_grass_2 patch_sunflower trees_plains flower_plains patch_grass_plain flower_meadow trees_meadow trees_savanna
flower_warm patch_grass_savanna trees_windswept_savanna flower_default patch_grass_normal mushroom_island_vegetation forest_flowers trees_birch_and_oak
patch_grass_forest trees_birch flower_cherry trees_cherry patch_large_fern trees_taiga patch_grass_taiga_2 patch_grass_taiga patch_berry_common
patch_dead_bush trees_old_growth_pine_taiga trees_old_growth_spruce_taiga trees_windswept_forest patch_grass_badlands dark_forest_vegetation birch_tall
flower_forest_flowers trees_flower_forest flower_flower_forest bamboo_light trees_jungle patch_grass_jungle vines patch_melon trees_sparse_jungle
patch_melon_sparse bamboo bamboo_vegetation trees_swamp flower_swamp trees_mangrove patch_dead_bush_2 patch_cactus_desert patch_dead_bush_badlands
patch_cactus_decorated trees_badlands trees_windswept_hills patch_pumpkin patch_waterlily desert_well forest_rock seagrass_swamp trees_snowy trees_grove ice_spike ice_patch patch_berry_rare""".split()

EARTH = "grass_block calcite dirt coarse_dirt podzol mycelium rooted_dirt mud muddy_mangrove_roots sand red_sand sandstone red_sandstone #terracotta snow_block powder_snow packed_ice ice".split()
GROUND = ["town_turf", "town_soil", "ash_ground", "burnt_soil", "cracked_mud", "flagstone_path", "moss_ground", "slip_earth", "rough_rock", "snow_ground", "snow_rock"] + ["minecraft:" + b for b in "grass_block dirt coarse_dirt podzol gravel tuff packed_mud mud".split()]

# On top of the game's own land, as the yards of buildings have it too; and all that nature has on top: what else is there was built.
TOPS = "grass_block podzol mycelium sand red_sand snow_block".split()
# One sees nothing behind them, though they are one block high.
BUSHES = ["shrub", "dry_bush"]
TREES = ["#minecraft:logs", "#minecraft:leaves"] + [F + b for b in ("town_branch", "bare_branch", "charred_branch", "birch_branch")]
# Rocks and great trees that a place brings with it are no buildings, nor are the steps of an old path in a grove, nor what grows in water up to its top.
NATURAL = ["#minecraft:overworld_carver_replaceables", "#apoc_land:trees", "#apoc_land:ground"] + [F + b for b in "boulder great_roots great_trunk great_trunk_top great_stump great_log shrine_stone_stairs shore_ice snow_drift".split()] + ["minecraft:" + b for b in "ice blue_ice snow_block moss_block clay lava magma_block obsidian mossy_cobblestone cactus melon pumpkin bamboo brown_mushroom_block red_mushroom_block mushroom_stem seagrass tall_seagrass kelp kelp_plant".split()]


# What the ways are of that bring to a place (apoc-land's Way), and what may stand beside one: "beside" of a lead in a scene's PLACE.
def along(things, off, every, chance, lands, side="high", first=1):
    """What grows beside a way in some lands. The land is level one block out from it and then goes up or down by one: 2.5 off its middle is the edge of the first step, 1.5 its foot."""
    return {"things": things, "off": off, "side": side, "first": first, "every": every, "chance": chance, "land": ["apoc_land:" + l for l in lands]}


WOODS = ["mist_wood", "cedar_hills", "cedar_grove", "dead_wood"]
WAYS = {
    "flagstone": {"across": [{"block": state("flagstone_path"), "half": 1}], "steps": state("shrine_stone_stairs"), "worn": .45,
                  "beside": [along([MOSS, MOSS, WEEDS], 2.5, 1, .6, WOODS), along([FERN], 1.5, 3, .45, WOODS, first=3),
                             along([DRY, DRY, WEEDS], 2.5, 1, .5, ["wild_grass"]), along([DRY], 1.5, 3, .4, ["wild_grass"], first=3)]},
    "trodden": {"across": [{"block": state("town_soil"), "half": 1}], "worn": .5},
    # The stones that count how far it is, the nearest saying one.
    "choishi": {"beside": [{"things": [grow("choishi")], "off": 2.5, "side": "high", "first": 8, "every": 16, "count": {"says": ["one", "two", "three"]}}]},
    # In the snow a way is what was shovelled: the snow trodden, what was thrown out of it along both sides. Its poles tell the plough and whoever walks where it runs.
    "snow_way": {"across": [{"block": state("snow_ground"), "half": 1.5}],
                 "beside": [{"things": [grow("snow_drift", layers=str(n)) for n in (3, 4, 5)], "off": 2, "side": "both", "first": 1, "every": 1, "chance": .8}]},
    "snow_poles": {"beside": [{"things": [grow("snow_pole", cells=[{"part": str(k)} for k in range(4)])], "off": 2.5, "side": "low", "first": 7, "every": 13}]},
    # A road seven wide that was shut in winter: more snow than asphalt, and further out no asphalt at all; and one the plough never got to, where only its poles say that it is there.
    "snow_road": {"across": [{"block": state("snowed_road"), "half": 3.5}], "sill": state("snow_ground"), "worn": .7,
                  "beside": [{"things": [grow("snow_drift", layers=str(n)) for n in (3, 4, 5, 6)], "off": 4, "side": "both", "first": 1, "every": 1, "chance": .85}]},
    "buried_road": {"across": [{"half": 3.5}]},
    "road_poles": {"beside": [{"things": [grow("snow_pole", cells=[{"part": str(k)} for k in range(4)])], "off": 5, "side": "both", "first": 6, "every": 13}]},
}


def write(path, data):
    path = os.path.join(ROOT, *path.split("/")); text = json.dumps(data, ensure_ascii=False, indent=2) + "\n"
    if os.path.exists(path) and open(path, encoding="utf-8").read() == text: return 0
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f: f.write(text)
    return 1


def main():
    n, D = 0, "data/apoc_land/"
    for id, air in AIR.items(): n += write(f"assets/apoc_land/apoc_fx/atmosphere/{id}.json", air)
    names = {"en_us": {}, "zh_cn": {}}
    for id, l in LOOKS.items():
        g, own = l["ground"], "biomes" in l         # one that lies within another has none, and that one's weather
        biomes = ["minecraft:" + b for b in l["biomes"].split()] if own else []
        if own: n += write(f"{D}tags/worldgen/biome/{id}.json", {"values": biomes})
        n += write(f"{D}apoc_land/look/{id}.json", {"biomes": f"#apoc_land:{id}" if own else [], "ground": {"top": state(g["top"]), "patches": g["patches"], **({"paths": g["paths"]} if "paths" in g else {}), "under": state(g["under"]), "depth": g["depth"], **({"rock": state(g["rock"])} if "rock" in g else {})}, "cover": l["cover"], "trees": l["trees"], "air": f"apoc_land:{id}", **{k: l[k] for k in ("within", "pieces", "shelf", "drift") if k in l}})
        if not own: continue
        n += write(f"{D}neoforge/biome_modifier/{id}.json", {
            "type": "apoc_land:land", "biomes": f"#apoc_land:{id}", **({"climate": dict(zip(("rain", "temperature", "downfall"), l["climate"]))} if l["climate"] else {}), "colours": l["colours"],
            **({"air": l["air"]} if "air" in l else {}), "wind": f"apoc_land:air.{id}",
            **({"sound": {"sound": f"apoc_land:{HEARD[id][0]}", "tick_chance": HEARD[id][1]}} if id in HEARD else {}), "without": ["creature"], "strip": "#apoc_land:bright"})
        for b in biomes:
            for i, lang in enumerate(names): names[lang]["biome." + b.replace(":", ".")] = l["name"][i]
    for id, s in SEAS.items():
        own = "biomes" in s
        n += write(f"{D}apoc_land/look/{id}.json", {"biomes": f"#apoc_land:{id}" if own else [], "air": f"apoc_land:{id}", **{k: s[k] for k in ("within",) if k in s}})
        if not own: continue
        n += write(f"{D}tags/worldgen/biome/{id}.json", {"values": ["minecraft:" + b for b in s["biomes"].split()]})
        n += write(f"{D}neoforge/biome_modifier/{id}.json", {"type": "apoc_land:land", "biomes": f"#apoc_land:{id}", **({"climate": s["climate"]} if "climate" in s else {}), "colours": s["colours"],
                   # All of it bears polar bears now, as only patches did before: thirty round a ship.
                   **({"without": ["creature"]} if "climate" in s else {})})
    n += write(f"{D}tags/worldgen/placed_feature/bright.json", {"values": ["minecraft:" + f for f in STRIP]})
    n += write(f"{D}tags/block/earth.json", {"values": ["#minecraft:" + b[1:] if b[0] == "#" else "minecraft:" + b for b in EARTH]})
    n += write(f"{D}tags/block/tops.json", {"values": ["minecraft:" + b for b in TOPS]})
    n += write(f"{D}tags/block/natural.json", {"values": NATURAL})
    n += write(f"{D}tags/block/trees.json", {"values": TREES})
    n += write(f"{D}tags/block/bushes.json", {"values": [F + b for b in BUSHES]})
    n += write(f"{D}tags/block/ground.json", {"values": [b if ":" in b else F + b for b in GROUND]})
    for id, way in WAYS.items(): n += write(f"{D}apoc_land/way/{id}.json", way)
    # What fits the land to itself only once that is there: how high it is near such a building nobody can tell beforehand.
    n += write(f"{D}tags/worldgen/structure/shaping.json", {"values": [{"id": F + b, "required": False} for b in ("mega_mall", "mega_mall_desert", "chemical_plant")]})
    for f in ("ground", "cover"):
        n += write(f"{D}worldgen/configured_feature/{f}.json", {"type": f"apoc_land:{f}", "config": {}})
        n += write(f"{D}worldgen/placed_feature/{f}.json", {"feature": f"apoc_land:{f}", "placement": []})
    # Added by one rule for all: the game wants all features in one order in every biome, and other mods' rules may come between two of ours.
    n += write(f"{D}tags/worldgen/biome/land.json", {"values": [f"#apoc_land:{id}" for id, l in LOOKS.items() if "biomes" in l]})
    n += write(f"{D}neoforge/biome_modifier/land.json", {"type": "apoc_land:land", "biomes": "#apoc_land:land", "add": {"local_modifications": "apoc_land:ground", "vegetal_decoration": "apoc_land:cover"}})
    # The rivers of the snow country are black, and with its ponds they stay open but for the ice along their banks.
    n += write(f"{D}tags/worldgen/biome/open_water.json", {"values": ["minecraft:frozen_river", "#apoc_land:snow_field", "#apoc_land:snow_wood", "#apoc_land:high_snow"]})
    n += write(f"{D}neoforge/biome_modifier/frozen_river.json", {"type": "apoc_land:land", "biomes": "minecraft:frozen_river", "colours": {c: LOOKS["snow_field"]["colours"][c] for c in ("sky", "fog", "water", "water_fog")}, "without": ["creature"]})
    # No pool of lava lies open in fog and high grass; nor in the land that is the game's own. Those deep in the rock stay.
    n += write(f"{D}neoforge/biome_modifier/lava.json", {"type": "apoc_land:land", "biomes": "#minecraft:is_overworld", "strip": "minecraft:lake_lava_surface"})
    loud = lambda name, volume, **more: {"name": f"apoc_land:{name}", "volume": volume, **more}
    n += write("assets/apoc_land/sounds.json", {
        **{f"air.{id}": {"sounds": [loud(f"air/{id}", .8, stream=True)]} for id, l in LOOKS.items() if "biomes" in l},
        "snowfall": {"sounds": [loud(f"slip{i}", .4) for i in range(1, 6)]},
        "ice": {"sounds": [loud(f"ice{i}", .3) for i in range(1, 5)]},
        "drip": {"sounds": [loud(f"drop{i}", .35) for i in range(1, 6)]},
        "wood": {"sounds": [loud(f"creak{i}", .3) for i in range(1, 6)] + [loud(f"snap{i}", .35) for i in range(1, 5)]}})
    for lang, of in names.items(): n += write(f"assets/minecraft/lang/{lang}.json", of)
    print(n, "written")


if __name__ == "__main__": main()
