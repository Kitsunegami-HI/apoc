package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.anatomy;
import static dev.apoc.mobs.gametest.AnatomyGameTests.core;
import static dev.apoc.mobs.gametest.AnatomyGameTests.onBody;
import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.GunGameTests.fire;
import static dev.apoc.mobs.gametest.SunkenGameTests.BED;
import static dev.apoc.mobs.gametest.SunkenGameTests.SEA;
import static dev.apoc.mobs.gametest.SunkenGameTests.TOP;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.WalkableBoats;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.water.HaulGoal;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.entity.Anchor;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.entity.ChainPart;
import dev.apoc.mobs.entity.Floater;
import dev.apoc.mobs.entity.Hauler;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.LampPart;
import dev.apoc.mobs.entity.Lurer;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.kind.Instead;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The floater, the lurer and the hauler, each in the tank of {@link SunkenGameTests}. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class LurkerGameTests {
    private static final double FLOATS = TOP - Floater.UNDER, HANGS = TOP - Lurer.HANGS;

    private LurkerGameTests() {}

    // --- the floater

    /** Wherever in the water it is put down it is at the top, lying, awake, and drifts, slower than anybody rows. */
    @GameTest(template = SEA, batch = "lurker-floats", timeoutTicks = 200)
    public static void itHangsAtTheTop(GameTestHelper h) {
        Floater f = natural(h, InfectedTypes.FLOATER.get(), new Vec3(10.5, 5, 10.5));
        Vec3 from = f.position();
        h.assertTrue(Math.abs(at(h, f).y - FLOATS) < 0.01 && f.isLying() && !f.isDormant(), "put down, it is at " + at(h, f) + ", " + f.dormancy());
        h.runAfterDelay(100, () -> {
            double went = f.position().subtract(from).horizontalDistance();
            h.assertTrue(Math.abs(at(h, f).y - FLOATS) < 0.05, "it does not stay at the top: " + at(h, f));
            h.assertTrue(went > 0.3 && went < 0.7, "in five seconds it drifted " + went);
            // Half of its back is over the water, and its face is under it.
            h.assertTrue(core(f).y < h.absoluteVec(new Vec3(0, TOP, 0)).y - 0.2, "its core is not under water");
            h.succeed();
        });
    }

    /** To where it is loud it drifts, three tenths of a block a second. */
    @GameTest(template = SEA, batch = "lurker-drifts", timeoutTicks = 250)
    public static void itDriftsToANoise(GameTestHelper h) {
        Floater f = natural(h, InfectedTypes.FLOATER.get(), new Vec3(6.5, 14, 10.5));
        noise(h, new Vec3(18.5, 15.5, 10.5), 40);
        double[] x = new double[1];
        h.runAfterDelay(30, () -> x[0] = f.getX());
        h.runAfterDelay(130, () -> {
            double speed = (f.getX() - x[0]) / 5;
            h.assertTrue(speed > 0.27 && speed < 0.33, "it drifts " + speed + " blocks a second to it");
            h.succeed();
        });
    }

    /** A boat that runs up against it sets it off, six tenths of a second later; the blast hurts who is in her, and wakes what is out of its reach. */
    @GameTest(template = SEA, batch = "lurker-touch", timeoutTicks = 200)
    public static void aBoatSetsItOff(GameTestHelper h) {
        Floater f = natural(h, InfectedTypes.FLOATER.get(), new Vec3(10.5, 14, 10.5));
        WaterInfected sleeper = SunkenGameTests.asleep(h, new Vec3(2.5, BED, 2.5));
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(14.5, 15.4, 10.5));
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(14.5, 16, 10.5));
        golem.startRiding(boat, true);
        long[] lit = {0}, gone = {0};
        h.runAfterDelay(20, () -> h.assertFalse(f.fuseBurns() || !sleeper.isDormant(), "a boat four blocks off sets it off"));
        h.onEachTick(() -> {
            if (h.getTick() > 20 && f.isAlive()) boat.setDeltaMovement(new Vec3(f.getX() - boat.getX(), 0, 0).normalize().scale(0.15));
            if (lit[0] == 0 && f.fuseBurns()) lit[0] = h.getTick();
            if (gone[0] == 0 && f.isRemoved()) gone[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(gone[0] > 0, "it has not gone off yet");
            h.assertTrue(lit[0] > 0 && Math.abs(gone[0] - lit[0] - 12) <= 1, "it went off " + (gone[0] - lit[0]) + " ticks after it was touched");
            h.assertTrue(golem.getHealth() < golem.getMaxHealth(), "whoever is in the boat is not hurt");
            h.assertTrue(!sleeper.isDormant(), "its blast wakes nobody");
        });
    }

    /** Somebody who comes up against it does, too; one of its own kind, or somebody near, does not. */
    @GameTest(template = SEA, batch = "lurker-touched", timeoutTicks = 200)
    public static void aSwimmerSetsItOff(GameTestHelper h) {
        Floater f = natural(h, InfectedTypes.FLOATER.get(), new Vec3(10.5, 14, 10.5));
        WaterInfected own = SunkenGameTests.awake(h, new Vec3(10.5, 13, 10.5));
        own.setNoAi(true);
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(13.5, 14, 10.5));
        golem.setNoAi(true);
        h.onEachTick(() -> own.setPos(f.position().add(0, -1, 0)));
        h.runAfterDelay(20, () -> {
            h.assertFalse(f.fuseBurns(), "one of the infected sets it off, or somebody three blocks off");
            golem.setPos(f.position().add(0.6, -1, 0));
        });
        h.runAfterDelay(24, () -> h.assertTrue(f.fuseBurns(), "somebody up against it does not set it off"));
        h.runAfterDelay(40, () -> {
            h.assertTrue(f.isRemoved() && golem.getHealth() < golem.getMaxHealth(), "it did not go off");
            h.succeed();
        });
    }

    /** Struck anywhere but in its core it goes off, whether the blow kills it or not. */
    @GameTest(template = SEA, batch = "lurker-shot", timeoutTicks = 100)
    public static void aShotSetsItOff(GameTestHelper h) {
        List<Floater> all = new ArrayList<>();
        for (int i = 0; i < 2; i++) all.add(natural(h, InfectedTypes.FLOATER.get(), new Vec3(4.5 + 12 * i, 14, 10.5)));
        h.runAfterDelay(5, () -> {
            for (int i = 0; i < 2; i++) {
                Vec3 back = onBody(all.get(i), 0, 0.5, -0.5);
                fire(h, all.get(i), back.add(0, 2, -5), back, i == 0 ? 1 : 40, 0);
                h.assertTrue(all.get(i).fuseBurns() && all.get(i).isDeadOrDying() == (i == 1), "a shot in its back leaves it be: " + all.get(i).getHealth());
            }
        });
        h.runAfterDelay(12, () -> h.assertTrue(all.stream().allMatch(f -> !f.isRemoved() && Math.abs(at(h, f).y - FLOATS) < 0.1), "about to go off, they do not stay at the top"));
        h.runAfterDelay(20, () -> {
            h.assertTrue(all.stream().allMatch(f -> f.isRemoved() && f.isBurst()), "they did not go off");
            h.succeed();
        });
    }

    /** With its core shattered there is no blast: it goes down. The core hangs before it, just under the water, for whoever aims there. */
    @GameTest(template = SEA, batch = "lurker-core", timeoutTicks = 100)
    public static void withoutItsCoreItSinks(GameTestHelper h) {
        Floater f = natural(h, InfectedTypes.FLOATER.get(), new Vec3(10.5, 14, 10.5));
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(13, 13.5, 10.5));
        golem.setNoAi(true);
        h.runAfterDelay(5, () -> {
            // From before it and over the water, as from a boat.
            fire(h, f, core(f).add(f.getLookAngle().multiply(1, 0, 1).normalize().scale(8)).add(0, 1.8, 0), core(f), 3, 0);
            h.assertTrue(state(f).core(anatomy(f)) < 16 && f.isAlive() && !f.fuseBurns(), "a shot that does not break its core leaves the core at " + state(f).core(anatomy(f)) + (f.fuseBurns() ? " and sets it off" : ""));
            fire(h, f, core(f).add(f.getLookAngle().multiply(1, 0, 1).normalize().scale(8)).add(0, 1.8, 0), core(f), 8, 0);
            h.assertTrue(f.isShattered() && !f.fuseBurns(), "its core is " + state(f).core(anatomy(f)));
        });
        double[] low = {TOP};
        h.onEachTick(() -> low[0] = f.isRemoved() ? low[0] : Math.min(low[0], at(h, f).y));
        h.runAfterDelay(40, () -> {
            h.assertTrue(f.isRemoved() && low[0] < FLOATS - 1.5, "it went down to " + low[0]);
            h.assertTrue(golem.getHealth() == golem.getMaxHealth(), "it went off all the same");
            h.succeed();
        });
    }

    /** On land it lies where it is, till somebody steps on it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "lurker-land", timeoutTicks = 200)
    public static void onLandItGoesOffUnderfoot(GameTestHelper h) {
        Floater f = natural(h, InfectedTypes.FLOATER.get(), new Vec3(8.5, 0, 8.5));
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(11.5, 0, 8.5));
        golem.setNoAi(true);
        h.runAfterDelay(60, () -> {
            h.assertTrue(f.isAlive() && !f.fuseBurns() && at(h, f).distanceTo(new Vec3(8.5, 0, 8.5)) < 0.1, "it is at " + at(h, f) + (f.fuseBurns() ? ", about to go off" : ""));
            golem.setPos(f.position().add(0.2, 0.6, 0));
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(f.isRemoved() && golem.getHealth() < golem.getMaxHealth(), "stepped on, it did not go off");
            h.succeed();
        });
    }

    // --- the lurer

    /** Of it there is only the lamp out of the water, lit; and it drifts, which a buoy does not. */
    @GameTest(template = SEA, batch = "lurker-lamp", timeoutTicks = 300)
    public static void onlyItsLampIsOut(GameTestHelper h) {
        Lurer l = natural(h, InfectedTypes.LURER.get(), new Vec3(10.5, 5, 10.5));
        Vec3 from = l.position();
        h.runAfterDelay(200, () -> {
            double top = h.absoluteVec(new Vec3(0, TOP, 0)).y, went = l.position().subtract(from).horizontalDistance();
            h.assertTrue(l.lamp() == Lurer.LIT && !l.isDormant(), "its lamp is " + l.lamp());
            h.assertTrue(l.getBoundingBox().maxY < top && lampOf(l).getBoundingBox().getCenter().y > top + 0.2, "it hangs at " + at(h, l) + ", its lamp at " + h.relativeVec(l.lampAt()));
            h.assertTrue(went > 0.8 && went < 1.7, "in ten seconds it drifted " + went);
            h.succeed();
        });
    }

    /**
     * A boat that lies still it does not hear, nor one that goes about further off; one under way close by it does: the lamp
     * goes out, half a second later it calls, and the sunken near by wake and come there. Then it is gone.
     */
    @GameTest(template = SEA, batch = "lurker-call", timeoutTicks = 400)
    public static void itCallsTheOthers(GameTestHelper h) {
        Lurer l = natural(h, InfectedTypes.LURER.get(), new Vec3(17.5, 14, 10.5));
        WaterInfected sleeper = SunkenGameTests.asleep(h, new Vec3(17.5, BED, 17.5));
        Boat boat = manned(h, new Vec3(2.5, 15.4, 10.5));
        double[] far = {0};
        long[] out = {0}, awake = {0};
        h.onEachTick(() -> {
            long t = h.getTick();
            // To and fro out of its hearing; then nearer, still; then under way.
            double go = t < 80 ? (t / 10 % 2 == 0 ? 0.1 : -0.1) : t < 160 ? 0 : 0.12;
            if (t == 85) boat.moveTo(h.absoluteVec(new Vec3(7.5, 15.4, 10.5)));
            if (t < 220) boat.setDeltaMovement(go, 0, 0);
            if (t == 150) h.assertTrue(boat.distanceTo(l) < 11.5 && l.lamp() == Lurer.LIT, "a boat that lies still " + boat.distanceTo(l) + " off puts its lamp out");
            if (out[0] == 0 && l.lamp() == Lurer.OUT) {
                out[0] = t;
                far[0] = boat.distanceTo(l);
                h.assertTrue(t > 160, "its lamp went out at " + t + ", the boat " + far[0] + " off");
                h.assertTrue(sleeper.isDormant(), "the others wake before it calls");
            }
            if (awake[0] == 0 && !sleeper.isDormant()) awake[0] = t;
        });
        h.runAfterDelay(260, () -> {
            h.assertTrue(out[0] > 0 && far[0] <= 12.5, "its lamp did not go out: the boat is " + boat.distanceTo(l) + " off");
            h.assertTrue(awake[0] - out[0] >= 9 && awake[0] - out[0] <= 12, "it called " + (awake[0] - out[0]) + " ticks after its lamp went out");
            h.assertTrue(at(h, l).y < HANGS - 3 && l.lamp() == Lurer.OUT, "it is still there: " + at(h, l));
            h.succeed();
        });
    }

    /** How far its call carries, and that it does not go for anybody itself. */
    @GameTest(template = SEA, batch = "lurker-reach", timeoutTicks = 200)
    public static void itsCallCarries(GameTestHelper h) {
        Lurer l = natural(h, InfectedTypes.LURER.get(), new Vec3(10.5, 14, 10.5));
        List<WaterInfected> all = new ArrayList<>();
        for (double off : new double[] {46, 50}) {
            WaterInfected s = SunkenGameTests.asleep(h, new Vec3(10.5, BED, 10.5));
            s.moveTo(l.getX(), l.getY() + off, l.getZ(), 0, 0);
            all.add(s);
        }
        h.runAfterDelay(5, () -> {
            l.heard(l.position().add(5, 1, 0));
            h.assertTrue(l.lamp() == Lurer.OUT, "a noise five blocks off leaves its lamp " + l.lamp());
            for (int i = 0; i < 12; i++) l.aiStep();
            h.assertTrue(!all.get(0).isDormant() && all.get(1).isDormant(), "46 blocks over it one " + (all.get(0).isDormant() ? "sleeps" : "wakes") + ", 50 over it " + (all.get(1).isDormant() ? "it sleeps" : "it wakes"));
            h.assertTrue(all.get(0).lead() != null && all.get(0).lead().distanceTo(l.position().add(5, 1, 0)) < 1.5 && l.getTarget() == null && l.lead() == null, "it goes to " + all.get(0).lead());
            all.forEach(Entity::discard);
            h.succeed();
        });
    }

    /** After a minute of quiet it shines again, somewhere else near by; a noise in that minute, and it begins anew. */
    @GameTest(template = SEA, batch = "lurker-again", timeoutTicks = 2400)
    public static void itShinesAgain(GameTestHelper h) {
        Lurer l = natural(h, InfectedTypes.LURER.get(), new Vec3(4.5, 14, 4.5));
        Vec3 from = l.position();
        h.runAfterDelay(10, () -> l.heard(l.position()));
        h.runAfterDelay(800, () -> noise(h, new Vec3(10.5, 15.5, 10.5), 40));
        h.runAfterDelay(1900, () -> h.assertTrue(l.lamp() == Lurer.OUT && at(h, l).y < HANGS - 2, "1100 ticks after the last noise it is at " + at(h, l) + ", its lamp " + l.lamp()));
        h.runAfterDelay(2150, () -> {
            double off = l.position().subtract(from).horizontalDistance();
            h.assertTrue(l.lamp() == Lurer.LIT && Math.abs(at(h, l).y - HANGS) < 0.1, "it is at " + at(h, l) + ", its lamp " + l.lamp());
            h.assertTrue(off > 6 && off < 18, "it came up " + off + " from where it was");
            h.succeed();
        });
    }

    /** The lamp breaks with one shot, the weakest there is: then it calls nobody, and goes for whoever it hears, itself. */
    @GameTest(template = SEA, batch = "lurker-breaks", timeoutTicks = 400)
    public static void itsLampBreaks(GameTestHelper h) {
        Lurer l = natural(h, InfectedTypes.LURER.get(), new Vec3(10.5, 14, 10.5));
        WaterInfected sleeper = SunkenGameTests.asleep(h, new Vec3(2.5, BED, 2.5));
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, new Vec3(16.5, 14, 10.5));
        golem.setNoAi(true);
        h.runAfterDelay(5, () -> {
            h.assertTrue(lampOf(l).hurt(h.getLevel().damageSources().generic(), 0.1F), "it is not to be struck");
            h.assertTrue(l.lamp() == Lurer.BROKEN && l.getHealth() == l.getMaxHealth(), "its lamp is " + l.lamp());
            h.assertTrue(h.getLevel().getEntities((Entity) null, l.getBoundingBox().inflate(3), e -> e instanceof LampPart).isEmpty(), "broken, it is still there to strike");
            l.heard(golem.position());
        });
        h.succeedWhen(() -> {
            h.assertTrue(golem.getHealth() < golem.getMaxHealth(), "it does not claw them: it is at " + at(h, l));
            h.assertTrue(sleeper.isDormant() && l.lamp() == Lurer.BROKEN && l.holds() == null, "it called, or holds them");
        });
    }

    /** An arrow that goes through the lamp breaks it, though the game has it strike the body; one in the body makes it call. */
    @GameTest(template = SEA, batch = "lurker-arrow", timeoutTicks = 100)
    public static void aShotFindsTheLamp(GameTestHelper h) {
        Lurer one = natural(h, InfectedTypes.LURER.get(), new Vec3(5.5, 14, 10.5)), two = natural(h, InfectedTypes.LURER.get(), new Vec3(15.5, 14, 10.5));
        h.runAfterDelay(5, () -> {
            fire(h, one, one.lampAt().add(-9, 1, 0), one.lampAt(), 1, 0);
            h.assertTrue(one.lamp() == Lurer.BROKEN, "one through the lamp leaves it " + one.lamp());
            Vec3 chest = two.position().add(0, 1.1, 0);
            fire(h, two, chest.add(9, 0, 0), chest, 1, 0);
            h.assertTrue(two.lamp() == Lurer.OUT, "one in the chest leaves its lamp " + two.lamp());
            h.succeed();
        });
    }

    // --- where they come

    /** The floater and the lurer in open water at sea, and no second lurer within 64 blocks; the hauler where it is 8 to 13 deep: from further down his chain does not reach the top. */
    @GameTest(template = SEA, batch = "lurker-where", timeoutTicks = 100, skyAccess = true)
    public static void theyComeWhereTheyBelong(GameTestHelper h) {
        // The lurer is put 57 and 71 blocks off: in a chunk that is not kept nobody would find it there.
        ServerLevel level = h.getLevel();
        List<ChunkPos> far = Stream.of(40, 50).map(d -> new ChunkPos(h.absolutePos(new BlockPos(10 + d, 14, 10 + d)))).distinct().toList();
        far.forEach(c -> level.setChunkForced(c.x, c.z, true));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(far.stream().allMatch(c -> level.isPositionEntityTicking(c.getWorldPosition())), "the land there is not kept yet")).thenExecute(() -> {
            BlockPos middle = h.absolutePos(new BlockPos(10, 8, 10)), side = h.absolutePos(new BlockPos(3, 8, 10));
            BlockPos from = h.absolutePos(BlockPos.ZERO), to = h.absolutePos(new BlockPos(20, 20, 20));
            Holder<Biome> was = h.getLevel().getBiome(middle);
            // Those of the tests before this one.
            h.getLevel().getEntitiesOfClass(Lurer.class, new AABB(middle).inflate(256)).forEach(Entity::discard);
            try {
                h.assertTrue(comes(h, middle).equals(List.of("sunken")), "in a lake 14 deep come " + comes(h, middle));
                for (int x : new int[] {3, 10}) h.setBlock(new BlockPos(x, 2, 10), Blocks.STONE);
                h.assertTrue(comes(h, middle).equals(List.of("sunken", "hauler")), "in a lake come " + comes(h, middle));
                fill(h, from, to, Biomes.OCEAN);
                h.assertTrue(comes(h, middle).equals(List.of("sunken", "floater", "lurer", "hauler")), "at sea come " + comes(h, middle));
                h.assertTrue(comes(h, side).equals(List.of("sunken", "hauler")), "near a wall come " + comes(h, side));
                fill(h, from, to, Biomes.RIVER);
                h.assertTrue(comes(h, middle).equals(List.of("sunken", "hauler")), "in a river far from the sea come " + comes(h, middle));
                fill(h, from, to, Biomes.OCEAN);
                Lurer one = (Lurer) h.spawn(InfectedTypes.LURER.get(), new Vec3(10.5, 14, 10.5));
                one.setNoAi(true);
                one.moveTo(one.getX() + 40, one.getY(), one.getZ() + 40, 0, 0);
                h.assertTrue(comes(h, middle).equals(List.of("sunken", "floater", "hauler")), "57 blocks from a lurer come " + comes(h, middle));
                one.moveTo(one.getX() + 10, one.getY(), one.getZ() + 10, 0, 0);
                h.assertTrue(comes(h, middle).contains("lurer"), "71 blocks from a lurer comes none");
                one.discard();
                // A roof over it; and a bed that is too high for the hauler.
                h.setBlock(new BlockPos(10, 18, 10), Blocks.STONE);
                h.assertTrue(comes(h, middle).equals(List.of("sunken", "hauler")), "under a roof come " + comes(h, middle));
                h.setBlock(new BlockPos(10, 18, 10), Blocks.AIR);
                for (int y = 3; y < 9; y++) h.setBlock(new BlockPos(10, y, 10), Blocks.STONE);
                h.assertTrue(comes(h, middle.above(2)).equals(List.of("sunken", "floater", "lurer")), "where it is seven deep come " + comes(h, middle.above(2)));
            } finally {
                fill(h, from, to, was.unwrapKey().orElseThrow());
            }
            far.forEach(c -> level.setChunkForced(c.x, c.z, false));
        }).thenSucceed();
    }

    /** What the threat allows. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void eachFromItsThreat(GameTestHelper h) {
        List<Instead.Entry> all = Instead.ALL.of(EntityType.DROWNED).with();
        for (String of : List.of("sunken 0", "floater 15", "lurer 30", "hauler 45")) {
            String[] w = of.split(" ");
            h.assertTrue(all.stream().anyMatch(e -> e.entity().equals(ApocMobs.id(w[0])) && e.from() == Float.parseFloat(w[1])), "no " + of);
        }
        h.succeed();
    }

    // --- the hauler

    /** He sleeps on the bed; a noise wakes him, and he walks there along it, slowly, and up over what lies in his way. */
    @GameTest(template = SEA, batch = "lurker-walks", timeoutTicks = 400)
    public static void heWalksOnTheBed(GameTestHelper h) {
        for (int z = 1; z < 20; z++) for (int y = 2; y < 4; y++) h.setBlock(new BlockPos(9, y, z), Blocks.STONE);
        Hauler b = natural(h, InfectedTypes.HAULER.get(), new Vec3(2.5, 8, 2.5));
        h.assertTrue(b.dormancy() == Infected.STANDING && Math.abs(at(h, b).y - BED) < 0.01, "he is at " + at(h, b) + ", " + b.dormancy());
        h.runAfterDelay(10, () -> noise(h, new Vec3(18.5, 15.5, 2.5), 60));
        double[] x = new double[1];
        h.runAfterDelay(20, () -> x[0] = b.getX());
        h.runAfterDelay(60, () -> {
            double speed = (b.getX() - x[0]) / 2;
            h.assertTrue(speed > 1.2 && speed < 1.6 && Math.abs(at(h, b).y - BED) < 0.05, "he goes " + speed + " blocks a second, at " + at(h, b));
        });
        h.succeedWhen(() -> h.assertTrue(at(h, b).x > 16 && Math.abs(at(h, b).y - BED) < 0.05, "he did not get there: " + at(h, b)));
    }

    /**
     * A boat under way he hears from the bed: he swings the anchor for a second and a half and throws it. Hooked, she gets no
     * further from his hand than the chain is long, round him and back she may; and once the chain has taken ten she is free.
     */
    @GameTest(template = SEA, batch = "lurker-boat", timeoutTicks = 600)
    public static void heHooksABoat(GameTestHelper h) {
        Hauler b = onTheRock(h, new Vec3(3.5, 7, 10.5));
        b.fallDormant();
        Boat boat = manned(h, new Vec3(7.5, 15.4, 10.5));
        long[] swings = {0}, thrown = {0}, hooked = {0};
        double[] most = {0};
        h.onEachTick(() -> {
            long t = h.getTick();
            if (swings[0] == 0 && b.act() > 0) swings[0] = t;
            if (thrown[0] == 0 && b.anchor() == Hauler.OUT) thrown[0] = t;
            if (hooked[0] == 0 && b.out() != null && b.out().hooked() == boat) hooked[0] = t;
            // She rows to and fro over him, then with all she has away from him, then across.
            Vec3 go = hooked[0] == 0 ? new Vec3(t / 15 % 2 == 0 ? 0.08 : -0.08, 0, 0) : t < hooked[0] + 80 ? new Vec3(0.4, 0, 0) : new Vec3(0, 0, 0.3);
            boat.setDeltaMovement(go);
            if (hooked[0] > 0 && b.out() != null) most[0] = Math.max(most[0], boat.position().distanceTo(b.chest()));
            if (hooked[0] > 0 && t == hooked[0] + 80) {
                h.assertTrue(at(h, boat).x > 12 && boat.position().distanceTo(b.chest()) > 11.7, "at the end of the chain she is at " + at(h, boat) + ", " + boat.position().distanceTo(b.chest()) + " off");
            }
            if (hooked[0] > 0 && t == hooked[0] + 130) {
                h.assertTrue(Math.abs(at(h, boat).z - 10.5) > 2, "she does not get round: " + at(h, boat));
                h.assertTrue(most[0] < 12.05, "she got " + most[0] + " off on twelve blocks of chain");
                boat.setPos(boat.getX(), boat.getY(), h.absoluteVec(new Vec3(0, 0, 10.5)).z);
                List<Entity> chain = chain(h, b.out());
                h.assertTrue(chain.size() >= 22, "of the chain there are " + chain.size() + " pieces to strike");
                chain.get(4).hurt(h.getLevel().damageSources().mobAttack(b), 50);
                chain.get(3).hurt(h.getLevel().damageSources().generic(), 5);
                chain.get(20).hurt(h.getLevel().damageSources().generic(), 4.9F);
                h.assertTrue(b.anchor() == Hauler.OUT, "it broke at 9.9, or by his own hand");
                chain.get(12).hurt(h.getLevel().damageSources().generic(), 0.2F);
                h.assertTrue(b.anchor() == Hauler.GONE && b.out() == null, "it took ten, and holds");
                h.succeed();
            }
        });
        // Asleep he listens once in ten ticks, and the first time she may not have moved yet.
        h.runAfterDelay(20, () -> h.assertTrue(!b.isDormant(), "a boat over him does not wake him"));
        h.runAfterDelay(200, () -> {
            h.assertTrue(hooked[0] > 0, "he has not hooked her: " + b.act() + ", " + b.anchor());
            h.assertTrue(thrown[0] - swings[0] >= HaulGoal.SWINGS - 1 && thrown[0] - swings[0] <= HaulGoal.SWINGS + 1, "he swung it for " + (thrown[0] - swings[0]));
        });
    }

    /** Somebody who swims he hooks as well, and hauls down to himself, three blocks a second, and strikes; until his right arm is off. */
    @GameTest(template = SEA, batch = "lurker-person", timeoutTicks = 600)
    public static void heHaulsSomebodyDown(GameTestHelper h) {
        IronGolem golem = swims(h, new Vec3(14.5, 13, 10.5));
        Hauler b = onTheRock(h, new Vec3(6.5, 5, 10.5));
        long[] hooked = {0};
        double[] off = {0};
        h.onEachTick(() -> {
            if (hooked[0] == 0 && b.out() != null && b.out().hooked() == golem) {
                hooked[0] = h.getTick();
                off[0] = golem.getBoundingBox().getCenter().distanceTo(b.chest());
            }
            if (hooked[0] > 0 && h.getTick() == hooked[0] + 40) {
                double speed = (off[0] - golem.getBoundingBox().getCenter().distanceTo(b.chest())) / 2;
                h.assertTrue(speed > 2.8 && speed < 3.1, "he hauls them in " + speed + " blocks a second, from " + off[0]);
                h.assertTrue(golem.getHealth() == golem.getMaxHealth(), "he struck them from afar");
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(golem.getHealth() < golem.getMaxHealth() - 4, "he does not strike them: " + (b.out() == null ? "no anchor out" : golem.distanceTo(b) + " off")))
                .thenExecute(() -> {
                    h.assertTrue(b.out() != null && b.out().hooked() == golem && golem.distanceTo(b) < 3, "he struck and let go, or from " + golem.distanceTo(b));
                    CompoundTag limbs = new CompoundTag();
                    limbs.putIntArray("limb_states", new int[] {2, 0, 0, 0});
                    AnatomyState state = AnatomyState.CODEC.parse(NbtOps.INSTANCE, limbs).getOrThrow();
                    b.setData(Anatomies.STATE, state);
                    b.anatomyChanged(anatomy(b), state, null);
                }).thenExecuteAfter(2, () -> h.assertTrue(b.out() == null && b.anchor() == Hauler.GONE && !b.mayThrow(), "his arm is off, and he holds them")).thenSucceed();
    }

    /** Dead he holds nobody. */
    @GameTest(template = SEA, batch = "lurker-dead", timeoutTicks = 300)
    public static void deadHeLetsGo(GameTestHelper h) {
        IronGolem golem = swims(h, new Vec3(12.5, 13, 10.5));
        Hauler b = onTheRock(h, new Vec3(6.5, 5, 10.5));
        Anchor[] out = new Anchor[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue((out[0] = b.out()) != null && out[0].hooked() == golem, "not yet")).thenExecute(b::kill)
                .thenExecuteAfter(2, () -> h.assertTrue(out[0].isRemoved() && chain(h, out[0]).isEmpty(), "he is dead, and his chain holds")).thenSucceed();
    }

    /** What meets nobody he hauls in again, for three seconds, and then has it in his hand. */
    @GameTest(template = SEA, batch = "lurker-miss", timeoutTicks = 300)
    public static void aMissTakesHimThreeSeconds(GameTestHelper h) {
        Hauler b = (Hauler) h.spawn(InfectedTypes.HAULER.get(), new Vec3(3.5, BED, 10.5));
        long[] back = {0}, there = {0};
        double[] most = {0};
        h.runAfterDelay(20, () -> b.throwAt(h.absoluteVec(new Vec3(18.5, 9, 10.5))));
        h.onEachTick(() -> {
            if (back[0] > 0 && there[0] == 0 && b.anchor() == Hauler.IN_HAND) there[0] = h.getTick();
            if (b.out() == null) return;
            most[0] = Math.max(most[0], b.out().position().distanceTo(b.chest()));
            if (back[0] == 0 && b.out().comesBack()) back[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(there[0] > 0, "it is not back yet");
            h.assertTrue(most[0] >= 12 && most[0] < 13.5, "it flew " + most[0] + " blocks");
            h.assertTrue(Math.abs(there[0] - back[0] - Anchor.HAULED) <= 3, "he hauled it in for " + (there[0] - back[0]) + " ticks");
        });
    }

    /** A boat one walks about on he hooks as well, and has her moored to his hand as long as he does. */
    @GameTest(template = SEA, batch = "lurker-moored", timeoutTicks = 300)
    public static void heHooksABoatOneWalksOn(GameTestHelper h) {
        Minecart hull = h.spawn(EntityType.MINECART, new Vec3(7.5, 13, 10.5));
        hull.setNoGravity(true);
        List<Double> moored = new ArrayList<>();
        Hauler b = onTheRock(h, new Vec3(6.5, 5, 10.5));
        Supplier<WalkableBoats> was = Boats.setWalkableForTests(() -> boats(hull, (to, length) -> moored.add(to.distanceTo(b.chest()) < 0.01 ? length : -1)));
        h.runAfterDelay(5, () -> b.throwAt(hull.position()));
        h.runAfterDelay(60, () -> {
            Boats.setWalkableForTests(was);
            h.assertTrue(b.out() != null && b.out().hooked() == hull, "he has not hooked her");
            h.assertTrue(moored.size() >= 35 && moored.stream().allMatch(length -> length == 12), "she was moored " + moored.size() + " times, by " + moored.stream().distinct().toList());
            h.succeed();
        });
    }

    /** His core is behind glass, which takes twelve first and all of the blow; what goes through armour goes through it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "lurker-glass")
    public static void hisCoreIsBehindGlass(GameTestHelper h) {
        Hauler b = (Hauler) AnatomyGameTests.target(h, Archetype.HAULER);
        float full = b.getHealth();
        for (int i = 1; i <= 2; i++) {
            fire(h, b, core(b).add(0, 0, -15), core(b), 5, 0);
            h.assertTrue(b.hasGlass() && b.getHealth() == full && state(b).core(anatomy(b)) == 16 && state(b).cover(anatomy(b)) == 12 - 5 * i,
                    i + " rounds of 5 left the glass " + state(b).cover(anatomy(b)) + ", the core " + state(b).core(anatomy(b)) + ", him " + b.getHealth());
        }
        // Of this one, 1 goes through armour.
        fire(h, b, core(b).add(0, 0, -15), core(b), 1, 1);
        h.assertTrue(b.hasGlass() && state(b).core(anatomy(b)) == 13 && b.getHealth() == full - 2, "what goes through left the core " + state(b).core(anatomy(b)) + ", him " + b.getHealth());
        fire(h, b, core(b).add(0, 0, -15), core(b), 30, 0);
        h.assertTrue(!b.hasGlass() && state(b).core(anatomy(b)) == 13 && b.isAlive(), "the one that breaks the glass left the core " + state(b).core(anatomy(b)));
        Hauler copy = (Hauler) InfectedTypes.HAULER.get().create(h.getLevel());
        copy.load(b.saveWithoutId(new CompoundTag()));
        h.assertTrue(state(copy).cover(anatomy(copy)) == 0, "read again it has its glass");
        fire(h, b, core(b).add(0, 0, -15), core(b), 5, 0);
        h.assertTrue(state(b).shattered() && b.isDeadOrDying(), "behind it the core is left " + state(b).core(anatomy(b)));
        h.succeed();
    }

    // ---

    private static Vec3 at(GameTestHelper h, Entity e) {
        return h.relativeVec(e.position());
    }

    private static void noise(GameTestHelper h, Vec3 at, float loudness) {
        NoiseEvent.post(h.getLevel(), h.absoluteVec(at), loudness, ApocMobs.id("gametest/engine"), null);
    }

    /** One as nature puts it there. */
    @SuppressWarnings("unchecked")
    private static <T extends Infected> T natural(GameTestHelper h, EntityType<Infected> type, Vec3 at) {
        T one = (T) h.spawn(type, at);
        one.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(one.blockPosition()), MobSpawnType.NATURAL, null);
        return one;
    }

    /** One on a rock under him: from the tank's bed the chain would not reach far across at the top. */
    private static Hauler onTheRock(GameTestHelper h, Vec3 at) {
        BlockPos foot = BlockPos.containing(at);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 2; y < foot.getY(); y++) h.setBlock(new BlockPos(foot.getX() + x, y, foot.getZ() + z), Blocks.STONE);
        return (Hauler) h.spawn(InfectedTypes.HAULER.get(), at);
    }

    /** A boat, and somebody in her who does not row. */
    private static Boat manned(GameTestHelper h, Vec3 at) {
        Boat boat = h.spawn(EntityType.BOAT, at);
        h.spawn(EntityType.VILLAGER, at.add(0, 0.5, 0)).startRiding(boat, true);
        return boat;
    }

    /** Somebody who swims round and round. */
    private static IronGolem swims(GameTestHelper h, Vec3 at) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, at);
        golem.removeFreeWill();
        h.onEachTick(() -> {
            double a = h.getTick() * 0.2;
            golem.setDeltaMovement(Math.cos(a) * 0.12, 0, Math.sin(a) * 0.12);
        });
        return golem;
    }

    private static LampPart lampOf(Lurer l) {
        return (LampPart) l.level().getEntities((Entity) null, l.getBoundingBox().inflate(2), e -> e instanceof LampPart lamp && lamp.getParent() == l).getFirst();
    }

    private static List<Entity> chain(GameTestHelper h, Anchor of) {
        return h.getLevel().getEntities((Entity) null, of.getBoundingBox().inflate(16), e -> e instanceof ChainPart part && part.getParent() == of && part.isPickable());
    }

    /** What may come where a drowned would at {@code at}, whatever the threat; the finned does wherever the sunken does. */
    private static List<String> comes(GameTestHelper h, BlockPos at) {
        return Instead.ALL.of(EntityType.DROWNED).with().stream().filter(e -> e.fits(h.getLevel(), at)).map(e -> e.entity().getPath()).filter(id -> !id.equals("finned")).toList();
    }

    private static void fill(GameTestHelper h, BlockPos from, BlockPos to, ResourceKey<Biome> biome) {
        FillBiomeCommand.fill(h.getLevel(), from, to, h.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(biome));
    }

    private interface Moors {
        void moor(Vec3 to, double length);
    }

    /** Boats to walk about on, of which {@code hull} is the only one, half a block about it. */
    private static WalkableBoats boats(Entity hull, Moors moors) {
        return (WalkableBoats) Proxy.newProxyInstance(WalkableBoats.class.getClassLoader(), new Class<?>[] {WalkableBoats.class}, (self, method, args) -> switch (method.getName()) {
            case "near" -> hull.getBoundingBox().inflate((double) args[2]).contains((Vec3) args[1]) ? Optional.of(hull) : Optional.empty();
            case "moor" -> {
                moors.moor((Vec3) args[1], (double) args[2]);
                yield null;
            }
            default -> method.invoke(WalkableBoats.ABSENT, args);
        });
    }
}
