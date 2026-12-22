"""What runs off apoc-facility's safehouse generator (generator.py), in the same olive plate and dark iron.

  gate       a barred steel panel, hazard stripes along its foot: shut, or run up into the lintel with its feet showing
  repeller   coils round a mana crystal on an iron skid, a horn to each side: the crystal burns while there is power
  live wire  what the wire mesh fence shows of the current: two glowing strands on porcelain insulators
"""
from __future__ import annotations

import json
import math

from . import palette as P
from .arkkit import bevelled
from .blockmodel import Block, Painter, Tx
from .generator import dark, hazard, olive
from .px import Colour, h01

TURNS = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
BARS = (1.25, 5.25, 9.25, 13.25)


def steel(base: int = 4) -> Painter:
    """A round bar: bright down its middle, a chip of paint gone here and there."""
    def paint(tx: Tx) -> Colour:
        r = h01('gate', 'bar', tx.face, round(tx.x), round(tx.y))
        return P.RUST[3] if r < 0.05 else P.IRON[base + (r > 0.9) - (r < 0.14)]
    return paint


def gate_shut() -> Block:
    b = Block('apoc_facility:block/safehouse_gate')
    b.box((0, 0, 6.5), (16, 2.5, 9.5), {'north': hazard, 'south': hazard, 'all': dark(3)}, skip=('west', 'east'))
    b.box((0, 13.5, 6.5), (16, 16, 9.5), olive(3, 'rail'), skip=('west', 'east'))
    for x in BARS:
        b.box((x, 2.5, 7.25), (x + 1.5, 13.5, 8.75), steel(), skip=('up', 'down'))
    b.box((0, 7.25, 7), (16, 8.75, 9), dark(4), skip=('west', 'east'))
    return b


def gate_hanging() -> Block:
    b = Block('apoc_facility:block/safehouse_gate_open')
    b.box((0, 14, 6.5), (16, 16, 9.5), {'north': hazard, 'south': hazard, 'all': dark(3)}, skip=('west', 'east'))
    for x in BARS:
        b.box((x, 13, 7.25), (x + 1.5, 14, 8.75), steel(), skip=('up',))
    return b


def crystal(on: bool) -> Painter:
    def paint(tx: Tx) -> Colour:
        r = h01('repeller', 'crystal', tx.face, tx.i, tx.j)
        if not on:
            return P.CRYSTAL[1 + (r > 0.8) + (tx.i == 0)]
        wave = 0.5 + 0.5 * math.sin((tx.j / 8 + tx.frame / 4) * 2 * math.pi)       # light running up it
        return P.MANA[4 + (wave > 0.4) + (wave > 0.8)]
    return paint


def coil(tx: Tx) -> Colour:
    return P.COPPER[3 + bevelled(tx) + (tx.i % 3 == 0)]


def repeller(on: bool) -> Block:
    b = Block('apoc_facility:block/infected_repeller_' + ('on' if on else 'off'))
    live = b.sheet('live', frames=4, ticks=3) if on else ''
    b.box((2, 0, 2), (14, 1.5, 14), dark(1))
    b.box((3, 1.5, 3), (13, 5, 13), {'side': olive(3, 'rep'), 'up': dark(2)}, skip=('down',))
    b.box((4, 2, 2.6), (12, 4, 3), hazard, only=('north', 'up', 'down', 'west', 'east'))
    # The crystal, in three coils of copper on four iron rods.
    b.box((6.5, 5, 6.5), (9.5, 13, 9.5), crystal(on), skip=('up', 'down'), lit=on, sheet=live)
    for x in (4, 11):
        for z in (4, 11):
            b.box((x, 5, z), (x + 1, 13, z + 1), dark(4), skip=('up', 'down'))
    for y in (6, 8.5, 11):
        for lo, hi in (((4.5, y, 4.5), (11.5, y + 1, 5.5)), ((4.5, y, 10.5), (11.5, y + 1, 11.5)),
                       ((4.5, y, 5.5), (5.5, y + 1, 10.5)), ((10.5, y, 5.5), (11.5, y + 1, 10.5))):
            b.box(lo, hi, coil)
    # The head: a cap with a horn to each side.
    b.box((3.5, 13, 3.5), (12.5, 14.5, 12.5), olive(4, 'cap'))
    b.box((6, 14.5, 6), (10, 16, 10), dark(3), skip=('down',))

    def mouth(tx: Tx) -> Colour:
        return P.IRON[5 if tx.edge == 0 else 0] if tx.face in TURNS else dark(3)(tx)
    for lo, hi, face in (((5.5, 12.5, 2), (10.5, 15.5, 3.5), 'north'), ((5.5, 12.5, 12.5), (10.5, 15.5, 14), 'south'),
                         ((2, 12.5, 5.5), (3.5, 15.5, 10.5), 'west'), ((12.5, 12.5, 5.5), (14, 15.5, 10.5), 'east')):
        b.box(lo, hi, {face: mouth, 'all': dark(3)})
    return b


def live_wire() -> Block:
    """One arm of the fence, to the north of its post."""
    b = Block('apoc_facility:block/wire_mesh_fence_live')
    glow = b.sheet('glow', frames=4, ticks=2)

    def wire(tx: Tx) -> Colour:
        return P.MANA[5 if h01('live', tx.i, tx.frame) > 0.25 else 6]
    for y in (4.6, 11.1):
        b.box((7.7, y, 0), (8.3, y + 0.5, 8), wire, skip=('north', 'south'), lit=True, sheet=glow)
        b.box((7.2, y - 0.4, 5.6), (8.8, y + 0.9, 6.6), lambda tx: P.LINEN[5 + (tx.j == 0) - (tx.edge == 0 and tx.j > 0)])
    return b


def blockstates() -> dict[str, dict]:
    model = 'apoc_facility:block/'
    gate = {}
    for facing, y in TURNS.items():
        turn = {'y': y} if y else {}
        for top in ('true', 'false'):
            gate[f'facing={facing},open=false,top={top}'] = {'model': model + 'safehouse_gate', **turn}
            gate[f'facing={facing},open=true,top={top}'] = {'model': model + ('safehouse_gate_open' if top == 'true' else 'safehouse_gate_up'), **turn}
    return {
        'safehouse_gate': {'variants': gate},
        'infected_repeller': {'variants': {f'facing={f},powered={p}': {'model': model + 'infected_repeller_' + s, **({'y': y} if y else {})}
                                           for f, y in TURNS.items() for p, s in (('true', 'on'), ('false', 'off'))}},
    }


def export(root) -> list:
    from .export import assets
    a = assets(root, 'facility', 'apoc_facility')
    out = gate_shut().write(a, 'safehouse_gate', item='safehouse_gate')
    out += gate_hanging().write(a, 'safehouse_gate_open')
    out += repeller(True).write(a, 'infected_repeller_on')
    out += repeller(False).write(a, 'infected_repeller_off', item='infected_repeller')
    out += live_wire().write(a, 'wire_mesh_fence_live')
    # An open gate's lower panels: nothing to see.
    texts = {'models/block/safehouse_gate_up.json': {'textures': {'particle': 'apoc_facility:block/safehouse_gate'}},
             **{f'blockstates/{k}.json': v for k, v in blockstates().items()}}
    for name, obj in texts.items():
        p = a / name
        p.write_text(json.dumps(obj, indent=2) + '\n', encoding='utf-8')
        out.append(p)
    return out
