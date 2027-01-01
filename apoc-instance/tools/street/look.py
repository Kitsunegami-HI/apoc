"""Pictures and numbers of the scene without the game: tools/preview draws it, tools/city/lib/measure counts it."""
from __future__ import annotations

import json
import os
import subprocess
import tempfile
from pathlib import Path

from scene import ROOT, B, VOID, AIR

OUT = Path(os.environ.get("STREET_SHOTS", Path(tempfile.gettempdir()) / "apoc-prologue-street"))
FOG = [14, 82]
# Where one stands and where one looks, eyes 1.62 over what one stands on; the game's own pictures are taken from the same places (StreetScenes).
SHOTS = {
    "1_load_space": ((10.4, 5.62, 64), (22, 5.2, 64), 75),
    "2_windscreen": ((19.3, 5.62, 65.3), (34, 5.0, 61.6), 80),
    "2b_out": ((23.6, 5.62, 63.4), (38, 6.2, 60.5), 75),
    "3_back": ((28.5, 5.62, 62.2), (14, 5.2, 62.4), 75),
    "3b_lorry": ((15.5, 5.62, 57.4), (16.5, 4.6, 63), 85),
    "3c_front": ((26.5, 5.62, 63.5), (20, 5.4, 64.5), 70),
    "4_bend": ((37.5, 5.4, 60), (45.5, 4.4, 45), 75),
    "4b_kerb": ((41.5, 4.62, 55.5), (47, 2.4, 50), 75),
    "5_mouth": ((43, 3.4, 51.5), (52, 4.4, 37), 80),
    "6_street": ((49, 2.62, 45.6), (80, 4.6, 43.4), 75),
    "7_grocer": ((58, 2.62, 45), (66, 3.4, 37), 75),
    "8_sleeper": ((67.5, 2.62, 42.5), (81, 2.4, 37), 70),
    "9_middle": ((71.5, 2.62, 42.6), (103, 5, 43.6), 75),
    "a_noodles": ((86.6, 2.62, 46.8), (92, 3.3, 52), 80),
    "b_bridge": ((87.6, 2.62, 41.8), (101, 4.8, 44), 75),
    "c_door": ((97.6, 2.62, 36.4), (100.2, 3.1, 28), 75),
    "e_bridge_close": ((90.2, 2.62, 41.4), (101, 4.6, 43), 80),
    "f_grocer_in": ((63.2, 2.62, 34.6), (65.5, 2.2, 28), 85),
    "g_grocer_back": ((67.4, 2.62, 34.4), (61.5, 1.8, 29.5), 85),
    "h_grocer_up": ((66.6, 7.62, 28.4), (62, 6.8, 34), 85),
    "i_noodles_in": ((92.4, 2.62, 51.6), (90, 2.3, 58), 85),
    "j_noodles_far": ((88.6, 2.62, 58.3), (93, 1.8, 52.5), 85),
    "k_noodles_up": ((91.5, 7.62, 55.6), (90.5, 6.4, 51), 90),
    "l_gully": ((34.5, 4.62, 68.2), (31, -4.5, 78), 75),
    "m_down_street": ((100.5, 9.6, 41), (60, 3, 44.5), 75),
    "d_looking_back": ((94.5, 2.62, 41.6), (70, 4.0, 43.2), 75),
    # the second stretch
    "n_door": ((96.6, 2.62, 31.2), (103, 2.2, 29.6), 75),
    "n_hall": ((101.6, 2.62, 30.5), (104.5, 2.4, 28), 90),
    "n_flat": ((106.4, 6.62, 31.4), (114, 6.0, 30), 80),
    "n_flat_back": ((114.4, 6.62, 29.6), (106, 5.6, 30.6), 90),
    "n_pit": ((113.3, 2.62, 28.3), (109, 1.8, 32), 90),
    "n_pit_door": ((112.5, 2.62, 30.5), (109.6, 2.3, 25), 80),
    "o_lane": ((109.5, 2.62, 23.5), (118, 2.6, 24.4), 80),
    "o_passage": ((117.2, 2.62, 25), (117, 2.6, 37), 80),
    "p_out": ((117.5, 2.62, 37.5), (130, 4.5, 45), 80),
    "p_bridge": ((124, 2.62, 43.5), (102, 5, 42), 75),
    "p_corner": ((122.5, 2.62, 44.5), (113, 7.5, 32), 80),
    "p_east": ((118, 2.62, 43), (152, 4.2, 42), 75),
    "q_clinic": ((139, 2.62, 45.5), (153, 4, 35), 80),
    "q_front": ((151.5, 2.62, 47.5), (151, 4, 36), 85),
    "q_lobby": ((151.4, 3.62, 33.8), (151, 3.4, 28), 85),
    "q_bay": ((155.8, 3.62, 31.5), (163, 3, 31), 85),
    "q_porch": ((151.5, 3.62, 36.4), (177, 1.6, 44.5), 70),
    "q_opposite": ((152.5, 3.62, 37.6), (146, 4.4, 50), 80),
    "r_guard": ((148, 2.62, 51.5), (149, 2.2, 57), 90),
    "r_yard": ((149.4, 2.62, 54.9), (165, 1.8, 55.3), 75),
    "r_yard_back": ((169.5, 2.62, 56), (151, 3, 54), 80),
    "s_rest": ((166, 2.62, 44), (190, 5.4, 43.6), 75),
    "q_garden": ((143.5, 2.62, 21.4), (156, 2.4, 17.4), 80),
    "r_out": ((151.7, 2.62, 55.5), (167, 2, 57), 80),
    "s_grove": ((175.5, 2.62, 48.6), (179.5, 4.6, 57), 85),
    "s_steps": ((180.5, 2.62, 44), (192, 7.5, 43.8), 75),
    "t_dike": ((195.5, 9.62, 44.5), (257, 12.5, 39), 70, [70, 380]),
    "t_seat": ((193.6, 9.62, 36.4), (214, 5.4, 46), 80, [70, 380]),
    "t_dike_north": ((196, 9.62, 46), (212, 4, 14), 80, [70, 380]),
    "t_dike_south": ((196, 9.62, 42), (212, 4, 78), 80, [70, 380]),
    "t_bridge": ((206, 3.62, 44.7), (250, 6, 42), 75, [60, 320]),
    "t_top": ((193.4, 9.62, 44), (250, 9.4, 41), 75, [70, 380]),
    "t_river": ((208.6, 3.62, 43.3), (211.6, .4, 30), 80, [60, 320]),
    "t_back": ((222, 2.62, 45), (190, 7.5, 43), 75, [60, 320]),
    "u_road": ((226, 2.62, 44.5), (256, 8, 41), 80, [60, 320]),
    "u_field": ((224, 1.62, 56), (256, 9, 38), 80, [60, 320]),
    "u_stack": ((224.6, 2.62, 42.4), (230, 1.2, 36.6), 75, [60, 320]),
    "u_shed": ((233.4, 2.62, 44.6), (239, 2.2, 52), 80, [60, 320]),
    "u_barn": ((233.6, 2.62, 27.4), (241, 4.4, 18), 80, [60, 320]),
    "v_gate": ((249.5, 2.62, 44.5), (228, 2, 44.8), 75, [60, 320]),
    "v_in": ((248.4, 2.62, 44.9), (254, 2.6, 45.6), 85, [60, 320]),
    "v_hall": ((254, 2.62, 45), (259, 2, 42.6), 85, [60, 320]),
    "v_pad": ((262.6, 8.62, 46), (254, 8, 44), 85, [60, 320]),
}


