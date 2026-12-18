package dev.apoc.companion.recruit;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * Who has taken on which companion, kept with the world ({@code data/apoc_companion_hires.dat}, beside the overworld's):
 * by UUID, so it holds while she is in an unloaded chunk or her owner is offline. It is how a companion is counted in her
 * owner's squad ({@code CompanionQuery}), and how 千两 is one of a kind: once she is someone's, no other comes to her
 * stall. A companion's own data says who owns her too; this is the world's list of them. She leaves it when she dies.
 */
public final class Hires extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_companion_hires";
    /** Who 千两 is, in the list. */
    public static final String SENRYOU = "senryou";

    /** One taken on: the companion, who owns her, and who she is ({@link #SENRYOU}). */
    public record Hire(UUID companion, UUID owner, String who) {
        static final Codec<Hire> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("companion").forGetter(Hire::companion),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Hire::owner),
                Codec.STRING.fieldOf("who").forGetter(Hire::who)
        ).apply(i, Hire::new));
    }

    private final Map<UUID, Hire> hires = new LinkedHashMap<>();

    private Hires() {}

    public static Hires of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Hires::new, Hires::load, null), ID);
    }

    private static Hires load(CompoundTag tag, HolderLookup.Provider registries) {
        Hires data = new Hires();
        Hire.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("hires"))
                .resultOrPartial(e -> LOG.error("Some hired companions could not be read: {}", e))
                .ifPresent(list -> list.forEach(h -> data.hires.put(h.companion(), h)));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Hire.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(hires.values())).ifSuccess(t -> tag.put("hires", t));
        return tag;
    }

    /** {@code companion}, who is {@code who}, is {@code owner}'s from now on. */
    public void note(UUID companion, UUID owner, String who) {
        hires.put(companion, new Hire(companion, owner, who));
        setDirty();
    }

    /** {@code companion} is nobody's any more. */
    public void forget(UUID companion) {
        if (hires.remove(companion) != null) setDirty();
    }

    public Optional<Hire> of(UUID companion) {
        return Optional.ofNullable(hires.get(companion));
    }

    /** The companions {@code owner} has taken on. */
    public List<UUID> companionsOf(UUID owner) {
        List<UUID> out = new ArrayList<>();
        for (Hire h : hires.values()) if (h.owner().equals(owner)) out.add(h.companion());
        return out;
    }

    /** Whether someone has taken on {@code who} ({@link #SENRYOU}). */
    public boolean taken(String who) {
        for (Hire h : hires.values()) if (h.who().equals(who)) return true;
        return false;
    }

    /** Everyone taken on. */
    public List<Hire> all() {
        return List.copyOf(hires.values());
    }
}
