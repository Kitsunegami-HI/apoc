"""apoc-medical's surgery bed (手术床), for the ark's infirmary: the ark's white copper and navy under the medics' teal; and
the folding surgery bed (折叠手术床) one carries into a raid: olive canvas on a light frame with crossed legs.

Both two blocks long, like a vanilla bed and as high (the pad's or the canvas's top is at 9, so one lies on it as on any
bed). Each half's model stays with its own block. The surgery bed's foot has a folded sheet and a tray of instruments, its
head the pillow, the rails, the lamp over the chest and a flask of blue-violet that drips. The folding bed's foot has a
medic's pouch on its rail, its head a rolled blanket; webbing straps over both. The models are drawn with the foot to the
north and the head to the south of it. No red cross anywhere.
"""
from __future__ import annotations

from . import palette as P
from .arkkit import banded, bevelled, brass, copper, flat, iron, white
from .blockmodel import Block, Painter, Tx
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
    b.box((1.7, 7, 0.2), (14.3, 9.4, 8.2), linen, skip=('down',))
    strap(b, 9)
    # The instruments, on an arm over the bed's edge.
    b.box((0.3, 6, 6.2), (1.3, 11, 7.2), iron(4), skip=('up', 'down'))
    b.box((-0.5, 11, 1), (3.5, 11.6, 7), {'up': lambda tx: P.IRON[6 if tx.edge == 0 else 5], 'all': iron(5)})
    for k, (w, d, c) in enumerate(((0.5, 4, SNOW[5]), (0.5, 3, SNOW[4]), (0.7, 3.5, P.IRON[3]))):
        x = 0.2 + k * 1.1
        b.box((x, 11.6, 2), (x + w, 11.9, 2 + d), flat(c), skip=('down',))


def head(b: Block) -> None:
    base(b)
    # Its end is a little in of the block's, for the lamp's post and the collar round it to stand out from, each more.
    b.box((1, 4.5, 0), (15, 6.5, 15.6), {'side': white(), 'up': white(), 'down': iron(2)}, skip=('north',))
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
    b.box((13.2, 4, 13.5), (15.8, 6, 16), brass(3))
    b.box((7.3, 27, 14.2), (15.5, 28.5, 15.8), white(5))
    b.box((7.3, 27.2, 3), (8.7, 28.4, 14.2), white(4))
    lamp(b, 8, 24.5, 3)
    b.box((7.5, 27, 2.5), (8.5, 27.2, 3.5), brass(4), skip=('down', 'up'))
    # The flask, on a stand at the other corner, its tube down to the pillow.
    b.box((0.8, 0, 14.5), (1.8, 22.7, 15.5), white(4), skip=('down',))
    b.box((0.3, 17, 13.8), (2.7, 18, 16), brass(3))
    b.box((0.5, 18, 14), (2.5, 22, 16), lambda tx: P.MANA[5 if tx.j == 0 else 3 if tx.j < 3 else 4], lit=True)
    b.box((0.3, 22, 13.8), (2.7, 23, 16), brass(4))
    b.box((1.3, 10, 13.4), (1.7, 17, 13.8), flat(P.MANA[3]))


# --- The folding bed ----------------------------------------------------------------------------------------------------

FOLDING = 'folding_surgery_bed'
FOLDING_PATH = 'apoc_medical:block/' + FOLDING


def canvas(base: int = 4) -> Painter:
    """Olive canvas: a hem along the rails, a seam across now and then, the weave showing."""
    def paint(tx: Tx) -> Colour:
        i = base + bevelled(tx)
        if tx.face == 'up' and (tx.i in (0, tx.w - 1) or tx.j % 8 == 7):
            i -= 1
        if h01('cot', 'weave', tx.face, tx.i, tx.j) < 0.08:
            i -= 1
        return P.OLIVE[max(1, min(6, i))]
    return paint


def tube(base: int = 5) -> Painter:
    """Light alloy tubing, worn darker where hands go."""
    def paint(tx: Tx) -> Colour:
        return P.ASH[max(2, min(7, base + bevelled(tx) - (h01('cot', 'tube', tx.face, tx.i, tx.j) < 0.08)))]
    return paint


def webbing(tx: Tx) -> Colour:
    """A dark webbing strap, a buckle where it crosses the rail."""
    if tx.face in ('east', 'west') or tx.face == 'up' and tx.i in (0, 1, tx.w - 2, tx.w - 1):
        return P.IRON[5 if tx.j == 0 else 4]
    return P.CHARCOAL[4 - (tx.i % 3 == 0)]


