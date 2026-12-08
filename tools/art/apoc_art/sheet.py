"""Sample sheets: the overview and one sheet per asset, laid out for the owner to compare versions side by side.

Text uses a CJK font from the system (Microsoft YaHei or Noto Sans SC); none is shipped with the repo.
"""
from __future__ import annotations

from functools import lru_cache
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from . import hud, icons, infected, iso, loot, models, pod, trade
from . import palette as P
from .palette import rgb
from .px import upscale

BG = (20, 21, 26, 255)
CARD = (29, 31, 37, 255)
TEXT = (223, 223, 216, 255)
MUTED = (142, 142, 136, 255)
HEAD = rgb('#dd9361')
SLOT = (139, 139, 139, 255)
GAP = 16

FONT_CANDIDATES = [
    'C:/Windows/Fonts/msyh.ttc', 'C:/Windows/Fonts/NotoSansSC-VF.ttf', 'C:/Windows/Fonts/simhei.ttf',
    '/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc', '/System/Library/Fonts/PingFang.ttc',
]


@lru_cache(maxsize=None)
def font(size: int, bold: bool = False):
    names = (['C:/Windows/Fonts/msyhbd.ttc'] if bold else []) + FONT_CANDIDATES
    for n in names:
        if Path(n).exists():
            return ImageFont.truetype(n, size)
    return ImageFont.load_default()


def text_img(s: str, size: int, colour=TEXT, bold: bool = False, width: int | None = None) -> Image.Image:
    """Text on a transparent image, wrapped to {@code width} pixels when given."""
    f = font(size, bold)
    lines = []
    for para in s.split('\n'):
        if width is None:
            lines.append(para)
            continue
        cur = ''
        for ch in para:
            if f.getlength(cur + ch) > width and cur:
                lines.append(cur)
                cur = ch
            else:
                cur += ch
        lines.append(cur)
    lh = round(size * 1.45)
    w = max((round(f.getlength(l)) for l in lines), default=1) + 2
    img = Image.new('RGBA', (max(1, w), lh * len(lines) + 2))
    d = ImageDraw.Draw(img)
    for i, l in enumerate(lines):
        d.text((0, i * lh), l, font=f, fill=colour)
    return img


def hstack(items, gap=GAP, align='bottom', bg=None) -> Image.Image:
    items = [i for i in items if i is not None]
    w = sum(i.width for i in items) + gap * (len(items) - 1)
    h = max(i.height for i in items)
    out = Image.new('RGBA', (w, h), bg or (0, 0, 0, 0))
    x = 0
    for i in items:
        y = h - i.height if align == 'bottom' else 0 if align == 'top' else (h - i.height) // 2
        out.alpha_composite(i, (x, y))
        x += i.width + gap
    return out


def vstack(items, gap=GAP, bg=None, align='left') -> Image.Image:
    items = [i for i in items if i is not None]
    w = max(i.width for i in items)
    h = sum(i.height for i in items) + gap * (len(items) - 1)
    out = Image.new('RGBA', (w, h), bg or (0, 0, 0, 0))
    y = 0
    for i in items:
        x = 0 if align == 'left' else (w - i.width) // 2
        out.alpha_composite(i, (x, y))
        y += i.height + gap
    return out


def pad(img: Image.Image, p: int, bg=CARD) -> Image.Image:
    out = Image.new('RGBA', (img.width + 2 * p, img.height + 2 * p), bg)
    out.alpha_composite(img, (p, p))
    return out


def captioned(img: Image.Image, caption: str, size: int = 14, colour=MUTED) -> Image.Image:
    return vstack([img, text_img(caption, size, colour)], gap=4, align='center')


def card(title: str, note: str, body: Image.Image, s: int) -> Image.Image:
    head = text_img(title, 16 + 2 * s, TEXT, bold=True)
    width = max(body.width, 420)
    n = text_img(note, 13 + s, MUTED, width=width)
    return pad(vstack([head, n, body], gap=8), 14)


def section(title: str, intro: str, cards: list[Image.Image], s: int, per_row: int = 3) -> Image.Image:
    rows = [hstack(cards[i:i + per_row], gap=GAP, align='top') for i in range(0, len(cards), per_row)]
    body = vstack(rows, gap=GAP)
    head = text_img(title, 22 + 3 * s, HEAD, bold=True)
    note = text_img(intro, 14 + s, MUTED, width=max(body.width, 600))
    return vstack([head, note, body], gap=10)


def slot_row(imgs, k: int) -> Image.Image:
    """Icons on vanilla's slot grey, at {@code k}x, then the same row at 1x and 2x for scale."""
    big = hstack([pad(upscale(i, k), k, SLOT) for i in imgs], gap=4)
    small = hstack([pad(i, 1, SLOT) for i in imgs] + [pad(upscale(i, 2), 2, SLOT) for i in imgs], gap=3)
    return vstack([big, small], gap=6)


