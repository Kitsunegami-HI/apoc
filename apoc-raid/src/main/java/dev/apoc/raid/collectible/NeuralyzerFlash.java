package dev.apoc.raid.collectible;

import dev.apoc.raid.ApocRaid;
import java.util.function.IntConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Network payload for the Neuralyzer Flash Pen: triggers a brief 0.5-second white screen flash on the client for the
 * user and any nearby player looking toward the flash.
 */
public final class NeuralyzerFlash {
    public static volatile IntConsumer clientHandler = ticks -> {};

    private NeuralyzerFlash() {}

    public record Payload(int durationTicks) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocRaid.id("neuralyzer_flash"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Payload::durationTicks, Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Payload.TYPE, Payload.STREAM_CODEC, NeuralyzerFlash::handleClient);
    }

    private static void handleClient(Payload payload, IPayloadContext context) {
        context.enqueueWork(() -> clientHandler.accept(payload.durationTicks()));
    }

    /** Flashes the user and nearby players looking toward {@code origin} within 6.5 blocks. */
    public static void flashNearby(ServerLevel level, Vec3 origin, Player user) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, AABB.ofSize(origin, 13, 8, 13))) {
            boolean affected = p == user;
            if (!affected && p.getEyePosition().distanceToSqr(origin) <= 6.5 * 6.5) {
                Vec3 toFlash = origin.subtract(p.getEyePosition()).normalize();
                affected = p.getLookAngle().dot(toFlash) > 0.25;
            }
            if (affected) {
                if (p.connection.hasChannel(Payload.TYPE)) {
                    PacketDistributor.sendToPlayer(p, new Payload(12));
                }
                p.displayClientMessage(Component.translatable("apoc_raid.collectible.neuralyzer.flashed"), true);
            }
        }
    }
}
