"""apoc-art: draws apoc's art in code.

    uv run --project tools/art apoc-art samples            # sample sheets and raw textures -> docs/art/samples
    uv run --project tools/art apoc-art packs <dir>        # preview resource packs A, B, C -> <dir>/apoc-art-<v>
    uv run --project tools/art apoc-art scenes <jars...>   # set up tools/art/scenes/run: mods, packs, options
    uv run --project tools/art apoc-art ingame             # screenshots -> docs/art/samples/ingame
    uv run --project tools/art apoc-art export [modules]   # the chosen art -> apoc-<module>/src/main/resources/assets
    uv run --project tools/art apoc-art optics-sheet <dir> # apoc-optics' gear, its icons and how it is worn -> <dir>
    uv run --project tools/art apoc-art drowned-sheet <jpg> # the infected of the water, how they stand and what they do -> <jpg>

Run from the repository root. Deterministic: the same code writes the same bytes on every run.
"""
from __future__ import annotations

import argparse
import shutil
import sys
from pathlib import Path

from . import export, drowned_sheet, icons, infected, ingame, loot, optics_sheet, pack, pod, sheet, trade

ROOT = Path(__file__).resolve().parents[3]
SAMPLES = ROOT / 'docs/art/samples'
SCENES_RUN = ROOT / 'tools/art/scenes/run'

# The harness's client options: GUI scale 3, no sound, no pausing when the window is not in front.
OPTIONS = '''onboardAccessibility:false
guiScale:3
pauseOnLostFocus:false
renderDistance:8
simulationDistance:8
soundCategory_master:0.0
tutorialStep:none
joinedFirstServer:true
skipMultiplayerWarning:true
'''

TITLES = {
    'infected': '感染体皮肤 · apoc-mobs',
    'loot_container': '搜刮箱 · apoc-raid',
    'landing_pod': '降落舱 · apoc-ark',
    'medical_icons': '医疗物品图标 · apoc-medical',
    'body_hud': '身体状态 HUD · apoc-medical',
    'trade_icons': '交易点图标 · apoc-trade',
    'palette': '调色板',
}


def samples(out: Path) -> None:
    out.mkdir(parents=True, exist_ok=True)
    sheet.overview().convert('RGB').save(out / 'overview.png', optimize=True)
    print('wrote overview.png')
    for name, title in TITLES.items():
        sheet.single(name, title).convert('RGB').save(out / f'{name}.png', optimize=True)
        print(f'wrote {name}.png')
    raw = out / 'textures'
    for look in infected.LOOKS:
        d = raw / 'infected' / look.key
        infected.shambler(look).save(d / 'shambler.png')
        infected.runner(look).save(d / 'runner.png')
        infected.glow(look).save(d / 'glow.png')
    for v, _ in loot.VERSIONS:
        for n, c in loot.textures(v).items():
            c.save(raw / 'loot_container' / v / f'{n}.png')
    for v, _ in pod.VERSIONS:
        model, tex, _ = pod.build(v)
        for n, c in tex.items():
            c.save(raw / 'landing_pod' / v / f'{n}.png')
    for v, pal in icons.MEDICAL.items():
        for name, _, draw in icons.MEDICAL_ITEMS:
            draw(pal).save(raw / 'medical_icons' / v / f'{name}.png')
        icons.pill_bottle(pal).save(raw / 'medical_icons' / v / 'painkiller_bottle.png')
    for v, _ in trade.VERSIONS:
        for name, _ in trade.ICONS:
            trade.icon(v, name).save(raw / 'trade_icons' / v / f'{name}.png')
    print('wrote textures/')


def main(argv=None) -> int:
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    p = argparse.ArgumentParser(prog='apoc-art')
    sub = p.add_subparsers(dest='cmd', required=True)
    s = sub.add_parser('samples', help='sample sheets and raw textures')
    s.add_argument('out', nargs='?', type=Path, default=SAMPLES)
    k = sub.add_parser('packs', help='preview resource packs for the in-game harness')
    k.add_argument('out', type=Path)
    sc = sub.add_parser('scenes', help='set up the harness run directory: mod jars, sample packs, options')
    sc.add_argument('jars', nargs='+', type=Path, help='mod jars to load (apoc-mobs, apoc-raid, apoc-ark, apoc-medical)')
    sc.add_argument('--no-packs', action='store_true', help='no sample packs: photograph the art the jars ship')
    sc.add_argument('--seed', type=Path, help='a folder whose mods/, shaderpacks/ and config/ are copied into the run '
                                              '(Sodium, Iris and a shader pack, say)')
    ex = sub.add_parser('export', help="write the chosen art into the mods' assets")
    ex.add_argument('modules', nargs='*', help=f'any of {", ".join(export.modules())}; default: all')
    ig = sub.add_parser('ingame', help='screenshots from the harness -> comparison strips')
    ig.add_argument('shots', nargs='?', type=Path, default=SCENES_RUN / 'screenshots')
    ig.add_argument('out', nargs='?', type=Path, default=SAMPLES / 'ingame')
    op = sub.add_parser('optics-sheet', help="pictures of apoc-optics' gear: icons, on a head, in a hand")
    op.add_argument('out', type=Path)
    dr = sub.add_parser('drowned-sheet', help='a picture of the infected of the water: each kind, its pose, its looks')
    dr.add_argument('out', type=Path)
    args = p.parse_args(argv)
    if args.cmd == 'samples':
        samples(args.out)
    elif args.cmd == 'scenes':
        mods = SCENES_RUN / 'mods'
        if mods.exists():
            shutil.rmtree(mods)
        mods.mkdir(parents=True)
        for j in args.jars:
            shutil.copy2(j, mods / j.name)
            print(f'mod {j.name}')
        for d in ('shaderpacks', 'config'):
            if (SCENES_RUN / d).exists():
                shutil.rmtree(SCENES_RUN / d)
        if args.seed:
            for j in sorted((args.seed / 'mods').glob('*.jar')):
                shutil.copy2(j, mods / j.name)
                print(f'mod {j.name} (seed)')
            for d in ('shaderpacks', 'config'):
                if (args.seed / d).is_dir():
                    shutil.copytree(args.seed / d, SCENES_RUN / d)
                    print(f'{d}/ (seed)')
        packs = SCENES_RUN / 'resourcepacks'
        for v in 'ABC':
            d = packs / f'apoc-art-{v}'
            if d.exists():
                shutil.rmtree(d)
            if not args.no_packs:
                pack.build(v, d)
                print(f'pack {d.name}')
        options = SCENES_RUN / 'options.txt'
        if not options.exists():
            options.write_text(OPTIONS, encoding='utf-8')
        shots = SCENES_RUN / 'screenshots'
        if shots.exists():
            shutil.rmtree(shots)
    elif args.cmd == 'ingame':
        ingame.build(args.shots, args.out)
    elif args.cmd == 'optics-sheet':
        for f in optics_sheet.write(args.out):
            print(f'wrote {f}')
    elif args.cmd == 'drowned-sheet':
        print(f'wrote {drowned_sheet.write(args.out)}')
    elif args.cmd == 'export':
        unknown = set(args.modules) - set(export.modules())
        if unknown:
            p.error(f'no export for {", ".join(sorted(unknown))}')
        for m in args.modules or export.modules():
            for f in export.run(ROOT, m):
                print(f'wrote {f.relative_to(ROOT).as_posix()}')
    else:
        for v in 'ABC':
            root = pack.build(v, args.out / f'apoc-art-{v}')
            print(f'wrote {root}')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
