package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** The fixed weapons on the wire: the gunner's trigger, and each round for those who see it. */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class WeaponPayloads {
    private static final StreamCodec<FriendlyByteBuf, Vec3> VEC3 = StreamCodec.of(FriendlyByteBuf::writeVec3, FriendlyByteBuf::readVec3);

    private WeaponPayloads() {}

    /** The player mans a gun and takes hold of its trigger, or lets it go. */
    public record Trigger(boolean held) implements CustomPacketPayload {
        public static final Type<Trigger> TYPE = new Type<>(ApocFacility.id("trigger"));
        public static final StreamCodec<FriendlyByteBuf, Trigger> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Trigger::held, Trigger::new);

        @Override
        public Type<Trigger> type() {
            return TYPE;
        }
    }

    /**
     * A round was fired.
     *
     * @param seat  the {@link GunSeat} of who fired it
     * @param block whether a block stopped it at {@code end}
     */
    public record Shot(int seat, Vec3 muzzle, Vec3 end, boolean block) implements CustomPacketPayload {
        public static final Type<Shot> TYPE = new Type<>(ApocFacility.id("shot"));
        public static final StreamCodec<FriendlyByteBuf, Shot> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Shot::seat, VEC3, Shot::muzzle, VEC3, Shot::end, ByteBufCodecs.BOOL, Shot::block, Shot::new);

        @Override
        public Type<Shot> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(Trigger.TYPE, Trigger.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer gunner && gunner.getVehicle() instanceof GunSeat seat) seat.pull(gunner, p.held());
        }));
        r.playToClient(Shot.TYPE, Shot.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.facility.client.weapon.MachineGunClient.shot(p)));
    }
}
