"""What the places in the open country are built with: a floor that climbs, trees as the land grows them, rims, things to
search, markers, and the checks that need no world. One file here is one place; ``python -m tools.structures.wild`` writes them.

A place's file has::

    from .wild_kit import *

    MISSING = {}                 # blocks it lacks, and what stands in for each
    PLACE = {...}                # apoc-land's data/apoc_land/apoc_land/place/<id>.json as it is to be, but for what this kit
                                 # knows: "templates", "ground", "rim", "processors" of each part, and "views" (from SHOTS)
    SHOTS = {"gate": {"eye": (20, 1.6, 54), "look": (13, 14, 8), "wide": 16}}   # its images; "wide": also one of its views
    WAY_IN = [(13, 1, 43)]       # where one comes in on foot, the cell one's feet are in
    DRESSINGS = 3
    def build(n): ...            # -> Wild; dressing n

Parts: ``PLACE["parts"]`` is a list as in the data; a part with a ``"name"`` is built by ``build(n, name)`` and written as
``<id>/<name>_<n>``, one without as ``<id>/<n>``.

**Coordinates are the plan's.** x to the east, z to the south (north is uphill), y 0 the ground at the front edge: one stands
there at y 1. ``Wild(w, d, top, low)`` goes from y ``low`` to ``top``; all of ``set get fill big thing find`` take the plan's y.

**What is of the land**: ``TOP`` (minecraft:grass_block) becomes the look's own top when the place is made, ``UNDER``
(minecraft:dirt) its under; below them is ``DEEP`` (minecraft:stone). A cell not written keeps the land that is there: so no
column has a gap in it below its topmost ground (checked), and what is to be free is written as ``AIR``.

**The ground is whole blocks and a step stays a step**: nothing slopes from one height to the next. A hillside is a map of ledges of different depth
(a string of digits a row); where it drops by two or more it is rock (``crags``), where people held it a dry stone wall, and what softens it grows there.
Only a way has stairs, set into the steps it goes over (``climb``), and ``smooth`` has it checked that one gets along it without a jump.

Other mods' blocks (raid's markers and loot_container) are never in a template: ``find`` and ``marker`` note them, and they go
into the template's own processor list. The cell itself holds air.
"""
from __future__ import annotations

from collections import deque
from contextlib import contextmanager
from functools import lru_cache
import json
import math
import os
from pathlib import Path
import subprocess
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from nbt_writer import (  # noqa: E402
    AIR_LIKE, BIG_MAIN, BIG_SPECS, CCW, CW, DIR_VEC, FULL_CUBE_BLOCKS, NON_COLLIDING_PASSABLE, OPP, ROOT, StructureBuilder, audit_blockstates, big, big_cell,
    big_cells, boxes_of, is_searchable_container, loot_marks, structure_file,
)

# Other worktrees whose blocks are drawn already, but not merged here: only for pictures (--look), never to write with.
ELSEWHERE = [r for r in os.environ.get("WILD_ROOTS", "").split(";") if r]
if ELSEWHERE:
    import nbt_writer

    class _Drawn:
        """The folder of blockstates or shapes: a block's file from where it is drawn."""

        def __init__(self, *path):
            self.path = path

        def __truediv__(self, name):
            if not self.path:
                return _Drawn(name)
            for root in [ROOT, *map(Path, ELSEWHERE)]:
                assets = root / "apoc-facility/src/main/resources/assets/apoc_facility"
                if (assets / "blockstates" / name).exists():
                    return assets.joinpath(*self.path) / name
            return ROOT.joinpath("apoc-facility/src/main/resources/assets/apoc_facility", *self.path) / name

    nbt_writer.ASSETS = _Drawn()

F, M = "apoc_facility:", "minecraft:"
TOP, UNDER, DEEP, AIR, VOID, WATER = M + "grass_block", M + "dirt", M + "stone", M + "air", M + "structure_void", M + "water"
# What may be there of the game's own (rule 2: no vanilla block shows but these and the natural stone of the land).
VANILLA = {TOP, UNDER, DEEP, AIR, VOID, WATER, M + "chain", M + "candle", M + "andesite", M + "gravel", M + "tuff"}
LAND = ROOT / "apoc-land/src/main/resources/data/apoc_land"
HORIZONTAL = ("north", "east", "south", "west")
FLIP = {"east": "west", "west": "east"}
ROCK = F + "rough_rock"

__all__ = ["ROCK", "F", "M", "TOP", "UNDER", "DEEP", "AIR", "VOID", "WATER", "Wild", "roll", "dice", "waves", "loot_marks", "big_cells", "HORIZONTAL", "OPP", "CW", "CCW", "DIR_VEC", "bumps", "WHOLE", "is_ground", "join"]


def full(name: str) -> str:
    return name if ":" in name else F + name


def split(state: str) -> tuple[str, dict[str, str]]:
    """``name[a=b,c=d]`` apart."""
    name, _, rest = state.partition("[")
    return full(name), dict(pair.split("=") for pair in rest.rstrip("]").split(",") if pair)


# ---------------------------------------------------------------- the land's dice (dev.apoc.land.look.Patches) and java.util.Random

_64 = (1 << 64) - 1


def _mix(x: int) -> int:
    x &= _64
    x ^= x >> 33
    x = x * 0xFF51AFD7ED558CCD & _64
    x ^= x >> 33
    x = x * 0xC4CEB9FE1A85EC53 & _64
    return x ^ x >> 33


def dice(seed: int, x: int, y: int, z: int) -> int:
    return _mix(_mix(_mix((seed & _64) ^ (x * 0x9E3779B97F4A7C15 & _64)) ^ (z * 0xC2B2AE3D27D4EB4F & _64)) ^ (y * 0x165667B19E3779F9 & _64))


def roll(of: int, n: int = 0) -> float:
    """From 0 to 1, of the ``n``th few bits."""
    return ((of & _64) >> 12 * n & 0xFFF) / 4096


def waves(seed: int, x: int, z: int, wide: int) -> float:
    """Smooth hills and hollows from 0 to 1, ``wide`` blocks from one to the next."""
    i, k = x // wide, z // wide
    ease = lambda t: t * t * (3 - 2 * t)
    u, v = ease((x - i * wide) / wide), ease((z - k * wide) / wide)
    a, b, c, d = (roll(dice(seed, i + p, 5, k + q)) for q in (0, 1) for p in (0, 1))
    return (a + (b - a) * u) * (1 - v) + (c + (d - c) * u) * v


class Java:
    """java.util.Random, as the game's RandomSource.create draws."""

    def __init__(self, seed: int):
        self.seed = (seed ^ 0x5DEECE66D) & (1 << 48) - 1

    def _next(self, bits: int) -> int:
        self.seed = (self.seed * 0x5DEECE66D + 0xB) & (1 << 48) - 1
        return self.seed >> 48 - bits

    def nextInt(self, bound: int) -> int:
        if bound & bound - 1 == 0:
            return bound * self._next(31) >> 31
        while True:
            i = self._next(31)
            if i - i % bound + bound - 1 < 1 << 31:
                return i % bound

    def nextFloat(self) -> float:
        return self._next(24) / (1 << 24)

    def nextBoolean(self) -> bool:
        return self._next(1) != 0


# ---------------------------------------------------------------- what one bumps into

# raid's loot_container by its look (dev.apoc.raid.loot.ContainerLook).
LOOKS = {"suitcase": (1, 0, 4, 15, 6, 12), "sack": (3, 0, 3, 13, 9, 13), "ammo_box": (2, 0, 5, 14, 8, 11)}
WHOLE = ((0, 0, 0, 16, 16, 16),)
TRUNKS = {F + b for b in ("town_trunk", "bare_trunk", "charred_trunk", "cedar_trunk")}
BRANCHES = {F + b for b in ("town_branch", "bare_branch", "charred_branch")}
GREAT = {F + b for b in ("great_trunk", "great_trunk_top", "great_roots", "great_stump", "great_log")}
LOGS = TRUNKS | GREAT | {F + "felled_log", F + "bare_limb", F + "charred_limb"}


def is_leaves(name: str) -> bool:
    return "leaves" in name


@lru_cache(maxsize=None)
def _bumps(name: str, props: tuple) -> tuple:
    p = dict(props)
    facing = p.get("facing", "north")
    turn = {"north": tuple, "east": lambda b: (16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]), "south": lambda b: (16 - b[3], b[1], 16 - b[5], 16 - b[0], b[4], 16 - b[2]),
            "west": lambda b: (b[2], b[1], 16 - b[3], b[5], b[4], 16 - b[0])}[facing if facing in HORIZONTAL else "north"]
    if name in AIR_LIKE or name == WATER or name in NON_COLLIDING_PASSABLE or name.endswith("_door") or name == F + "sliding_door_wood":
        return ()
    if name == F + "snow_drift":                                        # as the game's own snow: one stands a layer lower than one sees
        high = 2 * (int(p.get("layers", 1)) - 1)
        return ((0, 0, 0, 16, high, 16),) if high else ()
    if name.startswith(F + "window_") and p.get("condition") == "broken":
        return ()
    if name == "apoc_raid:loot_container":
        return (turn(LOOKS.get(p.get("look"), WHOLE[0])),)
    if name.endswith("_slab"):
        kind = p.get("type", "bottom")
        return WHOLE if kind == "double" else ((0, 8, 0, 16, 16, 16),) if kind == "top" else ((0, 0, 0, 16, 8, 16),)
    if name.endswith("_stairs"):
        low, high = ((0, 8), (8, 16)) if p.get("half", "bottom") == "bottom" else ((8, 16), (0, 8))
        # Drawn facing north: high at the north half.
        kind = p.get("shape", "straight")
        up = {"straight": [(0, 0, 16, 8)], "outer_left": [(0, 0, 8, 8)], "outer_right": [(8, 0, 16, 8)],
              "inner_left": [(0, 0, 16, 8), (0, 8, 8, 16)], "inner_right": [(0, 0, 16, 8), (8, 8, 16, 16)]}[kind]
        return tuple(turn(b) for b in [(0, low[0], 0, 16, low[1], 16)] + [(x0, high[0], z0, x1, high[1], z1) for x0, z0, x1, z1 in up])
    if name in TRUNKS:
        return ({"x": (0, 3, 3, 16, 13, 13), "z": (3, 3, 0, 13, 13, 16)}.get(p.get("axis"), (3, 0, 3, 13, 16, 13)),)
    if name in BRANCHES:
        arms = {"north": (6, 6, 0, 10, 10, 6), "south": (6, 6, 10, 10, 10, 16), "west": (0, 6, 6, 6, 10, 10), "east": (10, 6, 6, 16, 10, 10), "up": (6, 10, 6, 10, 16, 10), "down": (6, 0, 6, 10, 6, 10)}
        return ((6, 6, 6, 10, 10, 10), *(arms[s] for s in arms if p.get(s) == "true"))
    if name == M + "candle":
        return ((5, 0, 5, 11, 6, 11),)
    if name == M + "chain":
        return ({"x": (0, 6, 6, 16, 10, 10), "z": (6, 6, 0, 10, 10, 16)}.get(p.get("axis"), (6, 0, 6, 10, 16, 10)),)
    if name.startswith(F + "ivy"):
        return ()
    boxes = boxes_of(name, p)
    return WHOLE if boxes is None else tuple(boxes)


