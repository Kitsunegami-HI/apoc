# The towns' generator

Houses, streets and highways of the towns are drawn here in Python and written out as data for The Lost Cities ("the engine"),
under `apoc-city/src/main/resources/data/apoc_city/lostcities/`. **Never edit those files**: change what draws them and run `build`.
A second `build` changes nothing.

```
python -X utf8 tools/city/city.py look shop_pair_1                   check a place and draw it: front, street, air, back, floors
python -X utf8 tools/city/city.py look shop_pair --only front,rooms  all variants of a file; rooms = the view inside every door
python -X utf8 tools/city/city.py look shop_pair_1 --from 4,2.6,18 --to 4,3,5     from where you like
python -X utf8 tools/city/city.py district 1 --town market_core      a made-up piece of town, from the air and along its streets
python -X utf8 tools/city/city.py roads minor/straight               all versions of a road (minor main alley highway front other)
python -X utf8 tools/city/city.py build                              check everything, write the data (check: the same, not written)
```

Python 3 is all it needs, with Minecraft's own client jar in the Gradle cache (built once) and Git Bash for the pictures. Pictures go to
`$CITY_SHOTS`, or `<temp>/apoc-city`. A place takes about five seconds, a district ten.

## Your first place

Make `places/<name>.py`. That is all: it is found by itself, nobody else's file has to change.

```python
from lib.canvas import E, N, S, W, Place

TOWNS = {"shops": 4, "homes": 1}        # how often, on which kinds of lot; shared out among the file's variants

def places():
    for i, wall in enumerate(("town_plaster_grey", "town_wood_siding")):
        p = Place(f"tobacconist_{i + 1}", seed=i, about="one room and a hatch")
        p.ring(4, 4, 11, 13, 1, 6, wall)                       # four walls, x 4..11, z 4..13, y 1..6
        p.flat_roof(4, 4, 11, 13, 6, rim=wall)
        p.doors(5, 1, 13, S, "shop_door_glass", open=True)     # over the wall that is there
        p.window(8, 2, 13, S, 3, 2, "window_sliding", ["broken", "whole", "boarded"])
        p.back(10, 1, 5, N, "tansu"); p.back(8, 1, 5, N, "cardboard_boxes")      # against the north wall
        p.door(6, 1, 4, N, "apartment_door")                   # the way out at the back
        yield p
```

`places/shop_pair.py` is the pattern for one lot: two houses, each a canvas of its own, put together in six ways.
`places/yokocho.py` is the pattern for several: eight houses round a lane of its own.

## Axes

x runs west to east, z north to south, y up. **The front looks south**, the generator makes the other three directions. One lot is 16 by 16.
y 0 is the ground itself; one stands at y 1. **A storey is 6 high**: floors lie at y 0, 6, 12, 18, one walks at 1, 7, 13, 19. The engine puts
buildings together in slices of 6, but a drawing need not know: only keep it under 60.

A turn is so many quarters clockwise, seen from above: `paste(house, x, y, z, turn=1)` makes a south front look west, 3 east.

## Words

Blocks go by short names, ours before vanilla's: `kei_car`, `window_sliding[facing=south,condition=broken]`. A wrong name or state stops
the run and says what there is. All blocks of the towns: `apoc-facility/src/main/resources/assets/apoc_facility/blockstates`.

