package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.gametest.IcebreakerGameTests.Ship;
import dev.apoc.facility.site.KeycardDrop;
import dev.apoc.facility.site.Site;
import dev.apoc.facility.site.SiteKeys;
import dev.apoc.facility.site.Sites;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What stands in the icebreaker under her main deck and aft (tools/structures/icebreaker_below.py), in the one the game made for {@link IcebreakerGameTests}, whose numbers
 * these are. What each box is worth, and that all of it can be got at, the script checks.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class IcebreakerBelowGameTests {
    private static final String EMPTY = "gametest/empty";
    /** Doors anybody opens: those of her rooms, and the hut's in the hold. */
    private static final Set<ResourceLocation> HANDLED = Set.of(ApocFacility.id("ship_door"), ApocFacility.id("shipping_container_door"));
    private static final ResourceLocation STORES = ApocFacility.id("ship_stores"), CUSTOMS = ApocFacility.id("industrial_customs");

    /** A room's clear inside, from where one stands to under its ceiling, and how many boxes are in it. */
    private record Room(int x0, int x1, int y0, int y1, int z0, int z1, int boxes) {
        Iterable<BlockPos> in(Ship ship) {
            return BlockPos.betweenClosed(ship.at(x0, y0, z0), ship.at(x1, y1, z1));
        }
    }

    private static final Map<String, Room> ROOMS = new LinkedHashMap<>();
    /** Where somebody is to get to from the head of the stair before the plant, and of that behind it. */
    private static final Map<String, BlockPos> FORWARD = new LinkedHashMap<>(), AFT = new LinkedHashMap<>();
    /** Where infected may come up: the markers of icebreaker_below.py. */
    private static final List<BlockPos> MARKERS = List.of(new BlockPos(30, -1, 0), new BlockPos(58, -1, 0), new BlockPos(67, 4, 0), new BlockPos(128, -6, 0), new BlockPos(135, -1, 4),
            new BlockPos(116, 4, 5), new BlockPos(119, 9, 1));

    static {
        ROOMS.put("the diesels", new Room(44, 60, -6, -3, -10, 10, 2));
        ROOMS.put("the ballast pumps", new Room(62, 80, -6, -3, -10, 10, 1));
        ROOMS.put("the turbine hall", new Room(119, 132, -6, -3, -10, 10, 2));
        ROOMS.put("the fore hold", new Room(24, 41, -1, 7, -12, 12, 6));
        ROOMS.put("the rice store", new Room(43, 53, -1, 2, 3, 12, 0));
        ROOMS.put("the batteries", new Room(43, 56, -1, 1, -12, -3, 1));
        ROOMS.put("the crew's room", new Room(61, 71, -1, 2, -12, -8, 2));
        ROOMS.put("the crew's room by the plant", new Room(73, 80, -1, 2, -2, 10, 2));
        ROOMS.put("the duty room", new Room(118, 125, -1, 2, 4, 10, 1));
        ROOMS.put("the motors", new Room(134, 145, -1, 2, -11, 11, 2));
        ROOMS.put("the bosun's store", new Room(14, 22, 4, 7, -9, 9, 2));
        ROOMS.put("the control room", new Room(45, 58, 4, 6, -11, -5, 4));
        ROOMS.put("the bath", new Room(43, 53, 4, 7, 3, 12, 1));
        ROOMS.put("the suits", new Room(61, 65, 4, 7, 3, 12, 2));
        ROOMS.put("the dive store", new Room(113, 121, 4, 7, -12, -4, 2));
        ROOMS.put("her store", new Room(125, 129, 4, 6, -9, -5, 5));
        ROOMS.put("the after crew's room", new Room(113, 118, 4, 7, 2, 11, 2));
        ROOMS.put("the steering gear", new Room(135, 149, 4, 7, -9, 9, 1));
        ROOMS.put("the workshop", new Room(114, 125, 9, 11, -9, 9, 3));
        ROOMS.put("the hangar", new Room(114, 132, 13, 17, -6, 6, 1));

        FORWARD.put("the diesels", new BlockPos(56, -6, 0));
        FORWARD.put("the ballast pumps", new BlockPos(73, -6, 7));
        FORWARD.put("the fore hold", new BlockPos(31, -1, -5));
        FORWARD.put("the hut in it", new BlockPos(37, 0, -9));
        FORWARD.put("the rice store", new BlockPos(46, -1, 10));
        FORWARD.put("the cold store", new BlockPos(52, -1, 9));
        FORWARD.put("the batteries", new BlockPos(54, -1, -5));
        FORWARD.put("the crew's room", new BlockPos(66, -1, -10));
        FORWARD.put("the crew's room by the plant", new BlockPos(76, -1, 2));
        FORWARD.put("the bosun's store", new BlockPos(20, 4, 0));
        FORWARD.put("the bath", new BlockPos(51, 4, 9));
        FORWARD.put("the suits", new BlockPos(63, 4, 9));
        AFT.put("the turbine hall", new BlockPos(122, -6, 1));
        AFT.put("the duty room", new BlockPos(122, -1, 7));
        AFT.put("the motors", new BlockPos(143, -1, 3));
        AFT.put("the dive store", new BlockPos(117, 4, -7));
        AFT.put("the after crew's room", new BlockPos(116, 4, 6));
        AFT.put("the steering gear", new BlockPos(137, 4, 3));
        AFT.put("the workshop", new BlockPos(120, 9, 1));
        AFT.put("the hangar", new BlockPos(120, 13, 1));
    }

    private IcebreakerBelowGameTests() {}

    /** Loads her, does {@code test} once she ticks, and lets go of her. */
    private static void aboard(GameTestHelper h, BiConsumer<GameTestHelper, Ship> test) {
        Ship ship = IcebreakerGameTests.ship(h);
        ship.load(true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet")).thenExecute(() -> {
            try {
                test.accept(h, ship);
            } finally {
                ship.load(false);
            }
        }).thenSucceed();
    }

    /**
     * Thirty-three boxes in the open and nine behind locks: four in the control room, where one may hold a gold badge, and five in her store, one of them a crate and no more, for
     * raid puts her fuel into crates (its {@code loot_prize/ship_fuel.json}). In the open there may be her key and no badge.
     */
    @GameTest(template = EMPTY, batch = "icebreaker_boxes", timeoutTicks = 2000)
    public static void whatIsBelowAndBehindWhichLock(GameTestHelper h) {
        aboard(h, (t, ship) -> {
            Site site = Sites.at(ship.level(), ship.at(120, 4, -1)).orElseThrow(() -> new AssertionError("she is no place"));
            int open = 0, shut = 0;
            for (var room : ROOMS.entrySet()) {
                ResourceLocation lock = room.getKey().equals("the control room") ? CUSTOMS : room.getKey().equals("her store") ? STORES : null;
                List<BlockPos> boxes = new ArrayList<>();
                for (BlockPos p : room.getValue().in(ship)) if (KeycardGameTests.isContainer(ship.level().getBlockState(p))) boxes.add(p.immutable());
                t.assertTrue(boxes.size() == room.getValue().boxes(), "in " + room.getKey() + " there are " + boxes.size() + " boxes");
                for (BlockPos box : boxes) {
                    var behind = SiteKeys.locksRound(ship.level(), site, box).stream().flatMap(l -> l.allowedCategories().stream()).collect(Collectors.toSet());
                    t.assertTrue(lock == null ? behind.isEmpty() : behind.size() == 1 && behind.contains(lock), "a box in " + room.getKey() + " is behind " + behind);
                    Map<Object, Double> cards = KeycardDrop.at(ship.level(), box).stream().collect(Collectors.toMap(KeycardDrop::card, KeycardDrop::chance));
                    t.assertTrue(cards.equals(lock == CUSTOMS ? Map.of(FacilityItems.INDUSTRIAL_MASTER_CARD.get(), 0.08) : Map.of()), "in a box in " + room.getKey() + " there may be " + cards);
                    t.assertTrue(SiteKeys.roomsFor(ship.level(), site, box).equals(lock == null ? List.of(STORES) : List.of()), "a box in " + room.getKey() + " may hold keys to " + SiteKeys.roomsFor(ship.level(), site, box));
                }
                if (lock == STORES) {
                    long crates = boxes.stream().map(p -> BuiltInRegistries.BLOCK.getKey(ship.level().getBlockState(p).getBlock()).getPath()).filter(n -> n.equals("shipping_crate") || n.equals("pallet_cargo")).count();
                    t.assertTrue(crates == 1, "in her store there are " + crates + " crates");
                }
                if (lock == null) open += boxes.size(); else shut += boxes.size();
            }
            t.assertTrue(open == 33 && shut == 9, open + " boxes in the open, " + shut + " behind locks");
        });
    }

    /** With her doors open, who is two blocks tall and climbs no ladder gets from the head of the stairs into every room that is not locked. */
    @GameTest(template = EMPTY, batch = "icebreaker_below_walk", timeoutTicks = 2000)
    public static void downTheStairsIntoEveryRoom(GameTestHelper h) {
        aboard(h, (t, ship) -> {
            List<BlockPos> doors = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(ship.at(14, -6, -14), ship.at(150, 14, 14))) {
                if (HANDLED.contains(BuiltInRegistries.BLOCK.getKey(ship.level().getBlockState(p).getBlock()))) doors.add(p.immutable());
            }
            t.assertTrue(doors.size() > 50, "she has " + doors.size() / 2 + " doors");
            set(ship, doors, true);
            try {
                FORWARD.forEach((name, to) -> IcebreakerGameTests.walks(t, ship, new BlockPos(56, 9, 3), to, "to " + name));
                AFT.forEach((name, to) -> IcebreakerGameTests.walks(t, ship, new BlockPos(128, 9, 3), to, "to " + name));
            } finally {
                set(ship, doors, false);
            }
        });
    }

    private static void set(Ship ship, List<BlockPos> doors, boolean open) {
        for (BlockPos p : doors) ship.level().setBlock(p, ship.level().getBlockState(p).setValue(DoorBlock.OPEN, open), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** She has no power: nothing in these rooms gives light. */
    @GameTest(template = EMPTY, batch = "icebreaker_dark", timeoutTicks = 2000)
    public static void nothingBurnsBelow(GameTestHelper h) {
        aboard(h, (t, ship) -> {
            for (var room : ROOMS.entrySet()) {
                for (BlockPos p : room.getValue().in(ship)) {
                    BlockState there = ship.level().getBlockState(p);
                    t.assertTrue(there.getLightEmission(ship.level(), p) == 0, "in " + room.getKey() + " " + there + " burns at " + p.toShortString());
                }
            }
        });
    }

    /** Where raid's markers stand (they are not here without it) there is room for one of theirs, and round it. */
    @GameTest(template = EMPTY, batch = "icebreaker_markers", timeoutTicks = 2000)
    public static void roomForThoseWhoAreBelow(GameTestHelper h) {
        aboard(h, (t, ship) -> {
            for (BlockPos marker : MARKERS) {
                for (int a = -1; a <= 1; a++) {
                    for (int b = -1; b <= 1; b++) {
                        BlockPos feet = ship.at(marker.getX() + a, marker.getY(), marker.getZ() + b);
                        t.assertTrue(ship.level().noCollision(EntityType.ZOMBIE.getSpawnAABB(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5)), "no room for one at " + marker.offset(a, 0, b).toShortString());
                    }
                }
                BlockPos floor = ship.at(marker.getX(), marker.getY() - 1, marker.getZ());
                BlockState under = ship.level().getBlockState(floor);
                t.assertTrue(under.isValidSpawn(ship.level(), floor, EntityType.ZOMBIE) && under.getDestroySpeed(ship.level(), floor) >= 0, "nobody comes up on " + under + " at " + marker.toShortString());
                t.assertTrue(ship.most(marker.getX(), marker.getY(), marker.getZ()) == 0, "the dose reaches " + marker.toShortString());
            }
        });
    }
}