def bumps(name: str, props: dict[str, str]) -> tuple:
    """The boxes one bumps into in that cell, in sixteenths; none for what one walks through."""
    return _bumps(name, tuple(sorted(props.items())))


EARTH = {F + b for b in ("town_soil", "town_turf", "burnt_soil", "ash_ground", "cracked_mud", "snow_ground", "snow_rock", "shore_ice")} | {TOP, UNDER, DEEP, M + "andesite", M + "gravel", M + "tuff"}


def is_ground(name: str, props: dict[str, str]) -> bool:
    """Whether it is something the land goes on to: a whole block, a slab, a stair; not a tree, a thing or a roof."""
    if name in LOGS or name in BRANCHES or is_leaves(name) or name in BIG_SPECS or name in AIR_LIKE or name == WATER or "roof" in name:
        return False
    return name in EARTH or name in FULL_CUBE_BLOCKS and not is_searchable_container(name, props) or name.endswith(("_slab", "_stairs"))


# What stands or lies on the floor of its own cell: it floats if what is under it does not come up to that.
STANDS = {F + b for b in (
    "fern", "leaf_litter", "twigs", "weeds", "shrub", "dry_bush", "dry_grass", "tall_dry_grass", "moss_carpet_patch", "scattered_papers", "left_behind", "offering_set", "choishi", "stone_lantern",
    "stone_lantern_fallen", "jizo", "ema_rack", "offering_box", "boulder", "stone_rubble", "tree_root", "great_log", "great_stump", "great_roots", "hokora", "torii", "futon", "tansu",
    "gravestone", "grave_post", "spider_lily", "cardboard_boxes", "oil_drum", "burnt_drum", "shipping_crate", "low_table", "floor_cushion", "crate_stack", "paper_box_stack")}
# These too, for the check alone: STANDS also says what keeps a tree's crown off.
RESTS = STANDS | {F + b for b in ("snow_drift", "timber_rail", "bamboo_fence", "shoe_rack", "tv_old", "bath_bucket", "karahafu_porch",
    "chain_post", "gas_lamp_post")}


FLAT = {F + b for b in ("leaf_litter", "ash_scorch_decal", "moss_carpet_patch")}


# ---------------------------------------------------------------- the builder

