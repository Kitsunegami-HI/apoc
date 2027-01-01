# /// script
# requires-python = ">=3.11"
# dependencies = ["fonttools==4.69.1"]
# ///
"""The font of the title cards (apoc-fx, docs/title-cards.md): Noto Serif SC, cut down to the characters the cards use.

    uv run tools/titles/title_font.py [--font NotoSerifSC-VF.ttf]

Run it again after writing a character into a card that no card had: the test of apoc-fx and a line in the client's log name
what is missing. The same cards give the same bytes. Windows 11 has the font; anywhere else, get "Noto Serif SC" (the
variable one) from Google Fonts. It is under the SIL Open Font License 1.1, whose text lies beside the result.
"""
import argparse
import json
import sys
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "apoc-fx/src/main/resources/assets/apoc_fx/apoc_fx/title_font/serif.ttf"
WEIGHT = 560
# What any name may have, without a run of this: Latin, kana, the marks.
ALWAYS = (
    "".join(map(chr, range(0x20, 0x7F)))
    + "".join(map(chr, range(0x3041, 0x3097)))
    + "".join(map(chr, range(0x30A1, 0x30FB)))
    + "、。，．・：；？！「」『』（）《》〈〉—…·～々〇ー＆×’‘“”éèüöäñ"
)


def words(node):
    """Every string that is drawn: the values, not the keys."""
    if isinstance(node, str):
        yield node
    elif isinstance(node, dict):
        for value in node.values():
            yield from words(value)
    elif isinstance(node, list):
        for value in node:
            yield from words(value)


def main():
    args = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    args.add_argument("--font", default="C:/Windows/Fonts/NotoSerifSC-VF.ttf")
    source = args.parse_args().font
    chars = set(ALWAYS)
    cards = sorted(ROOT.glob("*/src/main/resources/assets/*/apoc_fx/titles/**/*.json"))
    for card in cards:
        for word in words(json.loads(card.read_text(encoding="utf-8"))):
            chars.update(c for c in word if c.isprintable())

    font = TTFont(source, recalcTimestamp=False)
    missing = sorted(c for c in chars if ord(c) not in font.getBestCmap())
    if missing:
        sys.exit(f"the font has no {' '.join(missing)}")
    options = subset.Options()
    options.layout_features = []
    options.hinting = False
    options.notdef_outline = True
    options.name_IDs = [0, 13, 14]
    options.drop_tables += ["BASE", "GPOS", "GSUB", "GDEF", "STAT", "vhea", "vmtx", "VORG"]
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=[ord(c) for c in chars])
    cutter.subset(font)
    font = instancer.instantiateVariableFont(font, {"wght": WEIGHT})
    # Changed, so under a name of its own.
    for ident, text in ((1, "Apoc Title Serif"), (2, "Regular"), (4, "Apoc Title Serif"), (6, "ApocTitleSerif")):
        font["name"].setName(text, ident, 3, 1, 0x409)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    font.save(OUT, reorderTables=True)
    print(f"{len(chars)} characters of {len(cards)} files: {OUT.relative_to(ROOT)}, {OUT.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
