package dev.apoc.anomaly.field;

import dev.apoc.anomaly.ApocAnomaly;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Several of them moved by the same way in the same moment, so that none of them sees anything of it ({@link #back}): each
 * goes on as they were, at the speed they had, looking where they looked. A player is moved relative to where their own
 * client has them. The rest are moved on every client at once as well ({@link #seen}): by itself it would have them slide
 * there over three ticks, through whoever and whatever is between.
 */
final class Shift {
    private Shift() {}

    /** To clients: those who are not theirs to move are {@code by} further now, and turned round by {@code turn} degrees. */
    record Payload(List<Integer> ids, Vec3 by, float turn) implements CustomPacketPayload {
        static final Type<Payload> TYPE = new Type<>(ApocAnomaly.id("shift"));
        static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Payload::ids,
                ByteBufCodecs.fromCodec(Vec3.CODEC), Payload::by,
                ByteBufCodecs.FLOAT, Payload::turn,
                Payload::new);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }
    }

    @SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
    @EventBusSubscriber(modid = ApocAnomaly.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Registered {
        private Registered() {}

        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(Payload.TYPE, Payload.STREAM_CODEC, (p, context) -> context.enqueueWork(() -> onClient(context.player(), p)));
        }
    }

    /** Moves {@code all}, none of whom rides anything, {@code by} whole blocks. */
    static void back(Collection<Entity> all, Vec3 by) {
        for (Entity e : all) {
            e.teleportRelative(by.x, by.y, by.z);
            if (e instanceof Mob mob) goOn(mob, by);
            // Whoever steers what they ride has it where they say.
            if (e.getControllingPassenger() instanceof ServerPlayer p) p.connection.send(new ClientboundMoveVehiclePacket(e));
            seen(e, by, 0);
        }
    }

    /** {@code e}, just moved {@code by} and turned, and whom it carries, are so on every client that had them where they were. */
    static void seen(Entity e, Vec3 by, float turn) {
        Payload payload = new Payload(e.getSelfAndPassengers().map(Entity::getId).toList(), by, turn);
        // One that does not have them does nothing with it.
        for (Player p : e.level().players()) if (p instanceof ServerPlayer to && to.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(to, payload);
    }

    /** The way they were on goes on from here as it did there. */
    private static void goOn(Mob mob, Vec3 by) {
        Path way = mob.getNavigation().getPath();
        if (way == null || way.isDone()) return;
        int x = (int) Math.round(by.x), y = (int) Math.round(by.y), z = (int) Math.round(by.z);
        List<Node> nodes = new ArrayList<>();
        for (int i = 0; i < way.getNodeCount(); i++) {
            Node n = way.getNode(i);
            nodes.add(n.cloneAndMove(n.x + x, n.y + y, n.z + z));
        }
        BlockPos target = way.getTarget().offset(x, y, z);
        Path on = new Path(nodes, target, way.canReach());
        on.setNextNodeIndex(way.getNextNodeIndex());
        mob.getNavigation().moveTo(on, mob.getMoveControl().getSpeedModifier());
    }

    private static void onClient(Player own, Payload shift) {
        Level level = own.level();
        Vec3 by = shift.by();
        for (int id : shift.ids()) {
            Entity e = level.getEntity(id);
            if (e == null || e == own || e.isControlledByLocalInstance()) continue;
            Vec3 bound = new Vec3(e.lerpTargetX(), e.lerpTargetY(), e.lerpTargetZ()).add(by);
            float yaw = e.lerpTargetYRot(), pitch = e.lerpTargetXRot();
            double xo = e.xo, yo = e.yo, zo = e.zo, xOld = e.xOld, yOld = e.yOld, zOld = e.zOld;
            e.setPos(e.position().add(by));
            e.xo = xo + by.x;
            e.yo = yo + by.y;
            e.zo = zo + by.z;
            e.xOld = xOld + by.x;
            e.yOld = yOld + by.y;
            e.zOld = zOld + by.z;
            if (shift.turn() != 0) turn(e, shift.turn());
            // On to where it was going to be, as far from here as it was from there.
            if (e instanceof LivingEntity) e.lerpTo(bound.x, bound.y, bound.z, yaw + shift.turn(), pitch, 3);
        }
    }

    private static void turn(Entity e, float by) {
        e.setDeltaMovement(e.getDeltaMovement().yRot(-by * Mth.DEG_TO_RAD));
        e.setYRot(e.getYRot() + by);
        e.yRotO += by;
        if (!(e instanceof LivingEntity living)) return;
        living.yHeadRot += by;
        living.yHeadRotO += by;
        living.yBodyRot += by;
        living.yBodyRotO += by;
    }
}
