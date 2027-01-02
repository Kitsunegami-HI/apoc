"""The buildings the GameTests of apoc-instance put up (data/apoc_instance/structure/gametest/). From the repository's root:

    uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/gametest_buildings.py

`house_west` and `house_east` are one house, 40 by 13 by 24 blocks over six chunks, joined by a jigsaw: shut in by bedrock on every
side, with one of everything that is kept outside its chunk's blocks (beds and work benches, chests, signs, entities).
`shed` is one small piece with everything wrong with it that /apoc_instance check looks for. `port_marks` has the markers of
apoc-facility's container port, which has none itself: it goes over the port's middle tile (template_pool/gametest/port.json).
`lair` is a hall in two halves with one of apoc-raid's spawn markers in the far one: only with that mod is there a kind of it.
`shallows` is a little of the dream's water with a step at its end, `line` a station of it.
"""
from __future__ import annotations

import gzip
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/structures"))
from nbt_writer import DATA_VERSION, encode_root_compound, nbt_compound, nbt_int, nbt_list, nbt_string  # noqa: E402

OUT = ROOT / "apoc-instance/src/main/resources/data/apoc_instance/structure/gametest"


class Piece:
    def __init__(self, wide: int, high: int, deep: int) -> None:
        self.size = (wide, high, deep)
        self.cells: dict[tuple[int, int, int], tuple[str, dict, dict | None]] = {}
        self.entities: list[dict] = []

    def set(self, x: int, y: int, z: int, name: str, props: dict | None = None, nbt: dict | None = None) -> None:
        assert all(0 <= v < s for v, s in zip((x, y, z), self.size)), (x, y, z)
        self.cells[x, y, z] = (name if ":" in name else "minecraft:" + name, props or {}, nbt)

    def fill(self, a: tuple[int, int, int], b: tuple[int, int, int], name: str) -> None:
        for x in range(a[0], b[0] + 1):
            for y in range(a[1], b[1] + 1):
                for z in range(a[2], b[2] + 1):
                    self.set(x, y, z, name)

    def mark(self, x: int, y: int, z: int, text: str) -> None:
        self.set(x, y, z, "structure_block", {"mode": "data"}, {"id": nbt_string("minecraft:structure_block"), "mode": nbt_string("DATA"), "metadata": nbt_string(text)})

    def jigsaw(self, x: int, y: int, z: int, facing: str, pool: str, becomes: str) -> None:
        self.set(x, y, z, "jigsaw", {"orientation": facing + "_up"}, {
            "id": nbt_string("minecraft:jigsaw"), "name": nbt_string("apoc_instance:joint"), "target": nbt_string("apoc_instance:joint"),
            "pool": nbt_string(pool), "final_state": nbt_string(becomes), "joint": nbt_string("aligned")})

    def write(self, name: str) -> None:
        palette: list[tuple[str, tuple]] = []
        blocks = []
        for pos, (block, props, nbt) in sorted(self.cells.items(), key=lambda c: (c[0][1], c[0][2], c[0][0])):
            key = (block, tuple(sorted(props.items())))
            if key not in palette:
                palette.append(key)
            entry = {"pos": nbt_list(3, list(pos)), "state": nbt_int(palette.index(key))}
            if nbt:
                entry["nbt"] = nbt_compound(nbt)
            blocks.append(nbt_compound(entry))
        states = []
        for block, props in palette:
            state = {"Name": nbt_string(block)}
            if props:
                state["Properties"] = nbt_compound({k: nbt_string(v) for k, v in props})
            states.append(nbt_compound(state))
        root = {"DataVersion": nbt_int(DATA_VERSION), "size": nbt_list(3, list(self.size)), "palette": nbt_list(10, states), "blocks": nbt_list(10, blocks),
                "entities": nbt_list(10, [nbt_compound(e) for e in self.entities])}
        OUT.mkdir(parents=True, exist_ok=True)
        (OUT / f"{name}.nbt").write_bytes(gzip.compress(encode_root_compound(root), 9, mtime=0))

    def entity(self, x: float, y: float, z: float, nbt: dict) -> None:
        self.entities.append({"pos": nbt_list(6, [x, y, z]), "blockPos": nbt_list(3, [int(x), int(y), int(z)]), "nbt": nbt_compound(nbt)})


