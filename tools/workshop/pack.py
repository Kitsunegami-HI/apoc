"""Bundle an offline editor with the current server catalogs. Python 3, standard library only."""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
CATALOGS = ROOT / 'apoc-ark/src/main/resources/data/apoc_ark/apoc_ark/workshop'


def bundle():
    page = (HERE / 'index.html').read_text(encoding='utf-8')
    catalogs = {name: json.loads((CATALOGS / f'{name}.json').read_text(encoding='utf-8'))
                for name in ('ammunition', 'supplies')}
    # The data script must remain a single element even with pack-provided display names.
    data = json.dumps(catalogs, ensure_ascii=False).replace('<', r'\u003c')
    page = page.replace('id="defaults">{}</script>', f'id="defaults">{data}</script>')
    styles = (HERE / 'editor.css').read_text(encoding='utf-8')
    page = page.replace('<link rel="stylesheet" href="editor.css">', f'<style>\n{styles}</style>')
    for name in ('catalog', 'editor'):
        script = (HERE / f'{name}.js').read_text(encoding='utf-8')
        page = page.replace(f'<script src="{name}.js"></script>', f'<script>\n{script}</script>')
    return page


if __name__ == '__main__':
    output = ROOT / 'build/workshop/index.html'
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(bundle(), encoding='utf-8')
    print(output)
