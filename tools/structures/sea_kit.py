"""What the ships, the rafts and the wrecks are built with: a hull out of a ship's lines, water in a hold, and the checks that
go with water. ``b`` is any of the builders (VoxelWorld, StructureBuilder); a height ``sea`` is that of the top block of the
water, in the builder's own numbers: 0 in a VoxelWorld as the harbour's are built, ``ground_level`` in a StructureBuilder.

    lines = Lines(length=100, beam=23, draught=7, side=7)
    ship = hull(w, 0, 0, 15, lines, PAINT, decks=[(-3, "deck_plate"), (2, "deck_plate")])      her bow to the west
    ...  her rooms, all of them dry
    flood(w, [(60, -5, 15)], 0)                       water in the hold that is to have it, once everything stands in it
    assert_tight(w, 0)                                nothing runs into the others, whatever happens beside them
    reached = assert_all_in_reach(w, [(50, 1, -1)], 0)       every box can be got at, on foot and swimming
    w.audit(locked_seeds=[], entrance_seed=(40, 8, 15), unlocked_targets=[...], reached=reached)

A template is put down with ``"liquid_settings": "ignore_waterlogging"`` and no block asks its neighbours: a hull with a hole in
it stands there dry until somebody touches a block beside the hole, and then the ship fills. Only this file sees it.

Run by itself it tries its own checks on small hulls, tight ones and others.
"""
from __future__ import annotations

from collections import deque
from dataclasses import dataclass
from functools import lru_cache
import json
import math
from pathlib import Path

from jigsaw_writer import _write_sparse_nbt
from nbt_writer import (
    BIG_SPECS,
    DIR_VEC,
    FULL_CUBE_BLOCKS,
    HAND_PASSABLE_DOORS,
    INDESTRUCTIBLE_BLOCKS,
    OPP,
    ROOT,
    boxes_of,
    collides,
    is_searchable_container,
    is_sturdy_face,
    walks_through,
)
from room_kit import LOCKED_DOORS, full

WATER, AIR, VOID, BUBBLES = "minecraft:water", "minecraft:air", "minecraft:structure_void", "minecraft:bubble_column"
SIDES = {"west": (-1, 0, 0), "east": (1, 0, 0), "north": (0, 0, -1), "south": (0, 0, 1), "down": (0, -1, 0), "up": (0, 1, 0)}
OTHER = {**OPP, "down": "up", "up": "down"}
# What one climbs (the game's tag minecraft:climbable, with ours): one is in the same cell with it.
CLIMBED = {"apoc_facility:caged_ladder", "apoc_facility:steel_scaffolding", "minecraft:ladder", "minecraft:scaffolding", "minecraft:vine"}
# An open one has nothing to keep water back with (BulkheadDoorBlock is no door of the game's): dry on both sides, or not at all.
# Whole blocks to bump into, but drawn with gaps: under water one sees air in them.
HOLLOW = {"apoc_facility:gantry_steel_truss", "apoc_facility:pier_piling"}
NO_SEAL = {"apoc_facility:hermetic_blast_door", "apoc_facility:heavy_bulkhead_door", "apoc_facility:cleanroom_airlock_door"}


# ------------------------------------------------------------------------------------------------------------- a ship's hull

