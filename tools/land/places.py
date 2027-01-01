"""Writes what the game reads of the places in the open country, from the ``PLACE`` of each scene in tools/structures/wild; run from the repository's root::

    python -m tools.land.places            writes it all; twice changes nothing
    python -m tools.land.places --check    writes nothing; fails if a file is not what would be written

For each place: itself (apoc-land's record ``Place``), its structure and its names; for all of them the structure set that asks at
every chunk, what a map reset puts back, what the ark's chart leaves out or gives no name, over which of them crowns may grow, and
how much there is to find. The templates and their processors are written by ``python -m tools.structures.wild``.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import re

RESOURCES = Path(__file__).resolve().parents[2] / "apoc-land/src/main/resources"
DATA = RESOURCES / "data"
OURS = {"neoforge:conditions": [{"type": "apoc_land:land"}]}
NAME = "structure.apoc_land."

# In English and Chinese; how much more there is to find than in a plain place, and what sort of things (raid's loot_value).
PLACES = {
    "pylon_marsh": ("Pylon Marsh", "倒塔沼泽", 1),
    "mountain_hamlet": ("Mountain Hamlet", "山村", 1),
    "freight_yard": ("Freight Yard", "货运站", 1.5),
    "arch_dam": ("Arch Dam", "拱坝", 1.5),
    "mountain_shrine": ("Mountain Shrine", "山中神社", 1),
    "mist_tunnel": ("Mist Tunnel", "深雾隧道", 1.2),
    "ropeway_summit": ("Ropeway Summit", "山顶索道站", 1.1),
    "branch_school": ("Branch School", "山村分校", 1),
    "rice_terraces": ("Rice Terraces", "梯田", 0.8),
    "farmstead": ("Silk House", "养蚕人家", 1),
    "siding": ("Unmanned Halt", "无人小站", 1.2),
    "jizo_bridge": ("Jizo by the Bridge", "地藏与木桥", 0.8),
    "slide_bus_stop": ("Mountain Bus Stop", "山路公交站", 0.9),
    "log_train": ("Logging Train", "森林铁路", 1),
    "burnt_gate": ("Burnt Checkpoint", "烧毁的检查站", 1, "apoc_raid:military"),
    "field_vendor": ("Vending Machine", "田边售货机", 0.7),
    "family_graves": ("Family Graves", "家族墓地", 0.7),
    "farewell_hill": ("Farewell Hill", "送别之丘", 0.7),
    "fire_tower": ("Fire Tower", "火警瞭望塔", 0.9),
    "gate_house": ("Only the Gate", "只剩大门", 0.8),
    "crack_stakes": ("Survey Stakes", "裂地测桩", 1.3),
    "lost_crossing": ("Lost Crossing", "无人的铁道口", 0.7),
    "hot_spring": ("Wild Hot Spring", "野温泉", 0.9),
    "onsen_inn": ("Old Hot Spring Inn", "废弃的温泉旅馆", 1),
    "onsen_street": ("Hot Spring Street", "温泉街", 1.2),
    "snow_farm": ("Derelict Dairy Farm", "废弃的牧场", 0.9),
    "winter_road": ("Road Shut for the Winter", "冬季封闭的公路", 1),
    "manor": ("House in the Hills", "山中洋馆", 1.2),
}


def tag(ids) -> dict:
    """Other packs' lists grow by ours; without the land there are none of them."""
    return {"values": [{"id": f"apoc_land:{id}", "required": False} for id in ids]}


def files(places: dict[str, dict]) -> dict[Path, dict]:
    unknown = set(places) - set(PLACES)
    assert not unknown, f"no names and no worth for {sorted(unknown)} in {__file__}"
    land, out = DATA / "apoc_land", {}
    for id, place in places.items():
        out[land / f"apoc_land/place/{id}.json"] = OURS | place
        out[land / f"worldgen/structure/{id}.json"] = OURS | {"type": "apoc_land:place", "place": f"apoc_land:{id}", "biomes": "#minecraft:is_overworld", "step": "surface_structures",
                                                              "spawn_overrides": {}, "terrain_adaptation": "none"}
    # The game asks at every chunk, and the plan says no at all but the one in the middle of a place.
    out[land / "worldgen/structure_set/places.json"] = OURS | {"structures": [{"structure": f"apoc_land:{id}", "weight": 1} for id in places],
                                                               "placement": {"type": "minecraft:random_spread", "spacing": 1, "separation": 0, "salt": 20261224}}
    small = [id for id, p in places.items() if p["size"] == "small"]
    out[DATA / "apoc_raid/tags/worldgen/structure/renewed.json"] = tag([*places, "railway"])
    # The masts of the power lines are structures of their own (PylonStructure).
    out[DATA / "apoc_ark/tags/worldgen/structure/unmarked.json"] = tag(["pylon", "railway", *small])
    out[DATA / "apoc_ark/tags/worldgen/structure/unnamed.json"] = tag(id for id in places if id not in small)
    out[land / "tags/worldgen/structure/under_trees.json"] = tag(id for id, p in places.items() if p.get("trees") == "under")
    out[land / "apoc_raid/loot_value/wild.json"] = OURS | {"structures": {f"apoc_land:{id}": {"value": PLACES[id][2], "theme": (*PLACES[id], "apoc_raid:civil")[3]} for id in places}}
    for n, lang in enumerate(("en_us", "zh_cn")):
        path = RESOURCES / f"assets/apoc_land/lang/{lang}.json"
        told = json.loads(path.read_text(encoding="utf-8"))
        out[path] = {k: v for k, v in told.items() if not k.startswith(NAME)} | {NAME + id: PLACES[id][n] for id in places}
    return out


def text(doc: dict) -> str:
    """As JSON is written here, but a row of numbers on one line: a rim has a hundred of them."""
    return re.sub(r"\[\s+((?:-?[\d.]+|null)(?:,\s+(?:-?[\d.]+|null))*)\s+\]", lambda m: "[" + re.sub(r"\s+", " ", m[1]) + "]", json.dumps(doc, ensure_ascii=False, indent=2)) + "\n"


def main() -> None:
    ask = argparse.ArgumentParser(prog="python -m tools.land.places")
    ask.add_argument("--check", action="store_true")
    check = ask.parse_args().check
    from tools.structures.wild.__main__ import places
    made = files(places())
    # Of a place that is no more; there are other structures beside them.
    gone = [p for folder in ("apoc_land/place", "worldgen/structure") for p in (DATA / "apoc_land" / folder).glob("*.json")
            if p not in made and json.loads(p.read_text(encoding="utf-8")).get("type", "apoc_land:place") == "apoc_land:place"]
    stale = [p for p, doc in made.items() if not p.exists() or p.read_text(encoding="utf-8") != text(doc)]
    if check:
        assert not stale and not gone, "not what python -m tools.land.places writes: " + ", ".join(map(str, stale + gone))
        return
    for p in gone:
        p.unlink()
    for p in stale:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text(made[p]), encoding="utf-8", newline="\n")
    print(f"{len(made)} files, {len(stale)} written, {len(gone)} removed")


if __name__ == "__main__":
    main()
