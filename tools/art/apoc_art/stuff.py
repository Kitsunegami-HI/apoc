"""What a shader pack is told about a texel besides its colour: LabPBR 1.3 (https://shaderlabs.org/wiki/LabPBR_Material_Standard),
which nearly every one of them reads. A stroke of the painter ({@link surface}) lays a stuff down with its colour, and height
where it is a groove or a ridge; {@link maps} makes the two pictures of it, one texel to one of the colour's.

{@code x_n.png}: red and green the way the surface faces (green: down the picture), blue how much light reaches it, alpha its
height (255: the surface; a quarter of a block down is 0). {@code x_s.png}: red smoothness, green how much it mirrors (0 to 229)
or that it is a metal (230 on), blue how porous (0 to 64) or how much light goes through (65 to 255), alpha glow (255: none).
"""
from __future__ import annotations

import re
from functools import wraps
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

# smooth 0..1, metal 0..1 (-1: nobody said what it is), porous 0..1, lets light through 0..1, glows 0..1
STUFFS = {
    'plain': (.20, -1, .35, 0, 0), 'hole': (.12, 0, .3, 0, 0),
    'concrete': (.18, 0, .6, 0, 0), 'plaster': (.16, 0, .7, 0, 0), 'stone': (.22, 0, .45, 0, 0), 'asphalt': (.20, 0, .25, 0, 0),
    'tile': (.72, 0, 0, 0, 0), 'kawara': (.45, 0, .3, 0, 0), 'glass': (.92, 0, 0, 0, 0), 'frosted': (.50, 0, 0, 0, 0),
    'steel': (.50, 1, 0, 0, 0), 'iron': (.40, 1, 0, 0, 0), 'zinc': (.46, 1, 0, 0, 0), 'chrome': (.80, 1, 0, 0, 0), 'brass': (.60, 1, 0, 0, 0),
    'rust': (.10, 0, .55, 0, 0), 'paint': (.50, 0, 0, 0, 0), 'enamel': (.64, 0, 0, 0, 0), 'plastic': (.54, 0, 0, 0, 0), 'rubber': (.24, 0, 0, 0, 0),
    'wood': (.22, 0, .2, 0, 0), 'char': (.12, 0, .4, 0, 0), 'cloth': (.10, 0, .6, 0, 0), 'paper': (.14, 0, .5, 0, 0), 'leather': (.36, 0, .1, 0, 0),
    'leaf': (.28, 0, 0, .55, 0), 'turf': (.16, 0, 0, .3, 0), 'moss': (.10, 0, 0, .2, 0), 'straw': (.16, 0, .3, .2, 0), 'mat': (.20, 0, .3, 0, 0),
    'soil': (.10, 0, .8, 0, 0), 'mud': (.42, 0, .8, 0, 0), 'damp': (.52, 0, .6, 0, 0), 'dust': (.08, 0, .5, 0, 0), 'oil': (.80, 0, 0, 0, 0),
    'snow': (.34, 0, 0, .5, 0), 'ice': (.78, 0, 0, .35, 0),
    'lamp': (.60, 0, 0, 0, 0),                                          # it glows by how brightly its face is lit, see Solid._bake
}
# What the painters' named tones are of, by name, or by family.NAME where one name means two things. '': a stain, only colour.
TONES = {n: of for of, names in {
    'concrete': 'CONCRETE WARM PALE HEAVY', 'plaster': 'PLASTER LYSIN GREY OCHRE WHITE', 'stone': 'STONE PEBBLE', 'asphalt': 'ASPHALT TAR ROAD',
    'tile': 'GLAZE MINT', 'kawara': 'KAWARA', 'glass': 'GLASS', 'steel': 'STEEL STEEL_BARE BARE BARED STAINLESS GUNMETAL FLOORPLATE', 'iron': 'IRON DARK BRONZE OLDWELD',
    'zinc': 'ZINC ALUMI ALLOY', 'rust': 'RUST OLD_RUST OLDRUST OLD BROWNED street.BROWN VERDIGRIS', 'paint': 'LABWHITE DECK TINRED TEAL LEAD KNOCK LINE YELLOW',
    'wood': 'LATH BOARDS UNDERFOOT GREYWOOD WOOD BARK TWIG DEADWOOD TWIGGY PAPERBARK BIRCHTWIG surfaces.BROWN surfaces.DRIFT', 'char': 'CHAR SCORCH ASH CHARRED CINDER EMBER', 'straw': 'STRAW RUSH HAY SEED REED',
    'leaf': 'IVY SEDGE BUSH FERN CUSHION BROWN RED STEM TREE PINE HEDGE WITHERED LEAF GRASS', 'turf': 'SWARD town.GRASS', 'moss': 'MOSS DULLMOSS LICHEN',
    'soil': 'EARTH SILT DRIFT MUD BURNT CLAY', 'dust': 'DUST LIME land.ASH', 'damp': 'DAMP', 'oil': 'OIL', '': 'GRIME CHIP INK BLOOD',
}.items() for n in names.split()}
# What the materials are of, by name or family.
MATS = {n: of for of, names in {
    'concrete': 'fracture fallen spun crumbs rubble', 'stone': 'stones ballast footstone', 'brass': 'copper brass_old oldbrass copperold', 'steel': 'alu grip razor stainless keysteel beam trim', 'zinc': 'alumi wire mesh', 'iron': 'bronze cast pipe flue bars', 'rust': 'rust_old rebar old browned postrust',
    'paint': 'office shelf_end coat tube stringer case thin mil corrugated slats buoy neat calm hammer flush postpaint red_cap rail', 'enamel': 'stove_enamel china glazed porcelain tin milk', 'plastic': 'poly shield shield_trim wrap acrylic awn film bag shell laminate laminate_dark', 'glass': 'pane optic prismatic clear', 'rubber': 'seal belt',
    'wood': 'plank slat cork cedar rot oldrail wood_up ply timber timber_up oldwood oldwood_up oldply splinter greywood redwood sheathing stock bare bare_up board board_up boards boards_up veneer veneer_up', 'cloth': 'wool linen ticking quilt duck soft felt case_foam foam canvas sack rag spill hemp sheeting rope net lagging',
    'paper': 'card washi pages carton', 'leather': 'vinyl hide', 'leaf': 'growth', 'turf': 'grass', 'lamp': 'glow', 'hole': 'dark void gap inside', 'plain': 'flat',
}.items() for n in names.split()}
# What the rest of a texture is of, of which no stroke and no material said it: the first that its name fits.
TEXTURES = (
    (r'.*(corrugated|_tin_|roof_tin).*', 'zinc'), (r'road_manhole.*', 'iron'), (r'road_curb_verge.*|road_gravel.*', 'soil'), (r'asphalt.*|road_(line|crack|cross|patch|stop).*', 'asphalt'), (r'rust_stain.*', 'rust'), (r'ash_scorch.*', 'char'),
    (r'road_curb.*|sidewalk.*|tactile.*|surface_cracks.*|bullet_holes.*|stencil_decal.*|wall_number.*|town_trim.*|utility_pole.*|.*(concrete|architectural_floor|architectural_ceiling).*', 'concrete'),
    (r'acoustic_ceiling.*', 'plaster'), (r'(town_tile|cleanroom_floor).*', 'tile'), (r'town_roof_felt.*', 'rubber'), (r'(rusted_iron|gutter)_grate.*', 'iron'),
    (r'timber.*|shipping_container_floor.*', 'wood'), (r'cargo_net.*|.*rope.*', 'cloth'), (r'trash_bags.*', 'plastic'), (r'(reefer|mall_cladding).*', 'enamel'),
    (r'town_turf.*', 'turf'), (r'(town|burnt)_soil.*|cracked_mud.*', 'soil'), (r'ash_(ground|cover).*', 'dust'), (r'charred_.*', 'char'), (r'snow_ground.*', 'snow'), (r'shore_ice.*', 'ice'), (r'snow_rock.*', 'stone'), (r'snowy_leaves.*|dwarf_bamboo.*', 'leaf'), (r'birch_.*', 'wood'), (r'twigs.*|dry_bush.*|bare_.*|town_branch.*', 'wood'), (r'(tall_)?dry_grass.*|dead_reeds.*', 'straw'), (r'leaf_litter.*', 'straw'), (r'town_leaves.*|garden_hedge.*|ivy.*|shrub.*|weeds.*|spider_lily|.*grass', 'leaf'),
    (r'.*_frame', 'paint'), (r'.*(glass|viewport|window).*', 'glass'), (r'.*strip_curtain.*', 'plastic'), (r'.*(tent|tarp|camouflage|curtain|banner|lantern|bed|gurney).*', 'cloth'), (r'.*(wood|trunk|board|door_wood|balcony).*', 'wood'),
    (r'.*(blade_sign|shop_sign|barber|panel|crt|tv_|terminal|speaker|reader|button|clock).*', 'plastic'), (r'.*', 'paint'),
)
METAL, UNSAID = 255, 9                    # a metal that mirrors in its own colour (230 is iron, which packs darken twice); and what is written until its name says what it is
SHARP, HIGH = 0.040, 8.0                  # a stroke that much darker than round it is a groove, so many sixteenths deep to one of lightness
ALONG = 0.45                              # and so is what goes on from it with so much of that
DEEPEST, HIGHEST = -2.0, 1.0              # sixteenths: what a groove or a ridge may be at most, or its edges break up from the side
STEPS = 2                                 # heights to a sixteenth, of what is a groove only by its darkness; of what is said, 8
SLOPES = 6                                # slopes from flat to 45 degrees
SMOOTH = 16                               # steps of smoothness: few, like the colours


