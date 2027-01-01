"""What shader packs read (stuff.py) of the blocks that no kit draws: the ark's, the workbenches, small things in pixel art. They
get a specular map from what their names say they are made of, glow where a model lights them from within, and a normal map
where a whole face is drawn with dark joints: those are grooves. {@code python -m apoc_art.shader_maps}. The kits write the maps of
their own blocks as they draw them."""
from __future__ import annotations

import json
import re
from pathlib import Path

import numpy as np
from PIL import Image

from .few import save
from .stuff import STUFFS, maps, relief, specular
from .surface import step, to_lab

ROOT = Path(__file__).resolve().parents[3]
# The first that its path below textures/block fits.
OTHERS = (
    (r'container/file_cabinet.*|.*hazard.*', 'paint'), (r'container/(large_crate|wreckage/plank).*|loot_container.*', 'wood'), (r'container/egg_sac.*', 'damp'),
    (r'container/suitcase.*', 'leather'), (r'container/wreckage.*', 'rust'), (r'container/safe/knob', 'chrome'),
    (r'collectible/(gold|gilded|brass|chrome|silver).*(?<!glass)', 'brass'), (r'.*_live(_glow)?', 'enamel'), (r'.*(glass|skylight|window).*', 'glass'), (r'.*(graphite|lever|stake|mount|landing_pod|bench_steel|steel_|wire|mast).*', 'iron'),
    (r'.*(ivory|pillar|arch|railing|porcelain|maneki).*', 'enamel'), (r'.*(stone|tiles|rune).*', 'tile'), (r'.*(oak|maple|wooden|plank|table|desk|cabinet|floor|rail|cornice|cabin_wall).*', 'wood'),
    (r'.*(noren|chochin|bed|linen|sack).*', 'cloth'), (r'.*(membrane|nest|flesh).*', 'damp'), (r'.*blood.*', 'oil'), (r'.*(claymore|charge|chemlight|flare).*', 'plastic'), (r'.*', 'paint'),
)
# In apoc_facility, where the kits draw all else.
STRANGERS = r'(?!auto_turret|ordnance_rack|ark_aa_turret)(ark_|ordnance_|blood_decal|grenade_launcher|machine_gun|mast_|mortar|recoilless|rifle_|shoulder|autocannon|wire_mesh_fence_live|.*_mount|.*_gun).*'
# Drawn on, not cut in; and what light goes through.
SMOOTH = r'.*(star|sprout|leaf|twilight|glass|skylight|port|glow|lit|light|lamp|beacon|particle|decal|noren|wire|flare|charge|membrane|surface|hazard|compass|rune|railing|chochin|lever|dice|spinner|orb|pen|plate_45|barrel|cradle|claymore|knob|handle).*'
BRIGHT = 10                                 # faces lit from within by so much are lamps


def lamps() -> dict[str, list[tuple[float, float, float, float]]]:
    """Which parts of which textures (ns:block/x; in sixteenths of it) the models light from within."""
    out: dict[str, set] = {}
    for file in sorted(ROOT.glob('apoc-*/src/main/resources/assets/*/models/**/*.json')):
        text = file.read_text(encoding='utf-8')
        if '"block_light"' not in text and '"light"' not in text:
            continue
        model = json.loads(text)
        names = model.get('textures', {})

        def of(t: str) -> str:
            while t.startswith('#') and t[1:] in names:
                t = names[t[1:]]
            return t
        light = lambda d: max(d.get('light', 0), (d.get('neoforge_data') or {}).get('block_light', 0))

        def walk(v, lit: int) -> None:
            if isinstance(v, list):
                for x in v:
                    walk(x, lit)
            elif isinstance(v, dict):
                lit = max(lit, light(v))
                if isinstance(v.get('texture'), str) and lit >= BRIGHT:
                    p = v.get('points')
                    uv = v.get('uv', [0, 0, 16, 16]) if p is None else [f(q[i] for q in p) for f in (min, max) for i in (3, 4)]
                    out.setdefault(of(v['texture']), set()).add((min(uv[0], uv[2]), min(uv[1], uv[3]), max(uv[0], uv[2]), max(uv[1], uv[3])))
                for x in v.values():
                    walk(x, lit)
        for key in ('elements', 'quads', 'parts'):
            walk(model.get(key, []), 0)
    return {k: sorted(v) for k, v in out.items()}


