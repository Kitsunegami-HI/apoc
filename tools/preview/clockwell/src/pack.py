"""Check every referenced page and image before replacing the exported guide."""

import json
import re
import zipfile
from pathlib import Path

from PIL import Image

guide = Path(__file__).resolve().parents[1] / "build" / "guide"
archive = guide.parent / "Clockwell-Guide.zip"
palette = json.loads((guide / "palette.json").read_text(encoding="utf8"))
shots = json.loads((guide.parent / "scene/town.json").read_text(encoding="utf8"))["shots"]
images = {f"preview/{s['id']}.png": (s["width"], s["height"]) for s in shots}
images.update({f"textures/{key}.png": (512, 512) for key in palette})
pages = {"index.html", "materials.html", "guide.md"}
files = pages | {"palette.json"} | set(images)

for page in pages:
    content = (guide / page).read_text(encoding="utf8")
    links = (
        re.findall(r"\]\((.*?)\)", content)
        if page.endswith(".md")
        else re.findall(r'(?:src|href)="([^"]+)"', content)
    )
    for link in links:
        path = link.partition("#")[0]
        if path and path not in files:
            raise ValueError(f"Missing reference in {page}: {link}")
for path, size in images.items():
    with Image.open(guide / path) as image:
        if image.size != size:
            raise ValueError(f"{path}: expected {size}, got {image.size}")
        image.verify()

pending = archive.with_suffix(".tmp")
with zipfile.ZipFile(pending, "w", zipfile.ZIP_DEFLATED, compresslevel=3) as out:
    for name in sorted(files):
        out.write(guide / name, name)
with zipfile.ZipFile(pending) as exported:
    if bad := exported.testzip():
        raise ValueError(f"Corrupt entry: {bad}")
pending.replace(archive)
print(f"{archive.name}: {len(files)} files, {archive.stat().st_size} bytes")
