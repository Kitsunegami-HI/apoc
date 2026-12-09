package dev.apoc.raid.loot.world;

import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Blocks the world put there that search as loot containers (#86, way C; {@link SearchableBlock}). Only where data
 * names them, in the dimensions it names (else the risk dimensions), never one a player placed, never an ender chest
 * or a shulker box. Right-clicked, such a block opens a search of its kind instead of whatever it does; its loot lives
 * in the chunk ({@link WorldContainers}), not in the block's own inventory, so hoppers and comparators never see it.
 * Its own loot table (a structure's chest) is cleared when its chunk loads, and again when it is first opened, so a
 * hopper underneath cannot draw the vanilla loot out first. As a fixture (decided item 29) it cannot be broken in
 * survival; an explosion lets its loot out by {@code explosionDropChance}. A double chest is one container, twice as
 * many rows (at most six), kept on its left half.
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
            matchers = entries.entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .map(e -> SearchableBlock.Matcher.of(e.getValue())).toList();
        }
    };

    /** The loaded entries by file id, read once per load. */
    private static volatile List<SearchableBlock.Matcher> matchers = List.of();

    private SearchableBlocks() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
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

    /** The kind data gives {@code state} in {@code level}, players or not. */
    private static Optional<ResourceLocation> mapped(ServerLevel level, BlockState state) {
        if (excluded(state)) return Optional.empty();
        List<ResourceLocation> risk = RaidConfig.riskDimensions();
        for (SearchableBlock.Matcher m : matchers) {
            if (m.appliesIn(level.dimension(), risk) && m.matches(state)) return Optional.of(m.entry().type());
        }
        return Optional.empty();
    }

    private static WorldContainers data(LevelChunk chunk) {
        return chunk.getData(DATA);
    }

    /** The other half of a double chest, or null. */
    private static @Nullable BlockPos partner(BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
        return pos.relative(ChestBlock.getConnectedDirection(state));
    }

    /** Where a container's loot is kept: its own block, or a double chest's left half. */
    private static BlockPos keptAt(ServerLevel level, BlockPos pos, BlockState state) {
        BlockPos other = partner(pos, state);
        if (other == null || state.getValue(ChestBlock.TYPE) == ChestType.LEFT) return pos;
        BlockState otherState = level.getBlockState(other);
        return otherState.is(state.getBlock()) && otherState.getValue(ChestBlock.TYPE) == ChestType.LEFT ? other : pos;
    }

    /**
     * The kind the block {@code state} at {@code pos} searches as; empty if it does not (not in the data, a player placed
     * it, or the other half of its double chest).
     */
    public static Optional<ResourceLocation> kindAt(ServerLevel level, BlockPos pos, BlockState state) {
        Optional<ResourceLocation> kind = mapped(level, state);
        if (kind.isEmpty() || data(level.getChunkAt(pos)).placedByPlayer(pos, state)) return Optional.empty();
        BlockPos other = partner(pos, state);
        if (other != null && level.isLoaded(other)) {
            BlockState otherState = level.getBlockState(other);
            if (data(level.getChunkAt(other)).placedByPlayer(other, otherState)) return Optional.empty();
        }
        return kind;
    }

    /**
     * Opens the world container at {@code pos} for {@code player}: clears its own loot table, rolls if it must (as a loot
     * container does), opens the search, and lifts a chest's lid or opens a barrel. False if it is not one.
     */
    public static boolean open(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        Optional<ResourceLocation> kind = kindAt(level, pos, state);
        if (kind.isEmpty()) return false;
        BlockPos at = keptAt(level, pos, state);
        BlockState atState = level.getBlockState(at);
        clearOwnLoot(level.getBlockEntity(at));
        BlockPos other = partner(at, atState);
        if (other != null) clearOwnLoot(level.getBlockEntity(other));
        LevelChunk chunk = level.getChunkAt(at);
        WorldContainers.Pile pile = data(chunk).pileFor(at, atState);
        pile.prepare(level, at, kind.get(), other != null ? 2 : 1, RegionQuery.get().at(level, at), player);
        chunk.setUnsaved(true);
        boolean first = pile.search().searchers().isEmpty();
        SearchMenu.open(player, new WorldContainer(level, at, atState.getBlock(), pile.search()), ContainerType.name(kind.get()));
        if (first && !pile.search().searchers().isEmpty()) lid(level, at, true);
        return true;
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

    /** Before the block's own use: a world container opens the search instead (not when sneaking with something in hand). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getHand() != InteractionHand.MAIN_HAND || player.isSpectator()) return;
        if (player.isSecondaryUseActive() && !(player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty())) return;
        if (open(player, level, event.getPos(), level.getBlockState(event.getPos()))) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    /** A fixture: no breaking in survival. An admin breaking one lets out what was searched, as a loot container does. */
    @SubscribeEvent
    static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = event.getPos();
        BlockState state = event.getState();
        if (kindAt(level, pos, state).isEmpty()) return;
        Player player = event.getPlayer();
        if (!player.getAbilities().instabuild) {
            event.setCanceled(true);
            return;
        }
        BlockPos at = keptAt(level, pos, state);
        LevelChunk chunk = level.getChunkAt(at);
        WorldContainers.Pile pile = data(chunk).pile(at, level.getBlockState(at));
        if (pile == null) return;
        SearchState search = pile.search();
        for (int i = 0; i < search.size(); i++) {
            if (search.revealed(i) && !search.item(i).isEmpty()) Block.popResource(level, at, search.item(i).copy());
        }
        data(chunk).forget(at);
        chunk.setUnsaved(true);
    }

    /** Blown up: each stack of the loot, searched or not, comes out only by {@code explosionDropChance}. */
    @SubscribeEvent
    static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        double chance = RaidConfig.explosionDropChance();
        for (BlockPos pos : event.getAffectedBlocks()) {
            BlockState state = level.getBlockState(pos);
            if (mapped(level, state).isEmpty()) continue;
            BlockPos at = keptAt(level, pos, state);
            LevelChunk chunk = level.getChunkAt(at);
            WorldContainers.Pile pile = data(chunk).pile(at, level.getBlockState(at));
            if (pile == null) continue;
            SearchState search = pile.search();
            for (int i = 0; i < search.size(); i++) {
                ItemStack stack = search.item(i);
                if (!stack.isEmpty() && level.random.nextDouble() < chance) Block.popResource(level, at, stack.copy());
            }
            data(chunk).forget(at);
            chunk.setUnsaved(true);
        }
    }

    /**
     * A player's block is theirs: never searchable, whatever data says now or later (any block with a block entity, and
     * any block data maps). Nothing is kept while no data maps anything, so raid alone keeps no record.
     */
    @SubscribeEvent
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (matchers.isEmpty() || !(event.getEntity() instanceof Player) || !(event.getLevel() instanceof ServerLevel level)) return;
        BlockState state = event.getPlacedBlock();
        if (!state.hasBlockEntity() && mapped(level, state).isEmpty()) return;
        LevelChunk chunk = level.getChunkAt(event.getPos());
        data(chunk).markPlaced(event.getPos(), state);
        chunk.setUnsaved(true);
    }

    /**
     * A chunk coming in: its world containers lose their own loot tables, so nothing draws vanilla loot out of them
     * before they are opened. Only this chunk's block entities, read off the chunk (the level may not have it yet).
     */
    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk) clearLootTables(level, chunk);
    }

    /** Clears the loot tables of the world containers in {@code chunk}. Public for the GameTests. */
    public static void clearLootTables(ServerLevel level, LevelChunk chunk) {
        if (matchers.isEmpty()) return;
        WorldContainers data = chunk.hasData(DATA) ? chunk.getData(DATA) : null;
        for (BlockEntity entity : chunk.getBlockEntities().values()) {
            if (!(entity instanceof RandomizableContainer container) || container.getLootTable() == null) continue;
            BlockState state = entity.getBlockState();
            if (mapped(level, state).isEmpty() || data != null && data.placedByPlayer(entity.getBlockPos(), state)) continue;
            container.setLootTable(null);
            chunk.setUnsaved(true);
        }
    }
}