@dataclass(frozen=True)
class Lines:
    """What a ship is like, in blocks; she is as wide to port as to starboard, so ``beam`` is odd.

    ``draught`` and ``side``: her hull from the waterline down to the keel and up to the deck amidships, the waterline's own
    layer not counted. ``sheer``: how much higher the deck is at the bow, and at the stern. ``rake``: how far the stem leans out from the keel
    up to the deck. ``entry``: how far from the stem she is as wide as she gets, ``run``: from how far before the stern she draws in.
    ``bluff``: how full her bow is, from 0, a knife, to 1, a barge. ``flare``: how much of her width near the bow she has
    lost at the waterline. ``transom``: how wide her stern is at the deck, of her beam; under water she always comes to an edge there.
    ``bulwark``: how high her side goes on over the deck, and how far aft from the stem (None: all round).
    """
    length: int
    beam: int
    draught: int
    side: int
    sheer: tuple[int, int] = (2, 0)
    rake: int = 8
    entry: int = 26
    run: int = 22
    bluff: float = 0.5
    flare: float = 0.25
    transom: float = 0.7
    bulwark: tuple[int, int | None] = (1, None)

    def __post_init__(self) -> None:
        assert self.beam % 2 == 1, f"a beam of {self.beam} has no middle: she needs an odd one"
        assert self.entry > 0 < self.run and self.entry + self.run <= self.length, f"entry {self.entry} and run {self.run} are to be more than 0, and together no more than her length, {self.length}"

    def deck(self, x: int) -> int:
        """How high her deck is ``x`` blocks from the stem's head, over the waterline: whole steps, one block at a time."""
        fore, aft = self.sheer
        near, far = max(0.0, 1 - x / (self.length * 0.4)), max(0.0, 1 - (self.length - 1 - x) / (self.length * 0.3))
        return self.side + round(fore * near ** 1.6) + round(aft * far ** 1.6)

    def half(self, x: int, y: int) -> int | None:
        """How many blocks she reaches to either side of her middle line, ``x`` from the stem's head and ``y`` over the waterline; None where she is not."""
        top = self.deck(x)
        if not -self.draught <= y <= top or not 0 <= x < self.length:
            return None
        up = (y + self.draught) / (top + self.draught)          # 0 at the keel, 1 at the deck
        stem = round(self.rake * (1 - up) ** 1.2)
        stern = self.length - 1 - round(self.run * 0.4 * (1 - up) ** 2)
        if not stem <= x <= stern:
            return None
        b = self.beam / 2
        fore = min(1.0, (x - stem + 0.8) / (self.entry * (1.15 - 0.35 * up)))
        if fore < 1:
            b *= 1 - (1 - fore) ** (1.2 + 1.6 * self.bluff)
            b *= 1 - self.flare * (1 - up) * (1 - fore)
        aft = min(1.0, (stern - x + 0.8) / self.run)
        if aft < 1:
            wide = self.transom * min(1.0, up * 1.6)                 # wide at the deck, an edge at the keel
            b *= wide + (1 - wide) * (1 - (1 - aft) ** 2)
        bottom = y + self.draught
        if bottom < 2:                                                # the turn of the bilge
            b *= 0.8 + 0.1 * bottom
        return max(0, math.floor(b))


@dataclass
class Ship:
    """What ``hull`` has put up: every cell of her, in the builder's own numbers."""
    lines: Lines
    x: int
    sea: int
    middle: int
    bow: str
    shell: set
    inside: set
    deck: set

    def at(self, x: int, y: int, z: int) -> tuple[int, int, int]:
        """The cell ``x`` from the stem's head, ``y`` over the waterline and ``z`` to starboard of her middle line, wherever her bow is."""
        return (self.x + x, self.sea + y, self.middle - z) if self.bow == "west" else (self.x + self.lines.length - 1 - x, self.sea + y, self.middle + z)


def hull(b, x0: int, sea: int, middle: int, lines: Lines, paint, decks=(), bow: str = "west") -> Ship:
    """Puts up a hull that lies along x from ``x0``, her middle line at z ``middle``, and leaves her empty: a shell a block thick without a gap,
    air inside, her weather deck and those of ``decks``, each ``(how high over the waterline, block)``, laid from side to side.

    ``paint``: what she is plated with, by where: ``bottom`` under the waterline, ``boot`` at it, ``side`` over it, ``deck``, and ``bulwark``
    (left out: as ``side``); or a function of the region and the cell that gives the block, with its states after it as in ``floor``.
    """
    assert bow in ("west", "east"), f"her bow is to the west or to the east, not {bow}"
    region = {"bulwark": paint["side"], **paint} if isinstance(paint, dict) else None

    def put(where: str, at: tuple[int, int, int]) -> None:
        name, *states = (region[where] if region else paint(where, *at)).split()
        b.set(*at, full(name), dict(s.split("=") for s in states))

    ship = Ship(lines, x0, sea, middle, bow, set(), set(), set())
    solid = {(x, y, z) for x in range(lines.length) for y in range(-lines.draught, lines.deck(x) + 1)
             if (half := lines.half(x, y)) is not None for z in range(-half, half + 1)}
    plan = {(x, z): y for x, y, z in solid if (x, y + 1, z) not in solid}
    rim = {(x, z) for x, z in plan if any((x + dx, z + dz) not in plan for dx in (-1, 0, 1) for dz in (-1, 0, 1))}
    laid = {y: block for y, block in decks}
    for x, y, z in solid:
        at = ship.at(x, y, z)
        top = (x, y + 1, z) not in solid
        # Closed to the four sides and below, which is how water goes; and round the corners, so that each plate has another beside it.
        skin = (x, y - 1, z) not in solid or any((x + dx, y, z + dz) not in solid for dx in (-1, 0, 1) for dz in (-1, 0, 1))
        if top:
            ship.deck.add(at)
            put("side" if (x, z) in rim else "deck", at)              # from outside she is plated up to her rail
        elif skin:
            ship.shell.add(at)
            put("bottom" if y < 0 else "boot" if y == 0 else "side", at)
        else:
            ship.inside.add(at)
            if y in laid:
                name, *states = laid[y].split()
                b.set(*at, full(name), dict(s.split("=") for s in states))
            else:
                b.set(*at, AIR)
    high, far = lines.bulwark
    for x, z in rim:
        if far is None or x < far:
            for k in range(1, high + 1):
                put("bulwark", ship.at(x, plan[x, z] + k, z))
    return ship


