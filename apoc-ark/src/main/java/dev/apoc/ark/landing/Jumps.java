package dev.apoc.ark.landing;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.LandingEvent;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Jumping off the ark (decision 70). Someone whose feet are more than {@code [ark] jumpDepth} blocks below the bottom of
 * the hull is taken down to the surface, to where they were seen to be: the same place over the ground shown below the
 * ark ({@link ArkPlace#overAt}: moored, over the anchor; under way, where the voyage's plan has got to, as clients draw
 * it). The same x, z and height, facing the same way, still falling as fast (as their client last said), the fall
 * counted on. Past the surface's world border they come down just inside it. It counts as coming down: the lib's
 * {@link LandingEvent} (kind {@link #JUMP}), where apoc-raid starts the sortie; no milestone. Their client is told
 * first ({@link JumpedPayload}), so the ground it drew below the ark stays in sight on the way down, from the first
 * frame there ({@code ArkSights}); until they are down, they may download the terrain summary it is drawn from
 * ({@link #falling}), as players aboard may.
 *
 * <p>It is a fall, not an action: nothing is asked ({@code PlayerActionEvent}), so it goes under way too, and for the
 * downed. Nothing breaks the fall: whether they live is theirs to see. Only the player goes: no companion, no animal on
 * a lead, no mount. Spectators and those flying (a builder in creative under the hull) are not taken. The line is never
 * lower than {@value #BELOW_WORLD} blocks below the bottom of the world, so it is crossed well before the void hurts
 * (from 64 below). Looked at every tick, after the players have moved.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Jumps {
    /** The kind of landing posted with the {@link LandingEvent}, and who issues the travel permit for the fall. */
    public static final ResourceLocation JUMP = ApocArk.id("jump");
    /** How far below the bottom of the world the line may be at most: half way to where the void hurts. */
    static final int BELOW_WORLD = 32;
    private static final int PERMIT_TICKS = 20;
    /** The longest a jumper counts as falling, in ticks: as long as their client keeps the ground below in sight. */
    static final int FALL_TICKS = 60 * 20;

    /** A jumper on their way down: to which dimension, from which server tick. */
    private record Fall(ResourceKey<Level> surface, int since) {}

    /** Who is falling from a jump, by player: they may still download the terrain summary their client draws. */
    private static final Map<UUID, Fall> FALLING = new HashMap<>();

    /** Who is being taken down right now: they go alone ({@code Companions} gathers nobody for them). */
    private static @Nullable UUID jumping;

    private Jumps() {}

    /**
     * To the client of someone about to be taken down: they jumped, and will be falling on the surface. Sent before the
     * change of dimension, so the client knows as it arrives.
     */
    public record JumpedPayload() implements CustomPacketPayload {
        public static final JumpedPayload INSTANCE = new JumpedPayload();
        public static final Type<JumpedPayload> TYPE = new Type<>(ApocArk.id("jumped"));
        public static final StreamCodec<ByteBuf, JumpedPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<JumpedPayload> type() {
            return TYPE;
        }
    }

    @EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        private Registration() {}

        /** The client handler reaches the client classes inside a lambda, so a dedicated server never loads them. */
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playToClient(JumpedPayload.TYPE, JumpedPayload.STREAM_CODEC,
                    (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.ark.client.ArkSights.jumped()));
        }
    }

    /**
     * Whether {@code player} jumped off the ark and is still falling: in the dimension they were taken down to, not on
     * the ground or in water, alive, for at most {@value #FALL_TICKS} ticks. Their client still draws the ground they
     * saw from aboard, and may ask for more of it.
     */
    public static boolean falling(ServerPlayer player) {
        Fall fall = FALLING.get(player.getUUID());
        return fall != null && stillFalling(player, fall);
    }

    private static boolean stillFalling(ServerPlayer player, Fall fall) {
        return player.isAlive() && player.level().dimension().equals(fall.surface()) && !player.onGround() && !player.isInWater()
                && player.server.getTickCount() - fall.since() < FALL_TICKS;
    }

    @SubscribeEvent
    static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        FALLING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        FALLING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        FALLING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        FALLING.clear();
    }

    /** Whether {@code entity} is being taken down off the ark right now, having jumped. */
    public static boolean jumping(Entity entity) {
        return entity.getUUID().equals(jumping);
    }

    /**
     * The height feet must go below to be taken down: {@code depth} below the bottom of the hull, but no lower than
     * {@value #BELOW_WORLD} below the bottom of the world.
     */
    public static int line(int hullBottom, int depth, int minBuildHeight) {
        return Math.max(hullBottom - depth, minBuildHeight - BELOW_WORLD);
    }

    /** {@code at} moved just inside {@code border}, along x, z or both, if someone {@code halfWidth} wide there is not wholly inside it. */
    public static Vec3 inside(WorldBorder border, Vec3 at, double halfWidth) {
        return new Vec3(Mth.clamp(at.x, border.getMinX() + halfWidth, border.getMaxX() - halfWidth), at.y,
                Mth.clamp(at.z, border.getMinZ() + halfWidth, border.getMaxZ() - halfWidth));
    }

    /** Whether {@code player}, below the line, falls: alive, not a spectator, not flying. */
    static boolean falls(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.getAbilities().flying;
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!FALLING.isEmpty()) {
            FALLING.entrySet().removeIf(e -> {
                ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
                return player == null || !stillFalling(player, e.getValue());
            });
        }
        ServerLevel ark = ArkDimension.level(server);
        if (ark == null || ark.players().isEmpty()) return;
        Optional<BoundingBox> hull = ArkHull.box(server);
        if (hull.isEmpty()) return;
        int line = line(hull.get().minY(), ArkConfig.jumpDepth(), ark.getMinBuildHeight());
        List<ServerPlayer> falling = new ArrayList<>(0);
        for (ServerPlayer player : ark.players()) {
            if (player.getY() < line && falls(player)) falling.add(player);
        }
        if (falling.isEmpty()) return;
        ArkPlace place = ArkPlace.current(server).orElse(null);
        ServerLevel surface = place == null ? null : server.getLevel(place.surface());
        if (surface == null) return;
        Vec3 over = place.overAt(Voyages.plan(server).orElse(null), Voyages.now(server));
        for (ServerPlayer player : falling) {
            // Looked at again: what came of taking someone else down (the landing's listeners) may have moved them.
            if (player.level() == ark && player.getY() < line && falls(player)) takeDown(player, place, over, surface);
        }
    }

    /**
     * Takes {@code player} down to the surface, to where they are seen to be with the hull's middle over {@code over};
     * unless another mod calls the change of dimension off, when they fall on aboard, the permit for the trip unspent is
     * dropped, and they are tried again next tick.
     */
    static void takeDown(ServerPlayer player, ArkPlace place, Vec3 over, ServerLevel surface) {
        Vec3 to = inside(surface.getWorldBorder(), player.position().subtract(place.surfaceToAboard(over)), player.getBbWidth() / 2);
        Vec3 velocity = player.getKnownMovement();
        if (player.connection.hasChannel(JumpedPayload.TYPE)) PacketDistributor.sendToPlayer(player, JumpedPayload.INSTANCE);
        TravelPermit.grant(player, surface.dimension(), PERMIT_TICKS, JUMP);
        jumping = player.getUUID();
        try {
            player.teleportTo(surface, to.x, to.y, to.z, Set.of(), player.getYRot(), player.getXRot());
        } finally {
            jumping = null;
        }
        if (player.level() != surface) {
            TravelPermit.consume(player, surface.dimension());
            return;
        }
        // The fall goes on counting by itself: a player keeps their fall distance through a change of dimension. The
        // client, though, is a new player in a new world, standing still: told how fast they were falling, they fall on.
        player.setDeltaMovement(velocity);
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        FALLING.put(player.getUUID(), new Fall(surface.dimension(), player.server.getTickCount()));
        NeoForge.EVENT_BUS.post(new LandingEvent(player, player.blockPosition(), JUMP));
    }
}