def name_tones(module) -> None:
    """Gives the tones a module names what they are of."""
    from .surface import Tone
    family = module.__name__.rpartition('.')[2]
    for n, v in vars(module).items():
        if isinstance(v, Tone) and v.of is None:
            v.of = TONES.get(f'{family}.{n}', TONES.get(n))
            if v.of is None:
                raise KeyError(f'{family}.{n}: say in stuff.TONES what it is of')


def of_mat(name: str) -> str:
    family = name.partition(':')[0].replace(' ', '_')
    of = family if family in STUFFS else MATS.get(name) or MATS.get(family) or next((v for k, v in MATS.items() if family.startswith(k + '_')), None)
    if of is None and family.startswith(('sandbag', 'hung')):
        of = 'cloth'
    if of is None:
        raise KeyError(f'{name}: say in stuff.MATS what it is of')
    return of


def named(lookup):
    """Put over a kit's own lookup of materials: what they are of goes by their names, wherever they are painted."""
    @wraps(lookup)
    def of(name: str):
        mat = lookup(name)
        if mat.of is None:
            mat.of = of_mat(name)
        return mat
    return of


def write(texture: Path, two, guessed: list[str] | None = None) -> list[Path]:
    """Writes the two pictures beside their texture; what no stroke said of them goes by its name, and is put on that list."""
    from .few import save
    if texture.stem.endswith(('_n', '_s')):
        raise ValueError(f'{texture.stem}: this name is a map of another texture\'s (KIT.md)')
    out = []
    two_, of = said(two[1], texture.stem)
    if of and guessed is not None:
        guessed.append(of)
    for im, kind in ((two[0], 'n'), (two_, 's')):
        out.append(texture.with_name(f'{texture.stem}_{kind}.png'))
        save(im, out[-1])
    return out