# --------------------------------------------------------------------------------------------------------------------- water

@lru_cache(maxsize=None)
def _table() -> dict[str, str]:
    doc = json.loads((Path(__file__).resolve().parent / "water.json").read_text(encoding="utf-8"))
    return {f"{mod}:{name}": sort for mod, sorts in doc.items() for sort, names in sorts.items() for name in names}


def water_does(name: str) -> str:
    """``holds``: it can have water in its own cell; ``washes``: water takes its place; ``stops``: neither, shut or open."""
    if name in (AIR, WATER, VOID, BUBBLES):
        return "washes"
    if name in NO_SEAL:
        return "washes"
    known = _table().get(name)
    assert known or name.startswith("minecraft:"), (
        f"water.json does not say what water does to {name}: write it anew with "
        "APOC_WRITE_WATER=1 ./gradlew :apoc-facility:test --tests '*WaterTableTest'")
    return known or "stops"


def _wet_state(name: str, props: dict[str, str]) -> bool:
    return name in (WATER, BUBBLES) or props.get("waterlogged") == "true"


def _closed(name: str, props: dict[str, str], side: str) -> bool:
    """Whether that side of the block is shut from edge to edge: water in its cell or beside it does not get by there."""
    if name in FULL_CUBE_BLOCKS:
        return True
    boxes = boxes_of(name, props)
    if boxes is None:
        if side in ("up", "down"):
            half = props.get("type") if name.endswith("_slab") else props.get("half", "bottom") if name.endswith("_stairs") else None
            return half == "double" or half == ("top" if side == "up" else "bottom")
        if name.endswith("_stairs"):                                # shut where they lead to; is_sturdy_face has it the other way round
            return props.get("facing") == side and not props.get("shape", "straight").startswith("outer")
        return is_sturdy_face(name, props, side)
    axis, end = {"west": (0, 0), "east": (0, 16), "down": (1, 0), "up": (1, 16), "north": (2, 0), "south": (2, 16)}[side]
    a, c = (i for i in range(3) if i != axis)
    left = {(i, k) for i in range(16) for k in range(16)}
    for box in boxes:
        if (box[axis] if end == 0 else box[axis + 3]) == end:
            left -= {(i, k) for i, k in left if box[a] <= i and i + 1 <= box[a + 3] and box[c] <= k and k + 1 <= box[c + 3]}
    return not left


def _open_between(b, at: tuple[int, int, int], side: str) -> bool:
    dx, dy, dz = SIDES[side]
    here, there = b.get(*at)[:2], b.get(at[0] + dx, at[1] + dy, at[2] + dz)[:2]
    return not _closed(*here, side) and not _closed(*there, OTHER[side])


