package dev.apoc.mobs.gametest;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Hearing;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Gunner;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedDamage;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.horde.HordeMix;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With no gun mod the three bolts are easy to count, even when they miss. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class GunnerGameTests {
    private static final Vec3 FROM = new Vec3(8.5, 0, 13.5);

    private GunnerGameTests() {}

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-fire", timeoutTicks = 300)
    public static void raisesThenFiresThreeThenClubs(GameTestHelper h) {
        Infected t = armed(h);
        IronGolem prey = golem(h, new Vec3(8.5, 0, 3.5));
        Infected sleeper = DormancyGameTests.spawned(h, new Vec3(2.5, 0, 12.5), MobSpawnType.NATURAL);
        t.setTarget(prey);
        sleeper.setNoAi(true);
        int[] raised = {0}, clicks = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> hear = e -> {
            if (e.getSound() != null && e.getSound().value() == MobsSounds.GUNNER_DRY.get()) clicks[0]++;
        };
        listen(h, hear);
        Set<Integer> shots = new HashSet<>();
        h.onEachTick(() -> {
            if (t.act() == 25) raised[0]++;
            for (Arrow bolt : bolts(h, t)) {
                if (!shots.add(bolt.getId())) continue;
                h.assertTrue(raised[0] == 25, "fired after " + raised[0] + " ticks");
                h.assertTrue(shots.size() <= 3, "fired " + shots.size() + " bolts");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(prey.getLastDamageSource() != null && prey.getLastDamageSource().is(InfectedDamage.CLAW)
                    && prey.getLastDamageSource().getEntity() == t, "no blow yet");
            h.assertTrue(shots.size() == 3 && !CrossbowItem.isCharged(t.getMainHandItem()), "it fired " + shots.size());
            h.assertTrue(t.getMainHandItem().is(Items.CROSSBOW) && t.act() == 0, "it put the weapon away or kept it raised");
            h.assertFalse(sleeper.isDormant(), "the shots woke nobody");
            h.assertTrue(clicks[0] == 3, "heard " + clicks[0] + " clicks");
        });
    }

    /** Exercise the failure callback without failing the running test. Timeouts take the same path. */
    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-listener")
    public static void aFailedTestStopsListening(GameTestHelper h) {
        Infected t = armed(h);
        GameTestInfo failed = h.testInfo.copyReset();
        int[] heard = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> hear = e -> heard[0]++;
        listen(new GameTestHelper(failed), hear);
        try {
            t.playSound(MobsSounds.GUNNER_DRY.get(), 1, 1);
            h.assertTrue(heard[0] == 1, "the listener was never registered");
            failed.getListeners().forEach(listener -> listener.testFailed(failed, null));
            t.playSound(MobsSounds.GUNNER_DRY.get(), 1, 1);
            h.assertTrue(heard[0] == 1, "a failed test still heard the next click");
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
        }
        h.succeed();
    }

    /** Out of sight behind a wall to the side, then lost altogether. The shots still go straight ahead. */
    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-memory", timeoutTicks = 150)
    public static void keepsFiringAtTheLastPlace(GameTestHelper h) {
        Infected t = withSpareBolt(h);
        // Something the hunt will not pick up again through the wall.
        Cow prey = h.spawn(EntityType.COW, new Vec3(8.5, 0, 2.5));
        prey.setNoAi(true);
        for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(12, y, 13), Blocks.STONE);
        Vec3 there = prey.position();
        t.setTarget(prey);
        long[] lost = {-1};
        Set<Integer> shots = new HashSet<>();
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (lost[0] < 0 && t.act() == 25) {
                lost[0] = now;
                prey.moveTo(h.absoluteVec(new Vec3(14.5, 0, 13.5)));
            }
            if (lost[0] < 0) return;
            long ticks = now - lost[0];
            if (ticks <= 60) {
                h.assertTrue(CrossbowItem.isCharged(t.getMainHandItem()), "ran out of bolts before the memory expired");
                h.assertTrue(t.act() != 0 && t.lead() == null, "gave up after " + ticks + " ticks");
            }
            for (Arrow bolt : bolts(h, t)) {
                if (!shots.add(bolt.getId())) continue;
                t.setTarget(null);
                h.assertTrue(ticks <= 60, "still shooting after " + ticks);
                h.assertTrue(bolt.getDeltaMovement().z < -2, "it fired away from where it last saw the cow");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(lost[0] >= 0 && h.getLevel().getGameTime() - lost[0] > 60, "not three seconds yet");
            h.assertTrue(shots.size() >= 2 && t.act() == 0, "it has fired " + shots.size() + " and is at " + t.act());
            h.assertTrue(t.lead() != null && t.lead().distanceTo(there) < 0.01, "it went looking at " + t.lead());
            h.assertFalse(t.getNavigation().isDone(), "it did not go to look");
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-retaliation", timeoutTicks = 150)
    public static void losesEvenThePlayerWhoHitIt(GameTestHelper h) {
        Infected t = withSpareBolt(h);
        t.setNoAi(true);
        ServerPlayer player = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        onFinish(h, () -> TestPlayers.leave(player));
        Vec3 there = player.position();
        for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(11, y, z), Blocks.STONE);
        }
        h.startSequence().thenExecuteAfter(3, () -> {
            t.setNoAi(false);
            h.assertTrue(t.hurt(h.getLevel().damageSources().playerAttack(player), 1), "the first hit missed");
        }).thenWaitUntil(() -> h.assertTrue(t.act() == 25 && t.getTarget() == player, "not retaliating"))
                .thenExecute(() -> player.moveTo(h.absoluteVec(new Vec3(14.5, 0, 12.5))))
                .thenExecuteAfter(70, () -> {
                    h.assertTrue(t.getTarget() == null && t.lead() != null && t.lead().distanceTo(there) < 0.1,
                            "retaliation tracked the hidden player");
                    h.assertTrue(t.hurt(h.getLevel().damageSources().playerAttack(player), 1), "the next hit missed");
                }).thenWaitUntil(() -> h.assertTrue(t.getTarget() == player, "it ignored a fresh attack")).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-recoil")
    public static void anotherRoundRestartsRecoil(GameTestHelper h) {
        Infected t = armed(h);
        t.setAct(-4);
        t.getEntityData().packDirty();
        t.setAct(-4);
        h.assertTrue(t.getEntityData().isDirty(), "the second kick was not sent to the client");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-close")
    public static void clubsWithRoundsLeft(GameTestHelper h) {
        Infected t = armed(h);
        IronGolem prey = golem(h, FROM.add(0, 0, -2.4));
        t.setTarget(prey);
        h.onEachTick(() -> h.assertTrue(t.act() == 0, "it raised the gun up close"));
        h.succeedWhen(() -> {
            h.assertTrue(prey.getLastDamageSource() != null && prey.getLastDamageSource().is(InfectedDamage.CLAW), "it has not clubbed the golem");
            h.assertTrue(CrossbowItem.isCharged(t.getMainHandItem()) && prey.getHealth() == prey.getMaxHealth() - 4, "it fired or dealt the wrong damage");
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-arm", timeoutTicks = 230)
    public static void losesTheGunWithTheRightArm(GameTestHelper h) {
        Infected t = sever(h, true);
        h.assertTrue(t.limb(Limb.RIGHT_ARM).gone() && t.getMainHandItem().isEmpty(), "it kept the arm or weapon");
        drops(h, t, 2);
        IronGolem prey = golem(h, new Vec3(8.5, 0, 1.5));
        t.setTarget(prey);
        h.succeedWhen(() -> {
            h.assertTrue(prey.getLastDamageSource() != null && prey.getLastDamageSource().getEntity() == t, "it did not hunt on");
            h.assertTrue(t.getMainHandItem().isEmpty() && t.distanceTo(prey) < 3, "it found another weapon");
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-leg")
    public static void firesCrawling(GameTestHelper h) {
        Infected t = sever(h, false);
        t.setTarget(golem(h, new Vec3(8.5, 0, 1.5)));
        h.succeedWhen(() -> h.assertTrue(t.isCrawling() && !bolts(h, t).isEmpty(), "no bolt from the crawler"));
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-bolt")
    public static void aBoltPassesThroughItsOwnSide(GameTestHelper h) {
        Infected t = armed(h);
        t.setNoAi(true);
        Infected other = h.spawnWithNoFreeWill(InfectedTypes.SHAMBLER.get(), FROM.add(0, 0, -1));
        other.draw(0, true);
        IronGolem prey = golem(h, FROM.add(0, 0, -2.3));
        Firearms.of(t.getMainHandItem()).fire(t, new Vec3(0, 0, -1), 2.3);
        bolts(h, t).getFirst().tick();
        h.assertTrue(prey.getHealth() < prey.getMaxHealth(), "the bolt skipped the golem in the same tick");
        h.assertTrue(other.getHealth() == other.getMaxHealth() && other.getLastHurtByMob() == null && other.getTarget() != t, "it turned on the gunner");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-wall")
    public static void aBoltStopsAtTheWallBehindItsOwnSide(GameTestHelper h) {
        Infected t = armed(h);
        t.setNoAi(true);
        h.spawnWithNoFreeWill(InfectedTypes.SHAMBLER.get(), FROM.add(0, 0, -1));
        h.setBlock(new BlockPos(8, 1, 11), Blocks.STONE);
        Firearms.of(t.getMainHandItem()).fire(t, new Vec3(0, 0, -1), 4);
        Arrow fired = bolts(h, t).getFirst();
        Arrow bolt = EntityType.ARROW.create(h.getLevel());
        bolt.load(fired.saveWithoutId(new CompoundTag()));
        fired.discard();
        bolt.tick();
        h.assertTrue(Math.abs(bolt.getZ() - h.absolutePos(new BlockPos(8, 1, 12)).getZ()) < 0.1, "the bolt missed the wall");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-loot")
    public static void leavesWhatIsLeftEvenAfterSaving(GameTestHelper h) {
        Infected t = armed(h);
        t.setTarget(golem(h, FROM.add(0, 0, -10)));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!bolts(h, t).isEmpty(), "not fired yet")).thenExecute(() -> {
            CompoundTag saved = t.saveWithoutId(new CompoundTag());
            t.discard();
            Infected back = InfectedTypes.GUNNER.get().create(h.getLevel());
            back.load(saved);
            back.setUUID(UUID.randomUUID());
            h.assertTrue(h.getLevel().addFreshEntity(back), "it did not come back");
            h.assertTrue(back.getType().is(ApocTags.Entities.LEAVES_CORPSE), "it leaves no corpse");
            back.hurt(h.getLevel().damageSources().generic(), 1000);
            drops(h, back, 1);
        }).thenSucceed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "gunner-dormant")
    public static void sleepsAndHears(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.GUNNER.get(), FROM);
        t.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(t.blockPosition()), MobSpawnType.NATURAL, null);
        h.assertTrue(t.isDormant() && t.getMainHandItem().is(Items.CROSSBOW), "not sleeping with its weapon");
        Hearing.hear(h.getLevel(), t.position().add(0, 0, -8), 12, null);
        h.assertTrue(!t.isDormant() && t.lead() != null, "it did not hear");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.EMPTY)
    public static void inTheHordeFromSixty(GameTestHelper h) {
        HordeMix mix = HordeMix.ALL.get(HordeMix.USUAL).orElseThrow();
        List<HordeMix.Entry> armed = mix.entries().stream().filter(e -> e.entity().equals(Gunner.ID)).toList();
        h.assertTrue(armed.equals(List.of(new HordeMix.Entry(Gunner.ID, 2, 60, 1))), "the usual horde has " + armed);
        h.assertTrue(mix.draw(false, 40, 10, id -> 0, Gunner.ID::equals, h.getLevel().random) == null, "one came at 40");
        h.assertTrue(Gunner.ID.equals(mix.draw(false, 60, 10, id -> 0, Gunner.ID::equals, h.getLevel().random)), "none at 60");
        h.assertTrue(mix.draw(false, 60, 10, id -> 1, Gunner.ID::equals, h.getLevel().random) == null, "a second came");
        h.assertTrue(Marksmanship.of(Gunner.ID).spread() == 3 * Marksmanship.of(ApocMobs.id("gunman")).spread(), "wrong spread");
        h.succeed();
    }

    /** Even at the shortest pauses the third shot must not end the test by emptying the weapon. */
    private static Infected withSpareBolt(GameTestHelper h) {
        Infected t = armed(h);
        CompoundTag tag = t.saveWithoutId(new CompoundTag());
        tag.putInt("SpareBolts", 3);
        t.load(tag);
        return t;
    }

    private static void listen(GameTestHelper h, Consumer<PlayLevelSoundEvent.AtPosition> hear) {
        NeoForge.EVENT_BUS.addListener(hear);
        onFinish(h, () -> NeoForge.EVENT_BUS.unregister(hear));
    }

    /** A failed assertion or a timeout must leave nothing behind for the next test. */
    private static void onFinish(GameTestHelper h, Runnable cleanup) {
        h.testInfo.addListener(new GameTestListener() {
            @Override
            public void testStructureLoaded(GameTestInfo test) {}

            @Override
            public void testPassed(GameTestInfo test, GameTestRunner runner) {
                cleanup.run();
            }

            @Override
            public void testFailed(GameTestInfo test, GameTestRunner runner) {
                cleanup.run();
            }

            @Override
            public void testAddedForRerun(GameTestInfo test, GameTestInfo again, GameTestRunner runner) {}
        });
    }

    private static Infected armed(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.GUNNER.get(), FROM);
        t.draw(0, true);
        h.assertTrue(CrossbowItem.isCharged(t.getMainHandItem()), "no loaded crossbow");
        return t;
    }

    private static IronGolem golem(GameTestHelper h, Vec3 at) {
        IronGolem prey = h.spawn(EntityType.IRON_GOLEM, at);
        prey.setNoAi(true);
        return prey;
    }

    private static List<Arrow> bolts(GameTestHelper h, Infected t) {
        return h.getLevel().getEntitiesOfClass(Arrow.class, t.getBoundingBox().inflate(5), a -> a.getOwner() == t);
    }

    private static Infected sever(GameTestHelper h, boolean arm) {
        Infected t = AnatomyGameTests.target(h, Archetype.GUNNER);
        t.draw(0, true);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 1, 4.5));
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
            AnatomyGameTests.strike(h, p, t, e -> AnatomyGameTests.onBody(e, arm ? 0.29 : 0.12, arm ? 1.1 : 0.4, 0.3), true);
        } finally {
            TestPlayers.leave(p);
        }
        t.setDeltaMovement(Vec3.ZERO);
        t.setNoAi(false);
        return t;
    }

    private static void drops(GameTestHelper h, Infected t, int spare) {
        List<ItemStack> items = h.getLevel().getEntitiesOfClass(ItemEntity.class, t.getBoundingBox().inflate(2)).stream().map(ItemEntity::getItem).toList();
        h.assertTrue(items.stream().filter(i -> i.is(Items.CROSSBOW) && CrossbowItem.isCharged(i)).count() == 1, "no loaded crossbow in " + items);
        h.assertTrue(items.stream().filter(i -> i.is(Items.ARROW)).mapToInt(ItemStack::getCount).sum() == spare, "wrong spare bolts in " + items);
    }
}
