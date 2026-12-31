"""What the generator knows about blocks: which there are, their states, how a state turns, how much room it takes."""
import functools, glob, json, os, re, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
ASSETS = {"apoc_facility": f"{ROOT}/apoc-facility/src/main/resources/assets/apoc_facility",
          "apoc_raid": f"{ROOT}/apoc-raid/src/main/resources/assets/apoc_raid"}
GAME = os.path.join(os.environ.get("GRADLE_USER_HOME", os.path.join(os.path.expanduser("~"), ".gradle")),
                    "caches", "neoformruntime", "artifacts", "minecraft_1.21.1_client.jar")
SIDES = ("north", "east", "south", "west")
STEP = {"north": (0, -1), "east": (1, 0), "south": (0, 1), "west": (-1, 0)}
AIR = "minecraft:air"
NOTHING = (AIR, "minecraft:cave_air")      # the second is air that is set, to cut something free

_facts = json.load(open(f"{HERE}/shapes.json", encoding="utf-8"))
BIG = {k: tuple(v) for k, v in _facts["big"].items()}
# Those of the open country tell their size where they are registered.
_WILD = f"{ROOT}/apoc-facility/src/main/java/dev/apoc/facility/wild/WildBlocks.java"
if os.path.exists(_WILD):
    BIG.update({m[0]: tuple(map(int, m[1:])) for m in re.findall(r'\.big(?:Container)?\(\s*"(\w+)",\s*(\d+),\s*(\d+),\s*(\d+)', open(_WILD, encoding="utf-8").read())})
_BOXES = _facts["boxes"]
# states the game has though no model asks for them
_QUIET = {"waterlogged": {"true", "false"}, "powered": {"true", "false"}, "persistent": {"true", "false"},
          "distance": set("1234567"), "level": set("012345678"), "age": {str(i) for i in range(26)},
          "live": {"true", "false"}, "occupied": {"true", "false"}, "triggered": {"true", "false"}}
TALL = {"pachinko_machine", "gas_lamp", "vending_machine", "display_cooler", "tall_dry_grass", "dead_reeds"}      # two high, a `half` each: the canvas sets the upper one by itself
OPEN_WHEN_BROKEN = {"window_sliding", "window_ribbon", "window_frosted", "shopfront_glass", "sawtooth_skylight"}
LEAVES = {"town_leaves", "town_leaves_pine", "town_leaves_withered", "garden_hedge"}
CROSS = {"up", "down"}


def opposite(side):
    return SIDES[(SIDES.index(side) + 2) % 4]


def turn_side(side, quarter):
    """A side of the compass after so many quarter turns clockwise, seen from above."""
    return SIDES[(SIDES.index(side) + quarter) % 4] if side in SIDES else side


@functools.lru_cache(None)
def _zip():
    return zipfile.ZipFile(GAME)


@functools.lru_cache(None)
def states_of(block):
    """The states of a block with what each may be, from its blockstate file; None if there is no such block."""
    ns, name = block.split(":")
    if ns == "minecraft":
        if name in ("air", "structure_void"):
            return {}
        try:
            data = json.loads(_zip().read(f"assets/minecraft/blockstates/{name}.json"))
        except KeyError:
            return None
    else:
        path = f"{ASSETS.get(ns, '')}/blockstates/{name}.json"
        if not os.path.exists(path):
            return None
        data = json.load(open(path, encoding="utf-8"))
    out = {}
    for key in data.get("variants", {}):
        for kv in filter(None, key.split(",")):
            k, v = kv.split("=")
            out.setdefault(k, set()).add(v)

    def whens(w):
        for k, v in w.items():
            if k in ("OR", "AND"):
                for e in v:
                    whens(e)
            else:
                out.setdefault(k, set()).update(str(v).lower().split("|"))
    for c in data.get("multipart", []):
        whens(c.get("when") or {})
    for k, v in out.items():
        if v <= {"true", "false"}:
            v.update(("true", "false"))
        if v & {"low", "tall"}:
            v.update(("none", "low", "tall"))
    return out


