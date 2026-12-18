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
import net.minecraft.core.GlobalPos;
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
 *
 * <p>Each also keeps whether she is on duty (her owner's switch on the integrated screen; on when taken on), and where
 * she was last seen ({@code hub.Whereabouts}), so the screen can say where she is when she is not loaded.
 */
public final class Hires extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ID = "apoc_companion_hires";
    /** Who 千两 is, in the list. */
    public static final String SENRYOU = "senryou";

    /**
     * One taken on: the companion, who owns her, who she is ({@link #SENRYOU}), whether she is on duty, and where she was
     * last seen (the dimension and block; none before she has been).
     */
    public record Hire(UUID companion, UUID owner, String who, boolean onDuty, Optional<GlobalPos> seen) {
        static final Codec<Hire> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("companion").forGetter(Hire::companion),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Hire::owner),
                Codec.STRING.fieldOf("who").forGetter(Hire::who),
                Codec.BOOL.optionalFieldOf("on_duty", true).forGetter(Hire::onDuty),
                GlobalPos.CODEC.optionalFieldOf("seen").forGetter(Hire::seen)
        ).apply(i, Hire::new));

        Hire onDuty(boolean on) {
            return new Hire(companion, owner, who, on, seen);
        }

        Hire seen(GlobalPos at) {
            return new Hire(companion, owner, who, onDuty, Optional.of(at));
        }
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

    /** {@code companion}, who is {@code who}, is {@code owner}'s from now on, on duty. */
    public void note(UUID companion, UUID owner, String who) {
        Hire was = hires.get(companion);
        hires.put(companion, new Hire(companion, owner, who, true, was != null ? was.seen() : Optional.empty()));
        setDirty();
    }

    /** {@code companion} goes on duty, or off; nothing for one nobody has taken on. */
    public void setOnDuty(UUID companion, boolean on) {
        Hire hire = hires.get(companion);
        if (hire == null || hire.onDuty() == on) return;
        hires.put(companion, hire.onDuty(on));
        setDirty();
    }

    /** Whether {@code companion} is on duty: true for one nobody has taken on. */
    public boolean onDuty(UUID companion) {
        Hire hire = hires.get(companion);
        return hire == null || hire.onDuty();
    }

    /** {@code companion} is at {@code at} now; nothing for one nobody has taken on. */
    public void seen(UUID companion, GlobalPos at) {
        Hire hire = hires.get(companion);
        if (hire == null || hire.seen().filter(at::equals).isPresent()) return;
        hires.put(companion, hire.seen(at));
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
