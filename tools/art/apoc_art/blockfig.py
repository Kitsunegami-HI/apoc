"""The body HUD's figure as a Minecraft block person (#131, sample A 细线): the vanilla player model's front, each model
pixel drawn as 2x2 texels, mirrored like a reflection so the player's left arm and leg are on the screen's left. Head
8x8, trunk 8x12 (chest the top 6 rows, abdomen the bottom 6), arms and legs 4x12, on a 34x66 canvas (1 texel of margin
for the outline).

The layers are what apoc-medical draws (HudSprites), sharing one canvas and origin: seven white part masks the code
tints with each part's state colour, the shade over them untinted, the outline last. A 1-texel dark line runs round the
figure and between the parts; chest and abdomen meet at a fainter seam so the trunk still reads as one block.

The state colours are medical's code (HudMath.partColor); COLOURS records the two palettes the owner chose (#131).
"""
from __future__ import annotations

from .px import Canvas, Colour

S = 2
"""Texels per model pixel."""
M = 1
"""The canvas's margin round the figure, for the outer outline."""
FW, FH = 16 * S + 2 * M, 32 * S + 2 * M
WHITE: Colour = (255, 255, 255, 255)
DARK: Colour = (12, 12, 16, 235)
SEAM: Colour = DARK[:3] + (120,)

# Parts in the HUD's order (apoc-medical Part.ALL).
PARTS = ('head', 'chest', 'abdomen', 'left_arm', 'right_arm', 'left_leg', 'right_leg')

BOXES = {
    'head': (4, 0, 8, 8),
    'chest': (4, 8, 8, 6),
    'abdomen': (4, 14, 8, 6),
    'left_arm': (0, 8, 4, 12),
    'right_arm': (12, 8, 4, 12),
    'left_leg': (4, 20, 4, 12),
    'right_leg': (8, 20, 4, 12),
}
"""Each part in model pixels (x, y, width, height), mirrored: the left arm and leg on the screen's left."""

COLOURS = {
    'standard': {'heavy': (0xC02020, 0xE0A020), 'light': (0xC8C830, 0x40B040), 'disabled': 0x303030, 'lethal': 0x7A1010},
    'colour_blind': {'heavy': (0xB0186A, 0xE08020), 'light': (0xE8D040, 0x3C9CD8), 'disabled': 0x303030,
                     'lethal': 0x5A0830},
}
"""HudMath.partColor's colours, as RGB: heavy and light ramps from worst to best, disabled, the lethal wound's chest.
``standard`` is green to yellow to red (as the HUD draws now); ``colour_blind`` is sky blue to yellow to orange to
magenta, for medical's colour-blind setting (#131)."""


def rect(part: str) -> tuple[int, int, int, int]:
    """A part's texels on the canvas, inclusive: x0, y0, x1, y1."""
    x, y, w, h = BOXES[part]
    return M + x * S, M + y * S, M + (x + w) * S - 1, M + (y + h) * S - 1


def rects() -> dict[str, tuple[int, int, int, int]]:
    """Each part's rectangle on the canvas as x, y, width, height (for medical's hud/body.json)."""
    out = {}
    for p in PARTS:
        x0, y0, x1, y1 = rect(p)
        out[p] = (x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    return out


def _line(part: str) -> set[tuple[int, int]]:
    """The part's texels the line between parts covers: a limb's inner column, the bottom row of the head, chest and
    abdomen. The mask keeps them (the outline is drawn over the tint)."""
    x0, y0, x1, y1 = rect(part)
    if part in ('head', 'chest', 'abdomen'):
        return {(x, y1) for x in range(x0, x1 + 1)}
    inner = x1 if part in ('left_arm', 'left_leg') else x0
    return {(inner, y) for y in range(y0, y1 + 1)}


def _box(part: str) -> set[tuple[int, int]]:
    x0, y0, x1, y1 = rect(part)
    return {(x, y) for y in range(y0, y1 + 1) for x in range(x0, x1 + 1)}


def mask(part: str) -> Canvas:
    """A part's mask: white over its whole box."""
    c = Canvas(FW, FH)
    for x, y in _box(part):
        c.put(x, y, WHITE)
    return c


def shade() -> Canvas:
    """Each part lit from the top left as a block (light top row and left column, dark bottom row and right column), a
    face on the head (two eyes), the hands and shoes a shade darker."""
    lo, hi = (0, 0, 0), (255, 255, 255)
    out = Canvas(FW, FH)
    for p in PARTS:
        vis = _box(p) - _line(p)
        for x, y in vis:
            if (x - 1, y) not in vis or (x, y - 1) not in vis:
                out.put(x, y, hi + (64,))
            elif (x + 1, y) not in vis or (x, y + 1) not in vis:
                out.put(x, y, lo + (78,))
    hx0, hy0, _, _ = rect('head')
    for ex in (1, 6):
        for dx in range(S):
            for dy in range(S):
                out.put(hx0 + ex * S + dx, hy0 + 4 * S + dy, (16, 14, 20, 170))
    # Hands: the arms' bottom model pixel; shoes: the legs'.
    for p, alpha in (('left_arm', 34), ('right_arm', 34), ('left_leg', 52), ('right_leg', 52)):
        x0, _, x1, y1 = rect(p)
        for y in range(y1 - S + 1, y1 + 1):
            for x in range(x0, x1 + 1):
                if (x, y) not in _line(p) and out.get(x, y)[3] == 0:
                    out.put(x, y, lo + (alpha,))
    return out


def outline() -> Canvas:
    """The dark line round the figure and between the parts; the fainter seam between chest and abdomen."""
    out = Canvas(FW, FH)
    union = set().union(*(_box(p) for p in PARTS))
    for y in range(FH):
        for x in range(FW):
            if (x, y) not in union and any((x + dx, y + dy) in union for dx in (-1, 0, 1) for dy in (-1, 0, 1)):
                out.put(x, y, DARK)
    for p in PARTS:
        for x, y in _line(p):
            out.put(x, y, DARK)
    x0, _, x1, y1 = rect('chest')
    for x in range(x0, x1 + 1):
        out.put(x, y1, SEAM)
    return out
