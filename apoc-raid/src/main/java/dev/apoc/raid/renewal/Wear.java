package dev.apoc.raid.renewal;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

/**
 * What has changed in a chunk of the buildings that are renewed, each block as it was built ({@link Renewals}): in the
 * chunk attachment {@code apoc_raid:wear}, saved only while there is any.
 */
public final class Wear {
    /** What was at a place before anything changed there, and what its block entity held. */
    record Was(BlockState state, @Nullable CompoundTag entity) {}

    /** What has changed of one building in one epoch, and since then in no later one. */
    static final class Part {
        final long key;
        final BlockPos home;
        final long epoch;
        private final Long2ObjectLinkedOpenHashMap<Was> places = new Long2ObjectLinkedOpenHashMap<>();
        /** All its places are in here. */
        private @Nullable AABB box;

        Part(long key, BlockPos home, long epoch) {
            this.key = key;
            this.home = home;
            this.epoch = epoch;
        }

        void note(BlockPos pos, Was was) {
            places.put(pos.asLong(), was);
            box = box == null ? new AABB(pos) : box.minmax(new AABB(pos));
        }

        AABB box() {
            return box == null ? new AABB(home) : box;
        }

        void forEach(BiConsumer<BlockPos, Was> action) {
            places.long2ObjectEntrySet().forEach(e -> action.accept(BlockPos.of(e.getLongKey()), e.getValue()));
        }

        int size() {
            return places.size();
        }

        private CompoundTag save() {
            List<BlockState> palette = new ArrayList<>();
            IntArrayList states = new IntArrayList();
            ListTag entities = new ListTag();
            forEach((pos, was) -> {
                int id = palette.indexOf(was.state);
                if (id < 0) {
                    id = palette.size();
                    palette.add(was.state);
                }
                states.add(id);
                if (was.entity == null) return;
                CompoundTag entity = new CompoundTag();
                entity.putLong("at", pos.asLong());
                entity.put("data", was.entity);
                entities.add(entity);
            });
            CompoundTag tag = new CompoundTag();
            tag.putLong("key", key);
            tag.putLong("home", home.asLong());
            tag.putLong("epoch", epoch);
            ListTag blocks = new ListTag();
            palette.forEach(state -> blocks.add(NbtUtils.writeBlockState(state)));
            tag.put("palette", blocks);
            tag.putLongArray("places", places.keySet().toLongArray());
            tag.putIntArray("states", states.toIntArray());
            if (!entities.isEmpty()) tag.put("entities", entities);
            return tag;
        }

        private static Part load(CompoundTag tag, HolderLookup.Provider registries) {
            Part part = new Part(tag.getLong("key"), BlockPos.of(tag.getLong("home")), tag.getLong("epoch"));
            List<BlockState> palette = tag.getList("palette", Tag.TAG_COMPOUND).stream()
                    .map(state -> NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), (CompoundTag) state)).toList();
            Long2ObjectLinkedOpenHashMap<CompoundTag> entities = new Long2ObjectLinkedOpenHashMap<>();
            for (Tag entity : tag.getList("entities", Tag.TAG_COMPOUND)) entities.put(((CompoundTag) entity).getLong("at"), ((CompoundTag) entity).getCompound("data"));
            long[] places = tag.getLongArray("places");
            int[] states = tag.getIntArray("states");
            for (int i = 0; i < places.length; i++) part.note(BlockPos.of(places[i]), new Was(palette.get(states[i]), entities.get(places[i])));
            return part;
        }
    }

    private final List<Part> parts = new ArrayList<>(1);

    public boolean isEmpty() {
        return parts.isEmpty();
    }

    /** How many places have changed. */
    public int size() {
        return parts.stream().mapToInt(Part::size).sum();
    }

    /** Whether {@code pos} has changed. */
    public boolean has(BlockPos pos) {
        return of(pos) != null;
    }

    /** What {@code pos} is noted with; null if it has not changed. */
    @Nullable Part of(BlockPos pos) {
        for (Part part : parts) if (part.places.containsKey(pos.asLong())) return part;
        return null;
    }

    List<Part> parts() {
        return List.copyOf(parts);
    }

    /** What has changed in {@code epoch} of the building {@code key}, whose time is told at {@code home}. */
    Part part(long key, BlockPos home, long epoch) {
        for (Part part : parts) if (part.key == key && part.epoch == epoch) return part;
        Part part = new Part(key, home, epoch);
        parts.add(part);
        return part;
    }

    /** {@code pos}, noted in {@code from}, changes again in {@code epoch}, a later one: it is put back with what else does then. */
    void move(BlockPos pos, Part from, long epoch) {
        part(from.key, from.home, epoch).note(pos, from.places.remove(pos.asLong()));
        if (from.places.isEmpty()) parts.remove(from);
    }

    void remove(Part part) {
        parts.remove(part);
    }

    /** {@code pos} is as built from now on. */
    void forget(BlockPos pos) {
        for (Part part : parts) part.places.remove(pos.asLong());
        parts.removeIf(part -> part.places.isEmpty());
    }

    static final IAttachmentSerializer<ListTag, Wear> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public Wear read(IAttachmentHolder holder, ListTag tag, HolderLookup.Provider registries) {
            Wear wear = new Wear();
            for (Tag part : tag) wear.parts.add(Part.load((CompoundTag) part, registries));
            return wear;
        }

        @Override
        public @Nullable ListTag write(Wear wear, HolderLookup.Provider registries) {
            if (wear.isEmpty()) return null;
            ListTag tag = new ListTag();
            wear.parts.forEach(part -> tag.add(part.save()));
            return tag;
        }
    };
}
