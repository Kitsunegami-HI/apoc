"""Furnishes the rooms a builder has made, from plans one can read.

A builder makes its rooms, doors and markers first; then ``Rooms(builder, markers)`` puts in what stands there. A plan is a floor
seen from above, a character a block, rows from north to south:

    r.plan(6, -8, 15, '''
        W B . P
        . . . .
        d . . #
    ''', {"W": ("steel_wardrobe south", loot_marks(base=16)), "B": "steel_bookshelf south condition=empty x2", "d": "desk east"})

Blanks are left out. ``.`` is left alone; ``#`` says that something is there already (which is checked: a plan that has slipped
is found out). What a character stands for is written as in ``Rooms.put``, in a pair with its loot marks if it is searched.

Nothing is put where something stands, on a spawn marker or beside one, or right before or behind a door.
"""
from __future__ import annotations

from collections import deque

from nbt_writer import (
    AIR_LIKE,
    BIG_SPECS,
    CCW,
    CW,
    DIR_VEC,
    FULL_CUBE_BLOCKS,
    HAND_PASSABLE_DOORS,
    NON_COLLIDING_PASSABLE,
    OPP,
    TALL_MACHINES,
    big,
    collides,
    is_searchable_container,
    long_bed,
    tall_machine,
    walks_through,
)

LOCKED_DOORS = {"apoc_facility:armory_grate_door", "apoc_facility:vault_steel_door", "apoc_facility:blast_airlock_door"}
FREE = {"minecraft:air", "minecraft:structure_void"}
# What plans say often: with ``.format(facing)``, a bookshelf nothing is searched in, pallet racks, and the shop's plain shelves.
SHELF = "steel_bookshelf {} condition=empty"
RACK, EMPTY = "pallet_rack {} condition=loaded", "pallet_rack {} condition=empty"
BARE, FALLEN = "industrial_shelf {} condition=empty", "industrial_shelf {} condition=collapsed"
STOCKED = "industrial_shelf {} condition=stocked"
# The walls a room can be faced with something else on, and the floors.
PLAIN_WALLS = {"apoc_facility:weathered_concrete", "apoc_facility:bunker_dado_concrete"}
PLAIN_FLOORS = {"apoc_facility:weathered_concrete", "minecraft:gray_concrete"}
# For count(): the lamps; the full blocks that are furniture; and how the names end of what is a wall without being a full block.
LAMPS = {f"apoc_facility:{name}" for name in ("industrial_lamp", "mall_ceiling_light", "cleanroom_light_panel", "high_bay_lamp", "surgical_lamp")}
SOLID_FURNITURE = {f"apoc_facility:{name}" for name in (
    "ammo_shelf", "canteen_counter", "crate_stack", "equipment_crate", "export_supply_pallet", "gabion_barrier", "gun_workbench", "morgue_locker",
    "pallet_cargo", "reception_counter", "server_rack", "shipping_crate", "trailer_generator")}
WALLISH = ("_door", "_wall", "_stairs", "_slab", "_fence", "_railing", "_partition", "_glass", "_tarp", "_shutter", "_ladder", "_truss", "_scaffolding",
           "_pilaster", "rusted_iron_grate", "shoji_screen", "balcony_panel")


def full(name: str) -> str:
    return name if ":" in name else f"apoc_facility:{name}"


def material(what: str) -> tuple[str, dict[str, str]]:
    """``name state=value ...``, as floors and walls are named: ``town_wood_slab type=double``."""
    name, *states = what.split()
    return full(name), dict(state.split("=") for state in states)


