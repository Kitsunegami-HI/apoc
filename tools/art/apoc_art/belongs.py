"""Whether a colour, or a finished texture, belongs to the look of the abandoned towns: greyed, a little to the yellow and the
green, strong colours for small things alone.

    python -m apoc_art.belongs surface "#8a2d28" "#8f8f82"     # for a wall, a floor, a roof, a road
    python -m apoc_art.belongs accent "#964f41"                # for a sign, a machine, a warning stripe; green: plants; light: what glows
    python -m apoc_art.belongs --texture town_plaster_grey "town_tile_*"
    python -m apoc_art.belongs --texture my_wall --like "plain wall"     # a new one is told by its name; one no kind knows is a "thing"
    python -m apoc_art.belongs --kinds                         # what kinds of texture there are, their usual ranges and today's
    python -m apoc_art.belongs --sheet ../../docs/art/scene/palette.png

Run from tools/art. The ranges are those of apoc-facility's finished blocks of 2026-12-24: a yardstick, not a law. What lies
outside of them may be right, but one should know why (the command returns 1 for such a colour). Everything is in Oklab, as in
surface.py: lightness L 0 to 1, chroma C (0 is grey), hue in degrees (30 red, 90 yellow, 140 green, 230 blue).
"""
from __future__ import annotations

import argparse
import fnmatch
import json
import re
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from .surface import from_lab, hexes, to_lab

ASSETS = Path(__file__).resolve().parents[3] / 'apoc-facility/src/main/resources/assets/apoc_facility'
TEXTURES = ASSETS / 'textures/block'

# For what a colour is meant: how light it is, and how much chroma it has at most from this hue to that.
USES = {
    'surface': ((.41, .79), ((0, 100, .047), (100, 150, .034), (150, 185, .027), (185, 275, .022), (275, 345, 0), (345, 360, .047))),
    'green': ((.41, .49), ((0, 360, .041),)),
    'accent': ((.25, .88), ((0, 35, .105), (35, 60, .09), (60, 100, .08), (100, 150, .065), (150, 185, .06), (185, 275, .045), (275, 345, .012), (345, 360, .105))),
    'light': ((.33, 1), ((0, 35, .15), (35, 60, .11), (60, 100, .08), (100, 150, .065), (150, 185, .10), (185, 275, .06), (275, 345, .075), (345, 360, .15))),
}
MOST = {'surface': (.44, .75), 'green': (.44, .48)}      # USES has the lightest and the darkest of all we have; between these most of ours lie
GREEN = (105, 147)                          # the hues of plants
LEAF = .021                                 # their least chroma
GREY = (112, .011)                          # what our greys lean to: hue, chroma
PLAIN, COOL = .006, .012                    # less than this no surface of ours has; a cool one has more, for it is painted
STRONG = .05                                # a texel of more chroma stands out

