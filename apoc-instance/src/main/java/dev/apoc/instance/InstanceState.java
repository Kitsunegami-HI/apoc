package dev.apoc.instance;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The instances there are, with the world ({@code data/apoc_instance.dat} beside the overworld), and with them which ground
 * is taken. Written at once whenever one goes on to its next phase ({@link #saveNow}), not only with the world: a server
 * that dies while one is being struck out goes on with it when it starts again. How far their stories have got is not in
 * here ({@code story.Telling}).
 */
final class InstanceState extends SavedData {
    private static final String NAME = "apoc_instance";
    private static final Factory<InstanceState> FACTORY = new Factory<>(InstanceState::new, InstanceState::load, null);

    private final Map<Integer, Instance> instances = new TreeMap<>();
    private int next = 1;

    static InstanceState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    Collection<Instance> all() {
        return Collections.unmodifiableCollection(instances.values());
    }

    /** The number the next one gets. */
    int next() {
        setDirty();
        return next++;
    }

    void add(Instance instance) {
        instances.put(instance.id(), instance);
        setDirty();
    }

    void remove(Instance instance) {
        instances.remove(instance.id());
        setDirty();
    }

    void saveNow(MinecraftServer server) {
        setDirty();
        save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat").toFile(), server.registryAccess());
    }

    /** For the GameTests: written out and read back in, as a restart would. */
    InstanceState reloaded(MinecraftServer server) {
        InstanceState again = load(save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        server.overworld().getDataStorage().set(NAME, again);
        return again;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Instance instance : instances.values()) list.add(instance.save());
        tag.put("instances", list);
        tag.putInt("next", next);
        return tag;
    }

    static InstanceState load(CompoundTag tag, HolderLookup.Provider registries) {
        InstanceState state = new InstanceState();
        ListTag list = tag.getList("instances", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Instance instance = Instance.load(list.getCompound(i));
            state.instances.put(instance.id(), instance);
        }
        state.next = Math.max(1, tag.getInt("next"));
        return state;
    }
}
