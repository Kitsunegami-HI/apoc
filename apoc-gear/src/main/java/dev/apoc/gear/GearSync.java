package dev.apoc.gear;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * What someone wears in apoc-gear's slots, sent to them and to those who see them (it is drawn on them): at each change,
 * as one starts seeing them, and as they log in, come back from death or change dimension. Only to clients that have
 * apoc-gear's channel.
 */
@EventBusSubscriber(modid = ApocGear.MODID)
public record GearSync(int entity, List<ItemStack> stacks) implements CustomPacketPayload {
    public static final Type<GearSync> TYPE = new Type<>(ApocGear.id("gear"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GearSync> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GearSync::entity, ItemStack.OPTIONAL_LIST_STREAM_CODEC, GearSync::stacks, GearSync::new);

    @Override
    public Type<GearSync> type() {
        return TYPE;
    }

    private static GearSync of(LivingEntity wearer) {
        Gear gear = Gear.of(wearer);
        return new GearSync(wearer.getId(), IntStream.range(0, gear.getSlots()).mapToObj(gear::getStackInSlot).toList());
    }

    /** To {@code wearer}, if a player, and to every player near enough to see them. */
    static void send(LivingEntity wearer) {
        if (!(wearer.level() instanceof ServerLevel level)) return;
        GearSync sync = of(wearer);
        if (wearer instanceof ServerPlayer self) to(self, sync);
        for (ServerPlayer near : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(wearer.blockPosition()), false)) {
            if (near != wearer) to(near, sync);
        }
    }

    private static void to(ServerPlayer player, GearSync sync) {
        if (player.connection != null && player.connection.hasChannel(TYPE)) PacketDistributor.sendToPlayer(player, sync);
    }

    @SubscribeEvent
    static void tracking(PlayerEvent.StartTracking event) {
        Entity target = event.getTarget();
        if (target instanceof LivingEntity wearer && target.hasData(Gear.TYPE) && event.getEntity() instanceof ServerPlayer player) to(player, of(wearer));
    }

    @SubscribeEvent
    static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) to(player, of(player));
    }

    @SubscribeEvent
    static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) to(player, of(player));
    }

    @SubscribeEvent
    static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) to(player, of(player));
    }

    /** On the client, which {@code player} is: puts it on whoever it is about, if they are here. */
    public static void received(GearSync sync, Player player) {
        if (player.level().getEntity(sync.entity) instanceof LivingEntity wearer) Gear.of(wearer).load(sync.stacks);
    }
}