| | |
|---|---|
| `put` `fill` `clear` `ring` `row` `swap` | a cell, a box, a box of air, four walls, a line, one block for another in a box |
| `back(x, y, z, side, name)` | with its back to that side: furniture at a wall, and all that hangs on one (downpipe, awning, railing, meter) |
| `big(x, y, z, name, facing)` | a thing of several cells, whole: car, bed, shop sign, vending machine. x, z is its north-west corner whichever way it looks |
| `door` `doors` `window` `shutter` | whole ones. `window` and `shutter` replace the wall where they stand; how each pane fared is a list |
| `stairs` `stairs_u` `ladder` | one flight up a storey (6 steps, the ceiling over it cleared); one that turns and ends where it began, for `repeat`; a ladder |
| `flat_roof` `gable_roof` `shed_roof` | with upstand and cap; two slopes and filled gables; one slope |
| `paste` `cut` `mirrored` `repeat` | another canvas, a piece of one, left for right, a storey over again |
| `wear` | patches of the worn look of a wall. Age comes in patches, not in single blocks |
| `crumble` `rubble` | a ragged bite out of the building, with all that then hangs in the air; a heap where it came down |
| `box` `marker` | a loot container, for what no furniture is; where monsters may stand up |
| `note("closed", …)` `note("float", …)` | tells the checker: nobody is meant in here (a loft); this hangs on purpose (wires) |
| `mix((3, "a"), (1, "b"))` | instead of a block: the engine draws one for every building it puts up. For single blocks only |
| `p.rng` | dice that fall the same way every time. Use no others |

## What a place must be

- **Its front row is pavement.** Keep z 15 (z 31 on two lots) free of walls: signs, awnings, balconies, a board, a planter stand there. What
  stands before a house, four deep, is made for it by itself (*Frontages*, below): keep every way out clear and 1 to 3 wide.
- Do not fill the whole width with one wall. Two or three houses to a lot, four to eight wide, each with its own height, roof, awning, sign.
  One wall a house, one strong colour a house at most. Blank walls at the back and between houses only.
- **A lot at a corner shows its flank to the side street.** Give the outer flanks a few small windows. Pipes, meters, vents, an old painted
  advert, tin patches, ivy come by themselves (`kits/flank.py`), wherever a wall is blank for three by three or more; and a front of shops
  with room for it gets signs until it has three (`BLADES` there). Look at `--only street` before you hang your own.
- Way in from the street, a second one if there is room, stairs to every storey. No sealed rooms. A floor with nothing in it must be seen to
  be empty from its door.
- 4 to 7 things to search a lot on average over your variants, 12 at most, what the room would have. No guns in the furniture. One spawn
  marker at most, chance .25 or less. Which blocks can be searched is decided in apoc-facility (`apoc_raid/searchable_block`); cars, drink
  machines, fridges, washing machines, chests of drawers, tills and boxes all can.
- Vanilla blocks only where we have none: a chain, water. Vanilla's own grass, leaves, logs, planks,
  terracotta and black stones are all louder than ours; the checker says so.
- Several looks of one plan are cheap: four to six variants a file, or a street shows the same house twice.

## What to build it of

| | |
|---|---|
| ground | `town_turf`, `town_soil`, `road_gravel_shoulder`, in patches (`yard`, `patch` in `kits/outskirts.py`, `sod` in `kits/homes.py`). World generation plants nothing on them. Only the outermost ring of a place out in the country keeps some `grass_block`, to go over into the land |
| trees | `tree()` of either kit: `town_trunk[axis]`, 10 of 16 thick (two by two make one old tree; lying ones are thinner, for boughs), under `town_leaves`, here and there `town_leaves_withered`, `town_leaves_pine` at a shrine. A log on the ground is `pier_piling[axis=x]` |
| hedges | `garden_hedge`, the lowest one on the ground |
| posts, beams | `timber_post[axis]`, `steel_post[axis]`, burnt ones `burnt_beam[axis]`. Each joins **every** neighbour of its own kind: a beam is posts lying down between two standing ones, and two frames that have nothing to do with each other want a block between them |
| what has burnt | `burnt_siding` for walls and floors, `burnt_beam` for what stood in them. Masonry stays masonry |
| stairs and floors of wood | `town_wood_stairs`, `town_wood_slab`, `town_wood_siding`; `stairs` takes them by itself |
| `pachinko_machine` `vending_machine` `display_cooler` | two high; `put`, `fill` and `back` set the upper half by themselves |
| `wall_number[face=wall,facing,number]` | 2 wide and 3 high about the block it hangs in; wants plain wall behind all of it. Two of them two blocks apart make a number of two digits |
| `barber_pole[facing]` | `back`, beside the door, two up |