# What kinds of texture there are, by name (the first that fits, whole), and between what nine in ten of a kind lie:
# lightness and chroma of its middle colour, how far its light and its dark parts are apart (from the tenth to the ninetieth in
# a hundred), how much of it is strong, how many neighbouring texels are as light as each other.
KINDS = (
    ('plain wall', r'(town_plaster_[a-z]+(_worn_side)?|town_concrete_bare|(weathered|quay|reinforced_bunker|bunker_dado)_concrete|reinforced_architectural_wall|cleanroom_wall_panel|highway_soffit)'
                   r'(_top|_foot|_only)?', ((.51, .78), (.010, .032), (.03, .14), (0, 0), (.61, .92))),
    ('built wall', r'(town_(tile_[a-z]+|block_wall|wood_siding)|clinical_tile|hospital_dado_tile)(_top|_foot)?', ((.44, .76), (.011, .030), (.10, .24), (0, 0), (.42, .67))),
    ('painted metal', r'(mall_cladding_[a-z]+|reinforced_architectural_panel)(_top)?|shipping_container_(red|blue|green|yellow)|town_fascia_red', ((.48, .75), (.015, .047), (.07, .23), (0, .32), (.68, .89))),
    ('tin', r'town_corrugated_[a-z]+(_foot)?|corrugated_sheet|roof_tin_red_(ns|ew)', ((.45, .54), (.014, .038), (.11, .30), (0, 0), (.37, .77))),
    ('roof', r'roof_tile_grey(_north|_south|_east|_west)?|town_roof_felt', ((.48, .53), (.006, .012), (.15, .24), (0, 0), (.37, .68))),
    ('ground', r'asphalt_road_up|road_(cracked|patched|gravel_shoulder|crossing|stop_line|line_[a-z]+)|sidewalk_paver_up|(weathered|quay)_concrete_up|(mall_terrazzo|clinical|cleanroom_floor)_tile_up'
               r'|reinforced_architectural_floor_up|pier_timber_planks_up|tactile_(bars|dots)|tatami|town_soil|(ash_ground|cracked_mud)_up|burnt_soil', ((.41, .71), (.010, .035), (.07, .27), (0, 0), (.37, .88))),
    ('green', r'town_turf|town_leaves|town_leaves_pine|town_leaves_withered|garden_hedge|(ivy|ivy_hanging|weeds|shrub)_\d|silver_grass', ((.44, .48), (.031, .041), (.14, .24), (0, 0), (.33, .57))),
    ('dry plants', r'(tall_dry_grass|dry_grass|dead_reeds|dry_bush|twigs)_\d', ((.50, .55), (.017, .031), (.07, .20), (0, 0), (.42, .66))),
    ('sign', r'(shop|blade|koban|gantry|checkpoint|price|bus_stop|road)_sign.*|(standing_board|wall_advert|nobori|noren|lantern_red|awning|drink_machine|vending_machine|fuel_pump|post_box|barber_pole'
             r'|traffic_cone|traffic_barrier|warning_post|barrier_gate).*', ((.41, .64), (.011, .049), (.17, .51), (0, .47), (.60, .85))),
    ('thing', r'.*', ((.33, .71), (.007, .034), (.07, .48), (0, .11), (.40, .88))),
)
MEASURES = ('L', 'C', 'spread', 'strong', 'alike')


def polar(lab: np.ndarray) -> tuple[float, float, float]:
    return float(lab[0]), float(np.hypot(lab[1], lab[2])), float(np.degrees(np.arctan2(lab[2], lab[1])) % 360)


def colour(light: float, chroma: float, hue: float) -> str:
    a = np.radians(hue)
    rgb = from_lab(np.array([[light, chroma * np.cos(a), chroma * np.sin(a)]]))[0]
    return '#' + ''.join(f'{round(float(v) * 255):02x}' for v in rgb)


# --- One colour ------------------------------------------------------------------------------------------------------


def flaws(use: str, light: float, chroma: float, hue: float, inset: int = 0) -> tuple[list[str], tuple[float, float, float]]:
    """What is wrong with a colour for this use, and the same colour with that mended; {@code inset}: how far within the limits."""
    (dark, bright), most = USES[use]
    dark, bright, wrong = dark + .004 * inset, bright - .004 * inset, []
    under = lambda v, least: round(v, 3) < least
    if use == 'surface' and (under(chroma, PLAIN) or under(chroma, COOL) and not 20 <= hue < 165):
        wrong.append('a neutral or bluish grey: ours lean to yellow-green')
        hue, chroma = GREY
    if use == 'green':
        first, last, least = GREEN[0] + 2 * inset, GREEN[1] - 2 * inset, LEAF + .001 * inset
        if not first <= hue <= last:
            wrong.append(f'not the hue of our plants, {GREEN[0]} to {GREEN[1]}')
            hue = min((first, last), key=lambda g: abs((hue - g + 180) % 360 - 180))
        if under(chroma, least):
            wrong.append(f'too grey for a plant, at least {LEAF}')
            chroma = least
    limit = min(c for a, b, c in most if any(a <= (hue + 3 * k * inset) % 360 < b for k in (-1, 0, 1)))
    if round(chroma, 3) > limit - .001 * inset:
        wrong.append(f'too strong, at most {limit} at this hue' if limit > PLAIN else 'no violet')
        hue, chroma = (hue, limit - .001 * inset) if limit > PLAIN else GREY
    if not dark <= round(light, 2) <= bright:
        wrong.append(f'too dark, at least {dark}' if light < dark else f'too light, at most {bright}')
        light = min(max(light, dark), bright)
    return wrong, (light, chroma, hue)


