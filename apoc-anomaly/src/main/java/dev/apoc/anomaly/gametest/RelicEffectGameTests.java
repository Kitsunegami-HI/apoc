package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.anomaly.relic.Relics;
import dev.apoc.anomaly.relic.SealingCaseItem;
import dev.apoc.anomaly.relic.Shown;
import dev.apoc.anomaly.relic.Thunder;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.event.NoiseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Each relic's good and its ill, and that there is neither when it is put away, left or shut in the sealing case. Each
 * alone in its batch: they all look at the whole server's.
 */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class RelicEffectGameTests {
    private static final String ROOM = "gametest/field";
    /** A slot of the backpack's, not the hotbar's. */
    private static final int PACK = 20;

    private static ItemStack inCase(ItemLike relic) {
        ItemStack box = new ItemStack(RelicItems.SEALING_CASE.get());
        if (!SealingCaseItem.seal(box, new ItemStack(relic))) throw new IllegalStateException(relic + " does not go into the case");
        return box;
    }

    private static void put(ServerPlayer p, ItemStack stack) {
        p.getInventory().setItem(PACK, stack);
        Relics.look(p.server, false);
    }

    private static void seconds(MinecraftServer server, int many) {
        for (int i = 0; i < many; i++) Relics.look(server, true);
    }

    private static ItemEntity lay(GameTestHelper h, ItemLike relic, Vec3 at) {
        Vec3 there = h.absoluteVec(at);
        ItemEntity lies = new ItemEntity(h.getLevel(), there.x, there.y, there.z, new ItemStack(relic), 0, 0, 0);
        h.getLevel().addFreshEntity(lies);
        return lies;
    }

    private static AnomalyEntity anomaly(GameTestHelper h, Vec3 at) {
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("crusher"), at, Placement.NONE, null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    /** The noises relics make from now until {@code stop}. */
    private static final class Noises {
        private final List<NoiseEvent> heard = new ArrayList<>();
        private final Consumer<NoiseEvent> listener = e -> {
            if (e.kind().equals(ApocAnomaly.id("relic"))) heard.add(e);
        };

        Noises() {
            NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        }

        /** How loud each was since last asked. */
        List<Float> loud() {
            List<Float> all = heard.stream().map(NoiseEvent::loudness).toList();
            heard.clear();
            return all;
        }

        void stop() {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    /** 呼唤之环 tolls where it lies, and from a backpack just as loud; not from inside the case. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_ring", timeoutTicks = 500)
    public static void theRingTollsLyingAndCarried(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        Noises noises = new Noises();
        ItemEntity lies = lay(h, RelicItems.CALLING_RING.get(), new Vec3(12.5, 2, 12.5));
        h.runAfterDelay(130, () -> {
            List<Float> lying = noises.loud();
            lies.discard();
            put(p, new ItemStack(RelicItems.CALLING_RING.get()));
            h.runAfterDelay(130, () -> {
                List<Float> carried = noises.loud();
                put(p, inCase(RelicItems.CALLING_RING.get()));
                h.runAfterDelay(130, () -> {
                    List<Float> shut = noises.loud();
                    noises.stop();
                    TestPlayers.leave(p);
                    h.assertTrue(!lying.isEmpty() && lying.stream().allMatch(l -> l == 40), "lying: " + lying);
                    h.assertTrue(!carried.isEmpty() && carried.stream().allMatch(l -> l == 40), "carried: " + carried);
                    h.assertTrue(shut.isEmpty(), "in the case: " + shut);
                    h.succeed();
                });
            });
        });
    }

    /** 静默多面体 halves what is heard of those near, the game's own vibrations with it, and dulls what the people near hear; nothing is left of it when it is gone. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_hush")
    public static void theHushQuietensAndDulls(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // Whoever else is about is told of it as well, and the players of the libraries' tests take nothing of the kind.
        TestPlayers.leaveAll(level.getServer());
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5)), near = TestPlayers.join(h, new Vec3(7.5, 2, 3.5)), far = TestPlayers.join(h, new Vec3(13.5, 2, 3.5));
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(4, 2, 5));
        List<Float> loud = new ArrayList<>();
        int[] felt = {0};
        Consumer<NoiseEvent> noise = e -> loud.add(e.loudness());
        Consumer<VanillaGameEvent> vibration = e -> {
            if (e.getVanillaEvent().is(GameEvent.BLOCK_DESTROY)) felt[0]++;
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, noise);
        NeoForge.EVENT_BUS.addListener(VanillaGameEvent.class, vibration);
        Runnable both = () -> {
            loud.clear();
            felt[0] = 0;
            NoiseEvent.post(level, near.position(), 40, ApocAnomaly.id("gametest"), near);
            level.gameEvent(near, GameEvent.BLOCK_DESTROY, near.position());
        };
        try {
            put(p, new ItemStack(RelicItems.HUSH_POLYHEDRON.get()));
            both.run();
            h.assertTrue(loud.equals(List.of(20f)) && felt[0] == 0, "beside it: " + loud + ", vibrations " + felt[0]);
            h.assertTrue(Shown.muffled(p) == 0.35f && Shown.muffled(near) == 0.35f, "people beside it hear " + Shown.muffled(p) + ", " + Shown.muffled(near));
            h.assertTrue(Shown.muffled(far) == 1 && Shown.muffled(pig) == 1, "far off, and a pig: " + Shown.muffled(far) + ", " + Shown.muffled(pig));
            for (ItemStack without : List.of(ItemStack.EMPTY, inCase(RelicItems.HUSH_POLYHEDRON.get()))) {
                put(p, without);
                both.run();
                h.assertTrue(loud.equals(List.of(40f)) && felt[0] == 1, "without it: " + loud + ", vibrations " + felt[0]);
                h.assertTrue(Shown.muffled(p) == 1 && Shown.muffled(near) == 1, "still dull: " + Shown.muffled(p) + ", " + Shown.muffled(near));
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(noise);
            NeoForge.EVENT_BUS.unregister(vibration);
        }
        List.of(p, near, far).forEach(TestPlayers::leave);
        h.succeed();
    }

    /** 常青螺旋 slowly heals the people near and makes them hungry, hurt or not; no one else, and no longer than they are near. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_spiral")
    public static void theSpiralHealsAndHungers(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5)), near = TestPlayers.join(h, new Vec3(6.5, 2, 3.5)), far = TestPlayers.join(h, new Vec3(12.5, 2, 3.5));
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(4, 2, 5));
        List<LivingEntity> all = List.of(p, near, far, pig);
        all.forEach(e -> e.setHealth(5));
        put(p, new ItemStack(RelicItems.EVERGREEN_SPIRAL.get()));
        seconds(p.server, 10);
        h.assertTrue(Math.abs(p.getHealth() - 6.5) < 0.01 && Math.abs(near.getHealth() - 6.5) < 0.01 && far.getHealth() == 5 && pig.getHealth() == 5, "in ten seconds: " + all.stream().map(LivingEntity::getHealth).toList());
        float hungry = p.getFoodData().getExhaustionLevel();
        h.assertTrue(hungry >= 2.9f && near.getFoodData().getExhaustionLevel() == hungry && far.getFoodData().getExhaustionLevel() == 0, "hunger: " + hungry + ", " + near.getFoodData().getExhaustionLevel());
        p.setHealth(p.getMaxHealth());
        seconds(p.server, 1);
        h.assertTrue(p.getFoodData().getExhaustionLevel() > hungry, "it feeds only on the hurt");
        for (ItemStack without : List.of(ItemStack.EMPTY, inCase(RelicItems.EVERGREEN_SPIRAL.get()))) {
            put(p, without);
            float was = near.getHealth(), had = near.getFoodData().getExhaustionLevel();
            seconds(p.server, 5);
            h.assertTrue(near.getHealth() == was && near.getFoodData().getExhaustionLevel() == had, "without it: " + was + " to " + near.getHealth());
        }
        h.assertTrue(p.getActiveEffects().isEmpty() && near.getActiveEffects().isEmpty(), "an effect is left: " + p.getActiveEffects());
        List.of(p, near, far).forEach(TestPlayers::leave);
        h.succeed();
    }

    private static boolean plain(LivingEntity who) {
        return who.getAttributeValue(Attributes.JUMP_STRENGTH) == who.getAttributeBaseValue(Attributes.JUMP_STRENGTH) && who.getAttributeValue(Attributes.GRAVITY) == who.getAttributeBaseValue(Attributes.GRAVITY)
                && who.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == who.getAttributeBaseValue(Attributes.FALL_DAMAGE_MULTIPLIER);
    }

    private static double knocked(LivingEntity who) {
        who.setDeltaMovement(Vec3.ZERO);
        who.knockback(0.4, 1, 0);
        return Math.abs(who.getDeltaMovement().x);
    }

    /** 倒置陀螺 has whoever carries it jump high and fall slowly, and be thrown far by whatever hits them; not when it is put away. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_top")
    public static void theTopLiftsAndTosses(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5)), near = TestPlayers.join(h, new Vec3(4.5, 2, 3.5));
        ServerLevel level = h.getLevel();
        Vec3 blast = new Vec3(0.5, 0, 0);
        var explosion = new net.minecraft.world.level.Explosion(level, null, p.getX(), p.getY(), p.getZ(), 1, false, net.minecraft.world.level.Explosion.BlockInteraction.KEEP);
        double usual = knocked(p);
        h.assertTrue(plain(p) && usual > 0, "not plain before: " + usual);
        put(p, new ItemStack(RelicItems.INVERTED_TOP.get()));
        h.assertTrue(p.getAttributeValue(Attributes.JUMP_STRENGTH) > p.getAttributeBaseValue(Attributes.JUMP_STRENGTH) && p.getAttributeValue(Attributes.GRAVITY) < p.getAttributeBaseValue(Attributes.GRAVITY), "it does not lift");
        h.assertTrue(Math.abs(knocked(p) - 2 * usual) < 1.0e-6, "a blow throws " + knocked(p) + ", was " + usual);
        h.assertTrue(EventHooks.getExplosionKnockback(level, explosion, p, blast).x == 1, "a blast throws " + EventHooks.getExplosionKnockback(level, explosion, p, blast));
        h.assertTrue(plain(near) && Math.abs(knocked(near) - usual) < 1.0e-6, "whoever is near as well");
        for (ItemStack without : List.of(ItemStack.EMPTY, inCase(RelicItems.INVERTED_TOP.get()))) {
            put(p, without);
            h.assertTrue(plain(p) && Math.abs(knocked(p) - usual) < 1.0e-6 && EventHooks.getExplosionKnockback(level, explosion, p, blast).equals(blast), "without it");
        }
        TestPlayers.leave(p);
        TestPlayers.leave(near);
        h.succeed();
    }

    /** Whoever dies, goes to another world or logs out with a relic on them takes nothing of what it did along. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_leaves_nothing")
    public static void nothingIsLeftOfThem(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        TestPlayers.leaveAll(server);
        List<ItemLike> all = List.of(RelicItems.INVERTED_TOP.get(), RelicItems.EVERGREEN_SPIRAL.get(), RelicItems.HUSH_POLYHEDRON.get(), RelicItems.THERMOSTATIC_PRISM.get());
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        for (int i = 0; i < all.size(); i++) p.getInventory().setItem(PACK + i, new ItemStack(all.get(i)));
        seconds(server, 1);
        h.assertTrue(!plain(p) && Shown.muffled(p) < 1 && Shown.beacon(p), "they do nothing");
        CompoundTag saved = p.saveWithoutId(new CompoundTag());
        for (String key : saved.getAllKeys()) {
            if (key.equals("Inventory")) continue;
            String of = saved.get(key).toString();
            h.assertTrue(!of.contains(ApocAnomaly.MODID), "saved with them: " + key + " " + of);
        }
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether != null) {
            // On through a portal, and thrown away on the way.
            p.getInventory().clearContent();
            p.teleportTo(nether, 0, 100, 0, 0, 0);
            h.assertTrue(p.level() == nether, "still here");
            // As its client says once it is there: nothing hurts it until then.
            p.hasChangedDimension();
            Relics.look(server, false);
            h.assertTrue(plain(p) && Shown.muffled(p) == 1 && !Shown.beacon(p), "in another world it goes on");
            for (int i = 0; i < all.size(); i++) p.getInventory().setItem(PACK + i, new ItemStack(all.get(i)));
            Relics.look(server, false);
        }
        p.getInventory().dropAll();
        p.kill();
        h.assertTrue(p.isDeadOrDying(), "not dead");
        ServerPlayer again = server.getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
        Relics.look(server, false);
        h.assertTrue(plain(again) && Shown.muffled(again) == 1 && !Shown.beacon(again) && again.getActiveEffects().isEmpty(), "after death it goes on");
        TestPlayers.leave(p);
        TestPlayers.leave(again);
        h.succeed();
    }

    /** 雷核 strikes whoever strikes its holder by hand, no one from afar, and two of them do not answer each other for ever; it strikes a wet holder. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_thunder", timeoutTicks = 300)
    public static void theCoreStrikes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5)), other = TestPlayers.join(h, new Vec3(5.5, 2, 3.5));
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(4, 2, 3));
        put(p, new ItemStack(RelicItems.THUNDER_CORE.get()));
        zombie.setHealth(20);
        p.hurt(level.damageSources().mobAttack(zombie), 1);
        h.assertTrue(Math.abs(zombie.getHealth() - 12) < 1.0e-3 && zombie.getLastDamageSource() != null && zombie.getLastDamageSource().is(Thunder.STRUCK) && zombie.getLastDamageSource().getEntity() == p, "the one who struck: " + zombie.getHealth());
        Arrow arrow = new Arrow(level, zombie, new ItemStack(Items.ARROW), null);
        p.invulnerableTime = 0;
        p.hurt(level.damageSources().arrow(arrow, zombie), 1);
        p.invulnerableTime = 0;
        p.hurt(level.damageSources().explosion(zombie, zombie), 1);
        h.assertTrue(Math.abs(zombie.getHealth() - 12) < 1.0e-3, "for an arrow, or a blast: " + zombie.getHealth());
        other.getInventory().setItem(PACK, new ItemStack(RelicItems.THUNDER_CORE.get()));
        Relics.look(level.getServer(), false);
        p.setHealth(20);
        other.setHealth(20);
        p.invulnerableTime = 0;
        boolean pvp = p.server.isPvpAllowed();
        p.server.setPvpAllowed(true);
        p.hurt(level.damageSources().playerAttack(other), 1);
        p.server.setPvpAllowed(pvp);
        h.assertTrue(p.getHealth() == 19 && other.getHealth() == 12, "two of them: " + p.getHealth() + ", " + other.getHealth());
        for (ItemStack without : List.of(ItemStack.EMPTY, inCase(RelicItems.THUNDER_CORE.get()))) {
            put(p, without);
            p.invulnerableTime = 0;
            p.hurt(level.damageSources().mobAttack(zombie), 1);
            h.assertTrue(Math.abs(zombie.getHealth() - 12) < 1.0e-3, "without it: " + zombie.getHealth());
        }
        TestPlayers.leave(other);
        put(p, new ItemStack(RelicItems.THUNDER_CORE.get()));
        p.setHealth(20);
        h.runAfterDelay(50, () -> {
            h.assertTrue(p.getHealth() == 20, "dry: " + p.getHealth());
            h.setBlock(new BlockPos(3, 2, 3), Blocks.WATER);
            // Test players do not tick, and so do not find out that they are in water by themselves.
            p.baseTick();
            h.assertTrue(p.isInWaterRainOrBubble(), "not wet");
            h.runAfterDelay(50, () -> {
                float wet = p.getHealth();
                h.assertTrue(wet < 20, "wet: " + wet);
                put(p, inCase(RelicItems.THUNDER_CORE.get()));
                h.runAfterDelay(50, () -> {
                    h.assertTrue(p.getHealth() == wet, "from inside the case: " + p.getHealth());
                    TestPlayers.leave(p);
                    h.succeed();
                });
            });
        });
    }

    /** 指北锥 chimes for as long as there is an anomaly close by, and not for one further off. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_cone", timeoutTicks = 400)
    public static void theConeChimesNearAnomalies(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        AnomalyEntity far = anomaly(h, p.position().add(0, 24, 0));
        Noises noises = new Noises();
        put(p, new ItemStack(RelicItems.SEEKING_CONE.get()));
        h.runAfterDelay(70, () -> {
            List<Float> away = noises.loud();
            far.discard();
            AnomalyEntity near = anomaly(h, p.position().add(0, 10, 0));
            h.runAfterDelay(70, () -> {
                List<Float> close = noises.loud();
                put(p, inCase(RelicItems.SEEKING_CONE.get()));
                h.runAfterDelay(70, () -> {
                    List<Float> shut = noises.loud();
                    noises.stop();
                    near.discard();
                    TestPlayers.leave(p);
                    h.assertTrue(away.isEmpty(), "with one far off: " + away);
                    h.assertTrue(!close.isEmpty() && close.stream().allMatch(l -> l == 24), "with one near: " + close);
                    h.assertTrue(shut.isEmpty(), "in the case: " + shut);
                    h.succeed();
                });
            });
        });
    }

    private static float warmer(LivingEntity who) {
        return NeoForge.EVENT_BUS.post(new ClimateEvent(who, who.blockPosition())).total();
    }

    /** 恒温棱镜 warms the people near it, and has whoever carries it shine for those who see heat; lying it only warms. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_prism")
    public static void thePrismWarmsAndShines(GameTestHelper h) {
        TestPlayers.leaveAll(h.getLevel().getServer());
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5)), near = TestPlayers.join(h, new Vec3(7.5, 2, 3.5)), far = TestPlayers.join(h, new Vec3(13.5, 2, 3.5));
        float usual = warmer(p);
        near.setTicksFrozen(100);
        put(p, new ItemStack(RelicItems.THERMOSTATIC_PRISM.get()));
        seconds(p.server, 1);
        h.assertTrue(warmer(p) - usual == 20 && warmer(near) - usual == 20 && warmer(far) == usual && near.getTicksFrozen() == 0, "warmer by " + warmer(p) + ", " + warmer(near) + ", " + warmer(far));
        h.assertTrue(Shown.beacon(p) && !Shown.beacon(near), "who shines: " + Shown.beacon(p) + ", " + Shown.beacon(near));
        for (ItemStack without : List.of(ItemStack.EMPTY, inCase(RelicItems.THERMOSTATIC_PRISM.get()))) {
            put(p, without);
            h.assertTrue(warmer(p) == usual && warmer(near) == usual && !Shown.beacon(p), "without it");
        }
        ItemEntity lies = lay(h, RelicItems.THERMOSTATIC_PRISM.get(), new Vec3(5.5, 2, 3.5));
        Relics.look(p.server, false);
        h.assertTrue(warmer(p) - usual == 20 && !Shown.beacon(p), "lying: " + warmer(p));
        lies.discard();
        Relics.look(p.server, false);
        List.of(p, near, far).forEach(TestPlayers::leave);
        h.succeed();
    }

    /** 零点晶体 rouses every anomaly it is carried past; not where it lies, nor from inside the case. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_relic_crystal")
    public static void theCrystalRousesAnomalies(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        AnomalyEntity one = anomaly(h, p.position().add(0, 8, 0)), two = anomaly(h, p.position().add(8, 1, 0)), far = anomaly(h, p.position().add(0, 24, 0));
        ItemEntity lies = lay(h, RelicItems.ZERO_CRYSTAL.get(), new Vec3(3.5, 2, 3.5));
        seconds(p.server, 1);
        lies.discard();
        put(p, inCase(RelicItems.ZERO_CRYSTAL.get()));
        seconds(p.server, 1);
        h.assertTrue(one.phase() == AnomalyEntity.Phase.CALM && two.phase() == AnomalyEntity.Phase.CALM, "lying, or in the case: " + one.phase() + ", " + two.phase());
        put(p, new ItemStack(RelicItems.ZERO_CRYSTAL.get()));
        seconds(p.server, 1);
        h.assertTrue(one.phase() == AnomalyEntity.Phase.DISCHARGING && two.phase() == AnomalyEntity.Phase.DISCHARGING && far.phase() == AnomalyEntity.Phase.CALM, "carried: " + one.phase() + ", " + two.phase() + ", " + far.phase());
        List.of(one, two, far).forEach(Entity::discard);
        TestPlayers.leave(p);
        h.succeed();
    }
}
