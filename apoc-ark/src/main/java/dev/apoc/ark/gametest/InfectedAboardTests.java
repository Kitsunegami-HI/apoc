package dev.apoc.ark.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.Aboard;
import dev.apoc.ark.boat.BoatPose;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.boat.Carrying;
import dev.apoc.ark.gametest.BoatTests.Sea;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.WalkableBoats;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The boat with the infected of apoc-mobs there: {@code ./gradlew :apoc-ark:runGameTestServer -PcompatTests -ParkWith=apoc-mobs}. Those of the water hold her
 * and climb aboard, those of the land step over; all of them get about on deck, pound at her doors, and get off again. A group of their own ({@link #NAMESPACE}),
 * which the standalone check leaves out. What either mod knows of the other is the library's {@link WalkableBoats}; the tests look at the infected from outside.
 */
@PrefixGameTestTemplate(false)
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class InfectedAboardTests {
    private static final Logger LOG = LogUtils.getLogger();
    static final String NAMESPACE = "apoc_ark_compat";
    private static final String ROOM = BoatTests.ROOM, MOBS = "apoc_mobs";
    private static final double DECK = BoatShape.DECK;
    /** Half the wide basin, and its bed under the water's top. */
    private static final int BASIN = 36;
    private static final double BED = -2.85;
    /** Ticks a new player cannot be hurt in, and more. */
    private static final int FRESH = 70;
    /** What the infected go by: how long they hang before they climb, how long that takes, and how long a door stands. */
    private static final int HANGS = 60, CLIMBS = 30, DOOR = 120;

    private InfectedAboardTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded(MOBS)) event.register(InfectedAboardTests.class);
    }

    private static WalkableBoats boats() {
        return WalkableBoats.get();
    }

    private static Sea wide(GameTestHelper h) {
        return Sea.with(h, 21, -5, BASIN, BASIN);
    }

    /** One of {@code kind}, awake. */
    private static Mob infected(Sea sea, String kind, Vec3 local) {
        return puts(sea.level(), kind, sea.boat().pose().out(local));
    }

    public static Mob puts(ServerLevel level, String kind, Vec3 at) {
        Mob mob = (Mob) BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(MOBS, kind)).create(level);
        mob.setPersistenceRequired();
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        level.addFreshEntity(mob);
        return mob;
    }

    /** Takes a limb off it, as a blow would. */
    public static void loses(Mob mob, String limb) {
        try {
            Class<?> anatomies = Class.forName("dev.apoc.mobs.anatomy.Anatomies"), limbs = Class.forName("dev.apoc.mobs.anatomy.Limb"), states = Class.forName("dev.apoc.mobs.anatomy.Limb$State");
            Object state = anatomies.getMethod("state", Entity.class).invoke(null, mob), anatomy = anatomies.getMethod("of", net.minecraft.world.entity.EntityType.class).invoke(null, mob.getType());
            Object which = Arrays.stream(limbs.getEnumConstants()).filter(l -> ((Enum<?>) l).name().equals(limb)).findFirst().orElseThrow();
            Object gone = Arrays.stream(states.getEnumConstants()).filter(s -> ((Enum<?>) s).name().equals("SEVERED")).findFirst().orElseThrow();
            Method set = state.getClass().getDeclaredMethod("setLimb", limbs, states);
            set.setAccessible(true);
            set.invoke(state, which, gone);
            Arrays.stream(mob.getClass().getMethods()).filter(m -> m.getName().equals("anatomyChanged")).findFirst().orElseThrow().invoke(mob, anatomy, state, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** As a shot does. */
    private static void breaksLamp(Mob lurer) {
        PartEntity<?> lamp = Arrays.stream(lurer.getParts()).filter(part -> part.getClass().getSimpleName().equals("LampPart")).findFirst().orElseThrow();
        lamp.hurt(lurer.damageSources().generic(), 20);
    }

    private static void noise(Sea sea, Vec3 at) {
        NoiseEvent.post(sea.level(), at, 48, ApocArk.id("test"), null);
    }

    /** The same at the boat, once those who have just been put there can hear. */
    private static void noise(Sea sea) {
        for (int in = 2; in <= 6; in += 2) sea.after(in, () -> noise(sea, sea.boat().position()));
    }

    /** Whether it is on her; in the water at her ladder it is not yet. */
    private static boolean aboard(Sea sea, Entity e) {
        return !e.isInWater() && boats().under(e).orElse(null) == sea.boat();
    }

    /** Whether it holds her, or is on its way over her side. */
    private static boolean holds(Sea sea, Entity e) {
        return e.isAlive() && Aboard.boat(e) == sea.boat() && boats().under(e).isEmpty();
    }

    /** It is on the deck, not over it nor in it, and in nothing: at the open stern a broad one may stand over the edge. */
    private static void standsRight(Sea sea, Mob mob) {
        Vec3 on = sea.on(mob);
        sea.h().assertTrue(aboard(sea, mob) && on.y > DECK - 1e-3 && on.y < DECK + 1.2, mob.getType() + " is not on deck, but at " + on);
        Vec3 room = boats().way(mob, mob.position()).orElseThrow().next();
        sea.h().assertTrue(room.subtract(mob.position()).horizontalDistance() < 0.35, mob.getType() + " is in something at " + on);
    }

    /** Counts the blows somebody takes, and heals them. */
    private static int[] blows(Sea sea, ServerPlayer player) {
        int[] blows = {0};
        sea.each(() -> {
            if (player.getHealth() < player.getMaxHealth()) blows[0]++;
            player.setHealth(player.getMaxHealth());
        });
        return blows;
    }

    /** A quay to port, {@code off} blocks from her middle, a block over the water. */
    private static void quay(Sea sea, int off) {
        for (int z = -10; z <= 10; z++) for (int x = off; x <= off + 5; x++) for (int y = -2; y <= 1; y++) Sea.set(sea.level(), sea.middle().offset(x, y, z), Blocks.STONE);
    }

    private static final double QUAY = 2 - 8 / 9.0;

    private static void gone(List<? extends Entity> all) {
        all.forEach(Entity::discard);
    }

    /** Nobody is aboard, but her engine runs: six come from the bed about her, four take hold, each at a place of its own, and she makes an eighth of her pace. With one arm none of them climbs. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_hold", timeoutTicks = 1600)
    public static void fourHoldHerAndNoMore(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            List<Mob> six = new ArrayList<>();
            for (Vec3 at : List.of(new Vec3(7, BED, 1), new Vec3(-7, BED, 2), new Vec3(7.7, BED, 1), new Vec3(-7.7, BED, 2), new Vec3(1, BED, 12), new Vec3(6, BED, 9))) {
                Mob one = infected(sea, "sunken", at);
                loses(one, "LEFT_ARM");
                six.add(one);
            }
            int[] most = {0};
            sea.each(() -> most[0] = Math.max(most[0], (int) six.stream().filter(one -> holds(sea, one)).count()));
            sea.after(5, () -> h.assertTrue(six.stream().noneMatch(one -> holds(sea, one)), "they are at her side at once"));
            boat.set(Fixture.ENGINE, true);
            sea.after(320, () -> {
                List<Mob> held = six.stream().filter(one -> holds(sea, one)).toList();
                h.assertTrue(held.size() == 4 && most[0] == 4, held.size() + " hold her, at most " + most[0] + " did");
                for (Mob one : held) {
                    h.assertTrue(one.position().distanceTo(boats().side(boat, one.position())) < 0.15, "one is not at her side, but at " + sea.on(one));
                    for (Mob other : held) h.assertTrue(one == other || one.distanceTo(other) > 0.85, "two are at one place: " + sea.on(one) + ", " + sea.on(other));
                }
                ServerPlayer player = sea.steers(1, 0, 300);
                sea.after(100, () -> {
                    sea.near(8 * Math.pow(0.6, 4), boat.speed() * 20, 0.02, "her pace with four at her side");
                    h.assertTrue(six.stream().noneMatch(one -> aboard(sea, one)), "one with one arm got aboard");
                    gone(six);
                    sea.done(player);
                });
            });
        });
    }

    /** Asleep on the bed before her as she comes at full speed, it hears her, and is there as she passes. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_meet", timeoutTicks = 900)
    public static void oneBeforeHerMeetsHer(GameTestHelper h) {
        Sea sea = Sea.with(h, 0, 28, BASIN, BASIN);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            Mob one = infected(sea, "sunken", new Vec3(5, BED, 38));
            ServerPlayer player = sea.steers(1, 0, 400);
            int[] fastest = {0};
            boolean[] held = {false};
            sea.each(() -> {
                fastest[0] = Math.max(fastest[0], (int) (boat.speed() * 200));
                held[0] |= holds(sea, one);
            });
            sea.after(150, () -> {
                h.assertTrue(held[0] && fastest[0] >= 79, "it did not get to her: she went at " + fastest[0] / 10.0 + ", and it is at " + sea.on(one));
                one.discard();
                sea.done(player);
            });
        });
    }

    /** Whoever is near the bulwark they claw, from the water; not through the wall of the cabin. Two that took hold at one place make room for each other. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_claw", timeoutTicks = 700)
    public static void theyClawOverTheBulwarkNotThroughTheCabin(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer deck = sea.player(new Vec3(1.7, DECK, 3.4)), cabin = sea.player(new Vec3(-1.85, DECK, 0.8));
            sea.after(FRESH, () -> {
                int[] onDeck = blows(sea, deck), inside = blows(sea, cabin);
                Mob beside = infected(sea, "sunken", new Vec3(2.9, -0.6, 3.3));
                List<Mob> three = List.of(infected(sea, "sunken", new Vec3(2.9, -0.6, 3.4)), infected(sea, "sunken", new Vec3(-2.95, -0.6, 0.8)), beside);
                three.forEach(one -> loses(one, "RIGHT_ARM"));
                noise(sea);
                sea.after(130, () -> {
                    for (Mob one : three) h.assertTrue(holds(sea, one), "one does not hold her, but is at " + sea.on(one));
                    h.assertTrue(three.getFirst().distanceTo(beside) > 0.85, "two are at one place: " + sea.on(beside) + ", " + sea.on(three.getFirst()));
                    h.assertTrue(onDeck[0] >= 2, "who stands at the bulwark was struck " + onDeck[0] + " times");
                    h.assertTrue(inside[0] == 0, "who is in the cabin was struck " + inside[0] + " times");
                    gone(three);
                    sea.done(deck, cabin);
                });
            });
        });
    }

    /**
     * At full speed and turning: three seconds at her side, along that to where there is deck, a second and a half over it. Struck hard on the way over, or with
     * an arm off, it is back in the water; with one arm it hangs there and gets no further.
     */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_climb", timeoutTicks = 1600)
    public static void theyClimbAboardUnlessStruckOff(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.steers(1, 1, 1500);
            sea.after(70, () -> {
                Vec3 beside = new Vec3(2.95, -0.6, -1), quarter = new Vec3(-2.8, -0.6, -4.6);
                Mob climbs = infected(sea, "sunken", beside), one = infected(sea, "sunken", quarter);
                loses(one, "LEFT_ARM");
                noise(sea);
                int[] ticks = {0, 0, 0};
                Sea.Task watch = sea.each(() -> {
                    ticks[0]++;
                    if (ticks[1] == 0 && holds(sea, climbs)) ticks[1] = ticks[0];
                    if (ticks[2] == 0 && aboard(sea, climbs)) ticks[2] = ticks[0];
                    if (ticks[2] > 0) standsRight(sea, climbs);
                });
                sea.after(160, () -> {
                    int took = ticks[2] - ticks[1];
                    h.assertTrue(ticks[1] > 0 && ticks[2] > 0 && took >= HANGS + CLIMBS && took < HANGS + CLIMBS + 35, "from the water to the deck took it " + took + " ticks, and it is at " + sea.on(climbs));
                    h.assertTrue(holds(sea, one), "one with one arm is not at her side, but at " + sea.on(one));
                    sea.near(4.8, boat.speed() * 20, 0.05, "her pace with that one there");
                    sea.tasks().remove(watch);
                    gone(List.of(climbs, one));
                    struck(sea, player, beside);
                });
            });
        });
    }

    private static void struck(Sea sea, ServerPlayer player, Vec3 at) {
        Mob over = infected(sea, "sunken", at), maimed = infected(sea, "sunken", new Vec3(-2.8, -0.6, -4.6));
        noise(sea);
        boolean[] hit = {false};
        sea.each(() -> {
            if (!hit[0] && holds(sea, over) && sea.on(over).y > DECK + 0.3) {
                over.hurt(sea.level().damageSources().generic(), 6);
                hit[0] = true;
            }
            sea.h().assertTrue(!aboard(sea, over) && !aboard(sea, maimed), "one got aboard that was struck off");
        });
        sea.after(40, () -> {
            sea.h().assertTrue(holds(sea, maimed), "it does not hold her");
            loses(maimed, "LEFT_ARM");
            sea.after(12, () -> sea.h().assertTrue(!holds(sea, maimed) && maimed.isInWater(), "it lost an arm and is at " + sea.on(maimed)));
        });
        sea.after(160, () -> {
            sea.h().assertTrue(hit[0] && over.isInWater() && !holds(sea, over), "it was " + (hit[0] ? "" : "not ") + "struck on its way over and is at " + sea.on(over));
            gone(List.of(over, maimed));
            sea.done(player);
        });
    }

    /** Those that took hold at the corners of her stern, where her side ends and the stern is not begun, get round that and aboard. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_corner", timeoutTicks = 700)
    public static void theyClimbRoundTheCornerOfHerStern(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        sea.after(20, () -> {
            List<Mob> two = List.of(infected(sea, "sunken", new Vec3(2.9, -0.6, -6.1)), infected(sea, "sunken", new Vec3(-2.9, -0.6, -6.1)));
            noise(sea);
            Set<Mob> on = new HashSet<>();
            sea.each(() -> two.stream().filter(one -> aboard(sea, one)).forEach(on::add));
            sea.after(240, () -> {
                h.assertTrue(on.size() == 2, on.size() + " got aboard, they are at " + two.stream().map(sea::on).toList());
                gone(two);
                sea.done();
            });
        });
    }

    /** The other kinds of the water hold no boat and climb nothing: however many are at her side and her ladder, none holds her or gets aboard, and one of the sunken finds its place as if they were not there. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_others", timeoutTicks = 700)
    public static void theOtherKindsOfTheWaterLeaveHerAlone(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            boat.set(Fixture.ENGINE, true);
            List<Mob> others = new ArrayList<>();
            for (Vec3 at : List.of(new Vec3(2.95, -0.8, -2), new Vec3(-2.95, -0.8, 1), new Vec3(-2.9, -0.8, -4), new Vec3(0, -0.8, -6.4))) others.add(infected(sea, "finned", at));
            for (Vec3 at : List.of(new Vec3(0.2, -0.9, -6.5), new Vec3(3, -0.9, 3))) others.add(infected(sea, "hauler", at));
            Mob dark = infected(sea, "lurer", new Vec3(-3, -1.6, 3));
            for (Mob one : List.of(infected(sea, "lurer", new Vec3(0, -1.6, 7.2)), dark)) others.add(one);
            others.add(infected(sea, "floater", new Vec3(-4.2, -0.4, -1)));
            // One of them has lost its lamp, and hunts as the sunken do.
            breaksLamp(dark);
            Mob sunken = infected(sea, "sunken", new Vec3(5, BED, -3));
            boolean[] climbed = {false};
            sea.each(() -> {
                climbed[0] |= aboard(sea, sunken);
                for (Mob one : others) h.assertTrue(!holds(sea, one) && !aboard(sea, one), one.getType() + " holds her, or is aboard, at " + sea.on(one));
            });
            noise(sea);
            sea.after(300, () -> {
                h.assertTrue(climbed[0], "the sunken did not get aboard, but is at " + sea.on(sunken));
                gone(others);
                sunken.discard();
                sea.done();
            });
        });
    }

    /** One of each of these after another: from the quay beside her, and none gets wet. She lies four blocks off, and it stays where it is. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_quay", timeoutTicks = 1600)
    public static void thoseOfTheLandStepOver(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        quay(sea, 4);
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(-1.2, DECK, -5));
            blows(sea, player);
            sea.after(FRESH, () -> steps(sea, player, new ArrayList<>(List.of("shambler", "runner", "bloater", "breaker", "spitter", "shambler_elite"))));
        });
    }

    private static void steps(Sea sea, ServerPlayer player, List<String> kinds) {
        GameTestHelper h = sea.h();
        if (kinds.isEmpty()) {
            CabinBoat boat = sea.boat();
            boat.put(new BoatPose(boat.getX() - 3.5, boat.getY(), boat.getZ(), 0));
            Mob waits = infected(sea, "shambler", new Vec3(8.8, QUAY, -4));
            double[] edge = {99};
            sea.each(() -> edge[0] = Math.min(edge[0], sea.on(waits).x));
            sea.after(200, () -> {
                h.assertTrue(waits.getTarget() == player && !waits.isInWater() && waits.onGround() && !aboard(sea, waits), "with her out of reach it is at " + sea.on(waits) + " after " + waits.getTarget());
                h.assertTrue(edge[0] < 8, "it did not come to the edge of the quay, but is at " + sea.on(waits));
                waits.discard();
                sea.done(player);
            });
            return;
        }
        String kind = kinds.removeFirst();
        Mob mob = infected(sea, kind, new Vec3(5.4, QUAY, -4.5));
        int[] over = {0};
        boolean[] on = {false};
        Sea.Task watch = sea.each(() -> {
            if (holds(sea, mob)) over[0]++;
            on[0] |= aboard(sea, mob);
            h.assertTrue(!mob.isInWater(), kind + " fell in the water at " + sea.on(mob));
        });
        sea.after(140, () -> {
            h.assertTrue(on[0] && over[0] >= 8 && over[0] <= 11, kind + " was " + over[0] + " ticks over her side, and is at " + sea.on(mob));
            standsRight(sea, mob);
            sea.tasks().remove(watch);
            mob.discard();
            steps(sea, player, kinds);
        });
    }

    /** A shut door stands six seconds, with one at it or two; whoever is behind it is not struck before. Left alone for a while it is as good as new, and it can be shut again. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_door", timeoutTicks = 2400)
    public static void aShutDoorStandsSixSeconds(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(0.2, DECK, -1.5));
            int[] blows = blows(sea, player);
            sea.after(FRESH, () -> pounds(sea, 1, 0, () -> {
                sea.after(60, () -> {
                    h.assertTrue(blows[0] > 0, "the door is open, and nobody was struck");
                    shutAgain(sea, blows);
                    pounds(sea, 2, 0, () -> {
                        shutAgain(sea, blows);
                        pounds(sea, 1, 70, () -> {
                            infectedIn(sea).forEach(Entity::discard);
                            sea.done(player);
                        });
                    });
                });
            }));
            sea.each(() -> h.assertTrue(boat.on(Fixture.DOOR_AFT) || blows[0] == 0, "who is in the cabin was struck through the door"));
        });
    }

    private static void shutAgain(Sea sea, int[] blows) {
        blows[0] = 0;
        infectedIn(sea).forEach(Entity::discard);
        sea.boat().set(Fixture.DOOR_AFT, false);
    }

    private static List<Mob> infectedIn(Sea sea) {
        return sea.level().getEntitiesOfClass(Mob.class, new AABB(sea.middle()).inflate(BASIN + 4), e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals(MOBS));
    }

    /** So many at the aft door: how long it stands. With {@code left}, one is at it for so long first, and gone for four seconds. */
    private static void pounds(Sea sea, int many, int left, Runnable then) {
        CabinBoat boat = sea.boat();
        List<Mob> all = new ArrayList<>();
        for (int i = 0; i < many; i++) all.add(infected(sea, "shambler", new Vec3(-0.35 + 0.7 * i, DECK, -3.6 - i)));
        int[] at = {0};
        Sea.Task[] watch = {null};
        watch[0] = sea.each(() -> {
            Vec3 door = new Vec3(0, DECK, -2.6);
            if (at[0] > 0 || all.stream().anyMatch(one -> sea.on(one).distanceTo(door) < 0.36)) at[0]++;
            if (left > 0 && at[0] == left) {
                sea.tasks().remove(watch[0]);
                gone(all);
                sea.after(80, () -> pounds(sea, many, 0, then));
            } else if (boat.on(Fixture.DOOR_AFT)) {
                sea.tasks().remove(watch[0]);
                sea.h().assertTrue(at[0] >= DOOR - 2 && at[0] <= DOOR + 12, "with " + many + " at it the door stood " + at[0] + " ticks");
                then.run();
            } else {
                sea.h().assertTrue(at[0] < DOOR + 40, "the door stands after " + at[0] + " ticks, they are at " + all.stream().map(sea::on).toList());
            }
        });
    }

    /** At full speed and turning one of the water goes to where, on her, a door was opened, though she has sailed on; whoever stands still it walks past. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_hears", timeoutTicks = 1200)
    public static void oneOfTheWaterGoesByWhatItHeardAboard(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        boat.set(Fixture.DOOR_AFT, true);
        sea.after(20, () -> {
            ServerPlayer helmsman = sea.steers(1, 1, 1000);
            sea.after(FRESH, () -> {
                // Without her engine nothing else is to be heard: she has way on her, and it runs down.
                ServerPlayer player = sea.player(new Vec3(1.3, DECK, 3.4));
                boat.set(Fixture.ENGINE, false);
                Mob one = infected(sea, "sunken", new Vec3(-1, DECK, -4.2));
                int[] blows = blows(sea, player);
                Vec3[] stood = {Vec3.ZERO};
                sea.after(5, () -> stood[0] = sea.on(one));
                sea.after(30, () -> {
                    sea.near(stood[0], sea.on(one), 0.1, "with nothing to be heard aboard it");
                    Vec3 was = boat.position();
                    sea.uses(player, Fixture.DOOR_FORE);
                    Carrying.put(player, boat, new Vec3(1.1, DECK, -3), 0);
                    Vec3 door = new Vec3(1.4, DECK, 2.53);
                    double[] nearest = {99};
                    sea.each(() -> {
                        // It has been there: hearing nothing more, it leaves her in the end.
                        if (nearest[0] < 1) return;
                        standsRight(sea, one);
                        nearest[0] = Math.min(nearest[0], sea.on(one).distanceTo(door));
                    });
                    sea.after(280, () -> {
                        h.assertTrue(nearest[0] < 1, "it got no nearer to the door than " + nearest[0] + ", and is at " + sea.on(one));
                        h.assertTrue(blows[0] == 0, "it struck somebody who stands still");
                        h.assertTrue(boat.position().distanceTo(was) > 3, "she did not sail");
                        one.discard();
                        sea.done(helmsman, player);
                    });
                });
            });
        });
    }

    /** At full speed somebody stands still beside one of the water, which does not know of them, though she takes them along; they walk, and it strikes. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_blind", timeoutTicks = 900)
    public static void whoStandsStillOnABoatThatSailsIsNotFelt(GameTestHelper h) {
        Sea sea = wide(h);
        sea.after(20, () -> {
            ServerPlayer helmsman = sea.steers(1, 1, 800);
            Vec3 stands = new Vec3(-1.3, DECK, -4.6);
            ServerPlayer player = sea.player(stands);
            int[] blows = blows(sea, player), ticks = {0};
            boolean[] walks = {false};
            // Their client says so in each tick: they are where they were on her, or a step on.
            sea.each(() -> sea.walks(player, walks[0] ? stands.add(0, 0, Math.sin(++ticks[0] * 0.2) * 0.5) : stands, 0));
            sea.after(FRESH, () -> {
                Mob one = infected(sea, "sunken", new Vec3(0.2, DECK, -3.2));
                sea.after(90, () -> {
                    h.assertTrue(aboard(sea, one) && one.distanceTo(player) < 3 && blows[0] == 0, "it struck somebody who stands still, " + blows[0] + " times, and is at " + sea.on(one));
                    walks[0] = true;
                    sea.after(90, () -> {
                        h.assertTrue(blows[0] > 0, "they walk beside it, and it does not know, at " + sea.on(one));
                        one.discard();
                        sea.done(helmsman, player);
                    });
                });
            });
        });
    }

    /** Whom it is after goes ashore, and it goes after them, dry; then into the water on the other side, and it jumps in; one of the water that hears nothing more goes back into that. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_off", timeoutTicks = 1800)
    public static void theyGetOffAgain(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        quay(sea, 4);
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(-1, DECK, -5.4));
            blows(sea, player);
            sea.after(FRESH, () -> {
                Mob ashore = infected(sea, "shambler", new Vec3(1, DECK, 3.6));
                sea.after(60, () -> {
                    h.assertTrue(aboard(sea, ashore) && ashore.getTarget() == player, "it is not after them");
                    Vec3 quay = boat.pose().out(new Vec3(7.5, QUAY, -4));
                    player.teleportTo(sea.level(), quay.x, quay.y, quay.z, 0, 0);
                    Sea.Task dry = sea.each(() -> h.assertTrue(!ashore.isInWater(), "it fell in the water at " + sea.on(ashore)));
                    // The cabin is shut: over the side of the foredeck, though they are abreast of the stern.
                    sea.after(200, () -> {
                        h.assertTrue(!aboard(sea, ashore) && sea.on(ashore).x > 3.2 && ashore.onGround(), "it did not get ashore, but is at " + sea.on(ashore));
                        h.assertTrue(!boat.on(Fixture.DOOR_FORE) && !boat.on(Fixture.DOOR_AFT), "it went through the cabin");
                        sea.tasks().remove(dry);
                        ashore.discard();
                        Vec3 water = boat.pose().out(new Vec3(-7, -0.8, -4));
                        player.teleportTo(sea.level(), water.x, water.y, water.z, 0, 0);
                        Mob wet = infected(sea, "shambler", new Vec3(-1, DECK, -5));
                        sea.after(120, () -> {
                            h.assertTrue(!aboard(sea, wet) && wet.isInWater(), "it did not jump in after them, but is at " + sea.on(wet));
                            wet.discard();
                            // Out of reach of what sees nothing.
                            player.teleportTo(sea.level(), quay.x, quay.y, quay.z, 0, 0);
                            Mob sunken = infected(sea, "sunken", new Vec3(-1, DECK, -4.8));
                            sea.after(5, () -> noise(sea, boat.pose().out(new Vec3(-1.4, DECK, -5))));
                            sea.after(170, () -> h.assertTrue(aboard(sea, sunken), "it left before it was quiet long enough"));
                            sea.after(420, () -> {
                                h.assertTrue(!aboard(sea, sunken) && sea.on(sunken).y < -1.5 && sunken.isInWater(), "it did not go back into the water, but is at " + sea.on(sunken));
                                sunken.discard();
                                sea.done(player);
                            });
                        });
                    });
                });
            });
        });
    }

    /** What a kind does it does aboard, and she takes no harm: one goes off, one smashes, one screams. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_kinds", timeoutTicks = 1200)
    public static void aKindDoesWhatItDoesOnLand(GameTestHelper h) {
        Sea sea = Sea.with(h, 0);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(-1.2, DECK, -5.3));
            Set<String> by = new HashSet<>();
            Consumer<LivingDamageEvent.Pre> hurt = e -> {
                if (e.getEntity() != player) return;
                by.add(e.getSource().typeHolder().getRegisteredName());
                e.setNewDamage(0);
            };
            Consumer<PlayLevelSoundEvent.AtPosition> sounds = e -> {
                if (e.getSound() != null) by.add(e.getSound().getRegisteredName());
            };
            NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Pre.class, hurt);
            NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, sounds);
            sea.after(FRESH, () -> {
                Mob breaker = infected(sea, "breaker", new Vec3(0.6, DECK, -3));
                sea.after(160, () -> {
                    h.assertTrue(aboard(sea, breaker) && by.contains("apoc_mobs:smash"), "the breaker did not smash, but: " + by);
                    breaker.discard();
                    Mob screamer = infected(sea, "screamer", new Vec3(0, DECK, 5));
                    sea.after(120, () -> {
                        h.assertTrue(aboard(sea, screamer) && by.stream().anyMatch(s -> s.contains("scream")), "the screamer did not scream, but: " + by);
                        screamer.discard();
                        Mob bloater = infected(sea, "bloater", new Vec3(0.6, DECK, -4));
                        sea.after(20, () -> bloater.hurt(sea.level().damageSources().generic(), bloater.getMaxHealth() * 0.6f));
                        sea.after(140, () -> {
                            NeoForge.EVENT_BUS.unregister(hurt);
                            NeoForge.EVENT_BUS.unregister(sounds);
                            h.assertTrue(bloater.isRemoved() && by.stream().anyMatch(s -> s.equals("apoc_mobs:blast")), "the bloater did not go off, but: " + by);
                            h.assertTrue(!boat.isRemoved() && !boat.on(Fixture.DOOR_AFT), "she took harm");
                            sea.done(player);
                        });
                    });
                });
            });
        });
    }

    /**
     * A horde for somebody aboard, who keeps still, as she does, out in open water: all twelve come from the bed, well away from her; they hold her and climb aboard, never more
     * than four at her side nor six aboard; they have him, and the others wait about her.
     */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_horde", timeoutTicks = 2000)
    public static void aHordeComesToHerOutOfTheWater(GameTestHelper h) {
        Sea sea = Sea.with(h, 0, 0, BASIN, BASIN);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(0.4, DECK, -4.4));
            int[] blows = blows(sea, player), most = {0, 0};
            Set<Mob> came = new HashSet<>();
            sea.after(FRESH, () -> {
                // It is off on a test server, and hordes go by it.
                GameRules.BooleanValue spawning = sea.level().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
                boolean was = spawning.get();
                spawning.set(true, player.server);
                Optional<UUID> horde = HordeService.get().request(sea.level(), new HordeService.Request(player.blockPosition(), 12, 1, Optional.empty(), ApocArk.id("test")), List.of(player.getUUID()));
                spawning.set(was, player.server);
                h.assertTrue(horde.isPresent(), "no horde comes to her");
                sea.each(() -> {
                    int on = 0, at = 0;
                    for (Mob one : infectedIn(sea)) {
                        if (came.add(one)) h.assertTrue(one.isInWater() && one.position().subtract(player.position()).horizontalDistance() > 23 && Math.abs(sea.on(one).y - BED) < 0.6, one.getType() + " came up at " + sea.on(one));
                        if (aboard(sea, one)) on++;
                        else if (sea.on(one).y < DECK && hangsOn(sea, one)) at++;
                    }
                    most[0] = Math.max(most[0], on);
                    most[1] = Math.max(most[1], at);
                    h.assertTrue(on <= 6 && at <= 4, on + " are aboard, and " + at + " at her side");
                });
                sea.after(1000, () -> {
                    h.assertTrue(came.size() == 12 && most[0] == 6 && most[1] == 4, came.size() + " came, at most " + most[0] + " aboard and " + most[1] + " at her side");
                    h.assertTrue(blows[0] > 5, "they struck him " + blows[0] + " times");
                    for (Mob one : came) h.assertTrue(one.isAlive() && one.position().distanceTo(boat.position()) < 12, "one does not wait about her, but is at " + sea.on(one));
                    HordeService.get().dismiss(sea.level(), horde.orElseThrow());
                    gone(List.copyOf(came));
                    sea.done(player);
                });
            });
        });
    }

    /** As {@link #holds}, by its own word: she counts one that has let go for a tick more, when another may have its place already. */
    private static boolean hangsOn(Sea sea, Mob mob) {
        try {
            return mob.getClass().getMethod("overSide").invoke(mob) == sea.boat();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What of {@code anchor}'s chain is there to be struck. */
    private static PartEntity<?> chain(Entity anchor) {
        return Arrays.stream(anchor.getParts()).filter(Entity::isPickable).findFirst().orElseThrow();
    }

    private static List<Entity> anchors(Sea sea) {
        return sea.level().getEntities((Entity) null, new AABB(sea.middle()).inflate(BASIN + 4), e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).equals(ResourceLocation.fromNamespaceAndPath(MOBS, "anchor")));
    }

    private static boolean isHeardUnderWay(CabinBoat boat) {
        try {
            return (boolean) Class.forName("dev.apoc.mobs.entity.Boats").getMethod("moves", Entity.class).invoke(null, boat);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A hauler on the bed hears her come, at full speed, and hooks her: she gets no further from him than his chain is long, and swings round him; with that struck through she sails on. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_chain", timeoutTicks = 900)
    public static void onTheHaulersChainSheGetsNoFurther(GameTestHelper h) {
        Sea sea = Sea.with(h, 0, 28, BASIN, BASIN);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            int[] under = {0, 0}, taut = {0};
            sea.each(() -> under[isHeardUnderWay(boat) ? 1 : 0]++);
            sea.after(10, () -> h.assertTrue(under[1] == 0, "she lies still and is heard under way"));
            sea.after(12, () -> {
                ServerPlayer player = sea.steers(1, 0, 800);
                Mob hauler = infected(sea, "hauler", new Vec3(5, BED, 26));
                double[] far = {0};
                sea.each(() -> {
                    if (anchors(sea).isEmpty() || !boat.labours() && taut[0] == 0) return;
                    taut[0]++;
                    far[0] = Math.max(far[0], boat.position().distanceTo(hauler.position().add(0, 1.55, 0)));
                });
                sea.after(40, () -> h.assertTrue(under[1] > 25, "she is under way, and was heard so in " + under[1] + " ticks of 40"));
                sea.after(260, () -> {
                    h.assertTrue(taut[0] > 60, "he did not hook her: he is at " + sea.on(hauler));
                    LOG.info("on the chain: at most {} from him, now {} at {} blocks a second", far[0], boat.position().distanceTo(hauler.position().add(0, 1.55, 0)), boat.speed() * 20);
                    h.assertTrue(far[0] < 12.1 && boat.position().distanceTo(hauler.position().add(0, 1.55, 0)) > 11 && boat.speed() * 20 < 3, "she got " + far[0] + " from him, and goes at " + boat.speed() * 20);
                    chain(anchors(sea).getFirst()).hurt(sea.level().damageSources().generic(), 20);
                    sea.after(80, () -> {
                        h.assertTrue(anchors(sea).isEmpty() && boat.speed() * 20 > 7.9, "off the chain she goes at " + boat.speed() * 20);
                        hauler.discard();
                        sea.done(player);
                    });
                });
            });
        });
    }

    /** She runs into a floater: it goes off, takes nobody more than its blast has at that distance, those in the cabin neither, and she takes no harm. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_floater", timeoutTicks = 700)
    public static void aFloaterGoesOffAgainstHer(GameTestHelper h) {
        Sea sea = Sea.with(h, 0, 14, BASIN, BASIN);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer cabin = sea.player(new Vec3(-1.85, DECK, 0.8)), bow = sea.player(new Vec3(0, DECK, 4.6));
            sea.after(FRESH, () -> {
                Map<Entity, Float> took = new HashMap<>();
                Map<Entity, Double> most = new HashMap<>();
                Mob floater = infected(sea, "floater", new Vec3(-3.05, -0.4, 1));
                Consumer<LivingDamageEvent.Pre> hurt = e -> {
                    if (!e.getSource().typeHolder().getRegisteredName().equals("apoc_mobs:blast") || e.getEntity() != cabin && e.getEntity() != bow) return;
                    took.merge(e.getEntity(), e.getOriginalDamage(), Float::sum);
                    // Full within a block of where it goes off, and less with the distance, to nothing at four.
                    double d = Math.sqrt(e.getEntity().getBoundingBox().distanceToSqr(e.getSource().getSourcePosition()));
                    most.put(e.getEntity(), 16 * Math.clamp((4 - d) / 3, 0, 1));
                    LOG.info("the floater took {} of who is {} off it", e.getOriginalDamage(), d);
                    e.setNewDamage(0);
                };
                NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Pre.class, hurt);
                sea.after(60, () -> {
                    NeoForge.EVENT_BUS.unregister(hurt);
                    h.assertTrue(floater.isRemoved(), "it did not go off, but is at " + sea.on(floater));
                    h.assertTrue(took.containsKey(cabin), "who is behind the hull was not hurt at all");
                    took.forEach((who, amount) -> h.assertTrue(amount <= most.get(who) + 0.1, sea.on(who) + " was hurt by " + amount + ", and the blast has " + most.get(who) + " there"));
                    h.assertTrue(!boat.isRemoved() && aboard(sea, cabin) && aboard(sea, bow), "somebody is off her");
                    sea.done(cabin, bow);
                });
            });
        });
    }

    /** What the infected of a test take of the server's time, as they tick. */
    private static final class Cost {
        long nanos;
        final Map<Entity, Long> from = new HashMap<>();
        final Consumer<EntityTickEvent.Pre> before = e -> {
            if (counts(e.getEntity())) from.put(e.getEntity(), System.nanoTime());
        };
        final Consumer<EntityTickEvent.Post> after = e -> {
            Long at = from.remove(e.getEntity());
            if (at != null) nanos += System.nanoTime() - at;
        };
        Cost() {
            NeoForge.EVENT_BUS.addListener(EntityTickEvent.Pre.class, before);
            NeoForge.EVENT_BUS.addListener(EntityTickEvent.Post.class, after);
        }

        private static boolean counts(Entity e) {
            return !e.level().isClientSide() && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals(MOBS);
        }

        /** Milliseconds a tick, over the last so many. */
        String over(int ticks) {
            String all = String.format("%.3f", nanos / 1e6 / ticks);
            nanos = 0;
            return all;
        }

        void done() {
            NeoForge.EVENT_BUS.unregister(before);
            NeoForge.EVENT_BUS.unregister(after);
        }
    }

    /** Half a minute at full speed and turning, four of them after those aboard, who are never still: none goes overboard, or into anything. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_half_a_minute", timeoutTicks = 1600)
    public static void fourAboardForHalfAMinute(GameTestHelper h) {
        Sea sea = wide(h);
        CabinBoat boat = sea.boat();
        boat.set(Fixture.DOOR_AFT, true);
        boat.set(Fixture.DOOR_FORE, true);
        sea.after(20, () -> {
            ServerPlayer helmsman = sea.steers(1, 1, 1000), other = sea.player(new Vec3(1, DECK, 4));
            int[] blows = blows(sea, helmsman), others = blows(sea, other);
            sea.after(FRESH, () -> {
                List<Mob> four = List.of(infected(sea, "shambler", new Vec3(-1.3, DECK, -4.6)), infected(sea, "breaker", new Vec3(0.4, DECK, -4)), infected(sea, "spitter", new Vec3(-1.2, DECK, 3.6)), infected(sea, "sunken", new Vec3(0.6, DECK, -3)));
                Vec3[] ends = {new Vec3(1, DECK, 4), new Vec3(-1.5, DECK, 3.4), new Vec3(1.2, DECK, 0.2), new Vec3(-0.6, DECK, -4.8)};
                int[] ticks = {0};
                double[] walked = {0};
                Map<Mob, Vec3> last = new HashMap<>();
                Cost[] cost = {null};
                sea.after(5, () -> {
                    cost[0] = new Cost();
                    sea.each(() -> {
                        if (ticks[0]++ % 100 == 99) Carrying.put(other, boat, ends[ticks[0] / 100 % 4], 0);
                        for (Mob one : four) {
                            standsRight(sea, one);
                            Vec3 on = sea.on(one), was = last.put(one, on);
                            if (was != null) {
                                h.assertTrue(was.distanceTo(on) < 0.8, one.getType() + " went from " + was + " to " + on);
                                walked[0] += was.distanceTo(on);
                            }
                        }
                    });
                });
                // The server has never run any of it before: its second half is what it costs.
                sea.after(305, () -> cost[0].over(300));
                sea.after(605, () -> {
                    LOG.info("four infected aboard: {} ms a tick in all; they walked {}, and struck {} and {} times", cost[0].over(300), (int) walked[0], blows[0], others[0]);
                    cost[0].done();
                    h.assertTrue(boat.pose().yaw() > 400, "she turned by only " + boat.pose().yaw());
                    h.assertTrue(walked[0] > 20 && blows[0] + others[0] > 5, "they walked " + walked[0] + " and struck " + (blows[0] + others[0]) + " times; " + four.stream().map(one -> sea.on(one) + " after " + one.getTarget()).toList());
                    gone(four);
                    sea.done(helmsman, other);
                });
            });
        });
    }

    /** Twenty of the water about her, and somebody aboard who makes a noise all the time: never more than four at her side, nor than six aboard. */
    @GameTest(templateNamespace = NAMESPACE, template = ROOM, batch = "infected_twenty", timeoutTicks = 2000)
    public static void twentyAfterHer(GameTestHelper h) {
        Sea sea = Sea.with(h, 0, 0, BASIN, BASIN);
        CabinBoat boat = sea.boat();
        sea.after(20, () -> {
            ServerPlayer player = sea.player(new Vec3(0.4, DECK, -1));
            blows(sea, player);
            List<Mob> twenty = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                double way = i * 2.4, far = 7 + i;
                twenty.add(infected(sea, "sunken", new Vec3(Math.sin(way) * far, BED, Math.cos(way) * far)));
            }
            int[] ticks = {0}, most = {0, 0};
            Cost cost = new Cost();
            sea.each(() -> {
                if (ticks[0]++ % 40 == 0) noise(sea, player.position());
                int on = 0, at = 0;
                for (Mob one : twenty) {
                    if (aboard(sea, one)) on++;
                    // Those who are over the gunwale are on their way in.
                    else if (holds(sea, one) && sea.on(one).y < DECK) at++;
                }
                most[0] = Math.max(most[0], on);
                most[1] = Math.max(most[1], at);
                h.assertTrue(on <= 6 && at <= 4, on + " are aboard, and " + at + " at her side");
            });
            sea.after(600, () -> cost.over(600));
            sea.after(1200, () -> {
                LOG.info("twenty after her: {} ms a tick in all, {} aboard and {} at her side at most", cost.over(600), most[0], most[1]);
                cost.done();
                h.assertTrue(most[0] == 6 && most[1] == 4, "at most " + most[0] + " came aboard, " + most[1] + " were at her side");
                h.assertTrue(boat.on(Fixture.DOOR_AFT) || boat.on(Fixture.DOOR_FORE), "they did not get in");
                gone(twenty);
                sea.done(player);
            });
        });
    }
}