def leaks(b, sea: int) -> list[tuple[tuple[int, int, int], tuple[int, int, int]]]:
    """Where water would run into a dry cell as soon as anything beside it stirs: the cell, and where it comes from.

    Every cell nobody has written counts as water at the waterline and under it, also where the bed may be; over it as air. Water runs to the four
    sides and down, not up: a pool in a floor stands. It takes the place of what ``washes``; into what ``holds`` it goes only as a whole block of water,
    between two others.
    """
    def there(at):
        return b.get(*at)[:2]

    wet = {at for at, (name, props, _) in b.cells.items() if _wet_state(name, props) or name == VOID and at[1] <= sea}
    todo = [at for at, (name, _, _) in b.cells.items() if at not in wet and name != VOID and water_does(name) != "stops"]
    # Water that stands higher than the sea can run off the edge of what is written.
    todo += {(x + dx, y + dy, z + dz) for x, y, z in wet if y > sea for dx, dy, dz in (*DIR_VEC.values(), (0, -1, 0))
             if y + dy > sea and there((x + dx, y + dy, z + dz))[0] == VOID}

    def is_wet(at) -> bool:
        return at in wet or at[1] <= sea and at not in b.cells

    soaked = True
    while soaked:                                                 # a thin window at a corner fills, and then the room behind it
        soaked = False
        for at in [at for at in todo if at not in wet and water_does(there(at)[0]) == "holds"]:
            x, y, z = at
            beside = sum(is_wet((x + SIDES[s][0], y, z + SIDES[s][2])) and _open_between(b, at, s) for s in DIR_VEC)
            below = (x, y - 1, z)
            if beside >= 2 and (is_wet(below) or collides(*there(below))):
                wet.add(at)
                soaked = True
    found = []
    for at in todo:
        if at in wet or water_does(there(at)[0]) == "holds":
            continue
        for side in (*DIR_VEC, "up"):
            dx, dy, dz = SIDES[side]
            of = (at[0] + dx, at[1] + dy, at[2] + dz)
            if is_wet(of) and _open_between(b, at, side):
                found.append((at, of))
                break
    return sorted(found)


def assert_tight(b, sea: int) -> None:
    """Nothing that is dry has water beside it that could get in."""
    found = leaks(b, sea)
    assert not found, f"{len(found)} leaks: " + "; ".join(
        f"{b.get(*at)[0].split(':')[1].replace('structure_void', 'the open')} at {at} beside {b.get(*of)[0].split(':')[1].replace('structure_void', 'the sea')} at {of}" for at, of in found[:12])


def flood(b, seeds, level: int, dry_ok=()) -> set[tuple[int, int, int]]:
    """Fills a hold: water from ``seeds`` to wherever it gets, up to ``level``; what stands there stands in it. The last thing done to it,
    as nothing is put into water by the tools that furnish rooms. Gives the cells that are wet now; what is over ``level`` keeps its air.

    What water would wash away must not be there, nor what cannot have water in its cell and does not fill it: that would be a bubble in the shape of a
    block. ``dry_ok``: names of those that may be, all the same.
    """
    kept = {full(name) for name in dry_ok}
    wet, wrong, todo = set(), {}, deque(seeds)
    for at in seeds:
        assert water_does(b.get(*at)[0]) != "stops" and at[1] <= level, f"No water can be let in at {at}: {b.get(*at)[0]} is there, and it is to stand at {level}"
    while todo:
        at = todo.popleft()
        if at in wet or at[1] > level or b.get(*at)[0] == VOID:                    # out by the breach it is the sea already
            continue
        name, props, nbt = b.get(*at)
        does = water_does(name)
        if does == "stops":
            if (name in HOLLOW or name not in FULL_CUBE_BLOCKS | HAND_PASSABLE_DOORS | LOCKED_DOORS) and name not in kept:
                wrong[at] = f"{name} at {at} cannot have water in it"
            continue
        if does == "washes" and name not in (AIR, WATER):
            wrong[at] = f"{name} at {at} would be washed away"
            continue
        wet.add(at)
        if does == "holds":
            b.set(*at, name, {**props, "waterlogged": "true"}, nbt)
        elif name == AIR:
            b.set(*at, WATER)
        for side, (dx, dy, dz) in SIDES.items():
            n = (at[0] + dx, at[1] + dy, at[2] + dz)
            if n in wet:
                continue
            if _open_between(b, at, side):
                todo.append(n)
            elif n[1] <= level and (box := b.get(*n))[0] in FULL_CUBE_BLOCKS and water_does(box[0]) == "holds":
                b.set(*n, box[0], {**box[1], "waterlogged": "true"}, box[2])           # a crate: it goes no further, but it stands in it
    assert not wrong, f"{len(wrong)} things that cannot be under water: " + "; ".join(sorted(wrong.values())[:12])
    return wet


# ----------------------------------------------------------------------------------------------------- on foot and swimming

