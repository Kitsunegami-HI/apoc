package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.travel.TravelGate;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.log.ViolationLog;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The dimension gate. The GameTest server has no apoc_ark:ark (see ArkDimensionTests), so batch {@value #ARK} stands
 * the nether in for it (the mod's own rule: only entering the ark needs a permit), and batch {@value #PACK} turns on the pack rule (every change of
 * dimension needs one). Each covers the three ways across: a portal, a command, and a move within one dimension.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class TravelGateTests {
    private static final String ROOM = "gametest/room";
    static final String ARK = "apoc_ark.travel_gate.ark";
    static final String PACK = "apoc_ark.travel_gate.pack";
    private static final ResourceLocation ISSUER = ApocArk.id("gametest");
    private static final Vec3 FAR = new Vec3(0.5, 100, 0.5);

    private TravelGateTests() {}

    @BeforeBatch(batch = ARK)
    public static void netherIsTheArk(ServerLevel level) {
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of()));
    }

    @AfterBatch(batch = ARK)
    public static void afterArk(ServerLevel level) {
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = PACK)
    public static void packRule(ServerLevel level) {
        ArkConfig.override(new ArkConfig.Rules(Set.of(), true, true, List.of()));
    }

    @AfterBatch(batch = PACK)
    public static void afterPack(ServerLevel level) {
        ArkConfig.override(null);
    }

    // ---- The mod's own rule: only the way into the ark is guarded.

    @GameTest(template = ROOM, batch = ARK)
    public static void refusedWithoutPermit(GameTestHelper h) {
        Pig pig = pig(h);
        long before = refusals();
        h.assertTrue(pig.changeDimension(to(level(h, Level.NETHER), FAR)) == null, "a pig without a permit got into the ark");
        h.assertFalse(pig.isRemoved(), "a refused pig was removed");
        h.assertTrue(pig.level() == h.getLevel(), "a refused pig left its dimension");
        h.assertTrue(refusals() > before, "the refusal was not recorded");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ARK)
    public static void permitIsSpentByTheTrip(GameTestHelper h) {
        Pig pig = pig(h);
        TravelPermit.grant(pig, Level.NETHER, 200, ISSUER);
        Entity in = pig.changeDimension(to(level(h, Level.NETHER), FAR));
        h.assertTrue(in != null && in.level().dimension() == Level.NETHER, "a pig with a permit did not get into the ark");
        h.assertFalse(TravelPermit.holds(in, Level.NETHER), "the permit outlived the trip");
        // Leaving the ark is free, and the way back in is shut again: the permit is spent.
        Entity out = in.changeDimension(to(h.getLevel(), h.absoluteVec(new Vec3(3.5, 2, 3.5))));
        h.assertTrue(out != null && out.level() == h.getLevel(), "leaving the ark asked for a permit");
        h.assertTrue(out.changeDimension(to(level(h, Level.NETHER), FAR)) == null, "a spent permit let the pig in again");
        out.discard();
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ARK)
    public static void expiredPermitIsRefused(GameTestHelper h) {
        Pig pig = pig(h);
        TravelPermit.grant(pig, Level.NETHER, 1, ISSUER);
        h.runAfterDelay(3, () -> {
            h.assertTrue(pig.changeDimension(to(level(h, Level.NETHER), FAR)) == null, "an expired permit let the pig into the ark");
            h.succeed();
        });
    }

    @GameTest(template = ROOM, batch = ARK)
    public static void otherDimensionsAreOpen(GameTestHelper h) {
        Entity there = pig(h).changeDimension(to(level(h, Level.END), FAR));
        h.assertTrue(there != null && there.level().dimension() == Level.END, "the mod's own rule guarded a dimension other than the ark");
        there.discard();
        h.succeed();
    }

    /** A portal into the ark turns a traveller without a permit away, and builds nothing on the far side. */
    @GameTest(template = ROOM, batch = ARK)
    public static void portalRefusedWithoutPermit(GameTestHelper h) {
        BlockPos portal = netherPortal(h);
        ItemEntity item = h.spawnItem(Items.STICK, new Vec3(3.0, 2.1, 3.5));
        h.assertTrue(((NetherPortalBlock) Blocks.NETHER_PORTAL).getPortalDestination(h.getLevel(), item, portal) == null,
                "the portal worked out a far end for a traveller without a permit");
        h.runAfterDelay(20, () -> {
            h.assertTrue(item.isOnPortalCooldown(), "the item never stepped through the portal");
            h.assertFalse(item.isRemoved(), "an item without a permit went through the portal");
            h.succeed();
        });
    }

    @GameTest(template = ROOM, batch = ARK)
    public static void portalLetsPermitThrough(GameTestHelper h) {
        netherPortal(h);
        ItemEntity item = h.spawnItem(Items.STICK, new Vec3(3.0, 2.1, 3.5));
        TravelPermit.grant(item, Level.NETHER, 200, ISSUER);
        h.succeedWhen(() -> h.assertTrue(item.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                "an item with a permit did not go through the portal"));
    }

    /** {@code /execute in ... run tp} of a player goes through {@code changeDimension}, and the travel event. */
    @GameTest(template = ROOM, batch = ARK)
    public static void playerCommandNeedsPermit(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        String tp = "execute in minecraft:the_nether run tp " + player.getStringUUID() + " 0.5 100 0.5";
        command(h, tp);
        h.assertTrue(player.level().dimension() == Level.OVERWORLD, "/tp took a player without a permit into the ark");
        TravelPermit.grant(player, Level.NETHER, 200, ISSUER);
        command(h, tp);
        h.assertTrue(player.level().dimension() == Level.NETHER, "/tp did not take a player with a permit into the ark");
        h.assertFalse(TravelPermit.holds(player, Level.NETHER), "the permit outlived the trip");
        // Left in the nether, far below where the stand-in ark's hull goes, a later batch would take them down as a jumper.
        TestPlayers.leave(player);
        h.succeed();
    }

    /** Inside the ark, a move within the dimension (an end gateway, an ender pearl) needs no permit and spends none. */
    @GameTest(template = ROOM, batch = ARK)
    public static void sameDimensionMoveIsFree(GameTestHelper h) {
        ServerLevel nether = level(h, Level.NETHER);
        Pig pig = EntityType.PIG.create(nether);
        pig.moveTo(FAR);
        nether.addFreshEntity(pig);
        TravelPermit.grant(pig, Level.NETHER, 200, ISSUER);
        Vec3 next = FAR.add(4, 0, 4);
        h.assertTrue(pig.changeDimension(to(nether, next)) == pig, "a move within the ark was refused");
        h.assertTrue(pig.position().equals(next), "the pig did not move within the ark");
        h.assertTrue(TravelPermit.holds(pig, Level.NETHER), "a move within the ark spent a permit");
        pig.discard();
        h.succeed();
    }

    /**
     * Out of the end, a portal sends a player to their respawn point: the gate asks about that dimension, before
     * vanilla spends a respawn anchor's charge, not about the overworld.
     */
    @GameTest(template = ROOM, batch = ARK)
    public static void endExitAsksForTheRespawnDimension(GameTestHelper h) {
        ServerPlayer player = playerInTheEnd(h);
        respawnInTheNether(h, player);
        EndPortalBlock portal = (EndPortalBlock) Blocks.END_PORTAL;
        ServerLevel end = level(h, Level.END);
        h.assertTrue(portal.getPortalDestination(end, player, BlockPos.ZERO) == null,
                "the end portal worked out a way home into the ark for a player without a permit");
        TravelPermit.grant(player, Level.NETHER, 200, ISSUER);
        DimensionTransition way = portal.getPortalDestination(end, player, BlockPos.ZERO);
        h.assertTrue(way != null && way.newLevel().dimension() == Level.NETHER, "the end portal did not take a player with a permit home into the ark");
        h.succeed();
    }

    /** A refused {@code /tp} leaves the player as they were: still riding, still where they stood. */
    @GameTest(template = ROOM, batch = ARK)
    public static void refusedPlayerTeleportChangesNothing(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Pig pig = pig(h);
        player.startRiding(pig, true);
        h.assertFalse(player.teleportTo(level(h, Level.NETHER), 0.5, 100, 0.5, Set.of(), 0, 0), "a refused teleport reported success");
        h.assertTrue(player.getVehicle() == pig, "a refused teleport took the player off their mount");
        h.assertTrue(player.level() == h.getLevel(), "a refused teleport moved the player");
        h.succeed();
    }

    // ---- The pack rule: every change of dimension needs a permit.

    @GameTest(template = ROOM, batch = PACK)
    public static void everyDimensionNeedsPermit(GameTestHelper h) {
        Pig pig = pig(h);
        h.assertTrue(pig.changeDimension(to(level(h, Level.NETHER), FAR)) == null, "the pack rule let a pig into the nether");
        h.assertTrue(pig.changeDimension(to(level(h, Level.END), FAR)) == null, "the pack rule let a pig into the end");
        TravelPermit.grant(pig, Level.END, 200, ISSUER);
        h.assertTrue(pig.changeDimension(to(level(h, Level.NETHER), FAR)) == null, "a permit to the end opened the nether");
        Entity there = pig.changeDimension(to(level(h, Level.END), FAR));
        h.assertTrue(there != null && there.level().dimension() == Level.END, "a permit to the end did not let the pig in");
        // And the way back needs a permit too.
        h.assertTrue(there.changeDimension(to(h.getLevel(), h.absoluteVec(new Vec3(3.5, 2, 3.5)))) == null, "the pack rule let a pig out of the end");
        there.discard();
        h.succeed();
    }

    /** An end portal builds the obsidian platform before it asks to go; refused, it does not get that far. */
    @GameTest(template = ROOM, batch = PACK)
    public static void endPortalNeedsPermit(GameTestHelper h) {
        Pig pig = pig(h);
        EndPortalBlock portal = (EndPortalBlock) Blocks.END_PORTAL;
        BlockPos at = h.absolutePos(new BlockPos(3, 1, 3));
        h.assertTrue(portal.getPortalDestination(h.getLevel(), pig, at) == null, "the end portal worked out a far end for a pig without a permit");
        TravelPermit.grant(pig, Level.END, 200, ISSUER);
        DimensionTransition way = portal.getPortalDestination(h.getLevel(), pig, at);
        h.assertTrue(way != null && way.newLevel().dimension() == Level.END, "the end portal refused a pig with a permit");
        h.succeed();
    }

    /** {@code /tp} of anything but a player copies it across without the travel event; the gate stops it anyway. */
    @GameTest(template = ROOM, batch = PACK)
    public static void entityCommandNeedsPermit(GameTestHelper h) {
        Pig pig = pig(h);
        String tp = "execute in minecraft:the_end run tp " + pig.getStringUUID() + " 0.5 100 0.5";
        command(h, tp);
        h.assertFalse(pig.isRemoved(), "/tp took a pig without a permit to the end");
        TravelPermit.grant(pig, Level.END, 200, ISSUER);
        command(h, tp);
        h.assertTrue(pig.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION, "/tp did not take a pig with a permit to the end");
        // The copy in the end is made from this pig after the gate spent its permit (it lands in an unloaded chunk, so
        // the end does not list it yet).
        h.assertFalse(TravelPermit.holds(pig, Level.END), "the permit outlived the trip");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = PACK)
    public static void packSameDimensionMoveIsFree(GameTestHelper h) {
        Pig pig = pig(h);
        Vec3 next = h.absoluteVec(new Vec3(4.5, 2, 4.5));
        h.assertTrue(pig.changeDimension(to(h.getLevel(), next)) == pig, "the pack rule refused a move within one dimension");
        h.assertTrue(pig.position().equals(next), "the pig did not move");
        h.succeed();
    }

    /** With a permit only to where they respawn, a player leaves the end; the overworld is not asked about. */
    @GameTest(template = ROOM, batch = PACK)
    public static void packEndExitGoesHome(GameTestHelper h) {
        ServerPlayer player = playerInTheEnd(h);
        respawnInTheNether(h, player);
        TravelPermit.grant(player, Level.NETHER, 200, ISSUER);
        DimensionTransition way = ((EndPortalBlock) Blocks.END_PORTAL).getPortalDestination(level(h, Level.END), player, BlockPos.ZERO);
        h.assertTrue(way != null && way.newLevel().dimension() == Level.NETHER, "a permit home did not get a player out of the end");
        h.succeed();
    }

    // ---- The operator's way through.

    @GameTest(template = ROOM)
    public static void permitCommandGrants(GameTestHelper h) {
        Pig pig = pig(h);
        command(h, "apoc_ark permit " + pig.getStringUUID() + " minecraft:the_nether 5");
        h.assertTrue(TravelPermit.holds(pig, Level.NETHER), "/apoc_ark permit granted nothing");
        h.assertFalse(TravelPermit.holds(pig, Level.END), "/apoc_ark permit granted the wrong dimension");
        h.succeed();
    }

    /** A mock player standing in the end (with a permit there, for the pack rule). */
    private static ServerPlayer playerInTheEnd(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        TravelPermit.grant(player, Level.END, 200, ISSUER);
        player.teleportTo(level(h, Level.END), 0.5, 100, 0.5, Set.of(), 0, 0);
        h.assertTrue(player.level().dimension() == Level.END, "the player did not get into the end");
        return player;
    }

    /** Sets {@code player}'s respawn point to a clear spot in the nether (a respawn point a command set: no bed needed). */
    private static void respawnInTheNether(GameTestHelper h, ServerPlayer player) {
        ServerLevel nether = level(h, Level.NETHER);
        BlockPos spot = new BlockPos(0, 120, 0);
        nether.setBlockAndUpdate(spot, Blocks.AIR.defaultBlockState());
        nether.setBlockAndUpdate(spot.above(), Blocks.AIR.defaultBlockState());
        player.setRespawnPosition(Level.NETHER, spot, 0, true, false);
    }

    private static Pig pig(GameTestHelper h) {
        Pig pig = h.spawn(EntityType.PIG, 3, 2, 3);
        pig.setNoAi(true);
        return pig;
    }

    /** An X-axis nether portal standing in the room; returns a portal block. */
    private static BlockPos netherPortal(GameTestHelper h) {
        for (int x = 1; x <= 4; x++) {
            for (int y = 1; y <= 5; y++) {
                if (x == 1 || x == 4 || y == 1 || y == 5) h.setBlock(x, y, 3, Blocks.OBSIDIAN);
            }
        }
        BlockPos inside = h.absolutePos(new BlockPos(2, 2, 3));
        PortalShape.findEmptyPortalShape(h.getLevel(), inside, Direction.Axis.X).orElseThrow().createPortalBlocks();
        h.assertBlockPresent(Blocks.NETHER_PORTAL, new BlockPos(3, 4, 3));
        return inside;
    }

    private static DimensionTransition to(ServerLevel level, Vec3 pos) {
        return new DimensionTransition(level, pos, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING);
    }

    private static ServerLevel level(GameTestHelper h, ResourceKey<Level> dimension) {
        return h.getLevel().getServer().getLevel(dimension);
    }

    private static void command(GameTestHelper h, String command) {
        MinecraftServer server = h.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private static long refusals() {
        return ViolationLog.counts().getOrDefault(TravelGate.GUARD, 0L);
    }
}