def specular_of(png: Path, lit: list[tuple[float, float, float, float]]) -> Image.Image:
    a = np.asarray(Image.open(png).convert('RGBA'), float) / 255
    h, w = a.shape[:2]
    stuff = np.empty((h, w, 5))
    name = png.with_suffix('').as_posix().partition('/textures/block/')[2]
    stuff[:] = STUFFS[next(of for like, of in OTHERS if re.fullmatch(like, name))]
    if lit:
        high = min(h, w)                                                # of a film each frame is lit alike
        y, x = (np.arange(h) % high + .5) * 16 / high, (np.arange(w) + .5) * 16 / w
        on = np.any([(y[:, None] > v0) & (y[:, None] < v1) & (x > u0) & (x < u1) for u0, v0, u1, v1 in lit], 0) & (a[..., 3] > .02)
        if on.any():
            light = to_lab(a[..., :3])[..., 0]
            most = max(.35, float(np.quantile(light[on], .98)))
            stuff[..., 4] = on * .5 * step(light, .5 * most, .85 * most)
    out = specular(stuff)
    out[a[..., 3] < .02] = (0, 10, 0, 255)
    return Image.fromarray(out, 'RGBA')


def normal_of(png: Path) -> Image.Image | None:
    """Its joints as grooves; None for what is flat: a sheet of small parts, or what the lines are only drawn on."""
    im = Image.open(png).convert('RGBA')
    w, h = im.size
    if w > 32 or re.fullmatch(SMOOTH, png.stem):
        return None
    a = np.asarray(im, float) / 255
    out = []
    for y in range(0, h, w):                                            # a film's frames, one by one
        one = a[y:y + w]
        light = to_lab(one[..., :3])[..., 0]
        light = np.where(one[..., 3] > .02, light, np.median(light))
        high = np.clip(relief(np.zeros_like(light), light, wrap=True), -1, 0) / 2
        out.append(np.asarray(maps(high, np.zeros(light.shape + (5,)), None, one[..., 3], w / 16, wrap=True)[0]))
    out = np.concatenate(out)
    return Image.fromarray(out, 'RGBA') if (out[..., :2] // 2 != 64 - 1).any() and (np.ptp(out[..., :2], axis=(0, 1)) > 2).any() else None


def main() -> None:
    from .ordnance_models import PLACED

    n, cut, lit = 0, 0, lamps()
    for png in sorted(ROOT.glob('apoc-*/src/main/resources/assets/*/textures/block/**/*.png')):
        ns = png.as_posix().partition('/assets/')[2].partition('/')[0]
        if re.search(r'_[ns]$', png.stem):
            continue
        if ns == 'apoc_ark' and png.stem.startswith(('bridge_', 'drive_', 'suite_', 'bath_', 'home_', 'workshop_')):
            continue  # Bridge kit maps are generated alongside their geometry.
        if ns == 'apoc_gear' and png.stem in PLACED:
            continue  # Ordnance also writes both maps from its actual materials.
        if ns == 'apoc_facility' and not re.fullmatch(STRANGERS, png.stem):
            if not png.with_name(f'{png.stem}_n.png').exists():
                raise SystemExit(f'{png.stem}: no kit gave it maps, and it is none of STRANGERS')
            continue
        to, high = png.with_name(f'{png.stem}_s.png'), png.with_name(f'{png.stem}_n.png')
        moves = png.with_name(png.name + '.mcmeta')
        normal = normal_of(png)
        if normal:
            save(normal, high)
            cut += 1
            if moves.exists():
                high.with_name(high.name + '.mcmeta').write_bytes(moves.read_bytes())
        else:
            high.unlink(missing_ok=True)
            high.with_name(high.name + '.mcmeta').unlink(missing_ok=True)
        save(specular_of(png, lit.get(f"{ns}:block/{png.with_suffix('').as_posix().partition('/textures/block/')[2]}", [])), to)
        if moves.exists():
            to.with_name(to.name + '.mcmeta').write_bytes(moves.read_bytes())
        n += 1
    print(n, 'specular maps by name,', cut, 'of them with grooves')


if __name__ == '__main__':
    main()