class Wild(StructureBuilder):
    """A template in the plan's coordinates. ``dice``: what chance goes by in it, so that each dressing is another."""
    LARGEST = 128   # only the game's structure blocks stop at 48

    def __init__(self, w: int, d: int, top: int, low: int = -1, dice: int = 0):
        self.low, self.about = low, None
        super().__init__(w, top - low + 1, d)
        self.w, self.d, self.top, self.dice = w, d, top, dice
        self.swaps: list[tuple[tuple[int, int, int], str, dict]] = []   # other mods' blocks: the cell in the template, state, nbt
        self.rules: list[dict] = []                                     # more processors
        self.finds: list[dict] = []
        self.markers: list[dict] = []
        self.trim: set[tuple[int, int, int]] = set()                    # stairs nobody walks (cells of the template): ends of a wall
        self.kept: set[tuple[int, int]] = set()                         # columns where nothing is strewn: markers', and yours
        self.hung: set[tuple[int, int, int]] = set()                    # cells of big things that hang free (of the template)
        self.hollows: set[tuple[int, int]] = set()                      # columns with an empty space of their own below ground (written)
        self.ways: list[tuple] = []                                     # ways one walks up without a jump: from and to, columns and height
        self.cut = False                                                # one band of a larger one: what joins its neighbours is as it was in that

    # The nbt_writer fills itself with nothing before it knows anything of ours.
    def fill(self, x0, y0, z0, x1, y1, z1, name, props=None, nbt=None):
        if not hasattr(self, "w"):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    for x in range(x0, x1 + 1):
                        self.cells[(x, y, z)] = (name, {}, None)
            return
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                for x in range(min(x0, x1), max(x0, x1) + 1):
                    self.set(x, y, z, name, props, nbt)

    @contextmanager
    def flipped(self, about: float | None):
        """All that is put down within goes to the other side of the line x = ``about`` (a block's own number, 13.5 between two):
        mirrored, what faces east faces west. ``None``: as it is. For dressings: one builds a side once."""
        before, self.about = self.about, about
        try:
            yield self
        finally:
            self.about = before

    def x(self, x: int) -> int:
        return x if self.about is None else round(2 * self.about) - x

    def set(self, x, y, z, name, props=None, nbt=None):
        """``name`` with or without ``apoc_facility:``, and with its states behind it if one likes: ``"weeds[variant=2]"``."""
        if "[" in name or ":" not in name:
            name, more = split(name)
            props = {**more, **(props or {})}
        props = {str(k): str(v) for k, v in (props or {}).items()}
        if self.about is not None:
            props = _mirrored(name, props)
        x = self.x(x)
        if not (0 <= x < self.w and self.low <= y <= self.top and 0 <= z < self.d):
            raise IndexError(f"{name} at {(x, y, z)} is outside the template of {self.w} x {self.d}, y {self.low} to {self.top}")
        self.cells[(x, y - self.low, z)] = (name, props, nbt)

    def get(self, x, y, z):
        return self.cells.get((self.x(x), y - self.low, z), (VOID, {}, None))

    def free(self, x, y, z) -> bool:
        """Whether nothing is there but air, or what grows by itself."""
        name = self.get(x, y, z)[0]
        return name in AIR_LIKE

    def inside(self, x, z) -> bool:
        return 0 <= self.x(x) < self.w and 0 <= z < self.d

    def roll(self, x: int, z: int, n: int = 0) -> float:
        """Chance by the place."""
        return roll(dice(self.dice, x, 77 + n // 5, z), n % 5)

    # ------------------------------------------------ ground

    def ground(self, height, top=TOP, columns=None, under: int = 3, air: int = 8) -> None:
        """The land's own ground up to ``height(x, z)``, the y of its topmost block (None: that column is left to the land), and ``air`` over it:
        so much of a hill is taken away. Higher up nothing is written: there the crowns of the wood reach in, also when a map is put back.
        ``top``: a block, or a function of x, z, y. What was there before goes."""
        for z in range(self.d):
            for x in range(self.w):
                h = height(x, z) if columns is None or (x, z) in columns else None
                if h is None:
                    continue
                for y in range(self.low, self.top + 1):
                    self.set(x, y, z, VOID if y > h + air else AIR if y > h else (top(x, z, y) if callable(top) else top) if y == h else UNDER if y > h - 1 - under else DEEP)

    def floor(self, x: int, z: int, most: int | None = None) -> int:
        """The y of the topmost ground there, not above ``most``."""
        for y in range(self.top if most is None else most, self.low - 1, -1):
            if is_ground(*self.get(x, y, z)[:2]):
                return y
        raise ValueError(f"no ground at {(x, z)}")

    def lower(self, x: int, z: int, most: int | None = None) -> int:
        """By how much the ground falls from that column to the lowest one beside it; 0 if to none."""
        y = self.floor(x, z, most)
        return max([0, *(y - self.floor(x + dx, z + dz, most) for dx, _, dz in DIR_VEC.values() if self.inside(x + dx, z + dz))])

    def crags(self, columns, most: int | None = None, least: int = 2, but=()) -> None:
        """Where the ground falls by two or more no earth holds: there it is rock, from its top down to the foot. A step of one stays earth.
        ``but``: tops that are somebody's work and stay."""
        falls = {(x, z): (self.floor(x, z, most), self.lower(x, z, most)) for x, z in columns}
        for (x, z), (y, deep) in falls.items():
            if deep >= least and self.get(x, y, z)[0] not in but:
                for down in range(deep):
                    self.set(x, y - down, z, ROCK)

    def earthed(self) -> None:
        """A tree stands in earth: where ``crags`` or a scene's own ground has put bare rock right under a trunk there is moss; beside and below it stays rock.
        Not where that rock goes on beside it as a face two high: there the one block of earth would be a patch in it."""
        block = lambda x, y, z: self.cells.get((x, y, z), (VOID, {}, None))
        feet = {(x, y - 1, z) for (x, y, z), cell in self.cells.items() if cell[0] in TRUNKS and block(x, y - 1, z)[0] == ROCK}

        def sheer(x, y, z, dx, dz):
            return all(not bumps(*block(x + dx, y - down, z + dz)[:2]) for down in (0, 1))

        for x, y, z in feet:
            ways = [(dx, dz) for dx, _, dz in DIR_VEC.values() if (dx or dz) and sheer(x, y, z, dx, dz)]
            beside = [(x + side * dz, y, z + side * dx, dx, dz) for dx, dz in ways for side in (-1, 1)]
            if not any(block(*at[:3])[0] == ROCK and at[:3] not in feet and sheer(*at) for at in beside):
                self.cells[(x, y, z)] = (F + "moss_ground", {}, None)

    def climb(self, columns, name: str, most: int | None = None) -> int:
        """A way over the steps of the land: wherever it goes up by one its upper row is a stair, set into the step as apoc-land's own ways
        have it (Track). ``columns``: all of the way; it may step up to the north or south, west or east, but not round a corner."""
        tops, put = {at: self.floor(*at, most) for at in columns}, 0
        for (x, z), y in tops.items():
            down = [way for way in HORIZONTAL if tops.get((x + DIR_VEC[way][0], z + DIR_VEC[way][2])) == y - 1]
            assert len(down) < 2, f"the way turns on a step at {(x, z)}"
            for way in down:
                self.set(x, y, z, name, {"facing": OPP[way], "half": "bottom"})
                put += 1
        return put

    def smooth(self, one: tuple[int, int, int], other: tuple[int, int, int], within=None) -> None:
        """Between these two cells (x, y, z: where one's feet are) one is to get without a jump, by stairs and slabs, ``within`` these columns (None: anywhere); checked."""
        self.ways.append((*((self.x(x), z, y) for x, y, z in (one, other)), None if within is None else {(self.x(x), z) for x, z in within}))

    def lay(self, x: int, z: int, name: str, most: int | None = None) -> None:
        """Another top block on that column."""
        self.set(x, self.floor(x, z, most), z, name)

    def strew(self, name: str, x: int, z: int, most: int | None = None, facing: str | None = None, **props) -> bool:
        """A plant or a small thing on the ground there, turned by chance; False if something is there or the floor is no whole block."""
        y = self.floor(x, z, most)
        if self.get(x, y, z)[0] == F + "burnt_soil" and full(name) in FLAT:
            return False                    # it has a skin of its own, as high as these lie: they would flicker, and it is black already
        if y >= self.top or (self.x(x), z) in self.kept or not self.free(x, y + 1, z) or bumps(*self.get(x, y, z)[:2]) != WHOLE:
            return False
        self.set(x, y + 1, z, name, {"facing": facing or HORIZONTAL[int(4 * self.roll(x, z, 9))], **props})
        return True

    # ------------------------------------------------ things

    def thing(self, name: str, x: int, y: int, z: int, facing: str, loot: dict | None = None, over: bool = False, hangs: bool = False, **props) -> None:
        """A big thing by the lowest corner of its box: least x, least z, whichever way it faces. ``hangs``: it goes on from another
        that lies on the ground, and may have nothing under it."""
        name = full(name)
        w, _, d = BIG_SPECS[name]
        corner = {"north": (x, z), "south": (x + w - 1, z + d - 1), "east": (x + d - 1, z), "west": (x, z + w - 1)}[facing]
        big(self, name, corner[0], y, corner[1], facing, loot, over, **props)
        if hangs:
            self.hung |= {(self.x(corner[0] + at[0]), y + at[1] - self.low, corner[1] + at[2]) for at in (big_cell(name, 0, 0, 0, facing, part) for part in big_cells(name))}

    def find(self, x: int, z: int, y: int, block: str, kind: str, base: int, facing: str = "south", note: str = "", by: str | None = None, put: bool = True) -> None:
        """One thing to search, in the order of the plans' tables. ``block`` as they have it: ``tansu``, ``loot_container[look=safe]``
        (raid's: into the processors; its ``kind`` is what it holds), or a big one with ``[main]``: then the thing is there already or
        ``put`` with (x, y, z) its searched cell. ``by``: ``ladder`` or ``leap``: an enemy does not get there on foot."""
        assert by in (None, "ladder", "leap"), by
        marks = loot_marks(base=base)
        name, props = split(block.replace("[main]", ""))
        if name.split(":")[1] == "loot_container":
            assert self.free(x, y, z), f"{block} at {(x, y, z)}: {self.get(x, y, z)[0]} is there"
            self.set(x, y, z, AIR)
            self._swap(x, y, z, "apoc_raid:loot_container", {"facing": facing, **props}, {"type": f"apoc_raid:{kind}", "components": {"apoc_raid:loot": {"base": base}}})
        elif name in BIG_SPECS:
            if put:
                part = BIG_MAIN[name]
                cx, cy, cz = big_cell(name, 0, 0, 0, facing, part)
                big(self, name, x - cx, y - cy, z - cz, facing, marks, **props)
                if self.about is not None:                               # mirrored, another of its cells is the one that is searched
                    cells = [(self.x(at[0]), at[1] - self.low, at[2]) for at in (big_cell(name, x - cx, y - cy, z - cz, facing, k) for k in big_cells(name))]
                    for at in cells:
                        there, state, _ = self.cells[at]
                        main = int(state["part"]) == part
                        self.cells[at] = (there, state, marks if main else None)
                        if main:
                            x, y, z = self.x(at[0]), at[1] + self.low, at[2]
            else:
                there, state, _ = self.get(x, y, z)
                assert there == name and is_searchable_container(there, state), f"{name} is not searched at {(x, y, z)}: {there} {state}"
                self.cells[(self.x(x), y - self.low, z)] = (there, state, marks)
        else:
            assert is_searchable_container(name, props), f"raid does not have {block} searched"
            assert self.free(x, y, z), f"{block} at {(x, y, z)}: {self.get(x, y, z)[0]} is there"
            self.set(x, y, z, name, {"facing": facing, **props}, marks)
        self.finds.append({"at": (self.x(x), y - self.low, z), "plan": (x, y, z), "block": block, "type": kind, "base": base, "note": note, "by": by})

    def marker(self, x: int, z: int, y: int, count: tuple[int, int] = (1, 1), chance: float = 1.0, reach: int = 96, radius: int = 4, **nbt) -> None:
        """Where raid brings somebody in once somebody else comes within ``reach`` (96 in the open, 48 indoors); one's feet are at y."""
        for up in (0, 1):
            assert self.free(x, y + up, z), f"the marker at {(x, y, z)}: {self.get(x, y + up, z)[0]} is there"
            self.set(x, y + up, z, AIR)
        data = {"count": list(count), "radius": radius, **({"chance": chance} if chance < 1 else {}), **({"reach": reach} if reach != 48 else {}), **nbt}
        self._swap(x, y, z, "apoc_raid:spawn_marker", {}, data)
        self.kept.add((self.x(x), z))
        self.markers.append({"at": (self.x(x), y - self.low, z), "plan": (x, y, z)})

    def _swap(self, x, y, z, name, props, nbt):
        if self.about is not None:
            props = _mirrored(name, props)
        self.swaps.append(((self.x(x), y - self.low, z), name, props, nbt))

    def candle(self, x: int, y: int, z: int, many: int, lit: float) -> None:
        """Candles that burn in one copy out of so many (``lit``: how likely), by a rule: all candles of a template go by one."""
        self.set(x, y, z, M + "candle", {"candles": many, "lit": "false", "waterlogged": "false"})
        self.rules.append({"processor_type": "minecraft:rule", "rules": [{
            "input_predicate": {"predicate_type": "minecraft:random_block_match", "block": "minecraft:candle", "probability": lit},
            "location_predicate": {"predicate_type": "minecraft:always_true"},
            "output_state": {"Name": "minecraft:candle", "Properties": {"candles": str(many), "lit": "true", "waterlogged": "false"}}}]})

    # ------------------------------------------------ trees

    def tree(self, x: int, y: int, z: int, shape: str = "cedar", lowest: int = 15, highest: int = 22, leaf: str | None = "town_leaves_pine", trunk: str = "town_trunk",
             branch: str = "town_branch", own: int = 0) -> bool:
        """One tree of the land's own shapes (Trees.java: ``cedar broadleaf dead spar stump log``) with its foot at (x, y, z), by the dice of
        the place and ``own``. False if it has no room for its trunk; an error if its crown would be cut off by the template's side."""
        grown = Tree(self, (x, y, z), full(trunk), full(branch), full(leaf) if leaf else None, shape, lowest, highest, dice(self.dice ^ own, self.x(x), 4, z))
        return grown.stands

    def great(self, x: int, y: int, z: int, bodies: int = 3, kind: str = "cedar", roped: int | None = None, facing: str = "south", crown: int = 9, bare: int | None = None, own: int = 0, roots: bool = True, sink: int = 0,
              long: float = 4.5, before: tuple[str, ...] = ()) -> None:
        """A cedar 2.9 thick, its trunk in the 3 x 3 whose north-western corner is (x, z), its roots a block round that from y up: ``bodies``
        great_trunk, a top that thins, and a crown on a single trunk of ``crown`` more. ``roped``: which body has the rope. ``bare``: the lowest y with a limb;
        ``long``: how far the lowest go. ``before``: on these sides a limb each hangs its leaves before the trunk where it runs to a point: where one stands and looks up."""
        foot = y
        if roots:
            self.thing("great_roots", x - 1, y - sink, z - 1, facing, over=True, kind="cedar" if kind == "roped" else kind)
            y += 3 - sink
        for k in range(bodies):
            self.thing("great_trunk", x, y, z, HORIZONTAL[int(4 * roll(dice(self.dice, x, k, z)))], kind="roped" if roped == k else kind)
            y += 4
        self.thing("great_trunk_top", x, y, z, HORIZONTAL[int(4 * roll(dice(self.dice, x, 9, z)))], kind=kind)
        if kind != "cedar":
            return
        grown = Tree(self, (x + 1, y + 4, z + 1), F + "town_trunk", F + "town_branch", F + "town_leaves_pine", None, 0, 0, dice(self.dice ^ own, self.x(x), 5, z), start=False)
        for k in range(crown):
            grown.put((x + 1, y + 4 + k, z + 1), grown.trunk_)
        for k, way in enumerate(before):
            at = (x + 1, y + 1 + 2 * k, z + 1)
            while self.get(*at)[0] in GREAT:
                at = _go(at, way)
            for n in range(3):
                if grown.edge(at) < 1.5 or not grown.free(at):
                    break
                grown.put(at, grown.branch)
                grown.pad(at, min(2.6 if n else 1.6, grown.edge(at)), dice(grown.luck, *at))
                at = _go(at, way if n else "up")
        grown.crown([(x + 1, z + 1)], y + 1 if bare is None else bare, y + 4 + crown, long)
        grown.stand()

    def dead(self, x: int, y: int, z: int, high: int, limbs=(), broken: bool = False) -> None:
        """A young tree that died: a trunk of ``high`` blocks that thins to the branch it goes on as, or is ``broken`` off; and its ``limbs``, cells counted from its foot."""
        for up in range(high):
            self.set(x, y + up, z, "bare_trunk[axis=y]", {"top": "trunk" if up < high - 1 else "broken" if broken else "branch"})
        cells = [(x + dx, y + dy, z + dz) for dx, dy, dz in [*([] if broken else [(0, high, 0)]), *limbs]]
        for at in cells:
            if self.inside(at[0], at[2]) and self.free(*at):
                self.set(*at, "bare_branch")
        join(self, [n for at in cells for n in [at, *(_go(at, way) for way in SIDES)]])

    def pillar(self, x: int, z: int, y: int, high: int, bare: float = .5, own: int = 0, wide: float = 1.7) -> None:
        """A cedar two blocks thick (four trunks in a square are one), its north-western column (x, z), the first block above ground y: a
        single trunk above seven tenths, limbs from ``bare`` of its height up. Its columns go down to the ground each stands on."""
        grown = Tree(self, (x, y, z), F + "town_trunk", F + "town_branch", F + "town_leaves_pine", None, 0, 0, dice(self.dice ^ own, self.x(x), 6, z), start=False)
        feet = [(x + dx, z + dz) for dx in (0, 1) for dz in (0, 1)]
        one = feet[int(4 * roll(grown.luck, 3))]
        for fx, fz in feet:
            for up in range(self.floor(fx, fz, y + 1) + 1, y + (high if (fx, fz) == one else round(.7 * high))):
                assert is_leaves(self.get(fx, up, fz)[0]) or self.free(fx, up, fz) or self.get(fx, up, fz)[0] in STANDS, f"the tree at {(x, y, z)} runs into {self.get(fx, up, fz)[0]} at {(fx, up, fz)}"
                grown.put((fx, up, fz), grown.trunk_)
        grown.crown(feet, y + round(bare * high), y + high, wide)
        grown.stand()

    # ------------------------------------------------ in bands, where it is too large for one template

    def auto_connect_blocks(self) -> None:
        if not self.cut:
            super().auto_connect_blocks()

    def band(self, north: int, south: int) -> Wild:
        """The rows from ``north`` to ``south`` as a template of their own, whose z 0 is ``north``: for a part ``"at": [0, 0, north]`` with ``walls`` on the sides it was cut.
        Stairs, panes and corners stay as they are in the whole; check that too, for no band knows where one gets by the next."""
        self.auto_connect_blocks()
        c = Wild(self.w, south - north + 1, self.top, self.low, self.dice)
        c.cut = True
        here, moved = lambda at: north <= at[2] <= south, lambda at: (at[0], at[1], at[2] - north)
        c.cells = {moved(at): cell for at, cell in self.cells.items() if here(at)}
        c.swaps = [(moved(at), *more) for at, *more in self.swaps if here(at)]
        c.finds, c.markers = ([{**f, "at": moved(f["at"]), "plan": moved(f["plan"])} for f in them if here(f["at"])] for them in (self.finds, self.markers))
        c.hung = {moved(at) for at in self.hung if here(at)}
        # A flight that goes on in the next band has its foot or its head there.
        c.trim = {moved(at) for at in self.trim if here(at)} | {moved(at) for at, cell in self.cells.items() if at[2] in (north, south) and cell[0].endswith("_stairs")}
        c.rules = list(self.rules)
        c.kept, c.hollows = ({(x, z - north) for x, z in them if north <= z <= south} for them in (self.kept, self.hollows))
        c.ways = [((one[0], one[1] - north, one[2]), (other[0], other[1] - north, other[2]), None if within is None else {(x, z - north) for x, z in within if north <= z <= south})
                  for one, other, within in self.ways if north <= one[1] <= south and north <= other[1] <= south]
        return c

    # ------------------------------------------------ what is told of it

    def rim(self) -> dict[str, list[int | None]]:
        """How high over y 0 one walks at each outermost column: north and south from west to east, east and west from north to south."""
        def height(x: int, z: int) -> int | None:
            top = None
            for y in range(self.sy):
                name, props, _ = self.cells[(x, y, z)]
                if is_ground(name, props):
                    top = y
                elif name != VOID or top is not None:
                    break
            return None if top is None else top + self.low
        return {"north": [height(x, 0) for x in range(self.w)], "east": [height(self.w - 1, z) for z in range(self.d)],
                "south": [height(x, self.d - 1) for x in range(self.w)], "west": [height(0, z) for z in range(self.d)]}

    def processors(self) -> dict:
        """The processor list of this template alone."""
        out = []
        if self.swaps:
            out.append({"processor_type": "apoc_facility:other_mods", "blocks": [
                {"at": list(at), "state": {"Name": name, **({"Properties": props} if props else {})}, "nbt": nbt} for at, name, props, nbt in sorted(self.swaps, key=lambda s: s[0])]})
        return {"processors": out + self.rules}

    # ------------------------------------------------ what is asked of it

    def check(self, way_in=(), walls=(), water: bool = False, pits=(), name: str = "", piece: bool = False) -> dict:
        """All that part seven asks of a template without a world, and the way on foot from ``way_in`` to all that is searched and to every
        marker, for one two blocks high. ``walls``: sides that may be steps. ``pits``: columns (x, z) one may fall into for good. ``piece``: a small thing of the land's, that stands on what
        the land has where it brings no ground of its own. Gives back where one gets: (x, z) to the heights one stands at, in the template."""
        self.auto_connect_blocks()
        errors = []
        within = lambda x, y, z: 0 <= x < self.sx and 0 <= y < self.sy and 0 <= z < self.sz
        try:
            audit_blockstates(self.cells, within)
        except AssertionError as e:
            errors += [one for one in str(e).split("\n  ")[1:] if not any(one.startswith(f"Stair@{at} ") for at in self.trim)]
        for (x, y, z), (block, props, nbt) in self.cells.items():
            at = (x, y + self.low, z)
            if nbt is None and is_searchable_container(block, props):
                errors.append(f"{block} at {at} is searched, but nothing says what is in it")
            if not block.startswith(F) and block not in VANILLA:
                errors.append(f"{block} at {at}: neither ours nor one of the game's that may show")
            if block == F + "white_strip":
                dx, _, dz = DIR_VEC[OPP[props.get("facing", "north")]]
                behind = self.cells.get((x + dx, y, z + dz), (AIR, {}, None))
                if not bumps(*behind[:2]):
                    errors.append(f"white_strip at {at} is knotted round nothing: {behind[0]} behind it")
            if block in RESTS and props.get("half") != "upper" and (block not in BIG_SPECS or int(props.get("part", 0)) // BIG_SPECS[block][0] % BIG_SPECS[block][1] == 0):
                under = self.cells.get((x, y - 1, z), (VOID, {}, None))
                if piece and y == 1 and under[0] == VOID:
                    continue
                if y == 0 or not any(b[4] == 16 for b in bumps(*under[:2])):
                    if (x, y, z) not in self.hung and (block not in BIG_SPECS or not _borne(self, x, y, z, block, props)):
                        errors.append(f"{block} at {at} stands on {under[0]} {under[1]}")
        # A gap under the ground, which would be whatever the land has there
        for x in range(0 if piece else self.w):
            for z in range(self.d):
                ys = [y for y in range(self.sy) if is_ground(*self.cells[(x, y, z)][:2]) and "roof" not in self.cells[(x, y, z)][0]]
                if ys and (x, z) not in self.hollows:
                    first = next((y for y in range(self.sy) if self.cells[(x, y, z)][0] != VOID), None)
                    if first != 0:
                        errors.append(f"the column {(x, z)} begins at y {first + self.low}: under it is what the land has")
                    gap = next((y for y in range(first, max(ys)) if self.cells[(x, y, z)][0] == VOID), None)
                    if gap is not None:
                        errors.append(f"the column {(x, z)} has a gap at y {gap + self.low} under its ground: what the land has there")
        # Rims
        for side, row in ({} if piece else self.rim()).items():
            for i, h in enumerate(row):
                x, z = {"north": (i, 0), "south": (i, self.d - 1), "west": (0, i), "east": (self.w - 1, i)}[side]
                column = [self.cells[(x, y, z)][0] for y in range(self.sy)]
                if h is None and any(c != VOID for c in column):
                    errors.append(f"the rim's column {(x, z)} has no ground")
                if WATER in column and not water:
                    errors.append(f"water in the rim's column {(x, z)}: it needs a block of its own ground outside it")
                if i and h is not None and row[i - 1] is not None and abs(h - row[i - 1]) > 1 and side not in walls:
                    errors.append(f"the {side} rim has a step of {abs(h - row[i - 1])} at {(x, z)}: the land cannot follow it")
        # Water: none has air beside it at its own height, or below
        for (x, y, z), (block, props, _) in self.cells.items():
            if block == WATER and not water:
                for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0)):
                    n = self.cells.get((x + dx, y + dy, z + dz), (VOID, {}, None))
                    if n[0] in AIR_LIKE and not (int(props.get("level", 0)) and n[0] == AIR and dy == 0 and int(props["level"]) in (7, 15)):
                        errors.append(f"the water at {(x, y + self.low, z)} has nothing beside it at {(x + dx, y + dy + self.low, z + dz)}")
        for m in self.markers:
            x, y, z = m["at"]
            block, props, _ = self.cells.get((x, y - 1, z), (VOID, {}, None))
            if bumps(block, props) != WHOLE or block in BIG_SPECS:
                errors.append(f"the marker at {m['plan']} stands on {block}")
            if any(self.cells[(x, y + up, z)][0] != AIR for up in (0, 1)):
                errors.append(f"the marker at {m['plan']} has no air")
        # On foot
        walked: set = set()
        if way_in:
            feet = Feet(self)
            start = [(self.x(x), z, y) for x, y, z in way_in]
            walked, _ = feet.walk(start)
            _, stuck = feet.walk(start, up=1.2, down=64) if not self.cut else ({}, ())      # a player falls further, and jumps a little higher; out of a band one gets by the next: that is asked of the whole
            if not walked:
                errors.append(f"one cannot stand at the way in: {way_in}")
            for f in self.finds + self.markers:
                x, y, z = f["at"]
                if f.get("by"):
                    continue
                near = 2 if self.cells[(x, y, z)][0] in BIG_SPECS else 1
                reach = [(x, z)] if f in self.markers else [(x + k * dx, z + k * dz) for k in range(1, near + 1) for dx, _, dz in DIR_VEC.values()]
                if not any((cx, cz) in walked and any(abs(h - y) <= 1.3 for h in walked[(cx, cz)]) for cx, cz in reach):
                    errors.append(f"no way on foot to {f.get('block', 'the marker')} at {f['plan']}")
            for one, other, within in self.ways:
                if not feet.strolls(one, other, within):
                    errors.append(f"one does not get from {one} to {other} (x, z, y) without a jump")
            stuck = {(x, z) for x, z in stuck if (x, z) not in set(pits)}
            if stuck:
                errors.append(f"one falls in and does not get out again: {sorted(stuck)[:12]}")
        assert not errors, f"{name or 'the template'} is not right ({len(errors)}):\n  " + "\n  ".join(dict.fromkeys(errors))
        return walked


def _mirrored(name: str, props: dict[str, str]) -> dict[str, str]:
    """The states of the mirror image, east for west."""
    out = dict(props)
    if out.get("facing") in FLIP:
        out["facing"] = FLIP[out["facing"]]
    if out.get("root") in FLIP:
        out["root"] = FLIP[out["root"]]
    if "east" in props or "west" in props:
        out["east"], out["west"] = props.get("west", "false"), props.get("east", "false")
    if "hinge" in out:
        out["hinge"] = "left" if out["hinge"] == "right" else "right"
    for corner in ("shape", "slope"):                                   # of stairs and of a roof under snow
        if corner in out:
            out[corner] = out[corner].replace("left", "#").replace("right", "left").replace("#", "right")
    # What joins two sides that are not opposite is its own mirror image turned by a quarter.
    if name == F + "tree_root" and out.get("run") == "bend":
        out["facing"] = CCW[out.get("facing", "north")]
    if name in BIG_SPECS and "part" in out:
        w, part = BIG_SPECS[name][0], int(out["part"])
        out["part"] = str(part - part % w + w - 1 - part % w)
    return out


def _borne(b: Wild, x: int, y: int, z: int, name: str, props: dict[str, str]) -> bool:
    """Whether a big thing has something under a quarter of its lowest cells at least: a gate stands on two feet, roots go over an edge."""
    w, h, d = BIG_SPECS[name]
    part, facing = int(props.get("part", 0)), props.get("facing", "north")
    cx, cy, cz = big_cell(name, 0, 0, 0, facing, part)
    lowest = [big_cell(name, x - cx, y - cy, z - cz, facing, p) for p in big_cells(name) if p // w % h == 0]
    held = sum(1 for lx, ly, lz in lowest if any(q[4] == 16 for q in bumps(*b.cells.get((lx, ly - 1, lz), (VOID, {}, None))[:2])))
    return held * 4 >= len(lowest)


class Feet:
    """Where somebody two blocks high and .6 wide gets on foot, by the boxes there really are: steps of half a block, slabs, low beams.
    Up a block at a time (a jump), down three."""
    HALF, HIGH = .3, 1.95

    def __init__(self, b: Wild):
        self.b = b
        # What raid puts in stands there too.
        self.more = {at: (name, props) for at, name, props, _ in b.swaps if name == "apoc_raid:loot_container"}
        self.columns: dict[tuple[int, int], list] = {}
        self.stands: dict[tuple[int, int], tuple] = {}
        self.halves: dict[tuple[int, int], set] = {}                    # the same by half blocks, for strolls

    def column(self, x: int, z: int) -> list:
        """All boxes of a column of cells, in blocks."""
        if (x, z) not in self.columns:
            out = []
            if 0 <= x < self.b.w and 0 <= z < self.b.d:
                for y in range(self.b.sy):
                    name, props = self.more.get((x, y, z)) or self.b.cells[(x, y, z)][:2]
                    out += [(x + q[0] / 16, y + q[1] / 16, z + q[2] / 16, x + q[3] / 16, y + q[4] / 16, z + q[5] / 16) for q in bumps(name, props)]
            self.columns[(x, z)] = out
        return self.columns[(x, z)]

    def under(self, cx: float, cz: float) -> list:
        """What is within the body's width round that point, from the ground to the sky."""
        h = self.HALF
        out = []
        for x in range(math.floor(cx - h), math.floor(cx + h - 1e-6) + 1):
            for z in range(math.floor(cz - h), math.floor(cz + h - 1e-6) + 1):
                out += [q for q in self.column(x, z) if q[0] < cx + h - 1e-6 and q[3] > cx - h + 1e-6 and q[2] < cz + h - 1e-6 and q[5] > cz - h + 1e-6]
        return out

    def heights(self, x: int, z: int) -> tuple:
        """Where one can stand in the middle of that column."""
        if (x, z) not in self.stands:
            near = self.under(x + .5, z + .5)
            self.stands[(x, z)] = tuple(sorted({q[4] for q in near if not any(o[1] < q[4] + self.HIGH - 1e-6 and o[4] > q[4] + 1e-6 for o in near)}))
        return self.stands[(x, z)]

    def over(self, a: tuple, b: tuple, up: float, down: float) -> bool:
        """Whether one gets from a = (x, z, height) to b, beside it."""
        if b[2] - a[2] > up or a[2] - b[2] > down:
            return False
        high = max(a[2], b[2])
        for t in (.25, .5, .75):
            for q in self.under(a[0] + .5 + t * (b[0] - a[0]), a[1] + .5 + t * (b[1] - a[1])):
                if q[1] < high + self.HIGH - 1e-6 and q[4] > high + 1e-6:
                    return False
        # Down to it nothing lies between: one does not fall through a floor.
        return b[2] >= a[2] or not any(q[4] > b[2] + 1e-6 and q[1] < high + self.HIGH - 1e-6 for q in self.under(b[0] + .5, b[1] + .5))

    def strolls(self, one: tuple, other: tuple, within=None, up: float = .6) -> bool:
        """Whether one gets from one column (x, z, y) to the other without ever going up by more than a step: by half blocks, for so far a stair is from its foot to its back."""
        def stands(i, k):
            if (i, k) not in self.halves:
                near = self.under(i / 2, k / 2)
                self.halves[(i, k)] = {q[4] for q in near if not any(o[1] < q[4] + self.HIGH - 1e-6 and o[4] > q[4] + 1e-6 for o in near)}
            return self.halves[(i, k)]
        end = (2 * other[0] + 1, 2 * other[1] + 1)
        seen = {(2 * one[0] + 1, 2 * one[1] + 1, h) for h in stands(2 * one[0] + 1, 2 * one[1] + 1) if abs(h - (one[2] - self.b.low)) <= .6}
        todo = deque(seen)
        while todo:
            i, k, h = todo.popleft()
            if (i, k) == end and abs(h - (other[2] - self.b.low)) <= .6:
                return True
            for dx, _, dz in DIR_VEC.values():
                a, c = i + dx, k + dz
                if not (0 <= a // 2 < self.b.w and 0 <= c // 2 < self.b.d) or within is not None and (a // 2, c // 2) not in within:
                    continue
                for n in stands(a, c):
                    if h - 1.05 <= n <= h + up and (a, c, n) not in seen:
                        seen.add((a, c, n))
                        todo.append((a, c, n))
        return False

    def walk(self, seeds, up: float = 1.05, down: float = 3.05) -> tuple[dict, set]:
        """(x, z) to the heights one gets to there, and the columns from which there is no way back to where one came from."""
        low = self.b.low
        start = {(x, z, h) for x, z, y in seeds for h in self.heights(x, z) if abs(h - (y - low)) <= 1}
        seen, todo, back = set(start), deque(start), {}
        while todo:
            a = todo.popleft()
            for dx, _, dz in DIR_VEC.values():
                x, z = a[0] + dx, a[1] + dz
                for h in self.heights(x, z):
                    n = (x, z, h)
                    if not self.over(a, n, up, down):
                        continue
                    back.setdefault(n, []).append(a)
                    if n not in seen:
                        seen.add(n)
                        todo.append(n)
        home, todo = set(start), deque(start)
        while todo:
            for a in back.get(todo.popleft(), ()):
                if a not in home:
                    home.add(a)
                    todo.append(a)
        out: dict = {}
        for x, z, h in seen:
            out.setdefault((x, z), []).append(h)
        return out, {(x, z) for x, z, h in seen - home}


# ---------------------------------------------------------------- trees, as dev.apoc.land.look.Trees grows them

SIDES = {"down": (0, -1, 0), "up": (0, 1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}
FROM2D = ("south", "west", "north", "east")
TURNED = {**CW, "up": "up", "down": "down"}


def _go(at, way, k=1):
    dx, dy, dz = SIDES[way]
    return at[0] + k * dx, at[1] + k * dy, at[2] + k * dz


class Tree:
    REACH = 5

    def __init__(self, b, foot, trunk, branch, leaf, shape, lowest, highest, luck, start=True):
        self.b, self.foot, self.trunk_, self.branch, self.leaf_ = b, foot, trunk, branch, leaf
        self.wood: dict[tuple, tuple[str, dict]] = {}
        self.leaves: dict[tuple, str] = {}
        self.stands = False
        self.luck = luck
        if not start:
            return
        high = lowest + int((highest - lowest + 1) * roll(luck, 0))
        random = Java(luck)
        if shape != "log" and not all(self.free(_go(foot, "up", y)) for y in range(high)):
            return
        {"cedar": self.cedar, "broadleaf": self.broadleaf, "dead": self.dead, "spar": self.spar, "stump": self.stump, "log": self.log}[shape](high, luck, random)
        self.stand()
        self.stands = True

    def free(self, at) -> bool:
        if not (self.b.inside(at[0], at[2]) and self.b.low <= at[1] <= self.b.top):
            return True
        name = self.b.get(*at)[0]
        return name in AIR_LIKE or name in BRANCHES or name in TRUNKS or is_leaves(name) or name in STANDS and name not in BIG_SPECS

    def put(self, at, name, axis="y"):
        self.wood[at] = (name, {"axis": axis} if name in TRUNKS else {})

    def leaf(self, at):
        if self.leaf_:
            self.leaves.setdefault(at, self.leaf_)

    def stand(self) -> None:
        """Puts it up: its leaves each with how many steps it is from its wood, its branches joined on to all they touch."""
        b, lost = self.b, []
        room = lambda at: b.inside(at[0], at[2]) and b.low <= at[1] <= b.top
        steps, todo = {}, deque(self.wood)
        while todo:
            at = todo.popleft()
            far = steps.get(at, 0) + 1
            if far > 7:
                break
            for way in SIDES:
                leaf = _go(at, way)
                if leaf in self.leaves and leaf not in self.wood and leaf not in steps:
                    steps[leaf] = far
                    todo.append(leaf)
        for at, far in steps.items():
            if not room(at):
                lost.append(at)
            elif b.get(*at)[0] in AIR_LIKE or is_leaves(b.get(*at)[0]) and int(b.get(*at)[1].get("distance", 7)) > far:
                b.set(*at, self.leaves[at], {"distance": far, "persistent": "false", "waterlogged": "false"})
        assert len(lost) <= .02 * len(steps) + 1, f"the tree at {self.foot} is cut off by the template's side: {len(lost)} of {len(steps)} leaves, out to {sorted(lost)[0]}, {sorted(lost)[-1]}"
        for at, (name, props) in self.wood.items():
            assert room(at), f"the tree at {self.foot} reaches out of the template at {at}"
            there = b.get(*at)[0]
            if there in AIR_LIKE or is_leaves(there) or there in BRANCHES and name in TRUNKS or there in STANDS and there not in BIG_SPECS:
                b.set(*at, name, props)
        join(b, {n for at in [*self.wood, *steps] for n in [at, *(_go(at, way) for way in SIDES)]})
        for at in self.wood:            # what a dead one's trunk does at its upper end, as BareTrunkBlock has it
            name, props, nbt = b.get(*at)
            if name in (F + "bare_trunk", F + "charred_trunk") and props.get("axis") == "y":
                over = b.get(*_go(at, "up"))[0]
                b.set(*at, name, {**props, "top": "branch" if over in BRANCHES else "trunk" if over in LOGS else "broken"}, nbt)

    # ---- shapes

    def stump(self, high, luck, random):
        for y in range(high):
            self.put(_go(self.foot, "up", y), self.trunk_)

    trunk = stump

    def cedar(self, high, luck, random):
        bare = round(high * (.52 + .12 * roll(luck, 2)))
        widest = min(2.6, 1.2 + high * .07)
        for y in range(bare, high + 2):
            up = (y - bare) / (high + 1 - bare)
            r = widest * min(1 - up, .5 + 2 * up) + .5 - (.9 if y % 2 == 0 else 0)
            self.disc(_go(self.foot, "up", y), max(.4 if y >= high else 1.1, r), dice(luck, 0, y, 0))
        self.leaf(_go(self.foot, "up", high + 1))
        self.trunk(high, luck, random)
        for y in range(max(3, bare // 3), bare - 1):
            if random.nextFloat() < .4:
                way = FROM2D[random.nextInt(4)]
                self.bough(_go(self.foot, "up", y), way, random.nextBoolean(), 1 + random.nextInt(2), False, 0, random)

    def broadleaf(self, high, luck, random):
        r = 3 if high > 6 else 2
        self.lump(_go(self.foot, "up", high), r, .75, luck)
        limbs, turn, ends = 2 + int(3 * roll(luck, 2)), 6.28 * roll(luck, 3), []
        for i in range(limbs):
            own = dice(luck, i, 3, 0)
            a, far = turn + i * 6.28 / limbs + roll(own, 0) - .5, r * (.9 + .5 * roll(own, 1))
            end = (self.foot[0] + round(math.cos(a) * far), self.foot[1] + high - 1 - int(2 * roll(own, 2)), self.foot[2] + round(math.sin(a) * far))
            self.lump(_go(end, "up"), r - 1, .8, own)
            ends.append(end)
        self.trunk(high, luck, random)
        for i, end in enumerate(ends):
            self.hold(_go(self.foot, "up", min(max(end[1] - self.foot[1] - 1 - i % 2, 1), high - 1)), end)

    def hold(self, at, to):
        for i in range(8):
            left = [to[k] - at[k] for k in range(3)]
            along = 0 if abs(left[0]) >= abs(left[2]) else 2
            out = ("west" if left[0] < 0 else "east") if along == 0 else ("north" if left[2] < 0 else "south")
            nxt = _go(at, out if i % 2 == 0 or left[1] <= 0 else "up")
            if not self.clear(nxt, at):
                nxt = _go(at, out)
            if left[along] == 0 and nxt[1] == at[1] or not self.clear(nxt, at) or nxt in self.leaves:
                return
            self.put(nxt, self.branch)
            at = nxt

    def dead(self, high, luck, random):
        broken = high < 4 or random.nextFloat() < .3
        bole = max(1 if broken else 2, int(high * (.55 + .4 * random.nextFloat() if broken else .45 + .25 * random.nextFloat()) + .5))
        self.trunk(bole, luck, random)
        turn = random.nextInt(4)
        if not broken:
            self.bough(_go(self.foot, "up", bole - 1), FROM2D[turn + 1 & 3], random.nextBoolean(), int((high - bole) * 1.7 + .5), True, 2, random)
        limbs = random.nextInt(2) if high < 4 else 1 + random.nextInt(3) if broken else 2 + random.nextInt(2) + high // 5
        lowest = max(1, int(bole * .4 + .5))
        for i in range(limbs):
            y = min(bole - 1, lowest + int((bole - lowest) * (i + random.nextFloat()) / limbs))
            length = 1 + random.nextInt(2) if random.nextFloat() < .3 else 4 + random.nextInt(2 + high // 4)
            turn += 2 if random.nextFloat() < .65 else 1
            self.bough(_go(self.foot, "up", y), FROM2D[turn & 3], random.nextBoolean(), length, False, 1 + length // 4, random)

    def spar(self, high, luck, random):
        broken = random.nextFloat() < .3
        bole, turn = int(high * (.6 if broken else .8) + .5), random.nextInt(4)
        self.trunk(bole, luck, random)
        if not broken:
            for y in range(bole, high):
                self.put(_go(self.foot, "up", y), self.branch)
        for y in range((high + 2) // 3, bole if broken else high - 1):
            if random.nextFloat() >= .6:
                continue
            turn += 1 + random.nextInt(3)
            self.bough(_go(self.foot, "up", y), FROM2D[turn & 3], random.nextBoolean(), 1 + random.nextInt(3 if y < bole // 2 else 2), False, 0, random)

    def log(self, high, luck, random):
        way = FROM2D[int(4 * roll(luck, 1))]
        for k in range(high):
            at = _go(self.foot, way, k)
            if not self.b.inside(at[0], at[2]) or not self.free(at) or bumps(*self.b.get(*_go(at, "down"))[:2]) != WHOLE:
                return
            self.put(at, self.trunk_, "x" if way in FLIP else "z")

    def crown(self, feet, bare, top, long):
        """The crown of an old cedar on a trunk that is there already, in the columns ``feet``: limbs leave it at every one or two levels from
        ``bare`` up, turned by 90 or 180 degrees, ``long`` and a bit at the lowest, each with a flat pad of leaves at its end. No lids: one sees up between them."""
        random, wood = Java(self.luck), lambda at: at in self.wood or self.b.get(*at)[0] in LOGS
        turn, y = random.nextInt(4), bare
        while y < top:
            way = FROM2D[turn & 3]
            fx, fz = feet[random.nextInt(len(feet))]
            left = (top - y) / max(1, top - bare)
            length = max(1, round(.6 + long * left + .8 * random.nextFloat()))
            at = (fx, y, fz)
            if not wood(at):
                at = next(((x, y, z) for x, z in feet if wood((x, y, z))), at)
            while wood(_go(at, way)):
                at = _go(at, way)
            aside, stem = CCW[way] if random.nextBoolean() else CW[way], at
            for i in range(length):
                n = _go(at, "up" if i == length - 1 and length > 2 else aside if i > 1 and random.nextFloat() < .3 else way)
                if n in self.wood or not self.free(n) or self.edge(n) < 1.5 or any(_go(n, side) != at and _go(n, side) in self.wood for side in SIDES if i or side in (CW[way], CCW[way])):
                    break
                self.put(n, self.branch)
                at = n
            if at != stem:
                self.pad(at, min(1.4 + .8 * left, self.edge(at)), dice(self.luck, at[0], at[1], at[2]))
            turn += 2 if random.nextFloat() < .55 else 1
            y += 1 if left < .55 or random.nextFloat() < .5 else 2
        for k in (0, 1):
            for x, z in feet:
                if (x, top - 1, z) in self.wood:
                    self.leaf((x, top + k, z))
        # Short sprays round the upper stem, so that the top is no bare pole.
        for y in range((bare + top) // 2, top):
            for x, z in feet:
                if (x, y, z) in self.wood:
                    for way in HORIZONTAL:
                        if roll(dice(self.luck, y, 6, ord(way[0]))) < .6:
                            self.leaf(_go((x, y, z), way))

    def edge(self, at) -> float:
        """How far it is to the nearest side of the template: a crown grows away from that, or it would be cut off there."""
        x = self.b.x(at[0])
        return min(x, self.b.w - 1 - x, at[2], self.b.d - 1 - at[2])

    def pad(self, middle, r, luck):
        far = math.ceil(r)
        for dx in range(-far, far + 1):
            for dz in range(-far, far + 1):
                at = (middle[0] + dx, middle[1], middle[2] + dz)
                d = math.hypot(dx, dz)
                if d <= r + .2 - .8 * roll(dice(luck, at[0], 0, at[2])):
                    self.leaf(at)
                    if d < r - 1.1:
                        self.leaf(_go(at, "up"))

    # ---- parts

    def bough(self, start, out, left, length, up, forks, random):
        aside, last, grown, at = CCW[out] if left else CW[out], None, [], start
        for i in range(length):
            rise = (i == 0 or last != "up" or random.nextFloat() < .4) if up else i > 1 and i < length - 1 and (last != "up" or random.nextFloat() < .25)
            side = out if i == 0 or random.nextFloat() < .6 else aside
            nxt = None
            for way in ("up" if rise else side, side, aside if side == out else out, "up" if i > 1 or up else side):
                if self.clear(_go(at, way), at):
                    nxt, last = _go(at, way), way
                    break
            if nxt is None:
                break
            self.put(nxt, self.branch)
            at = nxt
            grown.append(at)
        for i in range(1, len(grown) - 1):
            if forks <= 0:
                break
            if random.nextFloat() >= .5:
                continue
            forks -= 1
            way = OPP[aside] if random.nextBoolean() else aside
            self.bough(grown[i], way, random.nextBoolean(), 1 + random.nextInt(max(1, length - i)), False, 0, random)
        return at

    def clear(self, at, came) -> bool:
        if max(abs(at[0] - self.foot[0]), abs(at[2] - self.foot[2])) > self.REACH or not self.free(at) or at in self.wood:
            return False
        return all(n == came or n not in self.wood for n in (_go(at, way) for way in SIDES))

    def lump(self, middle, r, flat, luck):
        for dx in range(-r - 1, r + 2):
            for dy in range(-r, r + 1):
                for dz in range(-r - 1, r + 2):
                    at = (middle[0] + dx, middle[1] + dy, middle[2] + dz)
                    if math.sqrt(dx * dx + (dy / flat) ** 2 + dz * dz) <= r + .6 - .9 * roll(dice(luck, *at)):
                        self.leaf(at)

    def disc(self, middle, r, luck):
        far = math.ceil(r)
        for dx in range(-far, far + 1):
            for dz in range(-far, far + 1):
                at = (middle[0] + dx, middle[1], middle[2] + dz)
                if math.hypot(dx, dz) <= r + .2 - .7 * roll(dice(luck, at[0], 0, at[2])):
                    self.leaf(at)


def join(b, cells) -> None:
    """Each branch among ``cells`` looks round for what it goes on into, as BranchBlock does."""
    for at in cells:
        if not (b.inside(at[0], at[2]) and b.low <= at[1] <= b.top) or b.get(*at)[0] not in BRANCHES:
            continue
        name, props, nbt = b.get(*at)
        props, root = {"waterlogged": props.get("waterlogged", "false")}, "none"
        for way in SIDES:
            n = _go(at, way)
            other = b.get(*n)[0] if b.inside(n[0], n[2]) and b.low <= n[1] <= b.top else AIR
            props[way] = "true" if other in LOGS or other in BRANCHES or is_leaves(other) else "false"
            if way in HORIZONTAL and other in LOGS and root == "none":
                root = way
        b.set(*at, name, {**props, "root": root}, nbt)


# ---------------------------------------------------------------- places and their data

def views(shots: dict) -> list[dict]:
    """The place's views: between the eye of an image and what one is to see, the land puts no tree that would stand over the line of sight.
    An image's ``wide`` is that of the fan to what it looks at; ``fans`` are more of them from the same eye, each (to, wide): to a gate at one
    side, or past a ridge, so that there is sky behind it."""
    return [{"from": list(s["eye"]), "to": list(to), "wide": wide} for s in shots.values() for to, wide in [*([(s["look"], s["wide"])] if s.get("wide") else []), *s.get("fans", [])]]


def lifted(scene, at) -> list[float]:
    """A point of the plan of a place's one building, over the land that is found for it: in that building, if it stands higher than the land."""
    parts = scene.PLACE["parts"]
    up = parts[0].get("at", (0, 0, 0))[1] if len(parts) == 1 else 0
    return [at[0], round(at[1] + up, 3), at[2]] if up and 0 <= at[0] <= scene.W and 0 <= at[2] <= scene.D else list(at)


def templates(id: str, scene) -> list[tuple[dict, str, Wild, int]]:
    """Every template of a place, made and checked: its part's data, its path under ``<id>/``, itself, its number."""
    out = []
    for part in scene.PLACE["parts"]:
        if "mast" in part:
            continue
        name = part.get("name", "")
        for n in range(part.get("dressings", getattr(scene, "DRESSINGS", 1))):
            b = scene.build(n, name) if name else scene.build(n)
            way_in = getattr(scene, "WAY_IN", [])
            way_in = way_in.get(name, []) if isinstance(way_in, dict) else way_in
            b.check(way_in, part.get("walls", ()), part.get("seat") == "water", getattr(scene, "PITS", ()), f"{id} {name} {n}")
            out.append((part, f"{name}_{n}" if name else str(n), b, n))
    return out


def data(id: str, scene, made=None) -> dict:
    """The place as apoc-land reads it (its record ``Place``), with what only the templates know: ``tools/land/places.py`` writes it."""
    made = made if made is not None else templates(id, scene)
    place = json.loads(json.dumps(scene.PLACE))
    for part, source in zip(place["parts"], scene.PLACE["parts"]):
        mine = [(path, b) for p, path, b, _ in made if p is source]
        if not mine:
            continue
        weights = part.pop("weights", [1] * len(mine))
        part.pop("name", None), part.pop("dressings", None)
        part["templates"] = [{"id": f"apoc_land:{id}/{path}", "weight": w, **({"processors": f"apoc_land:{id}/{path}"} if b.processors()["processors"] else {}), "rim": b.rim()}
                             for (path, b), w in zip(mine, weights)]
        part.setdefault("at", [0, 0, 0])
        part["ground"] = 1 - mine[0][1].low
    if views(scene.SHOTS):
        place["views"] = [{**v, "from": lifted(scene, v["from"]), "to": lifted(scene, v["to"])} for v in views(scene.SHOTS)]
    return place


def write_json(path: Path, doc) -> bool:
    text = json.dumps(doc, ensure_ascii=False, indent=2) + "\n"
    if path.exists() and path.read_text(encoding="utf-8") == text:
        return False
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8", newline="\n")
    return True


def write(id: str, scene) -> list[tuple[dict, str, Wild, int]]:
    """Writes a place's templates and the processor list of each."""
    assert not ELSEWHERE, "WILD_ROOTS is for pictures only"
    made = templates(id, scene)
    for _, path, b, _ in made:
        b.save(id, path, module="land")
        if b.processors()["processors"]:
            write_json(LAND / f"worldgen/processor_list/{id}/{path}.json", b.processors())
    return made


# ---------------------------------------------------------------- pictures without the game

LOOK = {  # ground, patches of another, its trees, what grows; haze: how the air is
    "cedar_hills": dict(top="town_soil", patch=("town_turf", .42), trees=[("cedar", 5, .86, 15, 24, "town_leaves_pine", "town_trunk")], plants=[("moss_carpet_patch", .14), ("leaf_litter", .1), ("twigs", .05), ("shrub", .03), ("fern", .06)], haze="b1bdb9", sky=("98a5a8", "b1bdb9"), fog=(8, 150)),
    "snow_wood": dict(top="snow_ground", patch=("snow_ground", .4), trees=[("cedar", 9, .8, 7, 12, "snowy_leaves", "town_trunk"), ("dead", 14, .5, 5, 9, "snowy_leaves", "birch_trunk")], plants=[("dwarf_bamboo", .05), ("dry_grass", .02)], haze="b8c3be", sky=("9fabac", "b8c3be"), fog=(8, 140)),
    "snow_field": dict(top="snow_ground", patch=("snow_ground", .4), trees=[("dead", 26, .35, 6, 10, "snowy_leaves", "birch_trunk"), ("cedar", 30, .3, 7, 11, "snowy_leaves", "town_trunk")], plants=[("dry_grass", .04), ("dwarf_bamboo", .01)], haze="cdd6da", sky=("a9b5ba", "cdd6da"), fog=(30, 400)),
    "mist_wood": dict(top="town_turf", patch=("town_soil", .4), trees=[("broadleaf", 6, .9, 5, 9, "town_leaves", "town_trunk")], plants=[("leaf_litter", .12), ("shrub", .05), ("weeds", .1), ("fern", .05)], haze="b8c3be", sky=("9fabac", "b8c3be"), fog=(8, 140)),
    "dead_wood": dict(top="town_soil", patch=("town_turf", .3), trees=[("dead", 6, .8, 5, 13, "town_leaves_withered", "bare_trunk")], plants=[("leaf_litter", .15), ("twigs", .1), ("dry_grass", .1)], haze="aaa6af", sky=("a19fa8", "aaa6af"), fog=(6, 130)),
    "wild_grass": dict(top="town_turf", patch=("town_soil", .2), trees=[("broadleaf", 16, .12, 4, 6, "town_leaves", "town_trunk")], plants=[("dry_grass", .2), ("weeds", .15), ("tall_dry_grass", .1)], haze="c0c8c3", sky=("b0babb", "c0c8c3"), fog=(20, 400)),
}


class Country:
    """The land round a place as the game would make it, more or less, for a picture: the slope it was found on, brought to its rims, trees and
    plants of a look by their own dice, none in a view or in the box, and the way that leads there. A Wild cannot be so large: this has no bounds."""

    def __init__(self, b: Wild, place: dict, look: str, seed: int, around: int, rise: float, rough: float, lead, sunk=(0, 0)):
        self.b, self.place, self.seed, self.around, self.look = b, place, seed, around, LOOK[look]
        self.low, self.top, self.dice = -60, 90, seed
        self.cells: dict[tuple, tuple[str, dict, None]] = {}
        rim = [(x, z, h) for side, row in b.rim().items() for i, h in enumerate(row) if h is not None
               for x, z in [{"north": (i, 0), "south": (i, b.d - 1), "west": (0, i), "east": (b.w - 1, i)}[side]]]
        self.h: dict[tuple[int, int], int] = {}
        for x in range(-around, b.w + around):
            for z in range(-around, b.d + around):
                if 0 <= x < b.w and 0 <= z < b.d:
                    continue
                h = rise * (b.d - 1 - z) / (b.d - 1) + rough * (waves(seed, x, z, 23) + .5 * waves(seed ^ 5, x, z, 11) - .75) * 2
                near = min(math.hypot(rx - x, rz - z) for rx, rz, _ in rim[::3])
                if near < 34:
                    near = min(math.hypot(rx - x, rz - z) for rx, rz, _ in rim)
                    t = [rh for rx, rz, rh in rim if math.hypot(rx - x, rz - z) < near + .01]
                    t = sum(t) / len(t)
                    h = max(t - near, min(t + near, h))
                self.h[(x, z)] = round(h)
        # As the game lays a lead (Track in apoc-land), its middle cell by cell from the door on: three wide, it leaves at the rim's height, follows the land, and
        # climbs only where it runs along the blocks, a block before each step and one behind; the land beside it is brought to it.
        way = {}
        for line in lead:
            y = min((math.hypot(rx - line[0][0], rz - line[0][1]), rh) for rx, rz, rh in rim)[1]
            go = lambda i: (line[i + 1][0] - line[i][0], line[i + 1][1] - line[i][1]) if 0 <= i < len(line) - 1 else None
            rested = 0
            for i, (x, z) in enumerate(line):
                along = go(i) or go(i - 1)
                rested += 1
                if i > 3 and rested > 1 and 0 in along and along == go(i - 1) == go(i - 2) and go(i) and (x, z) in self.h and self.h[(x, z)] != y:
                    y, rested = y + (1 if self.h[(x, z)] > y else -1), 0
                for k in (-1, 0, 1):
                    for at in [(x + k * along[1], z + k * along[0])] if 0 in along else [(x + k, z + j) for j in (-1, 0, 1)]:
                        if at in self.h:
                            way.setdefault(at, y)
        self.path = dict.fromkeys(way, 1)
        for (x, z), h in way.items():
            for dx in range(-3, 4):
                for dz in range(-3, 4):
                    at, off = (x + dx, z + dz), max(abs(dx), abs(dz))
                    if at in self.h and at not in way:
                        self.h[at] = max(h - off, min(h + off, self.h[at]))
        self.h.update(way)
        for (x, z), h in self.h.items():
            way = (x, z) in self.path
            top = "flagstone_path" if way else self.look["patch"][0] if waves(seed ^ 9, x, z, 9) > 1 - self.look["patch"][1] * .9 else self.look["top"]
            self.cells[(x, h, z)] = (F + top, {}, None)
            for y in range(h - 5, h):
                self.cells[(x, y, z)] = (F + "town_soil", {}, None)
        led = {at: self.h[at] for at in self.path if at in self.h}
        for (x, z), h in led.items():               # where it climbs along the blocks its upper row is a stair (Way.steps)
            for d in HORIZONTAL:
                dx, _, dz = DIR_VEC[d]
                if led.get((x + dx, z + dz)) == h - 1 and led.get((x - dx, z - dz), h) == h:
                    self.cells[(x, h, z)] = (F + "shrine_stone_stairs", {"facing": OPP[d], "half": "bottom", "shape": "straight"}, None)
                    break

    def inside(self, x, z):
        return (x, z) in self.h

    def get(self, x, y, z):
        return self.cells.get((x, y, z), (AIR, {}, None))

    def free(self, x, y, z):
        return self.get(x, y, z)[0] in AIR_LIKE

    def set(self, x, y, z, name, props=None, nbt=None):
        if (x, z) in self.h or 0 <= x < self.b.w and 0 <= z < self.b.d and self.b.cells.get((x, y - self.b.low, z), (AIR,))[0] in AIR_LIKE:
            self.cells[(x, y, z)] = (full(name), {str(k): str(v) for k, v in (props or {}).items()}, nbt)

    def seen(self, x: float, z: float, top: float) -> bool:
        """Whether a tree there that high would stand in a view."""
        for v in self.place.get("views", []):
            (ax, ay, az), (bx, by, bz) = v["from"], v["to"]
            long = math.hypot(bx - ax, bz - az)
            t = ((x - ax) * (bx - ax) + (z - az) * (bz - az)) / long ** 2
            if 0 < t < 1 and abs((x - ax) * (bz - az) - (z - az) * (bx - ax)) / long <= 1.5 + t * v["wide"] / 2 and top > ay + t * (by - ay):
                return True
        return False

    def grow(self):
        under = self.place.get("trees") == "under"
        for shape, every, chance, low, high, leaf, trunk in self.look["trees"]:
            for i in range((-self.around) // every, (self.b.w + self.around) // every + 1):
                for k in range((-self.around) // every, (self.b.d + self.around) // every + 1):
                    luck = dice(self.seed, i, 3, k)
                    if roll(luck, 0) >= chance:
                        continue
                    x, z = i * every + int(every * roll(luck, 1)), k * every + int(every * roll(luck, 2))
                    off = max(-x, x - self.b.w + 1, -z, z - self.b.d + 1)
                    if (x, z) not in self.h or off < (2 if under else 6) or self.seen(x + .5, z + .5, self.h[(x, z)] + low + int((high - low + 1) * roll(luck, 0))) or any((x + p, z + q) in self.path for p in (-1, 0, 1) for q in (-1, 0, 1)):
                        continue
                    if any(self.cells.get((x + p, y, z + q), (AIR,))[0] in TRUNKS for p in (-2, -1, 0, 1, 2) for q in (-2, -1, 0, 1, 2) for y in range(self.h[(x, z)] + 1, self.h[(x, z)] + 3)):
                        continue
                    grown = Tree(self, (x, self.h[(x, z)] + 1, z), F + trunk, F + ("bare_branch" if trunk == "bare_trunk" else "town_branch"), F + leaf, shape, low, high, luck, start=False)
                    grown.stand = lambda grown=grown: _loose(self, grown)
                    grown.__init__(self, grown.foot, grown.trunk_, grown.branch, grown.leaf_, shape, low, high, luck)
        eyes = [v["from"] for v in self.place.get("views", [])]
        for (x, z), h in self.h.items():
            at = (x, h + 1, z)
            if at in self.cells or (x, z) in self.path and roll(dice(self.seed, x, 8, z)) > .25:
                continue
            if any(math.hypot(ex - x - .5, ez - z - .5) < 2.4 for ex, _, ez in eyes):
                continue                    # whoever looks does not stand with his face in a fern
            luck, sum_ = roll(dice(self.seed, x, 7, z)), 0
            for name, much in self.look["plants"]:
                sum_ += much
                if luck < sum_:
                    self.cells[at] = (F + name, {"facing": HORIZONTAL[int(4 * roll(dice(self.seed, x, 7, z), 2))], **({"variant": str(int(4 * roll(dice(self.seed, x, 7, z), 3)))} if name in ("fern", "weeds") else {})}, None)
                    break
        return self


def _loose(country, grown):
    """As Tree.stand, for a land that has no edge one could fall over: what lies beyond is left out."""
    for at in grown.leaves:
        if country.get(*at)[0] in AIR_LIKE:
            country.set(*at, grown.leaves[at], {})
    for at, (name, props) in grown.wood.items():
        if country.get(*at)[0] in AIR_LIKE or is_leaves(country.get(*at)[0]):
            country.set(*at, name, props)
    join(country, set(grown.wood))


def text(name: str, props: dict) -> str:
    return name + ("[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]" if props else "")


def scene_of(id: str, scene, n: int = 0, look: str | None = None, seed: int = 42, around: int = 40, rise: float | None = None, rough: float = 3, made: Wild | None = None, part: str = "", things=()) -> tuple[Wild, list, Country]:
    """A dressing of a place in the land it stands in, as a scene of tools/preview. ``things``: more blocks, (state, x, y, z), y None: on the ground."""
    b = made or (scene.build(n, part) if part else scene.build(n))
    b.auto_connect_blocks()
    place = {**scene.PLACE, "views": views(scene.SHOTS)}
    look = look or getattr(scene, "LOOK", "cedar_hills")
    rim = b.rim()
    if rise is None:
        rise = (rim["north"][b.w // 2] or 0) - (rim["south"][b.w // 2] or 0)
    country = Country(b, place, look, seed, around, rise, rough, getattr(scene, "LEAD", [])).grow()
    for what in things:
        country.cells[(what[1], what[2] if what[2] is not None else country.h[(what[1], what[3])] + 1, what[3])] = (*split(what[0]), None)
    # What the template has of the land is the look's own.
    own = {TOP: F + LOOK[look]["top"], UNDER: F + "town_soil"}
    blocks = [[text(name, props), x, y, z] for (x, y, z), (name, props, _) in country.cells.items()]
    for (x, y, z), (name, props, _) in b.cells.items():
        if name == TOP and waves(seed ^ 9, x, z, 9) > 1 - LOOK[look]["patch"][1] * .9:
            name = F + LOOK[look]["patch"][0]
        if name not in AIR_LIKE:
            blocks.append([text(own.get(name, name), props), x, y + b.low, z])
    for (x, y, z), name, props, _ in b.swaps:
        if name == "apoc_raid:loot_container":
            blocks.append([text(name, props), x, y + b.low, z])
    return b, [{"blocks": blocks, "at": [0, 0, 0]}], country


def shoot(job: dict, out: Path) -> None:
    """Has tools/preview draw a job."""
    out.mkdir(parents=True, exist_ok=True)
    path = out / "job.json"
    if ELSEWHERE:
        job["roots"] = [str(ROOT).replace("\\", "/"), *ELSEWHERE]
    path.write_text(json.dumps(job), encoding="utf-8")
    subprocess.run(["bash", str(ROOT / "tools/preview/preview.sh").replace("\\", "/"), str(path).replace("\\", "/")], check=True, cwd=ROOT)


def pictures(id: str, scene, out: Path, n: int = 0, look: str | None = None, seed: int = 42, only=None, size=(1600, 900), more: dict | None = None, part: str = "", bare: bool = False, **land) -> None:
    """Draws the images of a place from their own points, in its land, into ``out``. ``more``: further shots of tools/preview."""
    name = look or getattr(scene, "LOOK", "cedar_hills")
    air = LOOK[name]
    b, cells, country = scene_of(id, scene, n, name, seed, part=part, things=getattr(scene, "OUTSIDE", ()), **land)
    lit = {"sky": list(air["sky"]), "sun": [-.35, .9, .3], "ambient": .5}
    shots = []
    for key, s in {**scene.SHOTS, **(more or {})}.items():
        if only and key not in only:
            continue
        s = dict(s)
        s.pop("wide", None), s.pop("fans", None)
        high = s.pop("high", False)
        if "eye" in s:
            # One stands on the ground there is, not where the plan thought it; ``high``: from the air.
            foot = (math.floor(s["eye"][0]), math.floor(s["eye"][2]))
            if foot in country.h and not high:
                s["eye"] = (s["eye"][0], country.h[foot] + 2.62, s["eye"][2])
            s.setdefault("fog", list(air["fog"]))
        shots.append({"out": str(out / f"{id}_{n}_{key}.png").replace("\\", "/"), "width": size[0], "height": size[1], **lit, **({"fov": 70} if "eye" in s else {}), **{k: list(v) if isinstance(v, tuple) else v for k, v in s.items()}})
    shoot({"scene": cells, "shots": shots}, out)
