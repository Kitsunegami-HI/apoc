"""The towns' generator. See README.md.

  python -X utf8 tools/city/city.py look shop_pair_1      check one place and draw it (also: shop_pair, all its variants)
  python -X utf8 tools/city/city.py district [seed] [--town market_core]     draw a made-up piece of town
  python -X utf8 tools/city/city.py roads [minor|main|alley|highway|front|other][/shape]   draw all versions of a road
  python -X utf8 tools/city/city.py build                 check everything and write the data
  python -X utf8 tools/city/city.py check                 the same without writing
"""
import argparse, importlib, os, pkgutil, sys, tempfile, traceback

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kits import flank  # noqa: E402
from lib import blocks as B, check, export, picture  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
SHOTS = os.environ.get("CITY_SHOTS", os.path.join(tempfile.gettempdir(), "apoc-city")).replace("\\", "/")


def modules():
    return sorted(m.name for m in pkgutil.iter_modules([f"{HERE}/places"]) if not m.name.startswith("_"))


def load(name):
    """The places of one file, with the weights the file gives shared out among them."""
    m = importlib.import_module("places." + name)
    out = list(m.places())
    for p in out:
        flank.dress(p)
        if name.startswith(flank.SHOPS): flank.signs(p)
        p.group = name
        p.wild = getattr(m, "SCATTERED", {}).get(p.id, 0)
        if not p.towns: p.towns = {k: v / len(out) for k, v in getattr(m, "TOWNS", {}).items()}
    return out


def find(name):
    """A place by its name, or all of a file."""
    for m in modules():
        if name == m: return load(m)
    for m in sorted(modules(), key=len, reverse=True):
        if name.startswith(m):
            got = [p for p in load(m) if p.id == name]
            if got: return got
    raise SystemExit(f"no place {name}: there are {', '.join(modules())}")


def look(args):
    from concurrent.futures import ThreadPoolExecutor
    from streets import roads
    bad, places = 0, find(args.name)
    for p in places:
        r = check.place(p)
        print("\n".join(r.lines())); bad += len(r.errors)
    if not args.no_pictures:
        with ThreadPoolExecutor(3) as pool:
            for got in pool.map(lambda p: picture.of_place(p, roads, f"{SHOTS}/{p.id}", args), places): print("".join(f"  {f}\n" for f in got), end="")
    return bad


def everything():
    """All places that pass, and the reports of all."""
    good, bad = [], 0
    for m in modules():
        try: ps = load(m)
        except Exception:
            traceback.print_exc(); print(f"places/{m}.py does not run: left out"); bad += 1; continue
        for p in ps:
            r = check.place(p)
            print("\n".join(r.lines()))
            if r.errors: bad += len(r.errors); print(f"  {p.id} is left out")
            else: good.append(p)
    return good, bad


def build(args):
    import town
    good, bad = everything()
    pack, worse = town.pack(good)
    if not args.dry:
        new, gone, all_ = pack.write()
        print(f"{all_} files: {new} written, {gone} removed")
    return bad + worse


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = a.add_subparsers(dest="do", required=True)
    s = sub.add_parser("look"); s.add_argument("name"); s.add_argument("--no-pictures", action="store_true")
    s.add_argument("--from", dest="eye", help="x,y,z to look from"); s.add_argument("--to", dest="to", help="x,y,z to look at"); s.add_argument("--fov", type=float, default=75)
    s.add_argument("--only", help="which of the usual pictures: front, street, air, back, floors, rooms"); s.set_defaults(run=look)
    s = sub.add_parser("district"); s.add_argument("seed", nargs="?", type=int, default=1); s.add_argument("--town", default="market"); s.add_argument("--from", dest="eye"); s.add_argument("--to", dest="to")
    s.add_argument("--fov", type=float, default=75); s.set_defaults(run=lambda x: picture.district(x, everything_quietly(), SHOTS))
    s = sub.add_parser("roads"); s.add_argument("kind", nargs="?", default="minor"); s.set_defaults(run=lambda x: picture.roads(x.kind, SHOTS))
    for n in ("build", "check"): s = sub.add_parser(n); s.set_defaults(run=build, dry=n == "check")
    args = a.parse_args()
    sys.exit(1 if args.run(args) else 0)


def everything_quietly():
    out = []
    for m in modules():
        try: out += load(m)
        except Exception as e: print(f"places/{m}.py does not run: {e}")
    return out


if __name__ == "__main__":
    main()
