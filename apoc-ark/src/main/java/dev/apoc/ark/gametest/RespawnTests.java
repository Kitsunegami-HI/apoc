package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.ArkRespawns;
import dev.apoc.ark.ship.ArkState;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The pack's rules for coming aboard ({@code [aboard]}), in batch {@value ArkDimensionTests#SHIP}: the nether is the
 * ark, with the placeholder hull; the overworld is the surface. Players here really join the server and really respawn
 * ({@code PlayerList.respawn}, what the respawn button does). The rules are turned on only around that call, which runs
 * whole within one tick, so the batch's other tests never see them. Respawning at an infirmary bed, which needs a
 * dimension where beds work, is in {@link AboardTests}.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class RespawnTests {
    private static final String ROOM = "gametest/room";
    private static final ArkConfig.Aboard RESPAWN_ABOARD = new ArkConfig.Aboard(true, false);
    private static final ArkConfig.Aboard START_ABOARD = new ArkConfig.Aboard(false, true);

    private RespawnTests() {}

    private static ArkState.Spot spot(GameTestHelper h, ArkPoint point) {
        return ArkState.get(h.getLevel().getServer()).spot(point).orElseThrow(() -> new IllegalStateException("no " + point.id()));
    }

    /** A survival player who joined and stands in the test's room on the surface. */
    private static ServerPlayer onTheSurface(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        BlockPos at = h.absolutePos(new BlockPos(3, 1, 3));
        player.teleportTo(h.getLevel(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), 0, 0);
        return player;
    }

    /** {@code player} respawns under {@code rules}, with {@code outOfAction} modules down; the player who comes back. */
    private static ServerPlayer respawn(ServerPlayer player, ArkConfig.Aboard rules, Set<ResourceLocation> outOfAction) {
        return respawn(player, rules, outOfAction, false);
    }

    /**
     * As above; {@code fromTheEnd}: not after death but out of the End, through the exit portal once the credits have
     * rolled (what the client asks for when they end), keeping everything.
     */
    private static ServerPlayer respawn(ServerPlayer player, ArkConfig.Aboard rules, Set<ResourceLocation> outOfAction, boolean fromTheEnd) {
        ArkConfig.overrideAboard(rules);
        ArkQueryImpl.outOfActionForTests(outOfAction);
        try {
            return player.server.getPlayerList().respawn(player, fromTheEnd,
                    fromTheEnd ? Entity.RemovalReason.CHANGED_DIMENSION : Entity.RemovalReason.KILLED);
        } finally {
            ArkConfig.overrideAboard(null);
            ArkQueryImpl.outOfActionForTests(Set.of());
        }
    }

    /** Asserts {@code player} stands at {@code spot} aboard. */
    private static void assertAboardAt(GameTestHelper h, ServerPlayer player, ArkPoint spot, String what) {
        ResourceKey<Level> ark = ArkState.get(h.getLevel().getServer()).dimension().orElseThrow();
        BlockPos pos = spot(h, spot).pos();
        h.assertTrue(player.level().dimension().equals(ark) && player.blockPosition().equals(pos),
                what + ": the player came back at " + player.blockPosition() + " in " + player.level().dimension().location()
                        + ", not at " + spot.id() + " " + pos);
    }

    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void withNoRespawnPointPlayersRespawnInTheInfirmary(GameTestHelper h) {
        ServerPlayer player = onTheSurface(h);
        h.assertTrue(player.getRespawnPosition() == null, "a new player has a respawn point");
        ServerPlayer back = respawn(player, RESPAWN_ABOARD, Set.of());
        assertAboardAt(h, back, ArkPoint.INFIRMARY, "with no respawn point");
        TestPlayers.leave(back);
        h.succeed();
    }

    /** On their own the rules are off: no respawn point means the world spawn, on the surface. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void respawningAboardIsOffOnItsOwn(GameTestHelper h) {
        h.assertFalse(ArkConfig.defaultAboard().respawnAboard() || ArkConfig.defaultAboard().startAboard(),
                "a freshly written config brings players aboard on its own");
        ServerPlayer back = respawn(onTheSurface(h), ArkConfig.Aboard.DEFAULT, Set.of());
        h.assertTrue(back.level().dimension() == Level.OVERWORLD, "with the rule off, a player with no respawn point came back in "
                + back.level().dimension().location());
        TestPlayers.leave(back);
        h.succeed();
    }

    /** The infirmary out of action: the arrivals hall instead. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void withTheInfirmaryDownPlayersRespawnInTheArrivalsHall(GameTestHelper h) {
        ServerPlayer back = respawn(onTheSurface(h), RESPAWN_ABOARD, Set.of(ArkQueryImpl.INFIRMARY));
        assertAboardAt(h, back, ArkPoint.ARRIVALS, "with the infirmary out of action");
        TestPlayers.leave(back);
        h.succeed();
    }

    /**
     * A bed on the surface is a respawn point vanilla takes, but not one aboard: the player respawns in the infirmary,
     * and keeps the bed. With the rule off, the same player respawns at that bed, so it was a good one.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void aBedOnTheSurfaceIsNoRespawnPointAboard(GameTestHelper h) {
        BlockPos foot = h.absolutePos(new BlockPos(1, 1, 1)), head = foot.relative(Direction.SOUTH);
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        h.getLevel().setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), 3);
        h.getLevel().setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), 3);
        ServerPlayer player = onTheSurface(h);
        player.setRespawnPosition(Level.OVERWORLD, head, 0, false, false);
        ServerPlayer aboard = respawn(player, RESPAWN_ABOARD, Set.of());
        assertAboardAt(h, aboard, ArkPoint.INFIRMARY, "with a bed on the surface");
        h.assertTrue(head.equals(aboard.getRespawnPosition()), "the player lost their bed on the surface");
        ServerPlayer atTheBed = respawn(aboard, ArkConfig.Aboard.DEFAULT, Set.of());
        h.assertTrue(atTheBed.level().dimension() == Level.OVERWORLD && atTheBed.blockPosition().distManhattan(head) <= 3,
                "the bed was no good to vanilla either: the player came back at " + atTheBed.blockPosition());
        TestPlayers.leave(atTheBed);
        h.succeed();
    }

    /**
     * The way out of the End is no way aboard: a player with a bed on the surface who goes through the exit portal comes
     * out at that bed with what they carry, not in the infirmary (a free way off the surface, loot and all).
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theEndExitIsNoWayAboard(GameTestHelper h) {
        BlockPos foot = h.absolutePos(new BlockPos(1, 1, 1)), head = foot.relative(Direction.SOUTH);
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        h.getLevel().setBlock(foot, bed.setValue(BedBlock.PART, BedPart.FOOT), 3);
        h.getLevel().setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), 3);
        ServerPlayer player = onTheSurface(h);
        player.setRespawnPosition(Level.OVERWORLD, head, 0, false, false);
        player.getInventory().add(new ItemStack(Items.DIAMOND, 7));
        ServerPlayer out = respawn(player, RESPAWN_ABOARD, Set.of(), true);
        h.assertTrue(out.level().dimension() == Level.OVERWORLD && out.blockPosition().distManhattan(head) <= 3,
                "out of the End, the player came back at " + out.blockPosition() + " in " + out.level().dimension().location() + ", not at their bed");
        h.assertTrue(out.getInventory().countItem(Items.DIAMOND) == 7, "the player came out of the End without what they carried");
        TestPlayers.leave(out);
        h.succeed();
    }

    /** A respawn point aboard whose block is gone (no bed there now): the infirmary. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void aRespawnPointWithItsBedGoneRespawnsInTheInfirmary(GameTestHelper h) {
        ServerPlayer player = onTheSurface(h);
        player.setRespawnPosition(ArkState.get(h.getLevel().getServer()).dimension().orElseThrow(), spot(h, ArkPoint.QUARANTINE).pos(), 0, false, false);
        ServerPlayer back = respawn(player, RESPAWN_ABOARD, Set.of());
        assertAboardAt(h, back, ArkPoint.INFIRMARY, "with the bed gone");
        TestPlayers.leave(back);
        h.succeed();
    }

    /** A good respawn point aboard stands (here a forced one: beds blow up in the stand-in nether). */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void aRespawnPointAboardStands(GameTestHelper h) {
        ServerPlayer player = onTheSurface(h);
        BlockPos quarantine = spot(h, ArkPoint.QUARANTINE).pos();
        player.setRespawnPosition(ArkState.get(h.getLevel().getServer()).dimension().orElseThrow(), quarantine, 0, true, false);
        ServerPlayer back = respawn(player, RESPAWN_ABOARD, Set.of());
        h.assertTrue(back.level().dimension().equals(ArkState.get(h.getLevel().getServer()).dimension().orElseThrow())
                        && back.blockPosition().distManhattan(quarantine) <= 1,
                "a respawn point aboard was overruled: the player came back at " + back.blockPosition());
        TestPlayers.leave(back);
        h.succeed();
    }

    /** A first-time player starts aboard, in the arrivals hall; with the rule off they start at the world spawn. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void firstTimePlayersStartAboard(GameTestHelper h) {
        ServerLevel surface = h.getLevel();
        ServerPlayer outside = TestPlayers.join(surface, p -> {});
        h.assertTrue(outside.level().dimension() == Level.OVERWORLD, "with the rule off, a new player started in " + outside.level().dimension().location());
        TestPlayers.leave(outside);

        ServerPlayer newcomer = joinWithStartAboard(h, p -> {});
        assertAboardAt(h, newcomer, ArkPoint.ARRIVALS, "a first-time player");
        h.assertTrue(outside.getData(ArkRespawns.BEEN_HERE) && newcomer.getData(ArkRespawns.BEEN_HERE),
                "a player who joined is not marked as having been here");
        TestPlayers.leave(newcomer);
        h.succeed();
    }

    /** {@code player} joins under {@link #START_ABOARD}. */
    private static ServerPlayer joinWithStartAboard(GameTestHelper h, Consumer<ServerPlayer> beforeJoining) {
        ArkConfig.overrideAboard(START_ABOARD);
        try {
            return TestPlayers.join(h.getLevel(), beforeJoining);
        } finally {
            ArkConfig.overrideAboard(null);
        }
    }

    /**
     * A player whose data was saved (an autosave) comes back where they were, not aboard, even if the server went down
     * before they could leave it: vanilla's leave-game count is still 0, and with no play time recorded either, only
     * the mark saved with their data tells.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void playersWhoseDataWasSavedAreNotBroughtAboard(GameTestHelper h) {
        ServerPlayer before = TestPlayers.join(h.getLevel(), p -> {});
        CompoundTag saved = before.saveWithoutId(new CompoundTag());
        saved.remove("UUID");
        TestPlayers.leave(before);
        ServerPlayer returning = joinWithStartAboard(h, p -> p.load(saved));
        h.assertTrue(returning.getStats().getValue(Stats.CUSTOM.get(Stats.LEAVE_GAME)) == 0
                && returning.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0, "the returning player has statistics");
        h.assertTrue(returning.level().dimension() == Level.OVERWORLD, "a player whose data was saved was brought aboard");
        TestPlayers.leave(returning);
        h.succeed();
    }

    /** A player who played here before apoc-ark was added (no mark, but play time) starts where they were. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void playersFromBeforeTheArkAreNotBroughtAboard(GameTestHelper h) {
        ServerPlayer returning = joinWithStartAboard(h, p -> p.getStats().setValue(p, Stats.CUSTOM.get(Stats.PLAY_TIME), 72_000));
        h.assertTrue(returning.level().dimension() == Level.OVERWORLD, "a player from before the ark was brought aboard");
        TestPlayers.leave(returning);
        h.succeed();
    }
}
