package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.GunshotLoudness;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.NoiseHeat;
import dev.apoc.raid.noise.Gunshots;
import dev.apoc.raid.noise.NoiseRules;
import dev.apoc.raid.noise.NoiseSources;
import dev.apoc.raid.noise.PlayerSide;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * raid's own noise sources (#28): each is heard where it happened, as loud as the config says, with whoever made it as
 * the source; only the players' side is heard, and only its noise heats the director's spots.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class NoiseGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String ARENA = "gametest/arena";

    private NoiseGameTests() {}

    /** A sprinting player is heard where they stand, every sprintIntervalTicks; a player walking is not. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void sprintingIsHeard(GameTestHelper h) {
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        ServerPlayer walker = playerAt(h, new Vec3(0.5, 1, 0.5));
        player.setSprinting(true);
        NoiseRules rules = RaidConfig.noise();
        h.succeedWhen(() -> {
            NoiseEvent heard = last(NoiseSources.SPRINT, player);
            h.assertTrue(heard != null, "a sprinting player was not heard");
            h.assertTrue(heard.loudness() == (float) rules.sprint(), "sprinting carried " + heard.loudness() + ", expected " + rules.sprint());
            h.assertTrue(heard.pos().distanceTo(player.position()) < 0.01, "heard at " + heard.pos() + ", the player is at " + player.position());
            h.assertTrue(last(NoiseSources.SPRINT, walker) == null, "a player who was not sprinting was heard");
            leave(h, player);
            leave(h, walker);
        });
    }

    /**
     * Gunshots, as the gun mods' compat passes them on: each shooter heard once a second, a silenced shot less far, and a
     * loud one right after it at once; a monster's is not heard. (The mods' own shots: {@link GunModTests}.)
     */
    @GameTest(template = EMPTY)
    public static void gunshotsAreHeardOnceASecond(GameTestHelper h) {
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        ServerPlayer other = playerAt(h, new Vec3(0.5, 1, 0.5));
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        float loud = (float) RaidConfig.noise().gunshot();
        float silenced = (float) RaidConfig.noise().silencedGunshot();
        try {
            for (int t = 0; t < 20; t++) Gunshots.shot(player, true, 1000 + t);
            h.assertTrue(GunModTests.heard(player).equals(List.of(silenced)), "a second of silenced fire was heard as " + GunModTests.heard(player));
            for (int t = 5; t < 25; t++) Gunshots.shot(player, t % 2 == 0, 1000 + t);
            h.assertTrue(GunModTests.heard(player).equals(List.of(silenced, loud)), "the silencer off, it was heard as " + GunModTests.heard(player));
            Gunshots.shot(player, true, 1025);
            h.assertTrue(GunModTests.heard(player).equals(List.of(silenced, loud, silenced)), "a second on, it was heard as " + GunModTests.heard(player));
            Gunshots.shot(other, false, 1025);
            h.assertTrue(GunModTests.heard(other).equals(List.of(loud)), "another shooter was heard as " + GunModTests.heard(other));
            Gunshots.shot(zombie, false, 1025);
            h.assertTrue(GunModTests.heard(zombie).isEmpty(), "a monster's gun was heard");
        } finally {
            leave(h, player);
            leave(h, other);
            zombie.discard();
        }
        h.succeed();
    }

    /**
     * A quieter round's shot out of one of TaCZ's guns is heard less far, as lib's {@link GunshotLoudness} says it was (here a
     * stand-in for apoc-guns: a subsonic round, half), silenced or not; once a second like any other, so a quiet one right
     * after an ordinary one is not heard again, and an ordinary one right after a quiet one is, at once. TaCZ's compat passes
     * on that a shot went off, and whether silenced, to {@link Gunshots#ofRound}, which asks how loud it was.
     */
    @GameTest(template = EMPTY)
    public static void aQuieterRoundIsHeardLessFar(GameTestHelper h) {
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        float loud = (float) RaidConfig.noise().gunshot();
        float silenced = (float) RaidConfig.noise().silencedGunshot();
        try {
            StandInLoudness.set(player, 0.5);
            Gunshots.ofRound(player, false, 1000);
            Gunshots.ofRound(player, false, 1005);
            h.assertTrue(GunModTests.heard(player).equals(List.of(loud / 2)), "subsonic fire was heard as " + GunModTests.heard(player));
            StandInLoudness.set(player, 1);
            Gunshots.ofRound(player, false, 1010);
            h.assertTrue(GunModTests.heard(player).equals(List.of(loud / 2, loud)), "an ordinary round right after was heard as " + GunModTests.heard(player));
            StandInLoudness.set(player, 0.5);
            Gunshots.ofRound(player, false, 1015);
            h.assertTrue(GunModTests.heard(player).equals(List.of(loud / 2, loud)), "a subsonic one right after an ordinary one: " + GunModTests.heard(player));
            Gunshots.ofRound(player, true, 1031);
            h.assertTrue(GunModTests.heard(player).equals(List.of(loud / 2, loud, silenced / 2)), "a second on, silenced: " + GunModTests.heard(player));
        } finally {
            StandInLoudness.clear(player);
            leave(h, player);
        }
        h.succeed();
    }

    /**
     * Other gun mods' shots ({@link Gunshots#shot}, as Superb Warfare's compat passes them on) do not ask how loud their round
     * was: apoc-guns tells TaCZ's shots alone, by shooter and tick, and one of theirs in the same tick as a subsonic one of
     * TaCZ's would be told as it. Here the stand-in says half, and they are heard as loud as ever.
     */
    @GameTest(template = EMPTY)
    public static void otherGunModsShotsAreOrdinary(GameTestHelper h) {
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        float loud = (float) RaidConfig.noise().gunshot();
        float silenced = (float) RaidConfig.noise().silencedGunshot();
        try {
            StandInLoudness.set(player, 0.5);
            Gunshots.shot(player, false, 1000);
            h.assertTrue(GunModTests.heard(player).equals(List.of(loud)), "a shot was heard as " + GunModTests.heard(player));
            Gunshots.shot(player, true, 1020);
            h.assertTrue(GunModTests.heard(player).equals(List.of(loud, silenced)), "a second on, silenced: " + GunModTests.heard(player));
        } finally {
            StandInLoudness.clear(player);
            leave(h, player);
        }
        h.succeed();
    }

    /** A block a player breaks is heard at the block, as loud as blockBreak; a break another mod refuses is not. */
    @GameTest(template = EMPTY)
    public static void breakingIsHeard(GameTestHelper h) {
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        BlockPos stone = h.absolutePos(new BlockPos(2, 1, 2));
        BlockPos guarded = h.absolutePos(new BlockPos(0, 1, 2));
        h.getLevel().setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(guarded, Blocks.STONE.defaultBlockState());
        NoiseTestHooks.REFUSE_BREAKS.add(guarded);
        try {
            h.assertTrue(player.gameMode.destroyBlock(stone), "the player could not break the stone");
            NoiseEvent heard = last(NoiseSources.BLOCK_BREAK, player);
            h.assertTrue(heard != null && heard.pos().equals(Vec3.atCenterOf(stone)), "the break was not heard at the block: " + describe(heard));
            h.assertTrue(heard.loudness() == (float) RaidConfig.noise().blockBreak(), "a break carried " + heard.loudness());
            h.assertFalse(player.gameMode.destroyBlock(guarded), "a refused break went through");
            h.assertTrue(heard(NoiseSources.BLOCK_BREAK, Vec3.atCenterOf(guarded)) == null, "a refused break was heard");
        } finally {
            NoiseTestHooks.REFUSE_BREAKS.remove(guarded);
            leave(h, player);
        }
        h.succeed();
    }

    /**
     * An explosion the players' side sets off is heard at its centre with the one behind it as the source (the player,
     * also for their TNT); a monster's explosion, and one with no source, are not.
     */
    @GameTest(template = ARENA)
    public static void explosionsOfThePlayersSideAreHeard(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(14, 1, 14));
        try {
            Vec3 a = h.absoluteVec(new Vec3(8.5, 2, 8.5));
            level.explode(player, a.x, a.y, a.z, 1, Level.ExplosionInteraction.NONE);
            NoiseEvent heard = heard(NoiseSources.EXPLOSION, a);
            h.assertTrue(heard != null && heard.source() == player, "the player's explosion was not heard as theirs: " + describe(heard));
            h.assertTrue(heard.loudness() == (float) RaidConfig.noise().explosion(), "an explosion carried " + heard.loudness());

            Vec3 b = h.absoluteVec(new Vec3(12.5, 2, 4.5));
            PrimedTnt tnt = new PrimedTnt(level, b.x, b.y, b.z, player);
            level.explode(tnt, b.x, b.y, b.z, 1, Level.ExplosionInteraction.NONE);
            heard = heard(NoiseSources.EXPLOSION, b);
            h.assertTrue(heard != null && heard.source() == player, "the player's TNT was not heard as theirs: " + describe(heard));

            Vec3 c = h.absoluteVec(new Vec3(4.5, 2, 12.5));
            level.explode(zombie, c.x, c.y, c.z, 1, Level.ExplosionInteraction.NONE);
            h.assertTrue(heard(NoiseSources.EXPLOSION, c) == null, "a monster's explosion was heard");
            Vec3 d = h.absoluteVec(new Vec3(12.5, 2, 12.5));
            level.explode(null, d.x, d.y, d.z, 1, Level.ExplosionInteraction.NONE);
            h.assertTrue(heard(NoiseSources.EXPLOSION, d) == null, "an explosion with no source was heard");
        } finally {
            zombie.discard();
            leave(h, player);
        }
        h.succeed();
    }

    /** A wind charge's burst only pushes: the player's is not heard as an explosion. */
    @GameTest(template = ARENA)
    public static void windChargesAreNotExplosions(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        try {
            Vec3 at = h.absoluteVec(new Vec3(8.5, 2, 8.5));
            level.explode(player, null, null, at.x, at.y, at.z, 1.2f, false, Level.ExplosionInteraction.TRIGGER,
                    ParticleTypes.GUST_EMITTER_SMALL, ParticleTypes.GUST_EMITTER_LARGE, SoundEvents.WIND_CHARGE_BURST);
            h.assertTrue(heard(NoiseSources.EXPLOSION, at) == null, "a wind charge was heard as an explosion");
        } finally {
            leave(h, player);
        }
        h.succeed();
    }

    /** A fake player (a mod's machine acting as a player) breaking a block is not heard, nor is it the players' side. */
    @GameTest(template = EMPTY)
    public static void fakePlayersAreNotHeard(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        FakePlayer machine = FakePlayerFactory.getMinecraft(level);
        BlockPos stone = h.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        h.assertFalse(PlayerSide.is(machine), "a fake player counts as the players' side");
        machine.gameMode.destroyBlock(stone);
        h.assertTrue(level.getBlockState(stone).isAir(), "the fake player did not break the stone");
        h.assertTrue(heard(NoiseSources.BLOCK_BREAK, Vec3.atCenterOf(stone)) == null, "a fake player's break was heard");
        h.succeed();
    }

    /** A flare (firework rocket) the player sends up is heard where it leaves; one boosting a glide, or nobody's, is not. */
    @GameTest(template = EMPTY)
    public static void flaresAreHeard(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        try {
            Vec3 at = h.absoluteVec(new Vec3(2.5, 1, 0.5));
            FireworkRocketEntity flare = new FireworkRocketEntity(level, player, at.x, at.y, at.z, new ItemStack(Items.FIREWORK_ROCKET));
            level.addFreshEntity(flare);
            NoiseEvent heard = heard(NoiseSources.FLARE, at);
            h.assertTrue(heard != null && heard.source() == player, "the flare was not heard as the player's: " + describe(heard));
            h.assertTrue(heard.loudness() == (float) RaidConfig.noise().flare(), "a flare carried " + heard.loudness());
            flare.discard();

            Vec3 nobody = h.absoluteVec(new Vec3(0.5, 1, 2.5));
            FireworkRocketEntity stray = new FireworkRocketEntity(level, nobody.x, nobody.y, nobody.z, new ItemStack(Items.FIREWORK_ROCKET));
            level.addFreshEntity(stray);
            h.assertTrue(heard(NoiseSources.FLARE, nobody) == null, "a rocket nobody sent up was heard");
            stray.discard();

            player.startFallFlying();
            FireworkRocketEntity boost = new FireworkRocketEntity(level, new ItemStack(Items.FIREWORK_ROCKET), player);
            level.addFreshEntity(boost);
            h.assertTrue(last(NoiseSources.FLARE, player) == heard, "a rocket boosting a glide was heard as a flare");
            boost.discard();
            player.stopFallFlying();
        } finally {
            leave(h, player);
        }
        h.succeed();
    }

    /**
     * Only the players' side heats the director's spots, whoever posts the noise: a player, their tamed wolf, an arrow
     * they shot do; a zombie, and a skeleton's arrow, do not. Each noise is made far apart, far from every test.
     */
    @GameTest(template = EMPTY)
    public static void onlyThePlayersSideHeatsSpots(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(0, 1, 0));
        Skeleton skeleton = h.spawn(EntityType.SKELETON, new BlockPos(2, 1, 0));
        Wolf wolf = h.spawn(EntityType.WOLF, new BlockPos(0, 1, 2));
        wolf.tame(player);
        Arrow ours = new Arrow(EntityType.ARROW, level);
        ours.setOwner(player);
        Arrow theirs = new Arrow(EntityType.ARROW, level);
        theirs.setOwner(skeleton);
        try {
            h.assertTrue(heats(level, 0, player), "a player's noise did not heat a spot");
            h.assertTrue(heats(level, 1, wolf), "a tamed wolf's noise did not heat a spot");
            h.assertTrue(heats(level, 2, ours), "the player's arrow did not heat a spot");
            h.assertTrue(heats(level, 3, null), "a noise with no source did not heat a spot");
            h.assertFalse(heats(level, 4, zombie), "a zombie's noise heated a spot");
            h.assertFalse(heats(level, 5, theirs), "a skeleton's arrow heated a spot");
        } finally {
            zombie.discard();
            skeleton.discard();
            wolf.discard();
            leave(h, player);
        }
        h.succeed();
    }

    /** The director's budget hears the real sources: a block broken beside a player raises it. */
    @GameTest(template = EMPTY)
    public static void directorHearsABreak(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, new Vec3(1.5, 1, 1.5));
        BlockPos stone = h.absolutePos(new BlockPos(2, 1, 1));
        level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        DirectorSettings s = DirectorSettings.DEFAULT;
        double radius = s.clusterRadius() / 2 + s.maxDistance();
        try {
            double before = NoiseHeat.heatNear(level.dimension(), player.position(), radius, level.getServer().getTickCount());
            h.assertTrue(player.gameMode.destroyBlock(stone), "the player could not break the stone");
            double after = NoiseHeat.heatNear(level.dimension(), player.position(), radius, level.getServer().getTickCount());
            h.assertTrue(after >= before + RaidConfig.noise().blockBreak() - 0.01, "the break added " + (after - before) + " heat");
            int quiet = Director.budget(s, 1, 1, false, RegionQuery.Info.NEUTRAL, 0);
            int heard = Director.budget(s, 1, 1, false, RegionQuery.Info.NEUTRAL, after);
            h.assertTrue(heard > quiet, "the budget stayed at " + quiet + " with " + after + " heat around");
        } finally {
            leave(h, player);
        }
        h.succeed();
    }

    /** Whether a noise from {@code source}, made at spot {@code n} far out, heats that spot. */
    private static boolean heats(ServerLevel level, int n, @Nullable Entity source) {
        Vec3 far = new Vec3(4_000_000 + n * 1000, 64, -4_000_000);
        long now = level.getServer().getTickCount();
        double before = NoiseHeat.heatNear(level.dimension(), far, 4, now);
        NoiseEvent.post(level, far, 50, ApocRaid.id("gametest"), source);
        return NoiseHeat.heatNear(level.dimension(), far, 4, now) > before + 49;
    }

    /** The latest noise of {@code kind} made by {@code source}. */
    private static @Nullable NoiseEvent last(ResourceLocation kind, Entity source) {
        List<NoiseEvent> heard = NoiseTestHooks.heard();
        for (int i = heard.size() - 1; i >= 0; i--) {
            NoiseEvent e = heard.get(i);
            if (e.kind().equals(kind) && e.source() == source) return e;
        }
        return null;
    }

    /** The latest noise of {@code kind} made right at {@code at}. */
    private static @Nullable NoiseEvent heard(ResourceLocation kind, Vec3 at) {
        List<NoiseEvent> heard = NoiseTestHooks.heard();
        for (int i = heard.size() - 1; i >= 0; i--) {
            NoiseEvent e = heard.get(i);
            if (e.kind().equals(kind) && e.pos().distanceToSqr(at) < 1e-4) return e;
        }
        return null;
    }

    private static String describe(@Nullable NoiseEvent e) {
        return e == null ? "nothing heard" : e.kind() + " at " + e.pos() + " from " + e.source() + ", " + e.loudness();
    }

    @SuppressWarnings("removal")
    private static ServerPlayer playerAt(GameTestHelper h, Vec3 relative) {
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Vec3 at = h.absoluteVec(relative);
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }

    private static void leave(GameTestHelper h, ServerPlayer player) {
        h.getLevel().getServer().getPlayerList().remove(player);
    }
}
