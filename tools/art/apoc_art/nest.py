"""apoc-raid's nests (巢穴): the veins over an infected building's walls, the same over a door they jam, and the colours of
the core, whose shape the game makes itself (``client/nest/CoreShape``).

The veins are flat pictures a block across, laid on whatever wall, floor or ceiling the block sits on and turned as it is.
So that they run on from block to block whichever pictures come together and however they are turned, strands leave each
at the same places (``PORTS``), which stay where they are when it is turned or mirrored. What glows is a picture of its
own, a hair above, that the game draws at full light.
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from pathlib import Path

from .palette import Ramp, ramp, rgb
from .px import Canvas, h01, mix


@dataclass(frozen=True)
class Look:
    """The flesh dark to light, what glows in it dark to light, and the eye: its white, its iris, the iris's rim, its pupil."""
    flesh: Ramp
    glow: Ramp
    eye: tuple[str, str, str, str]


LOOKS = {
    # A: raw flesh, red alight.
    'raw': Look(ramp('nest_raw', '#1a0b0d', '#2b1115', '#40191c', '#582526', '#713633'),
                ramp('nest_raw_glow', '#560d1a', '#871728', '#bd2a40', '#e6546a', '#ffb3b0'), ('#c8b295', '#f2a52c', '#9c4f12', '#0c0506')),
    # B: ashen flesh with the infected's own violet light.
    'ashen': Look(ramp('nest_ashen', '#17151c', '#26222c', '#38323e', '#4d4552', '#655b66'),
                  ramp('nest_ashen_glow', '#33288a', '#4f44c8', '#6f6ef5', '#98a3ff', '#d5deff'), ('#b9b3b8', '#98a3ff', '#4038a8', '#0a0814')),
}
LOOK = 'ashen'
"""Which of them the game has."""

S = 16
PORTS = (4, 11)
PICTURES = 6
TURNS = (0, 90, 180, 270)
"""Each picture is used turned every way."""


def _edge(side: int, port: int) -> tuple[float, float]:
    """Where a strand leaves: the middle of texel ``port`` on the top, right, bottom or left edge."""
    p = port + 0.5
    return ((p, 0.0), (S, p), (p, S), (0.0, p))[side]


def _strand(key, a, b, bend: float) -> list[tuple[float, float]]:
    """Points along a strand from ``a`` to ``b``, bent by up to ``bend`` texels; it leaves an edge straight on."""
    mx, my = (a[0] + b[0]) / 2 + (h01(*key, 'x') - 0.5) * 2 * bend, (a[1] + b[1]) / 2 + (h01(*key, 'y') - 0.5) * 2 * bend
    n = 40
    return [((1 - t) ** 2 * a[0] + 2 * t * (1 - t) * mx + t * t * b[0], (1 - t) ** 2 * a[1] + 2 * t * (1 - t) * my + t * t * b[1])
            for t in (i / n for i in range(n + 1))]


