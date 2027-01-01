"""apoc-audio: turns recorded voice lines into the game's sounds, and makes some that nobody recorded.

    uv run --project tools/audio apoc-audio voices <recordings folder> [--character senryou]
    uv run --project tools/audio apoc-audio supply      # the supply drops' (supply.py) -> apoc-raid's sounds/supply
    uv run --project tools/audio apoc-audio safehouse   # a safehouse's machines (safehouse.py) -> apoc-facility's sounds/safehouse
    uv run --project tools/audio apoc-audio geiger      # the Geiger counter's clicks (geiger.py) -> apoc-medical's sounds/geiger
    uv run --project tools/audio apoc-audio loudspeaker # what a town's loudspeakers say (loudspeaker.py) -> apoc-facility's sounds/loudspeaker
    uv run --project tools/audio apoc-audio land        # the wind over each land (land.py) -> apoc-land's sounds
    uv run --project tools/audio apoc-audio crow        # a crow and a flock of them (crow.py) -> apoc-mobs' sounds/crow
    uv run --project tools/audio apoc-audio infected    # the special infected (infected.py) -> apoc-mobs' sounds/infected
    uv run --project tools/audio apoc-audio deep        # the special infected of the water (deep.py) -> apoc-mobs' sounds/infected_water
    uv run --project tools/audio apoc-audio crossing    # a level crossing that rings (crossing.py) -> apoc-facility's sounds/crossing
    uv run --project tools/audio apoc-audio firebell    # the bell of a fire watch tower (firebell.py) -> apoc-facility's sounds/fire_bell
    uv run --project tools/audio apoc-audio spring      # the bubbles of a hot spring (spring.py) -> apoc-facility's sounds/spring
    uv run --project tools/audio apoc-audio flare       # a broken reactor that flares (flare.py) -> apoc-facility's sounds/flare
    uv run --project tools/audio apoc-audio boat        # the cabin boat's engine (boat.py) -> apoc-ark's sounds/boat
    uv run --project tools/audio apoc-audio reactor     # one that blows up (reactor.py) -> apoc-facility's sounds/reactor
    uv run --project tools/audio apoc-audio homecoming  # the end of a story (homecoming.py) -> apoc-ark's sounds/homecoming
    uv run --project tools/audio apoc-audio weapons     # melee weapon sounds (weapons.py) -> apoc-gear's sounds/weapon

For each character in tools/audio/voices/<id>.toml (or the one named), reads its recordings (MP3 or WAV, as delivered)
from the folder given and writes, in apoc-companion's resources:

- assets/apoc_companion/sounds/voice/<id>/...ogg: mono Ogg Vorbis (the game places only mono sounds in the world), the
  silence before and after cut off, levelled by kind;
- assets/apoc_companion/sounds.json: one sound event a recording, voice.<id>.<line> and voice.<id>.react.<kind>.<n>;
- data/apoc_companion/apoc_companion/voices/<id>.json: how long each runs, in ticks, for the server (speech.VoiceTable).

The same recordings give the same bytes every time: the Ogg stream's serial number, which the encoder draws at random,
is set from the file's name.
"""

from __future__ import annotations

import argparse
import json
import math
import sys
import tomllib
import zlib
from pathlib import Path

import numpy as np
import soundfile as sf

from . import boat, crossing, crow, deep, firebell, flare, geiger, homecoming, infected, land, loudspeaker, reactor, safehouse, sea, spring, supply, tram, weapons

ROOT = Path(__file__).resolve().parents[3]
TABLES = Path(__file__).resolve().parents[1] / "voices"
RESOURCES = ROOT / "apoc-companion" / "src" / "main" / "resources"
ASSETS = RESOURCES / "assets" / "apoc_companion"
DATA = RESOURCES / "data" / "apoc_companion" / "apoc_companion" / "voices"
NAMESPACE = "apoc_companion"