# --- Sections ------------------------------------------------------------------------------------------------------------

def palette_section(s: int) -> Image.Image:
    k = 10 + 4 * s
    blocks = []
    for name, ramps in P.SHEET_GROUPS:
        rows = []
        for r in ramps:
            sw = Image.new('RGBA', (k * len(r), k))
            d = ImageDraw.Draw(sw)
            for i in range(len(r)):
                d.rectangle([i * k, 0, (i + 1) * k - 1, k - 1], fill=r[i])
            rows.append(hstack([sw, text_img(r.name, 12 + s, MUTED)], gap=6, align='center'))
        blocks.append(pad(vstack([text_img(name, 14 + s, TEXT, bold=True)] + rows, gap=4), 10))
    body = hstack(blocks, gap=GAP, align='top')
    return section('调色板', '每条色阶从暗到亮，暗部偏冷（蓝紫）、亮部偏暖；素材只从色阶里取色，资源包换一条色阶就能整体改色。', [body], s, 1)


LOOK_NOTES = {
    'A': '冷灰白皮肤，衣服干净、褶皱少，只在核周围有几道细裂纹。形体清楚，远看也认得出，最适合作中性默认、留给二次元资源包去覆盖。',
    'B': '暖灰皮肤，衣服磨旧、肩头积灰、嘴边和衣襟有灰烬污渍（代替血），裂纹伸到手背。更“末世”，近看细节多。',
    'C': '尸蓝皮肤，衣服破得最厉害，裂纹顺着脖子和右前臂蔓延，右肩长出晶体。感染更深的观感，噪点也最多。',
}


def infected_section(s: int) -> Image.Image:
    k = 5 + 3 * s
    cards = []
    for look in infected.LOOKS:
        sh, ru, gl = infected.shambler(look).img, infected.runner(look).img, infected.glow(look).img
        day = hstack([
            captioned(models.render_infected(sh, gl, 'stand', 28, k), '蹒跚者'),
            captioned(models.render_infected(sh, gl, 'stand', 205, k), '背面'),
            captioned(models.render_infected(sh, gl, 'shamble', -40, k), '蹒跚'),
            captioned(models.render_infected(ru, gl, 'stand', -28, k), '奔行者'),
            captioned(models.render_infected(ru, gl, 'stand', 155, k), '背面'),
            captioned(models.render_infected(ru, gl, 'lunge', 40, k), '扑跳'),
        ], gap=10)
        night = hstack([
            captioned(models.render_infected(sh, gl, 'shamble', -25, k, dark=0.22), '夜里（皮肤压暗，发光层不变）'),
            captioned(models.render_infected(ru, gl, 'stand', 30, k, dark=0.22), ''),
        ], gap=10)
        raw = hstack([
            captioned(pad(upscale(sh, 2 + s), 2, (60, 60, 64, 255)), 'shambler.png'),
            captioned(pad(upscale(ru, 2 + s), 2, (60, 60, 64, 255)), 'runner.png'),
            captioned(pad(upscale(gl, 2 + s), 2, (0, 0, 0, 255)), 'glow.png（两种共用）'),
        ], gap=10, align='top')
        body = vstack([day, hstack([night, raw], gap=24, align='top')], gap=12)
        cards.append(card(f'{look.key}  {look.title}', LOOK_NOTES[look.key], body, s))
    return section(
        '感染体皮肤（apoc-mobs）',
        '原版模型部件（InfectedModel：64×64 人形贴图，核在 0,32），预览按游戏的贴图布局和面光照渲染。蹒跚者是城市维修工：褪色工装、'
        '一圈旧反光带、右袖撕掉；奔行者是快递员：兜帽、推起的袖子、斜挎包带、破牛仔裤。发光层 glow.png 两种原型共用，'
        '所以裂纹只走两套衣服都露着皮肤的地方（脸、脖子、右前臂、手）。核和裂纹的颜色三版相同（蓝紫），变化的是肤色、磨损和裂纹蔓延程度。',
        cards, s, per_row=2)


LOOT_NOTES = {
    'A': '捡来的木板箱：风化木板、铜包角泛绿、模板喷的菱形记号、紫水晶封蜡。暖色，最像“废墟里翻出来的东西”。',
    'B': '城市仓库的铁皮储物柜：铆钉面板、通风栅、铜绿包角、紫水晶指示灯。冷色，和凝灰岩城区最搭。',
    'C': '方舟发的方解石补给箱：铜框、紫水晶符文镶嵌。最干净、最“魔导”，但在废墟里会显得太新。',
}


