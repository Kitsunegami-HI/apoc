"""Furnishing the rooms of a building that a builder has put up: a hand that places things and says where they do not fit.

A builder raises walls, floors and stairs in its VoxelWorld, then gives it to a Fitter, which puts the props and the searched
containers in. Nothing is put over something else unawares, nor on a spawn marker: done() names every such place.
"""
from __future__ import annotations

from nbt_writer import DIR_VEC, OPP, big, long_bed

A = "apoc_facility:"
AIR = "minecraft:air"
# Things one walks through: they may lie beside a spawn marker.
FLAT = {"blood_decal", "scattered_papers", "ash_scorch_decal", "broken_glass_debris", "surface_cracks", "bullet_holes",
        "stencil_decal", "rust_stain_decal", "weeds", "leaf_litter", "moss_carpet_patch"}


def _span(v) -> list[int]:
    """3 -> [3]; (3, 6) -> [3, 4, 5, 6]; [3, 6] -> [3, 6]."""
    return [v] if isinstance(v, int) else list(range(v[0], v[1] + 1)) if isinstance(v, tuple) else list(v)


def _id(name: str) -> str:
    return name if ":" in name else A + name


class Fitter:
    """Puts things into rooms that are built. It refuses a cell that is taken, and the cells round a spawn marker."""

    def __init__(self, w, markers):
        self.w = w
        self.wrong: list[str] = []
        self.keep = {(x + dx, y + dy, z + dz) for x, y, z in markers for dx in (-1, 0, 1) for dy in (0, 1) for dz in (-1, 0, 1)}

    def put(self, name: str, x, y, z, facing: str | None = None, loot: dict | None = None, **props) -> None:
        """One thing, or one in every cell of the spans x, y, z."""
        for yy in _span(y):
            for zz in _span(z):
                for xx in _span(x):
                    there = self.w.get(xx, yy, zz)[0]
                    if there != AIR:
                        self.wrong.append(f"{name} at {(xx, yy, zz)}: {there} is there")
                    elif (xx, yy, zz) in self.keep and name not in FLAT:
                        self.wrong.append(f"{name} at {(xx, yy, zz)} stands on a spawn marker or beside it")
                    else:
                        state = {k: str(v) for k, v in props.items()}
                        if facing:
                            state["facing"] = facing
                        self.w.set(xx, yy, zz, _id(name), state, loot)

    def over(self, name: str, x, y, z, facing: str | None = None, **props) -> None:
        """The same, in the place of what is there: walls, floors, windows."""
        for yy in _span(y):
            for zz in _span(z):
                for xx in _span(x):
                    self.w.set(xx, yy, zz, _id(name), {**props, **({"facing": facing} if facing else {})})

    def wall(self, name: str, x, y, z, doors=()) -> None:
        """A wall along x or z where there is air yet, with doorways (from, to) three high, or (from, to, high)."""
        along_x = not isinstance(x, int)
        for yy in _span(y):
            for zz in _span(z):
                for xx in _span(x):
                    at = xx if along_x else zz
                    if any(d[0] <= at <= d[1] and yy < _span(y)[0] + (d[2] if len(d) > 2 else 3) for d in doors):
                        continue
                    if self.w.get(xx, yy, zz)[0] == AIR:
                        self.put(name, xx, yy, zz)

    def skin(self, old, new: str, x, y, z) -> None:
        """Every ``old`` in the box becomes ``new``."""
        olds = {_id(o) for o in ([old] if isinstance(old, str) else old)}
        for yy in _span(y):
            for zz in _span(z):
                for xx in _span(x):
                    if self.w.get(xx, yy, zz)[0] in olds:
                        self.w.set(xx, yy, zz, _id(new))

    def windows(self, kind: str, x, y, z, facing: str, broken=(), boarded=()) -> None:
        """Windows in a wall, ``facing`` the outside; ``broken``, ``boarded``: which of them, counted along the wall."""
        n = 0
        for zz in _span(z):
            for xx in _span(x):
                for yy in _span(y):
                    state = "broken" if n in broken else "boarded" if n in boarded else "whole"
                    self.w.set(xx, yy, zz, _id(kind), {"facing": facing, "condition": state})
                    n += 1

    def big(self, name: str, x: int, y: int, z: int, facing: str, loot: dict | None = None, **props) -> None:
        """nbt_writer.big: (x, y, z) is the lower front left cell, left as one looks the way it faces."""
        try:
            big(self.w, name, x, y, z, facing, loot, **props)
        except AssertionError as e:
            self.wrong.append(str(e))

    def bed(self, name: str, x: int, y: int, z: int, facing: str, high: int = 1) -> None:
        try:
            long_bed(self.w, name, x, y, z, facing, high)
        except AssertionError as e:
            self.wrong.append(str(e))

    def desk(self, x: int, y: int, z: int, facing: str, on: str | None = "crt_monitor", chair: bool = True) -> None:
        """An office desk, what is on it, and a chair on the side it is used from."""
        self.put("office_desk", x, y, z, facing)
        if on:
            self.put(on, x, y + 1, z, facing)
        if chair:
            dx, _, dz = DIR_VEC[facing]
            self.put("swivel_chair", x + dx, y, z + dz, OPP[facing])

    def stairs(self, name: str, x, y: int, z, facing: str, steps: int, under: str | None = None, headroom: int = 3) -> None:
        """A flight climbing the way it faces from its lowest step at (x, y, z); one of x and z is its width."""
        dx, _, dz = DIR_VEC[facing]
        for n in range(steps):
            for xx in _span(x):
                for zz in _span(z):
                    at = (xx + dx * n, y + n, zz + dz * n)
                    if under and n:
                        self.w.set(at[0], at[1] - 1, at[2], _id(under))
                    for up in range(1, headroom + 1):
                        self.w.set(at[0], at[1] + up, at[2], AIR)
                    self.w.set(*at, _id(name), {"facing": facing, "half": "bottom", "shape": "straight"})

    def done(self) -> None:
        assert not self.wrong, "The rooms do not fit:\n  " + "\n  ".join(self.wrong)