def cells(b):
    return {(x, y + b.low, z): B.join(name, props) for (x, y, z), (name, props, _) in b.cells.items() if name not in (VOID, AIR, "minecraft:structure_block", "minecraft:barrier", "minecraft:light")}


def draw(b, shots, name="look", only=None):
    OUT.mkdir(parents=True, exist_ok=True)
    left, runs, rest = {at: s for at, s in cells(b).items() if only is None or only(*at)}, [], []
    for at in sorted(left):
        s = left.pop(at, None)
        if s is None:
            continue
        x, y, z = at
        n = x
        while left.get((n + 1, y, z)) == s:
            n += 1
            del left[n, y, z]
        if n - x > 2:
            runs.append({"fill": s, "from": [x, y, z], "to": [n, y, z]})
        else:
            rest += [[s, i, y, z] for i in range(x, n + 1)]
    job = OUT / f"{name}.json"
    job.write_text(json.dumps({"scene": [*runs, {"blocks": rest, "at": [0, 0, 0]}], "shots": shots}), encoding="utf-8")
    bash = "C:/Program Files/Git/bin/bash.exe"
    p = subprocess.run([bash if os.path.exists(bash) else "bash", f"{ROOT}/tools/preview/preview.sh".replace("\\", "/"), str(job).replace("\\", "/")], capture_output=True, text=True, encoding="utf-8", errors="replace")
    if p.returncode:
        raise SystemExit((p.stdout + p.stderr)[-4000:])
    return [s["out"] for s in shots]


def eye(name, at, to, fov=75, fog=FOG, w=1280, h=720, **more):
    return {"out": str(OUT / f"{name}.png").replace("\\", "/"), "eye": list(at), "look": list(to), "fov": fov, "width": w, "height": h, "fog": list(fog), "ambient": .5, "sun": [-.7, .5, .3], **more}


def plan(name="plan", cut=None):
    return {"out": str(OUT / f"{name}.png").replace("\\", "/"), "yaw": 180, "pitch": 89, "width": 1740, "height": 1440, "ambient": .55, "sun": [-.4, .9, .3], **({"cut": cut} if cut else {})}


def air(name="air", yaw=215, pitch=38, cut=None):
    return {"out": str(OUT / f"{name}.png").replace("\\", "/"), "yaw": yaw, "pitch": pitch, "width": 1900, "height": 1200, "ambient": .5, "sun": [-.4, .8, .4], **({"cut": cut} if cut else {})}


def tell(path):
    """The same places for the game's own camera; y from the template's lowest block."""
    from scene import LOW
    path.parent.mkdir(parents=True, exist_ok=True)
    up = lambda at: [at[0], at[1] - LOW, at[2]]
    path.write_text(json.dumps([{"name": name, "eye": up(eye_), "look": up(to), "fov": fov} for name, (eye_, to, fov, *_) in SHOTS.items()], indent=1), encoding="utf-8")
    print(f"wrote {path}")
