"""Build Clockwell from editable sources; keep all generated files under build/."""

import argparse
import json
import os
import re
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
OUT = HERE / "build"
SCENE = OUT / "scene/town.json"


def run(*args):
    subprocess.run(args, cwd=OUT, check=True)


def generate(script):
    run(sys.executable, "-B", HERE / "src" / script)


def gson():
    if jar := os.getenv("CLOCKWELL_GSON"):
        if Path(jar).is_file():
            return Path(jar).resolve()
        raise SystemExit("CLOCKWELL_GSON must point to a Gson jar")
    gradle = Path(os.getenv("GRADLE_USER_HOME", Path.home() / ".gradle"))
    cache = gradle / "caches/modules-2/files-2.1/com.google.code.gson/gson"
    jars = [
        p
        for p in cache.glob("2.*/*/gson-*.jar")
        if re.fullmatch(r"gson-2\.\d+(?:\.\d+)?\.jar", p.name) and int(p.parents[1].name.split(".")[1]) >= 10
    ]
    if not jars:
        raise SystemExit("Run gradlew build or set CLOCKWELL_GSON to a local Gson jar")
    return max(jars, key=lambda p: tuple(map(int, p.parents[1].name.split(".")))).resolve()


def check():
    job = json.loads(SCENE.read_text(encoding="utf8"))
    shots = {s["id"]: s for s in job["shots"]}
    if (
        not {"row", "dusk"} <= shots.keys()
        or len(shots) != len(job["shots"])
        or any(not re.fullmatch(r"[\w-]+", n) for n in shots)
    ):
        raise ValueError("Missing, duplicate or unsafe camera IDs")
    for key in ("eye", "look", "fov", "width", "height"):
        if shots["row"][key] != shots["dusk"][key]:
            raise ValueError(f"Day and dusk need matching {key}")
    palette = json.loads((OUT / "guide/palette.json").read_text(encoding="utf8"))
    for name in palette:
        if not (OUT / "guide/textures" / (name + ".png")).is_file():
            raise FileNotFoundError(name)
    meshes = 0
    for item in job["scene"]:
        if "mesh" not in item:
            continue
        mesh = json.loads((OUT / item["mesh"]).read_text(encoding="utf8"))
        image = Path(mesh["file"])
        if image.stem not in palette or not (OUT / image).is_file() or not mesh["quads"]:
            raise ValueError(f"Invalid mesh or texture: {item['mesh']}")
        meshes += 1
    print(f"{len(shots)} cameras, {meshes} meshes, {len(palette)} swatches", flush=True)
    return job


def render(job, names, sample):
    known = [s["id"] for s in job["shots"]]
    if invalid := set(names) - set(known):
        raise SystemExit(f"Unknown view {sorted(invalid)}. Available: {', '.join(known)}")
    job["shots"] = [s for s in job["shots"] if not names or s["id"] in names]
    for shot in job["shots"]:
        if sample:
            shot.update(width=1110, height=716, ss=1, out=f"sample/{shot['id']}.png")
    (OUT / "scene/render.json").write_text(json.dumps(job), encoding="utf8")
    classes = OUT / "classes"
    classes.mkdir(exist_ok=True)
    jar = gson()
    run(
        "javac",
        "-encoding",
        "UTF-8",
        "-cp",
        jar,
        "-d",
        classes,
        HERE.parent / "Preview.java",
        HERE.parent / "Openings.java",
        HERE / "Clockwell.java",
    )
    assets = ROOT / "apoc-facility/src/main/resources"
    game = os.getenv("CLOCKWELL_GAME")
    if game and not Path(game).is_file():
        raise SystemExit("CLOCKWELL_GAME must point to the local 1.21.1 client jar")
    run(
        "java",
        "-Djava.awt.headless=true",
        "-Dfile.encoding=UTF-8",
        "-Xmx4g",
        "-cp",
        os.pathsep.join(map(str, [classes, jar])),
        "Clockwell",
        assets,
        *([Path(game).resolve()] if game else []),
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["scene", "check", "list", "render", "sample", "guide", "all"])
    parser.add_argument("views", nargs="*")
    args = parser.parse_args()
    if args.views and args.action not in {"render", "sample"}:
        parser.error("View names only apply to render and sample")
    OUT.mkdir(exist_ok=True)
    if args.action in {"all", "scene"} or not SCENE.is_file():
        generate("materials.py")
        generate("town.py")
    job = check()
    if args.action == "list":
        print(" ".join(s["id"] for s in job["shots"]))
    if args.action in {"render", "sample", "all"}:
        render(job, [] if args.action == "all" else args.views or ["row"], args.action == "sample")
    if args.action in {"guide", "all"}:
        missing = [s["id"] for s in job["shots"] if not (OUT / s["out"]).is_file()]
        if missing:
            raise SystemExit("Missing full-size images. Run: python build.py render " + " ".join(missing))
        run("node", HERE / "src/index.cjs")
        generate("pack.py")


if __name__ == "__main__":
    main()
