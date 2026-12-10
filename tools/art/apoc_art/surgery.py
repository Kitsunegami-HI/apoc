"""apoc-medical's surgery bed (手术床), for the ark's infirmary: the ark's white copper and navy under the medics' teal.

Two blocks long, like a vanilla bed and as high (its pad's top is at 9, so one lies on it as on any bed). Each half's model
stays with its own block: the foot's, with a folded sheet and a tray of instruments, and the head's, with the pillow, the
rails, the lamp over the chest and a flask of blue-violet that drips. The models are drawn with the foot to the north and
the head to the south of it. No red cross anywhere.
"""
from __future__ import annotations

from . import palette as P
from .arkkit import banded, bevelled, brass, copper, flat, iron, white
from .blockmodel import Block, Painter, Tx, no_flicker
from .merchants import BRASS, MARINE, SNOW
from .px import Colour, h01

WARM = (255, 248, 226, 255)
NAME = 'surgery_bed'
PATH = 'apoc_medical:block/' + NAME


def pad(base: int = 4) -> Painter:
    """The quilted pad: teal, seams across it, buttons."""
    def paint(tx: Tx) -> Colour:
        i = base + bevelled(tx)
        if tx.face == 'up' and tx.edge > 0 and (tx.j % 5 == 4 or tx.j % 5 == 2 and tx.i % 4 == 2):
            i -= 1
        return P.TEAL[max(1, i)]
    return paint


