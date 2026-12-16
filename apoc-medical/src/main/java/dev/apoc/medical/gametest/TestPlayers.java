package dev.apoc.medical.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/** Players for the GameTests: in survival, hurtable at once, facing south, with no food regeneration to disturb counts. */
final class TestPlayers {
    private TestPlayers() {}

    /** A survival player in the test's level, on the player list (so the per-tick reconciliation sees it). */
    static ServerPlayer survivor(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        UUID id = UUID.randomUUID();
        // A name of its own, so commands can pick this player out by name.
        String name = "mt-" + id.toString().substring(0, 8);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, name), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        // A joining player cannot be hurt for three seconds.
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        player.getFoodData().setFoodLevel(17);
        player.getFoodData().setSaturation(0);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.yBodyRot = 0;
        player.yHeadRot = 0;
        return player;
    }

    /** Takes the player off the server again. */
    static void leave(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
    }

    /** Hurts the player (or any entity) now, past the half-second of invulnerability after the last hit. */
    static boolean hurt(LivingEntity player, DamageSource source, float amount) {
        player.invulnerableTime = 0;
        return player.hurt(source, amount);
    }

    /**
     * An arrow striking the player (or any entity, facing south) at {@code height} blocks above their feet and
     * {@code side} blocks to their right (negative: left), coming straight at them from the front.
     */
    static DamageSource arrowAt(LivingEntity target, double height, double side, @Nullable Entity owner) {
        Arrow arrow = new Arrow(EntityType.ARROW, target.level());
        // Facing south (+z), the right hand points west (-x).
        arrow.setPos(target.getX() - side, target.getY() + height, target.getZ() + 2);
        arrow.setDeltaMovement(0, 0, -3);
        return target.damageSources().arrow(arrow, owner);
    }
}