def legs(b: Block, z: float) -> None:
    """A pair of crossed legs under each rail at z, splayed along the bed as a camp cot's are."""
    for x in (1.5, 12.5):
        b.box((x, -0.3, z - 0.5), (x + 1, 8.3, z + 0.5), tube(4), turn=('x', 22.5, (x + 0.5, 4, z)))
        b.box((x + 1, -0.3, z - 0.5), (x + 2, 8.3, z + 0.5), tube(4), turn=('x', -22.5, (x + 1.5, 4, z)))


def cot(b: Block, joint: str, end: tuple[float, float]) -> None:
    """A half of the cot: the rails, the canvas between them, the bar across its far end ({@code end}, in z), open at the
    {@code joint} to the other half."""
    for x in (1.5, 13.5):
        b.box((x, 7.5, 0), (x + 1, 9.3, 16), tube(), skip=(joint,))
    z0, z1 = end
    b.box((2.5, 7.6, z0), (13.5, 9.3, z1), tube(5))
    lo, hi = (z1, 16) if joint == 'south' else (0, z0)
    b.box((2.5, 8.2, lo), (13.5, 9, hi), {'up': canvas(), 'side': canvas(3), 'down': canvas(2)}, skip=('west', 'east', joint))


def folding_foot(b: Block) -> None:
    cot(b, 'south', (0.5, 1.5))
    legs(b, 2.5)
    b.box((1.2, 7.2, 9), (14.8, 9.6, 10.5), webbing, skip=('down',))
    # The medic's pouch on the east rail: olive, a teal band over its flap, a white tab to pull it open.
    def pouch(tx: Tx) -> Colour:
        if tx.face == 'east' and tx.j == 3 and tx.i in (2, 3):
            return SNOW[5]
        return P.TEAL[4] if tx.j in (1, 2) else P.OLIVE[3 + (tx.j == 0) - (tx.edge == 0 and tx.j > 2)]
    b.box((14.5, 4, 4), (16, 7.5, 9), {'side': pouch, 'up': lambda tx: P.OLIVE[4], 'down': lambda tx: P.OLIVE[2]})


def folding_head(b: Block) -> None:
    cot(b, 'north', (14.5, 15.5))
    legs(b, 13.5)
    b.box((1.2, 7.2, 4), (14.8, 9.6, 5.5), webbing, skip=('down',))
    # The rolled blanket for a pillow, tied round twice.
    b.box((3.5, 9, 10.5), (12.5, 11, 14.5), lambda tx: P.LINEN[4 - (tx.face in ('down', 'north')) + (tx.edge == 0 and tx.face == 'up')],
          skip=('down',))
    for x in (5, 10.5):
        b.box((x, 8.9, 10.2), (x + 0.5, 11.3, 14.8), flat(P.CHARCOAL[4]), skip=('down',))


def models(make_foot=foot, make_head=head, path: str = PATH) -> tuple[dict[str, dict], dict]:
    """The two halves' models, and the whole bed's for its item, all on one sheet; and the sheet."""
    b = Block(path)
    make_foot(b)
    n = len(b.elements)
    make_head(b)
    both, textures, _ = b.build()
    feet, heads = both['elements'][:n], both['elements'][n:]

    def back(v):
        return [v[0], v[1], v[2] + 16]

    def moved(el):
        el = {**el, 'from': back(el['from']), 'to': back(el['to'])}
        if 'rotation' in el:
            el['rotation'] = {**el['rotation'], 'origin': back(el['rotation']['origin'])}
        return el

    moved = [moved(el) for el in heads]
    return {'foot': {**both, 'elements': feet}, 'head': {**both, 'elements': heads},
            'whole': {**both, 'elements': feet + moved}}, textures


def export(root) -> list:
    import json

    from .containers import display
    from .export import assets, model_json
    a = assets(root, 'medical', 'apoc_medical')
    out = []
    for name, path, made_by in ((NAME, PATH, (foot, head)), (FOLDING, FOLDING_PATH, (folding_foot, folding_head))):
        made, textures = models(*made_by, path)
        for at, m in ((f'block/{name}_foot', made['foot']), (f'block/{name}_head', made['head']),
                      (f'item/{name}', {**made['whole'], 'display': display(made['whole'])})):
            out.append(a / 'models' / f'{at}.json')
            out[-1].write_text(model_json(m), encoding='utf-8')
        for im in textures.values():
            out.append(a / 'textures/block' / f'{name}.png')
            im.save(out[-1])
        # As a vanilla bed's: facing is the way from the foot to the head.
        turn = {'south': 0, 'west': 90, 'north': 180, 'east': 270}
        out.append(a / 'blockstates' / f'{name}.json')
        out[-1].write_text(json.dumps({'variants': {
            f'facing={f},part={p}': {'model': f'{path}_{p}', **({'y': y} if y else {})}
            for f, y in turn.items() for p in ('foot', 'head')}}, indent=2) + '\n', encoding='utf-8')
    return out
