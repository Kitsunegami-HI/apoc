package dev.apoc.trade.net;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.point.PlayerSlots;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.shelf.ShelfMenu;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * The trade screens on the wire. The client says only what the player chose: which offer and how many
 * ({@link Buy}), which of the player's slots to recycle or sell ({@link Recycle}), which commission ({@link Commission}), which research ({@link Research}), which service to
 * what ({@link Serve}); the server checks it against the menu that is open and does it atomically. The server sends the menu's view when it changes ({@link View})
 * and how an action went ({@link Notice}), and tells why a recipe is locked ({@link Locked},
 * {@link LockedRecipes}), or that nobody can make it ({@link Hidden}).
 */
public final class TradePayloads {
    /** The largest view the client accepts. */
    static final int MAX_VIEW_BYTES = 1 << 21;

    private TradePayloads() {}

    /** Buy {@code count} of the offer under {@code key} from the shelf menu {@code containerId}, drawn from data {@code generation}. */
    public record Buy(int containerId, int generation, String key, int count) implements CustomPacketPayload {
        public static final Type<Buy> TYPE = new Type<>(ApocTrade.id("buy"));
        public static final StreamCodec<FriendlyByteBuf, Buy> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.containerId);
                    buf.writeVarInt(p.generation);
                    buf.writeUtf(p.key, 256);
                    buf.writeVarInt(p.count);
                },
                buf -> new Buy(buf.readVarInt(), buf.readVarInt(), buf.readUtf(256), buf.readVarInt()));

        @Override
        public Type<Buy> type() {
            return TYPE;
        }
    }

    /**
     * Sell what the player's slots {@code slots} hold ({@link PlayerSlots}) to the recycler or merchant menu {@code containerId},
     * if it fetches {@code expected}.
     */
    public record Recycle(int containerId, List<Integer> slots, long expected) implements CustomPacketPayload {
        public static final Type<Recycle> TYPE = new Type<>(ApocTrade.id("recycle"));
        public static final StreamCodec<FriendlyByteBuf, Recycle> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.containerId);
                    buf.writeVarInt(p.slots.size());
                    for (int s : p.slots) buf.writeVarInt(s);
                    buf.writeVarLong(p.expected);
                },
                buf -> {
                    int id = buf.readVarInt();
                    int n = buf.readVarInt();
                    if (n < 0 || n > PlayerSlots.COUNT) throw new IllegalArgumentException("too many slots: " + n);
                    List<Integer> slots = new ArrayList<>(n);
                    for (int i = 0; i < n; i++) slots.add(buf.readVarInt());
                    return new Recycle(id, slots, buf.readVarLong());
                });

        @Override
        public Type<Recycle> type() {
            return TYPE;
        }
    }

    /** The view of menu {@code containerId}, encoded with the menu's codec, and the server's clock when it was sent. */
    public record View(int containerId, long serverTime, byte[] data) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(ApocTrade.id("view"));
        public static final StreamCodec<FriendlyByteBuf, View> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.containerId);
                    buf.writeLong(p.serverTime);
                    buf.writeByteArray(p.data);
                },
                buf -> new View(buf.readVarInt(), buf.readLong(), buf.readByteArray(MAX_VIEW_BYTES)));

        @Override
        public Type<View> type() {
            return TYPE;
        }
    }

    /** Take on the commission {@code id}, hand in what there is for it, or give it up, at the shelf menu {@code containerId}. */
    public record Commission(int containerId, ResourceLocation id, boolean giveUp) implements CustomPacketPayload {
        public static final Type<Commission> TYPE = new Type<>(ApocTrade.id("commission"));
        public static final StreamCodec<FriendlyByteBuf, Commission> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.containerId);
                    buf.writeResourceLocation(p.id);
                    buf.writeBoolean(p.giveUp);
                },
                buf -> new Commission(buf.readVarInt(), buf.readResourceLocation(), buf.readBoolean()));

        @Override
        public Type<Commission> type() {
            return TYPE;
        }
    }

    /** Have the unlock {@code id} researched at the shelf menu {@code containerId}. */
    public record Research(int containerId, ResourceLocation id) implements CustomPacketPayload {
        public static final Type<Research> TYPE = new Type<>(ApocTrade.id("research"));
        public static final StreamCodec<FriendlyByteBuf, Research> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.containerId);
                    buf.writeResourceLocation(p.id);
                },
                buf -> new Research(buf.readVarInt(), buf.readResourceLocation()));

        @Override
        public Type<Research> type() {
            return TYPE;
        }
    }

    /** Have {@code service} done to what inventory slot {@code slot} holds, at the merchant menu {@code containerId}, if it costs {@code expected}. */
    public record Serve(int containerId, String service, int slot, long expected) implements CustomPacketPayload {
        public static final Type<Serve> TYPE = new Type<>(ApocTrade.id("serve"));
        public static final StreamCodec<FriendlyByteBuf, Serve> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Serve::containerId,
                ByteBufCodecs.STRING_UTF8, Serve::service,
                ByteBufCodecs.VAR_INT, Serve::slot,
                ByteBufCodecs.VAR_LONG, Serve::expected,
                Serve::new);

        @Override
        public Type<Serve> type() {
            return TYPE;
        }
    }

    /** Why the recipe in the crafting grid of menu {@code containerId} gives nothing; no lines: it is not locked. */
    public record Locked(int containerId, List<Component> why) implements CustomPacketPayload {
        public static final Type<Locked> TYPE = new Type<>(ApocTrade.id("locked"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Locked> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Locked::containerId,
                ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list()), Locked::why,
                Locked::new);

        @Override
        public Type<Locked> type() {
            return TYPE;
        }
    }

    /** Why recipes the bench {@code containerId} shows cannot be made there, of those that cannot. */
    public record LockedRecipes(int containerId, Map<ResourceLocation, List<Component>> why) implements CustomPacketPayload {
        public static final Type<LockedRecipes> TYPE = new Type<>(ApocTrade.id("locked_recipes"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LockedRecipes> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, LockedRecipes::containerId,
                ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list())), LockedRecipes::why,
                LockedRecipes::new);

        @Override
        public Type<LockedRecipes> type() {
            return TYPE;
        }
    }

    /** The recipes nobody can make, sent before the recipes are. */
    public record Hidden(List<ResourceLocation> recipes) implements CustomPacketPayload {
        public static final Type<Hidden> TYPE = new Type<>(ApocTrade.id("hidden"));
        public static final StreamCodec<FriendlyByteBuf, Hidden> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), Hidden::recipes, Hidden::new);

        @Override
        public Type<Hidden> type() {
            return TYPE;
        }
    }

    /** How the last action at menu {@code containerId} went, to show on its screen. */
    public record Notice(int containerId, boolean success, Component text) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = new Type<>(ApocTrade.id("notice"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Notice> STREAM_CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.containerId);
                    buf.writeBoolean(p.success);
                    ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.text);
                },
                buf -> new Notice(buf.readVarInt(), buf.readBoolean(), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf)));

        @Override
        public Type<Notice> type() {
            return TYPE;
        }
    }

    /** Sends menu {@code menu}'s view, if the player's connection takes trade payloads (GameTests' fake players do not). */
    public static void sendView(ServerPlayer player, PointMenu<?> menu, byte[] data) {
        if (player.connection != null && player.connection.hasChannel(View.TYPE)) {
            PacketDistributor.sendToPlayer(player, new View(menu.containerId, TradeClock.millis(), data));
        }
    }

    public static void notice(ServerPlayer player, PointMenu<?> menu, boolean success, Component text) {
        if (player.connection != null && player.connection.hasChannel(Notice.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Notice(menu.containerId, success, text));
        }
    }

    public static void locked(ServerPlayer player, AbstractContainerMenu menu, List<Component> why) {
        if (player.connection != null && player.connection.hasChannel(Locked.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Locked(menu.containerId, why));
        }
    }

    public static void lockedRecipes(ServerPlayer player, AbstractContainerMenu menu, Map<ResourceLocation, List<Component>> why) {
        if (player.connection != null && player.connection.hasChannel(LockedRecipes.TYPE)) {
            PacketDistributor.sendToPlayer(player, new LockedRecipes(menu.containerId, why));
        }
    }

    public static void hidden(ServerPlayer player, List<ResourceLocation> recipes) {
        if (player.connection != null && player.connection.hasChannel(Hidden.TYPE)) PacketDistributor.sendToPlayer(player, new Hidden(recipes));
    }

    /** The server tick each player last acted at (weak: a player who leaves is forgotten). */
    private static final Map<ServerPlayer, Integer> LAST_ACTION = new WeakHashMap<>();

    /**
     * Whether {@code player} may act now: one trade action per player per tick, the rest ignored. Each action posts a
     * {@code PlayerActionEvent}, a purchase snapshots the inventory, and each answers with a notice, so a client sending
     * a flood of them gets no more done than one a tick.
     */
    public static boolean allow(ServerPlayer player) {
        int tick = player.server.getTickCount();
        Integer last = LAST_ACTION.put(player, tick);
        return last == null || last != tick;
    }

    /** A purchase from the network: at most one action a tick, then {@link #handle(ServerPlayer, Buy)}. */
    public static void receive(ServerPlayer player, Buy p) {
        if (allow(player)) handle(player, p);
    }

    /** A sale from the network: at most one action a tick, then {@link #handle(ServerPlayer, Recycle)}. */
    public static void receive(ServerPlayer player, Recycle p) {
        if (allow(player)) handle(player, p);
    }

    /** A commission taken on, handed in or given up: at most one action a tick, at the shelf menu the player has open. */
    public static void receive(ServerPlayer player, Commission p) {
        if (allow(player) && player.containerMenu instanceof ShelfMenu menu && menu.containerId == p.containerId() && menu.stillValid(player)) {
            menu.commission(p.id(), p.giveUp());
        }
    }

    /** A research begun: at most one action a tick, at the shelf menu the player has open. */
    public static void receive(ServerPlayer player, Research p) {
        if (allow(player) && player.containerMenu instanceof ShelfMenu menu && menu.containerId == p.containerId() && menu.stillValid(player)) {
            menu.research(p.id());
        }
    }

    /** A service: at most one action a tick, at the merchant menu the player has open. */
    public static void receive(ServerPlayer player, Serve p) {
        if (allow(player) && player.containerMenu instanceof ShelfMenu menu && menu.containerId == p.containerId() && menu.stillValid(player)) {
            menu.serve(p.service(), p.slot(), p.expected());
        }
    }

    /** Handles a purchase on the server thread: only for the shelf menu the player has open, while it is still valid. */
    public static void handle(ServerPlayer player, Buy p) {
        if (player.containerMenu instanceof ShelfMenu menu && menu.containerId == p.containerId() && menu.stillValid(player)) {
            menu.buy(p.generation(), p.key(), p.count());
        }
    }

    /** Handles a sale on the server thread: only for the recycler or merchant menu the player has open, while it is still valid. */
    public static void handle(ServerPlayer player, Recycle p) {
        if (player.containerMenu instanceof RecyclerMenu menu && menu.containerId == p.containerId() && menu.stillValid(player)) {
            menu.recycle(p.slots(), p.expected());
        }
        if (player.containerMenu instanceof ShelfMenu menu && menu.containerId == p.containerId() && menu.stillValid(player)) {
            menu.sell(p.slots(), p.expected());
        }
    }

    /** Registers the payloads. The client handlers reach the client classes inside lambdas, so a server never loads them. */
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("11");
        r.playToServer(Buy.TYPE, Buy.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> receive((ServerPlayer) ctx.player(), p)));
        r.playToServer(Recycle.TYPE, Recycle.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> receive((ServerPlayer) ctx.player(), p)));
        r.playToServer(Commission.TYPE, Commission.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> receive((ServerPlayer) ctx.player(), p)));
        r.playToServer(Research.TYPE, Research.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> receive((ServerPlayer) ctx.player(), p)));
        r.playToServer(Serve.TYPE, Serve.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> receive((ServerPlayer) ctx.player(), p)));
        r.playToClient(View.TYPE, View.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.TradeClient.receive(p)));
        r.playToClient(Notice.TYPE, Notice.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.TradeClient.receive(p)));
        r.playToClient(Locked.TYPE, Locked.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.LockedRecipe.receive(p)));
        r.playToClient(LockedRecipes.TYPE, LockedRecipes.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.LockedRecipe.receive(p)));
        r.playToClient(Hidden.TYPE, Hidden.STREAM_CODEC, (p, ctx) -> ctx.enqueueWork(() -> dev.apoc.trade.client.HiddenRecipes.receive(p)));
    }
}