def veins(look: Look, seed: int, skin: float = 1.0) -> tuple[Canvas, Canvas]:
    """A picture of them and what glows in it. ``skin`` is how far the thin skin between strands reaches, 0–1."""
    base, glow = Canvas(S, S), Canvas(S, S)
    knots = [(5 + 6 * h01('nest', seed, k, 'kx'), 5 + 6 * h01('nest', seed, k, 'ky')) for k in range(2)]
    strands = []
    for side in range(4):
        for port in PORTS:
            e = _edge(side, port)
            knot = min(knots, key=lambda q: math.dist(q, e) + 5 * h01('nest', seed, side, port, q))
            strands.append((_strand(('nest', seed, side, port), e, knot, 3), 0.75 + 0.55 * h01('nest', seed, side, port, 'w')))
    strands.append((_strand(('nest', seed, 'mid'), knots[0], knots[1], 2), 1.4))
    lit = set(sorted(range(8), key=lambda i: h01('nest', seed, i, 'lit'))[:2 + seed % 2]) | {8}
    for y in range(S):
        for x in range(S):
            c = (x + 0.5, y + 0.5)
            i, d, w = min(((i, min(math.dist(c, q) for q in pts), w) for i, (pts, w) in enumerate(strands)), key=lambda t: t[1] / t[2])
            grain = h01('nest', seed, x, y, 'g')
            if d < w * 0.75:                                                  # a strand: round, lit from above
                up = min(math.dist((c[0], c[1] - 1), q) for q in strands[i][0]) > d
                base.put(x, y, look.flesh[(4 if up else 3) - (grain < 0.25)])
                if i in lit and d < 0.55 and h01('nest', seed, x // 2, y // 2, 'gap') < 0.75:
                    glow.put(x, y, look.glow[(d < 0.35) + (grain > 0.5) + (grain > 0.9)])
            elif d < w * 1.35:                                                # its shadowed flank
                base.put(x, y, look.flesh[1 + (grain > 0.7)])
            elif d < 1.3 + skin * 3.0 * h01('nest', seed, x // 2, y // 2, 'skin') and min(x, y, S - 1 - x, S - 1 - y) > 0:
                base.put(x, y, look.flesh[0 if grain < 0.7 else 1])           # thin skin, with holes in it
    kx, ky = knots[0]                                                         # a boil where they meet
    for dx, dy, i in ((0, 0, 3), (1, 0, 2), (0, 1, 1), (-1, 0, 1), (0, -1, 2)):
        glow.put(int(kx) + dx, int(ky) + dy, look.glow[i])
    for y in range(S):                                                        # nothing under what glows: far off the two would flicker
        for x in range(S):
            if glow.opaque(x, y):
                base.put(x, y, (0, 0, 0, 0))
    return base, glow


def over_door(look: Look) -> Canvas:
    """What is laid over a door they hold: no holes for a handle, thick cords across, what glows only as bright as the place."""
    base, glow = veins(look, 40, skin=0.6)
    for a, b, k in (((0, 2.5), (S, 9.5), 0), ((S, 1.5), (0, 13.5), 1)):
        pts = _strand(('door', k), a, b, 3)
        for y in range(S):
            for x in range(S):
                d = min(math.dist((x + 0.5, y + 0.5), q) for q in pts)
                if d < 1.6:
                    base.put(x, y, look.flesh[4 if d < 0.6 else 3 if d < 1.1 else 1])
                    glow.put(x, y, (0, 0, 0, 0))
    base.paste(glow, 0, 0)
    return base


def core(look: Look) -> Canvas:
    """The core's colours, one a texel along the first row, where CoreShape counts them: 1–5 flesh, 6–10 what glows, 11
    the eye's white, 12 its iris, 13 the iris's rim, 14 its pupil."""
    sheet = Canvas(S, S)
    # A shade lighter than the veins: what lies in the dark at the back of a room is still to be made out.
    row = [mix(look.flesh[i + 1], look.glow[2], 0.06 + 0.02 * i) for i in range(5)] + [look.glow[i] for i in range(5)] + [rgb(c) for c in look.eye]
    for i, c in enumerate(row):
        for y in range(S):
            sheet.put(i + 1, y, c)
    return sheet


def _name(i: int, turn: int) -> str:
    return f'{i}_{turn}' if turn else str(i)


def _model(i: int, turn: int) -> dict:
    def sheet(texture: str, z: float, lit: bool) -> dict:
        face = {'uv': [0, 0, 16, 16], 'texture': texture} | ({'rotation': turn} if turn else {})
        el = {'from': [0, 0, z], 'to': [16, 16, z], 'shade': not lit,
              'faces': {'north': dict(face, uv=[16, 0, 0, 16]) | ({'rotation': (360 - turn) % 360} if turn else {}), 'south': dict(face)}}
        if lit:
            el['neoforge_data'] = {'block_light': 15, 'sky_light': 15, 'ambient_occlusion': False}
        return el

    texture = f'apoc_raid:block/nest_veins/{i}'
    return {'ambientocclusion': False, 'render_type': 'minecraft:cutout',
            'textures': {'particle': texture, 'veins': texture, 'glow': texture + '_glow'},
            'elements': [sheet('#veins', 0.1, False), sheet('#glow', 0.2, True)]}


def _states() -> dict:
    turns = {'north': {}, 'east': {'y': 90}, 'south': {'y': 180}, 'west': {'y': 270}, 'up': {'x': 270}, 'down': {'x': 90}}
    return {'multipart': [{'when': {side: 'true'}, 'apply': [dict({'model': f'apoc_raid:block/nest_veins/{_name(i, r)}'}, **turn) for i in range(PICTURES) for r in TURNS]}
                          for side, turn in turns.items()]}


def export(root: Path) -> list[Path]:
    from .export import assets, model_json
    out, a, look = [], assets(root, 'raid', 'apoc_raid'), LOOKS[LOOK]

    def write(path: Path, obj) -> None:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(model_json(obj), encoding='utf-8', newline='\n')
        out.append(path)

    for i in range(PICTURES):
        base, glow = veins(look, i)
        out += [base.save(a / f'textures/block/nest_veins/{i}.png'), glow.save(a / f'textures/block/nest_veins/{i}_glow.png')]
        for turn in TURNS:
            write(a / f'models/block/nest_veins/{_name(i, turn)}.json', _model(i, turn))
    write(a / 'blockstates/nest_veins.json', _states())
    write(a / 'models/item/nest_veins.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'apoc_raid:block/nest_veins/0', 'layer1': 'apoc_raid:block/nest_veins/0_glow'}})
    out += [core(look).save(a / 'textures/entity/nest_core.png'), over_door(look).save(a / 'textures/door_jam/nest_veins.png')]
    return out
