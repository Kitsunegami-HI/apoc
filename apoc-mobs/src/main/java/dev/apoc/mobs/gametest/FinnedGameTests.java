package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.SunkenGameTests.swimmer;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Finned;
import dev.apoc.mobs.entity.Held;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.LyingPart;
import dev.apoc.mobs.kind.Instead;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The finned, in a wider tank than the sunken's (tools/structures/build_sea_tests.py): the bed is at {@link #BED}, the
 * water's top at {@link #TOP}, and there is room to swim round {@link #MIDDLE}.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class FinnedGameTests {
    private static final String BAY = "gametest/bay";
    private static final double BED = 2, TOP = 8.89;
    private static final Vec3 MIDDLE = new Vec3(18.5, 7.4, 18.5);

    private FinnedGameTests() {}

    // --- asleep

    /** Put into the water by nature it hangs flat just over the bed, does not stand on it, and stays there; nor does it cost more than the others asleep. */
    @GameTest(template = BAY, batch = "finned-hangs", timeoutTicks = 200)
    public static void itHangsOverTheBed(GameTestHelper h) {
        List<Finned> all = IntStream.range(0, 20).mapToObj(i -> asleep(h, new Vec3(4.5 + i % 5 * 6, 6, 4.5 + i / 5 * 7))).toList();
        for (Finned f : all) h.assertTrue(f.dormancy() == Infected.STANDING && f.isLying() && Math.abs(at(h, f).y - BED - 0.4) < 0.05, "it is at " + at(h, f) + ", " + f.dormancy());
        h.startSequence().thenExecuteAfter(20, () -> all.forEach(f -> f.invulnerableTime = 1000)).thenExecuteAfter(100, () -> {
            int full = all.stream().mapToInt(f -> 1000 - f.invulnerableTime).sum();
            h.assertTrue(full >= 180 && full <= 220, "twenty asleep for a hundred ticks did " + full + " of them in full");
            for (Finned f : all) h.assertTrue(f.isDormant() && Math.abs(at(h, f).y - BED - 0.4) < 0.05 && !f.onGround(), "it did not stay: " + at(h, f));
        }).thenSucceed();
    }

    /** Awake, after nobody, it goes down to where it hangs, and sleeps there when all has been quiet; a noise wakes it. */
    @GameTest(template = BAY, batch = "finned-settles", timeoutTicks = 500)
    public static void itSettlesAndWakes(GameTestHelper h) {
        Finned f = awake(h, new Vec3(18.5, 7, 6.5));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(f.isDormant(), "it does not sleep, at " + at(h, f)))
                .thenExecute(() -> {
                    double over = at(h, f).y - BED;
                    h.assertTrue(over > 0.1 && over < 0.45, "it sleeps " + over + " over the bed");
                    noise(h, MIDDLE);
                })
                .thenExecuteAfter(2, () -> h.assertFalse(f.isDormant(), "a noise does not wake it"))
                .thenSucceed();
    }

    // --- round

    /** It goes round a noise eight to twelve blocks off, four blocks a second, near the top, in at nobody where nobody is; and gives up when it hears no more. */
    @GameTest(template = BAY, batch = "finned-round", timeoutTicks = 700)
    public static void itGoesRoundTheNoise(GameTestHelper h) {
        // One who made none, and keeps away from where it was, it does not go for.
        ServerPlayer p = still(h, new Vec3(18.5, 7.4, 24.3));
        Finned f = awake(h, new Vec3(18.5, 3, 3.5));
        h.runAfterDelay(5, () -> noise(h, MIDDLE));
        double[] went = {0, 0};
        Vec3[] was = {null};
        int[] n = {0};
        h.onEachTick(() -> {
            long t = h.getTick();
            Vec3 at = at(h, f);
            if (t > 100 && t <= 200) {
                double off = at.subtract(MIDDLE).horizontalDistance();
                h.assertTrue(off > 7.5 && off < 12.5, "it goes round " + off + " off");
                h.assertTrue(at.y > 6 && at.y + f.getBbHeight() < TOP, "it swims at " + at.y);
                if (was[0] != null) {
                    went[0] += at.distanceTo(was[0]);
                    Vec3 a = was[0].subtract(MIDDLE), b = at.subtract(MIDDLE);
                    went[1] += Math.atan2(a.x * b.z - a.z * b.x, a.x * b.x + a.z * b.z);
                    n[0]++;
                }
                was[0] = at;
            }
            h.assertTrue(f.after() == null, "it goes for " + f.after());
        });
        h.runAfterDelay(210, () -> {
            double speed = went[0] * 20 / n[0];
            h.assertTrue(speed > 3.6 && speed < 4.3, "it swims " + speed + " blocks a second");
            h.assertTrue(Math.abs(went[1]) > 1.5, "in five seconds it got round " + Math.toDegrees(went[1]) + " degrees");
        });
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > 215 && f.isDormant(), "it is at " + at(h, f) + ", awake");
            TestPlayers.leave(p);
        });
    }

    /**
     * Whoever is where the noise was it comes in at from behind: bubbles are heard a second before, it is quick, claws once in passing, is off the other side,
     * and comes again three seconds later or more. It takes hold of nobody.
     */
    @GameTest(template = BAY, batch = "finned-passes", timeoutTicks = 900)
    public static void itPassesFromBehind(GameTestHelper h) {
        ServerPlayer p = still(h, MIDDLE);
        // Before him: he looks to the south.
        Finned f = awake(h, new Vec3(18.5, 6, 30.5));
        h.runAfterDelay(5, () -> noise(h, MIDDLE));
        List<Long> told = new ArrayList<>(), struck = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> hears = e -> {
            if (e.getLevel() == h.getLevel() && e.getSound() != null && e.getSound().value() == MobsSounds.WATER_RISE.get() && h.relativeVec(e.getPosition()).distanceTo(MIDDLE) < 20) told.add(h.getTick());
        };
        NeoForge.EVENT_BUS.addListener(hears);
        float[] health = {p.getHealth()};
        double[] fastest = {0}, off = {0};
        int[] known = {0};
        Vec3[] was = {f.position()};
        h.onEachTick(() -> {
            if (p.isRemoved()) return;
            fastest[0] = Math.max(fastest[0], f.position().distanceTo(was[0]) * 20);
            was[0] = f.position();
            h.assertTrue(Held.holders(p) == 0 && f.holds() == null, "it holds him");
            boolean news = told.size() > known[0];
            known[0] = told.size();
            if (news) {
                Vec3 look = Vec3.directionFromRotation(0, p.getYHeadRot()), to = f.position().subtract(p.position()).multiply(1, 0, 1).normalize();
                h.assertTrue(look.dot(to) < 0, "it comes in from before him: " + look.dot(to));
            }
            if (p.getHealth() < health[0]) {
                struck.add(h.getTick());
                h.assertTrue(told.size() == struck.size(), "clawed " + struck.size() + " times, told of " + told.size());
                h.assertTrue(struck.getLast() - told.getLast() >= 25 && struck.getLast() - told.getLast() < 60, "clawed " + (struck.getLast() - told.getLast()) + " ticks after the bubbles");
                p.setHealth(p.getMaxHealth());
                off[0] = 0;
            }
            if (struck.size() == 1) off[0] = Math.max(off[0], f.position().subtract(p.position()).horizontalDistance());
            if (news && struck.size() == 1) h.assertTrue(off[0] > 7.5, "it came again having been only " + off[0] + " off");
            health[0] = p.getHealth();
        });
        h.succeedWhen(() -> {
            h.assertTrue(struck.size() >= 3, "clawed at " + struck + ", bubbles at " + told + "; it is at " + at(h, f));
            for (int i = 1; i < struck.size(); i++) h.assertTrue(told.get(i) - struck.get(i - 1) >= 60 && told.get(i) - struck.get(i - 1) <= 240, "clawed at " + struck + ", bubbles at " + told);
            h.assertTrue(fastest[0] > 6.5 && fastest[0] < 7.5, "at its fastest it goes " + fastest[0]);
            NeoForge.EVENT_BUS.unregister(hears);
            TestPlayers.leave(p);
        });
    }

    /** Whoever is out of the way of its line when it comes is not clawed. */
    @GameTest(template = BAY, batch = "finned-dodge", timeoutTicks = 500)
    public static void oneCanGetOutOfItsWay(GameTestHelper h) {
        ServerPlayer p = still(h, MIDDLE);
        Finned f = awake(h, new Vec3(18.5, 6, 6.5));
        h.runAfterDelay(5, () -> noise(h, MIDDLE));
        boolean[] came = {false};
        h.onEachTick(() -> {
            // He would be whole again before it is round.
            h.assertTrue(p.getHealth() == p.getMaxHealth(), "it clawed him all the same");
            if (p.isRemoved() || !(f.after() == p) || f.act() >= 0) return;
            // It is nearly there: a block and a half to one side of its line, and off from under the noise.
            came[0] = true;
            Vec3 to = p.position().subtract(f.position()).multiply(1, 0, 1);
            if (to.length() < 4.5 && p.position().distanceTo(h.absoluteVec(MIDDLE)) < 0.5) p.moveTo(p.position().add(to.normalize().yRot(-Mth.HALF_PI).scale(2.6)));
        });
        h.succeedWhen(() -> {
            h.assertTrue(came[0] && f.after() == null && f.act() == 0, "it has not come by yet");
            TestPlayers.leave(p);
        });
    }

    /** Whoever sits in an open boat it claws as it goes by under her; it does not hold her. */
    @GameTest(template = BAY, batch = "finned-boat", timeoutTicks = 500)
    public static void itClawsWhoSitsInABoat(GameTestHelper h) {
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(18.5, 8.4, 18.5));
        Villager rider = h.spawn(EntityType.VILLAGER, new Vec3(18.5, 8.4, 18.5));
        rider.setNoAi(true);
        rider.startRiding(boat, true);
        Finned f = awake(h, new Vec3(18.5, 6, 6.5));
        h.runAfterDelay(5, () -> noise(h, new Vec3(18.5, 9.5, 18.5)));
        h.onEachTick(() -> h.assertTrue(Held.holders(boat) == 0, "it holds the boat"));
        h.succeedWhen(() -> h.assertTrue(rider.getHealth() < rider.getMaxHealth() && rider.getVehicle() == boat, "whoever sits in her is not clawed; it is at " + at(h, f)));
    }

    /** With a wall between it and the noise it finds the gap in it. */
    @GameTest(template = BAY, batch = "finned-wall", timeoutTicks = 600)
    public static void itFindsAWayRound(GameTestHelper h) {
        for (int x = 1; x < 17; x++) for (int y = 2; y < 10; y++) h.setBlock(new BlockPos(x, y, 10), Blocks.STONE);
        Finned f = awake(h, new Vec3(8.5, 4, 4.5));
        h.runAfterDelay(5, () -> noise(h, new Vec3(12.5, 7.4, 25.5)));
        h.succeedWhen(() -> h.assertTrue(at(h, f).z > 13, "it is at " + at(h, f)));
    }

    /** A noise a long way inland it does not go ashore for: it stays in the water, gives it up, and sleeps. */
    @GameTest(template = BAY, batch = "finned-inland", timeoutTicks = 700)
    public static void itStaysInTheWater(GameTestHelper h) {
        for (int x = 1; x < 36; x++) for (int z = 14; z < 36; z++) for (int y = 2; y <= Math.min(z - 10, 8); y++) h.setBlock(new BlockPos(x, y, z), Blocks.SAND);
        Finned f = awake(h, new Vec3(18.5, 4, 5.5));
        h.runAfterDelay(5, () -> noise(h, new Vec3(18.5, 9, 34.5)));
        boolean[] woke = {false};
        h.onEachTick(() -> {
            h.assertTrue(h.getTick() < 5 || f.isInWater() && at(h, f).z < 19, "it goes ashore: " + at(h, f));
            woke[0] |= at(h, f).z > 9;
        });
        h.succeedWhen(() -> h.assertTrue(woke[0] && f.isDormant(), "it is at " + at(h, f) + (f.isDormant() ? ", asleep, and never went to see" : ", awake")));
    }

    // --- on land

    /** On land it lies, and crawls back to the water, slowly, whatever it hears. */
    @GameTest(template = BAY, batch = "finned-land", timeoutTicks = 800)
    public static void onLandItCrawlsBack(GameTestHelper h) {
        for (int x = 1; x < 36; x++) for (int z = 22; z < 36; z++) for (int y = 2; y <= Math.min(z - 16, 8); y++) h.setBlock(new BlockPos(x, y, z), Blocks.SAND);
        TestPlayers.onlooker(h);
        Finned f = awake(h, new Vec3(18.5, 9, 29.5));
        double[] fastest = {0};
        Vec3[] was = {f.position()};
        h.onEachTick(() -> {
            if (h.getTick() % 60 == 5 && !f.isInWater()) noise(h, new Vec3(18.5, 9, 34.5));
            if (h.getTick() < 5 || f.isInWater()) return;
            h.assertTrue(f.isLying() && f.getPose() == Pose.SWIMMING && f.getBbHeight() < 0.7, "it stands");
            h.assertTrue(at(h, f).z < 31, "it goes inland");
            // By the second: it stops now and then to look for the way.
            if (h.getTick() % 20 != 0) return;
            fastest[0] = Math.max(fastest[0], f.position().subtract(was[0]).horizontalDistance());
            was[0] = f.position();
        });
        h.succeedWhen(() -> {
            h.assertTrue(f.afloat() && at(h, f).y < 8.5, "it is at " + at(h, f));
            h.assertTrue(fastest[0] > 0.3 && fastest[0] < 1, "it crawls " + fastest[0] + " blocks a second");
        });
    }

    // --- struck where it is seen

    /** Its trunk, its legs and its flipper are met where they lie behind it in the water, level or leaning, and an arrow at its core finds that. */
    @GameTest(template = BAY, batch = "finned-hit", timeoutTicks = 100)
    public static void itIsStruckWhereItIs(GameTestHelper h) {
        for (float pitch : new float[] {0, 40, -40}) {
            Finned f = awake(h, new Vec3(18.5, 5, 18.5));
            f.setNoAi(true);
            f.setYRot(0);
            f.setYBodyRot(0);
            f.setYHeadRot(0);
            f.setXRot(pitch);
            f.tick();
            f.setXRot(pitch);
            List<Entity> parts = h.getLevel().getEntities((Entity) null, f.getBoundingBox().inflate(4), e -> e instanceof LyingPart part && part.getParent() == f);
            h.assertTrue(parts.size() == 9, "there are " + parts.size() + " pieces of it");
            // Two blocks behind the neck is its flipper, and lower or higher than that by how it leans.
            double s = Mth.sin(pitch * Mth.DEG_TO_RAD), c = Mth.cos(pitch * Mth.DEG_TO_RAD);
            Vec3 neck = f.position().add(0, 0.2, 0);
            Vec3 trunk = neck.add(0, 0.55 * s, -0.55 * c), fin = neck.add(0.13, 2.05 * s, -2.05 * c);
            ((Infected) f).tick();
            for (Entity part : parts) {
                Limb limb = ((LyingPart) part).limb();
                if (limb == null) h.assertTrue(part.getBoundingBox().contains(trunk), "leaning " + pitch + " its trunk is not at " + h.relativeVec(trunk) + " but " + part.getBoundingBox().move(h.absoluteVec(Vec3.ZERO).scale(-1)));
            }
            h.assertTrue(parts.stream().anyMatch(part -> ((LyingPart) part).limb() == Limb.LEFT_LEG && part.getBoundingBox().contains(fin)), "leaning " + pitch + " its flipper is not at " + h.relativeVec(fin));
            Vec3 core = HitLocator.coreCentre(f, Anatomies.of(f.getType()).core());
            Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
            Vec3 from = f.calculateViewVector(pitch, 0).scale(2).add(core), way = core.subtract(from);
            arrow.setPos(from);
            arrow.setDeltaMovement(way.normalize().scale(2));
            float whole = state(f).core(Anatomies.of(f.getType()));
            f.hurt(h.getLevel().damageSources().arrow(arrow, null), 4);
            h.assertTrue(state(f).core(Anatomies.of(f.getType())) < whole, "leaning " + pitch + ", an arrow straight at its core does not strike it");
            f.discard();
        }
        h.succeed();
    }

    // --- in the drowned's place

    /** From threat 20 one in five of those that come for a drowned is a finned; below it none. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void oneInFive(GameTestHelper h) {
        Instead of = Instead.ALL.of(EntityType.DROWNED);
        RandomSource random = RandomSource.create(7);
        int low = 0, high = 0;
        for (int i = 0; i < 2000; i++) {
            if (InfectedTypes.FINNED.getId().equals(of.draw(19.9F, id -> true, random))) low++;
            if (InfectedTypes.FINNED.getId().equals(of.draw(20, id -> true, random))) high++;
        }
        h.assertTrue(low == 0 && high > 320 && high < 480, "of two thousand each, " + low + " below its threat and " + high + " from it");
        h.succeed();
    }

    // ---

    private static Vec3 at(GameTestHelper h, Entity e) {
        return h.relativeVec(e.position());
    }

    private static void noise(GameTestHelper h, Vec3 at) {
        NoiseEvent.post(h.getLevel(), h.absoluteVec(at), 40, ApocMobs.id("gametest/engine"), null);
    }

    private static ServerPlayer still(GameTestHelper h, Vec3 at) {
        ServerPlayer p = swimmer(h, at);
        p.setNoGravity(true);
        return p;
    }

    /** What it can do it draws on its first tick: a noise in that it does not hear. */
    private static Finned awake(GameTestHelper h, Vec3 at) {
        return (Finned) h.spawn(InfectedTypes.FINNED.get(), at);
    }

    private static Finned asleep(GameTestHelper h, Vec3 at) {
        Finned f = awake(h, at);
        f.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(f.blockPosition()), MobSpawnType.NATURAL, null);
        return f;
    }
}
