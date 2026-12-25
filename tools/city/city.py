"""The towns' generator. See README.md.

  python -X utf8 tools/city/city.py look shop_pair_1      check one place and draw it (also: shop_pair, all its variants)
  python -X utf8 tools/city/city.py district [seed] [--town market_core] [--with shop_pair_1 [--on main]]     draw a made-up piece of town, those places in it
  python -X utf8 tools/city/city.py roads [minor|main|alley|highway|front|other][/shape]   draw all versions of a road
  python -X utf8 tools/city/city.py measure shop_pair_1   its size, openings, blank walls, signs, finds, furniture beside what is usual (also: all, streets, shots <png ...>)
  python -X utf8 tools/city/city.py build                 check everything and write the data
  python -X utf8 tools/city/city.py check                 the same without writing
"""
import argparse, importlib, os, pkgutil, sys, tempfile, traceback

sys.dont_write_bytecode = True          # no __pycache__ among the places
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kits import flank  # noqa: E402
from lib import blocks as B, check, export, picture  # noqa: E402
from streets import frontage  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
SHOTS = os.environ.get("CITY_SHOTS", os.path.join(tempfile.gettempdir(), "apoc-city")).replace("\\", "/")


def modules():
    return sorted(m.name for m in pkgutil.iter_modules([f"{HERE}/places"]) if not m.name.startswith("_"))


def load(name):
    """The places of one file, with the weights the file gives shared out among them."""
    if name.split("_")[0] not in frontage.KINDS: raise ValueError(f"places/{name}.py: the name of a file begins with one of {', '.join(frontage.KINDS)} (see README.md)")
    m = importlib.import_module("places." + name)
    out = list(m.places())
    for p in out:
        p.done(); flank.dress(p)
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
    print(f"{len(good)} places go in; {bad + worse} errors")
    if not args.dry:
        new, gone, all_ = pack.write()
        print(f"{all_} files: {new} written, {gone} removed")
    return bad + worse


def measure(args):
    """Numbers beside what is usual. It fails nothing: a place may have its reasons."""
    try: from lib import measure as M
    except ModuleNotFoundError as e:
        if e.name not in ("numpy", "PIL"): raise
        raise SystemExit("`measure` alone wants numpy and Pillow, which the environment of tools/art has: uv run --project tools/art python -X utf8 tools/city/city.py measure ...")
    import town
    what = args.what[0]
    if what == "shots": rows = M.of_shots(args.what[1:])
    elif what == "streets": rows = M.of_streets([args.town] if args.town else list(town.BELTS), args.many, everything_quietly())
    elif what == "all": rows = M.of_all(everything_quietly())
    else: rows = M.of_places([p for name in args.what for p in find(name)])
    for row in rows: M.table(*row)


def main():
    a = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = a.add_subparsers(dest="do", required=True)
    s = sub.add_parser("look"); s.add_argument("name"); s.add_argument("--no-pictures", action="store_true")
    s.add_argument("--from", dest="eye", help="x,y,z to look from"); s.add_argument("--to", dest="to", help="x,y,z to look at"); s.add_argument("--fov", type=float, default=75)
    s.add_argument("--only", help="which of the usual pictures: front, street, air, back, floors, rooms"); s.set_defaults(run=look)
    s = sub.add_parser("district"); s.add_argument("seed", nargs="?", type=int, default=1); s.add_argument("--town", default="market"); s.add_argument("--from", dest="eye"); s.add_argument("--to", dest="to")
    s.add_argument("--with", dest="with_", help="places (or all of a file) that are to stand in it, with commas between"); s.add_argument("--on", choices=("main", "minor", "alley"), help="the kind of road those are to stand on")
    s.add_argument("--no-pictures", action="store_true", help="only say where each stands (without --with: all of them)"); s.add_argument("--fov", type=float, default=75); s.set_defaults(run=lambda x: picture.district(x, everything_quietly(), SHOTS))
    s = sub.add_parser("roads"); s.add_argument("kind", nargs="?", default="minor"); s.set_defaults(run=lambda x: picture.roads(x.kind, SHOTS))
    s = sub.add_parser("measure"); s.add_argument("what", nargs="+", help="places (or all of a file), `all`, `streets`, or `shots` and pictures of the game")
    s.add_argument("--town", help="of streets: one belt only"); s.add_argument("--many", type=int, default=3, help="of streets: how many districts of a belt"); s.set_defaults(run=measure)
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
