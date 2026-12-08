package dev.apoc.fx;

import dev.apoc.fx.net.FxPayloads;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Server side: plays camera shots to players. To show several players the same shot, play it to each. A new shot
 * while one is playing takes over from the view of that moment. On death the camera heads back early; leaving the
 * world or changing dimension ends it at once.
 *
 * <p>Chunks and entities reach a client by the player's position, so camera spots and targets must lie within the
 * player's view distance (an entity within its tracking range). The route between them does not collide: choose spots
 * with {@link #reach} and {@link #above} so the camera does not end inside a block, and keep shots from crossing walls.
 * The world does not pause: a locked player can still be hit, so in combat either protect them on the server or use
 * {@link CameraShot#keepControl()}.
 */
public final class CameraShots {
    private CameraShots() {}

    /** Sends {@code shot} to {@code player}; false if their client does not have apoc-fx. */
    public static boolean play(ServerPlayer player, CameraShot shot) {
        return send(player, new FxPayloads.PlayShot(shot));
    }

    /** Sends the camera back to the player now. */
    public static boolean stop(ServerPlayer player) {
        return send(player, new FxPayloads.StopShot());
    }

    /** From {@code from} towards {@code to}, stopping just short of the first block in the way. */
    public static Vec3 reach(Level level, Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return to;
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        if (len < 1e-6) return from;
        double back = Math.min(0.5, hit.getLocation().distanceTo(from));
        return hit.getLocation().subtract(dir.scale(back / len));
    }

    /** A spot {@code height} blocks above {@code entity}'s eyes, lower if a block is in the way. */
    public static Vec3 above(Entity entity, double height) {
        Vec3 eyes = entity.getEyePosition();
        return reach(entity.level(), eyes, eyes.add(0, height, 0));
    }

    static boolean send(ServerPlayer player, CustomPacketPayload payload) {
        if (!player.connection.hasChannel(payload)) return false;
        PacketDistributor.sendToPlayer(player, payload);
        return true;
    }
}
