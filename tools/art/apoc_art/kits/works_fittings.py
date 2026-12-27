"""What the small factories lacked: their names, painted large on the tin over a gate or screwed to a gatepost, and what joins a
wire to a transformer."""
from __future__ import annotations

from ..marks import bolt
from ..marks import runs as weep
from ..materials import tone
from . import makes
from .works import Solid
from .signs import Sign, _advert, bleach, flake, letters, worn

LIME = '#c4c0ae'


@makes('wall_advert_ironworks')
def wall_advert_ironworks(k):
    """Five letters nearly two blocks high, brushed onto the tin with a stencil's edge; what the rust took from under them is gone."""
    def paint_(p):
        w, h = p.w, p.h
        m = letters(p, '汐見鉄工所', w / 2, 2, 56, 'k', fit=w - 12, fat=.5)
        p.fill(tone(LIME), .56); p.lift((p.cloud(22, 'b', octaves=3) - .5) * .1)
        p.lift(-p.every(4, 1.1, 'x') * .06)                             # over the ribs of the sheet
        weep(p, tuple(range(14, int(w), 23)), 20, (12, 34), (2, 5), '#7a5a47', .5)
        bleach(p, .3, 'top')
        p.cut((m < .5) * 1.0)
    _advert(k, 'wall_advert_ironworks', 9, 2, paint_, left=.86)


@makes('substation_plate')
def substation_plate(k):
    """The power company's: enamel on iron, black on white, two letters gone rusty at the screws that hold it."""
    s = Sign('substation_plate')

    def face(p):
        w, h = p.w, p.h
        p.lift((p.cloud(30, 'milk', octaves=2) - .5) * .05)
        rim = p.box(2.4, 2.4, w - 2.4, h - 2.4) - p.box(4, 4, w - 4, h - 4)
        p.lay(tone('#454a52'), worn(p, rim, .08, 'rim'), .4)
        p.lay(tone('#3a3d42'), worn(p, letters(p, '汐見変電所', w / 2, 10, 20.5, 'k', down=True, fit=h - 24, squeeze=1.3), .02, 'name'), .3)
        for y in (6.6, h - 6.6): bolt(p, w / 2, y, 1.5)
        flake(p, 4, .2, 'plate', at=((w / 2, 5, 4), (w / 2, h - 5, 5), (w - 2, h * .62, 5)), sides=(.6, .8, .8, 1.3))
        weep(p, (w / 2 - 1, w / 2 + 2, w - 5), h - 8, (4, 8), (2, 3), strength=.5), weep(p, (w / 2,), 8, (14, 24), (2, 4), strength=.35)
        bleach(p, .22, 'top')
    s.box((3.4, 1.6, 15.1), (12.6, 31, 16), 'tin:#b9b8ac', skip=('south',), on={'north': face}, detail=2)
    s.box((3, 1.2, 15.5), (13, 31.4, 16), 'browned', skip=('south',))
    k.big('substation_plate', (1, 2, 1), s, shape=[(3, 1, 14, 13, 31, 16)])


@makes('transformer_leads')
def transformer_leads(k):
    """Laid over a {@code transformer_unit} that looks the same way: a clamp the wire from above ends in, a lead from it down to each
    bushing that still stands, and the one to the third, which snapped, hanging free. It reaches down into the cells of the transformer."""
    s = Solid('transformer_leads', ground=False, even=True)
    top, clamp = 16, 6.2
    s.tube([(16, top, 8), (16, clamp + 1.6, 8)], .75, 'rubber', sides=4)
    s.box((14.9, clamp - .6, 6.9), (17.1, clamp + 1.6, 9.1), 'zinc', on={'side': lambda p: (bolt(p, p.w * .3, p.h * .5, .8), bolt(p, p.w * .7, p.h * .5, .8))})
    s.tube([(16, clamp, 8), (16.1, 2.4, 7.7), (16, -1.6, 7), (16, -5.2, 6.4)], .5, 'rubber', sides=5)
    s.tube([(15.2, clamp, 8), (13.2, 5.0, 7.8), (11.7, 1.6, 7.2), (11.4, -2, 6.6), (11.4, -5.2, 6.4)], .5, 'rubber', sides=5)
    s.tube([(16.8, clamp, 8), (18.6, 5.2, 7.6), (20.2, 2.2, 7.0), (20.6, -1.4, 5.8), (20.2, -4.2, 4.8)], .5, 'rubber', sides=5)
    s.tube([(20.2, -4.2, 4.8), (20.0, -5.4, 4.4)], .28, 'copper', sides=4)
    k.big('transformer_leads', (2, 1, 1), s, shape=[])
    k.show('leads on a transformer', *[(f'transformer_unit[facing=north,part={n}]', n % 2, n // 2, 0) for n in range(4)], *[(f'transformer_leads[facing=north,part={n}]', n, 2, 0) for n in range(2)])
