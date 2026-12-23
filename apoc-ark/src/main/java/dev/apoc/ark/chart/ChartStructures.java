package dev.apoc.ark.chart;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.lib.region.RegionPos;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * The structures the chart marks: noted as the chunks they start in load on the surface (which is when the ground is
 * generated, pre-generated or walked over, so where it has been surveyed), kept with that dimension
 * ({@code data/apoc_ark_chart.dat}). Never looked for: what nobody has generated is not on the chart. Those in the
 * structure tag {@code #apoc_ark:not_charted} (what lies underground, out of sight from the sky) are left out, and so are
 * those in {@code #apoc_ark:unmarked}, too small to be worth a mark; those in {@code #apoc_ark:unnamed} have one that says
 * only that something is there. The latter two are for the chart alone: what moves keeps off them as off any other. Chunks
 * generated before apoc-ark noted anything show theirs once they load again.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ChartStructures extends SavedData {
    private static final String NAME = "apoc_ark_chart";
    private static final Factory<ChartStructures> FACTORY = new Factory<>(ChartStructures::new, ChartStructures::load, null);
    public static final TagKey<Structure> NOT_CHARTED = TagKey.create(Registries.STRUCTURE, ApocArk.id("not_charted")), UNMARKED = TagKey.create(Registries.STRUCTURE, ApocArk.id("unmarked")), UNNAMED = TagKey.create(Registries.STRUCTURE, ApocArk.id("unnamed"));
    /** What an unnamed one is noted as. */
    public static final ResourceLocation SOMETHING = ApocArk.id("something");

    /** A structure on the chart: which, and the middle of where it stands. */
    public record Mark(ResourceLocation structure, int x, int z) {}

    /** By the chunk each starts in, so one loading again is noted once. */
    private final Map<Long, List<Mark>> starts = new LinkedHashMap<>();

    private ChartStructures() {}

    public static ChartStructures of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (!level.dimension().equals(ArkConfig.ship().surface())) return;
        if (level.getServer().isSameThread()) loaded(level, chunk);
        else level.getServer().execute(() -> loaded(level, chunk));
    }

    /**
     * {@code chunk} has loaded: its structures are noted, and with none, any noted there before go (a chunk regenerated,
     * or changed by another mod). Most chunks have none and never had: nothing is read or written for them.
     */
    public static void loaded(ServerLevel level, LevelChunk chunk) {
        if (!chunk.getAllStarts().isEmpty()) note(level, chunk);
        else of(level).put(chunk.getPos(), List.of());
    }

    /** Notes the structures starting in {@code chunk}, as they are now. */
    public static void note(ServerLevel level, LevelChunk chunk) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<Mark> marks = new ArrayList<>();
        for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
            StructureStart start = e.getValue();
            if (!start.isValid()) continue;
            Optional<ResourceKey<Structure>> key = registry.getResourceKey(e.getKey());
            if (key.isEmpty()) continue;
            Holder<Structure> its = registry.getHolderOrThrow(key.get());
            if (its.is(NOT_CHARTED) || its.is(UNMARKED)) continue;
            BoundingBox box = start.getBoundingBox();
            marks.add(new Mark(its.is(UNNAMED) ? SOMETHING : key.get().location(), (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2));
        }
        of(level).put(chunk.getPos(), marks);
    }

    private void put(ChunkPos chunk, List<Mark> marks) {
        if (marks.isEmpty() && !starts.containsKey(chunk.toLong())) return;
        List<Mark> had = marks.isEmpty() ? starts.remove(chunk.toLong()) : starts.put(chunk.toLong(), List.copyOf(marks));
        if (!marks.equals(had == null ? List.of() : had)) setDirty();
    }

    /** The structures noted that start in {@code region}. */
    public List<Mark> in(RegionPos region) {
        int size = RegionPos.sizeChunks();
        List<Mark> out = new ArrayList<>();
        starts.forEach((chunk, marks) -> {
            if (RegionPos.ofChunk(ChunkPos.getX(chunk), ChunkPos.getZ(chunk), size).equals(region)) out.addAll(marks);
        });
        return out;
    }

    /** The structures noted whose middles are within {@code radius} of {@code x, z} along x and along z. */
    public List<Mark> near(int x, int z, int radius) {
        List<Mark> out = new ArrayList<>();
        starts.values().forEach(marks -> marks.stream().filter(m -> Math.abs(m.x() - x) <= radius && Math.abs(m.z() - z) <= radius).forEach(out::add));
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        starts.forEach((chunk, marks) -> {
            for (Mark m : marks) {
                CompoundTag t = new CompoundTag();
                t.putLong("chunk", chunk);
                t.putString("structure", m.structure().toString());
                t.putIntArray("at", new int[] {m.x(), m.z()});
                list.add(t);
            }
        });
        tag.put("structures", list);
        return tag;
    }

    static ChartStructures load(CompoundTag tag, HolderLookup.Provider registries) {
        ChartStructures data = new ChartStructures();
        for (Tag t : tag.getList("structures", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ResourceLocation id = ResourceLocation.tryParse(c.getString("structure"));
            int[] at = c.getIntArray("at");
            if (id == null || at.length != 2) continue;
            data.starts.computeIfAbsent(c.getLong("chunk"), k -> new ArrayList<>()).add(new Mark(id, at[0], at[1]));
        }
        data.starts.replaceAll((k, v) -> List.copyOf(v));
        return data;
    }
}