# Analysis frames (seconds); a frame is speech when louder than this share of the loudest frame (and than the floor).
FRAME = 0.01
SPEECH_SHARE = 0.03
FLOOR = 0.001
# Kept of the silence before and after the speech (seconds): a breath in before, the tail of the last word after.
LEAD = 0.04
TAIL = 0.12
# Level of the speech (RMS over its speech frames, dBFS) by kind; no louder than this peak; raised at most this (dB).
LEVEL = {"line": -18.0, "quiet": -26.0, "effort": -19.0, "breath": -27.0}
PEAK = 0.89
MOST_GAIN = 12.0
# How far off she is heard (blocks; the game's linear fall-off), by kind: a line as far as the squad sees its subtitle
# (speech.Speech.HEARD), a whisper up close.
HEARD = {"line": 32, "quiet": 12, "effort": 20, "breath": 12}
# Reactions that are breathing (levelled and heard as such); the others are effort and pain.
BREATHS = {"down_breath", "coma_breath", "catch_breath", "faint", "out", "wake", "got_up"}
# Vorbis quality, 0 to 1.
QUALITY = 0.45
# Samples handed to the encoder at a time.
BLOCK = 4096


def main() -> None:
    parser = argparse.ArgumentParser(prog="apoc-audio")
    sub = parser.add_subparsers(dest="command", required=True)
    voices = sub.add_parser("voices", help="convert characters' recordings into the game's voice sounds")
    voices.add_argument("recordings", type=Path, help="the folder of the delivered recordings")
    voices.add_argument("--character", help="only this character (its table's name, as senryou)")
    sub.add_parser("supply", help="make the supply drops' sounds in apoc-raid")
    sub.add_parser("safehouse", help="make the sounds of a safehouse's machines in apoc-facility")
    sub.add_parser("geiger", help="make the Geiger counter's clicks in apoc-medical")
    sub.add_parser("land", help="make the wind over each land and the small sounds in it in apoc-land")
    sub.add_parser("loudspeaker", help="make what a town's loudspeakers say, and its table, in apoc-facility")
    sub.add_parser("crow", help="make the crow's calls, its wings and the far flock in apoc-mobs")
    sub.add_parser("infected", help="make what the special infected sound like in apoc-mobs")
    sub.add_parser("sea", help="make what thousands of the infected sound like in apoc-mobs")
    sub.add_parser("deep", help="make what the special infected of the water sound like in apoc-mobs")
    sub.add_parser("crossing", help="make the sounds of a level crossing that rings in apoc-facility")
    sub.add_parser("firebell", help="make the strokes of a fire watch tower's bell in apoc-facility")
    sub.add_parser("spring", help="make the bubbles of a hot spring in apoc-facility")
    sub.add_parser("flare", help="make the knocking pipes and the boiling water of a reactor that flares in apoc-facility")
    sub.add_parser("boat", help="make the sounds of the cabin boat's engine in apoc-ark")
    sub.add_parser("reactor", help="make the horn, the blast and what comes after it of a reactor that blows up in apoc-facility")
    sub.add_parser("homecoming", help="make the drums, the flyby and the chord of the homecoming in apoc-ark")
    sub.add_parser("tram", help="make the last tram's bell, doors and motor in apoc-ark, and what its stop's loudspeakers say in apoc-instance")
    sub.add_parser("weapons", help="make the fluorescent tube and thermal katana sounds in apoc-gear")
    args = parser.parse_args()
    if args.command == "boat":
        for path in boat.write(ROOT / "apoc-ark/src/main/resources", lambda *sound: write(*sound, boat.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "tram":
        for path in tram.write(ROOT, lambda *sound: write(*sound, tram.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "homecoming":
        for path in homecoming.write(ROOT / "apoc-ark/src/main/resources", lambda *sound: write(*sound, homecoming.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "loudspeaker":
        for path in loudspeaker.write(ROOT / "apoc-facility/src/main/resources", lambda *sound: write(*sound, loudspeaker.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "crow":
        for path in crow.write(ROOT / "apoc-mobs/src/main/resources", lambda *sound: write(*sound, crow.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "infected":
        for path in infected.write(ROOT / "apoc-mobs/src/main/resources", lambda *sound: write(*sound, infected.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "sea":
        for path in sea.write(ROOT / "apoc-mobs/src/main/resources", lambda *sound: write(*sound, sea.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "deep":
        for path in deep.write(ROOT / "apoc-mobs/src/main/resources", lambda *sound: write(*sound, deep.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "crossing":
        for path in crossing.write(ROOT / "apoc-facility/src/main/resources", lambda *sound: write(*sound, crossing.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "firebell":
        for path in firebell.write(ROOT / "apoc-facility/src/main/resources", lambda *sound: write(*sound, firebell.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "spring":
        for path in spring.write(ROOT / "apoc-facility/src/main/resources", lambda *sound: write(*sound, spring.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "flare":
        for path in flare.write(ROOT / "apoc-facility/src/main/resources", lambda *sound: write(*sound, flare.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "reactor":
        for path in reactor.write(ROOT / "apoc-facility/src/main/resources", lambda *sound: write(*sound, reactor.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "weapons":
        for path in weapons.write(ROOT / "apoc-gear/src/main/resources", lambda *sound: write(*sound, weapons.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "land":
        for path in land.write(ROOT / "apoc-land/src/main/resources", lambda *sound: write(*sound, land.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "geiger":
        for path in geiger.write(ROOT / "apoc-medical/src/main/resources", lambda *sound: write(*sound, geiger.QUALITY)):
            print(path.relative_to(ROOT).as_posix())
        return
    if args.command == "safehouse":
        for path in safehouse.write(ROOT / "apoc-facility/src/main/resources", write):
            print(f"wrote {path.relative_to(ROOT)}")
        return
    if args.command == "supply":
        for path in supply.write(ROOT / "apoc-raid/src/main/resources", write):
            print(path.relative_to(ROOT).as_posix())
    if args.command == "voices":
        tables = sorted(TABLES.glob("*.toml"))
        if args.character:
            tables = [t for t in tables if t.stem == args.character]
            if not tables:
                sys.exit(f"no table tools/audio/voices/{args.character}.toml")
        for table in tables:
            convert(table, args.recordings)


def convert(table_path: Path, recordings: Path) -> None:
    table = tomllib.loads(table_path.read_text(encoding="utf-8"))
    who = table_path.stem
    out_dir = ASSETS / "sounds" / "voice" / who
    # What an earlier run wrote for this character goes: a recording taken out of the table is gone from the game too.
    if out_dir.exists():
        for old in out_dir.rglob("*.ogg"):
            old.unlink()
    sounds = {k: v for k, v in load_sounds().items() if not k.startswith(f"voice.{who}.")}
    lengths: dict[str, dict] = {"lines": {}, "reactions": {}}

    for line, source in sorted(table.get("lines", {}).items()):
        kind = "quiet" if ".quiet." in line else "line"
        audio, rate = trimmed(*read(recordings, source))
        audio = levelled([audio], rate, kind)[0]
        write(out_dir / f"{line}.ogg", audio, rate)
        sounds[f"voice.{who}.{line}"] = event(f"voice/{who}/{line}", HEARD[kind])
        lengths["lines"][line] = ticks(audio, rate)

    for name, sources in sorted(table.get("reactions", {}).items()):
        kind = "breath" if name in BREATHS else "effort"
        clips = [trimmed(*read(recordings, s)) for s in sources]
        rate = clips[0][1]
        if any(r != rate for _, r in clips):
            sys.exit(f"{who} {name}: its takes are at different rates")
        lengths["reactions"][name] = []
        for n, audio in enumerate(levelled([c for c, _ in clips], rate, kind), start=1):
            write(out_dir / "react" / f"{name}.{n}.ogg", audio, rate)
            sounds[f"voice.{who}.react.{name}.{n}"] = event(f"voice/{who}/react/{name}.{n}", HEARD[kind])
            lengths["reactions"][name].append(ticks(audio, rate))

    save_sounds(sounds)
    DATA.mkdir(parents=True, exist_ok=True)
    (DATA / f"{who}.json").write_text(json.dumps(lengths, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    n_reactions = sum(len(v) for v in lengths["reactions"].values())
    print(f"{who}: {len(lengths['lines'])} lines, {n_reactions} reactions -> {out_dir.relative_to(ROOT).as_posix()}")


def read(recordings: Path, name: str) -> tuple[np.ndarray, int]:
    for ext in (".mp3", ".wav", ".ogg", ".flac"):
        f = recordings / f"{name}{ext}"
        if f.exists():
            x, rate = sf.read(f, always_2d=True, dtype="float64")
            return x.mean(axis=1), rate
    sys.exit(f"no recording {name} in {recordings}")


def frames(audio: np.ndarray, rate: int) -> tuple[np.ndarray, int]:
    hop = max(1, int(rate * FRAME))
    n = len(audio) // hop
    rms = np.sqrt((audio[: n * hop].reshape(n, hop) ** 2).mean(axis=1))
    return rms, hop


def speech(rms: np.ndarray) -> np.ndarray:
    return rms > max(float(rms.max()) * SPEECH_SHARE, FLOOR)


def trimmed(audio: np.ndarray, rate: int) -> tuple[np.ndarray, int]:
    rms, hop = frames(audio, rate)
    on = np.where(speech(rms))[0]
    if len(on) == 0:
        return audio, rate
    start = max(0, on[0] * hop - int(LEAD * rate))
    end = min(len(audio), (on[-1] + 1) * hop + int(TAIL * rate))
    out = audio[start:end].copy()
    # Short fades, so the cuts make no click.
    fade = min(len(out) // 4, int(0.005 * rate))
    if fade > 0:
        ramp = np.linspace(0.0, 1.0, fade)
        out[:fade] *= ramp
        out[-fade:] *= ramp[::-1]
    return out, rate


def level(audio: np.ndarray, rate: int) -> float:
    rms, _ = frames(audio, rate)
    on = speech(rms)
    loud = rms[on] if on.any() else rms
    return 20 * math.log10(max(1e-9, float(np.sqrt((loud ** 2).mean()))))


def levelled(clips: list[np.ndarray], rate: int, kind: str) -> list[np.ndarray]:
    """One gain for all the takes of a kind, so they keep how much louder one is than another (a gasp, a held breath)."""
    mean = sum(level(c, rate) for c in clips) / len(clips)
    gain = 10 ** (min(MOST_GAIN, LEVEL[kind] - mean) / 20)
    peak = max(float(np.abs(c).max()) for c in clips)
    if peak * gain > PEAK:
        gain = PEAK / peak
    return [c * gain for c in clips]


def ticks(audio: np.ndarray, rate: int) -> int:
    return math.ceil(len(audio) / rate * 20)


def write(path: Path, audio: np.ndarray, rate: int, quality: float = QUALITY) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    samples = audio.astype(np.float32)
    # In blocks: libsndfile's Vorbis encoder overflows the stack on Windows given a long clip at once.
    with sf.SoundFile(path, "w", rate, 1 if samples.ndim == 1 else samples.shape[1], format="OGG", subtype="VORBIS", compression_level=1 - quality) as f:
        for i in range(0, len(samples), BLOCK):
            f.write(samples[i:i + BLOCK])
    # The path within its mod's assets, two folders up from sounds/.
    assets = next(p for p in path.parents if p.name == "sounds").parent
    serial = zlib.crc32(path.relative_to(assets).as_posix().encode()) & 0x7FFFFFFF
    path.write_bytes(fixed_serial(bytearray(path.read_bytes()), serial))


def event(path: str, heard: int) -> dict:
    return {"sounds": [{"name": f"{NAMESPACE}:{path}", "attenuation_distance": heard}]}


def load_sounds() -> dict:
    f = ASSETS / "sounds.json"
    return json.loads(f.read_text(encoding="utf-8")) if f.exists() else {}


def save_sounds(sounds: dict) -> None:
    f = ASSETS / "sounds.json"
    f.write_text(json.dumps(dict(sorted(sounds.items())), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


# --- Ogg pages: the serial number, and each page's checksum after it.

def _ogg_table() -> list[int]:
    table = []
    for i in range(256):
        r = i << 24
        for _ in range(8):
            r = ((r << 1) ^ 0x04C11DB7) if r & 0x80000000 else (r << 1)
            r &= 0xFFFFFFFF
        table.append(r)
    return table


_OGG_CRC = _ogg_table()


def _ogg_crc(page: bytes) -> int:
    crc = 0
    for b in page:
        crc = ((crc << 8) & 0xFFFFFFFF) ^ _OGG_CRC[((crc >> 24) ^ b) & 0xFF]
    return crc


def fixed_serial(data: bytearray, serial: int) -> bytes:
    i = 0
    while i < len(data):
        if data[i:i + 4] != b"OggS":
            raise ValueError(f"not an Ogg page at {i}")
        segments = data[i + 26]
        end = i + 27 + segments + sum(data[i + 27:i + 27 + segments])
        data[i + 14:i + 18] = serial.to_bytes(4, "little")
        data[i + 22:i + 26] = b"\0\0\0\0"
        data[i + 22:i + 26] = _ogg_crc(bytes(data[i:end])).to_bytes(4, "little")
        i = end
    return bytes(data)


if __name__ == "__main__":
    main()
