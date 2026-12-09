"""Model geometry for previews, copied from the mods' code so a sheet shows the art on the shapes the game draws."""
from __future__ import annotations

from PIL import Image

from . import iso
from .iso import Pose
from .skin import BODY, CORE, HEAD, LEFT_ARM, LEFT_LEG, RIGHT_ARM, RIGHT_LEG

# apoc-mobs InfectedModel, turned into the preview's axes (y up, the front towards +Z, the ground at 0):
# legs from the hips (12) down, the trunk hinged at the hips, head and arms riding on the trunk.
HIPS = (0.0, 12.0, 0.0)
NECK = (0.0, 24.0, 0.0)
R_SHOULDER = (-5.0, 22.0, 0.0)
L_SHOULDER = (5.0, 22.0, 0.0)

POSES = {
    # Standing, arms at the sides: shows the whole sheet plainly.
    'stand': {},
    # The shamble: a stoop, head hanging forward, arms half raised and uneven.
    'shamble': {'lean': 12, 'head': 14, 'r_arm': -62, 'l_arm': -40, 'r_leg': 8, 'l_leg': -10},
    # The runner's reach: deep lean, arms thrown forward.
    'lunge': {'lean': 24, 'head': -18, 'r_arm': -100, 'l_arm': -78, 'r_leg': -24, 'l_leg': 18},
}


def infected_faces(sheet: Image.Image, pose: str = 'stand', glow: Image.Image | None = None) -> list[iso.Face]:
    p = POSES[pose]
    trunk = [('x', HIPS, p.get('lean', 0))]
    head = Pose([('x', NECK, p.get('head', 0))] + trunk)
    faces = []
    faces += iso.entity_box(sheet, (RIGHT_LEG.u, RIGHT_LEG.v), (4, 12, 4), (-3.9, 0, -2),
                            Pose([('x', HIPS, p.get('r_leg', 0))]))
    faces += iso.entity_box(sheet, (LEFT_LEG.u, LEFT_LEG.v), (4, 12, 4), (-0.1, 0, -2),
                            Pose([('x', HIPS, p.get('l_leg', 0))]))
    faces += iso.entity_box(sheet, (BODY.u, BODY.v), (8, 12, 4), (-4, 12, -2), Pose(list(trunk)))
    faces += iso.entity_box(sheet, (HEAD.u, HEAD.v), (8, 8, 8), (-4, 24, -4), head)
    # The core stands 0.6 proud of the face (model z -4.6 .. -3.6; the face is at -4).
    faces += iso.entity_box(sheet, (CORE.u, CORE.v), (4, 3, 1), (-2, 28, 3.6), head)
    faces += iso.entity_box(sheet, (RIGHT_ARM.u, RIGHT_ARM.v), (4, 12, 4), (-8, 12, -2),
                            Pose([('x', R_SHOULDER, p.get('r_arm', 0))] + trunk))
    faces += iso.entity_box(sheet, (LEFT_ARM.u, LEFT_ARM.v), (4, 12, 4), (4, 12, -2),
                            Pose([('x', L_SHOULDER, p.get('l_arm', 0))] + trunk))
    if glow is not None:
        # The glow layer: the same boxes a hair bigger, drawn full-bright on top (additive in game; here, over).
        g = infected_faces(glow, pose)
        for f in g:
            f.emissive = True
        faces += g
    return faces


def render_infected(sheet: Image.Image, glow: Image.Image | None, pose: str, yaw: float, scale: float,
                    pitch: float = 12, dark: float = 1.0) -> Image.Image:
    """The model in a pose, lit like a block in the open; {@code dark} < 1 dims the skin (not the glow), as at night."""
    if dark < 1.0:
        sheet = sheet.point(lambda c: c)  # copy
        r, g, b, a = sheet.split()
        r, g, b = (ch.point(lambda c: round(c * dark)) for ch in (r, g, b))
        sheet = Image.merge('RGBA', (r, g, b, a))
    faces = infected_faces(sheet, pose)
    img = iso.render(faces, yaw=yaw, pitch=pitch, scale=scale)
    if glow is None:
        return img
    # Glow drawn alone with the same framing, then added on top.
    gfaces = infected_faces(glow, pose)
    for f in gfaces:
        f.emissive = True
    both = iso.render(faces + _transparent(gfaces), yaw=yaw, pitch=pitch, scale=scale)
    lit = iso.render(_blackened(faces) + gfaces, yaw=yaw, pitch=pitch, scale=scale, shading=False)
    return add_light(both, lit)


def _transparent(faces):
    out = []
    for f in faces:
        t = Image.new('RGBA', f.tile.size)
        out.append(iso.Face(f.p, f.u, f.v, t, f.normal, True))
    return out


def _blackened(faces):
    out = []
    for f in faces:
        t = Image.new('RGBA', f.tile.size, (0, 0, 0, 255))
        a = f.tile.getchannel('A')
        t.putalpha(a)
        out.append(iso.Face(f.p, f.u, f.v, t, f.normal, False))
    return out


def add_light(base: Image.Image, light: Image.Image) -> Image.Image:
    """Adds {@code light}'s colour onto {@code base} (both the same framing), like the game's additive eyes layer."""
    from PIL import ImageChops
    w, h = max(base.width, light.width), max(base.height, light.height)
    b = Image.new('RGBA', (w, h))
    b.paste(base, (0, 0))
    l = Image.new('RGBA', (w, h))
    l.paste(light, (0, 0))
    rgb = ImageChops.add(b.convert('RGB'), l.convert('RGB'))
    out = rgb.convert('RGBA')
    out.putalpha(b.getchannel('A'))
    return out
