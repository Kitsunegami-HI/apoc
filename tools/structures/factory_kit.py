"""What the factories of one template are built with: a voxel world one writes to in words, ground that frays out into the
land, checks for what has gone wrong in them before, and the files a building of one template needs.

A block is written as in room_kit: ``name facing state=value``, without the mod's name.
"""
from __future__ import annotations

import json
from pathlib import Path

from jigsaw_writer import VoxelWorld, _write_sparse_nbt
from nbt_writer import ASSETS, BIG_SPECS, DIR_VEC, FULL_CUBE_BLOCKS, INDESTRUCTIBLE_BLOCKS, OPP, WALL_MOUNTED_BLOCKS, big, collides
from room_kit import full

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "apoc-facility/src/main/resources/data/apoc_facility"
AIR, VOID = "minecraft:air", "minecraft:structure_void"
# Joined to its like at its sides, left and right as it looks out: with one only before or behind it, it was put in crosswise.
RUNS = {full(name) for name in ("conveyor_belt", "cable_trench_grate", "guard_pipe", "guardrail", "insulator_frame", "name_board")}
GLASS = ("window_", "shopfront_glass", "sawtooth_skylight", "mall_storefront_glass", "boarded_window")


def words(what: str) -> tuple[str, dict[str, str]]:
    name, *rest = what.split()
    return full(name), {**{"facing": w for w in rest if w in DIR_VEC}, **dict(w.split("=") for w in rest if "=" in w)}


def dice(*of: int) -> float:
    """From 0 to 1, always the same for the same numbers."""
    h = 0x9E3779B97F4A7C15
    for n in of:
        h = (h ^ (n & 0xFFFFFFFF)) * 0xFF51AFD7ED558CCD & (1 << 64) - 1
        h ^= h >> 33
    return (h >> 20 & 0xFFFFF) / 0x100000


class Site(VoxelWorld):
    def put(self, x: int, y: int, z: int, what: str, nbt: dict | None = None) -> None:
        self.set(x, y, z, *words(what), nbt)

    def box(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, what: str) -> None:
        self.fill(x0, y0, z0, x1, y1, z1, *words(what))

    def big(self, x: int, y: int, z: int, what: str, loot: dict | None = None) -> None:
        """A thing of several cells, its lower front left one here, left as one looks the way it faces."""
        name, props = words(what)
        big(self, name.split(":")[1], x, y, z, props.pop("facing"), loot, **props)

    def ring(self, x0: int, y0: int, z0: int, x1: int, y1: int, z1: int, what: str) -> None:
        """Four walls."""
        self.box(x0, y0, z0, x1, y1, z0, what), self.box(x0, y0, z1, x1, y1, z1, what)
        self.box(x0, y0, z0, x0, y1, z1, what), self.box(x1, y0, z0, x1, y1, z1, what)

    def patch(self, what: str, *cells: tuple[int, int, int], of: str | None = None) -> None:
        """Another look of a wall or a floor, in cells one next to the other."""
        for at in cells:
            assert of is None or self.get(*at)[0] == full(of), f"{at} is {self.get(*at)[0]}, not {of}"
            self.put(*at, what)

    def windows(self, x, y, z, what: str, looks: str) -> None:
        """Windows along a wall, ``x``, ``y``, ``z`` a number or (first, last); ``looks``: one letter a column, repeated: ``w``hole, ``b``roken, ``n``ailed up."""
        span = lambda v: range(v[0], v[1] + 1) if isinstance(v, tuple) else (v,)
        name, props = words(what)
        for n, (xx, zz) in enumerate((xx, zz) for xx in span(x) for zz in span(z)):
            for yy in span(y):
                self.set(xx, yy, zz, name, {**props, "condition": {"w": "whole", "b": "broken", "n": "boarded"}[looks[n % len(looks)]]})

    def frayed(self, x0: int, z0: int, x1: int, z1: int, what: str, deep: int = 2, seed: int = 0) -> None:
        """Ground whose edge is ragged: the last ``deep`` rows thin out, and where nothing is written the land's own stays."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                edge = min(x - x0, x1 - x, z - z0, z1 - z)
                if edge < deep and dice(seed, x // 2, z // 2) * .55 + dice(seed + 1, x, z) * .45 > (edge + 1) / (deep + 1.2):
                    continue
                if self.get(x, 0, z)[0] == VOID:
                    self.put(x, 0, z, what)

    def _earth(self, x: int, y: int, z: int) -> None:
        """What grows at the edge brings a bit of earth with it: the land's own may lie a block lower there."""
        assert self.get(x, y, z)[0] in (AIR, VOID), f"Nothing grows at {(x, y, z)}, in {self.get(x, y, z)[0]}"
        if y == 1 and self.get(x, 0, z)[0] == VOID:
            self.put(x, 0, z, "town_soil")

    def grass(self, *places: tuple[int, int], y: int = 1) -> None:
        for x, z in places:
            self._earth(x, y, z)
            self.big(x, y, z, "silver_grass " + ("north", "east", "south", "west")[int(dice(x, z) * 4)])

    def weeds(self, *places: tuple[int, int], y: int = 1) -> None:
        for x, z in places:
            self._earth(x, y, z)
            self.put(x, y, z, f"weeds {('north', 'east', 'south', 'west')[int(dice(z, x) * 4)]} variant={int(dice(x, z, 1) * 3)}")

    def climb(self, side: str, *cells: tuple[int, int, int]) -> None:
        """Ivy on the wall to that side of these cells."""
        for at in cells:
            assert collides(*self.get(at[0] + DIR_VEC[side][0], at[1], at[2] + DIR_VEC[side][2])[:2]), f"No wall {side} of the ivy at {at}"
            self.put(*at, f"ivy {side}=true")

    # ---- checks -------------------------------------------------------------------------------------------------------------------
    def check(self) -> None:
        """What was found wrong in the first factories: rows laid crosswise, posts with nothing under them, things on window panes, states nobody chose."""
        wrong = []
        for at, (name, props, _) in sorted(self.cells.items()):
            x, y, z = at
            if name in RUNS:
                fx, _, fz = DIR_VEC[props["facing"]]
                like = lambda dx, dz: self.get(x + dx, y, z + dz)[:2][0] == name
                if (like(fx, fz) or like(-fx, -fz)) and not (like(fz, fx) or like(-fz, -fx)):
                    wrong.append(f"{name} at {at} lies across its row")
            if name in ("apoc_facility:steel_post", "apoc_facility:timber_post") and props.get("axis") == "y" and self.get(x, y - 1, z)[0] in (AIR, VOID) and y > 0:
                wrong.append(f"{name} at {at} stands on nothing")
            if name in WALL_MOUNTED_BLOCKS and name != "apoc_facility:caged_ladder":
                bx, _, bz = DIR_VEC[OPP[props["facing"]]]
                if any(pane in self.get(x + bx, y, z + bz)[0] for pane in GLASS):
                    wrong.append(f"{name} at {at} hangs on a window")
            if name.startswith("apoc_facility:") and name not in BIG_SPECS:
                for key in _chosen(name) - set(props):
                    wrong.append(f"{name} at {at}: its {key} is not said")
        assert not wrong, "Wrong in the building:\n  " + "\n  ".join(wrong[:40])


