package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.protect.ArkBuilders;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkState;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.horse.SkeletonHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Rules aboard that need a dimension where beds work: batch {@value #OVERWORLD_ARK} stands the overworld in for the ark
 * (the nether of {@value ArkDimensionTests#SHIP} blows beds up), places the placeholder hull there with its usual free-build
 * zone, and has players really use beds, through the same call a right click makes, and respawn at them. Also: no
 * skeleton trap horses aboard.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class AboardTests {
    private static final String ROOM = "gametest/room";
    static final String OVERWORLD_ARK = "apoc_ark.ship_overworld";

    private AboardTests() {}

    @BeforeBatch(batch = OVERWORLD_ARK)
    public static void overworldIsTheArk(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.OVERWORLD), false, true, List.of(new FreeBuildZone(Level.OVERWORLD, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.OVERWORLD));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
        // By day a bed only sets the respawn point. By night (which a slow run lasts into: the day starts with the server)
        // a player using it falls asleep, and it is taken for the next test.
        level.setDayTime(6000);
    }

    @AfterBatch(batch = OVERWORLD_ARK)
    public static void afterOverworldArk(ServerLevel level) {
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    /** A bed's head inside the infirmary. */
    private static BlockPos infirmaryBed(GameTestHelper h) {
        ArkState state = ArkState.get(h.getLevel().getServer());
        return state.infirmary().flatMap(box -> {
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                BlockState s = h.getLevel().getBlockState(p);
                if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) return Optional.of(p.immutable());
            }
            return Optional.<BlockPos>empty();
        }).orElseThrow(() -> new IllegalStateException("no bed in the infirmary"));
    }

    /** A player standing two blocks west of {@code bed}, right-clicking it with an empty hand. */
    private static void useBed(ServerPlayer player, BlockPos bed) {
        player.teleportTo(bed.getX() - 1.5, bed.getY(), bed.getZ() + 0.5);
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(bed), Direction.UP, bed, false));
    }

    /** The infirmary is on the hull, where non-builders use only what is allowed: its beds are. */
    @GameTest(template = ROOM, batch = OVERWORLD_ARK)
    public static void nonBuilderSetsSpawnAtInfirmaryBed(GameTestHelper h) {
        BlockPos bed = infirmaryBed(h);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        h.assertFalse(ArkBuilders.isBuilder(player), "the test player is a builder");
        useBed(player, bed);
        h.assertTrue(bed.equals(player.getRespawnPosition()) && player.getRespawnDimension() == Level.OVERWORLD,
                "a non-builder could not set their respawn point at the infirmary's bed (it is " + player.getRespawnPosition() + ")");
        h.succeed();
    }

    /**
     * With {@code respawnAboard} on, a respawn point at the infirmary's bed is a good one: the player comes back at that
     * bed, as in vanilla, not at the infirmary's point (four blocks west of the beds).
     */
    @GameTest(template = ROOM, batch = OVERWORLD_ARK)
    public static void anInfirmaryBedStandsWhenRespawningAboard(GameTestHelper h) {
        BlockPos bed = infirmaryBed(h);
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        useBed(player, bed);
        h.assertTrue(bed.equals(player.getRespawnPosition()), "the player could not set their respawn point at the infirmary's bed");
        ArkConfig.overrideAboard(new ArkConfig.Aboard(true, false));
        ServerPlayer back;
        try {
            back = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        } finally {
            ArkConfig.overrideAboard(null);
        }
        h.assertTrue(back.level().dimension() == Level.OVERWORLD && back.blockPosition().distManhattan(bed) <= 3,
                "a player whose respawn point is the infirmary's bed " + bed.toShortString() + " came back at " + back.blockPosition().toShortString());
        TestPlayers.leave(back);
        h.succeed();
    }

    /** A bed elsewhere on the hull: a non-builder may not use it, and a builder may but gets no respawn point. */
    @GameTest(template = ROOM, batch = OVERWORLD_ARK)
    public static void hullBedOutsideInfirmarySetsNoSpawn(GameTestHelper h) {
        BlockPos center = ArkConfig.ship().hullCenter();
        BlockPos head = center.offset(-24, 1, 6);
        ServerLevel level = h.getLevel();
        level.setBlock(head.east(), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.WEST).setValue(BedBlock.PART, BedPart.FOOT), 3);
        level.setBlock(head, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.WEST).setValue(BedBlock.PART, BedPart.HEAD), 3);
        try {
            ServerPlayer visitor = h.makeMockServerPlayerInLevel();
            useBed(visitor, head);
            h.assertTrue(visitor.getRespawnPosition() == null, "a non-builder set a respawn point at a hull bed outside the infirmary");
            ServerPlayer builder = h.makeMockServerPlayerInLevel();
            ArkBuilders.get(h.getLevel().getServer()).add(builder.getGameProfile());
            try {
                useBed(builder, head);
                h.assertTrue(builder.getRespawnPosition() == null, "a builder set a respawn point at a hull bed outside the infirmary");
            } finally {
                ArkBuilders.get(h.getLevel().getServer()).remove(builder.getUUID());
            }
        } finally {
            level.setBlock(head, Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(head.east(), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        h.succeed();
    }

    /** A thunderstorm's skeleton horsemen: the trap horse is refused aboard, not elsewhere, and only the trap. */
    @GameTest(template = ROOM, batch = OVERWORLD_ARK)
    public static void noTrapHorsesAboard(GameTestHelper h) {
        ServerLevel aboard = h.getLevel();
        BlockPos deck = ArkConfig.ship().hullCenter().offset(24, 1, 0);
        h.assertFalse(addHorse(aboard, deck, true), "a skeleton trap horse joined the ark");
        h.assertTrue(addHorse(aboard, deck, false), "a plain skeleton horse was refused aboard");
        ServerLevel nether = aboard.getServer().getLevel(Level.NETHER);
        h.assertTrue(addHorse(nether, new BlockPos(0, 200, 0), true), "a skeleton trap horse was refused off the ark");
        h.succeed();
    }

    /** A thunderstorm over the ark: it rains, but thunder never builds (decision 33). */
    @GameTest(template = ROOM, batch = OVERWORLD_ARK, timeoutTicks = 300)
    public static void rainButNoThunderAboard(GameTestHelper h) {
        ServerLevel aboard = h.getLevel();
        aboard.setWeatherParameters(0, 6000, true, true);
        h.runAfterDelay(STORM_TICKS, () -> {
            float rain = aboard.getRainLevel(1), thunder = aboard.getThunderLevel(1);
            boolean thundering = aboard.isThundering();
            aboard.setWeatherParameters(6000, 0, false, false);
            h.assertTrue(rain > 0.9F, "it does not rain on the ark in a storm (rain level " + rain + ")");
            h.assertTrue(thunder == 0 && !thundering, "thunder built on the ark (thunder level " + thunder + ")");
            h.succeed();
        });
    }

    /** Lightning, from anywhere (a trident's channeling, a command), does not strike the ark; elsewhere it does. */
    @GameTest(template = ROOM, batch = OVERWORLD_ARK)
    public static void noLightningAboard(GameTestHelper h) {
        BlockPos deck = ArkConfig.ship().hullCenter().offset(24, 1, 0);
        h.assertFalse(addLightning(h.getLevel(), deck), "lightning struck the ark");
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(addLightning(nether, new BlockPos(0, 200, 0)), "lightning was refused off the ark");
        h.succeed();
    }

    /** The same storm with the overworld not the ark: thunder builds, so the test above would see it. */
    @GameTest(template = ROOM, timeoutTicks = 300)
    public static void thunderBuildsOffTheArk(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        level.setWeatherParameters(0, 6000, true, true);
        h.runAfterDelay(STORM_TICKS, () -> {
            boolean thundering = level.isThundering();
            level.setWeatherParameters(6000, 0, false, false);
            h.assertTrue(thundering, "thunder did not build in the overworld");
            h.succeed();
        });
    }

    /** Rain and thunder levels move 0.01 a tick: long enough for both to be full. */
    private static final int STORM_TICKS = 120;

    private static boolean addLightning(ServerLevel level, BlockPos pos) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) throw new IllegalStateException("no lightning bolt");
        bolt.setVisualOnly(true);
        bolt.moveTo(Vec3.atBottomCenterOf(pos));
        boolean added = level.addFreshEntity(bolt);
        bolt.discard();
        return added;
    }

    /** Adds a skeleton horse at {@code pos} and takes it away again; whether it was let in. */
    private static boolean addHorse(ServerLevel level, BlockPos pos, boolean trap) {
        SkeletonHorse horse = EntityType.SKELETON_HORSE.create(level);
        if (horse == null) throw new IllegalStateException("no skeleton horse");
        horse.setTrap(trap);
        horse.moveTo(Vec3.atBottomCenterOf(pos));
        boolean added = level.addFreshEntity(horse);
        horse.discard();
        return added;
    }
}
