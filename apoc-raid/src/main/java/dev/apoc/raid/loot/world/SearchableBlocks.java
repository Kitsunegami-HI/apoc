package dev.apoc.raid.loot.world;

import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Blocks the world put there that search as loot containers (#86, way C; {@link SearchableBlock}). Only where data
 * names them (in its dimensions, else the sortie's risk zone), never one a player placed, never an ender chest or a
 * shulker box. Right-clicked, such a block opens a search of its kind instead of whatever it does; its loot lives in the
 * chunk ({@link WorldContainers}), not in the block's own inventory, so hoppers and comparators never see it. Its own
 * loot table (a structure's chest) is cleared when its chunk loads, block entities not yet made included, and again
 * when it is first opened, so a hopper underneath cannot draw the vanilla loot out first.
 *
 * <p>As a fixture (decided item 29) it cannot be broken in survival, nor pushed by a piston; an explosion that breaks
 * blocks lets its loot out by {@code explosionDropChance}, and nothing rolls there again until the region resets: what
 * is left of a double chest keeps the emptied pile. A double chest is one container, twice as many rows (at most six),
 * kept on its left half; a player's chest set beside a world chest stays single, and so does the world chest. A
 * container data says is bigger ({@link SearchableBlock#parts}: a tall locker's top) opens from any of its blocks
 * (where the player may use its main block too), and keeps its loot on its main block, whose kind and marks it has.
 *
 * <p>Clients learn the data (which blocks may be containers, not where), so they know what to ask about
 * ({@code SearchHints}); its loot marks ({@link LootMarks}) are those of the first of its blocks that has any.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SearchableBlocks {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    /** On chunks: blocks players placed, and the loot of world containers opened there. */
    public static final Supplier<AttachmentType<WorldContainers>> DATA = ATTACHMENTS.register("world_containers",
            () -> AttachmentType.builder(WorldContainers::new).serialize(WorldContainers.SERIALIZER).build());

    public static final CodecJsonLoader<SearchableBlock> LOADER = new CodecJsonLoader<>("apoc_raid/searchable_block", SearchableBlock.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, SearchableBlock> entries) {
            List<SearchableBlock> sorted = entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList();
            loaded = sorted;
            matchers = sorted.stream().map(SearchableBlock.Matcher::of).toList();
        }
    };

    /** The loaded entries by file id, and read once per load. */
    private static volatile List<SearchableBlock> loaded = List.of();
    private static volatile List<SearchableBlock.Matcher> matchers = List.of();
    /** What the server said, on a client: which blocks may be containers there. */
    private static volatile List<SearchableBlock.Matcher> clientMatchers = List.of();

    /** The data's entries, as the server sends them to clients ({@code apoc_raid:searchable_blocks}): blocks and parts. */
    public record Sync(List<SearchableBlock> entries) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ApocRaid.id("searchable_blocks"));
        static final StreamCodec<ByteBuf, Sync> STREAM_CODEC = SearchableBlock.STREAM_CODEC.apply(ByteBufCodecs.list()).map(Sync::new, Sync::entries);

        @Override
        public Type<Sync> type() {
            return TYPE;
        }
    }

    private SearchableBlocks() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional()
                .playToClient(Sync.TYPE, Sync.STREAM_CODEC, (sync, context) ->
                        context.enqueueWork(() -> clientMatchers = sync.entries().stream().map(SearchableBlock.Matcher::of).toList())));
    }

    /** The data to the players who joined or whose server reloaded it, those whose client knows the payload. */
    @SubscribeEvent
    static void sync(OnDatapackSyncEvent event) {
        Sync sync = new Sync(loaded);
        event.getRelevantPlayers().forEach(player -> {
            if (player.connection != null && player.connection.hasChannel(Sync.TYPE)) PacketDistributor.sendToPlayer(player, sync);
        });
    }

    /**
     * On a client: whether data makes blocks like {@code state} containers or parts of them anywhere (where, and whose,
     * only the server knows).
     */
    public static boolean mayBeSearchable(BlockState state) {
        if (excluded(state)) return false;
        for (SearchableBlock.Matcher m : clientMatchers) if (m.matches(state) || m.part(state) != null) return true;
        return false;
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** Never searchable: one's own (ender chest), one carried away (shulker box), and raid's own containers. */
    private static boolean excluded(BlockState state) {
        Block block = state.getBlock();
        return block instanceof EnderChestBlock || block instanceof ShulkerBoxBlock || block instanceof SearchContainerBlock;
    }

    /**
     * On a client: the blocks of the container more than one block big ({@link SearchableBlock#parts}) that the block
     * {@code state} at {@code pos} is of, by the data the server sent and the same rule as the server's: its main block,
     * then its parts. Empty if it is of none such (where and whose it is only the server knows).
     */
    public static List<BlockPos> pairedOnClient(BlockGetter level, BlockPos pos, BlockState state) {
        Found found = resolve(clientMatchers, level, pos, state, at -> true, (m, at) -> true);
        if (found == null) return List.of();
        List<BlockPos> blocks = new ArrayList<>(List.of(found.main()));
        blocks.addAll(partsOf(clientMatchers, level, found, at -> true, (m, at) -> true));
        return blocks.size() > 1 ? blocks : List.of();
    }

    /** Whether data names {@code state} at {@code pos}, as a container or a part of one, players' or not. */
    private static boolean named(ServerLevel level, BlockPos pos, BlockState state) {
        if (excluded(state)) return false;
        for (SearchableBlock.Matcher m : matchers) {
            if ((m.matches(state) || m.part(state) != null) && m.appliesAt(level, pos)) return true;
        }
        return false;
    }

    /** Whether data makes {@code state} at {@code pos} the block that keeps a container's loot (not a part of one). */
    private static boolean holdsLoot(ServerLevel level, BlockPos pos, BlockState state) {
        return direct(matchers, pos, state, (m, at) -> m.appliesAt(level, at)) != null;
    }

    /** A world container's main block, and the rule that makes it one, which gives its kind. */
    private record Found(SearchableBlock.Matcher matcher, BlockPos main, BlockState mainState) {
        ResourceLocation kind() {
            return matcher.entry().type();
        }
    }

    /**
     * The container the block {@code state} at {@code pos} is of, where data maps it ({@code anywhere}: wherever it is):
     * itself, or for a part the main block it goes with. Null if none. Reads only loaded blocks.
     */
    private static @Nullable Found find(ServerLevel level, BlockPos pos, BlockState state, boolean anywhere) {
        return resolve(matchers, level, pos, state, level::isLoaded, anywhere ? (m, at) -> true : (m, at) -> m.appliesAt(level, at));
    }

    /** The first of {@code rules} that makes {@code state} at {@code pos} a container's main block ({@code applies} there); null if none. */
    private static @Nullable Found direct(List<SearchableBlock.Matcher> rules, BlockPos pos, BlockState state,
                                          BiPredicate<SearchableBlock.Matcher, BlockPos> applies) {
        if (excluded(state)) return null;
        for (SearchableBlock.Matcher m : rules) {
            if (m.matches(state) && applies.test(m, pos)) return new Found(m, pos.immutable(), state);
        }
        return null;
    }

    /**
     * The container the block {@code state} at {@code pos} is of by {@code rules}: itself if one makes it a main block,
     * else for a part ({@link SearchableBlock.PartMatcher#mainOf}) the main block it goes with, with the kind (and the
     * marks) that block has on its own, whatever rule named the part. Null if none. The server and the client both go by
     * this.
     */
    private static @Nullable Found resolve(List<SearchableBlock.Matcher> rules, BlockGetter level, BlockPos pos, BlockState state,
                                           Predicate<BlockPos> loaded, BiPredicate<SearchableBlock.Matcher, BlockPos> applies) {
        Found found = direct(rules, pos, state, applies);
        if (found != null || excluded(state)) return found;
        for (SearchableBlock.Matcher m : rules) {
            SearchableBlock.PartMatcher part = m.part(state);
            if (part == null || !applies.test(m, pos)) continue;
            BlockPos main = part.mainOf(level, pos, state, loaded);
            if (main == null) continue;
            found = direct(rules, main, level.getBlockState(main), applies);
            if (found != null) return found;
        }
        return null;
    }

    /** The parts beside {@code found}'s main block that go with it. */
    private static List<BlockPos> partsOf(List<SearchableBlock.Matcher> rules, BlockGetter level, Found found, Predicate<BlockPos> loaded,
                                          BiPredicate<SearchableBlock.Matcher, BlockPos> applies) {
        List<BlockPos> parts = new ArrayList<>();
        for (Direction side : Direction.values()) {
            BlockPos next = found.main().relative(side);
            if (!loaded.test(next)) continue;
            BlockState nextState = level.getBlockState(next);
            if (rules.stream().noneMatch(m -> m.part(nextState) != null)) continue;
            Found of = resolve(rules, level, next, nextState, loaded, applies);
            if (of != null && of.main().equals(found.main())) parts.add(next);
        }
        return parts;
    }

    /** Whether any data reaches {@code pos} at all. */
    private static boolean anyMappingAt(ServerLevel level, BlockPos pos) {
        for (SearchableBlock.Matcher m : matchers) if (m.appliesAt(level, pos)) return true;
        return false;
    }

    private static WorldContainers data(ServerLevel level, BlockPos pos) {
        return level.getChunkAt(pos).getData(DATA);
    }

    private static boolean placedByPlayer(ServerLevel level, BlockPos pos, BlockState state) {
        LevelChunk chunk = level.getChunkAt(pos);
        return chunk.hasData(DATA) && chunk.getData(DATA).placedByPlayer(pos, state);
    }

    /** The other half of a double chest, or null. */
    private static @Nullable BlockPos partner(BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
        return pos.relative(ChestBlock.getConnectedDirection(state));
    }

    /** Where a container's loot is kept: its own block, or a double chest's left half. */
    private static BlockPos keptAt(ServerLevel level, BlockPos pos, BlockState state) {
        BlockPos other = partner(pos, state);
        if (other == null || state.getValue(ChestBlock.TYPE) == ChestType.LEFT || !level.isLoaded(other)) return pos;
        BlockState otherState = level.getBlockState(other);
        return otherState.is(state.getBlock()) && otherState.getValue(ChestBlock.TYPE) == ChestType.LEFT ? other : pos;
    }

    /** Whether the block {@code state} at {@code pos} is the world's and data maps it (its double chest's other half aside). */
    private static boolean worldContainer(ServerLevel level, BlockPos pos, BlockState state) {
        return named(level, pos, state) && !placedByPlayer(level, pos, state);
    }

    /**
     * The kind the block {@code state} at {@code pos} searches as; empty if it does not (not in the data, a player placed
     * it, the other half of its double chest or its main block; a part without its main block).
     */
    public static Optional<ResourceLocation> kindAt(ServerLevel level, BlockPos pos, BlockState state) {
        Found found = find(level, pos, state, false);
        return found != null && searchable(level, pos, state, found) ? Optional.of(found.kind()) : Optional.empty();
    }

    /** Whether the container {@code found}, of which {@code state} at {@code pos} is a block, is the world's. */
    private static boolean searchable(ServerLevel level, BlockPos pos, BlockState state, Found found) {
        if (placedByPlayer(level, pos, state)) return false;
        if (!found.main().equals(pos) && placedByPlayer(level, found.main(), found.mainState())) return false;
        BlockPos other = partner(found.main(), found.mainState());
        return other == null || !level.isLoaded(other) || !placedByPlayer(level, other, level.getBlockState(other));
    }

    /**
     * The kind the block {@code state} at {@code pos} would search as wherever it stood and whoever put it there: data
     * makes such blocks containers (or it is part of one). For builders' tools ({@code /apoc_raid loot}, the creative
     * hint), not for searching.
     */
    public static Optional<ResourceLocation> kindAnywhere(ServerLevel level, BlockPos pos, BlockState state) {
        Found found = find(level, pos, state, true);
        return found == null ? Optional.empty() : Optional.of(found.kind());
    }

    /**
     * The blocks of the container the block {@code state} at {@code pos} is of, wherever it stands: the one that keeps its
     * loot first, then a double chest's other half and the parts. Empty if data makes no container of it.
     */
    public static List<BlockPos> blocksOf(ServerLevel level, BlockPos pos, BlockState state) {
        Found found = find(level, pos, state, true);
        if (found == null) return List.of();
        List<BlockPos> blocks = new ArrayList<>();
        BlockPos kept = keptAt(level, found.main(), found.mainState());
        blocks.add(kept);
        if (!kept.equals(found.main())) blocks.add(found.main());
        BlockPos other = partner(found.main(), found.mainState());
        if (other != null && !blocks.contains(other) && level.isLoaded(other) && level.getBlockState(other).is(found.mainState().getBlock())) blocks.add(other);
        for (BlockPos part : partsOf(matchers, level, found, level::isLoaded, (m, at) -> true)) if (!blocks.contains(part)) blocks.add(part);
        return blocks;
    }

    /** What the container the block {@code state} at {@code pos} is of is marked with: the first of its blocks that is. */
    public static LootMarks marksAt(ServerLevel level, BlockPos pos, BlockState state) {
        return LootMarks.first(level, blocksOf(level, pos, state));
    }

    /**
     * Whether {@code player} has nothing left to search in the world container the block {@code state} at {@code pos} is
     * of: it was rolled in this epoch of its region and they see into every slot. False if it is none.
     */
    public static boolean searchedBy(Player player, ServerLevel level, BlockPos pos, BlockState state) {
        Found found = find(level, pos, state, false);
        if (found == null) return false;
        BlockPos at = keptAt(level, found.main(), found.mainState());
        LevelChunk chunk = level.getChunkAt(at);
        if (!chunk.hasData(DATA)) return false;
        WorldContainers.Pile pile = chunk.getData(DATA).pile(at, level.getBlockState(at));
        return pile != null && pile.searchedBy(player, found.kind(), Regions.forLoot(level, at));
    }

    /**
     * Whether {@code player} may open the world container the block {@code state} at {@code pos} is of: it searches, and
     * where its loot is kept is a place they may use as well (world border, spawn protection), not only the block they
     * used.
     */
    public static boolean mayOpen(Player player, ServerLevel level, BlockPos pos, BlockState state) {
        Found found = find(level, pos, state, false);
        return found != null && searchable(level, pos, state, found) && mayUse(player, level, pos, found);
    }

    private static boolean mayUse(Player player, ServerLevel level, BlockPos pos, Found found) {
        if (found.main().equals(pos)) return true;
        return level.mayInteract(player, found.main()) && level.mayInteract(player, keptAt(level, found.main(), found.mainState()));
    }

    /**
     * Opens the world container at {@code pos} for {@code player}: clears its own loot table, rolls if it must (as a loot
     * container does), opens the search, and lifts a chest's lid or opens a barrel. False if it is not one, or they may
     * not use where its loot is ({@link #mayOpen}).
     */
    public static boolean open(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        Found found = find(level, pos, state, false);
        if (found == null || !searchable(level, pos, state, found) || !mayUse(player, level, pos, found)) return false;
        WorldContainer target = prepare(player, level, pos, state, found);
        boolean first = target.search().searchers().isEmpty();
        SearchMenu.open(player, target, ContainerType.name(found.kind()));
        if (first && !target.search().searchers().isEmpty()) lid(level, target.position(), true);
        return true;
    }

    static @Nullable WorldContainer prepareForFollower(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(pos);
        Found found = find(level, pos, state, false);
        return found != null && mayOpen(player, level, pos, state) ? prepare(player, level, pos, state, found) : null;
    }

    private static WorldContainer prepare(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state, Found found) {
        BlockPos at = keptAt(level, found.main(), found.mainState());
        BlockState atState = level.getBlockState(at);
        clearOwnLoot(level.getBlockEntity(at));
        BlockPos other = partner(at, atState);
        if (other != null) clearOwnLoot(level.getBlockEntity(other));
        LevelChunk chunk = level.getChunkAt(at);
        WorldContainers.Pile pile = chunk.getData(DATA).pileFor(at, atState);
        pile.prepare(level, at, found.kind(), other != null ? 2 : 1, Regions.forLoot(level, at), player, marksAt(level, pos, state));
        chunk.setUnsaved(true);
        return new WorldContainer(level, at, atState.getBlock(), pile.search());
    }

    private static void clearOwnLoot(@Nullable BlockEntity entity) {
        if (entity instanceof RandomizableContainer container && container.getLootTable() != null) {
            container.setLootTable(null);
            entity.setChanged();
        }
    }

    /** A chest's lid up or down (its block event 1), a barrel open or shut, with their sounds. */
    static void lid(ServerLevel level, BlockPos pos, boolean open) {
        BlockState state = level.getBlockState(pos);
        float pitch = level.random.nextFloat() * 0.1f + 0.9f;
        if (state.getBlock() instanceof ChestBlock) {
            level.blockEvent(pos, state.getBlock(), 1, open ? 1 : 0);
            level.playSound(null, pos, open ? SoundEvents.CHEST_OPEN : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5f, pitch);
        } else if (state.hasProperty(BlockStateProperties.OPEN)) {
            level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, open), Block.UPDATE_ALL);
            level.playSound(null, pos, open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.5f, pitch);
        }
    }

    /**
     * The loot of the block {@code state} at {@code pos}, which is going: what {@code drops} lets out comes out, the pile
     * is emptied (screens open on it see nothing), and it stays rolled for this epoch. If the half that kept a double
     * chest's loot goes and the other half stays ({@code goes} says which go), that half keeps an empty pile.
     */
    private static void lose(ServerLevel level, BlockPos pos, BlockState state, Drops drops, Predicate<BlockPos> goes) {
        BlockPos at = keptAt(level, pos, state);
        LevelChunk chunk = level.getChunkAt(at);
        if (!chunk.hasData(DATA)) return;
        WorldContainers.Pile pile = chunk.getData(DATA).pile(at, level.getBlockState(at));
        if (pile == null) return;
        SearchState search = pile.search();
        for (int i = 0; i < search.size(); i++) {
            ItemStack stack = search.item(i);
            if (!stack.isEmpty() && drops.test(search, i)) Block.popResource(level, at, stack.copy());
        }
        search.clear();
        chunk.setUnsaved(true);
        BlockPos other = partner(pos, state);
        if (at.equals(pos) && other != null && !goes.test(other)) {
            BlockState otherState = level.getBlockState(other);
            if (otherState.is(state.getBlock())) {
                level.getChunkAt(other).getData(DATA).leaveEmpty(other, otherState, pile);
                level.getChunkAt(other).setUnsaved(true);
            }
        }
    }

    /** Which slots of a lost pile come out. */
    private interface Drops {
        boolean test(SearchState search, int slot);
    }

    /**
     * After protection: a world container opens the search instead of its own use, for either hand (once, on the main
     * hand). Not where something already said no to the block's use, nor when sneaking with what does not bypass it.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level) || player.isSpectator()) return;
        if (event.getUseBlock().isFalse()) return;
        BlockPos pos = event.getPos();
        if (player.isSecondaryUseActive() && !(player.getMainHandItem().doesSneakBypassUse(level, pos, player)
                && player.getOffhandItem().doesSneakBypassUse(level, pos, player))) return;
        BlockState state = level.getBlockState(pos);
        if (!mayOpen(player, level, pos, state)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() == InteractionHand.MAIN_HAND) open(player, level, pos, state);
    }

    /**
     * The client does not know the block searches: where the block's own use would have passed, it goes on to use the
     * item in hand. While a world container's search is open that is refused, and the screen sent again.
     */
    @SubscribeEvent
    static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && player.containerMenu instanceof SearchMenu menu
                && menu.target() instanceof WorldContainer) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            menu.sendAllDataToRemote();
        }
    }

    /**
     * Last, once nothing else said no: survival cannot break a world container (whoever placed its double chest's other
     * half). An admin breaking one lets out what was searched, as a loot container does.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        BlockState state = event.getState();
        if (!worldContainer(level, pos, state)) return;
        if (!event.getPlayer().getAbilities().instabuild) {
            event.setCanceled(true);
            return;
        }
        // A part going leaves the loot with its main block.
        if (holdsLoot(level, pos, state)) lose(level, pos, state, SearchState::revealed, pos::equals);
    }

    /**
     * Last, once protection had its say: an explosion that breaks blocks lets each stack of a world container's loot out
     * by {@code explosionDropChance}. One that keeps them (a creeper with mobGriefing off) or only sets them off (a wind
     * charge) changes nothing.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Explosion.BlockInteraction interaction = event.getExplosion().getBlockInteraction();
        if (interaction != Explosion.BlockInteraction.DESTROY && interaction != Explosion.BlockInteraction.DESTROY_WITH_DECAY) return;
        if (matchers.isEmpty()) return;
        double chance = RaidConfig.explosionDropChance();
        RandomSource random = level.random;
        Set<BlockPos> blown = new HashSet<>(event.getAffectedBlocks());
        for (BlockPos pos : event.getAffectedBlocks()) {
            BlockState state = level.getBlockState(pos);
            if (!worldContainer(level, pos, state) || !holdsLoot(level, pos, state)) continue;
            lose(level, pos, state, (search, slot) -> random.nextDouble() < chance, blown::contains);
        }
    }

    /** Pistons do not move world containers or their parts, nor players' blocks data maps (that would lose whose they are). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPiston(PistonEvent.Pre event) {
        if (matchers.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        PistonStructureResolver structure = event.getStructureHelper();
        if (structure == null || !structure.resolve()) return;
        for (List<BlockPos> moved : List.of(structure.getToPush(), structure.getToDestroy())) {
            for (BlockPos pos : moved) {
                if (named(level, pos, level.getBlockState(pos))) {
                    event.setCanceled(true);
                    return;
                }
            }
        }
    }

    /**
     * Last, once the placing stands: a player's block is theirs, never searchable whatever data says now or later (any
     * block with a block entity, and any block data maps, where data reaches). A player's chest set beside a world chest
     * does not join it: both stay single. Nothing is kept while no data maps anything.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (matchers.isEmpty() || !(event.getEntity() instanceof Player) || !(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!anyMappingAt(level, pos) || !state.hasBlockEntity() && !named(level, pos, state)) return;
        LevelChunk chunk = level.getChunkAt(pos);
        chunk.getData(DATA).markPlaced(pos, state);
        chunk.setUnsaved(true);
        BlockPos other = partner(pos, state);
        if (other != null) {
            BlockState otherState = level.getBlockState(other);
            if (otherState.is(state.getBlock()) && worldContainer(level, other, otherState)) {
                level.setBlock(pos, state.setValue(ChestBlock.TYPE, ChestType.SINGLE), Block.UPDATE_ALL);
                level.setBlock(other, otherState.setValue(ChestBlock.TYPE, ChestType.SINGLE), Block.UPDATE_ALL);
            }
        }
    }

    /** A block changed: what was kept for the block that was there goes (broken, burnt, blown up, set by a command). */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    static void onChange(BlockEvent.NeighborNotifyEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        if (!level.isLoaded(pos)) return;
        LevelChunk chunk = level.getChunkAt(pos);
        if (chunk.hasData(DATA) && chunk.getData(DATA).dropStale(pos, event.getState())) chunk.setUnsaved(true);
    }

    /** The block at {@code pos} is the world's again, whoever placed one there: its building has been put back. */
    public static void backInPlace(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkAt(pos);
        if (chunk.hasData(DATA) && chunk.getData(DATA).dropPlaced(pos, level.getBlockState(pos))) chunk.setUnsaved(true);
    }

    /**
     * A chunk coming in: its world containers lose their own loot tables, so nothing draws vanilla loot out of them
     * before they are opened. Read off the chunk alone (the level may not have it yet), block entities not yet made too.
     */
    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) clearLootTables(level, event.getChunk());
    }

    /**
     * Clears the loot tables of the world containers in {@code chunk}: on its block entities, and in the saved data of
     * those not made yet (a chunk saved before it was finished). Public for the GameTests. A mapping added by
     * {@code /reload} reaches chunks loaded from then on; those already loaded are cleared when first opened.
     */
    public static void clearLootTables(ServerLevel level, ChunkAccess chunk) {
        if (matchers.isEmpty()) return;
        WorldContainers data = chunk.getExistingDataOrNull(DATA.get());
        for (BlockPos pos : chunk.getBlockEntitiesPos()) {
            BlockState state = chunk.getBlockState(pos);
            if (!named(level, pos, state) || data != null && data.placedByPlayer(pos, state)) continue;
            BlockEntity entity = chunk instanceof LevelChunk levelChunk ? levelChunk.getBlockEntities().get(pos) : chunk.getBlockEntity(pos);
            if (entity != null) {
                if (entity instanceof RandomizableContainer container && container.getLootTable() != null) {
                    container.setLootTable(null);
                    chunk.setUnsaved(true);
                }
            } else {
                CompoundTag saved = chunk.getBlockEntityNbt(pos);
                if (saved != null && (saved.contains("LootTable") || saved.contains("LootTableSeed"))) {
                    saved.remove("LootTable");
                    saved.remove("LootTableSeed");
                    chunk.setUnsaved(true);
                }
            }
        }
    }
}
