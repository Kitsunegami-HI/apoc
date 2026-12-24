package dev.apoc.mobs.crow;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.mobs.MobsConfig;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Over which places of the world flocks circle: files in {@code data/<namespace>/apoc_mobs/crow_flock/}, so that a new place
 * needs no code. Each says of which structures, or that of towns, and how many in a hundred have one ({@code chance}); which
 * they are follows from the seed. A flock is put there once, as the chunk its place begins in is made; for a town that is
 * {@link #heart}.
 */
public final class FlockPlaces {
    /**
     * @param structures the structures it goes over: an id, or a tag with {@code #}. Those that are not there are no error
     * @param towns      it goes over towns ({@link #heart})
     * @param at         where the marker is: x and z from the middle of the structure's first piece, as the world lies, and y from
     *                   the lowest of it; {@code "middle"} for just there. Of a town: from the street in the middle of that chunk
     */
    public record Rule(Optional<String> structures, boolean towns, BlockPos at, CrowFlock.Settings settings, float chance) {
        private static final Codec<BlockPos> AT = Codec.either(BlockPos.CODEC, Codec.STRING.validate(s -> s.equals("middle") ? DataResult.success(s) : DataResult.error(() -> "no place: " + s)))
                .xmap(e -> e.map(p -> p, s -> BlockPos.ZERO), Either::left);
        public static final Codec<Rule> CODEC = RecordCodecBuilder.<Rule>create(i -> i.group(
                Codec.STRING.optionalFieldOf("structures").forGetter(Rule::structures),
                Codec.BOOL.optionalFieldOf("towns", false).forGetter(Rule::towns),
                AT.optionalFieldOf("at", BlockPos.ZERO).forGetter(Rule::at),
                CrowFlock.Settings.CODEC.forGetter(Rule::settings),
                Codec.floatRange(0, 1).optionalFieldOf("chance", 1F).forGetter(Rule::chance)
        ).apply(i, Rule::new)).validate(r -> r.structures.isEmpty() && !r.towns ? DataResult.error(() -> "neither structures nor towns") : DataResult.success(r));

        boolean of(Holder<Structure> structure) {
            return structures.map(s -> {
                ResourceLocation id = ResourceLocation.tryParse(s.startsWith("#") ? s.substring(1) : s);
                return id != null && (s.startsWith("#") ? structure.is(TagKey.create(Registries.STRUCTURE, id)) : structure.is(ResourceKey.create(Registries.STRUCTURE, id)));
            }).orElse(false);
        }
    }

    public static final CodecJsonLoader<Rule> LOADER = new CodecJsonLoader<>("apoc_mobs/crow_flock", Rule.CODEC) {};

    /** What chunks just made begin with, till the level ticks: nothing is to be put into a level from the loading of a chunk. */
    private record Made(ResourceKey<Level> level, ChunkPos chunk, List<StructureStart> starts) {}

    private static final Queue<Made> MADE = new ArrayDeque<>();
    /** The hearts of the towns asked for so far, by level and town. */
    private static final Map<String, ChunkPos> HEARTS = new HashMap<>();

    private FlockPlaces() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event) -> {
            if (!event.isNewChunk() || !(event.getLevel() instanceof ServerLevel level) || LOADER.entries().isEmpty() || !MobsConfig.crowFlocks()) return;
            ChunkAccess chunk = event.getChunk();
            List<StructureStart> starts = chunk.getAllStarts().values().stream().filter(StructureStart::isValid).toList();
            MADE.add(new Made(level.dimension(), chunk.getPos(), starts));
        });
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post event) -> {
            if (MADE.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
            for (int left = MADE.size(); left > 0; left--) {
                Made made = MADE.remove();
                if (made.level.equals(level.dimension())) made(level, made.chunk, made.starts);
                else MADE.add(made);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            MADE.clear();
            HEARTS.clear();
        });
    }

    /** The flocks a chunk just made begins: of the structures that start in it, and of the town whose heart it is. */
    public static void made(ServerLevel level, ChunkPos chunk, List<StructureStart> starts) {
        for (Map.Entry<ResourceLocation, Rule> e : LOADER.entries().entrySet()) {
            Rule rule = e.getValue();
            if (rule.structures.isPresent()) for (StructureStart start : starts) over(level, e.getKey(), rule, start);
            if (rule.towns && TownQuery.get().isTown(level, chunk)) {
                TownQuery.get().town(level, chunk).filter(t -> heart(level, t).equals(chunk)).ifPresent(t -> town(level, e.getKey(), rule, t.centre(), chunk));
            }
        }
    }

    /**
     * The chunk of {@code town} nearest to its centre that lies in the thick of it, with town all round; if there is none, the
     * nearest that is town at all. The centre itself may lie in a bay. Asks for no chunk.
     */
    public static ChunkPos heart(ServerLevel level, TownQuery.Town town) {
        return HEARTS.computeIfAbsent(level.dimension().location() + " " + town.id(), k -> {
            ChunkPos c = town.centre(), first = null;
            Map<ChunkPos, Boolean> land = new HashMap<>();
            Predicate<ChunkPos> its = p -> land.computeIfAbsent(p, q -> TownQuery.get().town(level, q).filter(t -> t.centre().equals(c)).isPresent());
            // From the centre outwards, and no further than need be.
            for (ChunkPos p : ChunkPos.rangeClosed(c, town.radius() / 16 + 1).sorted(Comparator.comparingInt((ChunkPos p) -> p.distanceSquared(c)).thenComparingInt(p -> p.x).thenComparingInt(p -> p.z)).toList()) {
                if (!its.test(p)) continue;
                if (ChunkPos.rangeClosed(p, 1).allMatch(its)) return p;
                if (first == null) first = p;
            }
            return first == null ? c : first;
        });
    }

    private static void over(ServerLevel level, ResourceLocation id, Rule rule, StructureStart start) {
        Registry<Structure> all = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        if (!rule.of(all.wrapAsHolder(start.getStructure())) || start.getPieces().isEmpty()) return;
        if (!has(level, id, start.getChunkPos(), rule.chance)) return;
        // Its first piece, not all of it: a path led to it draws the middle of the whole far off.
        BoundingBox box = start.getPieces().getFirst().getBoundingBox();
        BlockPos middle = box.getCenter().atY(box.minY()).offset(rule.at);
        CrowFlock.place(level, Vec3.atBottomCenterOf(middle), rule.settings, dice(level, id, start.getChunkPos()).nextInt(), true);
    }

    private static void town(ServerLevel level, ResourceLocation id, Rule rule, ChunkPos centre, ChunkPos heart) {
        if (!has(level, id, centre, rule.chance)) return;
        // The street, not the roof: the lowest there is in the chunk.
        int low = Integer.MAX_VALUE;
        for (int x = 0; x < 16; x += 3) for (int z = 0; z < 16; z += 3) low = Math.min(low, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, heart.getMinBlockX() + x, heart.getMinBlockZ() + z));
        CrowFlock.place(level, Vec3.atBottomCenterOf(heart.getMiddleBlockPosition(low).offset(rule.at)), rule.settings, dice(level, id, centre).nextInt(), true);
    }

    /** Whether the place that begins in chunk {@code at} (a town: its centre) is one of the {@code chance} in one that {@code rule} gives a flock. */
    public static boolean has(ServerLevel level, ResourceLocation rule, ChunkPos at, float chance) {
        RandomSource dice = dice(level, rule, at);
        dice.nextInt();
        return dice.nextFloat() < chance;
    }

    /** The same for the same place of the same world, whenever it is made. */
    private static RandomSource dice(ServerLevel level, ResourceLocation rule, ChunkPos at) {
        long mixed = level.getSeed() ^ rule.toString().hashCode() * 0x9E3779B97F4A7C15L ^ at.x * 0x4F9939F508L ^ at.z * 0x1EF1565BD5L;
        return RandomSource.create(mixed);
    }
}