def swim(b, seeds, sea: int, bed: int | None = None, breath: int = 24) -> dict[tuple[int, int, int], int]:
    """Where one gets to from ``seeds`` on foot, up and down ladders and through water, and how many blocks of diving each place is from
    the last air: 0 where one breathes. Places are where one's feet are, or all of him if he swims: a hole of one block will do for that.

    ``bed``: the lowest layer of the sea; what is not written under it is ground. ``breath``: no dive from air to air is longer
    than this many blocks. (One has 15 seconds and swims two blocks in a second, five if he hurries.)
    """
    xs, ys, zs = zip(*b.cells)
    low, high = (min(xs) - 1, min(ys) - 1, min(zs) - 1), (max(xs) + 1, max(max(ys), sea) + 3, max(zs) + 1)

    @lru_cache(maxsize=None)
    def cell(x, y, z):
        name, props = b.get(x, y, z)[:2]
        if name == VOID:
            name = AIR if y > sea else WATER if bed is None or y >= bed else "minecraft:stone"
        return name, props

    def inside(at) -> bool:
        return all(low[i] <= at[i] <= high[i] for i in range(3))

    def opens(x, y, z) -> bool:
        name, props = cell(x, y, z)
        return name in (WATER, AIR, BUBBLES) or name in CLIMBED or name in LOCKED_DOORS or walks_through(cell, x, y, z) or props.get("condition") == "broken"

    def wet(x, y, z) -> bool:
        return _wet_state(*cell(x, y, z))

    def bears(x, y, z) -> bool:
        name, props = cell(x, y - 1, z)
        return name not in (WATER, BUBBLES) and collides(name, props)

    def climbs(x, y, z) -> bool:
        return cell(x, y, z)[0] in CLIMBED

    @lru_cache(maxsize=None)
    def stays(x, y, z) -> bool:
        """Whether one can be there without falling."""
        return inside((x, y, z)) and opens(x, y, z) and (wet(x, y, z) or (bears(x, y, z) or climbs(x, y, z)) and opens(x, y + 1, z))

    def breathes(x, y, z) -> bool:
        return opens(x, y + 1, z) and not wet(x, y + 1, z)

    def falls(x, y, z):
        """Three blocks onto the ground, any height into water."""
        for down in range(1, y - low[1]):
            if stays(x, y - down, z):
                if down <= 3 or wet(x, y - down, z):
                    yield x, y - down, z
                return
            if not opens(x, y - down, z):
                return

    def ways(x, y, z):
        for dx, _, dz in DIR_VEC.values():
            nx, nz = x + dx, z + dz
            if stays(nx, y, nz):
                yield nx, y, nz
            if stays(nx, y + 1, nz) and opens(x, y + 1, z) and opens(x, y + 2, z) and not (wet(x, y, z) and wet(nx, y + 1, nz)):      # out of the water too, onto what is a block over it
                yield nx, y + 1, nz
            if not wet(x, y, z) and opens(nx, y, nz) and opens(nx, y + 1, nz):               # off an edge
                yield from falls(nx, y, nz)
        if climbs(x, y, z):                                                                  # or off the ladder
            yield from falls(x, y, z)
        for dy in (-1, 1):
            if stays(x, y + dy, z) and (wet(x, y, z) and wet(x, y + dy, z) or climbs(x, y, z) or climbs(x, y + dy, z)):
                yield x, y + dy, z

    reached: dict[tuple[int, int, int], int] = {}
    todo = deque()
    for at in seeds:
        assert stays(*at) and breathes(*at), f"One cannot start at {at}: {cell(*at)[0]}, under it {cell(at[0], at[1] - 1, at[2])[0]}"
        reached[at] = 0
        todo.append(at)
    while todo:                                                    # the nearest to air first: a place that has air puts what is round it right again
        at = todo.popleft()
        for n in ways(*at):
            far = 0 if breathes(*n) else reached[at] + 1
            if far <= breath and far < reached.get(n, breath + 1):
                reached[n] = far
                (todo.appendleft if far == 0 else todo.append)(n)
    return reached