def linen(tx: Tx) -> Colour:
    """Clean linen, a fold or two in it."""
    fold = h01('bed', 'fold', tx.face, tx.j // 2, tx.i // 5) < 0.3
    return SNOW[(5 if tx.face == 'up' else 4) - fold - (bevelled(tx) < 0)]


def base(b: Block) -> None:
    """What both halves stand on: a foot plate, a pedestal with the ark's painted line round it."""
    b.box((3, 0, 4), (13, 1.5, 12), {'all': white(3), 'down': iron(2)})
    b.box((5, 1.5, 5), (11, 4.5, 11), banded(copper(4, 0.2), 2.5, 3.5), skip=('up', 'down'))


def strap(b: Block, z: float) -> None:
    b.box((1.6, 7, z), (14.4, 9.3, z + 2), {'up': lambda tx: BRASS[5] if tx.i in (6, 7) else MARINE[4], 'side': flat(MARINE[3])},
          skip=('down',))


def lamp(b: Block, x: float, y: float, z: float) -> None:
    """The lamp's head, its middle at x, z: a white-copper dish, its glass lit underneath."""
    b.box((x - 4, y, z - 4), (x + 4, y + 1.5, z + 4), {'all': white(5), 'down': iron(4)})
    b.box((x - 2, y + 1.5, z - 2), (x + 2, y + 2.5, z + 2), copper(4, 0.1, False), skip=('down',))
    b.box((x - 3, y - 0.4, z - 3), (x + 3, y, z + 3), flat(WARM), skip=('up',), lit=True)


def foot(b: Block) -> None:
    base(b)
    b.box((1, 4.5, 0), (15, 6.5, 16), {'side': white(), 'up': white(), 'down': iron(2)}, skip=('south',))
    for z in (0.5, 8.5):
        b.box((2, 6.5, z), (14, 9, z + 7.5), pad(), skip=('down',))
    b.box((1.7, 7, 0.2), (14.3, 9.4, 7.8), linen, skip=('down',))
    strap(b, 9)
    # The instruments, on an arm over the bed's edge.
    b.box((0.3, 6, 6.2), (1.3, 11, 7.2), iron(4), skip=('up', 'down'))
    b.box((-0.5, 11, 1), (3.5, 11.6, 7), {'up': lambda tx: P.IRON[6 if tx.edge == 0 else 5], 'all': iron(5)})
    for k, (w, d, c) in enumerate(((0.5, 4, SNOW[5]), (0.5, 3, SNOW[4]), (0.7, 3.5, P.IRON[3]))):
        x = 0.2 + k * 1.1
        b.box((x, 11.6, 2), (x + w, 11.9, 2 + d), flat(c), skip=('down',))


def head(b: Block) -> None:
    base(b)
    b.box((1, 4.5, 0), (15, 6.5, 16), {'side': white(), 'up': white(), 'down': iron(2)}, skip=('north',))
    b.box((2, 6.5, 0.5), (14, 9, 8), pad(), skip=('down',))
    b.box((2, 6.5, 8.5), (14, 9, 15.5), pad(), skip=('down',))
    strap(b, 3)
    b.box((3.5, 9, 8.5), (12.5, 10.5, 14.5), linen, skip=('down',))
    for x in (0.6, 14.6):                                           # the rails
        b.box((x, 10, 1), (x + 0.8, 10.8, 12), white(5))
        for z in (1.5, 6, 10.7):
            b.box((x, 6, z), (x + 0.8, 10, z + 0.8), white(4), skip=('up', 'down'))
    # The lamp over the chest, on an arm from the corner.
    b.box((13.5, 0, 13.8), (15.5, 27, 15.8), white(), skip=('down',))
    b.box((13.2, 4, 13.5), (15.8, 6, 15.9), brass(3))
    b.box((7.3, 27, 14.2), (15.5, 28.5, 15.8), white(5))
    b.box((7.3, 27.2, 3), (8.7, 28.4, 14.2), white(4))
    lamp(b, 8, 24.5, 3)
    b.box((7.5, 27, 2.5), (8.5, 27.2, 3.5), brass(4), skip=('down', 'up'))
    # The flask, on a stand at the other corner, its tube down to the pillow.
    b.box((0.9, 0, 14.5), (1.9, 22.5, 15.5), white(4), skip=('down',))
    b.box((0.3, 17, 13.8), (2.7, 18, 16), brass(3))
    b.box((0.5, 18, 14), (2.5, 22, 16), lambda tx: P.MANA[5 if tx.j == 0 else 3 if tx.j < 3 else 4], lit=True)
    b.box((0.3, 22, 13.8), (2.7, 23, 16), brass(4))
    b.box((1.3, 10, 13.4), (1.7, 17, 13.8), flat(P.MANA[3]))


def models() -> tuple[dict[str, dict], dict]:
    """The two halves' models, and the whole bed's for its item, all on one sheet; and the sheet."""
    b = Block(PATH)
    foot(b)
    n = len(b.elements)
    head(b)
    both, textures, _ = b.build()
    feet, heads = both['elements'][:n], both['elements'][n:]

    def back(v):
        return [v[0], v[1], v[2] + 16]

    moved = [{**el, 'from': back(el['from']), 'to': back(el['to'])} for el in heads]
    return {'foot': {**both, 'elements': feet}, 'head': {**both, 'elements': heads},
            'whole': {**both, 'elements': feet + moved}}, textures


def export(root) -> list:
    import json

    from .containers import display
    from .export import assets, model_json
    a = assets(root, 'medical', 'apoc_medical')
    made, textures = models()
    no_flicker(made['whole']['elements'])
    out = []
    for path, m in ((f'block/{NAME}_foot', made['foot']), (f'block/{NAME}_head', made['head']),
                    (f'item/{NAME}', {**made['whole'], 'display': display(made['whole'])})):
        out.append(a / 'models' / f'{path}.json')
        out[-1].write_text(model_json(m), encoding='utf-8')
    for im in textures.values():
        out.append(a / 'textures/block' / f'{NAME}.png')
        im.save(out[-1])
    # As a vanilla bed's: facing is the way from the foot to the head.
    turn = {'south': 0, 'west': 90, 'north': 180, 'east': 270}
    out.append(a / 'blockstates' / f'{NAME}.json')
    out[-1].write_text(json.dumps({'variants': {
        f'facing={f},part={p}': {'model': f'{PATH}_{p}', **({'y': y} if y else {})}
        for f, y in turn.items() for p in ('foot', 'head')}}, indent=2) + '\n', encoding='utf-8')
    return out