## What the checker says

`ERROR` keeps a place out of the game, `note` is for you to weigh.

| | |
|---|---|
| `X lacks its cell` | something was put over half a bed. Use `big` last, or move it |
| `stands on`, `hangs from nothing`, `has nothing behind it`, `hang in the air` | as it says; after `crumble` this is done for you |
| `no way for a player into a room at …` | the stairs end under a ceiling, a door has a desk behind it, two high is not free |
| `enemies cannot come to …` | they are two blocks high and take no ladders |
| `one can fall to … and not come out` | a yard with no gate, a shaft |
| `X cannot be got at` | no one can stand near it and see it |

It walks the place in quarter blocks, as one 2 high, from the pavement. A player may also climb, jump and fall seven blocks.

It knows a block of ours by its file under `assets/apoc_facility/shapes`, or by `lib/shapes.json`: a new block without such a file, or one of several
cells, has to be added there (its boxes in sixteenths, front to the north; width, height, depth). What it does not know it takes for a full block.

A place that stands back behind a garden or a yard says `Place(…, fronts=False)`: then no roof is hung out over the pavement before it.

## Several lots

`Place(name, lots=(2, 1))`, up to 3 by 3, drawn as one canvas. The engine places them first, single lots fill the rest. An alley narrower than
the streets of the town is made inside such a place, open to the pavement at the front.

## Kinds of lot, kinds of town

A place says in `TOWNS` how often it comes on each **kind of lot**: `shops`, `homes`, `centre` (offices, hotels, the town hall), `edge` (works, yards,
fields). The weights are against all other places of that kind.

A **town** is one of four, in `TOWNS` of `town.py`: `market` (an old shopping town, the most common), `station` (offices and hotels on the wide roads), `estate`
(blocks of flats, gardens, fields), `works` (terraces, sheds, yards). Each has three belts: `_core` in the middle, the town itself, `_ring` round it, all of one
citystyle each (`market_core`, `market`, `market_ring`). A belt says what its lots are (`of`: 65 % shops, 35 % homes), how many have a building at all
(`built`; of two open ones side by side one is built on all the same), what comes there more often than it says itself (`more`), and whether its smaller
streets are lanes (`lanes`: in the middle of all but the estate). Where a belt ends is `cityStyleThreshold` in `apoc_town.json`: the ring is where a town reaches less than that, the core where it is as near to 1.

The engine draws a building for a lot whatever is round it; apoc-city (`Lots`) draws again until it suits:

- A lot no road touches stays open. A house is turned to the widest road beside it.
- What `WIDE` in `town.py` names stands on the widest roads only.
- A house with a second front round the corner (`Place.corner`, set by `corner()` in `kits/shops.py`) comes only where two streets meet, on every other such lot.
- No house has one like it within two lots; no place of several lots has one within its square of ten by ten chunks, but for `ROWS` (flats, sheds).