def loot_section(s: int) -> Image.Image:
    k = 8 + 4 * s
    cards = []
    for v, title in loot.VERSIONS:
        tex = loot.textures(v)
        m = loot.model({n: n for n in tex})
        faces = iso.block_faces(m, {n: c.img for n, c in tex.items()})
        views = hstack([iso.render(faces, yaw=215, pitch=28, scale=k), iso.render(faces, yaw=130, pitch=28, scale=k)], gap=10)
        texs = hstack([captioned(pad(upscale(tex[n].img, 2 + s), 0), n) for n in ('front', 'side', 'top', 'bottom')], gap=6, align='top')
        cards.append(card(f'{v}  {title}', LOOT_NOTES[v], vstack([views, texs], gap=10), s))
    return section(
        '搜刮箱（apoc-raid）',
        '方块模型由代码生成：箱体是整方块（不透光的方块必须填满自己，否则贴着它的面被剔除后会透出天空，游戏内第一轮就拍到了），箱盖四周外挑半像素，正面搭扣凸出 1 像素，一看就是“打开”的东西而不是“挖”的方块。贴图 16×16，'
        '和原版同密度。紫水晶的封蜡、指示灯或符文是“可以搜”的提示，三版都保留。现在 7 种箱型共用一个外观；要按箱型换外观，需要 raid 给方块加属性或改模型选择（见 PR 说明）。',
        cards, s)


POD_NOTES = {
    'A': '照现在的方块（一个整方块，cube_bottom_top）：舱湾地板上的降落口。铜环里一圈方解石虹膜板，中心紫水晶透镜；侧面是机械和警示带。',
    'B': '立式舱体，方解石壳、铜肋、紫水晶舷窗。高到 y=29，比一格高：ark 要把方块改成两格高（几何改动，需要 ark 会话来做）。',
    'C': '同一个舱体换成深铁和铜绿、魔力蓝舷窗，更冷更工业。方舟是安心的地方，默认建议白铜（B）；想让方舟显得更旧就选 C。',
}


def pod_section(s: int) -> Image.Image:
    k = 6 + 3 * s
    cards = []
    for v, title in pod.VERSIONS:
        model, tex, pm = pod.build(v)
        faces = iso.block_faces(pm, {n: c.img for n, c in tex.items()})
        view = iso.render(faces, yaw=215, pitch=24, scale=k)
        texs = hstack([captioned(upscale(c.img, 2 + s), n) for n, c in tex.items()], gap=6, align='top')
        cards.append(card(f'{v}  {title}', POD_NOTES[v], vstack([view, texs], gap=10), s))
    return section('降落舱（apoc-ark）', '舱湾里的降落舱方块。A 不改几何；B、C 是方块模型画的舱体，要 ark 改成两格高的方块才能用。', cards, s)


MED_NOTES = {
    'A': '制式：白纱布、黑色绑带、红色标签和端帽。最好认，和原版物品放一起不突兀；但“红色”和“血 → 灰”的方向有点冲突。',
    'B': '灰烬：纱布发黄、标签是灰褐色、端帽用旧铜。最贴世界观，但在物品栏里三样之间区分度低一些。',
    'C': '魔导：方解石白纱布、青蓝标签、铜质绞棒配紫水晶端帽、紫水晶和青色药片。和魔导城市调色板一致，青色当“医疗色”。',
}


def medical_section(s: int) -> Image.Image:
    k = 4 + 2 * s
    cards = []
    for v, pal in icons.MEDICAL.items():
        imgs = [f(pal).img for _, _, f in icons.MEDICAL_ITEMS]
        row = slot_row(imgs, k)
        alt = captioned(slot_row([icons.pill_bottle(pal).img], k), '止痛片·瓶装（备选形状）')
        names = text_img('绷带 · 止血带 · 止痛片', 12 + s, MUTED)
        cards.append(card(f'{v}  {pal["name"]}', MED_NOTES[v], vstack([hstack([row, alt], gap=16, align='top'), names], gap=6), s))
    return section('医疗物品图标（apoc-medical）',
                   '16×16，光从左上来，描边用所描物体的深色（不是纯黑），每样最多一个强调色。灰底是原版物品格的颜色；下排是 1 倍和 2 倍，看实际大小下认不认得出。'
                   '形状三版相同，换的是配色；止痛片另给了“药瓶”这个形状备选。', cards, s)


