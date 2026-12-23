"""Lots for the street corners: the house at the end has a second front round the corner. The engine does not say which lot stands at a corner; elsewhere
the strip beside the second front is a slit between two houses."""
from kits.shops import corner, row
from lib.canvas import E, W
from places.shops_burnt import liquor
from places.shops_cafe import cafe
from places.shops_chemist import chemist, greengrocer
from places.shops_iron import electrician
from places.shops_inn import butcher
from places.shops_mansion import barber, mansion

TOWNS = {"shops": 8, "centre": 3}


def places():
    yield row("shops_corner_1", [corner(chemist(7), W, "   GgGGG==\n   GgGGG==\n   XgGGG==", "   ss  s", "shop_sign_pharmacy"), barber(7, "town_plaster_ochre", "mall_cladding_ivory")], 7, "a pharmacy at the corner, a barber's", fronts=False)
    yield row("shops_corner_2", [barber(8, "town_wood_siding", "mall_cladding_green"), corner(electrician(8, "town_tile_white", "mall_cladding_red"), E, "   ==%GGgG\n   ==%GGgG\n   ==%XXgG", "   rrr rr", "shop_sign_electric")], 8, "a barber's, an electrician's at the corner", fronts=False)
    yield row("shops_corner_3", [corner(liquor(7, "town_plaster_grey"), W, "   ===GG%\n   ===GG%\n   ===XX%", "   ss ss", "shop_sign_liquor"), butcher(7, "town_plaster_white", "mall_cladding_blue")], 9, "a liquor store at the corner, a butcher's", fronts=False)
    yield row("shops_corner_4", [cafe(9, "town_tile_brown", "red"), corner(mansion(9, "town_plaster_ochre", "green"), E, "       GG\n       GG\n       XX", "     s", None)], 10, "a café, flats over a clothes shop at the corner", fronts=False)