def judged(use: str, code: str) -> tuple[tuple[float, float, float], list[str], str]:
    """Its lightness, chroma and hue, what is wrong with it for this use, and a colour near it with nothing wrong."""
    seen = lambda c: polar(to_lab(hexes(c))[0])
    was, near = seen(code), code
    wrong = flaws(use, *was)[0]
    for inset in range(12) if wrong else ():                            # written as #rrggbb a colour moves a little: over the line again, if it lay on it
        near = colour(*flaws(use, *was, inset)[1])
        if not flaws(use, *seen(near))[0]:
            break
    return was, wrong, near


# --- Finished textures -----------------------------------------------------------------------------------------------


def named(patterns: list[str]) -> list[Path]:
    """The textures with these names; not the maps beside them, which only shaders read."""
    names = sorted(p.stem for p in TEXTURES.glob('*.png') if not p.stem.endswith(('_n', '_s')))
    out = []
    for p in patterns:
        some = [TEXTURES / f'{n}.png' for n in names if fnmatch.fnmatchcase(n, p)]
        if not some:
            raise SystemExit(f'no texture {p} in {TEXTURES}')
        out += [f for f in some if f not in out]
    return out


def measured(texture: Path) -> tuple[str, tuple[float, ...]]:
    """Its middle colour, and the MEASURES of it."""
    a = np.asarray(Image.open(texture).convert('RGBA'), float) / 255
    solid = a[..., 3] > .5
    if not solid.any():
        raise SystemExit(f'{texture.name} is all clear')
    lab = to_lab(a[..., :3])
    light, chroma = lab[..., 0], np.hypot(lab[..., 1], lab[..., 2])
    middle = np.median(lab[solid], 0)
    apart = np.concatenate([np.abs(np.diff(light, axis=0))[solid[1:] & solid[:-1]], np.abs(np.diff(light, axis=1))[solid[:, 1:] & solid[:, :-1]]])
    low, high = np.quantile(light[solid], (.1, .9))
    return colour(*polar(middle)), (float(middle[0]), float(np.median(chroma[solid])), float(high - low), float((chroma[solid] > STRONG).mean()), float((apart < .004).mean()))


def kind(name: str) -> tuple[str, tuple]:
    return next((k, usual) for k, like, usual in KINDS if re.fullmatch(like, name))


def shown(what: str, v: float) -> str:
    return f'{v:.0%}' if what in ('strong', 'alike') else f'{v:.3f}' if what == 'C' else f'{v:.2f}'


def ranged(what: str, ends) -> str:
    return f'{shown(what, ends[0])}-{shown(what, ends[1])}'


def compare(textures: list[Path], beside: str | None = None) -> None:
    """Each texture's measures beside what is usual for its kind, or for the kind named."""
    out = False
    for t in textures:
        middle, values = measured(t)
        of, usual = next((k, usual) for k, _, usual in KINDS if k == beside) if beside else kind(t.stem)
        print(f'{t.stem}  {middle}  ({of})')
        for what, v, ends in zip(MEASURES, values, usual):
            slack = .0006 if what == 'C' else .006                      # as much as is lost in the digits shown
            fits = ends[0] - slack <= v <= ends[1] + slack
            out |= not fits
            print(f'  {what:7}{shown(what, v):>6}   usual {ranged(what, ends):12}{"" if fits else "  outside"}'.rstrip())
        wall = re.sub(r'_worn(_\w)?$', '_worn_side', t.stem)
        if wall != t.stem and (TEXTURES / f'{wall}.png').exists():
            print(f'  laid over a wall, and mostly the inside of its holes: no wall measures like that. The wall is {wall}')
    if out and not beside:
        print('A kind goes by the name alone. If one is wrong, compare with another: --like "plain wall"')


def kinds() -> None:
    by: dict[str, list[tuple[float, ...]]] = {}
    for t in named(['*']):
        if (np.asarray(Image.open(t).convert('RGBA'))[..., 3] > 127).any():
            by.setdefault(kind(t.stem)[0], []).append(measured(t)[1])
    for k, _, usual in KINDS:
        now = np.quantile(np.array(by[k]), (.05, .95), axis=0).T
        print(f'{k}, {len(by[k])} textures')
        for what, ends, new in zip(MEASURES, usual, now):
            print(f'  {what:7} usual {ranged(what, ends):12} now {ranged(what, new)}')


