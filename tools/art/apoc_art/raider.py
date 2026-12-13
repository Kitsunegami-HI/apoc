"""The ark's air raider (空袭者): an ash-grey flyer turned by the grey infection, a blue-violet spell core in its belly
and cracks of the same light down its wings' undersides, two lit eyes. Players mostly see it from below, against the
sky, so the belly and the undersides carry the light.

It flies on vanilla's phantom shape (the raider is a phantom that goes by the raid), so its texture is painted from
scratch onto that shape's box layout (design: borrowed shapes keep their layout, never their paint): the texture and
a glow layer of the same size, drawn with the eyes render type.
"""
from __future__ import annotations

from . import palette as P
from .partmodel import net
from .px import Canvas, Colour, h01, mix

SIZE = 64
# name: texture corner (u, v) and box size (w, h, d), as vanilla's phantom model has them.
BOXES = {
    'head': ((0, 0), (7, 3, 5)),
    'body': ((0, 8), (5, 3, 9)),
    'tail_base': ((3, 20), (3, 2, 6)),
    'tail_tip': ((4, 29), (1, 1, 6)),
    'wing_base': ((23, 12), (6, 2, 9)),
    'wing_tip': ((16, 24), (13, 1, 9)),
}
TOP, BELLY = 'DOWN', 'UP'          # model y points down: its least-y face is the top


def skin(name: str, face: str, i: int, j: int, w: int, h: int) -> Colour:
    """Ash-grey hide: darker on top, lighter underneath, a little mottled, darker at the edges of each face."""
    base = 2 if face == TOP else 4 if face == BELLY else 3
    if name.startswith('wing'):
        base -= 1
    if name == 'tail_tip':
        base -= 1
    if min(i, j, w - 1 - i, h - 1 - j) == 0 and w > 2 and h > 2:
        base -= 1
    n = h01('raider', name, face, i, j)
    if n < 0.18:
        base -= 1
    elif n > 0.9:
        base += 1
    return P.ASH[max(0, min(len(P.ASH) - 1, base))]


def crack(name: str, face: str, i: int, j: int, w: int, h: int) -> int:
    """How lit a texel of a crack is: 0 none, 1 a dark crack, 2 a lit one. Cracks run from the wing's root outwards."""
    if not name.startswith('wing') or face != BELLY:
        return 0
    # Two veins, each a wandering line across the wing from its root (i = 0) towards the tip.
    for k, start in enumerate((2, 6)):
        drift = int(round(start + (i * (0.35 if k == 0 else -0.25)) + (h01('vein', name, k, i // 3) - 0.5) * 1.5))
        if j == drift:
            return 2 if h01('lit', name, k, i) > 0.35 else 1
    return 0


def paint(name: str, face: str, i: int, j: int, w: int, h: int) -> tuple[Colour, Colour | None]:
    """The texel's colour, and its glow if it has one."""
    if name == 'head' and face == 'NORTH' and j == 1 and i in (1, 5):
        return P.MANA[5], P.MANA[6]
    if name == 'body' and face == BELLY:
        ci, cj = (w - 1) / 2, (h - 1) / 2
        d = max(abs(i - ci), abs(j - cj) * 0.8)
        if d <= 0.6:
            return P.MANA[6], P.MANA[6]
        if d <= 1.6:
            return P.MANA[3], P.MANA[4]
        if d <= 2.4 and h01('core', i, j) > 0.5:
            return mix(skin(name, face, i, j, w, h), P.MANA[2], 0.5), None
    c = crack(name, face, i, j, w, h)
    if c == 2:
        return P.MANA[4], P.MANA[5]
    if c == 1:
        return P.FISSURE[2], None
    return skin(name, face, i, j, w, h), None


def textures() -> tuple[Canvas, Canvas]:
    base, glow = Canvas(SIZE, SIZE), Canvas(SIZE, SIZE)
    for name, ((u, v), (w, h, d)) in BOXES.items():
        for face, u0, v0, fw, fh in net((u, v), w, h, d):
            for j in range(fh):
                for i in range(fw):
                    colour, lit = paint(name, face, i, j, fw, fh)
                    base.put(u0 + i, v0 + j, colour)
                    if lit is not None:
                        glow.put(u0 + i, v0 + j, lit)
    return base, glow


def export(root) -> list:
    from .export import assets
    base, glow = textures()
    out = assets(root, 'ark', 'apoc_ark') / 'textures/entity'
    return [base.save(out / 'raider.png'), glow.save(out / 'raider_glow.png')]