class Rooms:
    def __init__(self, b, markers=(), keep=()) -> None:
        """``markers``: where things spawn; they and the blocks round them stay free. ``keep``: more blocks that do."""
        self.b = b
        self.keep: dict[tuple[int, int, int], str] = {}
        for x, y, z in markers:
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    for dy in (0, 1):
                        self.keep[(x + dx, y + dy, z + dz)] = f"beside the marker at {(x, y, z)}"
        self.markers = set(markers)
        self.errors: list[str] = []
        for x, y, z in keep:
            for dy in (0, 1):
                self.keep[(x, y + dy, z)] = "to be kept free"
        for (x, y, z), (name, props, _) in list(b.cells.items()):
            if name in HAND_PASSABLE_DOORS or name in LOCKED_DOORS:
                dx, _, dz = DIR_VEC[props["facing"]]
                for k in (-1, 1):
                    self.keep[(x + k * dx, y, z + k * dz)] = f"at the door at {(x, y, z)}"

    def _want(self, name: str, *cells: tuple[int, int, int]) -> bool:
        """Whether ``name`` may have the ``cells``; if not, why not is told by done()."""
        before = len(self.errors)
        for at in cells:
            there, why = self.b.get(*at)[0], self.keep.get(at)
            if there not in FREE:
                self.errors.append(f"{name} at {at}: {there} is there")
            elif why is not None and (full(name) not in NON_COLLIDING_PASSABLE or at in self.markers):
                self.errors.append(f"{name} at {at} is {why}")
        return len(self.errors) == before

    def done(self) -> None:
        assert not self.errors, "Could not furnish the rooms:\n  " + "\n  ".join(self.errors)

    def set(self, name: str, x: int, y: int, z: int, facing: str | None = "north", loot: dict | None = None, **props) -> None:
        if self._want(name, (x, y, z)):
            self.b.set(x, y, z, full(name), {**({"facing": facing} if facing else {}), **props}, loot)

    def put(self, what: str, x: int, y: int, z: int, loot: dict | None = None) -> None:
        """``name facing state=value ... xN``: a block, N of it one on another; ``a + b`` is b on top of a. Besides blocks:

        ``desk``: an office desk one sits at from the side it faces, with a screen and a chair (``bare``: without);
        ``bunk``, ``stretcher``, ``bed`` (an army hospital's), ``ward`` (a clinic's): their pillow is here and to the side they face; ``locker``; ``tank``: a specimen tank;
        ``case``: a weapon case, the left half here; a thing of several cells (BIG_SPECS) has its lower front left cell here, left as it looks out.
        """
        for one in what.split("+"):
            name, *words = one.split()
            facing = next((w for w in words if w in DIR_VEC), None)
            props = dict(w.split("=") for w in words if "=" in w)
            high = next((int(w[1:]) for w in words if w[0] == "x" and w[1:].isdigit()), 1)
            front, back = (DIR_VEC[facing], DIR_VEC[OPP[facing]]) if facing else (None, None)
            if name == "desk":
                self.set("office_desk", x, y, z, facing)
                if "bare" not in words:
                    self.set("crt_monitor", x, y + 1, z, facing)
                    self.set("swivel_chair", x + front[0], y, z + front[2], OPP[facing])
            elif name in ("bunk", "stretcher"):
                name = "bunk_bed_frame" if name == "bunk" else "field_stretcher"
                if self._want(name, *((x + k * back[0], y + up, z + k * back[2]) for k in (0, 1) for up in range(high))):
                    long_bed(self.b, name, x, y, z, facing, high)
                y += high - 1
            elif name in ("bed", "ward"):
                name = "military_hospital_bed" if name == "bed" else "hospital_ward_bed"
                self.set(f"{name}_head", x, y, z, facing)
                self.set(f"{name}_foot", x + back[0], y, z + back[2], facing)
            elif name == "locker":
                self.set("tall_locker_bottom", x, y, z, facing, loot)
                self.set("tall_locker_top", x, y + 1, z, facing)
                y += 1
            elif name == "case":
                self.set("weapon_case_left", x, y, z, facing, loot)
                left = DIR_VEC[CCW[facing]]
                self.set("weapon_case_right", x + left[0], y, z + left[2], facing)
            elif name == "tank":
                for half in ("lower", "upper"):
                    self.set("bio_specimen_tank", x, y + (half == "upper"), z, facing, half=half, **props)
                y += 1
            elif full(name) in TALL_MACHINES:
                if self._want(name, (x, y, z), (x, y + 1, z)):
                    tall_machine(self.b, name, x, y, z, facing, loot, **props)
                y += 1
            elif full(name) in BIG_SPECS:
                w, h, d = BIG_SPECS[full(name)]
                side = DIR_VEC[CW[facing]]
                if self._want(name, *((x + side[0] * i + back[0] * k, y + j, z + side[2] * i + back[2] * k)
                                      for i in range(w) for j in range(h) for k in range(d))):
                    big(self.b, name, x, y, z, facing, loot, **props)
                y += h - 1
            else:
                for k in range(high):
                    self.set(name, x, y + k, z, facing, loot if k == 0 else None, **props)
                y += high - 1
            y, loot = y + 1, None

    def things(self, y: int, *places: tuple) -> None:
        """Each ``(what, x, z)``, or ``(what, x, z, loot)`` if it is searched."""
        for what, x, z, *loot in places:
            self.put(what, x, y, z, *loot)

    def row(self, what: str, x0: int, y: int, z0: int, x1: int, z1: int, step: int = 1, but=()) -> None:
        """``what`` from (x0, z0) to (x1, z1), every ``step``; not at the places ``but`` names (their x, or their z)."""
        for x in range(x0, x1 + 1, step if x1 > x0 else 1):
            for z in range(z0, z1 + 1, step if z1 > z0 else 1):
                if (x if x1 > x0 else z) not in but:
                    self.put(what, x, y, z)

    def plan(self, x0: int, y: int, z0: int, rows: str, legend: dict) -> None:
        for dz, line in enumerate(line.replace(" ", "") for line in rows.split("\n") if line.strip()):
            for dx, c in enumerate(line):
                at = (x0 + dx, y, z0 + dz)
                if c == "#":
                    if self.b.get(*at)[0] in AIR_LIKE:
                        self.errors.append(f"The plan has something at {at}, where there is nothing")
                elif c != ".":
                    assert c in legend, f"The plan's {c!r} at {at} is not in its legend"
                    what, loot = legend[c] if isinstance(legend[c], tuple) else (legend[c], None)
                    self.put(what, *at, loot)

    def lamps(self, y: int, places, broken=(), off=(), name: str = "industrial_lamp") -> None:
        """Lamps under the ceiling, at (x, z); the ``broken`` ones flicker."""
        for x, z in places:
            if self.b.get(x, y + 1, z)[0] in AIR_LIKE:
                self.errors.append(f"The lamp at {(x, y, z)} hangs from nothing")
            self.set(name, x, y, z, "north", state="broken" if (x, z) in broken else "off" if (x, z) in off else "on")

    def tray(self, y: int, across: int, start: int, end: int, along: str = "x", but=()) -> None:
        """A cable tray under the ceiling the length of a corridor, wherever nothing is in its way."""
        for k in range(start, end + 1):
            x, z = (k, across) if along == "x" else (across, k)
            if k not in but and self.b.get(x, y, z)[0] == "minecraft:air":
                self.set("bunker_cable_tray", x, y, z, "east" if along == "x" else "north")

    def floor(self, x0: int, y: int, z0: int, x1: int, z1: int, name: str) -> None:
        """Lays another floor (``y`` is the floor's own) where there is a plain one; or a ceiling, if ``y`` is the ceiling's."""
        for z in range(z0, z1 + 1):
            for x in range(x0, x1 + 1):
                if self.b.get(x, y, z)[0] in PLAIN_FLOORS:
                    self.b.set(x, y, z, *material(name))

    def walls(self, x0: int, y: int, z0: int, x1: int, z1: int, high: int, name: str, openings: bool = False) -> None:
        """Faces the plain walls round a room, whose inside corners these are, with ``name``; not those another room shows too.
        ``openings``: those beside a door or a window as well. Without it they stay bare, as they do in the bunker."""
        ring = 1 if openings else 0  # how far from the room it does not matter that a block is open
        for z in range(z0 - 1, z1 + 2):
            for x in range(x0 - 1, x1 + 2):
                if x0 <= x <= x1 and z0 <= z <= z1:
                    continue
                beyond = [(x + dx, z + dz) for dx, _, dz in DIR_VEC.values()
                          if not (x0 - ring <= x + dx <= x1 + ring and z0 - ring <= z + dz <= z1 + ring)]
                for k in range(high):
                    if self.b.get(x, y + k, z)[0] in PLAIN_WALLS and all(self.b.get(bx, y + k, bz)[0] in FULL_CUBE_BLOCKS for bx, bz in beyond):
                        self.b.set(x, y + k, z, *material(name))

    def stencil(self, kind: str, x: int, y: int, z: int, facing: str = "north", face: str = "floor") -> None:
        self.set("stencil_decal", x, y, z, facing, face=face, kind=str(STENCILS.index(kind)))


