package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.wild.BellBlock;
import dev.apoc.facility.wild.WildBlocks;
import dev.apoc.lib.event.NoiseEvent;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A village's fire watch tower ({@link WildBlocks#FIRE_TOWER_LEGS}): one gets up it, and its bell is heard. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class FireTowerGameTests {
    private static final String YARD = "gametest/empty_48";
    /** The north-western corner of the tower's lowest cells, over a floor. */
    private static final BlockPos FOOT = new BlockPos(20, 2, 20);
    private static final int LEGS = 11;

    private FireTowerGameTests() {}

    private static void put(GameTestHelper h, BigBlock block, BlockPos at, Direction facing) {
        // The cell of its box that has the least x and z, whichever way it faces.
        BlockState state = block.defaultBlockState().setValue(BigBlock.FACING, facing);
        int far = 4;
        BlockPos origin = switch (facing) {
            case SOUTH -> at.offset(far, 0, far);
            case EAST -> at.offset(far, 0, 0);
            case WEST -> at.offset(0, 0, far);
            default -> at;
        };
        for (int part : IntStream.range(0, block.cells()).filter(block::has).toArray()) h.setBlock(block.cell(origin, facing, part), state.setValue(block.part(), part));
    }

    /**
     * Whichever way legs and platform face, one walks in between the legs, climbs the ladder in the middle, comes out through
     * the platform under the bell, and stands beside the hatch; on every side there is a rail one does not fall over.
     */
    @GameTest(template = YARD, batch = "fire_tower")
    public static void oneClimbsTheTower(GameTestHelper h) {
        for (int x = 14; x < 31; x++) for (int z = 14; z < 31; z++) h.setBlock(x, 1, z, Blocks.STONE);
        BlockPos middle = FOOT.offset(2, 0, 2);
        for (Direction legs : Direction.Plane.HORIZONTAL) {
            put(h, WildBlocks.FIRE_TOWER_LEGS.get(), FOOT, legs);
            Direction top = legs.getClockWise();
            put(h, WildBlocks.FIRE_TOWER_TOP.get(), FOOT.above(LEGS), top);
            for (int y = 0; y <= LEGS; y++) {
                h.assertTrue(h.getBlockState(middle.above(y)).isAir(), "the ladder has room at " + y);
                h.setBlock(middle.above(y), TownBlocks.CAGED_LADDER.get().defaultBlockState().setValue(BigBlock.FACING, Direction.SOUTH));
            }
            h.assertTrue(h.getBlockState(middle.above(LEGS + 3)).isAir(), "the bell has room");
            h.setBlock(middle.above(LEGS + 3), WildBlocks.FIRE_BELL.get());

            Zombie who = h.spawnWithNoFreeWill(EntityType.ZOMBIE, middle.south(6));
            Vec3 start = h.absoluteVec(Vec3.atBottomCenterOf(middle.south(6)));
            who.moveTo(start.x, start.y, start.z);
            for (int i = 0; i < 60; i++) who.move(MoverType.SELF, new Vec3(0, 0, -0.1));
            Vec3 foot = h.absoluteVec(Vec3.atBottomCenterOf(middle));
            h.assertTrue(who.position().closerThan(foot, 0.05), "one walks in to the ladder, legs facing " + legs + ": " + who.position().subtract(foot));
            double deck = foot.y + LEGS + 1;
            for (int i = 0; i < 160 && who.getY() < deck; i++) {
                who.setJumping(true);
                who.travel(Vec3.ZERO);
            }
            h.assertTrue(who.getY() >= deck, "one climbs through the platform, legs facing " + legs + " and top " + top + ": up to " + (who.getY() - foot.y));
            who.setJumping(false);
            who.setDeltaMovement(Vec3.ZERO);
            for (int i = 0; i < 10; i++) who.move(MoverType.SELF, new Vec3(0, 0, 0.1));
            who.move(MoverType.SELF, new Vec3(0, -1, 0));
            h.assertTrue(who.onGround() && Math.abs(who.getY() - deck) < 0.01, "one stands on the platform beside the hatch: " + (who.getY() - foot.y));
            for (Direction out : Direction.Plane.HORIZONTAL) {
                who.moveTo(foot.x + out.getStepX() * 1.5, deck, foot.z + out.getStepZ() * 1.5);
                for (int i = 0; i < 30; i++) who.move(MoverType.SELF, Vec3.atLowerCornerOf(out.getNormal()).scale(0.1));
                h.assertTrue(who.position().subtract(foot).horizontalDistance() < 2.3, "a rail to the " + out);
            }
            who.discard();
            for (int x = 20; x < 25; x++) for (int z = 20; z < 25; z++) for (int y = 2; y < 21; y++) h.setBlock(x, y, z, Blocks.AIR);
        }
        h.succeed();
    }

    /** What is heard of the bell at {@code at} while it listens: strokes, and noises posted for those who hunt by ear. */
    private static final class Ear implements AutoCloseable {
        final AtomicInteger strokes = new AtomicInteger(), far = new AtomicInteger(), noises = new AtomicInteger();
        float loudness;
        Object source;
        private final Consumer<PlayLevelSoundEvent.AtPosition> sound;
        private final Consumer<NoiseEvent> noise;

        Ear(GameTestHelper h, BlockPos at) {
            Vec3 bell = Vec3.atCenterOf(h.absolutePos(at));
            sound = e -> {
                if (e.getSound() == null || !e.getPosition().closerThan(bell, 1)) return;
                if (e.getSound().value() == BellBlock.STROKE.get()) strokes.incrementAndGet();
                if (e.getSound().value() == BellBlock.FAR.get()) far.incrementAndGet();
            };
            noise = e -> {
                if (!e.kind().equals(BellBlock.NOISE) || !e.pos().closerThan(bell, 1)) return;
                noises.incrementAndGet();
                loudness = e.loudness();
                source = e.source();
            };
            NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, sound);
            NeoForge.EVENT_BUS.addListener(NoiseEvent.class, noise);
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(sound);
            NeoForge.EVENT_BUS.unregister(noise);
        }
    }

    /** A hand strikes it, and a bullet does: each time it is heard near and far, and a noise is posted, theirs. */
    @GameTest(template = YARD, batch = "fire_bell_struck")
    public static void theBellRingsForAHandAndABullet(GameTestHelper h) {
        BlockPos at = new BlockPos(24, 4, 24);
        h.setBlock(at, WildBlocks.FIRE_BELL.get());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        try (Ear ear = new Ear(h, at)) {
            h.useBlock(at, player);
            h.assertTrue(ear.strokes.get() == 1 && ear.far.get() == 1 && ear.noises.get() == 1, "a hand: " + ear.strokes + " strokes, " + ear.far + " far, " + ear.noises + " noises");
            h.assertTrue(ear.loudness == BellBlock.LOUDNESS && ear.source == player, "as loud as " + ear.loudness + " by " + ear.source);
            var arrow = EntityType.ARROW.create(h.getLevel());
            arrow.setOwner(player);
            BlockPos there = h.absolutePos(at);
            BlockState state = h.getBlockState(at);
            state.onProjectileHit(h.getLevel(), state, new BlockHitResult(Vec3.atCenterOf(there), Direction.NORTH, there, false), arrow);
            h.assertTrue(ear.strokes.get() == 2 && ear.noises.get() == 2 && ear.source == player, "a bullet: " + ear.strokes + " strokes, " + ear.noises + " noises by " + ear.source);
        }
        h.succeed();
    }

    /**
     * By itself it strikes only while somebody is some way off and nobody near, once or twice, and that is a sound and no
     * noise; and not at all where the config says so. Its batch is its own: whoever is about in another test would be about here.
     */
    @GameTest(template = YARD, batch = "fire_bell_by_itself")
    public static void theBellStrikesByItselfForWhoeverIsFar(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = new BlockPos(3, 4, 3);
        h.setBlock(at, WildBlocks.FIRE_BELL.get());
        BlockState state = h.getBlockState(at);
        h.assertTrue(state.isRandomlyTicking(), "the game's random ticks come to it");
        double chance = FacilityConfig.FIRE_BELL_CHANCE.get();
        FacilityConfig.FIRE_BELL_CHANCE.set(1.0);
        Ear ear = new Ear(h, at);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Runnable away = () -> {
            FacilityConfig.FIRE_BELL_STRIKES.set(true);
            FacilityConfig.FIRE_BELL_CHANCE.set(chance);
            level.getServer().getPlayerList().remove(player);
            ear.close();
        };
        try {
            Vec3 near = h.absoluteVec(new Vec3(12, 4, 12)), off = h.absoluteVec(new Vec3(44, 4, 44));
            player.moveTo(near.x, near.y, near.z);
            for (int i = 0; i < 20; i++) state.randomTick(level, h.absolutePos(at), level.random);
            h.assertTrue(ear.strokes.get() == 0, "it strikes before somebody's eyes");
            player.moveTo(off.x, off.y, off.z);
            FacilityConfig.FIRE_BELL_STRIKES.set(false);
            for (int i = 0; i < 20; i++) state.randomTick(level, h.absolutePos(at), level.random);
            h.assertTrue(ear.strokes.get() == 0, "it strikes though it is turned off");
            FacilityConfig.FIRE_BELL_STRIKES.set(true);
            for (int i = 0; i < 20; i++) state.randomTick(level, h.absolutePos(at), level.random);
            h.assertTrue(ear.strokes.get() == 20 && ear.far.get() == 20, "it strikes for one who is far off: " + ear.strokes + ", " + ear.far);
        } catch (RuntimeException e) {
            away.run();
            throw e;
        }
        // Of twenty some come twice: one second stroke is waiting, however often it was asked for.
        h.runAfterDelay(40, () -> {
            away.run();
            h.assertTrue(ear.strokes.get() == 21, "a second stroke comes after some: " + ear.strokes);
            h.assertTrue(ear.noises.get() == 0, "nobody hunts after what it does by itself");
            h.succeed();
        });
    }
}
