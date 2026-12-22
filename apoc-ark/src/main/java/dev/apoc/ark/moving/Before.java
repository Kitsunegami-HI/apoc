package dev.apoc.ark.moving;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * What was where a structure that changes place stands: every block of its box, and those beside it that were changed for
 * it (ground levelled, trees cut), each as it was first. Putting it back ({@link Restoring}) leaves the ground as if
 * nothing had stood there.
 */
public final class Before {
    /** As they were, water and sand staying put and nothing round them told. */
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private final List<BlockState> palette = new ArrayList<>();
    private final Reference2IntOpenHashMap<BlockState> index = new Reference2IntOpenHashMap<>();
    /** The places changed one by one, in the order they were, and what was there first. */
    private final LongArrayList places = new LongArrayList();
    private final IntArrayList states = new IntArrayList();
    private final LongOpenHashSet noted = new LongOpenHashSet();
    /** Every block of {@link #box}, along x, then z, then y. */
    private int[] inside = new int[0];
    private BoundingBox box = new BoundingBox(BlockPos.ZERO);

    /** Nothing changed yet. */
    public Before() {
        index.defaultReturnValue(-1);
    }

    private int id(BlockState state) {
        int id = index.getInt(state);
        if (id >= 0) return id;
        index.put(state, palette.size());
        palette.add(state);
        return palette.size() - 1;
    }

    /** Sets {@code pos} to {@code state}, noting what was there if it is the first change there; its contents are gone. */
    public void set(ServerLevel level, BlockPos pos, BlockState state) {
        BlockState was = level.getBlockState(pos);
        if (was == state) return;
        if (noted.add(pos.asLong())) {
            places.add(pos.asLong());
            states.add(id(was));
        }
        Clearable.tryClear(level.getBlockEntity(pos));
        level.setBlock(pos, state, FLAGS);
    }

    /** Notes every block of {@code around} as it is now. */
    void take(ServerLevel level, BoundingBox around) {
        box = around;
        inside = new int[around.getXSpan() * around.getYSpan() * around.getZSpan()];
        for (int i = 0; i < inside.length; i++) inside[i] = id(level.getBlockState(at(i)));
    }

    private BlockPos at(int i) {
        int wide = box.getXSpan(), deep = box.getZSpan();
        return new BlockPos(box.minX() + i % wide, box.minY() + i / (wide * deep), box.minZ() + i / wide % deep);
    }

    /** The box, and all beside it that was changed. */
    public BoundingBox reach() {
        BoundingBox reach = new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        for (int i = 0; i < places.size(); i++) reach.encapsulate(BlockPos.of(places.getLong(i)));
        return reach;
    }

    /** Puts it all back, a part at a time. */
    final class Restoring {
        private int next;

        /** Changes {@code most} blocks at most (looking at many more): whether all is back. */
        boolean step(ServerLevel level, int most) {
            int all = inside.length + places.size();
            // What was changed one by one goes last: in the box that was noted before the box was.
            for (int changed = 0, looked = 0; next < all && changed < most && looked < 40 * most; next++, looked++) {
                boolean in = next < inside.length;
                BlockPos pos = in ? at(next) : BlockPos.of(places.getLong(next - inside.length));
                BlockState was = palette.get(in ? inside[next] : states.getInt(next - inside.length));
                if (level.getBlockState(pos) == was) continue;
                Clearable.tryClear(level.getBlockEntity(pos));
                level.setBlock(pos, was, FLAGS);
                changed++;
            }
            return next >= all;
        }
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        palette.forEach(s -> list.add(NbtUtils.writeBlockState(s)));
        tag.put("palette", list);
        tag.putIntArray("box", new int[] {box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()});
        if (palette.size() <= 256) {
            byte[] bytes = new byte[inside.length];
            for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) inside[i];
            tag.putByteArray("inside", bytes);
        } else {
            tag.putIntArray("inside", inside);
        }
        tag.putLongArray("places", places.toLongArray());
        tag.putIntArray("states", states.toIntArray());
        return tag;
    }

    static Before load(CompoundTag tag, HolderGetter<Block> blocks) {
        Before before = new Before();
        ListTag list = tag.getList("palette", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            BlockState state = NbtUtils.readBlockState(blocks, list.getCompound(i));
            before.palette.add(state);
            before.index.putIfAbsent(state, i);
        }
        int[] b = tag.getIntArray("box");
        if (b.length == 6) before.box = new BoundingBox(b[0], b[1], b[2], b[3], b[4], b[5]);
        if (tag.contains("inside", Tag.TAG_BYTE_ARRAY)) {
            byte[] bytes = tag.getByteArray("inside");
            before.inside = new int[bytes.length];
            for (int i = 0; i < bytes.length; i++) before.inside[i] = bytes[i] & 0xFF;
        } else {
            before.inside = tag.getIntArray("inside");
        }
        for (long place : tag.getLongArray("places")) {
            before.places.add(place);
            before.noted.add(place);
        }
        for (int state : tag.getIntArray("states")) before.states.add(state);
        return before;
    }
}
