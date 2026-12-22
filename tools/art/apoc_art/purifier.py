"""apoc-medical's purifying lamp (净化灯): a storm lantern the clergy's medics carry against miasma. A round foot that takes a
filter, a glass with a shard of blue-violet standing in it, bars round the glass, a vented cap and a bail to carry it by.
Lit, the shard burns white at its heart; out, it is a dull stone. No cross on it.
"""
from __future__ import annotations

import json

from . import palette as P
from .arkkit import banded, bevelled, brass, copper, flat, iron, white
from .blockmodel import Block, Tx
from .merchants import SNOW
from .px import Colour

NAME = 'purifying_lamp'
PATH = 'apoc_medical:block/' + NAME


def grille(tx: Tx) -> Colour:
    """Where the air goes in: slots all round."""
    return P.IRON[1] if tx.i % 2 == 1 and tx.edge > 0 else P.IRON[4 + bevelled(tx)]


def shard(lit: bool):
    def paint(tx: Tx) -> Colour:
        if not lit:
            return P.MANA[1 + (tx.i == 0)]
        return SNOW[5] if tx.j == 2 else P.MANA[(4, 5, 6, 6, 5, 4)[min(tx.j, 5)]]
    return paint


def lamp(b: Block, lit: bool) -> None:
    # The foot: what it burns goes in here. A teal band, the medics' own.
    b.box((3, 0, 4), (13, 1, 12), {'all': iron(3), 'down': iron(1)})
    b.box((4, 0, 3), (12, 1, 4), {'all': iron(3), 'down': iron(1)}, skip=('south',))
    b.box((4, 0, 12), (12, 1, 13), {'all': iron(3), 'down': iron(1)}, skip=('north',))
    b.box((4, 1, 4), (12, 4, 12), banded(white(4), 2, 3), skip=('down',))
    b.box((3.8, 2, 3.8), (12.2, 3, 12.2), lambda tx: P.TEAL[4 + (tx.j == 0)])
    b.box((6.5, 1.4, 3.4), (9.5, 3.6, 4), brass(4), skip=('south',))
    b.box((4.5, 4, 4.5), (11.5, 4.7, 11.5), brass(4), skip=('down',))
    # The shard, standing on a claw.
    b.box((7, 4.7, 7), (9, 5.5, 9), brass(3), skip=('down',))
    b.box((7, 5.5, 7), (9, 10.5, 9), shard(lit), lit=lit, turn=('y', 45, (8, 8, 8)))
    b.box((7.4, 10.5, 7.4), (8.6, 11.5, 8.6), shard(lit), lit=lit, turn=('y', 45, (8, 8, 8)))
    # Bars round it, and a hoop. The glass is left out: under shaders it would hide what it is there to show.
    for x, z in ((4.7, 4.7), (10.6, 4.7), (4.7, 10.6), (10.6, 10.6)):
        b.box((x, 4.7, z), (x + 0.7, 12, z + 0.7), iron(4), skip=('up', 'down'))
    for lo, hi in (((5.4, 8, 4.8), (10.6, 8.5, 5.3)), ((5.4, 8, 10.7), (10.6, 8.5, 11.2)), ((4.8, 8, 5.4), (5.3, 8.5, 10.6)), ((10.7, 8, 5.4), (11.2, 8.5, 10.6))):
        b.box(lo, hi, iron(5))
    # The cap: vents, and the chimney over them.
    b.box((4.2, 12, 4.2), (11.8, 12.8, 11.8), copper(4, 0.15))
    b.box((5.2, 12.8, 5.2), (10.8, 14, 10.8), {'side': grille, 'up': copper(4, 0.15)}, skip=('down',))
    b.box((6.2, 14, 6.2), (9.8, 14.6, 9.8), copper(5, 0.1, False), skip=('down',))
    # The bail, up.
    for x in (3.4, 12):
        b.box((x, 11.8, 7.6), (x + 0.6, 15.4, 8.4), iron(5), skip=('up',))
    b.box((3.4, 15.4, 7.6), (6.4, 16, 8.4), iron(5), skip=('east',))
    b.box((9.6, 15.4, 7.6), (12.6, 16, 8.4), iron(5), skip=('west',))
    b.box((6.4, 15.2, 7.4), (9.6, 16, 8.6), flat(P.CHARCOAL[3]))


def export(root) -> list:
    from .containers import display
    from .export import assets, model_json
    a = assets(root, 'medical', 'apoc_medical')
    out = []
    for name, lit in ((NAME, False), (NAME + '_lit', True)):
        b = Block('apoc_medical:block/' + name)
        lamp(b, lit)
        model, textures, _ = b.build()
        out.append(a / 'models/block' / f'{name}.json')
        out[-1].write_text(model_json(model), encoding='utf-8')
        if lit:
            out.append(a / 'models/item' / f'{NAME}.json')
            out[-1].write_text(model_json({**model, 'display': display(model)}), encoding='utf-8')
        for im in textures.values():
            out.append(a / 'textures/block' / f'{name}.png')
            im.save(out[-1])
    out.append(a / 'blockstates' / f'{NAME}.json')
    out[-1].write_text(json.dumps({'variants': {'lit=false': {'model': PATH}, 'lit=true': {'model': PATH + '_lit'}}}, indent=2) + '\n', encoding='utf-8')
    return out