STENCILS = ("ahead", "right", "1", "2", "3", "4", "stripes", "corner", "walk", "live")


def _built(name: str) -> bool:
    """Whether it is part of the building, and no furniture."""
    return name not in SOLID_FURNITURE and (name in FULL_CUBE_BLOCKS or "window" in name or name.endswith(WALLISH))


def count(b, x0: int, y: int, z0: int, x1: int, z1: int) -> str:
    """The numbers of the table in README.md for one room, whose inside corners these are; one stands at ``y``."""
    def up(x: int, z: int) -> list[tuple[str, dict[str, str]]]:
        """What is in a column of the room, from the floor to the ceiling, if there is one within 16."""
        column = []
        for k in range(y, y + 16):
            name, props = b.get(x, k, z)[:2]
            if _built(name):
                break
            column.append((name, props))
        return column

    def straight(x: int, z: int, dx: int, dz: int) -> int:
        n = 0
        while (x + n * dx, z + n * dz) in clear:
            n += 1
        return n

    columns = {(x, z): up(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)}
    floor = {at for at, column in columns.items() if column}
    things = {at for at in floor if collides(*columns[at][0])}
    free = floor - things
    near = sum(any((x + i, z + k) in things for i in range(-2, 3) for k in range(-2, 3)) for x, z in free)
    clear = {at for at in free if len(columns[at]) > 1 and "curtain" not in columns[at][1][0]}
    longest = max((straight(*at, *way) for at in clear for way in ((1, 0), (0, 1))), default=0)
    cells = [cell for column in columns.values() for cell in column]
    boxes = sum(is_searchable_container(*cell) for cell in cells)
    lamps = [props.get("state", "on") for name, props in cells if name in LAMPS]
    lit = len(lamps) - lamps.count("off")
    return (f"{len(floor)} blocks of floor: {100 * len(things) / max(1, len(floor)):.0f} in 100 with furniture, {100 * near / max(1, len(free)):.0f}% of the rest within 2 of some; "
            f"{boxes} searched, {len(things) / max(1, boxes):.0f} blocks of furniture to each; {lit} lamps lit, {len(floor) / max(1, lit):.0f} blocks of floor to each; "
            f"{lamps.count('broken')} of {len(lamps)} broken; longest straight {longest}")