def _chosen(name: str, seen: dict[str, set[str]] = {}) -> set[str]:
    """Of the states a block is drawn by, those one has to say."""
    if name not in seen:
        path = ASSETS / "blockstates" / f"{name.split(':')[1]}.json"
        doc = path.read_text(encoding="utf-8") if path.exists() else ""
        seen[name] = {key for key in ("state", "condition") if f"{key}=" in doc or f'"{key}"' in doc}
    return seen[name]


def export(w: VoxelWorld, name: str, markers, ground_level: int | None = None) -> None:
    """The template ``<name>/main``, its pool ``<name>/start`` and its processors ``<name>``, which put raid's spawn markers in.
    ``ground_level``: which layer of the template is level with the ground, if it is not the lowest one."""
    size = (w.max_x - w.min_x + 1, w.max_y - w.min_y + 1, w.max_z - w.min_z + 1)
    assert max(size) <= 48, f"{name} is {size}: no template is over 48"
    at = lambda x, y, z: (x - w.min_x, y - w.min_y, z - w.min_z)
    cells = {at(*pos): cell[:2] for pos, cell in w.cells.items()}
    n = _write_sparse_nbt(DATA / f"structure/{name}/main.nbt", *size, cells, {at(*pos): cell[2] for pos, cell in w.cells.items() if cell[2] is not None})
    element = {"element_type": "minecraft:single_pool_element"} if ground_level is None else {"element_type": "apoc_facility:sunk_pool_element", "ground_level": ground_level}
    _json(f"worldgen/template_pool/{name}/start.json", {"fallback": "minecraft:empty", "elements": [
        {"weight": 1, "element": {**element, "location": f"apoc_facility:{name}/main", "projection": "rigid", "processors": f"apoc_facility:{name}"}}]})
    for x, y, z in markers:
        floor = w.get(x, y - 1, z)[0]
        assert w.get(x, y, z)[0] == w.get(x, y + 1, z)[0] == AIR, f"The marker at {(x, y, z)} is not free"
        assert floor in FULL_CUBE_BLOCKS and floor not in INDESTRUCTIBLE_BLOCKS, f"The marker at {(x, y, z)} stands on {floor}"
    _json(f"worldgen/processor_list/{name}.json", {"processors": [
        {"processor_type": "apoc_facility:other_mods", "blocks": [{"at": list(at(*m)), "state": {"Name": "apoc_raid:spawn_marker"}} for m in markers]}]})
    print(f"{name}: {size[0]}x{size[1]}x{size[2]}, {n} blocks")


def _json(path: str, doc: dict) -> None:
    out = DATA / path
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8")