def _beside(b, x: int, y: int, z: int, name: str):
    """From where a container is got at. Not through a wall nor round its corner: the sea is on the other side of it, and there one swims."""
    def shut(*at) -> bool:
        return b.get(*at)[0] in FULL_CUBE_BLOCKS

    for dy in (-1, 1):
        yield x, y + dy, z
    for dx, _, dz in DIR_VEC.values():
        out = [1, 2] if name in BIG_SPECS and b.get(x + dx, y, z + dz)[0] == name else [1]
        for k in out:
            nx, nz = x + k * dx, z + k * dz
            yield nx, y, nz
            for dy in (-1, 1):
                if not (shut(nx, y, nz) and shut(nx - dx, y + dy, nz - dz)):
                    yield nx, y + dy, nz


def assert_all_in_reach(b, seeds, sea: int, bed: int | None = None, breath: int = 24, dive: int = 8, but=()) -> dict[tuple[int, int, int], int]:
    """``room_kit.assert_all_in_reach`` for somebody who swims: every container can be got at, none of them more than ``dive`` blocks from air, and every
    door gone through. ``but``: those that are not to be. Gives what ``swim`` does: hand it to ``audit(reached=...)``."""
    reached = swim(b, seeds, sea, bed, breath)
    lost = []
    for (x, y, z), (name, props, _) in b.cells.items():
        if (x, y, z) in but:
            continue
        if is_searchable_container(name, props):
            held = min((reached[at] for at in _beside(b, x, y, z, name) if at in reached), default=None)
            if held is None or held > dive:
                lost.append(f"{name} at {(x, y, z)}" + (f", {held} blocks from air" if held else ""))
        elif (name in HAND_PASSABLE_DOORS or name in LOCKED_DOORS) and b.get(x, y - 1, z)[0] != name and (x, y, z) not in reached:
            lost.append(f"the door {name} at {(x, y, z)}")
    assert not lost, "No way to " + "; ".join(sorted(lost)[:20])
    return reached


# ------------------------------------------------------------------------------------------------------------------- writing

def save(place: str, worlds: list, markers=(), level: int = 0) -> None:
    """Writes a building of one piece, dressed in as many ways as there are ``worlds``: ``structure/<place>/<n>.nbt``, the pool it starts with, in which
    each is as likely, and the processors that put raid's spawn ``markers`` in, ``(x, y, z)`` or ``(x, y, z, their data)``, the same in all.
    ``level``: the layer that is level with the top block of the water, or for what stands on the bed with that of the ground."""
    data = ROOT / "apoc-facility/src/main/resources/data/apoc_facility"
    elements = []
    for n, w in enumerate(worlds):
        low = (w.min_x, w.min_y, w.min_z)
        size = (w.max_x - w.min_x + 1, w.max_y - w.min_y + 1, w.max_z - w.min_z + 1)
        assert max(size) <= 48, f"{place} is {size}: cut it up (export_jigsaw_tiles)"
        for x, y, z, *_ in markers:
            floor = w.get(x, y - 1, z)[0]
            assert w.get(x, y, z)[0] == w.get(x, y + 1, z)[0] == AIR and floor in FULL_CUBE_BLOCKS and floor not in INDESTRUCTIBLE_BLOCKS, f"No room for the marker {(x, y, z)}, on {floor}"
        cells = {tuple(at[i] - low[i] for i in range(3)): c for at, c in w.cells.items()}
        blocks = _write_sparse_nbt(data / f"structure/{place}/{n}.nbt", *size, {at: c[:2] for at, c in cells.items()}, {at: c[2] for at, c in cells.items() if c[2] is not None})
        elements.append({"weight": 1, "element": {
            "element_type": "apoc_facility:sunk_pool_element", "ground_level": level - w.min_y, "location": f"apoc_facility:{place}/{n}", "projection": "rigid",
            "processors": f"apoc_facility:{place}" if markers else "minecraft:empty"}})
        print(f"{place}/{n}: {size}, {blocks} blocks")
    files = {f"template_pool/{place}/start.json": {"fallback": "minecraft:empty", "elements": elements}}
    if markers:
        files[f"processor_list/{place}.json"] = {"processors": [{"processor_type": "apoc_facility:other_mods", "blocks": [
            {"at": [x - low[0], y - low[1], z - low[2]], "state": {"Name": "apoc_raid:spawn_marker"}, **({"nbt": more[0]} if more else {})} for x, y, z, *more in markers]}]}
    for path, doc in files.items():
        (data / "worldgen" / path).parent.mkdir(parents=True, exist_ok=True)
        (data / "worldgen" / path).write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8", newline="\n")


