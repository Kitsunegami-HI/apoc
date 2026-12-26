"""apoc-instance's deploy point (部署点): the post a squad switches on in an instance, to be set down at from then on.

The ark's own make, as the extraction beacon is (beacon.py): an ivory drum on a graphite foot with champagne trim, and a
mast with a lens. Dead until it is switched on; then the lens, the ring at its foot and the window in its front are jade.
"""
from __future__ import annotations

import json

from .ark_palette import CHAMPAGNE, GRAPHITE, IVORY, JADE
from .blockmodel import Block, Painter, Tx
from .px import Colour, h01


def foot(tx: Tx) -> Colour:
    if tx.face == 'up':
        return CHAMPAGNE[4] if tx.edge == 0 else GRAPHITE[3]
    return GRAPHITE[4 if tx.j == 0 else 2]


def shell(tx: Tx) -> Colour:
    """Ivory plate: champagne along its upper edge, a joint in the middle of each side but the front."""
    if tx.face == 'up':
        return CHAMPAGNE[5] if tx.edge == 0 else GRAPHITE[3]
    if tx.j == 0:
        return CHAMPAGNE[5 if tx.i % 3 else 6]
    if tx.j == tx.h - 1:
        return IVORY[2]
    if tx.face != 'north' and tx.i == tx.w // 2:
        return IVORY[3]
    return IVORY[5 - (tx.i in (0, tx.w - 1)) - (h01('deploy', tx.face, tx.i, tx.j) > 0.88)]


def collar(tx: Tx) -> Colour:
    return GRAPHITE[5 if tx.edge == 0 else 3]


def mast(tx: Tx) -> Colour:
    return GRAPHITE[5 if tx.i == 0 else 3]


def trim(tx: Tx) -> Colour:
    if tx.face in ('up', 'down'):
        return CHAMPAGNE[5] if tx.edge == 0 else IVORY[5]
    return CHAMPAGNE[4]


def light(on: bool, core: int = 4) -> Painter:
    def paint(tx: Tx) -> Colour:
        if not on:
            return JADE[1 if tx.edge or tx.w < 3 else 0]
        return JADE[min(6, core + (tx.edge > 0))]
    return paint


def deploy_point(on: bool) -> Block:
    b = Block('apoc_instance:block/deploy_point' + ('_on' if on else ''))
    b.box((3, 0, 3), (13, 2, 13), foot)
    b.box((4, 2, 4), (12, 7, 12), shell, skip=('down',))
    # The window in its front.
    b.box((6, 3, 3), (10, 6, 4), collar, skip=('south', 'north'))
    b.plane((6, 3, 3), (10, 6, 4), 'north', light(on, 3), lit=on)
    # The ring at the mast's foot.
    b.box((5, 7, 5), (11, 8, 11), light(on, 3), skip=('down',), lit=on)
    b.box((6, 8, 6), (10, 9, 10), collar, skip=('down',))
    b.box((7, 9, 7), (9, 11, 9), mast, skip=('down', 'up'))
    b.box((5, 11, 5), (11, 12, 11), trim)
    b.box((6, 12, 6), (10, 15, 10), light(on, 4), skip=('down', 'up'), lit=on)
    b.box((5, 15, 5), (11, 16, 11), trim)
    return b


def export(root) -> list:
    from .export import assets
    a = assets(root, 'instance', 'apoc_instance')
    out = [f for on in (False, True) for f in deploy_point(on).write(a, 'deploy_point' + ('_on' if on else ''))]
    turn = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
    states = {f'facing={way},lit={str(on).lower()}': {'model': 'apoc_instance:block/deploy_point' + ('_on' if on else ''), **({'y': y} if y else {})}
              for way, y in turn.items() for on in (False, True)}
    states_file = a / 'blockstates/deploy_point.json'
    states_file.parent.mkdir(parents=True, exist_ok=True)
    states_file.write_text(json.dumps({'variants': states}, indent=2) + '\n', encoding='utf-8')
    return [*out, states_file]