`WORTH` in `town.py` names the places where more is to be had than in a town at large, and by how much (apoc-raid's `loot_value`).

**Out in the country**: `SCATTERED = {"<place>": weight}` in a place's file puts that place of one lot beside no street at all, on ground that is level
enough, some 300 blocks apart. The pavement before it becomes grass (`wild` in `kits/outskirts.py`). apoc-city keeps them off other structures.

## Streets

Every street has a lot of its own, 16 wide. What is seen of that between two fronts:

| | asphalt | beside it |
|---|---|---|
| `main` | 10 | 3 of pavement on each side, a row of things along the wall |
| `minor` | 8, white lines, no pavement | 4 on each side are the frontages |
| `alley` (lanes, dead ends) | 6 to 8 with its gravel | the same |

`streets/roads.py` has the roads. A version is a function under `@road(MINOR, "straight", weight, versions)`; `kit.py` has the bed, the wear, poles,
wires, cars and heaps. A straight one is drawn along x and turned for a road along z; ends, bends, Ts and crossings come all four ways. What
crosses the edge must meet the next: poles stand at x 0, wires run at y 10 and 8. The engine turns a bend or a joining, but the wires of the roads
round it come on the north and the east side always: so these have none themselves, `lines/` has them for each way they may lie, and apoc-city
(`Lines`) lays them over. `lots.py` has the lots without a house; a lot brings its own ground. The check wants a way 2 wide through, and cover at least
every 8 blocks.

**Frontages** (`streets/frontage.py`) are what makes a street of 16 one of 8: garden walls with a gate, bicycle sheds, stalls, a shop grown out over its
pavement. They are strips 4 deep, drawn with the wall in the west. For a house they are made from the house: where one comes out of it (`must`) the strip is
open from the wall to the road, before its shop windows (`seen`) nothing stands higher than a crate. Houses with the same doors share theirs. For all else
there are families: `side` a wall without a door, `lot` an open lot, `bank` the foot of a higher level, `ledge` a drop or the end of town, `corner` where
two of them meet. The ground floor of a house names its own in its part's meta (`lane_e`, `main_e`), apoc-city (`Frontage`) lays them: nothing to do for a
new place, but look at `--only street`. A new sort of thing before a house is a function in `frontage.py` used by `shop`, `home`, `office` or `works`.

**Flanks**: what `kits/flank.py` hangs on a blank wall that stands at the very edge of its lot needs a block of the next one: it is kept in `place.hung` and
written as `front/on/<place>_<side>_<lot>` (meta `wall_e`), which is laid beside the house on a street or an open lot, up to the roof. The district picture shows it.

**Highways** (`highway.py`): decks 12 over the street, piers, bridges. A deck may bring what lies on the street under it (`below`), a fallen slab, a stair;
`roads highway/span` draws both. One with a hole or a fall says so (`tear`): apoc-city (`Breaks`) lays such a one once in ten chunks and whole ones between.
A deck names its piers (`piers`), one with a hatch those with the ladder.

A road has at most `MOST_SOLID` (110) solid blocks in its lowest five layers; a fuller version is drawn, reported and left out of the data. It has at most
`MOST_FINDS` (2) things to search, a frontage 1 (or a pair of drink machines), cars and drink machines first: of the rest some are made such as nobody searches.

**Levels**: a town climbs by 6 from one street to the next at most. A street climbs all along its lot (`slope`), or a flight of steps goes up the wall
(`flight`). A house is as high as the street before its door: what is left of a drop is behind the houses.

## Things the engine does

- Land one block higher than the road is left standing on it: roads are written with a layer of set air over them (`swept`).
- Every kind of town must have a place of several lots, or it breaks. If nobody made one, the generator names a single house as one.
- It breaks buildings from the top: each claims an empty storey more than it has, so only that is lost. Ruins are drawn, with `crumble`.
- An unknown block breaks the whole chunk: apoc-facility and apoc-raid have to be there when a world is made.

## In the game

`./gradlew :apoc-city:runClient -PcityScenes=1,7 -PcityOut=<folder>` makes a world of each seed and photographs the town nearest the spawn; with
`-PcityAt=<chunk x>,<chunk z>` round there. Look for "Error generating chunk" in the log.
`-PcityFind=playground,shops_pachinko` photographs the nearest buildings and open lots of those names instead, from over the way and from above.
`-PcityKind=station` takes the nearest town of that kind, `-PcityTowns=false` makes the same chunks without towns, for the time they take.

What the engine digs and fills round a town, apoc-city sees to (`TownBanks`): the earth gets its grass, a drop of three or more beside a town is walled, ivy
hangs over both, rubble and tetrapods lie before a quay. Where a street that was to lead on ends, `Ways` lays a ramp to the land, or a slip into the water.
Ivy, weeds and litter in the town itself are `worldgen/configured_feature/town_dressing.json`; walls, turf, weeds and scrub of the land round a town, which
goes over into the land's own green within 96 blocks, are `town_banks.json` beside it. Those two are written by hand.