def shell(p: Piece, open_side: str) -> None:
    """Bedrock all round, but for the top and the side where the other half is."""
    wide, high, deep = p.size
    p.fill((0, 0, 0), (wide - 1, 0, deep - 1), "bedrock")
    p.fill((0, 1, 0), (wide - 1, high - 1, 0), "bedrock")
    p.fill((0, 1, deep - 1), (wide - 1, high - 1, deep - 1), "bedrock")
    x = 0 if open_side == "east" else wide - 1
    p.fill((x, 1, 0), (x, high - 1, deep - 1), "bedrock")
    p.fill((1 if open_side == "east" else 0, 1, 1), (wide - 1 if open_side == "east" else wide - 2, 1, deep - 2), "stone")


def west() -> Piece:
    p = Piece(24, 13, 24)
    shell(p, "east")
    p.mark(4, 2, 4, "gate south")
    # A bed, and benches villagers work at: the level keeps a list of those.
    for z in (8, 12, 16):
        p.set(3, 2, z, "red_bed", {"part": "head", "facing": "west"}, {"id": nbt_string("minecraft:bed")})
        p.set(4, 2, z, "red_bed", {"part": "foot", "facing": "west"}, {"id": nbt_string("minecraft:bed")})
    for x, name in ((8, "smithing_table"), (9, "cartography_table"), (10, "fletching_table"), (17, "crafting_table")):
        p.set(x, 2, 2, name)
    p.set(12, 2, 2, "chest", {"facing": "south", "type": "single"}, {"id": nbt_string("minecraft:chest"), "LootTable": nbt_string("minecraft:chests/simple_dungeon")})
    p.set(14, 2, 2, "barrel", {"facing": "up"}, {"id": nbt_string("minecraft:barrel"), "Items": nbt_list(10, [
        nbt_compound({"Slot": nbt_int(0), "id": nbt_string("minecraft:bread"), "count": nbt_int(5)})])})
    line = nbt_string('{"text":"way out"}')
    blank = nbt_string('""')
    p.set(16, 3, 1, "oak_wall_sign", {"facing": "south"}, {"id": nbt_string("minecraft:sign"), "front_text": nbt_compound({
        "messages": nbt_list(8, [line, blank, blank, blank])})})
    p.set(20, 2, 20, "water", {"level": "0"})
    p.fill((19, 2, 19), (21, 2, 19), "stone")
    p.fill((19, 2, 21), (21, 2, 21), "stone")
    p.set(19, 2, 20, "stone")
    p.set(21, 2, 20, "stone")
    p.set(6, 2, 20, "lantern")
    p.entity(8.5, 2.0, 12.5, {"id": nbt_string("minecraft:armor_stand"), "Pos": nbt_list(6, [8.5, 2.0, 12.5]), "CustomName": nbt_string('"keeper"')})
    # The wall to the other half, with a door in it; the jigsaw is in the floor.
    p.fill((23, 2, 1), (23, 12, 22), "stone_bricks")
    p.set(23, 2, 12, "oak_door", {"half": "lower", "facing": "east", "hinge": "left", "open": "false"})
    p.set(23, 3, 12, "oak_door", {"half": "upper", "facing": "east", "hinge": "left", "open": "false"})
    p.jigsaw(23, 1, 10, "east", "apoc_instance:gametest/house_east", "minecraft:stone")
    return p


def east() -> Piece:
    p = Piece(16, 13, 24)
    shell(p, "west")
    p.jigsaw(0, 1, 10, "west", "minecraft:empty", "minecraft:stone")
    p.mark(8, 2, 6, "yard west")
    p.fill((10, 7, 14), (14, 7, 22), "stone")
    for y in range(2, 8):
        p.set(9, y, 18, "stone")
        p.set(8, y, 18, "ladder", {"facing": "west"})
    p.mark(12, 8, 18, "roof")
    p.mark(2, 2, 20, "spare")
    p.set(4, 2, 2, "white_bed", {"part": "head", "facing": "north"}, {"id": nbt_string("minecraft:bed")})
    p.set(4, 2, 3, "white_bed", {"part": "foot", "facing": "north"}, {"id": nbt_string("minecraft:bed")})
    p.entity(8.5, 3.5, 1.03, {"id": nbt_string("minecraft:item_frame"), "Pos": nbt_list(6, [8.5, 3.5, 1.03]), "TileX": nbt_int(8), "TileY": nbt_int(3), "TileZ": nbt_int(1),
                              "Facing": nbt_int(3), "Item": nbt_compound({"id": nbt_string("minecraft:clock"), "count": nbt_int(1)})})
    return p


