package dev.apoc.raid.sortie;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * How each sortie ended, kept with the world: what intel stamped with it may still become. Intel of an abandoned sortie
 * is void wherever it lies (a chest, an ender chest, the ground), not only what was on the player as they gave up; intel
 * of a sortie that ended in death may be picked up by someone else and stamped again; intel of one that extracted, or
 * that is still out, stays as it is.
 */
public final class SortieLedger extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_raid_sortie_ledger";

    public enum Ending implements StringRepresentable {
        DIED("died"), ABANDONED("abandoned"), EXTRACTED("extracted");

        static final Codec<Ending> CODEC = StringRepresentable.fromEnum(Ending::values);
        private final String name;

        Ending(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    private static final Codec<Map<UUID, Ending>> MAP = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Ending.CODEC);

    private final Map<UUID, Ending> endings = new HashMap<>();

    private SortieLedger() {}

    public static SortieLedger of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(SortieLedger::new, SortieLedger::load, null), ID);
    }

    private static SortieLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        SortieLedger ledger = new SortieLedger();
        MAP.parse(NbtOps.INSTANCE, tag.get("endings"))
                .resultOrPartial(e -> LOG.error("Some sortie endings could not be read: {}", e))
                .ifPresent(ledger.endings::putAll);
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        MAP.encodeStart(NbtOps.INSTANCE, endings).ifSuccess(t -> tag.put("endings", t));
        return tag;
    }

    void ended(UUID sortie, Ending ending) {
        endings.put(sortie, ending);
        setDirty();
    }

    public Optional<Ending> ending(UUID sortie) {
        return Optional.ofNullable(endings.get(sortie));
    }
}
