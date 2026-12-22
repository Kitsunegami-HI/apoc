package dev.apoc.raid.search;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.loot.world.SearchableBlocks;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * What a player is told of the thing under the crosshair (design doc, raid: the crosshair hint): whether they may search it,
 * what it is called, whether they have searched it all; to a creative player, also a container's loot marks. The server
 * knows: what data makes searchable, where (the risk zone), whose it is, how far it has been searched. The client asks
 * once when the crosshair comes onto something that may be searchable ({@link Ask}), and draws the answer
 * ({@link Answer}); nothing is sent while it stays. A player asking more than {@link #ASKS_PER_TICK} times in a tick is
 * not answered, and answering reads only loaded chunks.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SearchHints {
    /** How much farther than they can reach a player may ask about. */
    private static final double SLACK = 2;

    /** What it is to the player. */
    public enum State {
        /** Nothing they may search: nothing is shown. */
        NONE,
        /** Theirs to search. */
        SEARCH,
        /** Searched: there is nothing left they cannot see in it. */
        SEARCHED,
        /** For creative players only: a container data makes searchable, but not here (out of the risk zone, a player's). */
        ELSEWHERE,
        /** Shut, and all there is to it: nothing in it needs searching. */
        OPEN
    }

    /**
     * What to show.
     *
     * @param name  what it is called, as its search screen is
     * @param marks a container's loot marks, for creative players
     */
    public record Hint(State state, Optional<Component> name, Optional<Component> marks) {
        public static final Hint NONE = new Hint(State.NONE, Optional.empty(), Optional.empty());

        static final StreamCodec<RegistryFriendlyByteBuf, Hint> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.idMapper(i -> State.values()[i], State::ordinal), Hint::state,
                ComponentSerialization.OPTIONAL_STREAM_CODEC, Hint::name,
                ComponentSerialization.OPTIONAL_STREAM_CODEC, Hint::marks,
                Hint::new);
    }

    /** What is looked at: a block, or an entity by its id. */
    public record Target(@Nullable BlockPos block, int entity) {
        static final StreamCodec<ByteBuf, Target> STREAM_CODEC = StreamCodec.of((buf, target) -> {
            buf.writeBoolean(target.block != null);
            if (target.block != null) BlockPos.STREAM_CODEC.encode(buf, target.block);
            else ByteBufCodecs.VAR_INT.encode(buf, target.entity);
        }, buf -> buf.readBoolean() ? block(BlockPos.STREAM_CODEC.decode(buf)) : entity(ByteBufCodecs.VAR_INT.decode(buf)));

        public static Target block(BlockPos pos) {
            return new Target(pos.immutable(), -1);
        }

        public static Target entity(int id) {
            return new Target(null, id);
        }
    }

    /** The client asks about {@code target} ({@code apoc_raid:search_hint_ask}). */
    public record Ask(Target target) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ApocRaid.id("search_hint_ask"));
        static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = Target.STREAM_CODEC.map(Ask::new, Ask::target);

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    /** The server's answer about {@code target} ({@code apoc_raid:search_hint}). */
    public record Answer(Target target, Hint hint) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(ApocRaid.id("search_hint"));
        static final StreamCodec<RegistryFriendlyByteBuf, Answer> STREAM_CODEC = StreamCodec.composite(
                Target.STREAM_CODEC.cast(), Answer::target, Hint.STREAM_CODEC, Answer::hint, Answer::new);

        @Override
        public Type<Answer> type() {
            return TYPE;
        }
    }

    /** What the client does with an answer; set by the client. */
    public static Consumer<Answer> clientHandler = answer -> {};

    private SearchHints() {}

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToServer(Ask.TYPE, Ask.STREAM_CODEC, SearchHints::ask)
                .playToClient(Answer.TYPE, Answer.STREAM_CODEC, (answer, context) -> context.enqueueWork(() -> clientHandler.accept(answer))));
    }

    /** The most questions a player may ask in a server tick; the rest are dropped unanswered. */
    public static final int ASKS_PER_TICK = 4;
    /** By player: the tick they last asked in, and how many times then. */
    private static final Map<UUID, long[]> ASKED = new ConcurrentHashMap<>();

    /**
     * Whether {@code player} may ask once more this tick (counting it): at most {@link #ASKS_PER_TICK}. Asked on the
     * network thread, before any work is queued. Public for the GameTests.
     */
    public static boolean mayAsk(Player player) {
        if (player.getServer() == null) return false;
        long tick = player.getServer().getTickCount();
        long[] asked = ASKED.computeIfAbsent(player.getUUID(), id -> new long[] {tick, 0});
        synchronized (asked) {
            if (asked[0] != tick) {
                asked[0] = tick;
                asked[1] = 0;
            }
            return ++asked[1] <= ASKS_PER_TICK;
        }
    }

    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ASKED.remove(event.getEntity().getUUID());
    }

    private static void ask(Ask ask, IPayloadContext context) {
        if (!mayAsk(context.player())) return;
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            Target target = ask.target();
            Hint hint = target.block() != null ? at(player, target.block()) : of(player, player.serverLevel().getEntity(target.entity()));
            PacketDistributor.sendToPlayer(player, new Answer(target, hint));
        });
    }

    /** What {@code player} is told of the block at {@code pos}. */
    public static Hint at(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (player.isSpectator() || !level.isLoaded(pos) || !player.canInteractWithBlock(pos, SLACK)) return Hint.NONE;
        BlockState state = level.getBlockState(pos);
        boolean creative = player.isCreative();
        if (state.getBlock() instanceof SearchContainerBlock block) {
            // Nothing beyond loaded chunks is read. A crate left without its partners is none: it goes when used.
            if (!block.reach(pos, state).stream().allMatch(level::isLoaded)) return Hint.NONE;
            LootContainerBlockEntity container = block.container(level, pos, state);
            if (container == null || !level.mayInteract(player, container.getBlockPos())) return Hint.NONE;
            BlockPos at = container.getBlockPos();
            State searched = container.searchedBy(player, RegionQuery.get().at(level, at)) ? State.SEARCHED : State.SEARCH;
            return new Hint(searched, Optional.of(ContainerType.name(container.type())),
                    creative ? Optional.of(container.marks().describe(level, at)) : Optional.empty());
        }
        // As a use would: only what this player may open here (SearchableBlocks reads loaded chunks only).
        Optional<ResourceLocation> here = SearchableBlocks.mayOpen(player, level, pos, state) ? SearchableBlocks.kindAt(level, pos, state) : Optional.empty();
        Optional<ResourceLocation> kind = here.isPresent() ? here : creative ? SearchableBlocks.kindAnywhere(level, pos, state) : Optional.empty();
        if (kind.isEmpty()) return Hint.NONE;
        State searched = here.isEmpty() ? State.ELSEWHERE : SearchableBlocks.searchedBy(player, level, pos, state) ? State.SEARCHED : State.SEARCH;
        Optional<Component> marks = Optional.empty();
        if (creative) {
            List<BlockPos> blocks = SearchableBlocks.blocksOf(level, pos, state);
            marks = Optional.of(LootMarks.first(level, blocks).describe(level, blocks.isEmpty() ? pos : blocks.getFirst()));
        }
        return new Hint(searched, Optional.of(ContainerType.name(kind.get())), marks);
    }

    /** What {@code player} is told of {@code entity}: a corpse (or a piece of one) or a supply crate they may open now. */
    public static Hint of(ServerPlayer player, @Nullable Entity entity) {
        if (entity instanceof PartEntity<?> part) entity = part.getParent();
        if (player.isSpectator() || !(entity instanceof SearchableEntity lying) || !entity.isAlive() || entity.level() != player.level()
                || !player.canInteractWithEntity(entity, SLACK)) return Hint.NONE;
        Component title = lying.searchTitle(player);
        if (title == null) return Hint.NONE;
        return new Hint(lying.hint(player), Optional.of(title), Optional.empty());
    }
}
