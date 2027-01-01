"""Builds the first stretch of the prologue's street, from the overturned lorry to the fallen footbridge. From the repository's root:

    uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py                      writes structure/prologue/street_sample.nbt
    uv run --no-project --python 3.14 python -B -X utf8 apoc-instance/tools/street/build.py --look [plan,6_street]   draws it (all of look.SHOTS if none is named), writes nothing
"""
import argparse
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check  # noqa: E402
import layout  # noqa: E402
import look  # noqa: E402
import walk  # noqa: E402

OUT = Path(__file__).resolve().parents[2] / "src/main/resources/data/apoc_instance/structure/prologue/street_sample.nbt"

if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("--look", nargs="?", const="all")
    a.add_argument("--clear", action="store_true", help="without fog")
    a.add_argument("--shots", action="store_true", help="tells StreetScenes and PrologueScenes (-PinstanceScenes=street, prologue) where to stand and to go: run/with/street_*.json")
    a.add_argument("--anyway", action="store_true", help="writes it with its errors, to look at it")
    args = a.parse_args()
    t = time.time()
    b = layout.build()
    print(f"built in {time.time() - t:.1f} s")
    if args.shots:
        b.auto_connect_blocks()
        look.tell(OUT.parents[7] / "run/with/street_shots.json")
        walk.tell(b, OUT.parents[7] / "run/with/street_walk.json")
    elif args.look:
        b.auto_connect_blocks()
        want = list(look.SHOTS) if args.look == "all" else args.look.split(",")
        shots = [look.plan() if w == "plan" else look.air() if w == "air" else look.eye(w, *look.SHOTS[w], **({"fog": [90, 400]} if args.clear else {})) for w in want]
        print("\n".join(look.draw(b, shots)))
    else:
        bad, _ = check.check(b)
        print(f"checked after {time.time() - t:.1f} s")
        if bad:
            print(f"{len(bad)} errors:\n  " + "\n  ".join(bad))
        if not bad or args.anyway:
            for at, (name, _, _) in b.cells.items():                      # it is put up in nothing: the air need not be said
                if name == "minecraft:air":
                    b.cells[at] = ("minecraft:structure_void", {}, None)
            b.write_nbt(OUT)
        sys.exit(bool(bad) and not args.anyway)
