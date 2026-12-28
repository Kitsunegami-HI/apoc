"""Writes the templates of the places in the open country, and the processor list of each; run from the repository's root::

    python -m tools.structures.wild                      all of them, and the small pieces the land strews
    python -m tools.structures.wild mountain_shrine      these
    python -m tools.structures.wild --check              writes nothing; fails if a file is not what would be written
    python -m tools.structures.wild mountain_shrine --look C:/.../out [--dressing 1] [--in mist_wood] [--seed 7] [--only gate]
                                                         draws its images from their own points, without the game
    python -m tools.structures.wild --shots C:/.../shots.json     all images as eye and look, for the pictures in the game

A file here with a ``PLACE`` is a place, one with ``PIECES`` has small ones (name to a function that gives a Wild). Every
template is checked before it is written (``Wild.check``): all or none of a place's is.
What apoc-land reads beside them (``data/apoc_land/apoc_land/place``, structures, names) is written by tools/land/places.py
from ``data()`` here. A painter who changes which cells a big thing has makes this run again: a template names them.
"""
from __future__ import annotations

import argparse
import importlib
import json
from pathlib import Path

from . import wild_kit as kit

HERE = Path(__file__).resolve().parent
NOT_PLACES = {"__init__", "__main__", "wild_kit", "house_kit", "street_kit", "street_rooms_lower", "street_rooms_upper", "street_rooms_great"}


def scenes() -> dict[str, object]:
    """Every file here by its name."""
    out = {p.stem: importlib.import_module(f"{__package__}.{p.stem}") for p in sorted(HERE.glob("*.py")) if p.stem not in NOT_PLACES}
    return {name: s for name, s in out.items() if hasattr(s, "PLACE") or hasattr(s, "PIECES")}


def places() -> dict[str, dict]:
    """The data of every place, whole: with templates, rims and views. For tools/land/places.py."""
    return {id: kit.data(id, scene) for id, scene in scenes().items() if hasattr(scene, "PLACE")}


def write(id: str, scene) -> None:
    if hasattr(scene, "PIECES"):
        for name, make in scene.PIECES.items():
            b = make()
            b.check(name=f"pieces/{name}", piece=True)
            b.save("pieces", name, module="land")
            assert not b.finds and not b.markers, f"pieces/{name}: a piece of the land has nothing to search and nobody in it"
    if hasattr(scene, "PLACE"):
        made = kit.write(id, scene)
        for _, path, b, n in made:
            if n == 0:
                print(f"{id}/{path}: to search {len(b.finds)}, {sum(f['base'] for f in b.finds)} in bases; markers {len(b.markers)}; {sum(1 for c in b.cells.values() if c[0] not in kit.AIR_LIKE)} blocks")
        for what, instead in getattr(scene, "MISSING", {}).items():
            print(f"{id}: MISSING {what}: {instead}")


def main() -> None:
    ask = argparse.ArgumentParser(prog="python -m tools.structures.wild")
    ask.add_argument("ids", nargs="*")
    ask.add_argument("--check", action="store_true")
    ask.add_argument("--look", type=Path)
    ask.add_argument("--dressing", type=int, default=0)
    ask.add_argument("--in", dest="land")
    ask.add_argument("--seed", type=int, default=42)
    ask.add_argument("--only", nargs="*")
    ask.add_argument("--size", type=int, nargs=2, default=(1600, 900))
    ask.add_argument("--shots", type=Path)
    a = ask.parse_args()
    all_ = scenes()
    wrong = set(a.ids) - set(all_)
    assert not wrong, f"no such file here: {sorted(wrong)}, only {sorted(all_)}"
    of = {id: s for id, s in all_.items() if not a.ids or id in a.ids}
    if a.shots:
        a.shots.write_text(json.dumps({id: [{"name": k, **{p: kit.lifted(scene, v) if p in ("eye", "look") else list(v) if isinstance(v, tuple) else v for p, v in s.items()}} for k, s in {**scene.SHOTS, **getattr(scene, "MORE", {})}.items() if "eye" in s]
                                       for id, scene in of.items() if hasattr(scene, "SHOTS")}, indent=1), encoding="utf-8")
        return
    if a.look:
        for id, scene in of.items():
            kit.pictures(id, scene, a.look, a.dressing, a.land, a.seed, a.only, tuple(a.size), getattr(scene, "MORE", None))
        return
    if a.check:
        import tempfile
        root, stale = kit.LAND, []
        with tempfile.TemporaryDirectory() as t:
            kit.LAND = Path(t)
            kit.structure_file.__globals__["ROOT"] = Path(t)
            for id, scene in of.items():
                write(id, scene)
            kit.structure_file.__globals__["ROOT"] = kit.ROOT
            for new in Path(t).rglob("*.*"):
                old = root / new.relative_to(Path(t) / "apoc-land/src/main/resources/data/apoc_land" if new.suffix == ".nbt" else Path(t))
                if not old.exists() or _plain(old) != _plain(new):
                    stale.append(str(old))
        assert not stale, "not what python -m tools.structures.wild writes: " + ", ".join(stale)
        return
    for id, scene in of.items():
        write(id, scene)


def _plain(path: Path) -> bytes:
    import gzip
    return gzip.decompress(path.read_bytes()) if path.suffix == ".nbt" else path.read_bytes().replace(b"\r\n", b"\n")


if __name__ == "__main__":
    main()
