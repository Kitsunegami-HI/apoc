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

    /**
     * An AA ball turret round was fired.
     *
     * @param seat  the {@link BallTurretSeat} of who fired it
     * @param block whether a block stopped it at {@code end}
     * @param flak  whether a flak burst should be shown at {@code end}
     * @param left  whether the left barrel fired
     */
    public record TurretShot(int seat, Vec3 muzzle, Vec3 end, boolean block, boolean flak, boolean left) implements CustomPacketPayload {
        public static final Type<TurretShot> TYPE = new Type<>(ApocFacility.id("turret_shot"));
        public static final StreamCodec<FriendlyByteBuf, TurretShot> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TurretShot::seat, VEC3, TurretShot::muzzle, VEC3, TurretShot::end,
                ByteBufCodecs.BOOL, TurretShot::block, ByteBufCodecs.BOOL, TurretShot::flak, ByteBufCodecs.BOOL, TurretShot::left,
                TurretShot::new);

        @Override
        public Type<TurretShot> type() {
            return TYPE;
        }
    }

    /** An ordnance emplacement fired (muzzle flash, recoil kickback, and optional Venturi backblast particles). */
    public record EmplacementShot(int seat, int kind, Vec3 muzzle, Vec3 aim) implements CustomPacketPayload {
        public static final Type<EmplacementShot> TYPE = new Type<>(ApocFacility.id("emplacement_shot"));
        public static final StreamCodec<FriendlyByteBuf, EmplacementShot> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, EmplacementShot::seat,
                ByteBufCodecs.VAR_INT, EmplacementShot::kind,
                VEC3, EmplacementShot::muzzle,
                VEC3, EmplacementShot::aim,
                EmplacementShot::new);

        @Override
        public Type<EmplacementShot> type() {
            return TYPE;
        }
    }

    /** An explosive ordnance round impacted: either an armed HE detonation or a kinetic dud puff. */
    public record OrdnanceBlast(Vec3 pos, float radius, boolean dud) implements CustomPacketPayload {
        public static final Type<OrdnanceBlast> TYPE = new Type<>(ApocFacility.id("ordnance_blast"));
        public static final StreamCodec<FriendlyByteBuf, OrdnanceBlast> STREAM_CODEC = StreamCodec.composite(
                VEC3, OrdnanceBlast::pos,
                ByteBufCodecs.FLOAT, OrdnanceBlast::radius,
                ByteBufCodecs.BOOL, OrdnanceBlast::dud,
                OrdnanceBlast::new);

        @Override
        public Type<OrdnanceBlast> type() {
            return TYPE;
        }
    }

    /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(Trigger.TYPE, Trigger.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer gunner)) return;
            if (gunner.getVehicle() instanceof GunSeat seat) seat.pull(gunner, p.held());
            else if (gunner.getVehicle() instanceof BallTurretSeat seat) seat.pull(gunner, p.held());
            else if (gunner.getVehicle() instanceof EmplacementSeat seat) seat.pull(gunner, p.held());
        }));
        r.playToClient(Shot.TYPE, Shot.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.facility.client.weapon.MachineGunClient.shot(p)));
        r.playToClient(TurretShot.TYPE, TurretShot.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.facility.client.weapon.BallTurretClient.shot(p)));
        r.playToClient(EmplacementShot.TYPE, EmplacementShot.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.facility.client.weapon.EmplacementClient.shot(p)));
        r.playToClient(OrdnanceBlast.TYPE, OrdnanceBlast.STREAM_CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.facility.client.weapon.EmplacementClient.blast(p)));
    }
}
