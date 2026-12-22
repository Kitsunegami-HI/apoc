package dev.apoc.anomaly.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyKind;
import dev.apoc.anomaly.field.EndlessCorridor;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.anomaly.field.Shape;
import dev.apoc.anomaly.marker.AnomalyMarker;
import dev.apoc.anomaly.marker.AnomalyMarkerBlockEntity;
import dev.apoc.anomaly.marker.Markers;
import dev.apoc.anomaly.marker.RelicMarkerBlockEntity;
import dev.apoc.anomaly.place.FloatingPiece;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The buildings of anomalies: whatever structure this mod has is looked through, whoever adds it. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class PlaceGameTests {
    /** How wide one may be, by how it sits on the ground (design doc): in apoc-ark they are put down and taken away in a tick or so each. */
    private static final Map<String, Integer> WIDEST = Map.of("flat", 16, "dug", 24, "floating", 48);
    /** The author's own data beside a relic marker's place in the world. */
    private static final Set<String> OF_A_RELIC_MARKER = Set.of("id", "loot", "chance");

    private PlaceGameTests() {}

    /** Every structure of this mod but the tests' rooms. */
    private static List<ResourceLocation> structures(MinecraftServer server) {
        return server.getResourceManager().listResources("structure", p -> p.getNamespace().equals(ApocAnomaly.MODID) && p.getPath().endsWith(".nbt")).keySet().stream()
                .map(p -> p.withPath(p.getPath().substring("structure/".length(), p.getPath().length() - ".nbt".length())))
                .filter(p -> !p.getPath().startsWith("gametest/")).sorted().toList();
    }

    private static CompoundTag file(MinecraftServer server, ResourceLocation structure) throws IOException {
        try (InputStream in = server.getResourceManager().open(structure.withPath(p -> "structure/" + p + ".nbt"))) {
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
    }

    private static boolean isOne(Registry<?> registry, String id) {
        ResourceLocation name = ResourceLocation.tryParse(id);
        return name != null && (registry.containsKey(name) || elsewhere(name));
    }

    /** Another mod of the pack's that is not here: the script that built it has to see to its names itself. */
    private static boolean elsewhere(ResourceLocation name) {
        return name.getNamespace().startsWith("apoc_") && !ModList.get().isLoaded(name.getNamespace());
    }

    /** Whether there is such a block, with such properties. */
    private static boolean isOne(CompoundTag state) {
        if (!isOne(BuiltInRegistries.BLOCK, state.getString("Name"))) return false;
        if (elsewhere(ResourceLocation.parse(state.getString("Name")))) return true;
        StateDefinition<Block, BlockState> of = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(state.getString("Name"))).getStateDefinition();
        CompoundTag properties = state.getCompound("Properties");
        return properties.getAllKeys().stream().allMatch(key -> of.getProperty(key) != null && of.getProperty(key).getValue(properties.getString(key)).isPresent());
    }

    /**
     * What each says can be done: its blocks are all of the game's, its anomaly markers ask for anomalies there are, its relic
     * markers for loot tables there are, both with nothing misspelt, and its floating pieces can be read.
     */
    @GameTest(template = "gametest/empty")
    public static void allTheirDataWillDo(GameTestHelper h) throws IOException {
        ServerLevel level = h.getLevel();
        DynamicOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        HolderLookup.RegistryLookup<AnomalyKind> kinds = level.registryAccess().lookupOrThrow(AnomalyKind.KEY);
        List<String> wrong = new ArrayList<>();
        List<ResourceLocation> all = structures(level.getServer());
        h.assertTrue(!all.isEmpty(), "no structures found");
        for (ResourceLocation id : all) {
            // As it is in the file: read as a structure, a block there is none of is air already.
            CompoundTag saved = file(level.getServer(), id);
            for (Tag of : saved.getList("palette", Tag.TAG_COMPOUND)) if (!isOne((CompoundTag) of)) wrong.add(id + ": block " + of);
            for (Tag b : saved.getList("blocks", Tag.TAG_COMPOUND)) {
                CompoundTag data = ((CompoundTag) b).getCompound("nbt").copy();
                String where = id + " at " + ((CompoundTag) b).getList("pos", Tag.TAG_INT) + ": ";
                if (!data.isEmpty() && !isOne(BuiltInRegistries.BLOCK_ENTITY_TYPE, data.getString("id"))) wrong.add(where + "data of " + data.getString("id"));
                if (data.getString("id").equals("apoc_anomaly:anomaly_marker")) {
                    data.remove("id");
                    AnomalyMarker marker = AnomalyMarker.CODEC.parse(NbtOps.INSTANCE, data).resultOrPartial(e -> wrong.add(where + e)).orElse(AnomalyMarker.NONE);
                    if (marker.anomaly().isEmpty()) wrong.add(where + "a marker for no anomaly");
                    for (AnomalyMarker.One one : marker.anomaly()) if (kinds.get(ResourceKey.create(AnomalyKind.KEY, one.id())).isEmpty()) wrong.add(where + "no anomaly " + one.id());
                    usable(marker).ifPresent(e -> wrong.add(where + e));
                    if (marker.grounded()) onTheGround(marker, kinds, blocks(saved), pos(b)).ifPresent(e -> wrong.add(where + e));
                    CompoundTag again = (CompoundTag) AnomalyMarker.CODEC.encodeStart(NbtOps.INSTANCE, marker).getOrThrow();
                    // What is as without it is not written, so only what nothing reads is looked for.
                    Set<String> known = Set.of("anomaly", "chance", "at", "radius", "height", "area", "route", "exit", "grounded");
                    for (String key : data.getAllKeys()) if (!known.contains(key) && !again.contains(key)) wrong.add(where + "nothing reads " + key);
                } else if (data.getString("id").equals("apoc_anomaly:relic_marker")) {
                    ResourceLocation loot = ResourceLocation.parse(data.contains("loot") ? data.getString("loot") : RelicMarkerBlockEntity.RELICS);
                    if (level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, loot)) == LootTable.EMPTY) wrong.add(where + "no loot table " + loot);
                    for (String key : data.getAllKeys()) if (!OF_A_RELIC_MARKER.contains(key)) wrong.add(where + "nothing reads " + key);
                }
            }
            for (Tag e : saved.getList("entities", Tag.TAG_COMPOUND)) {
                CompoundTag data = ((CompoundTag) e).getCompound("nbt");
                if (!isOne(BuiltInRegistries.ENTITY_TYPE, data.getString("id"))) wrong.add(id + ": entity " + data.getString("id"));
                if (data.getString("id").equals("apoc_anomaly:floating_piece"))
                    FloatingPiece.Piece.CODEC.parse(ops, data.getCompound("Piece")).error().ifPresent(m -> wrong.add(id + " at " + ((CompoundTag) e).get("pos") + ": " + m.message()));
            }
        }
        h.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        h.succeed();
    }

    /** What a marker lacks for one of those it may bring to do anything; empty if nothing. */
    private static Optional<String> usable(AnomalyMarker marker) {
        for (AnomalyMarker.One one : marker.anomaly()) {
            if (one.id().equals(ApocAnomaly.id("black_cloud")) && marker.exit().isEmpty()) return Optional.of("a black cloud without an exit");
            if (!one.id().equals(ApocAnomaly.id("endless_corridor"))) continue;
            // As it would be with the marker's own floor at 0.
            Optional<AABB> area = marker.area().map(c -> new AABB(Vec3.atLowerCornerOf(c.get(0)), Vec3.atLowerCornerOf(c.get(1))).inflate(0.5, 0, 0.5).expandTowards(0, 1, 0));
            List<String> lacks = new ArrayList<>();
            EndlessCorridor.Line.of(marker.at(), new Placement(0, 0, area, List.of(), marker.exit()), lacks::add);
            if (!lacks.isEmpty()) return Optional.of("an endless corridor that " + lacks.getFirst());
        }
        return Optional.empty();
    }

    /**
     * Why a grounded one could not stand on the ground under its building: it is no column, or something of the building's own
     * is straight below it, which is where it would stand.
     */
    private static Optional<String> onTheGround(AnomalyMarker marker, HolderLookup.RegistryLookup<AnomalyKind> kinds, Map<BlockPos, BlockState> blocks, BlockPos at) {
        for (AnomalyMarker.One one : marker.anomaly()) {
            if (kinds.get(ResourceKey.create(AnomalyKind.KEY, one.id())).filter(k -> k.value().shape().form() == Shape.Form.COLUMN).isEmpty()) return Optional.of(one.id() + " is grounded, and no column");
        }
        // Its foot goes straight down, whichever way the building is turned: only one over its own marker is still over it then.
        if (marker.at().x != 0 || marker.at().z != 0) return Optional.of("a grounded column beside its marker");
        for (int y = 0; y < at.getY(); y++) if (blocks.containsKey(at.atY(y)) && AnomalyMarkerBlockEntity.stops(blocks.get(at.atY(y)))) return Optional.of("a grounded column over " + blocks.get(at.atY(y)) + " of its own");
        return Optional.empty();
    }

    private static BlockPos pos(Tag block) {
        ListTag pos = ((CompoundTag) block).getList("pos", Tag.TAG_INT);
        return new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2));
    }

    /** All the blocks in the file of a structure. */
    private static Map<BlockPos, BlockState> blocks(CompoundTag saved) {
        List<BlockState> palette = saved.getList("palette", Tag.TAG_COMPOUND).stream().map(s -> NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) s)).toList();
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (Tag b : saved.getList("blocks", Tag.TAG_COMPOUND)) blocks.put(pos(b), palette.get(((CompoundTag) b).getInt("state")));
        return blocks;
    }

    /** Those apoc-ark puts down and takes away again are no larger than it can in a moment, and all there. */
    @GameTest(template = "gametest/empty")
    public static void noneThatMovesIsTooLarge(GameTestHelper h) throws IOException {
        MinecraftServer server = h.getLevel().getServer();
        Map<ResourceLocation, Resource> kinds = server.getResourceManager().listResources("apoc_ark/moving_structure", p -> p.getNamespace().equals(ApocAnomaly.MODID));
        h.assertTrue(!kinds.isEmpty(), "none found");
        for (Map.Entry<ResourceLocation, Resource> kind : kinds.entrySet()) {
            JsonObject data;
            try (InputStreamReader in = new InputStreamReader(kind.getValue().open(), StandardCharsets.UTF_8)) {
                data = JsonParser.parseReader(in).getAsJsonObject();
            }
            int widest = WIDEST.get(data.get("footing").getAsString());
            data.getAsJsonArray("templates").forEach(t -> {
                StructureTemplate template = h.getLevel().getStructureManager().get(ResourceLocation.parse(t.getAsString())).orElse(null);
                h.assertTrue(template != null, kind.getKey() + ": no structure " + t);
                Vec3i size = template.getSize();
                h.assertTrue(Math.max(size.getX(), size.getZ()) <= widest && size.getY() <= 48, t + " is " + size + ", " + widest + " at most");
            });
        }
        h.succeed();
    }

    /** One put down, turned any way: its anomaly is there, over the middle, and its pieces hang where they were built. */
    @GameTest(template = "gametest/field", skyAccess = true, timeoutTicks = 60)
    public static void aSpotBringsItsAnomalyAndItsPieces(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        StructureTemplate spot = level.getStructureManager().get(ApocAnomaly.id("spot/crusher_0")).orElseThrow();
        int pieces = spot.save(new CompoundTag()).getList("entities", Tag.TAG_COMPOUND).size();
        BlockPos corner = h.absolutePos(new BlockPos(2, 1, 2));
        var sequence = h.startSequence();
        for (Rotation turn : Rotation.values()) {
            AABB box = AABB.encapsulatingFullBlocks(corner, corner.offset(12, 13, 12));
            sequence.thenExecute(() -> spot.placeInWorld(level, spot.getZeroPositionWithTransform(corner, net.minecraft.world.level.block.Mirror.NONE, turn), corner,
                    new StructurePlaceSettings().setRotation(turn), level.getRandom(), Block.UPDATE_ALL)).thenIdle(3).thenExecute(() -> {
                AnomalyMarkerBlockEntity marker = null;
                for (BlockPos p : BlockPos.betweenClosed(corner, corner.offset(12, 13, 12))) if (level.getBlockEntity(p) instanceof AnomalyMarkerBlockEntity m) marker = m;
                AnomalyEntity one = marker == null ? null : marker.one();
                h.assertTrue(one != null && one.position().distanceTo(corner.getCenter().add(6, 1.9, 6)) < 0.6, "turned " + turn + ", its anomaly is at " + (one == null ? null : one.position().subtract(corner.getCenter())));
                List<FloatingPiece> found = level.getEntitiesOfClass(FloatingPiece.class, box);
                h.assertTrue(pieces > 0 && found.size() == pieces && found.stream().allMatch(p -> p.piece().isPresent()), "turned " + turn + ", pieces: " + found.size() + " of " + pieces);
                h.assertTrue(found.stream().noneMatch(p -> p.hurt(level.damageSources().explosion(null, null), 100)) && found.stream().allMatch(FloatingPiece::isAlive), "a piece can be broken");
                found.forEach(FloatingPiece::discard);
                for (BlockPos p : BlockPos.betweenClosed(corner, corner.offset(12, 13, 12))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }).thenIdle(2);
        }
        sequence.thenSucceed();
    }
}