def paste(images: list[Image.Image], at: list[tuple[int, int]], size: tuple[int, int], bleed: bool = True) -> Image.Image:
    """The maps of a thing's faces on one sheet, laid as its colours are."""
    ground = (128, 128, 255, 255), (0, 10, 0, 255)
    out = Image.new('RGBA', size, ground[images[0].info.get('map', 0)] if images else ground[0])
    near = ((-1, -1), (1, -1), (-1, 1), (1, 1), (-1, 0), (1, 0), (0, -1), (0, 1), (0, 0)) if bleed else ((0, 0),)
    for im, (x, y) in zip(images, at):
        for dx, dy in near:
            out.paste(im, (x + dx, y + dy))
    return out


def specular(stuff: np.ndarray) -> np.ndarray:
    """The specular map's four bytes for these five numbers a texel."""
    byte = lambda v, lo=0, hi=255: np.clip(np.round(v), lo, hi).astype('uint8')
    smooth, metal, porous, through, glow = np.moveaxis(np.asarray(stuff, float), -1, 0)
    return np.stack([byte(np.round(smooth * SMOOTH) / SMOOTH * 255), np.where(metal > .5, METAL, np.where(metal < -.5, UNSAID, 10)).astype('uint8'),
                     np.where(through > .1, byte(65 + np.round(through * 8) / 8 * 190), byte(np.round(porous * 8) / 8 * 64)), np.where(glow > .05, byte(np.round(glow * 8) / 8 * 254, 1), 255).astype('uint8')], -1)