def shed() -> Piece:
    p = Piece(9, 6, 9)
    p.fill((0, 0, 0), (8, 0, 8), "bedrock")
    for a, b in (((0, 1, 0), (8, 5, 0)), ((0, 1, 8), (8, 5, 8)), ((0, 1, 0), (0, 5, 8)), ((8, 1, 0), (8, 5, 8))):
        p.fill(a, b, "bedrock")
    # Out by the south there is no wall at all; to the east there is one of planks.
    p.fill((3, 1, 8), (4, 3, 8), "air")
    p.set(8, 2, 4, "oak_planks")
    p.mark(4, 1, 4, "gate")
    p.mark(2, 4, 2, "in_the_air")
    p.fill((5, 1, 1), (7, 3, 1), "stone")
    p.fill((5, 1, 3), (7, 3, 3), "stone")
    p.fill((5, 1, 2), (5, 3, 2), "stone")
    p.mark(6, 1, 2, "walled_in")
    p.mark(1, 1, 6, "both")
    p.mark(1, 1, 7, "both")
    return p


def port_marks() -> Piece:
    p = Piece(32, 38, 32)
    p.mark(4, 8, 13, "gate east")
    p.mark(22, 8, 14, "yard")
    p.mark(26, 8, 10, "pad")
    return p


def shallows() -> Piece:
    """Five by three of the dream's water, at its far side a whole block to step up onto, with room over it."""
    p = Piece(5, 6, 3)
    p.fill((0, 0, 0), (4, 0, 2), "apoc_instance:shallows")
    p.fill((4, 1, 0), (4, 1, 2), "stone")
    return p


def line() -> Piece:
    """A station of the last tram's dream out of the game's own blocks: two boxes of the power, each with lamps about it that are off, one of them high up."""
    p = Piece(48, 24, 24)
    p.fill((0, 0, 0), (47, 0, 23), "stone")
    p.mark(24, 1, 12, "gate north")
    p.mark(24, 1, 8, "on east")
    p.mark(24, 1, 16, "back west")
    p.mark(27, 1, 12, "lost north")
    for n, x in enumerate((6, 41)):
        p.mark(x, 1, 4, f"box_{n + 1} south")
        p.set(x, 1, 5, "lever", {"face": "floor", "facing": "north", "powered": "false"})
        for at in ((x - 3, 1, 9), (x, 1, 9), (x + 3, 1, 9), (x, 20, 9)): p.set(*at, "waxed_copper_bulb", {"lit": "false", "powered": "false"})
    return p


def lair() -> Piece:
    p = Piece(44, 7, 15)
    p.fill((0, 0, 0), (43, 6, 14), "bedrock")
    p.fill((1, 1, 1), (42, 5, 13), "air")
    # Nothing spawns on bedrock.
    p.fill((1, 1, 1), (42, 1, 13), "stone")
    p.fill((22, 2, 1), (22, 5, 13), "stone_bricks")
    p.fill((22, 2, 1), (22, 3, 1), "air")
    p.set(4, 5, 7, "lantern", {"hanging": "true"})
    p.mark(3, 2, 7, "gate east")
    p.mark(10, 2, 11, "post west")
    p.mark(14, 2, 7, "pad")
    # None of them in the first half: out of sight, and too far to notice who comes in.
    p.set(37, 2, 9, "apoc_raid:spawn_marker", None, {"id": nbt_string("apoc_raid:spawn_marker"), "pool": nbt_string("apoc_instance:gametest/lair"),
                                                     "count": nbt_list(3, [2, 2]), "radius": nbt_int(3)})
    return p


if __name__ == "__main__":
    west().write("house_west")
    east().write("house_east")
    shed().write("shed")
    port_marks().write("port_marks")
    lair().write("lair")
    shallows().write("shallows")
    line().write("line")
    ground = Piece(3, 3, 3)
    ground.fill((0, 0, 0), (2, 0, 2), "stone")
    ground.write("ground")