# ----------------------------------------------------------------------------------------------------------------- by itself

def _check() -> None:
    from jigsaw_writer import VoxelWorld
    from nbt_writer import audit_blockstates
    paint = {"bottom": "mall_cladding_red", "boot": "mall_cladding_red", "side": "mall_cladding_blue", "deck": "deck_plate"}

    def ship(lines: Lines, **more):
        w = VoxelWorld(0, lines.length + 3, -lines.draught - 2, 40, 0, lines.beam + 3)
        return w, hull(w, 2, 0, lines.beam // 2 + 2, lines, paint, **more)

    def fails(what, *words: str) -> None:
        try:
            what()
        except AssertionError as e:
            assert all(word in str(e) for word in words), f"it says {e}"
            return
        raise SystemExit(f"nothing was wrong with {words}")

    for lines in (Lines(100, 23, 7, 7, rake=13), Lines(160, 31, 8, 9, sheer=(3, 1), rake=16, entry=44, run=36), Lines(36, 11, 3, 2, rake=4, entry=10, run=8),
                  Lines(47, 13, 4, 2, sheer=(0, 0), rake=1, entry=4, run=4, bluff=1, transom=1, flare=0)):
        for bow in ("west", "east"):
            w, s = ship(lines, decks=[(-1, "deck_plate")], bow=bow)
            audit_blockstates(w.cells, w.in_bounds)
            assert_tight(w, 0)
            zs = {z for x, y, z in s.shell | s.deck}
            assert len(zs) == lines.beam and max(x for x, _, _ in s.shell | s.deck) - min(x for x, _, _ in s.shell | s.deck) == lines.length - 1, f"she is not as long and wide as {lines}"
            hole = next(at for at in sorted(s.shell) if at[1] == -2 and w.get(at[0], -2, at[2] + 1)[0] == AIR and w.get(at[0], -2, at[2] - 1)[0] == VOID)
            plate = w.get(*hole)
            w.set(*hole, AIR)
            fails(lambda: assert_tight(w, 0), "leaks", str(hole))
            w.set(*hole, "apoc_facility:porthole", {"facing": "north"})
            assert_tight(w, 0)
            w.set(*hole, *plate)

    # A wreck: a flooded hold with a breach under water and a pocket of air, a door, a dry hold.
    w, s = ship(Lines(36, 11, 6, 3, rake=3, entry=8, run=6))
    z = s.middle
    for at in sorted(s.inside):
        if at[0] == 20:
            w.set(*at, "apoc_facility:hull_plating")
    w.place_door(20, -4, z, "apoc_facility:ship_door", "west")
    w.set(24, -5, z, "apoc_facility:deck_plate")
    w.fill(21, -5, z - 1, 30, -5, z + 1, "apoc_facility:deck_plate")
    w.fill(12, -5, z - 1, 19, -5, z + 1, "apoc_facility:deck_plate")
    w.set(26, -4, z, "apoc_facility:steel_footlocker", {"facing": "west"})
    w.set(14, -4, z, "apoc_facility:contraband_case", {"facing": "south"})
    breach = [at for at in s.shell if at[0] in (16, 17) and at[2] > z and at[1] in (-3, -4)]
    for at in breach:
        w.set(*at, AIR)
    wet = flood(w, [breach[0]], -2)
    assert all(at[0] < 20 for at in wet) and w.get(14, -4, z)[1]["waterlogged"] == "true" and w.get(26, -4, z)[1].get("waterlogged") != "true"
    assert_tight(w, 0)
    side = max(at[2] for at in breach) + 1
    reached = assert_all_in_reach(w, [(17, 0, side)], 0)
    assert reached[(25, -4, z)] == 0 and reached[(16, -4, z)] > 0, "the dry hold has no air, or the wet one"
    fails(lambda: assert_all_in_reach(w, [(17, 0, side)], 0, breath=3), "No way to", "steel_footlocker")
    w.set(15, -4, z, "apoc_facility:blood_decal")
    fails(lambda: flood(w, [breach[0]], -2), "washed away")
    w.set(15, -4, z, WATER)
    w.set(20, -4, z, "apoc_facility:heavy_bulkhead_door", {"facing": "west"})
    fails(lambda: assert_tight(w, 0), "leaks")
    # A thin window with water on two sides fills, and then what is behind it (FlowingFluid.getNewLiquid); a whole one does not.
    leaky = {}
    for name in ("window_ribbon", "porthole"):
        for facing in DIR_VEC:
            w = VoxelWorld(0, 4, -3, 3, 0, 4)
            w.fill(1, -2, 1, 3, 0, 3, "apoc_facility:hull_plating")
            w.set(2, -1, 0, "apoc_facility:hull_plating")
            w.set(2, -1, 1, AIR)
            w.set(1, -1, 1, full(name), {"facing": facing, "condition": "whole"} if name == "window_ribbon" else {"facing": facing})
            leaky[name, facing] = leaks(w, 0)
    assert leaky["window_ribbon", "south"] == [((2, -1, 1), (1, -1, 1))] and not any(leaky["porthole", f] for f in DIR_VEC), f"windows leak {leaky}"
    # Stairs with water in them: shut behind, where they lead to, open at the foot.
    for facing, (dx, _, dz) in DIR_VEC.items():
        w = VoxelWorld(0, 6, -3, 3, 0, 6)
        w.fill(1, -2, 1, 5, 0, 5, "apoc_facility:hull_plating")
        w.set(3, -1, 3, "apoc_facility:steel_stairs", {"facing": facing, "half": "bottom", "shape": "straight", "waterlogged": "true"})
        w.set(3 + dx, -1, 3 + dz, AIR)
        assert_tight(w, 0)
        w.set(3 - dx, -1, 3 - dz, AIR)
        assert [at for at, _ in leaks(w, 0)] == [(3 - dx, -1, 3 - dz)]
    # A tank over the sea: tight, with a plate out of its floor, with one out of its side.
    w = VoxelWorld(0, 6, -3, 6, 0, 6)
    w.fill(1, -2, 1, 5, 4, 5, "apoc_facility:hull_plating")
    w.clear_air(2, -1, 2, 4, 1, 4)
    w.fill(2, 3, 2, 4, 3, 4, WATER)
    assert_tight(w, 0)
    w.set(3, 2, 3, AIR)
    fails(lambda: assert_tight(w, 0), "1 leaks", "(3, 2, 3)")
    w.set(3, 2, 3, "apoc_facility:hull_plating")
    w.set(1, 3, 3, WATER)
    fails(lambda: assert_tight(w, 0), "leaks", "the open", "(0, 3, 3)")
    # What is in a hull without a way in is not got at from the sea; one of her size hangs together by her plates.
    w, s = ship(Lines(40, 13, draught=6, side=3, sheer=(1, 0), rake=4, entry=9, run=8))
    edge = next(at for at in sorted(s.inside) if at[1] == 0)
    w.set(*edge, "apoc_facility:steel_footlocker", {"facing": "east"})
    fails(lambda: assert_all_in_reach(w, [(10, 0, 1)], 0), "steel_footlocker")
    w, s = ship(Lines(100, 23, 7, 7), decks=[(-3, "deck_plate"), (2, "deck_plate")])
    w.assert_no_floating_blocks()
    # A crate under water has water in its cell; a truss cannot have any. From the end of a ladder one drops into the water.
    w = VoxelWorld(0, 4, -4, 6, 0, 4)
    w.fill(0, -4, 0, 4, 6, 4, "apoc_facility:hull_plating")
    w.clear_air(1, -3, 1, 3, -1, 3)
    w.clear_air(2, 0, 2, 2, 6, 2)
    for y in (1, 2, 3):
        w.set(2, y, 2, "apoc_facility:caged_ladder", {"facing": "south"})
    w.set(1, -3, 1, "apoc_facility:shipping_crate", {"facing": "south"})
    flood(w, [(2, -1, 2)], -1)
    assert w.get(1, -3, 1)[1]["waterlogged"] == "true"
    reached = swim(w, [(2, 3, 2)], 0)
    assert reached[(2, -1, 2)] == 0 and reached[(3, -3, 3)] == 4, f"three down and two along is not {reached.get((3, -3, 3))}"
    w.set(3, -3, 1, "apoc_facility:gantry_steel_truss")
    w.set(3, -2, 1, AIR)
    fails(lambda: flood(w, [(3, -2, 1)], -1), "cannot have water")
    print("sea_kit: hulls, floods, leaks and dives are as they should be")


if __name__ == "__main__":
    _check()
