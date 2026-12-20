package dev.apoc.fx.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShots;
import dev.apoc.fx.FlashBursts;
import dev.apoc.fx.ScreenFlash;
import dev.apoc.fx.ScreenFx;
import dev.apoc.fx.ScreenStun;
import dev.apoc.fx.Smokes;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Server-side checks of apoc-fx. Run with {@code ./gradlew :apoc-fx:runGameTestServer}. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class FxGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A camera spot found with reach stops just short of the first block, not inside it. */
    @GameTest(template = EMPTY)
    public static void reachStopsBeforeBlocks(GameTestHelper h) {
        h.setBlock(new BlockPos(2, 1, 1), Blocks.STONE);
        Vec3 from = h.absoluteVec(new Vec3(0.5, 1.5, 1.5));
        Vec3 to = h.absoluteVec(new Vec3(2.9, 1.5, 1.5));
        Vec3 spot = CameraShots.reach(h.getLevel(), from, to);
        Vec3 wall = h.absoluteVec(new Vec3(2, 1.5, 1.5));
        h.assertTrue(spot.x < wall.x, "the spot " + spot + " is inside or past the wall at x=" + wall.x);
        h.assertTrue(spot.x > wall.x - 0.6, "the spot " + spot + " stops too far before the wall at x=" + wall.x);
        h.assertTrue(h.getLevel().getBlockState(BlockPos.containing(spot)).isAir(), "the spot is in a block");

        Vec3 open = CameraShots.reach(h.getLevel(), from, h.absoluteVec(new Vec3(0.5, 2.5, 0.5)));
        h.assertTrue(open.equals(h.absoluteVec(new Vec3(0.5, 2.5, 0.5))), "with nothing in the way the spot should be the target");
        h.succeed();
    }

    /** A spot above an entity comes down under a ceiling. */
    @GameTest(template = EMPTY)
    public static void aboveStaysUnderCeilings(GameTestHelper h) {
        ArmorStand stand = h.spawn(EntityType.ARMOR_STAND, new Vec3(1.5, 0, 1.5));
        h.setBlock(new BlockPos(1, 2, 1), Blocks.STONE);
        Vec3 spot = CameraShots.above(stand, 10);
        double ceiling = h.absolutePos(new BlockPos(1, 2, 1)).getY();
        h.assertTrue(spot.y < ceiling, "the spot " + spot + " went through the ceiling at y=" + ceiling);
        h.succeed();
    }

    /** Sending a screen flash to a player whose client lacks the apoc-fx channel degrades cleanly and returns false. */
    @GameTest(template = EMPTY)
    public static void flashReturnsFalseWithoutChannel(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "fx-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            boolean sent = ScreenFx.flash(player, ScreenFlash.blind(CameraPoint.world(Vec3.ZERO), 40, 40));
            h.assertTrue(!sent, "ScreenFx.flash should return false cleanly when client lacks channel");
            h.succeed();
        } finally {
            server.getPlayerList().remove(player);
        }
    }

    /** Server-side synced smoke rejects invalid/unloaded inputs, ignores channel-less players safely, and supports early removal. */
    @GameTest(template = EMPTY)
    public static void smokesServerLifecycleAndNoChannelSafety(GameTestHelper h) {
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1.0, 1.5));
        UUID pid = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(pid, "smk-" + pid.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        player.moveTo(at.x, at.y, at.z, 0, 0);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            h.assertTrue(Smokes.dense(h.getLevel(), at, 0f, 3f, 0xFFFFFF, 1.6f, 40) == 0,
                    "zero radius smoke should be rejected");
            int id = Smokes.dense(h.getLevel(), at, 4.0f, 3.0f, 0xE6EAEF, 1.6f, 40);
            h.assertTrue(id > 0 && Smokes.active(id), "valid smoke should allocate active handle");
            int hazeId = Smokes.haze(h.getLevel(), at, 4.0f, 2.5f, 0xC8BE64, 40);
            h.assertTrue(hazeId > 0 && Smokes.active(hazeId), "valid haze should allocate active handle");
            h.assertTrue(Smokes.remove(id) && !Smokes.active(id), "remove should deactivate handle");
            h.assertTrue(Smokes.remove(hazeId) && !Smokes.active(hazeId), "remove should deactivate haze");

            int expiringId = Smokes.dense(h.getLevel(), at, 3.0f, 2.5f, 0xE6EAEF, 1.6f, 6);
            h.assertTrue(expiringId > 0 && Smokes.active(expiringId), "short-lived smoke should activate");
            // Checked once each, not waited for: a smoke gone too soon or too late fails here.
            h.runAfterDelay(5, () -> {
                try {
                    h.assertTrue(Smokes.active(expiringId), "6-tick smoke already gone after 5 ticks");
                } catch (RuntimeException e) {
                    server.getPlayerList().remove(player);
                    throw e;
                }
            });
            h.runAfterDelay(8, () -> {
                try {
                    h.assertTrue(!Smokes.active(expiringId), "6-tick smoke still there after 8 ticks");
                } finally {
                    server.getPlayerList().remove(player);
                }
                h.succeed();
            });
        } catch (Throwable t) {
            server.getPlayerList().remove(player);
            throw t;
        }
    }

    /** ScreenFx.stun and FlashBursts.emit degrade safely for channel-less clients and reject invalid inputs. */
    @GameTest(template = EMPTY)
    public static void stunAndFlashBurstNoChannelSafety(GameTestHelper h) {
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1.0, 1.5));
        UUID pid = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(pid, "stn-" + pid.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        player.moveTo(at.x, at.y, at.z, 0, 0);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            boolean sentStun = ScreenFx.stun(player, ScreenStun.of(0.9f, 36, 60));
            h.assertTrue(!sentStun, "ScreenFx.stun should return false when client lacks apoc-fx channel");
            int sentBurst = FlashBursts.emit(h.getLevel(), at, 11.0f, 1.15f, 5);
            h.assertTrue(sentBurst == 0, "FlashBursts.emit should skip channel-less clients safely");
            h.assertTrue(FlashBursts.emit(h.getLevel(), at, 0f, 1.0f, 5) == 0, "zero radius burst rejected");
            h.assertTrue(FlashBursts.emit(h.getLevel(), new Vec3(Double.NaN, 0, 0), 8f, 1f, 5) == 0, "NaN burst rejected");
            h.succeed();
        } finally {
            server.getPlayerList().remove(player);
        }
    }
}