@functools.lru_cache(None)
def full_name(name):
    """`kei_car` -> `apoc_facility:kei_car`, `spruce_planks` -> `minecraft:spruce_planks`: ours first."""
    if ":" in name:
        return name
    if os.path.exists(f"{ASSETS['apoc_facility']}/blockstates/{name}.json"):
        return "apoc_facility:" + name
    if os.path.exists(f"{ASSETS['apoc_raid']}/blockstates/{name}.json"):
        return "apoc_raid:" + name
    return "minecraft:" + name


@functools.lru_cache(None)
def split(state):
    """`block[a=b]` -> (`ns:block`, {a: b})"""
    m = re.fullmatch(r"([a-z0-9_.:/-]+)(?:\[(.*)\])?", state)
    if not m:
        raise ValueError(f"cannot read the block state {state!r}")
    props = dict(kv.split("=") for kv in filter(None, (m[2] or "").replace(" ", "").split(",")))
    return full_name(m[1]), props


def join(block, props):
    return block + ("[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]" if props else "")


@functools.lru_cache(None)
def clean(state):
    """A state in full: with its namespace, and with a facing or an axis said even where the game would fill it in."""
    block, props = split(state)
    known = states_of(block)
    if known is None:
        raise ValueError(f"there is no block {block} ({state!r})")
    for k, v in props.items():
        if k in known and v not in known[k] and k not in _QUIET:
            raise ValueError(f"{block}: {k} is one of {sorted(known[k])}, not {v!r}")
        if k not in known and k not in _QUIET:
            raise ValueError(f"{block} has no {k} ({state!r}); it has {sorted(known)}")
    props = dict(props)
    if "facing" in known and "facing" not in props:
        props["facing"] = "north"
    if "axis" in known and "axis" not in props:
        props["axis"] = "y"
    if "half" in known and "half" not in props:
        props["half"] = "bottom" if "bottom" in known["half"] else "lower"
    if "type" in known and "type" not in props and "bottom" in known["type"]:
        props["type"] = "bottom"
    if block.startswith("minecraft:") and block.endswith("_leaves"):
        props["persistent"] = "true"
    return join(block, props)


@functools.lru_cache(None)
def turned(state, quarter):
    """A state after quarter turns clockwise: facing, axis, rotation and the sides a fence or vine reaches to."""
    if quarter % 4 == 0:
        return state
    block, props = split(state)
    out = {}
    for k, v in props.items():
        if k in SIDES:
            out[turn_side(k, quarter)] = v
        elif k in ("facing", "root"):
            out[k] = turn_side(v, quarter)
        elif k == "axis" and quarter % 2 and v in "xz":
            out[k] = "z" if v == "x" else "x"
        elif k == "rotation":
            out[k] = str((int(v) + 4 * quarter) % 16)
        elif k == "shape" and v in ("north_south", "east_west") and quarter % 2:
            out[k] = "east_west" if v == "north_south" else "north_south"
        else:
            out[k] = v
    return join(block, out)


def facing(state, side):
    """The state turned to look at a side, or as it is if the block looks nowhere."""
    block, props = split(state)
    return join(block, {**props, "facing": side}) if "facing" in (states_of(block) or {}) else state


def upper(what):
    """The other half of a block two high, if `what` names one and says nothing of halves; None for all else."""
    block, props = split(what)
    return join(block, {**props, "half": "upper"}) if block.split(":")[1] in TALL and "half" not in props else None


def block_of(state):
    return split(state)[0]


def short(state):
    return split(state)[0].split(":")[1]


def _turn_box(b, quarter):
    x0, y0, z0, x1, y1, z1 = b
    for _ in range(quarter % 4):
        x0, z0, x1, z1 = 16 - z1, x0, 16 - z0, x1
    return x0, y0, z0, x1, y1, z1


@functools.lru_cache(None)
def _shape_doc(name):
    p = f"{ASSETS['apoc_facility']}/shapes/{name}.json"
    return json.load(open(p, encoding="utf-8")) if os.path.exists(p) else None


def _shape_file(name):
    data = _shape_doc(name)
    return data and {k: v for k, v in data.items() if k not in ("size", "cells")}


