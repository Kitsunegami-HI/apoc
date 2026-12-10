package dev.apoc.map;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Silhouettes on the server: sampled from a box of blocks, kept per world under an id (in
 * {@code data/apoc_map/silhouettes/<namespace>/<path>.sil}), and sent to clients that ask with the version they have.
 * Who samples what is up to the mod that uses it (ark: its hull, after placing or changing it).
 *
 * <p>Sampling reads only chunks that exist, as the terrain survey does: loaded ones on the main thread, saved ones from
 * disk on a background thread, and none whose region file is missing (asking for one would make an empty region file).
 * It never generates or loads a chunk into the level.
 */
@EventBusSubscriber(modid = ApocMap.MODID)
public final class Silhouettes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "apoc-map silhouettes");
        t.setDaemon(true);
        return t;
    });
    /** The silhouettes read or sampled so far. Ids nothing is stored under are not kept: clients choose what they ask for. */
    private static final Map<ResourceLocation, Silhouette> KNOWN = new ConcurrentHashMap<>();
    /** Requests per player in the current second, to keep a misbehaving client from making the server encode forever. */
    private static final Map<UUID, long[]> ASKED = new HashMap<>();
    private static final int MAX_ASKS_PER_SECOND = 8;

    private Silhouettes() {}

    /**
     * Samples a box of a level as the silhouette {@code id}, replacing what was stored under it. The future completes on
     * the main thread with what is stored afterwards: the same object, version and all, when nothing changed. Chunks
     * that were never generated count as empty; if one that exists cannot be read, the future fails and what was stored
     * stays, rather than a hull with a hole in it. Loaded chunks are read at once, on the calling (main) thread: make
     * the box fit the structure.
     *
     * @throws IllegalArgumentException if the box is wider, deeper or taller than {@link Silhouette#MAX_SIDE}, or the id
     *                                  does not make a file name
     */
    public static CompletableFuture<Silhouette> sample(ServerLevel level, BoundingBox box, ResourceLocation id) {
        if (box.getXSpan() > Silhouette.MAX_SIDE || box.getZSpan() > Silhouette.MAX_SIDE || box.getYSpan() > Silhouette.MAX_SIDE) {
            throw new IllegalArgumentException("a silhouette box is at most " + Silhouette.MAX_SIDE + " blocks each way: " + box);
        }
        if (!fileable(id)) throw new IllegalArgumentException("not a silhouette id: " + id);
        Silhouette.Builder builder = new Silhouette.Builder(box);
        MinecraftServer server = level.getServer();
        Path regions = DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region");
        int minY = level.getMinBuildHeight(), height = level.getHeight();
        List<CompletableFuture<Void>> reads = new ArrayList<>();
        for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
            for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
                LevelChunk loaded = level.getChunkSource().getChunkNow(cx, cz);
                if (loaded != null) {
                    scan(ChunkColumns.of(loaded), builder);
                } else if (Files.exists(regions.resolve("r." + (cx >> 5) + "." + (cz >> 5) + ".mca"))) {
                    int x = cx, z = cz;
                    reads.add(level.getChunkSource().chunkMap.read(new ChunkPos(x, z)).thenAcceptAsync(tag -> tag.ifPresent(t -> {
                        SavedChunk.Read read = SavedChunk.read(t, x, z, minY, height);
                        if (read.chunk() != null) scan(read.chunk(), builder);
                        else if (read.refusal() != SavedChunk.Refusal.NOT_FULL) {
                            throw new IllegalStateException("chunk " + x + "," + z + " could not be read: " + read.refusal());
                        }
                    }), DECODER));
                }
            }
        }
        return CompletableFuture.allOf(reads.toArray(CompletableFuture[]::new))
                .thenApplyAsync(v -> store(server, id, builder.build(0)), server);
    }

    /** What is stored under {@code id}, if anything. */
    public static Optional<Silhouette> get(MinecraftServer server, ResourceLocation id) {
        Silhouette known = KNOWN.get(id);
        if (known != null) return Optional.of(known);
        if (!fileable(id)) return Optional.empty();
        Optional<Silhouette> loaded = load(file(server, id));
        loaded.ifPresent(s -> KNOWN.put(id, s));
        return loaded;
    }

    /** Whether an id names a file inside the silhouettes' folder: ids may hold dots, and clients send them. */
    static boolean fileable(ResourceLocation id) {
        return !id.getNamespace().startsWith(".") && !id.getPath().startsWith("/") && !id.getPath().endsWith("/")
                && java.util.Arrays.stream(id.getPath().split("/")).noneMatch(part -> part.isEmpty() || part.startsWith("."));
    }

    /** Every block column of a chunk inside the box: its lowest and highest block with a map colour. */
    static void scan(ChunkColumns columns, Silhouette.Builder builder) {
        BoundingBox box = builder.box();
        BlockGetter getter = ChunkColumns.getter(columns);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int baseX = columns.chunkX() * 16, baseZ = columns.chunkZ() * 16;
        int floor = Math.max(box.minY(), columns.minY());
        for (int lz = 0; lz < 16; lz++) {
            int z = baseZ + lz;
            if (z < box.minZ() || z > box.maxZ()) continue;
            for (int lx = 0; lx < 16; lx++) {
                int x = baseX + lx;
                if (x < box.minX() || x > box.maxX()) continue;
                int ceiling = Math.min(box.maxY(), columns.surface(lx, lz) - 1);
                int low = Integer.MIN_VALUE;
                MapColor lowColour = MapColor.NONE;
                for (int y = floor; y <= ceiling; y++) {
                    MapColor c = colour(columns, getter, cursor, lx, y, lz, x, z);
                    if (c != MapColor.NONE) {
                        low = y;
                        lowColour = c;
                        break;
                    }
                }
                if (low == Integer.MIN_VALUE) continue;
                int high = low;
                for (int y = ceiling; y > low; y--) {
                    if (colour(columns, getter, cursor, lx, y, lz, x, z) != MapColor.NONE) {
                        high = y;
                        break;
                    }
                }
                builder.column(x, z, low, high, lowColour);
            }
        }
    }

    private static MapColor colour(ChunkColumns columns, BlockGetter getter, BlockPos.MutableBlockPos cursor, int lx, int y, int lz, int x, int z) {
        BlockState state = columns.state(lx, y, lz);
        return state.isAir() ? MapColor.NONE : state.getMapColor(getter, cursor.set(x, y, z));
    }

    private static Silhouette store(MinecraftServer server, ResourceLocation id, Silhouette fresh) {
        Optional<Silhouette> old = get(server, id);
        if (old.isPresent() && old.get().sameShape(fresh)) return old.get();
        Silhouette s = fresh.withVersion(old.map(o -> o.version() + 1).orElse(1L));
        Path file = file(server, id);
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, s.encode());
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.warn("apoc-map: silhouette {} could not be saved to {}", id, file, e);
        }
        KNOWN.put(id, s);
        return s;
    }

    private static Optional<Silhouette> load(Path file) {
        if (!Files.exists(file)) return Optional.empty();
        try {
            return Optional.of(Silhouette.decode(Files.readAllBytes(file)));
        } catch (IOException e) {
            LOG.warn("apoc-map: silhouette file {} could not be read; it counts as missing", file, e);
            return Optional.empty();
        }
    }

    static Path file(MinecraftServer server, ResourceLocation id) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ApocMap.MODID).resolve("silhouettes")
                .resolve(id.getNamespace()).resolve(id.getPath() + ".sil");
    }

    /** A client asks for a silhouette, saying which version it has. */
    static void request(ServerPlayer player, MapPayloads.RequestSilhouette p) {
        long second = player.serverLevel().getGameTime() / 20;
        long[] asked = ASKED.computeIfAbsent(player.getUUID(), u -> new long[2]);
        if (asked[0] != second) {
            asked[0] = second;
            asked[1] = 0;
        }
        if (++asked[1] > MAX_ASKS_PER_SECOND) return;
        Optional<Silhouette> s = get(player.server, p.id());
        MapPayloads.SilhouetteReply reply;
        if (s.isEmpty()) reply = MapPayloads.SilhouetteReply.without(p.id(), MapPayloads.Reply.EMPTY, 0);
        else if (s.get().version() == p.known()) reply = MapPayloads.SilhouetteReply.without(p.id(), MapPayloads.Reply.UNCHANGED, p.known());
        else reply = new MapPayloads.SilhouetteReply(p.id(), MapPayloads.Reply.DATA, s.get().version(), s.get().encode());
        PacketDistributor.sendToPlayer(player, reply);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        KNOWN.clear();
        ASKED.clear();
    }
}
