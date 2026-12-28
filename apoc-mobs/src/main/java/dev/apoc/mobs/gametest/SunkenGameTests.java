package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.entity.Held;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.kind.Instead;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The sunken, in a tank of its own (tools/structures/build_sea_tests.py): what stands on its bed has its feet at {@link #BED},
 * the water's top is at {@link #TOP}, and fourteen blocks of water are between them.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SunkenGameTests {
    static final String SEA = "gametest/sea";
    static final double BED = 2, TOP = 15.89;
    private static final Vec3 ON_BED = new Vec3(10.5, BED, 10.5);

    private SunkenGameTests() {}

    // --- asleep

    /** Put into the middle of the water by nature it stands on the bed, on its feet, its face to the light, and stays there. That is saved with it. */
    @GameTest(template = SEA, batch = "sunken-bed", timeoutTicks = 100)
    public static void itStandsOnTheBed(GameTestHelper h) {
        h.setBlock(new BlockPos(13, 2, 10), Blocks.GLOWSTONE);
        // Light is worked out on a thread of its own.
        BlockPos lit = h.absolutePos(new BlockPos(12, 3, 10));
        WaterInfected[] one = new WaterInfected[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getBrightness(LightLayer.BLOCK, lit) > 11, "no light yet")).thenExecuteAfter(5, () -> {
            WaterInfected s = one[0] = asleep(h, new Vec3(10.5, 9, 10.5));
            h.assertTrue(s.dormancy() == Infected.STANDING && !s.isLying(), "it is " + s.dormancy());
            h.assertTrue(Math.abs(at(h, s).y - BED) < 0.01, "it stands at " + at(h, s));
            h.assertTrue(Math.abs(Mth.wrapDegrees(s.getYRot() + 90)) < 20, "the light is to the east, and it faces " + s.getYRot());
            WaterInfected copy = (WaterInfected) InfectedTypes.SUNKEN.get().create(h.getLevel());
            copy.load(s.saveWithoutId(new CompoundTag()));
            h.assertTrue(copy.dormancy() == Infected.STANDING, "read again it is " + copy.dormancy());
        }).thenExecuteAfter(60, () -> h.assertTrue(one[0].isDormant() && at(h, one[0]).distanceTo(ON_BED) < 0.05, "it did not stay: " + at(h, one[0]))).thenSucceed();
    }

    /** On land one does not sleep. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void onLandItIsAwake(GameTestHelper h) {
        h.assertFalse(asleep(h, new Vec3(8.5, 0, 8.5)).isDormant(), "it sleeps on land");
        h.succeed();
    }

    /** Asleep and undisturbed it does what others do every tick one tick in ten; the game still counts how long nobody was near. A blow, and it is all there. */
    @GameTest(template = SEA, batch = "sunken-cost", timeoutTicks = 200)
    public static void asleepItCostsLittle(GameTestHelper h) {
        List<WaterInfected> all = IntStream.range(0, 50).mapToObj(i -> asleep(h, new Vec3(2.5 + i % 10 * 1.6, 3, 2.5 + i / 10 * 3))).toList();
        int[] before = new int[1];
        WaterInfected[] struck = new WaterInfected[1];
        // Their chunks do not all tick at once.
        h.startSequence().thenWaitUntil(() -> h.assertTrue(all.stream().allMatch(Entity::onGround), "they do not stand yet")).thenExecute(() -> {
            // The game counts this down in each tick a mob does in full.
            all.forEach(s -> s.invulnerableTime = 1000);
        }).thenExecuteAfter(100, () -> {
            int full = all.stream().mapToInt(s -> 1000 - s.invulnerableTime).sum();
            h.assertTrue(full >= 450 && full <= 550, "fifty asleep for a hundred ticks did " + full + " of them in full");
            // Not one whose turn it is in this very tick: these all count as the same.
            WaterInfected one = all.stream().filter(s -> (s.tickCount + s.getId()) % 10 != 0).findFirst().orElseThrow();
            struck[0] = one;
            int alone = one.getNoActionTime();
            for (int i = 0; i < 20; i++) one.tick();
            h.assertTrue(one.getNoActionTime() - alone == 20, "in twenty ticks the game thinks nobody was near for " + (one.getNoActionTime() - alone));
            one.invulnerableTime = 0;
            one.hurt(h.getLevel().damageSources().generic(), 1);
            before[0] = one.invulnerableTime;
        }).thenExecuteAfter(8, () -> {
            WaterInfected one = struck[0];
            h.assertTrue(!one.isDormant() && before[0] - one.invulnerableTime >= 7, "struck, it does not tick as others do: " + (before[0] - one.invulnerableTime) + " of 8");
        }).thenSucceed();
    }

    // --- what it hears and feels

    /**
     * The noise of an engine at the top wakes it, and it comes straight up under it, six blocks a second. The water boils there, and is heard to, a second before.
     */
    @GameTest(template = SEA, batch = "sunken-rise", timeoutTicks = 300)
    public static void anEngineBringsItUp(GameTestHelper h) {
        WaterInfected s = asleep(h, ON_BED);
        Vec3 noise = new Vec3(10.5, 15.5, 10.5);
        long[] told = {0}, low = {0}, high = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> hears = e -> {
            if (e.getLevel() == h.getLevel() && e.getSound() != null && e.getSound().value() == MobsSounds.WATER_RISE.get() && h.relativeVec(e.getPosition()).distanceTo(new Vec3(10.5, 16, 10.5)) < 1.5) told[0] = h.getTick();
        };
        NeoForge.EVENT_BUS.addListener(hears);
        h.runAfterDelay(20, () -> noise(h, noise, 40));
        h.onEachTick(() -> {
            Vec3 at = at(h, s);
            h.assertTrue(at.multiply(1, 0, 1).distanceTo(new Vec3(10.5, 0, 10.5)) < 0.3, "it does not come straight up: " + at);
            if (low[0] == 0 && at.y > 5) low[0] = h.getTick();
            if (high[0] == 0 && at.y > 14) high[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(high[0] > 0 && h.getTick() > high[0] + 8, "it is at " + at(h, s) + (s.isDormant() ? ", asleep" : ""));
            NeoForge.EVENT_BUS.unregister(hears);
            double speed = 9.0 * 20 / (high[0] - low[0]);
            h.assertTrue(speed > 5.5 && speed < 6.7, "it comes up " + speed + " blocks a second");
            h.assertTrue(at(h, s).y < TOP - WaterInfected.UP_TO + 0.05, "it stands out of the water: " + at(h, s));
            h.assertTrue(told[0] > 0 && high[0] - told[0] >= 15 && high[0] - told[0] <= 40, "it was up at " + high[0] + ", told of at " + told[0]);
        });
    }

    /** Up to its chest it comes out of the water and no further, from however deep: its way up is no jump. */
    @GameTest(template = SEA, batch = "sunken-chest", timeoutTicks = 300)
    public static void itStaysInTheWaterToItsChest(GameTestHelper h) {
        List<WaterInfected> all = new ArrayList<>();
        double[] most = new double[6];
        // From heights that are no multiple of what it goes in a tick from one another.
        for (int i = 0; i < most.length; i++) {
            for (int y = 2; y < 2 + i % 3; y++) h.setBlock(new BlockPos(3 + 2 * i, y, 10), Blocks.STONE);
            if (i > 2) h.setBlock(new BlockPos(3 + 2 * i, 2 + i % 3, 10), Blocks.SOUL_SAND);
            all.add(asleep(h, new Vec3(3.5 + 2 * i, 7, 10.5)));
        }
        h.runAfterDelay(20, () -> all.forEach(s -> s.heard(h.absoluteVec(at(h, s).with(Direction.Axis.Y, 15.5)))));
        h.onEachTick(() -> {
            for (int i = 0; i < most.length; i++) most[i] = Math.max(most[i], at(h, all.get(i)).y);
        });
        h.runAfterDelay(110, () -> {
            for (double y : most) h.assertTrue(Math.abs(y - (TOP - WaterInfected.UP_TO)) < 0.15, "their feet came as high as " + Arrays.toString(most) + ", not " + (TOP - WaterInfected.UP_TO));
            h.succeed();
        });
    }

    /** In water no deeper than it is tall there is a second's notice all the same. */
    @GameTest(template = SEA, batch = "sunken-shallow", timeoutTicks = 200)
    public static void inShallowWaterItWaits(GameTestHelper h) {
        for (int x = 8; x <= 13; x++) for (int z = 8; z <= 13; z++) for (int y = 2; y <= 11; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        WaterInfected s = asleep(h, new Vec3(10.5, 12, 10.5));
        long[] rises = {0}, up = {0};
        h.runAfterDelay(20, () -> noise(h, new Vec3(10.5, 15.8, 10.5), 40));
        h.onEachTick(() -> {
            if (rises[0] == 0 && s.rising()) rises[0] = h.getTick();
            if (up[0] == 0 && at(h, s).y > 14) up[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(up[0] > 0, "it is at " + at(h, s));
            h.assertTrue(rises[0] > 0 && up[0] - rises[0] >= 18, "it was up " + (up[0] - rises[0]) + " ticks after the water began to boil");
        });
    }

    /** Somebody who swims slowly over it, and somebody who paddles by, it does not hear; one who swims fast it does. One on land hears neither. */
    @GameTest(template = SEA, batch = "sunken-swim", timeoutTicks = 300)
    public static void onlyFastSwimmingIsHeard(GameTestHelper h) {
        WaterInfected s = asleep(h, ON_BED);
        Infected ashore = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(10.5, BED, 4.5));
        ashore.setNoAi(true);
        ashore.setInvulnerable(true);
        ServerPlayer p = swimmer(h, new Vec3(8.5, 14.6, 10.5));
        ServerPlayer rower = TestPlayers.fighter(h, new Vec3(12.5, 15.5, 10.5));
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(12.5, 15.4, 10.5));
        rower.startRiding(boat, true);
        long[] fast = {0};
        h.onEachTick(() -> {
            long t = h.getTick();
            boat.setPaddleState(true, true);
            // To and fro over it.
            p.moveTo(h.absoluteVec(new Vec3(10.5 + 2 * Math.sin(t / 10.0), 14.6, 10.5)));
            if (t < 100) return;
            p.setSwimming(true);
            if (fast[0] == 0) {
                h.assertTrue(s.isDormant(), "slow swimming or paddles woke it");
                fast[0] = t;
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(fast[0] > 0 && !s.isDormant(), "fast swimming does not wake it");
            h.assertTrue(ashore.lead() == null, "one that is not of the water heard it");
            TestPlayers.leave(p);
            TestPlayers.leave(rower);
        });
    }

    /** Awake, it does not find one who keeps still five blocks off, in the water or on land, where a shambler does. */
    @GameTest(template = SEA, batch = "sunken-blind", timeoutTicks = 200)
    public static void itIsBlind(GameTestHelper h) {
        deck(h);
        WaterInfected s = awake(h, new Vec3(10.5, BED, 5.5)), ashore = awake(h, new Vec3(4.5, 17, 18.5));
        ServerPlayer diver = swimmer(h, new Vec3(10.5, BED, 10.8)), stands = TestPlayers.fighter(h, new Vec3(9.8, 17, 18.5));
        Villager villager = h.spawn(EntityType.VILLAGER, new Vec3(10.5, 17, 17.5));
        villager.setNoAi(true);
        h.onEachTick(() -> h.assertTrue(s.getTarget() == null && ashore.getTarget() == null && s.lead() == null && ashore.lead() == null,
                "it goes for " + s.getTarget() + " in the water, for " + ashore.getTarget() + " on land"));
        h.runAfterDelay(100, () -> {
            Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(4.5, 17, 17));
            h.runAfterDelay(60, () -> {
                LivingEntity found = shambler.getTarget();
                TestPlayers.leave(diver);
                TestPlayers.leave(stands);
                h.assertTrue(found != null, "a shambler there finds nobody either: the test shows nothing");
                h.succeed();
            });
        });
    }

    /** By touch: in the water whoever is within two blocks, on land only who walks as near as that; who stands or creeps there it passes by. */
    @GameTest(template = SEA, batch = "sunken-touch", timeoutTicks = 200)
    public static void whomItFeels(GameTestHelper h) {
        deck(h);
        WaterInfected s = awake(h, new Vec3(10.5, BED, 5.5)), ashore = awake(h, new Vec3(4.5, 17, 18.5));
        ServerPlayer diver = swimmer(h, new Vec3(10.5, BED, 7.5)), p = TestPlayers.fighter(h, new Vec3(6.5, 17, 18.5));
        try {
            diver.doTick();
            h.assertTrue(diver.isInWater(), "the diver is not in the water");
            h.assertTrue(s.feels(diver) && s.prey() == diver, "it does not feel one two blocks off in the water");
            diver.moveTo(h.absoluteVec(new Vec3(10.5, BED, 9.5)));
            h.assertFalse(s.feels(diver), "it feels one four blocks off");
            h.assertFalse(ashore.feels(p), "it knows of one who stands two blocks off");
            p.setKnownMovement(new Vec3(0.2, 0, 0));
            h.assertTrue(ashore.feels(p), "it does not know of one who walks two blocks off");
            p.setShiftKeyDown(true);
            h.assertFalse(ashore.feels(p), "it knows of one who creeps two blocks off");
            p.setKnownMovement(Vec3.ZERO);
            p.moveTo(h.absoluteVec(new Vec3(5.05, 17, 18.5)));
            h.assertTrue(ashore.feels(p), "it does not know of one it has bumped into");
        } finally {
            TestPlayers.leave(diver);
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** Asleep, somebody near does not wake it unless they come within its touch. */
    @GameTest(template = SEA, batch = "sunken-near", timeoutTicks = 200)
    public static void nearIsNotEnoughToWakeIt(GameTestHelper h) {
        WaterInfected s = asleep(h, ON_BED);
        ServerPlayer p = swimmer(h, new Vec3(10.5, BED, 14));
        h.runAfterDelay(60, () -> {
            h.assertTrue(s.isDormant(), "one three blocks off woke it");
            p.moveTo(h.absoluteVec(new Vec3(10.5, BED, 12.5)));
        });
        h.runAfterDelay(90, () -> {
            TestPlayers.leave(p);
            h.assertFalse(s.isDormant(), "one it could touch did not wake it");
            h.succeed();
        });
    }

    // --- holding on

    /**
     * It takes hold of whoever is in the water and they go down a block and a half a second, try as they may to swim up, no faster for three that hold them and no more than three do;
     * across they still get on, at half the pace. Now and then it claws them.
     */
    @GameTest(template = SEA, batch = "sunken-grip", timeoutTicks = 400)
    public static void itDragsThemDown(GameTestHelper h) {
        ServerPlayer p = swimmer(h, new Vec3(10.5, 13, 10.5));
        List<WaterInfected> all = new ArrayList<>(List.of(awake(h, new Vec3(10.5, 12, 11.6))));
        double[] from = new double[2];
        float whole = p.getHealth();
        h.onEachTick(() -> p.setJumping(true));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(all.getFirst().holds() == p && Held.holders(p) == 1, "it does not hold him: " + all.getFirst().getTarget()))
                .thenExecuteAfter(2, () -> {
                    from[0] = p.getY();
                    from[1] = p.getX() + p.getZ();
                })
                .thenExecuteAfter(40, () -> {
                    double down = from[0] - p.getY();
                    h.assertTrue(Math.abs(p.getX() + p.getZ() - from[1]) < 0.05, "its claw knocked him aside, " + (p.getX() + p.getZ() - from[1]));
                    h.assertTrue(down > 2.8 && down < 3.2, "held by one he went down " + down + " blocks in two seconds");
                    h.assertTrue(all.getFirst().holds() == p && all.getFirst().distanceTo(p) < 1.5, "it lost him: " + at(h, all.getFirst()) + " and " + h.relativeVec(p.position()));
                    h.assertTrue(p.getHealth() < whole, "it does not claw him");
                    p.setHealth(whole);
                    for (int i = 0; i < 3; i++) all.add(awake(h, h.relativeVec(p.position()).add(1.2 * Math.sin(i * 2.1), 0, 1.2 * Math.cos(i * 2.1))));
                })
                .thenWaitUntil(() -> h.assertTrue(Held.holders(p) == 3, Held.holders(p) + " hold him"))
                .thenExecuteAfter(2, () -> from[0] = p.getY())
                .thenExecuteAfter(20, () -> {
                    double down = from[0] - p.getY();
                    h.assertTrue(down > 1.4 && down < 1.6, "held by three he went down " + down + " blocks in a second");
                    h.assertTrue(all.stream().filter(s -> s.holds() == p).count() == 3, "of four " + all.stream().filter(s -> s.holds() == p).count() + " hold him");
                    double x = p.getX();
                    p.move(MoverType.SELF, new Vec3(0.2, 0, 0));
                    h.assertTrue(Math.abs(p.getX() - x - 0.1) < 1e-6, "of two tenths of a block he gets " + (p.getX() - x));
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** Dead, with both arms gone, or with whoever it holds out of the water, it lets go. With one arm it holds on. */
    @GameTest(template = SEA, batch = "sunken-lets-go", timeoutTicks = 600)
    public static void itLetsGo(GameTestHelper h) {
        // Something to stand on, level with the water, within its reach.
        h.setBlock(new BlockPos(11, 15, 10), Blocks.STONE);
        ServerPlayer p = swimmer(h, new Vec3(10.5, 14.6, 10.5));
        WaterInfected[] s = new WaterInfected[1];
        Runnable next = () -> {
            if (s[0] != null) s[0].discard();
            p.setHealth(p.getMaxHealth());
            p.moveTo(h.absoluteVec(new Vec3(10.5, 14.6, 10.5)));
            s[0] = awake(h, new Vec3(10.5, 13.8, 11.6));
        };
        Runnable holds = () -> h.assertTrue(s[0].holds() == p && Held.holders(p) == 1, "it does not hold him");
        Runnable free = () -> h.assertTrue((s[0].isRemoved() || s[0].holds() == null) && Held.holders(p) == 0, "it still holds him, " + s[0].getHealth() + ", " + Held.holders(p));
        h.startSequence()
                .thenExecute(next).thenWaitUntil(holds)
                .thenExecute(() -> s[0].hurt(h.getLevel().damageSources().generic(), 1000))
                .thenExecuteAfter(3, free)
                .thenExecute(next).thenWaitUntil(holds)
                .thenExecute(() -> arms(s[0], 2, 0))
                .thenExecuteAfter(5, holds)
                .thenExecute(() -> arms(s[0], 2, 2))
                .thenExecuteAfter(4, free)
                .thenExecute(next).thenWaitUntil(holds)
                .thenExecute(() -> p.moveTo(h.absoluteVec(new Vec3(11.5, 16, 10.5))))
                .thenExecuteAfter(4, () -> {
                    h.assertTrue(p.distanceTo(s[0]) < 3, "he is " + p.distanceTo(s[0]) + " off: that it lets go shows nothing");
                    free.run();
                })
                .thenExecute(() -> TestPlayers.leave(p))
                .thenSucceed();
    }

    /** Held in water he can stand in, he is slower, but wades out. */
    @GameTest(template = SEA, batch = "sunken-wade")
    public static void inShallowWaterOneIsNotDraggedDown(GameTestHelper h) {
        Vec3 up = new Vec3(0.2, 0.3, 0);
        ServerPlayer p = swimmer(h, new Vec3(10.5, 14.9, 10.5));
        for (double y : new double[] {14.9, 13}) {
            p.moveTo(h.absoluteVec(new Vec3(10.5, y, 10.5)));
            p.doTick();
            Vec3 by = Held.drag(p, MoverType.SELF, up, 1);
            boolean deep = y < 14;
            if (Math.abs(by.x - 0.1) > 1e-6 || Math.abs(by.y - (deep ? -0.075 : 0.3)) > 1e-6) {
                TestPlayers.leave(p);
                h.fail("in water " + (deep ? "over his head" : "to his waist") + " he gets " + by + " of " + up);
            }
        }
        TestPlayers.leave(p);
        h.succeed();
    }

    /**
     * It takes hold of a boat somebody sits in, and claws them. One that hangs on leaves her six tenths of her speed, two a bit over a third, three hold her fast; let go of, she is as quick as
     * before. Nobody in her, nobody holds her; and she does not take them aboard.
     */
    @GameTest(template = SEA, batch = "sunken-boat", timeoutTicks = 600)
    public static void theyHoldABoat(GameTestHelper h) {
        Boat boat = h.spawn(EntityType.BOAT, new Vec3(3.5, 15.4, 10.5));
        Villager rider = h.spawn(EntityType.VILLAGER, new Vec3(3.5, 15.4, 10.5));
        rider.setNoAi(true);
        rider.startRiding(boat, true);
        List<WaterInfected> all = new ArrayList<>();
        double[] went = new double[1];
        // Rowed at a steady pace: the server has it, for nobody does it who has a client.
        Runnable row = () -> {
            went[0] = boat.getX();
            boat.setDeltaMovement(0.1, 0, 0);
            boat.move(MoverType.SELF, boat.getDeltaMovement());
            went[0] = (boat.getX() - went[0]) / 0.1;
            boat.setDeltaMovement(Vec3.ZERO);
        };
        Consumer<Double> goes = share -> {
            row.run();
            h.assertTrue(Math.abs(went[0] - share) < 0.02, "with " + Held.holders(boat) + " holding her she goes " + went[0] + " of her way, not " + share);
        };
        Runnable another = () -> all.add(awake(h, h.relativeVec(boat.position()).add(all.size() == 1 ? 1.4 : 0, -1.4, all.size() == 0 ? 1.4 : all.size() == 2 ? -1.4 : 0)));
        var seq = h.startSequence().thenExecuteAfter(10, () -> goes.accept(1.0));
        double[] shares = {0.6, 0.36, 0};
        for (int i = 0; i < 3; i++) {
            int n = i + 1;
            seq = seq.thenExecute(another)
                    .thenWaitUntil(() -> h.assertTrue(Held.holders(boat) == n, Held.holders(boat) + " of " + n + " hold her"))
                    .thenExecuteAfter(3, () -> goes.accept(shares[n - 1]));
        }
        seq.thenWaitUntil(() -> h.assertTrue(rider.getHealth() < rider.getMaxHealth(), "nobody claws whoever sits in her"))
                .thenExecute(() -> {
                    h.assertTrue(boat.getPassengers().equals(List.of(rider)), "aboard are " + boat.getPassengers());
                    all.forEach(Entity::discard);
                })
                .thenExecuteAfter(3, () -> goes.accept(1.0))
                .thenExecute(() -> {
                    rider.discard();
                    awake(h, h.relativeVec(boat.position()).add(0, -1.4, 1));
                })
                .thenExecuteAfter(40, () -> {
                    h.assertTrue(Held.holders(boat) == 0 && boat.getPassengers().isEmpty(), "an empty boat is held by " + Held.holders(boat) + ", and aboard are " + boat.getPassengers());
                    h.succeed();
                });
    }

    // --- out of the water and back

    /** Out onto boards a block over the water; and when it has been quiet for ten seconds, back into it, and asleep. */
    @GameTest(template = SEA, batch = "sunken-boards", timeoutTicks = 900)
    public static void ontoTheBoardsAndBack(GameTestHelper h) {
        deck(h);
        WaterInfected s = asleep(h, ON_BED);
        // They climb only with a player near.
        TestPlayers.onlooker(h);
        long[] up = {0};
        h.runAfterDelay(20, () -> noise(h, new Vec3(10.5, 17, 18.5), 40));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(at(h, s).y > 16.9 && s.onGround(), "it is at " + at(h, s)))
                .thenExecute(() -> up[0] = h.getTick())
                .thenWaitUntil(() -> h.assertTrue(s.isInWater(), "it is at " + at(h, s)))
                .thenExecute(() -> h.assertTrue(h.getTick() - 20 >= MobsConfig.quietTicks(), "it went back " + (h.getTick() - 20) + " ticks after the noise"))
                .thenWaitUntil(() -> h.assertTrue(s.dormancy() == Infected.STANDING && Math.abs(at(h, s).y - BED) < 0.1, "it is at " + at(h, s) + ", " + s.dormancy()))
                .thenSucceed();
    }

    /** Up a ladder that hangs down into the water, to what it heard above. */
    @GameTest(template = SEA, batch = "sunken-ladder", timeoutTicks = 600)
    public static void upALadder(GameTestHelper h) {
        for (int x = 8; x < 13; x++) for (int z = 14; z < 19; z++) for (int y = 2; y < 20; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int y = 12; y < 20; y++) {
            h.setBlock(new BlockPos(10, y, 13), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH).setValue(LadderBlock.WATERLOGGED, y < 16));
        }
        // They climb only with a player near.
        TestPlayers.onlooker(h);
        WaterInfected s = asleep(h, new Vec3(10.5, BED, 6.5));
        h.runAfterDelay(20, () -> noise(h, new Vec3(10.5, 20, 16.5), 40));
        h.succeedWhen(() -> h.assertTrue(at(h, s).y > 19.9 && s.onGround(), "it is at " + at(h, s)));
    }

    /** The same where it comes to the ladder's pole from behind: round that. */
    @GameTest(template = SEA, batch = "sunken-pole", timeoutTicks = 500)
    public static void roundThePoleOfALadder(GameTestHelper h) {
        for (int y = 2; y < 19; y++) h.setBlock(new BlockPos(10, y, 12), Blocks.STONE);
        for (int x = 8; x < 13; x++) for (int z = 12; z < 19; z++) h.setBlock(new BlockPos(x, 19, z), Blocks.STONE);
        for (int y = 12; y < 20; y++) h.setBlock(new BlockPos(10, y, 11), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH).setValue(LadderBlock.WATERLOGGED, y < 16));
        TestPlayers.onlooker(h);
        WaterInfected s = asleep(h, new Vec3(10.5, BED, 16.5));
        h.runAfterDelay(20, () -> noise(h, new Vec3(10.5, 20, 16.5), 40));
        h.succeedWhen(() -> h.assertTrue(at(h, s).y > 19.9 && s.onGround(), "it is at " + at(h, s)));
    }

    /** Up a beach on foot, from the bed to dry land, slowly once it is there. */
    @GameTest(template = SEA, batch = "sunken-beach", timeoutTicks = 600)
    public static void upABeach(GameTestHelper h) {
        for (int x = 1; x < 20; x++) for (int z = 5; z < 20; z++) for (int y = 2; y <= Math.min(z - 1, 16); y++) h.setBlock(new BlockPos(x, y, z), Blocks.SAND);
        WaterInfected s = asleep(h, new Vec3(10.5, BED, 2));
        h.runAfterDelay(20, () -> noise(h, new Vec3(10.5, 17, 19.5), 40));
        h.succeedWhen(() -> {
            h.assertTrue(at(h, s).y > 16.9 && s.onGround() && !s.isInWater(), "it is at " + at(h, s));
            h.assertTrue(s.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.17, "on land it is quick");
        });
    }

    /** Onto land no higher than the water, as most of it is by the sea: where it falls off steeply, and over a shelf one can wade on. */
    @GameTest(template = SEA, batch = "sunken-bank", timeoutTicks = 600)
    public static void overABank(GameTestHelper h) {
        for (int x = 1; x < 20; x++) {
            for (int z = 8; z < 20; z++) for (int y = 2; y <= (z >= 10 ? 15 : x > 9 ? 14 : 13); y++) h.setBlock(new BlockPos(x, y, z), Blocks.SAND);
        }
        List<WaterInfected> both = List.of(asleep(h, new Vec3(4.5, BED, 4.5)), asleep(h, new Vec3(15.5, BED, 4.5)));
        h.runAfterDelay(20, () -> both.forEach(s -> s.heard(h.absoluteVec(new Vec3(at(h, s).x, 16, 14.5)))));
        // The first of them may be on its way back by the time the other is there.
        Set<Entity> out = new HashSet<>();
        h.onEachTick(() -> both.stream().filter(s -> at(h, s).y > 15.9 && at(h, s).z > 11.5).forEach(out::add));
        h.succeedWhen(() -> h.assertTrue(out.size() == 2, out.size() + " came out; they are at " + both.stream().map(s -> at(h, s)).toList()));
    }

    /** With a slab of rock between it and the noise it finds the way round. */
    @GameTest(template = SEA, batch = "sunken-slab", timeoutTicks = 600)
    public static void roundWhatIsInTheWay(GameTestHelper h) {
        for (int x = 1; x < 20; x++) for (int z = 1; z < 14; z++) h.setBlock(new BlockPos(x, 7, z), Blocks.STONE);
        WaterInfected s = asleep(h, new Vec3(10.5, BED, 8.5));
        h.runAfterDelay(20, () -> noise(h, new Vec3(10.5, 15.5, 8.5), 40));
        h.succeedWhen(() -> h.assertTrue(at(h, s).y > 14 && at(h, s).distanceTo(new Vec3(10.5, 15, 8.5)) < 2, "it is at " + at(h, s)));
    }

    /** It does not drown. */
    @GameTest(template = SEA, batch = "sunken-air", timeoutTicks = 100)
    public static void itDoesNotDrown(GameTestHelper h) {
        WaterInfected s = awake(h, ON_BED);
        s.setAirSupply(5);
        h.runAfterDelay(60, () -> {
            h.assertTrue(s.getHealth() == s.getMaxHealth() && Math.abs(s.getMaxHealth() - 28) < 0.1, "it has " + s.getHealth() + " of " + s.getMaxHealth());
            h.succeed();
        });
    }

    // --- in the drowned's place

    /** For a drowned the game puts into the sea or a river comes a sunken, asleep on the bed; a spawner's and a command's stay. */
    @GameTest(template = SEA, batch = "sunken-instead", timeoutTicks = 100)
    public static void aDrownedIsASunken(GameTestHelper h) {
        // A river, three blocks deep, beside the deep.
        for (int x = 1; x < 20; x++) for (int z = 14; z < 20; z++) for (int y = 2; y <= 12; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (Vec3 where : new Vec3[] {new Vec3(5.5, 8, 5.5), new Vec3(5.5, 13, 17.5)}) {
            Mob drowned = put(h, where, MobSpawnType.NATURAL);
            List<WaterInfected> here = h.getLevel().getEntitiesOfClass(WaterInfected.class, tank(h));
            h.assertTrue(!drowned.isAddedToLevel() && here.size() == 1, "for a drowned at " + where + " came " + here);
            WaterInfected s = here.getFirst();
            h.assertTrue(s.dormancy() == Infected.STANDING && Math.abs(at(h, s).y - (where.z > 14 ? 13 : BED)) < 0.01, "it is at " + at(h, s) + ", " + s.dormancy());
            s.discard();
        }
        for (MobSpawnType how : List.of(MobSpawnType.SPAWNER, MobSpawnType.COMMAND, MobSpawnType.SPAWN_EGG)) {
            Mob drowned = put(h, new Vec3(5.5, 8, 5.5), how);
            h.assertTrue(drowned.isAddedToLevel(), "one come by " + how + " was turned away");
            drowned.discard();
        }
        h.succeed();
    }

    /** For one a structure of the game's brings with it, too, and it stays there as that one would have. */
    @GameTest(template = SEA, batch = "sunken-ruin", timeoutTicks = 100)
    public static void aRuinsDrownedIsASunken(GameTestHelper h) {
        Drowned drowned = (Drowned) EntityType.DROWNED.create(h.getLevel());
        drowned.setPersistenceRequired();
        Vec3 at = h.absoluteVec(new Vec3(10.5, 6, 10.5));
        drowned.moveTo(at.x, at.y, at.z, 0, 0);
        EventHooks.finalizeMobSpawn(drowned, h.getLevel(), h.getLevel().getCurrentDifficultyAt(drowned.blockPosition()), MobSpawnType.STRUCTURE, null);
        h.getLevel().addFreshEntityWithPassengers(drowned);
        h.succeedWhen(() -> {
            List<WaterInfected> here = h.getLevel().getEntitiesOfClass(WaterInfected.class, tank(h));
            h.assertTrue(drowned.isRemoved() && here.size() == 1, "of the ruin there are " + here + ", its drowned " + (drowned.isRemoved() ? "gone" : "there"));
            h.assertTrue(here.getFirst().isPersistenceRequired() && here.getFirst().isDormant(), "it will not stay, or is awake");
        });
    }

    /** They come one by one, and stand together, no more than five of them. */
    @GameTest(template = SEA, batch = "sunken-together")
    public static void theyStandTogether(GameTestHelper h) {
        for (int i = 0; i < 5; i++) put(h, new Vec3(2.5 + 4 * (i % 5), 8, i % 2 == 0 ? 2.5 : 18.5), MobSpawnType.NATURAL);
        List<WaterInfected> here = h.getLevel().getEntitiesOfClass(WaterInfected.class, tank(h));
        h.assertTrue(here.size() == 5, "five came, and here are " + here.size());
        double apart = here.stream().flatMapToDouble(a -> here.stream().filter(b -> b != a).mapToDouble(a::distanceTo)).max().orElse(0);
        double next = here.stream().flatMapToDouble(a -> here.stream().filter(b -> b != a).mapToDouble(a::distanceTo)).min().orElse(0);
        h.assertTrue(apart < 13 && next > 0.9, "they stand up to " + apart + " apart, and as near as " + next);
        put(h, new Vec3(2.5, 8, 18.5), MobSpawnType.NATURAL);
        WaterInfected sixth = h.getLevel().getEntitiesOfClass(WaterInfected.class, tank(h), s -> !here.contains(s)).getFirst();
        h.assertTrue(here.stream().anyMatch(one -> here.stream().filter(o -> o.distanceToSqr(one) < 36).count() >= 5), "no five of them are one group");
        h.assertTrue(at(h, sixth).distanceTo(new Vec3(2.5, BED, 18.5)) < 0.1 || here.stream().anyMatch(o -> o.distanceTo(sixth) < 4), "the sixth stands nowhere: " + at(h, sixth));
        h.succeed();
    }

    /** What it leaves is what the drowned did, copper now and then, but no trident. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void itLeavesCopper(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(0.5, 1, 0.5));
        try {
            WaterInfected s = (WaterInfected) h.spawn(InfectedTypes.SUNKEN.get(), new Vec3(0.5, 1, 0.5));
            LootParams params = new LootParams.Builder(h.getLevel()).withParameter(LootContextParams.THIS_ENTITY, s).withParameter(LootContextParams.ORIGIN, s.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, h.getLevel().damageSources().playerAttack(p)).withParameter(LootContextParams.LAST_DAMAGE_PLAYER, p)
                    .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, p).withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, p).create(LootContextParamSets.ENTITY);
            int copper = 0;
            var table = h.getLevel().getServer().reloadableRegistries().getLootTable(s.getLootTable());
            for (int i = 0; i < 1000; i++) {
                for (ItemStack stack : table.getRandomItems(params, i + 1)) {
                    if (stack.isEmpty()) continue;
                    h.assertTrue(stack.is(Items.COPPER_INGOT) || stack.is(Items.ROTTEN_FLESH), "it leaves " + stack);
                    if (stack.is(Items.COPPER_INGOT)) copper++;
                }
            }
            h.assertTrue(copper > 70 && copper < 160, "of a thousand " + copper + " leave copper");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** The data says it, not the code: whoever wants the drowned back takes the file out. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void theFileSaysSo(GameTestHelper h) {
        Instead of = Instead.ALL.of(EntityType.DROWNED);
        h.assertTrue(of != null && of.structures() && !Instead.ALL.of(EntityType.ZOMBIE).structures(), "for a drowned: " + of);
        h.succeed();
    }

    // ---

    private static Vec3 at(GameTestHelper h, Entity e) {
        return h.relativeVec(e.position());
    }

    private static AABB tank(GameTestHelper h) {
        return new AABB(h.absoluteVec(Vec3.ZERO), h.absoluteVec(new Vec3(21, 24, 21)));
    }

    private static void noise(GameTestHelper h, Vec3 at, float loudness) {
        NoiseEvent.post(h.getLevel(), h.absoluteVec(at), loudness, ApocMobs.id("gametest/engine"), null);
    }

    /** Boards a block over the water, along one side. */
    private static void deck(GameTestHelper h) {
        for (int x = 1; x < 20; x++) for (int z = 16; z < 20; z++) h.setBlock(new BlockPos(x, 16, z), Blocks.SPRUCE_PLANKS);
    }

    /** One as nature puts it there. */
    static WaterInfected asleep(GameTestHelper h, Vec3 at) {
        WaterInfected s = awake(h, at);
        s.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(s.blockPosition()), MobSpawnType.NATURAL, null);
        return s;
    }

    static WaterInfected awake(GameTestHelper h, Vec3 at) {
        return (WaterInfected) h.spawn(InfectedTypes.SUNKEN.get(), at);
    }

    /** Somebody in the water, whose tick is done here as his client would: a test player has none of his own. */
    static ServerPlayer swimmer(GameTestHelper h, Vec3 at) {
        ServerPlayer p = TestPlayers.fighter(h, at);
        // Nothing hurts one who has only just joined.
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, p, 0, "spawnInvulnerableTime");
        h.onEachTick(() -> {
            if (p.isRemoved()) return;
            p.setAirSupply(p.getMaxAirSupply());
            p.doTick();
        });
        return p;
    }

    private static Mob put(GameTestHelper h, Vec3 where, MobSpawnType how) {
        Mob mob = EntityType.DROWNED.create(h.getLevel());
        Vec3 at = h.absoluteVec(where);
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        EventHooks.finalizeMobSpawn(mob, h.getLevel(), h.getLevel().getCurrentDifficultyAt(mob.blockPosition()), how, null);
        h.getLevel().addFreshEntityWithPassengers(mob);
        return mob;
    }

    /** Its arms as {@code right} and {@code left} say: 0 whole, 2 gone. */
    private static void arms(WaterInfected s, int right, int left) {
        CompoundTag limbs = new CompoundTag();
        limbs.putIntArray("limb_states", new int[] {right, left, 0, 0});
        AnatomyState state = AnatomyState.CODEC.parse(NbtOps.INSTANCE, limbs).getOrThrow();
        s.setData(Anatomies.STATE, state);
        s.anatomyChanged(Anatomies.of(s.getType()), state, null);
    }
}
