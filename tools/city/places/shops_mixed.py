"""The houses of the other lots in other company and other colours, so that a street does not repeat itself by twos."""
from kits.shops import row
from places.shops_broken import broken, sweets
from places.shops_burnt import burnt, liquor
from places.shops_cafe import cafe, tobacco
from places.shops_chemist import chemist, greengrocer
from places.shops_iron import electrician, ironmonger
from places.shops_inn import butcher, inn
from places.shops_mansion import barber, mansion
from places.shops_noodles import books, ramen, snacks

TOWNS = {"shops": 14, "centre": 3, "homes": 2}


def places():
    yield row("shops_mixed_1", [butcher(11, "town_tile_white", "mall_cladding_green"), mansion(11, "town_plaster_ochre", "blue")], 11, "a butcher's, flats over a clothes shop", fronts=False)
    yield row("shops_mixed_2", [barber(12, "town_plaster_ochre", "mall_cladding_red"), inn(12, "town_plaster_grey", "roof_tile_grey")], 12, "a barber's, an inn", fronts=False)
    yield row("shops_mixed_3", [greengrocer(13, "town_plaster_white", "roof_tile_grey"), liquor(13, "town_wood_siding", "roof_tile_grey")], 13, "a greengrocer's, a liquor store in timber")
    yield row("shops_mixed_4", [electrician(14, "town_plaster_ochre", "mall_cladding_green"), sweets(14, "town_corrugated_rust", "roof_tin_red")], 14, "an electrician's, a sweet shop")
    yield row("shops_mixed_5", [burnt(15, "town_wood_siding", "roof_tin_red"), chemist(15, "town_plaster_ochre", "blue")], 15, "a burnt house, a pharmacy")
    yield row("shops_mixed_6", [cafe(16, "town_plaster_ochre", "green"), tobacco(16, "town_wood_siding", "roof_tile_grey"), barber(16, "town_tile_white", "mall_cladding_yellow")], 16, "a café, a tobacconist, a barber's")
    yield row("shops_mixed_7", [butcher(17, "town_plaster_ochre", "mall_cladding_ivory"), tobacco(17, "town_plaster_white", "roof_tin_red"), snacks(17, "town_tile_white")], 17, "a butcher's, a tobacconist, three bars one over the other")
    yield row("shops_mixed_8", [books(18, "town_plaster_white", "roof_tin_red"), cafe(18, "town_tile_white", "blue"), ramen(18, "town_wood_siding", "green")], 18, "books, a café, noodles")
    yield row("shops_mixed_9", [ironmonger(19, "town_corrugated_blue", "roof_tin_red"), broken(19, "town_plaster_white", "mall_cladding_blue")], 19, "an ironmonger's, three storeys with their corner down")