# --- The palette, for the guide ------------------------------------------------------------------------------------------

SHOWN = (
    ('墙', (('town_plaster_white', '白灰泥'), ('town_plaster_grey', '灰灰泥'), ('town_plaster_ochre', '赭灰泥'), ('town_tile_white', '白瓷砖'), ('town_tile_brown', '褐瓷砖'), ('town_block_wall', '混凝土砌块'),
             ('town_wood_siding', '旧木板'), ('weathered_concrete', '风化混凝土'))),
    ('铁皮\n屋顶\n路', (('town_corrugated_rust', '锈铁皮'), ('town_corrugated_blue', '蓝铁皮'), ('roof_tile_grey_south', '灰瓦'), ('roof_tin_red_ns', '红铁皮顶'), ('town_roof_felt', '油毡顶'), ('asphalt_road_up', '沥青'),
                    ('sidewalk_paver_up', '人行道砖'), ('road_gravel_shoulder', '砾石路肩'))),
    ('植物\n和土', (('town_turf', '草皮'), ('town_leaves', '阔叶'), ('town_leaves_pine', '松柏'), ('town_leaves_withered', '枯叶'), ('garden_hedge', '树篱'), ('ivy_0', '常春藤'), ('weeds_0', '杂草'), ('town_soil', '泥地'))),
)
# Small things that may be strong, and the hue one looks for on them.
SMALL = (('drink_machine_red', '红饮料机', 0, 35), ('shop_sign_ramen', '拉面店招', 0, 35), ('traffic_cone', '路锥', 35, 60), ('awning_red', '褪色雨棚', 35, 60), ('price_sign', '加油站价目牌', 60, 100),
         ('blade_sign_pharmacy', '药店竖招', 150, 185), ('blade_sign_cleaning', '洗衣店竖招', 185, 275), ('gantry_sign_blue_0', '蓝色路牌', 185, 275))
# The middle colours of some of the game's own textures (with the plains' green on what is tinted), and which of the tone rules is theirs.
GAME = (('石头', '#7f7f7f', ''), ('橡木板', '#b08e59', ''), ('云杉木板', '#7a5a34', ''), ('红砖', '#9f6555', ''), ('泥土', '#79553a', ''), ('草地', '#526b32', 'grass'), ('橡树叶', '#47671c', 'foliage'), ('水', '#2b519c', 'water'))


def toned(code: str, rule: str) -> str:
    """A colour of the game's as our world tones it (apoc_fx/tone/world.json, dev.apoc.fx.tone.Tone)."""
    rules = json.loads((ASSETS / 'apoc_fx/tone/world.json').read_text(encoding='utf-8'))
    tone = rules['biome'][rule] if rule else next(s['tone'] for s in rules['sprites'] if s['paths'].startswith('(block|'))
    rgb = hexes(code)[0]
    grey = rgb @ (.299, .587, .114)
    return '#' + ''.join(f'{round(float(v) * 255):02x}' for v in np.clip((grey + (rgb - grey) * tone['saturation']) * tone['multiply'], 0, 1))


def strongest(texture: Path, low: float, high: float, share: float = .02) -> str:
    """The middle colour of the strongest part of what has a hue between these."""
    a = np.asarray(Image.open(texture).convert('RGBA'), float) / 255
    lab = to_lab(a[a[..., 3] > .5][:, :3])
    c, hue = np.hypot(lab[:, 1], lab[:, 2]), np.degrees(np.arctan2(lab[:, 2], lab[:, 1])) % 360
    lab, c = (v[(low <= hue) & (hue < high)] for v in (lab, c))
    return colour(*polar(np.median(lab[c >= np.quantile(c, 1 - share)], 0)))