def said(two: Image.Image, name: str) -> tuple[Image.Image, str]:
    """A specular map with what was left open filled in from the texture's name, and what that was, if it is a good part."""
    a = np.array(two)
    of = next(of for like, of in TEXTURES if re.fullmatch(like, name))
    open_ = a[..., 1] == UNSAID
    a[open_, :3] = specular(STUFFS[of])[:3]
    share = open_.sum() / max(1, (a[..., 0] > 0).sum())
    return Image.fromarray(a, 'RGBA'), f'{name} {of} {share:.0%}' if share > .15 else ''


def relief(high: np.ndarray, strokes: np.ndarray, wrap: bool = False) -> np.ndarray:
    """Heights in sixteenths, in steps, from those said and from the strokes: only what is thin counts, for a broad one is a stain."""
    lo, hi = -1.0, 1.0
    s = np.clip(strokes, lo, hi)
    pad = 6
    big = np.pad(s, pad, mode='wrap' if wrap else 'edge')
    im = Image.fromarray(((big - lo) / (hi - lo) * 255 + .5).astype('uint8'), 'L').filter(ImageFilter.MedianFilter(5))
    low = np.asarray(im, float)[pad:-pad, pad:-pad] / 255 * (hi - lo) + lo
    d = s - low
    on = np.abs(d) > SHARP
    for _ in range(8):                                                  # an outline that fades is one groove, not dots
        near = np.pad(np.where(on, np.sign(d), 0), 1)
        near = np.stack([near[1 + y:near.shape[0] - 1 + y, 1 + x:near.shape[1] - 1 + x] for y in (-1, 0, 1) for x in (-1, 0, 1)])
        on = on | (np.abs(d) > SHARP * ALONG) & (near == np.sign(d)).any(0)
    thin = np.sign(d) * np.maximum(.04, np.abs(d) - SHARP / 2) * on
    return np.clip(np.round(high * 8) / 8 + np.round(np.clip(thin * HIGH, DEEPEST, HIGHEST) * STEPS) / STEPS, DEEPEST, HIGHEST)


def maps(h: np.ndarray, stuff: np.ndarray, dark: np.ndarray | None, alpha: np.ndarray, texel: float, wrap: bool = False) -> tuple[Image.Image, Image.Image]:
    """The two pictures. {@code h}: heights in sixteenths; {@code stuff}: five numbers a texel, as in STUFFS; {@code dark}: how
    much of the light its corners keep out; {@code texel}: how many texels a sixteenth has."""
    solid = alpha > .02
    h = np.where(solid, h, 0)
    grid = np.pad(h, 1, mode='wrap' if wrap else 'edge')
    slope = lambda d: np.round(np.clip(d / 2 * texel, -1, 1) * SLOPES) / SLOPES
    dx, dy = slope(grid[1:-1, 2:] - grid[1:-1, :-2]), slope(grid[2:, 1:-1] - grid[:-2, 1:-1])
    n = 1 / np.sqrt(dx * dx + dy * dy + 1)
    around = sum(np.roll(grid, s, a)[1:-1, 1:-1] for s in (-1, 1) for a in (0, 1)) / 4
    light = 1 - np.round(np.clip(around - h, 0, 2) * 4) / 4 * .3
    if dark is not None:
        light = light * (1 - np.round(dark * 8) / 8 * .2)               # a little: the colours are already darker there
    byte = lambda v, lo=0, hi=255: np.clip(np.round(v), lo, hi).astype('uint8')
    one = np.dstack([byte(127.5 - dx * n * 127.5), byte(127.5 - dy * n * 127.5), byte(light * 255), byte(255 + np.minimum(h, 0) * 63.75, 1)])
    one[~solid] = (128, 128, 255, 255)
    two = specular(stuff)
    two[~solid] = (0, 10, 0, 255)
    out = Image.fromarray(one.astype('uint8'), 'RGBA'), Image.fromarray(two.astype('uint8'), 'RGBA')
    out[1].info['map'] = 1
    return out