def hud_section(s: int) -> Image.Image:
    k = 3 + s
    cards = []
    notes = {
        'A': '常规：绿 → 黄 → 红（现在 HUD 用的就是这套），出血是红色。一眼就懂，但红绿灯色和灰暗的世界不太搭。',
        'B': '灰烬：方解石白 → 琥珀 → 余烬橙，失能是炭黑；出血是灰色。最贴“血 → 灰”，但健康和轻伤之间对比较弱。',
        'C': '魔力：淡蓝白 → 蓝紫 → 紫，出血是魔力蓝。和术式核、发光裂纹同一色系，最有辨识度。',
    }
    for v in 'ABC':
        m = upscale(hud.mock(v).img, k)
        legend = []
        for kind, name in (('bleed', '出血'), ('fracture', '骨折'), ('burn', '烧伤'), ('pain', '疼痛')):
            g = upscale(hud.glyph(kind, rgb(hud.WOUND_COLOURS[v][kind])).img, k)
            legend.append(hstack([g, text_img(name, 13 + s, TEXT)], gap=6, align='center'))
        scale = []
        for f, heavy, label in ((1.0, False, '完好'), (0.7, False, '轻伤'), (0.45, True, '重伤'), (0.15, True, '重伤·危'),
                                (0, True, '失能'), (-1, False, '致命伤')):
            sw = Image.new('RGBA', (8 * k, 8 * k), hud.state_colour(v, max(0, f), heavy, f == 0 and heavy, f < 0))
            scale.append(captioned(sw, label, 11 + s))
        bars = vstack([text_img('倒地 / 扶人进度条', 12 + s, MUTED),
                       upscale(hud.bar(0.62, rgb(P.HEALTH_SCHEMES[v]['ramp'][-1])).img, max(2, k - 1))], gap=4)
        right = vstack([vstack(legend, gap=6), hstack(scale, gap=6, align='top'), bars], gap=12)
        cards.append(card(f'{v}  {P.HEALTH_SCHEMES[v]["name"]}', notes[v], hstack([m, right], gap=16, align='top'), s))
    return section('身体状态 HUD（apoc-medical，一部分）',
                   'GUI 精灵，1 像素 = 1 个 GUI 像素：七个部位的白色遮罩（代码按状态上色）、给它们立体感的明暗层、轮廓；伤势记号 5×5；九宫格底板；进度条。'
                   '人形从背后看（你的左臂在左边），和现在的 HUD 一致。示例状态：胸部轻伤带疼痛、腹部重伤出血、左臂骨折、左腿失能出血加烧伤。旁边的伤势列表是游戏字体的文字，见游戏内截图。',
                   cards, s)


TRADE_NOTES = {
    'A': '铜徽：铜币压着方舟的环纹。最直观，“币”就是币。',
    'B': '晶券：铜夹夹着一片紫水晶，钱就是储存的魔力。和魔导设定最贴，但小图标里形状不如硬币好认。',
    'C': '票据：方解石纸印铜色花边和印章（策划案“界面”里的票据）。有末世配给的味道。',
}


def trade_section(s: int) -> Image.Image:
    k = 3 + 2 * s
    cards = []
    for v, title in trade.VERSIONS:
        imgs = [trade.icon(v, n).img for n, _ in trade.ICONS]
        big = hstack([captioned(pad(upscale(i, k), k, SLOT), label, 11 + s) for i, (_, label) in zip(imgs, trade.ICONS)], gap=4, align='top')
        small = hstack([pad(i, 1, SLOT) for i in imgs], gap=3)
        cards.append(card(f'{v}  {title}', TRADE_NOTES[v], vstack([big, small], gap=8), s))
    return section('交易点图标（apoc-trade）',
                   '回收站和货架界面锁定格里的图标，现在借的是原版物品（金锭、绿宝石、纸、钟、箭、灰染料、屏障、灰玻璃板），外加交易点本身的标记。'
                   '三版的区别是“钱长什么样”，其余图标跟着它的颜色走。界面是原版箱子界面、客户端不装 trade 也能开，所以换图标要定一条交付方式（见 PR 说明）。',
                   cards, s, per_row=2)


SECTIONS = {
    'palette': palette_section,
    'infected': infected_section,
    'loot_container': loot_section,
    'landing_pod': pod_section,
    'medical_icons': medical_section,
    'body_hud': hud_section,
    'trade_icons': trade_section,
}


def page(title: str, subtitle: str, body: Image.Image) -> Image.Image:
    head = vstack([text_img(title, 30, TEXT, bold=True), text_img(subtitle, 15, MUTED, width=max(body.width, 900))], gap=6)
    content = vstack([head, body], gap=24)
    out = Image.new('RGBA', (content.width + 64, content.height + 64), BG)
    out.alpha_composite(content, (32, 32))
    return out


def overview() -> Image.Image:
    s = 0
    parts = [SECTIONS[n](s) for n in ('infected', 'loot_container', 'landing_pod', 'medical_icons', 'body_hud',
                                       'trade_icons', 'palette')]
    return page('M1 美术样张 · 第一阶段（#83）',
                '全部由 tools/art 的代码绘制（Python + Pillow），每样给 A/B/C 几个方向供负责人选。预览按游戏的模型和贴图布局渲染，'
                '游戏内实拍见 docs/art/samples/ingame/。', vstack(parts, gap=36))


def single(name: str, title: str) -> Image.Image:
    return page(title, '放大版；总览见 overview.png。', SECTIONS[name](1))