def walk(get, seeds, bears) -> set[tuple[int, int, int]]:
    """Where one gets to on foot from ``seeds``, two blocks tall, a block up or down at a time, through the locked doors too, and through
    windows whose glass is out (PropBlock.bare). ``bears(x, y, z)``: whether there is something to stand on under that cell."""
    def through(x: int, y: int, z: int) -> bool:
        name, props = get(x, y, z)[:2]
        return walks_through(get, x, y, z) or name in LOCKED_DOORS or props.get("condition") == "broken"

    def stands(x: int, y: int, z: int) -> bool:
        return bears(x, y, z) and through(x, y, z) and through(x, y + 1, z)

    seen = {s for s in seeds if stands(*s)}
    todo = deque(seen)
    while todo:
        x, y, z = todo.popleft()
        for dx, _, dz in DIR_VEC.values():
            for dy in (0, 1, -1):
                n = (x + dx, y + dy, z + dz)
                if n in seen or not stands(*n) or dy == 1 and not through(x, y + 2, z) or dy == -1 and not through(n[0], y + 1, n[2]):
                    continue
                seen.add(n)
                todo.append(n)
    return seen


def assert_all_in_reach(cells: dict, get, seeds, bears, but=()) -> None:
    """Every container can be walked up to, and every door walked through; ``but``: those that are not to be."""
    walked = walk(get, seeds, bears)
    lost = []
    for (x, y, z), (name, props, _) in cells.items():
        if (x, y, z) in but:
            continue
        if is_searchable_container(name, props):
            far = (1, 2) if name in BIG_SPECS else (1,)  # a bus is searched from beside it, though its container is in the middle
            if not any((x + k * dx, y + dy, z + k * dz) in walked for k in far for dx, _, dz in DIR_VEC.values() for dy in (0, -1, 1)):
                lost.append(f"{name} at {(x, y, z)}")
        elif (name in HAND_PASSABLE_DOORS or name in LOCKED_DOORS) and get(x, y - 1, z)[0] != name and (x, y, z) not in walked:
            lost.append(f"the door {name} at {(x, y, z)}")
    assert not lost, "No way on foot to " + "; ".join(sorted(lost)[:20])
