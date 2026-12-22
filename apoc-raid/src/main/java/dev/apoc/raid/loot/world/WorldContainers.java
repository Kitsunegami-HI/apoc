package dev.apoc.raid.loot.world;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.search.SearchState;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

/**
 * What a chunk knows of the world's own containers (#86, way C), in the chunk attachment
 * {@code apoc_raid:world_containers}: the blocks players placed (never searchable), and the loot of those that have been
 * opened. Each entry remembers its block, so one that has since been replaced counts for nothing.
 */
public final class WorldContainers {
    private final Long2ObjectMap<ResourceLocation> placed = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<Pile> piles = new Long2ObjectOpenHashMap<>();

    public boolean isEmpty() {
        return placed.isEmpty() && piles.isEmpty();
    }

    private static ResourceLocation id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock());
    }

    /** Whether a player placed the block {@code state} at {@code pos}. */
    public boolean placedByPlayer(BlockPos pos, BlockState state) {
        ResourceLocation block = placed.get(pos.asLong());
        return block != null && block.equals(id(state));
    }

    /** A player placed {@code state} at {@code pos}: it is theirs, and whatever was searched there is gone. */
    void markPlaced(BlockPos pos, BlockState state) {
        placed.put(pos.asLong(), id(state));
        piles.remove(pos.asLong());
    }

    /** The loot at {@code pos} if it is still the block {@code state}'s; null if none (dropping one left by another block). */
    public @Nullable Pile pile(BlockPos pos, BlockState state) {
        Pile pile = piles.get(pos.asLong());
        if (pile != null && !pile.block.equals(id(state))) {
            piles.remove(pos.asLong());
            return null;
        }
        return pile;
    }

    /** The loot at {@code pos}, made empty and unrolled if there is none yet. */
    Pile pileFor(BlockPos pos, BlockState state) {
        Pile pile = pile(pos, state);
        if (pile == null) {
            pile = new Pile(id(state));
            piles.put(pos.asLong(), pile);
        }
        return pile;
    }

    /**
     * Where the kept half of a double chest went and {@code from} with it: the half left keeps an empty pile rolled in
     * the same epoch, so it does not roll anew before the region resets (decided item 29).
     */
    void leaveEmpty(BlockPos pos, BlockState state, Pile from) {
        Pile pile = new Pile(id(state));
        pile.type = from.type;
        pile.rolled = from.rolled;
        pile.epoch = from.epoch;
        pile.search.fill(List.of(), 1);
        piles.put(pos.asLong(), pile);
    }

    /** The block at {@code pos} is now {@code state}: what was kept for another block there goes. Whether anything went. */
    boolean dropStale(BlockPos pos, BlockState state) {
        long key = pos.asLong();
        ResourceLocation now = id(state);
        boolean changed = false;
        ResourceLocation block = placed.get(key);
        if (block != null && !block.equals(now)) {
            placed.remove(key);
            changed = true;
        }
        Pile pile = piles.get(key);
        if (pile != null && !pile.block.equals(now)) {
            piles.remove(key);
            changed = true;
        }
        return changed;
    }

    /** The same, and it is no player's, whatever block it is. */
    boolean dropPlaced(BlockPos pos, BlockState state) {
        boolean theirs = placed.remove(pos.asLong()) != null;
        return dropStale(pos, state) || theirs;
    }

    /**
     * The loot of one world container: rolled on opening, by its kind's table against the region it stands in, again once
     * the region's epoch changed (or its kind did), and searched slot by slot, as a loot container's.
     */
    public static final class Pile {
        private final ResourceLocation block;
        private @Nullable ResourceLocation type;
        private boolean rolled;
        private long epoch;
        private final SearchState search = new SearchState();

        Pile(ResourceLocation block) {
            this.block = block;
        }

        public SearchState search() {
            return search;
        }

        public boolean rolled() {
            return rolled;
        }

        /**
         * Whether {@code player} has nothing left to search in it as a container of {@code kindId}: it was rolled as
         * one in {@code region}'s epoch, and every slot is one they see into. Opening it then would not roll it again.
         */
        boolean searchedBy(Player player, ResourceLocation kindId, RegionQuery.Info region) {
            return rolled && epoch == region.epoch() && kindId.equals(type) && search.searchedFor(player);
        }

        /**
         * Rolls if it must, as marked {@code marks}: never rolled, another epoch, another kind; empty and unrolled while
         * the kind is unknown.
         */
        boolean prepare(ServerLevel level, BlockPos pos, ResourceLocation kindId, int rowsTimes, RegionQuery.Info region,
                        @Nullable ServerPlayer opener, LootMarks marks) {
            if (rolled && epoch == region.epoch() && kindId.equals(type)) return false;
            ContainerType kind = ContainerTypes.get(kindId).orElse(null);
            type = kindId;
            if (kind == null) {
                search.fill(List.of(), 1);
                rolled = false;
                return false;
            }
            int rows = Math.min(SearchState.MAX_SLOTS / 9, kind.rows() * rowsTimes);
            search.fill(LootContainerBlockEntity.roll(level, pos, kind, rows, region, opener, marks), kind.searchTime());
            rolled = true;
            epoch = region.epoch();
            return true;
        }

        CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putString("block", block.toString());
            if (type != null) tag.putString("type", type.toString());
            if (rolled) {
                tag.putLong("epoch", epoch);
                search.save(tag, registries);
            }
            return tag;
        }

        static @Nullable Pile load(CompoundTag tag, HolderLookup.Provider registries) {
            ResourceLocation block = ResourceLocation.tryParse(tag.getString("block"));
            if (block == null) return null;
            Pile pile = new Pile(block);
            pile.type = tag.contains("type") ? ResourceLocation.tryParse(tag.getString("type")) : null;
            pile.rolled = tag.contains("epoch");
            pile.epoch = tag.getLong("epoch");
            if (pile.rolled) pile.search.load(tag, registries);
            return pile;
        }
    }

    /** Saved with the chunk, only when it holds anything. Public for the GameTests. */
    public static final IAttachmentSerializer<CompoundTag, WorldContainers> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public WorldContainers read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
            WorldContainers data = new WorldContainers();
            for (Tag t : tag.getList("placed", Tag.TAG_COMPOUND)) {
                CompoundTag p = (CompoundTag) t;
                ResourceLocation block = ResourceLocation.tryParse(p.getString("block"));
                if (block != null) data.placed.put(p.getLong("pos"), block);
            }
            for (Tag t : tag.getList("piles", Tag.TAG_COMPOUND)) {
                CompoundTag p = (CompoundTag) t;
                Pile pile = Pile.load(p, registries);
                if (pile != null) data.piles.put(p.getLong("pos"), pile);
            }
            return data;
        }

        @Override
        public @Nullable CompoundTag write(WorldContainers data, HolderLookup.Provider registries) {
            if (data.isEmpty()) return null;
            CompoundTag tag = new CompoundTag();
            ListTag placed = new ListTag();
            for (Long2ObjectMap.Entry<ResourceLocation> e : data.placed.long2ObjectEntrySet()) {
                CompoundTag p = new CompoundTag();
                p.putLong("pos", e.getLongKey());
                p.putString("block", e.getValue().toString());
                placed.add(p);
            }
            tag.put("placed", placed);
            ListTag piles = new ListTag();
            for (Long2ObjectMap.Entry<Pile> e : data.piles.long2ObjectEntrySet()) {
                CompoundTag p = e.getValue().save(registries);
                p.putLong("pos", e.getLongKey());
                piles.add(p);
            }
            tag.put("piles", piles);
            return tag;
        }
    };
}
