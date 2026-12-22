package dev.apoc.ark.moving;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

/** The structures that change place now standing, and what each kind was last done for; kept with the world. */
public final class MovingState extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "apoc_ark_moving";
    private static final SavedData.Factory<MovingState> FACTORY = new SavedData.Factory<>(MovingState::new, MovingState::load);
    /** How many of those gone are kept. */
    public static final int GONE = 1024;

    /**
     * One that stands.
     *
     * @param kind      its kind's id
     * @param cycle     the landing area, and the map there, it came with
     * @param dimension where it stands
     * @param template  what it was placed from, at {@code origin}, turned {@code rotation}
     * @param box       the blocks of its template
     * @param occupants whom it brought: put in by its markers, or in the template
     * @param staysWithout as its kind had it as it came ({@link MovingKind#staysWithout}): its data may be gone since
     * @param before    what was there before it
     * @param whole     it is all there; one that is not is being built or going, or was as the server stopped: it goes
     */
    public record Standing(ResourceLocation kind, String cycle, ResourceKey<Level> dimension, ResourceLocation template, BlockPos origin,
                           Rotation rotation, BoundingBox box, List<UUID> occupants, Optional<String> staysWithout, Before before, boolean whole) {
        public Standing {
            origin = origin.immutable();
            occupants = List.copyOf(occupants);
        }

        Standing whole(List<UUID> brought) {
            return new Standing(kind, cycle, dimension, template, origin, rotation, box, brought, staysWithout, before, true);
        }

        Standing with(List<UUID> brought) {
            return new Standing(kind, cycle, dimension, template, origin, rotation, box, brought, staysWithout, before, whole);
        }

        Standing going() {
            return new Standing(kind, cycle, dimension, template, origin, rotation, box, occupants, staysWithout, before, false);
        }
    }

    private final List<Standing> standing = new ArrayList<>();
    /** The cycle each kind was last placed for, or found no place in. */
    private final Map<ResourceLocation, String> done = new HashMap<>();
    /**
     * Whom the structures taken away had brought, the last {@value #GONE}: one not loaded as its structure went (Alpha Wolf
     * keeps far wider than the chunks loaded round his nest then), and what it summoned, goes as it comes back.
     */
    private final LinkedHashSet<UUID> gone = new LinkedHashSet<>();

    public static MovingState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /**
     * Writes it now, if anything changed, not at the next autosave: a chunk a structure came in may be written long before
     * that, and a server killed in between would keep the structure and know nothing of it.
     */
    void keep(MinecraftServer server) {
        save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat").toFile(), server.registryAccess());
    }

    public List<Standing> standing() {
        return List.copyOf(standing);
    }

    public List<Standing> standing(ResourceLocation kind) {
        return standing.stream().filter(s -> s.kind().equals(kind)).toList();
    }

    public void add(Standing one) {
        standing.add(one);
        setDirty();
    }

    public void replace(Standing one, Standing by) {
        standing.set(standing.indexOf(one), by);
        setDirty();
    }

    void forget(Standing one) {
        standing.remove(one);
        setDirty();
    }

    /** What {@code kind} was last done for: it comes once in each. */
    public Optional<String> done(ResourceLocation kind) {
        return Optional.ofNullable(done.get(kind));
    }

    void noteDone(ResourceLocation kind, String cycle) {
        done.put(kind, cycle);
        setDirty();
    }

    void forgetDone(ResourceLocation kind) {
        if (done.remove(kind) != null) setDirty();
    }

    /** Whether {@code id} was brought by a structure since taken away. */
    public boolean isGone(UUID id) {
        return gone.contains(id);
    }

    boolean anyGone() {
        return !gone.isEmpty();
    }

    public void noteGone(Collection<UUID> ids) {
        if (ids.isEmpty()) return;
        for (UUID id : ids) {
            gone.remove(id);
            gone.add(id);
        }
        while (gone.size() > GONE) gone.removeFirst();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Standing s : standing) {
            CompoundTag t = new CompoundTag();
            t.putString("kind", s.kind().toString());
            t.putString("cycle", s.cycle());
            t.putString("dimension", s.dimension().location().toString());
            t.putString("template", s.template().toString());
            t.putLong("origin", s.origin().asLong());
            t.putString("rotation", s.rotation().getSerializedName());
            BoundingBox b = s.box();
            t.putIntArray("box", new int[] {b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()});
            t.put("occupants", ids(s.occupants()));
            s.staysWithout().ifPresent(tagged -> t.putString("stays_without", tagged));
            t.put("before", s.before().save());
            t.putBoolean("whole", s.whole());
            list.add(t);
        }
        tag.put("standing", list);
        CompoundTag cycles = new CompoundTag();
        done.forEach((kind, cycle) -> cycles.putString(kind.toString(), cycle));
        tag.put("done", cycles);
        tag.put("gone", ids(gone));
        return tag;
    }

    private static ListTag ids(Collection<UUID> ids) {
        ListTag list = new ListTag();
        ids.forEach(id -> list.add(NbtUtils.createUUID(id)));
        return list;
    }

    private static List<UUID> ids(ListTag list) {
        return list.stream().map(NbtUtils::loadUUID).toList();
    }

    public static MovingState load(CompoundTag tag, HolderLookup.Provider registries) {
        MovingState state = new MovingState();
        for (Tag each : tag.getList("standing", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) each;
            ResourceLocation kind = ResourceLocation.tryParse(t.getString("kind")), dimension = ResourceLocation.tryParse(t.getString("dimension")),
                    template = ResourceLocation.tryParse(t.getString("template"));
            int[] b = t.getIntArray("box");
            if (kind == null || dimension == null || template == null || b.length != 6) {
                LOG.warn("A structure that changes place was saved broken and is left where it stands: {}", t.getString("kind"));
                continue;
            }
            Rotation rotation = Rotation.NONE;
            for (Rotation r : Rotation.values()) if (r.getSerializedName().equals(t.getString("rotation"))) rotation = r;
            state.standing.add(new Standing(kind, t.getString("cycle"), ResourceKey.create(Registries.DIMENSION, dimension), template,
                    BlockPos.of(t.getLong("origin")), rotation, new BoundingBox(b[0], b[1], b[2], b[3], b[4], b[5]),
                    ids(t.getList("occupants", Tag.TAG_INT_ARRAY)), Optional.of(t.getString("stays_without")).filter(s -> !s.isEmpty()), Before.load(t.getCompound("before"), registries.lookupOrThrow(Registries.BLOCK)),
                    t.getBoolean("whole")));
        }
        CompoundTag cycles = tag.getCompound("done");
        for (String kind : cycles.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(kind);
            if (id != null) state.done.put(id, cycles.getString(kind));
        }
        state.gone.addAll(ids(tag.getList("gone", Tag.TAG_INT_ARRAY)));
        return state;
    }
}
