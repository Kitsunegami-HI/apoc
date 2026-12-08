package dev.apoc.map;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import javax.annotation.Nullable;

/**
 * A chunk read from its saved data without loading it into the level: only its {@code WORLD_SURFACE} heightmap and its
 * block sections, each decoded the first time a column reaches it. Pure data, so any thread may read it. Only chunks
 * that finished generating ({@code Status} full) in this game version are read; anything else counts as not there,
 * since the survey never generates or upgrades a chunk.
 */
final class SavedChunk implements ChunkColumns {
    private static final Codec<PalettedContainerRO<BlockState>> BLOCK_STATES = PalettedContainer.codecRO(
            Block.BLOCK_STATE_REGISTRY, BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Why a chunk's saved data could not be surveyed. */
    enum Refusal {
        /** Still part-way through generation. */
        NOT_FULL,
        /** Saved by another game version; it would need upgrading first. */
        OTHER_VERSION,
        /** The data does not read as a chunk. */
        UNREADABLE
    }

    /** What reading came to: the chunk, or why not. */
    record Read(@Nullable SavedChunk chunk, @Nullable Refusal refusal) {}

    private final int chunkX, chunkZ, minY, height;
    private final SimpleBitStorage surface;
    private final Int2ObjectOpenHashMap<CompoundTag> sectionTags = new Int2ObjectOpenHashMap<>();
    private final Int2ObjectOpenHashMap<PalettedContainerRO<BlockState>> sections = new Int2ObjectOpenHashMap<>();

    private SavedChunk(int chunkX, int chunkZ, int minY, int height, SimpleBitStorage surface) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.minY = minY;
        this.height = height;
        this.surface = surface;
    }

    /**
     * @param minY   the level's lowest block
     * @param height the level's height in blocks
     */
    static Read read(CompoundTag tag, int chunkX, int chunkZ, int minY, int height) {
        if (ChunkStatus.byName(tag.getString("Status")) != ChunkStatus.FULL) return new Read(null, Refusal.NOT_FULL);
        if (NbtUtils.getDataVersion(tag, -1) != SharedConstants.getCurrentVersion().getDataVersion().getVersion()) {
            return new Read(null, Refusal.OTHER_VERSION);
        }
        try {
            long[] raw = tag.getCompound("Heightmaps").getLongArray(Heightmap.Types.WORLD_SURFACE.getSerializationKey());
            if (raw.length == 0) return new Read(null, Refusal.UNREADABLE);
            SimpleBitStorage surface = new SimpleBitStorage(Mth.ceillog2(height + 1), 256, raw);
            SavedChunk chunk = new SavedChunk(chunkX, chunkZ, minY, height, surface);
            ListTag list = tag.getList("sections", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag section = list.getCompound(i);
                if (section.contains("block_states", Tag.TAG_COMPOUND)) chunk.sectionTags.put(section.getByte("Y"), section.getCompound("block_states"));
            }
            return new Read(chunk, null);
        } catch (RuntimeException e) {
            return new Read(null, Refusal.UNREADABLE);
        }
    }

    @Override
    public int chunkX() {
        return chunkX;
    }

    @Override
    public int chunkZ() {
        return chunkZ;
    }

    @Override
    public int minY() {
        return minY;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public int surface(int lx, int lz) {
        // The heightmap keeps the first free y counted from the bottom of the level.
        return surface.get(lx + lz * 16) + minY;
    }

    @Override
    public BlockState state(int lx, int y, int lz) {
        int sectionY = y >> 4;
        PalettedContainerRO<BlockState> states = sections.get(sectionY);
        if (states == null) {
            CompoundTag tag = sectionTags.get(sectionY);
            if (tag == null) return AIR;
            states = BLOCK_STATES.parse(NbtOps.INSTANCE, tag).getOrThrow(message -> new IllegalStateException("section " + sectionY + ": " + message));
            sections.put(sectionY, states);
        }
        return states.get(lx, y & 15, lz);
    }
}