def parts_of(name):
    """The numbers of the cells a big thing has: all of its box, or of a hollow one (a gate) those its shape file names."""
    w, h, d = BIG[name]
    return (_shape_doc(name) or {}).get("cells") or range(w * h * d)


def _drawn(data, props):
    """The boxes of a shape file for a state: of the keys that fit it the one that says most, as the game takes them; and whether they are still to
    be turned, which those are not that name a facing or an axis."""
    said = lambda key: dict(e.split("=") for e in key.split(",")) if key else {}
    fit = [k for k in data if all(props.get(a) == b for a, b in said(k).items())]
    best = max(fit, key=lambda k: len(said(k)), default=None)
    return (None, True) if best is None else (data[best], not {"facing", "axis"} & set(said(best)))


def _lay(b, axis):
    """A box of an upright post, laid along x or z."""
    x0, y0, z0, x1, y1, z1 = b
    b = (x0, z0, 16 - y1, x1, z1, 16 - y0)
    return b if axis == "z" else _turn_box(b, 1)


FULL = ((0, 0, 0, 16, 16, 16),)
_NOTHING = re.compile(r"(^|_)(air|void|torch|vine|vines|rail|sapling|button|pressure_plate|tripwire|banner|sign|grass|fern|flower|"
                      r"mushroom|roots|bush|wheat|dandelion|poppy|seagrass|kelp|water|lava|fire|cobweb|redstone_wire|lever)$")


@functools.lru_cache(None)
def boxes(state):
    """The collision boxes of a state in sixteenths of its cell, near enough for walking and shooting."""
    block, props = split(state)
    ns, name = block.split(":")
    face = SIDES.index(props["facing"]) if props.get("facing") in SIDES else 0
    if name.endswith("_door") or name in ("shop_door_glass", "sliding_door_wood"):
        return ()  # everyone opens doors
    if props.get("condition") == "broken" and name in OPEN_WHEN_BROKEN:
        return ()  # bullets and people go through where the glass is gone
    if ns == "apoc_raid":
        return () if name == "spawn_marker" else FULL
    if ns == "apoc_facility":
        if name.endswith("_stairs"):
            return _turn_boxes(_stairs(props), face)
        if name.endswith("_slab"):
            return _slab(props)
        if name.endswith("_wall") and name == "weathered_concrete_wall":
            return _arms(props, 4, 24, post=True)
        if name.endswith("_branch"):
            return ((6, 0 if props.get("down") == "true" else 6, 6, 10, 16 if props.get("up") == "true" else 10, 10),) + tuple((x0, 6, z0, x1, y1, z1) for x0, _, z0, x1, y1, z1 in _arms(props, 2, 10, post=False))
        data = _shape_file(name)
        if name == "wall_number": return ()
        if data is not None:
            got, turn = _drawn(data, props)
            got = got if got is not None else FULL
            if not turn: return tuple(tuple(b) for b in got)
            if props.get("axis") in ("x", "z"): got = [_lay(b, props["axis"]) for b in got]
        elif name in _BOXES:
            got = _BOXES[name]
            if got == "pane":
                return _arms(props, 2, 16, post=True)
        else:
            got = FULL
        if name in BIG:
            w, h, d = BIG[name]
            part = int(props.get("part", 0))
            px, py, pz = part % w, part // w % h, part // w // h
            cut = []
            for x0, y0, z0, x1, y1, z1 in got:
                c = (max(0, x0 - 16 * px), max(0, y0 - 16 * py), max(0, z0 - 16 * pz),
                     min(16, x1 - 16 * px), min(16, y1 - 16 * py), min(16, z1 - 16 * pz))
                if c[0] < c[3] and c[1] < c[4] and c[2] < c[5]:
                    cut.append(c)
            got = cut
        return _turn_boxes(tuple(tuple(b) for b in got), face)
    if name.endswith("_stairs"):
        return _turn_boxes(_stairs(props), face)
    if name.endswith("_slab"):
        return _slab(props)
    if name.endswith("carpet"):
        return ((0, 0, 0, 16, 1, 16),)
    if name.endswith(("_fence", "_wall")):
        return _arms(props, 2 if name.endswith("_fence") else 4, 24, post=True)
    if name.endswith("_pane") or name == "iron_bars":
        return _arms(props, 1, 16, post=True)
    if name.endswith("_trapdoor"):
        if props.get("open") == "true":
            return _turn_boxes(((0, 0, 13, 16, 16, 16),), face)
        return ((0, 13, 0, 16, 16, 16),) if props.get("half") == "top" else ((0, 0, 0, 16, 3, 16),)
    if name == "ladder":
        return _turn_boxes(((0, 0, 13, 16, 16, 16),), face)
    if name in ("lantern", "chain", "flower_pot") or name.startswith("potted_"):
        return ((5, 0, 5, 11, 9, 11),)
    if _NOTHING.search(name):
        return ()
    return FULL