def sheet(out: Path) -> None:
    from .marks import FONT
    size, gap, left, foot = 128, 10, 84, 50
    rows = len(SHOWN) + 2
    im = Image.new('RGB', (left + 8 * (size + gap), rows * (size + foot) + 34), '#1c1c20')
    d = ImageDraw.Draw(im)

    def font(n: int) -> ImageFont.FreeTypeFont:
        out = ImageFont.truetype(FONT, n)
        out.set_variation_by_axes([500])
        return out

    def label(x: int, y: int, name: str, code: str, of=None) -> None:
        light, chroma = (of or polar(to_lab(hexes(code))[0]))[:2]
        d.text((x, y), name, font=font(14), fill='#f0f0ea')
        d.text((x, y + 20), f'{code} L{light:.2f} C{chroma:.3f}'.replace('0.', '.'), font=font(12), fill='#bcbcb6')

    def head(y: int, words: str) -> None:
        d.multiline_text((10, y + 34), words, font=font(17), fill='#f0f0ea', spacing=6)
    y = 10
    for words, some in SHOWN:
        head(y, words)
        for i, (name, called) in enumerate(some):
            x, t = left + i * (size + gap), TEXTURES / f'{name}.png'
            piece = Image.open(t).convert('RGBA').crop((0, 0, 64, 64))
            ground = Image.new('RGBA', piece.size, '#46465a')
            ground.alpha_composite(piece)
            im.paste(ground.resize((size, size), Image.NEAREST).convert('RGB'), (x, y))
            label(x, y + size + 2, called, *measured(t))
        y += size + foot
    head(y, '小件\n最艳处')
    for i, (name, called, *hues) in enumerate(SMALL):
        x, code = left + i * (size + gap), strongest(TEXTURES / f'{name}.png', *hues)
        d.rectangle((x, y, x + size - 1, y + size - 1), fill=code)
        label(x, y + size + 2, called, code)
    y += size + foot
    head(y, '原版\n左：原样\n右：调后')
    for i, (called, code, rule) in enumerate(GAME):
        x, after = left + i * (size + gap), toned(code, rule)
        d.rectangle((x, y, x + size // 2 - 1, y + size - 1), fill=code)
        d.rectangle((x + size // 2, y, x + size - 1, y + size - 1), fill=after)
        label(x, y + size + 2, f'{called} {code} →', after)
    d.text((10, im.height - 28), '色号是整张贴图的中位色；“小件”一行是那种颜色里最艳的 2%，只在这么小的东西上用；L 明度，C 彩度（Oklab）。2026-12-24 的成品。', font=font(13), fill='#bcbcb6')
    out.parent.mkdir(parents=True, exist_ok=True)
    im.save(out, optimize=True)
    print(f'{out}: {im.width} x {im.height}, {out.stat().st_size // 1024} KB')


def main() -> int:
    p = argparse.ArgumentParser(prog='python -m apoc_art.belongs', description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('use', nargs='?', choices=USES, help='what the colours are for')
    p.add_argument('colours', nargs='*', help='"#rrggbb", or without the #')
    p.add_argument('--texture', nargs='+', metavar='NAME', help='finished textures of apoc-facility, * for any letters')
    p.add_argument('--like', choices=[k for k, _, _ in KINDS], metavar='KIND', help='with --texture: the kind to compare with, for one whose name no kind knows, or the wrong one (a kind of two words in quotes)')
    p.add_argument('--kinds', action='store_true', help='the kinds of texture and their ranges')
    p.add_argument('--sheet', type=Path, metavar='OUT', help='draw the palette')
    a = p.parse_args()
    if a.use and not a.colours or not (a.use or a.texture or a.kinds or a.sheet):
        p.error('give a use and colours, or --texture, --kinds, --sheet')
    outside = 0
    for code in a.colours:
        if not re.fullmatch('#?[0-9a-fA-F]{6}', code):
            p.error(f'{code} is no colour: "#rrggbb"')
        code = '#' + code.lstrip('#').lower()
        (light, chroma, hue), wrong, near = judged(a.use, code)
        outside += bool(wrong)
        low, high = MOST.get(a.use, (0, 1))
        edge = '' if low <= round(light, 2) <= high else f', but {"darker" if light < low else "lighter"} than most of ours, L {low} to {high}'
        print(f'{code}  L {light:.2f}  C {chroma:.3f}  hue {hue:3.0f}  ' + (f'outside: {"; ".join(wrong)}  -> {near}' if wrong else f'belongs{edge}'))
    if a.texture:
        compare(named(a.texture), a.like)
    if a.kinds:
        kinds()
    if a.sheet:
        sheet(a.sheet)
    return min(1, outside)


if __name__ == '__main__':
    sys.exit(main())
