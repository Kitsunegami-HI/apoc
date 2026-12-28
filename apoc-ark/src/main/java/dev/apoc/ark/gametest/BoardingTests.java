package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatPayloads;
import dev.apoc.ark.boat.BoatPose;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.gametest.BoatTests.Sea;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.WalkableBoats;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Holding the boat, chaining her, coming aboard and walking about there, by the library's contract alone ({@link WalkableBoats}):
 * the game's zombies stand in for the monsters that will ({@link Boarder}). The basin is wide enough for her to turn in at full speed.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class BoardingTests {
    private static final String ROOM = BoatTests.ROOM;
    /** Half the basin: she turns in a circle of 23 blocks from its middle. */
    private static final int BASIN = 36;
    private static final double DECK = BoatShape.DECK;

    private BoardingTests() {}

    private static WalkableBoats boats() {
        return WalkableBoats.get();
    }

    private static Boarder boarder(Sea sea, Vec3 local) {
        return new Boarder(sea.husk(local));
    }

    private static Sea wide(GameTestHelper h) {
        return Sea.with(h, 21, -5, BASIN, BASIN);
    }

    /** As long as it stands on deck it is on it, neither over it nor in it, with room about it. */
    private static void standsRight(Sea sea, Husk husk, String who) {
        Vec3 on = sea.on(husk);
        sea.h().assertTrue(boats().under(husk).orElse(null) == sea.boat(), who + " is not aboard, but at " + on);
        sea.near(DECK, on.y, 1e-3, "the height of " + who);
        Vec3 room = boats().way(husk, husk.position()).orElseThrow().next();
        sea.h().assertTrue(room.subtract(husk.position()).horizontalDistance() < 0.02, who + " is in something at " + on);
    }

    @GameTest(template = ROOM, batch = "boat_held", timeoutTicks = 900)
    public static void eachWhoHoldsHerSlowsHer(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 600);
            sea.after(80, () -> {
                sea.near(8, boat.speed() * 20, 0.01, "her pace with nobody at her side");
                h.assertTrue(!boat.labours(), "her engine labours for nothing");
                Boarder one = boarder(sea, new Vec3(3.2, -0.6, -4));
                Husk husk = (Husk) one.mob();
                double[] off = {0};
                sea.after(3, () -> sea.each(() -> {
                    if (!one.holds) return;
                    off[0] = Math.max(off[0], husk.position().distanceTo(boats().side(boat, husk.position())));
                    h.assertTrue(boats().under(husk).isEmpty() && boats().near(sea.level(), husk.position(), 0.5).orElse(null) == boat, "at her side it is aboard, or not beside her");
                }));
                sea.after(40, () -> {
                    sea.near(4.8, boat.speed() * 20, 0.01, "her pace with one at her side");
                    h.assertTrue(off[0] < 0.02 && sea.on(husk).x > 2.6, "it is " + off[0] + " off her side, at " + sea.on(husk));
                    h.assertTrue(BoatPayloads.seen(husk) != null, "clients are not told where at her side it is");
                    h.assertTrue(boat.labours(), "her engine does not labour");
                    Boarder two = boarder(sea, new Vec3(-3.2, -0.6, 4));
                    sea.after(40, () -> {
                        sea.near(8 * 0.36, boat.speed() * 20, 0.01, "her pace with two at her side");
                        one.holds = false;
                        sea.after(2, () -> {
                            Vec3 went = husk.getDeltaMovement(), way = boat.pose().turnOut(new Vec3(0, 0, 1));
                            h.assertTrue(went.dot(way) > 0.05, "it let go, and stopped dead: " + went);
                        });
                        sea.after(40, () -> {
                            sea.near(4.8, boat.speed() * 20, 0.01, "her pace with one of them gone");
                            h.assertTrue(Aboard.boat(husk) == null && husk.isInWater(), "it let go, and is at " + sea.on(husk));
                            // One that is dead holds nothing.
                            two.mob().hurt(sea.level().damageSources().genericKill(), 1000);
                            sea.after(50, () -> {
                                sea.near(8, boat.speed() * 20, 0.01, "her pace with both gone");
                                h.assertTrue(!boat.labours(), "her engine labours still");
                                husk.discard();
                                sea.done(player);
                            });
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = ROOM, batch = "boat_moored", timeoutTicks = 1400)
    public static void onAChainSheStopsAtItsEndAndSwings(GameTestHelper h) {
        Sea sea = Sea.with(h, 0, 14, BASIN, BASIN);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            Vec3 bottom = boat.position().add(0, -2.5, 0);
            double length = 14, reach = Math.sqrt(length * length - 2.5 * 2.5);
            boolean[] chained = {true};
            double[] most = {0}, jolt = {0};
            int[] inside = {0};
            // A pier across the circle she swings in: she is not drawn into that, nor along it further out than the chain is long.
            for (int y = 0; y < 3; y++) for (int x = -26; x < -7; x++) for (int z = -20; z < -13; z++) Sea.set(sea.level(), sea.middle().offset(x, y, z), Blocks.STONE);
            BoatPose[] was = {boat.pose(), boat.pose()};
            sea.each(() -> {
                if (chained[0]) boats().moor(boat, bottom, length);
                most[0] = chained[0] ? Math.max(most[0], boat.position().distanceTo(bottom)) : most[0];
                jolt[0] = Math.max(jolt[0], boat.pose().minus(was[0]).subtract(was[0].minus(was[1])).horizontalDistance());
                was[1] = was[0];
                was[0] = boat.pose();
                for (double z = -5.8; z <= 5.8; z += 0.4) for (double x : new double[] {-1.8, 1.8}) if (z < 3.8 && chained[0] && sea.level().getBlockState(BlockPos.containing(boat.pose().out(new Vec3(x, 1, z)))).is(Blocks.STONE)) inside[0]++;
            });
            ServerPlayer player = sea.steers(1, 0, 320);
            List<Float> heard = new ArrayList<>();
            Consumer<NoiseEvent> hears = e -> {
                if (e.kind().equals(ApocArk.id("boat_engine")) && e.pos().closerThan(boat.position(), 1)) heard.add(e.loudness());
            };
            sea.after(200, () -> NeoForge.EVENT_BUS.addListener(NoiseEvent.class, hears));
            sea.after(320, () -> {
                NeoForge.EVENT_BUS.unregister(hears);
                h.assertTrue(!heard.isEmpty() && heard.stream().allMatch(far -> far == 48), "her engine pulls at the chain and is heard " + heard);
                sea.near(length, boat.position().distanceTo(bottom), 0.05, "how far she is from what she is chained to");
                h.assertTrue(boat.speed() < 0.02 && jolt[0] < 0.045, "at its end she goes by " + boat.speed() + "; her speed changed by " + jolt[0] + " in a tick");
                h.assertTrue(boat.position().distanceTo(bottom) <= length + 0.02, "she is off its end");
                double z = boat.getZ();
                sea.after(15, () -> {
                    sea.near(z, boat.getZ(), 0.02, "with the engine idle, her place at its end");
                    Vec3 end = boat.position();
                    sea.hold(player, 1, 1, 100);
                    sea.after(101, () -> sea.hold(player, 1, 0, 300));
                    sea.after(400, () -> {
                        h.assertTrue(most[0] <= length + 0.02, "swinging she got " + most[0] + " from it");
                        h.assertTrue(boat.position().distanceTo(end) > 10 && boat.getZ() < sea.middle().getZ() - 7, "she did not swing up to the pier, but is at " + boat.position().subtract(Vec3.atCenterOf(sea.middle())));
                        h.assertTrue(inside[0] == 0, "for " + inside[0] + " ticks she was in the pier");
                        chained[0] = false;
                        sea.after(2, () -> {
                            boat.put(new BoatPose(bottom.x, boat.getY(), bottom.z, 0));
                            sea.hold(player, 1, 0, 300);
                            sea.after(120, () -> {
                                h.assertTrue(boat.getZ() - bottom.z > reach + 8, "off the chain she got only " + (boat.getZ() - bottom.z));
                                // Caught as she goes, with nothing of the chain to spare, she is brought up within three blocks, not at once.
                                Vec3 behind = boat.position().add(0, 0, -8);
                                h.assertTrue(boat.speed() * 20 > 7.9, "she goes at only " + boat.speed() * 20);
                                jolt[0] = 0;
                                sea.each(() -> boats().moor(boat, behind, 8));
                                sea.after(60, () -> {
                                    double past = boat.position().distanceTo(behind) - 8;
                                    h.assertTrue(past > 1 && past < 3 && boat.speed() < 0.02 && jolt[0] < 0.07, "she was brought up in " + past + " blocks, by " + jolt[0] + " a tick");
                                    sea.done(player);
                                });
                            });
                        });
                    });
                });
            });
        });
    }

    /** Two of them, from beside the cabin and from her quarter: along her side, over it, through the open door and to who steers, at full speed and turning. */
    @GameTest(template = ROOM, batch = "boat_boarded", timeoutTicks = 1200)
    public static void theyClimbAboardAndGetToTheHelm(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        boat.set(Fixture.DOOR_AFT, true);
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 1000);
            sea.after(70, () -> {
                List<Boarder> two = List.of(boarder(sea, new Vec3(3.1, -0.6, -1.4)), boarder(sea, new Vec3(-3.1, -0.6, -5)));
                double[] step = {0};
                List<Vec3> last = new ArrayList<>();
                for (Boarder it : two) {
                    it.climbs = true;
                    it.slowed = 1;
                    it.to = player::position;
                    last.add(sea.on(it.mob()));
                }
                boolean[] over = {false, false};
                sea.after(4, () -> sea.each(() -> {
                    for (int i = 0; i < 2; i++) {
                        Husk husk = (Husk) two.get(i).mob();
                        Vec3 on = sea.on(husk);
                        step[0] = Math.max(step[0], last.get(i).distanceTo(on));
                        last.set(i, on);
                        h.assertTrue(Aboard.boat(husk) == boat, "one fell off, to " + on);
                        over[i] |= boats().under(husk).isPresent();
                        if (over[i]) standsRight(sea, husk, "one who climbed aboard");
                    }
                }));
                sea.after(6, () -> step[0] = 0);
                sea.after(330, () -> {
                    h.assertTrue(boat.speed() * 20 > 7.9, "she goes at " + boat.speed() * 20);
                    for (Boarder it : two) h.assertTrue(it.mob().distanceTo(player) < 1.7 && boat.inCabin(it.mob().position()), "one is at " + sea.on(it.mob()) + ", who steers at " + sea.on(player));
                    h.assertTrue(step[0] < 0.3, "on her one went " + step[0] + " in a tick");
                    two.forEach(it -> it.mob().discard());
                    sea.done(player);
                });
            });
        });
    }

    /** Both doors are shut: from the foredeck through the cabin to the after deck it takes the one, then the other. */
    @GameTest(template = ROOM, batch = "boat_forced", timeoutTicks = 1200)
    public static void aShutDoorHasToBeForced(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 1000);
            Boarder it = boarder(sea, new Vec3(-1, DECK, 3.6));
            Husk husk = (Husk) it.mob();
            Vec3 goal = new Vec3(-0.6, DECK, -5.2);
            sea.after(5, () -> {
                h.assertTrue(!boats().force(boat, husk) && !boat.on(Fixture.DOOR_FORE), "it forced a door from across the deck");
                it.to = () -> boat.pose().out(goal);
                h.assertTrue(boats().way(husk, boat.pose().out(new Vec3(5, -1, 3))).isEmpty(), "there is a way into the sea");
                boolean[] at = {false};
                sea.each(() -> {
                    standsRight(sea, husk, "it");
                    if (it.forced == 0) h.assertTrue(!boat.on(Fixture.DOOR_FORE) && sea.on(husk).z > 2.8, "it is through a shut door, at " + sea.on(husk));
                    if (it.forced < 2) h.assertTrue(!boat.on(Fixture.DOOR_AFT) && sea.on(husk).z > -1.95, "it is through the other shut door, at " + sea.on(husk));
                    at[0] |= it.shut;
                });
                sea.after(500, () -> {
                    h.assertTrue(at[0] && it.forced == 2 && boat.on(Fixture.DOOR_FORE) && boat.on(Fixture.DOOR_AFT), "it forced " + it.forced + " doors");
                    sea.near(goal, sea.on(husk), 0.6, "it");
                    // Nobody shuts a door on it.
                    it.to = null;
                    Vec3 door = boat.pose().out(new Vec3(0, DECK, -2.2));
                    husk.moveTo(door.x, door.y, door.z);
                    ServerPlayer other = sea.player(new Vec3(0, DECK, -3.2));
                    sea.uses(other, Fixture.DOOR_AFT);
                    h.assertTrue(boat.on(Fixture.DOOR_AFT), "the door shut on it");
                    h.assertTrue(!boats().force(boat, husk), "it forced a door that is open");
                    husk.discard();
                    sea.done(player, other);
                });
            });
        });
    }

    /** One as wide as the door all but lets through. */
    private static Husk broad(ServerLevel level) {
        Husk husk = new Husk(EntityType.HUSK, level) {
            @Override
            public EntityDimensions getDefaultDimensions(Pose pose) {
                return EntityDimensions.scalable(0.9f, 1.95f);
            }
        };
        husk.refreshDimensions();
        return husk;
    }

    @GameTest(template = ROOM, batch = "boat_broad", timeoutTicks = 1200)
    public static void aBroadOneGetsThroughHerDoors(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        boat.set(Fixture.DOOR_AFT, true);
        boat.set(Fixture.DOOR_FORE, true);
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 1000);
            Husk husk = sea.husk(new Vec3(-0.8, DECK, -5), broad(sea.level()));
            Boarder it = new Boarder(husk);
            h.assertTrue(husk.getBbWidth() > 0.85, "it is " + husk.getBbWidth() + " wide");
            Vec3 goal = new Vec3(-1, DECK, 3.5);
            sea.after(5, () -> {
                it.to = () -> boat.pose().out(goal);
                sea.each(() -> standsRight(sea, husk, "the broad one"));
                sea.after(300, () -> {
                    sea.near(goal, sea.on(husk), 0.6, "the broad one");
                    husk.discard();
                    sea.done(player);
                });
            });
        });
    }

    /** Half a minute at full speed and turning: those who stand stay where they are, and one who walks up and down walks on the deck and nowhere else. */
    @GameTest(template = ROOM, batch = "boat_half_a_minute", timeoutTicks = 1600)
    public static void nobodySlidesOrSinks(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        boat.set(Fixture.DOOR_AFT, true);
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 700);
            List<Husk> stand = new ArrayList<>();
            for (Vec3 at : List.of(new Vec3(-1.2, DECK, 3.4), new Vec3(1.2, DECK, 4.3), new Vec3(0, DECK, 5), new Vec3(-1.3, DECK, -0.9), new Vec3(1.9, DECK, -5.4))) stand.add(sea.husk(at));
            Boarder walks = boarder(sea, new Vec3(-1.4, DECK, -5));
            Vec3[] ends = {new Vec3(1.1, DECK, 0.4), new Vec3(-1.4, DECK, -5)};
            int[] turns = {0};
            walks.to = () -> {
                if (sea.on(walks.mob()).distanceTo(ends[turns[0] % 2]) < 0.35) turns[0]++;
                return boat.pose().out(ends[turns[0] % 2]);
            };
            sea.after(10, () -> {
                List<Vec3> was = stand.stream().map(sea::on).toList();
                double[] off = {0};
                sea.each(() -> {
                    for (int i = 0; i < stand.size(); i++) {
                        standsRight(sea, stand.get(i), "one who stands");
                        off[0] = Math.max(off[0], was.get(i).distanceTo(sea.on(stand.get(i))));
                    }
                    standsRight(sea, (Husk) walks.mob(), "the one who walks");
                });
                sea.after(600, () -> {
                    h.assertTrue(boat.pose().yaw() > 400, "she turned by only " + boat.pose().yaw());
                    h.assertTrue(off[0] < 1e-3, "one who stands slid by " + off[0]);
                    h.assertTrue(turns[0] >= 5, "the one who walks went to and fro " + turns[0] + " times");
                    stand.forEach(Entity::discard);
                    walks.mob().discard();
                    sea.done(player);
                });
            });
        });
    }

    /** Let go of half over her side it comes down on one side of it or the other; it is in nothing, and nothing throws it. */
    @GameTest(template = ROOM, batch = "boat_lets_go", timeoutTicks = 1200)
    public static void whoLetsGoHalfOverFallsOnDeckOrInTheWater(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 900);
            lets(sea, player, 4, 0, 0);
        });
    }

    private static void lets(Sea sea, ServerPlayer player, int over, int wet, int dry) {
        if (over >= Boarder.CLIMBS) {
            sea.h().assertTrue(wet >= 3 && dry >= 2, wet + " fell in the water, " + dry + " on deck");
            sea.done(player);
            return;
        }
        List<Boarder> two = List.of(boarder(sea, new Vec3(3.1, -0.6, -2.9)), boarder(sea, new Vec3(-1.9, -0.6, 5.2)));
        List<Vec3> last = new ArrayList<>(List.of(Vec3.ZERO, Vec3.ZERO));
        int[] ticks = {0};
        for (Boarder it : two) it.climbs = true;
        Sea.Task[] watch = {null};
        watch[0] = sea.each(() -> {
            for (int i = 0; i < 2; i++) {
                Boarder it = two.get(i);
                Entity husk = it.mob();
                if (it.over >= over) it.holds = false;
                Vec3 on = sea.on(husk);
                // In the water she sails away from it.
                if (ticks[0] > 3 && Aboard.boat(husk) != null) sea.h().assertTrue(on.distanceTo(last.get(i)) < 0.62, "let go of at " + over + " it was thrown from " + last.get(i) + " to " + on);
                last.set(i, on);
            }
            ticks[0]++;
        });
        // Those who come down on the gunwale walk off it, as whoever stands on something does.
        sea.after(over + 20, () -> two.forEach(it -> it.to = () -> boats().deck(sea.boat(), it.mob()).orElseThrow()));
        sea.after(over + 60, () -> {
            int in = 0, on = 0;
            for (Boarder it : two) {
                Entity husk = it.mob();
                sea.h().assertTrue(!it.holds, "it never climbed");
                Optional<Entity> under = boats().under(husk);
                if (under.isPresent()) {
                    standsRight(sea, (Husk) husk, "one who let go at " + over);
                    on++;
                } else {
                    sea.h().assertTrue(husk.isInWater() && Aboard.boat(husk) == null, "let go of at " + over + " it is at " + sea.on(husk));
                    in++;
                }
                husk.discard();
            }
            sea.tasks().remove(watch[0]);
            lets(sea, player, over + 5, wet + in, dry + on);
        });
    }

    /** From a quay, and off the roof: to a place on deck, with nobody slowing her. */
    @GameTest(template = ROOM, batch = "boat_quay", timeoutTicks = 700)
    public static void oneStepsOverFromAQuay(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        for (int z = -8; z <= 8; z++) for (int x = 4; x <= 6; x++) for (int y = 0; y <= 1; y++) Sea.set(sea.level(), sea.middle().offset(x, y, z), Blocks.STONE);
        sea.after(20, () -> {
            h.assertTrue(boats().near(sea.level(), boat.position().add(4.5, 1, -4), 3).orElse(null) == boat && boats().near(sea.level(), boat.position().add(9, 1, -4), 3).isEmpty(), "she is not found from beside her, or from too far off");
            Boarder it = boarder(sea, new Vec3(3.9, 1.2, -4.2)), roof = boarder(sea, new Vec3(0, BoatShape.DECK + 2.6, 0.9));
            sea.after(10, () -> {
                h.assertTrue(boats().under(it.mob()).isEmpty() && it.mob().onGround(), "it does not stand on the quay, but at " + sea.on(it.mob()));
                h.assertTrue(boats().under(roof.mob()).isPresent() && boats().way(roof.mob(), boat.position().add(0, DECK, 4)).isEmpty(), "from the roof there is a way");
                Vec3 off = boat.pose().in(boats().deck(boat, roof.mob()).orElseThrow());
                h.assertTrue(Math.abs(off.y - DECK) < 1e-6 && (off.z < -2.4 || off.z > 2.8), "off the roof one gets to " + off);
                // On her ladder one climbs that, unless they hold on to her: then they are moved, not climbing.
                Husk ladder = sea.husk(new Vec3(0, -0.6, -6.4));
                h.assertTrue(ladder.onClimbable(), "her ladder is none");
                boats().hold(boat, ladder, 1);
                h.assertTrue(!ladder.onClimbable() && boats().under(ladder).isEmpty(), "who holds her climbs her ladder, or is aboard");
                ladder.discard();
                it.climbs = true;
                it.slowed = 1;
                sea.after(Boarder.CLIMBS + 10, () -> {
                    standsRight(sea, (Husk) it.mob(), "who stepped over");
                    // There is no room under a roof of blocks: elsewhere there is.
                    Vec3 at = boats().deck(boat, it.mob()).orElseThrow();
                    sea.near(it.mob().position(), at, 0.05, "where it stands and could");
                    BlockPos over = BlockPos.containing(at.add(0, 1.4, 0));
                    for (BlockPos p : BlockPos.betweenClosed(over.offset(-1, 0, -1), over.offset(1, 0, 1))) Sea.set(sea.level(), p, Blocks.STONE);
                    Vec3 other = boats().deck(boat, it.mob()).orElseThrow();
                    h.assertTrue(other.distanceTo(at) > 0.5, "there is room in blocks");
                    for (BlockPos p : BlockPos.betweenClosed(over.offset(-1, 0, -1), over.offset(1, 0, 1))) Sea.set(sea.level(), p, Blocks.AIR);
                    // Saved and loaded again it stands there still.
                    CompoundTag tag = new CompoundTag();
                    h.assertTrue(it.mob().save(tag), "who is aboard is not saved");
                    Vec3 stood = sea.on(it.mob());
                    it.mob().discard();
                    roof.mob().discard();
                    Husk back = (Husk) EntityType.loadEntityRecursive(tag, sea.level(), e -> e);
                    back.setUUID(java.util.UUID.randomUUID());
                    sea.level().addFreshEntity(back);
                    sea.after(2, () -> {
                        standsRight(sea, back, "who was saved aboard");
                        sea.near(stood, sea.on(back), 0.3, "who was saved aboard");
                        back.discard();
                        sea.done();
                    });
                });
            });
        });
    }

    /** Aboard they are hit like anywhere: at the open stern that takes them into the water, and she sails on. */
    @GameTest(template = ROOM, batch = "boat_knocked", timeoutTicks = 700)
    public static void oneKnockedBackAtTheSternIsOff(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 400);
            sea.after(70, () -> {
                Husk stern = sea.husk(new Vec3(0, DECK, -5.4)), side = sea.husk(new Vec3(1.7, DECK, -2.9));
                sea.after(3, () -> {
                    Vec3 aft = boat.pose().turnOut(new Vec3(0, 0, 1)), port = boat.pose().turnOut(new Vec3(-1, 0, 0));
                    stern.knockback(0.6, aft.x, aft.z);
                    side.knockback(0.6, port.x, port.z);
                    sea.after(40, () -> {
                        h.assertTrue(Aboard.boat(stern) == null && stern.isInWater() && stern.distanceTo(boat) > 10, "knocked back at the stern it is at " + sea.on(stern));
                        standsRight(sea, side, "knocked against the bulwark, who stood there");
                        stern.discard();
                        side.discard();
                        sea.done(player);
                    });
                });
            });
        });
    }
}