def _turn_boxes(bs, quarter):
    return tuple(_turn_box(b, quarter) for b in bs)


def _slab(props):
    return {"top": ((0, 8, 0, 16, 16, 16),), "double": FULL}.get(props.get("type"), ((0, 0, 0, 16, 8, 16),))


def _stairs(props):
    """Rising to the north, before turning."""
    lo, hi = ((8, 16), (0, 8)) if props.get("half") == "top" else ((0, 8), (8, 16))
    shape = props.get("shape", "straight")
    step = {"straight": ((0, 0, 16, 8),), "outer_left": ((0, 0, 8, 8),), "outer_right": ((8, 0, 16, 8),),
            "inner_left": ((0, 0, 16, 8), (0, 8, 8, 16)), "inner_right": ((0, 0, 16, 8), (8, 8, 16, 16))}[shape]
    return ((0, lo[0], 0, 16, lo[1], 16),) + tuple((a, hi[0], b, c, hi[1], d) for a, b, c, d in step)


def _arms(props, half, high, post):
    a, b = 8 - half, 8 + half
    out = [(a, 0, a, b, high, b)] if post else []
    on = lambda s: props.get(s) in ("true", "low", "tall")
    if on("north"): out.append((a, 0, 0, b, high, a))
    if on("south"): out.append((a, 0, b, b, high, 16))
    if on("west"): out.append((0, 0, a, a, high, b))
    if on("east"): out.append((b, 0, a, 16, high, b))
    return tuple(out)


@functools.lru_cache(None)
def is_full(state):
    """A whole cube one cannot see past: what a chest, a torch or a panel can be fixed to."""
    if boxes(state) != FULL:
        return False
    name = short(state)
    return not (name.endswith(("_leaves", "glass")) or name in LEAVES or name in BIG or name in TALL)


@functools.lru_cache(None)
def is_solid(state):
    """The game's own old rule, which the test of a built road counts by."""
    bs = boxes(state)
    if not bs:
        return False
    lo = [min(b[i] for b in bs) / 16 for i in range(3)]
    hi = [max(b[i + 3] for b in bs) / 16 for i in range(3)]
    size = [h - l for h, l in zip(hi, lo)]
    return sum(size) / 3 >= 0.7291666666666666 or size[1] >= 1


@functools.lru_cache(None)
def kind(state):
    """What it joins with: stairs, fence, pane, wall, or nothing."""
    name = short(state)
    if name.endswith("_stairs"): return "stairs"
    if name.endswith("_fence") and name != "wire_mesh_fence": return "fence"
    if name.endswith("_pane") or name == "iron_bars": return "pane"
    if name.endswith("_wall") and "shape" not in split(state)[1] and states_of(block_of(state)).get("north") is not None: return "wall"
    if name in ("mall_storefront_glass", "rusted_iron_grate", "wire_mesh_fence"): return "mesh"
    return None


@functools.lru_cache(None)
def _searchables():
    out = {}
    for f in glob.glob(f"{ROOT}/apoc-facility/src/main/resources/data/apoc_facility/apoc_raid/searchable_block/*.json"):
        d = json.load(open(f, encoding="utf-8"))
        for b in d["blocks"]:
            out[b] = d["type"]
    return out


