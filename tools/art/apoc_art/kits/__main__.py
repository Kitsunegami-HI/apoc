"""python -m apoc_art.kits <family> [functions or ids] [--look DIR]: draws a family's blocks into apoc-facility's assets, and says
who borrows from its file."""
from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

from PIL import Image

from . import borrowed, families, family, run

ROOT = Path(__file__).resolve().parents[4]
BASH = shutil.which('bash', path='C:/Program Files/Git/bin') or 'bash'


def look(shows: list[dict], out: Path) -> None:
    """Pictures of the blocks as they stand (a row, a wall, the whole vehicle), from the front, from behind, and small."""
    out.mkdir(parents=True, exist_ok=True)
    for n in range(0, len(shows), 24):
        part = shows[n:n + 24]
        for side, yaw in (('front', 30), ('back', 220)):
            path = out / f'{side}{n // 24 or ""}.json'
            path.write_text(json.dumps({'sets': part, 'cell': 300, 'cols': min(6, max(3, len(part))), 'yaw': yaw, 'pitch': 20, 'out': path.with_suffix('.png').as_posix()}), encoding='utf-8')
            done = subprocess.run([BASH, (ROOT / 'tools/preview/preview.sh').as_posix(), path.as_posix()], check=False, env={**os.environ, 'PREVIEW_MEM': '1200m'})
            if side == 'front' and not done.returncode:                 # as in a slot: 48 pixels to a block's picture
                with Image.open(path.with_suffix('.png')) as im:
                    im.resize((im.width * 48 // 300, im.height * 48 // 300), Image.LANCZOS).save(out / f'small{n // 24 or ""}.png')


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('family', choices=families())
    p.add_argument('only', nargs='*', help='some of its functions, or of the ids they make; all of them if none is named')
    p.add_argument('--look', type=Path, metavar='DIR', help='also pictures: front.png, back.png, and small.png with 48 pixels to each')
    a = p.parse_args()
    known = {n for fn, f in family(a.family).items() for n in (fn, *f.makes)} if a.only else set()
    if strange := [n for n in a.only if n not in known]:
        p.error(f'{a.family}.py draws no {", ".join(strange)}')
    bad, shows = 0, []
    for name, _, said, seen in run(ROOT, a.family, a.only):
        print(f'{name}: {said}')
        bad += said.startswith('FAILED')
        shows += seen
    for other, by in borrowed().items():
        if a.family in by:
            print(f'{other}.py borrows {", ".join(dict.fromkeys(by[a.family]))}: draw it again too if you changed what stands behind that')
    if a.look and shows:
        look(shows, a.look)
    return bad


if __name__ == '__main__':
    sys.exit(main())
