package dev.apoc.ark.protect;

import com.mojang.authlib.GameProfile;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Who may build on the ark: player UUIDs, kept with the world ({@code data/apoc_ark_builders.dat} beside the overworld),
 * so an operator can add or remove someone who is offline. Only operators change it ({@code /apoc_ark builder}).
 * Operators are not builders unless listed.
 */
public final class ArkBuilders extends SavedData {
    private static final String NAME = "apoc_ark_builders";
    private static final Factory<ArkBuilders> FACTORY = new Factory<>(ArkBuilders::new, ArkBuilders::load, null);

    /** UUID to the name it had when added, for listing. */
    private final Map<UUID, String> builders = new LinkedHashMap<>();

    public static ArkBuilders get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static boolean isBuilder(Player player) {
        MinecraftServer server = player.getServer();
        return server != null && get(server).builders.containsKey(player.getUUID());
    }

    /** @return whether {@code profile} was not a builder before */
    public boolean add(GameProfile profile) {
        boolean added = builders.put(profile.getId(), profile.getName()) == null;
        setDirty();
        return added;
    }

    /** @return whether {@code id} was a builder */
    public boolean remove(UUID id) {
        boolean removed = builders.remove(id) != null;
        if (removed) setDirty();
        return removed;
    }

    public boolean contains(UUID id) {
        return builders.containsKey(id);
    }

    public Map<UUID, String> all() {
        return Collections.unmodifiableMap(builders);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag list = new CompoundTag();
        builders.forEach((id, name) -> list.putString(id.toString(), name));
        tag.put("builders", list);
        return tag;
    }

    public static ArkBuilders load(CompoundTag tag, HolderLookup.Provider registries) {
        ArkBuilders data = new ArkBuilders();
        CompoundTag list = tag.getCompound("builders");
        for (String key : list.getAllKeys()) {
            try {
                data.builders.put(UUID.fromString(key), list.getString(key));
            } catch (IllegalArgumentException ignored) {
                // Not a UUID: someone edited the file by hand. Skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
