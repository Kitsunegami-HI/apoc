package dev.apoc.instance.blueprint;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.slf4j.Logger;

/**
 * A building ready to be written into chunks as they are made: what is in each chunk of it, block by block. Read by
 * several threads at a time; never changed.
 */
public final class Blueprint {
    private static final Logger LOG = LogUtils.getLogger();
    /** Where a block is in its chunk, in a number's low bits: x, z, then the height; above them which state it is. */
    private static final int HEIGHT_BITS = 9, STATE_SHIFT = 8 + HEIGHT_BITS;

    /**
     * What is in one chunk.
     *
     * @param blocks        see {@link #STATE_SHIFT}
     * @param blockEntities as saved, where they are in the building
     * @param entities      as saved, where they are in the building
     */
    private record Slice(int[] blocks, List<CompoundTag> blockEntities, List<CompoundTag> entities) {}

    private final int wide, high, deep, foot, chunksWide, chunksDeep, blocks, blockEntities, entities;
    private final BlockState[] states;
    private final Slice[] slices;
    private final List<Marker> markers;

    private Blueprint(Drawing drawing) {
        wide = drawing.wide();
        high = drawing.high();
        deep = drawing.deep();
        foot = drawing.foot();
        chunksWide = Mth.positiveCeilDiv(wide, 16);
        chunksDeep = Mth.positiveCeilDiv(deep, 16);
        markers = drawing.markers();
        Canvas canvas = drawing.canvas();

        int count = chunksWide * chunksDeep;
        IntArrayList[] cut = new IntArrayList[count];
        List<List<CompoundTag>> cutBlockEntities = new ArrayList<>(), cutEntities = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            cut[i] = new IntArrayList();
            cutBlockEntities.add(new ArrayList<>());
            cutEntities.add(new ArrayList<>());
        }
        Reference2IntOpenHashMap<BlockState> numbers = new Reference2IntOpenHashMap<>();
        List<BlockState> named = new ArrayList<>();
        int solid = 0;
        for (Long2ObjectMap.Entry<BlockState[]> entry : canvas.sections().long2ObjectEntrySet()) {
            SectionPos at = SectionPos.of(entry.getLongKey());
            int slice = slice(at.x(), at.z());
            BlockState[] section = entry.getValue();
            for (int i = 0; i < section.length; i++) {
                BlockState state = section[i];
                if (state == null) continue;
                if (slice < 0) throw new Drawing.Unfit("something of it stands outside its own bounds, by " + at.origin().toShortString());
                int number = numbers.computeIfAbsent(state, s -> {
                    named.add(state);
                    return named.size() - 1;
                });
                cut[slice].add(number << STATE_SHIFT | at.minBlockY() + (i >> 8) << 8 | i & 0xFF);
                solid++;
            }
        }
        if (named.size() >= 1 << 32 - STATE_SHIFT - 1) throw new Drawing.Unfit(named.size() + " different block states");
        int kept = 0;
        for (Map.Entry<BlockPos, BlockEntity> entry : canvas.blockEntities().entrySet()) {
            BlockPos pos = entry.getKey();
            CompoundTag tag = entry.getValue().saveWithFullMetadata(canvas.registryAccess());
            // Rolled anew in each instance: without a seed vanilla takes one as the container is opened.
            tag.remove("LootTableSeed");
            cutBlockEntities.get(slice(pos.getX() >> 4, pos.getZ() >> 4)).add(tag);
            kept++;
        }
        int alive = 0;
        for (Entity entity : canvas.entities()) {
            CompoundTag tag = new CompoundTag();
            if (entity.isPassenger() || !entity.save(tag)) continue;
            nameless(tag);
            BlockPos pos = entity.blockPosition();
            int slice = slice(pos.getX() >> 4, pos.getZ() >> 4);
            if (slice < 0) continue;
            cutEntities.get(slice).add(tag);
            alive++;
        }
        states = named.toArray(BlockState[]::new);
        blocks = solid;
        blockEntities = kept;
        entities = alive;
        slices = new Slice[count];
        for (int i = 0; i < count; i++) slices[i] = new Slice(cut[i].toIntArray(), List.copyOf(cutBlockEntities.get(i)), List.copyOf(cutEntities.get(i)));
    }

    public static Blueprint of(Drawing drawing) {
        return new Blueprint(drawing);
    }

    /** Takes the ids off an entity as saved and whoever rides it: each instance has one of its own. */
    private static void nameless(CompoundTag entity) {
        entity.remove("UUID");
        ListTag riders = entity.getList("Passengers", Tag.TAG_COMPOUND);
        for (int i = 0; i < riders.size(); i++) nameless(riders.getCompound(i));
    }

    private int slice(int chunkX, int chunkZ) {
        return chunkX < 0 || chunkX >= chunksWide || chunkZ < 0 || chunkZ >= chunksDeep ? -1 : chunkZ * chunksWide + chunkX;
    }

    // ---- What it is.

    public int wide() {
        return wide;
    }

    public int high() {
        return high;
    }

    public int deep() {
        return deep;
    }

    public int chunksWide() {
        return chunksWide;
    }

    public int chunksDeep() {
        return chunksDeep;
    }

    public int blocks() {
        return blocks;
    }

    public int blockEntities() {
        return blockEntities;
    }

    public int entities() {
        return entities;
    }

    public List<Marker> markers() {
        return markers;
    }

    public Optional<Marker> marker(String name) {
        return markers.stream().filter(m -> m.name().equals(name)).findFirst();
    }

    /** Where {@code marker} is when the building begins at {@code corner}. */
    public BlockPos place(Marker marker, ChunkPos corner) {
        return marker.pos().offset(corner.getMinBlockX(), foot, corner.getMinBlockZ());
    }

    // ---- Writing it.

    /** Writes what is in {@code chunk}, a chunk being made, of the building that begins at {@code corner}. As WorldGenRegion does it. */
    public void fill(ServerLevel level, ChunkAccess chunk, ChunkPos corner) {
        int number = slice(chunk.getPos().x - corner.x, chunk.getPos().z - corner.z);
        if (number < 0) return;
        Slice slice = slices[number];
        int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int block : slice.blocks) {
            BlockState state = states[block >>> STATE_SHIFT];
            at.set(x + (block & 15), block >> 8 & (1 << HEIGHT_BITS) - 1, z + (block >> 4 & 15));
            chunk.setBlockState(at, state, false);
            // Beds, work benches: the level's list of them.
            if (PoiTypes.hasPoi(state)) level.onBlockStateChange(at, Blocks.AIR.defaultBlockState(), state);
            if (state.hasPostProcess(chunk, at)) chunk.markPosForPostprocessing(at.immutable());
        }
        int dx = corner.getMinBlockX(), dz = corner.getMinBlockZ();
        for (CompoundTag tag : slice.blockEntities) {
            BlockPos pos = new BlockPos(tag.getInt("x") + dx, tag.getInt("y"), tag.getInt("z") + dz);
            BlockEntity made = BlockEntity.loadStatic(pos, chunk.getBlockState(pos), tag, level.registryAccess());
            if (made == null) LOG.warn("No block entity from {} at {}", tag.getString("id"), pos);
            else chunk.setBlockEntity(made);
        }
        if (chunk instanceof ProtoChunk made) for (CompoundTag tag : slice.entities) made.addEntity(moved(tag, dx, dz));
    }

    /** An entity as saved, and whoever rides it, moved over by so many blocks; one that hangs on a wall with its wall. */
    private static CompoundTag moved(CompoundTag entity, int dx, int dz) {
        CompoundTag out = entity.copy();
        ListTag pos = out.getList("Pos", Tag.TAG_DOUBLE);
        ListTag to = new ListTag();
        to.add(DoubleTag.valueOf(pos.getDouble(0) + dx));
        to.add(DoubleTag.valueOf(pos.getDouble(1)));
        to.add(DoubleTag.valueOf(pos.getDouble(2) + dz));
        out.put("Pos", to);
        if (out.contains("TileX")) {
            out.putInt("TileX", out.getInt("TileX") + dx);
            out.putInt("TileZ", out.getInt("TileZ") + dz);
        }
        ListTag riders = out.getList("Passengers", Tag.TAG_COMPOUND);
        for (int i = 0; i < riders.size(); i++) riders.set(i, moved(riders.getCompound(i), dx, dz));
        return out;
    }
}