@functools.lru_cache(None)
def searchable(state):
    """The container type a player finds in it, or None. Of a big one only its main cell counts."""
    block, props = split(state)
    if block == "apoc_raid:loot_container":
        return "loot_container"
    for want, kind_ in _searchables().items():
        b, p = split(want)
        if b == block and all(props.get(k) == v for k, v in p.items()):
            return kind_
    return None


@functools.lru_cache(None)
def pools():
    out = set()
    for f in glob.glob(f"{ROOT}/apoc-*/src/main/resources/data/*/apoc_raid/spawn_pool/**/*.json", recursive=True):
        f = f.replace("\\", "/")
        ns, rest = re.search(r"/data/([^/]+)/apoc_raid/spawn_pool/(.+)\.json$", f).groups()
        out.add(f"{ns}:{rest}")
    return out


# what stands on a floor, hangs from a ceiling, or is fixed to what is behind it
FLOOR = set("""office_desk swivel_chair cubicle_partition photocopier paper_box_stack steel_bookshelf cctv_console pallet_rack workbench_vise
 cable_reel futon low_table floor_cushion tv_old tansu shoe_rack kitchen_counter kitchen_sink kitchen_stove home_fridge washing_machine
 cardboard_boxes magazine_rack izakaya_counter bar_stool barber_chair bathtub_home toilet_home crate_stack ac_outdoor_unit laundry_rack
 rooftop_water_tank rooftop_ac_unit tv_antenna satellite_dish roof_vent standing_board road_sign bus_stop_sign utility_pole_base post_box
 street_bench traffic_cone trash_bags trash_cage planter bus_shelter_seat bicycle kei_car kei_van kei_truck army_truck bus_wreck sedan_wreck
 box_truck_wreck ambulance forklift_wreck drink_machine_red drink_machine_white drink_machine_blue fuel_pump phone_booth price_sign guard_booth
 guardrail guard_pipe moss_carpet_patch leaf_litter weeds silver_grass shrub concrete_rubble rebar_burst broken_slab roof_debris wood_debris
 cash_register_counter vending_machine display_cooler pachinko_machine garden_hedge chest_freezer reception_counter supermarket_shelf hardware_shelf clothing_rack oil_drum
 jersey_barrier sandbag rice_sack traffic_barrier tall_locker_bottom steel_footlocker steel_wardrobe crew_locker medical_file_cabinet commercial_safe
 nobori highway_parapet stencil_decal rust_stain_decal scattered_papers broken_glass_debris spawn_marker
 manor_doorway manor_scraps manor_puddle manor_arch manor_balustrade manor_chimney_pots manor_finial manor_glass_door manor_rose
 manor_banister manor_carpet manor_fireplace manor_dining_table manor_chair manor_sideboard manor_bookcase manor_desk manor_armchair
 manor_sofa manor_clock manor_billiard_table manor_fusuma manor_altar manor_piano_marks""".split())
CEILING = set("lantern_red ivy_hanging high_bay_lamp industrial_lamp mall_ceiling_light cleanroom_light_panel".split())
WALL = set("""awning_red awning_green awning_blue downpipe wall_vent gas_meter electric_meter mailbox_bank window_box_ac caged_ladder noren
 shop_sign_cleaning shop_sign_izakaya shop_sign_books shop_sign_pharmacy shop_sign_ramen shop_sign_liquor shop_sign_electric shop_sign_cafe
 shop_sign_conbini shop_sign_gas shop_sign_barber shop_sign_bath shop_sign_butcher shop_sign_clothes shop_sign_greengrocer shop_sign_ironmonger
 barber_pole wall_number wall_advert_soy wall_advert_ramune wall_advert_ironworks substation_plate koban_sign name_board cornice concrete_pilaster exit_sign security_camera electric_breaker
 manor_cornice manor_curtain manor_curtain_rod manor_portrait manor_shutter manor_mirror manor_cue_rack manor_scroll""".split())


def needs_floor(name, props):
    return name in FLOOR or name == "manor_chandelier" and props.get("variant") == "1"


def needs_ceiling(name, props):
    # Only the stem in the middle of the top layer hangs from the ceiling.
    return name in CEILING or name == "manor_chandelier" and props.get("variant", "0") == "0" and props.get("part") == "10"
