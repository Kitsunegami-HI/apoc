"""Furniture drawn as a plan: rows of letters, a letter a block, and a key that says what each letter stands for.

    lay(w, 7, 8, 32, '''
        m^i|^m
        ......
    ''', {"^": "ward_bed north", "i": "iv_stand south", "m": "vital_monitor south state=off", "|": "curtain east"})

puts the first letter at (7, 8, 32), the next one east of it, and the next row south. ``.`` leaves a cell as it is. A thing
stands on a floor, in a cell that is still air, or the builder stops and says where: nothing is ever put over a wall, a
container or a stair without a word.
"""
from __future__ import annotations

from nbt_writer import BIG_SPECS, DIR_VEC, OPP, big, collides, long_bed

DIRS = tuple(DIR_VEC)
AIR = "minecraft:air"

# Letters that mean the same in every medical building's plans; a room adds its own.
MEDICAL = {
    "^": "ward_bed north", "v": "ward_bed south", "<": "ward_bed west", ">": "ward_bed east",
    "|": "curtain east", "-": "curtain north",
    "i": "iv_stand south", "m": "vital_monitor south state=off", "M": "vital_monitor south state=on",
    "b": "body_bag north", "d": "body_bag east", "B": "biohazard_bin south",
    "g": "wheeled_gurney north", "G": "wheeled_gurney east", "w": "wheelchair west",
    "n": "waiting_bench north", "s": "waiting_bench south", "e": "waiting_bench east", "o": "waiting_bench west",
    ",": "scattered_papers north", ";": "scattered_papers east", "*": "broken_glass_debris north",
}


def _want(w, what: str, cells: list[tuple[int, int, int]], floor: bool = True) -> None:
    for at in cells:
        assert w.get(*at)[0] == AIR, f"{what} at {at} would take the place of {w.get(*at)[0]}"
    if floor:
        x, y, z = cells[0]
        assert collides(*w.get(x, y - 1, z)[:2]), f"{what} at {cells[0]} stands on {w.get(x, y - 1, z)[0]}"


def put(w, x: int, y: int, z: int, spec: str, loot: dict | None = None, floor: bool = True) -> None:
    """One thing, as ``name facing property=value ...``; ``a + b`` puts b on top of a. Besides the names of blocks:

    ``ward_bed``, ``military_bed``, ``bunk``, ``bunk2`` (two high), ``stretcher``: the pillow is here and on the side it faces;
    ``curtain``: a ward_curtain two high; ``tank``: a bio_specimen_tank; ``locker``: a tall locker. A thing of several cells
    (BIG_SPECS) has its lower front left cell here. ``loot`` goes on the lowest.
    """
    for level, one in enumerate(spec.split("+")):
        words = one.split()
        name, facing = words[0], next((word for word in words[1:] if word in DIRS), None)
        props = dict(word.split("=") for word in words[1:] if "=" in word)
        at, back = (x, y + level, z), DIR_VEC[OPP[facing]] if facing else None
        stands = floor and level == 0
        marks = loot if level == 0 else None
        if name in ("ward_bed", "military_bed"):
            _want(w, name, [at, (x + back[0], y + level, z + back[2])], stands)
            (w.place_ward_bed if name == "ward_bed" else w.place_military_bed)(*at, facing)
        elif name in ("bunk", "bunk2", "stretcher"):
            long_bed(w, "field_stretcher" if name == "stretcher" else "bunk_bed_frame", *at, facing, high=2 if name == "bunk2" else 1)
        elif name == "curtain":
            _want(w, name, [at, (x, y + 1, z)], stands)
            for up in (0, 1):
                w.set(x, y + up, z, "apoc_facility:ward_curtain", {"facing": facing})
        elif name == "tank":
            _want(w, name, [at, (x, y + 1, z)], stands)
            w.place_specimen_tank(*at, facing, **props)
        elif name == "locker":
            _want(w, name, [at, (x, y + 1, z)], stands)
            w.place_tall_locker(*at, facing, marks)
        elif f"apoc_facility:{name}" in BIG_SPECS:
            big(w, name, *at, facing, marks, **props)
        else:
            _want(w, name, [at], stands)
            if facing:
                props["facing"] = facing
            w.set(*at, name if ":" in name else f"apoc_facility:{name}", props, marks)


def lay(w, x0: int, y: int, z0: int, plan: str, key: dict[str, str]) -> None:
    """A room's furniture, from its plan (see above)."""
    rows = [row.strip() for row in plan.strip().splitlines()]
    assert len({len(row) for row in rows}) == 1, f"The rows of the plan at {(x0, y, z0)} are not of one length: {[len(r) for r in rows]}"
    for dz, row in enumerate(rows):
        for dx, letter in enumerate(row):
            if letter != ".":
                put(w, x0 + dx, y, z0 + dz, key[letter])


def partition(w, x0: int, z0: int, x1: int, z1: int, y0: int, y1: int, foot: str, wall: str) -> None:
    """A wall through what is still air: ``foot`` its lowest course, ``wall`` the rest."""
    for z in range(min(z0, z1), max(z0, z1) + 1):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(y0, y1 + 1):
                if w.get(x, y, z)[0] == AIR:
                    w.set(x, y, z, foot if y == y0 else wall)


def glaze(w, cells: list[tuple[int, int]], y0: int, y1: int, gone: tuple = ()) -> None:
    """Panes one sees through, from ``y0`` to ``y1`` over each (x, z); those in ``gone`` have been knocked out."""
    for x, z in cells:
        for y in range(y0, y1 + 1):
            w.set(x, y, z, AIR if (x, z) in gone else "apoc_facility:mall_storefront_glass")


def lamps(w, y: int, at: list[tuple], name: str = "cleanroom_light_panel", facing: str = "north") -> None:
    """Lamps under a ceiling, each (x, z) or (x, z, state): on, off, or broken, which flickers."""
    for x, z, *state in at:
        put(w, x, y, z, f"{name} {facing} state={state[0] if state else 'on'}", floor=False)


def strewn(x: int, z: int) -> bool:
    """Whether gravel shows at (x, z) of a yard: about one cell in eleven, in no line."""
    return (x * x * 7 + z * z * 3 + x * z * 5) % 11 == 0


def spill(w, y: int, at: list[tuple]) -> None:
    """Blood on a floor, each (x, z, amount), where nothing stands yet."""
    for x, z, amount in at:
        put(w, x, y, z, f"blood_decal amount={amount}")
