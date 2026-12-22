"""python -m apoc_art.kits <family> [functions or ids] [--look DIR]: draws a family's blocks into apoc-facility's assets."""
from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

from . import families, run

ROOT = Path(__file__).resolve().parents[4]
BASH = shutil.which('bash', path='C:/Program Files/Git/bin') or 'bash'


def look(shows: list[dict], out: Path) -> None:
    """Pictures of the blocks as they stand (a row, a wall, the whole vehicle), from the front and from behind."""
    out.mkdir(parents=True, exist_ok=True)
    for n in range(0, len(shows), 24):
        part = shows[n:n + 24]
        for side, yaw in (('front', 30), ('back', 220)):
            path = out / f'{side}{n // 24 or ""}.json'
            path.write_text(json.dumps({'sets': part, 'cell': 300, 'cols': min(6, max(3, len(part))), 'yaw': yaw, 'pitch': 20, 'out': path.with_suffix('.png').as_posix()}), encoding='utf-8')
            subprocess.run([BASH, (ROOT / 'tools/preview/preview.sh').as_posix(), path.as_posix()], check=False, env={**os.environ, 'PREVIEW_MEM': '1200m'})


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('family', choices=families())
    p.add_argument('only', nargs='*')
    p.add_argument('--look', type=Path)
    a = p.parse_args()
    bad, shows = 0, []
    for name, _, said, seen in run(ROOT, a.family, a.only):
        print(f'{name}: {said}')
        bad += said.startswith('FAILED')
        shows += seen
    if a.look and shows:
        look(shows, a.look)
    return bad


if __name__ == '__main__':
    sys.exit(main())
