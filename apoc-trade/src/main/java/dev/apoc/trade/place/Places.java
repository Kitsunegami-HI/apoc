package dev.apoc.trade.place;

import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.trade.ApocTrade;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Which buildings there are, noted as the chunks they start in load (so when the ground is made, or loads again), kept
 * with each dimension ({@code data/apoc_trade_places.dat}). Never looked for: asking where the nearest one is loads no
 * chunk and makes none, and what nobody has generated is not there. The ark's landing area is generated whole before the
 * ark moors, so of that the notes are complete: a building that begins in a chunk outside it and reaches in is noted by the
 * chunks it reaches.
 *
 * <p>The structures that start in a chunk are noted at once, those that only reach it in the ticks after. A town's buildings ({@link TownQuery}) take a while to work out, so the chunks wait
 * in a queue, a few a tick, each once while the server runs. Those that change place ({@link MovingStructures}) are not
 * noted but asked for: they come and go.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Places extends SavedData {
    private static final String NAME = "apoc_trade_places";
    private static final Factory<Places> FACTORY = new Factory<>(Places::new, Places::load, null);
    /** How many chunks a tick are looked at for a town's building. */
    private static final int LOTS_PER_TICK = 8;
    /** How far apart, in blocks, two templates of a structure may stand and be one building. */
    private static final int APART = 16;
    /** How long an answer to {@link #find} holds, in ticks. */
    private static final int HOLDS = 20;

    /** By the chunk each starts in, so one loading again is noted once. */
    private final Map<Long, List<Site>> starts = new HashMap<>(), lots = new HashMap<>();
    /** The chunks to look at for a town's building, and those looked at since the server started. */
    private final LongArrayFIFOQueue waiting = new LongArrayFIFOQueue();
    private final LongOpenHashSet looked = new LongOpenHashSet();
    /** The chunks where something starts that reaches into one that has loaded, to look at; and those looked at so. */
    private final LongArrayFIFOQueue reaching = new LongArrayFIFOQueue();
    private final LongOpenHashSet reached = new LongOpenHashSet();

    private record Answer(int tick, Optional<Site> site) {}

    /** By the place as it was loaded; forgotten with a /reload. */
    private static final Map<Place, Answer> ANSWERS = new IdentityHashMap<>();

    private Places() {}

    public static Places of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    // --- noting

    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        if (level.getServer().isSameThread()) loaded(level, chunk);
        else level.getServer().execute(() -> loaded(level, chunk));
    }

    /** {@code chunk} has loaded: what starts in it is noted, and what was noted there before and is not there now goes. */
    public static void loaded(ServerLevel level, LevelChunk chunk) {
        Places places = of(level);
        long pos = chunk.getPos().toLong();
        if (!chunk.getAllStarts().isEmpty() || places.starts.containsKey(pos)) places.put(places.starts, pos, starting(level, chunk));
        // Not looked at from here: another chunk asked for while this one loads may never come.
        chunk.getAllReferences().values().forEach(from -> from.forEach((long start) -> {
            if (start != pos && !places.starts.containsKey(start) && places.reached.add(start)) places.reaching.enqueue(start);
        }));
        if (TownQuery.get() != TownQuery.ABSENT && places.looked.add(pos)) places.waiting.enqueue(pos);
    }

    /** Has {@code chunk} looked at for a town's building again: for GameTests, whose houses come and go. */
    public void lookAgain(ChunkPos chunk) {
        waiting.enqueue(chunk.toLong());
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Places places = of(level);
        for (int i = 0; i < LOTS_PER_TICK && !places.waiting.isEmpty(); i++) places.look(level, new ChunkPos(places.waiting.dequeueLong()));
        // One a tick: its start may have to be read from the disk. It is there, for what reaches out of it is.
        if (!places.reaching.isEmpty()) {
            long pos = places.reaching.dequeueLong();
            if (!places.starts.containsKey(pos)) places.put(places.starts, pos, starting(level, level.getChunk(ChunkPos.getX(pos), ChunkPos.getZ(pos), ChunkStatus.STRUCTURE_STARTS)));
        }
    }

    /** Notes the town's building {@code chunk} is a part of by its north-western chunk, which may be outside what is made. */
    private void look(ServerLevel level, ChunkPos chunk) {
        TownQuery.Building b = TownQuery.get().building(level, chunk).orElse(null);
        if (b == null) {
            put(lots, chunk.toLong(), List.of());
            return;
        }
        ChunkPos corner = b.corner();
        BoundingBox box = new BoundingBox(corner.getMinBlockX(), level.getMinBuildHeight(), corner.getMinBlockZ(),
                corner.getMinBlockX() + 16 * b.width() - 1, level.getMaxBuildHeight() - 1, corner.getMinBlockZ() + 16 * b.depth() - 1);
        put(lots, corner.toLong(), List.of(Site.whole(level.dimension(), Site.Kind.BUILDING, b.id(), box)));
    }

    private void put(Map<Long, List<Site>> where, long chunk, List<Site> sites) {
        List<Site> had = sites.isEmpty() ? where.remove(chunk) : where.put(chunk, sites);
        if (!sites.equals(had == null ? List.of() : had)) setDirty();
    }

    /** The structures starting in {@code chunk}, as they stand. */
    private static List<Site> starting(ServerLevel level, ChunkAccess chunk) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<Site> out = new ArrayList<>();
        for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
            ResourceLocation id = registry.getKey(e.getKey());
            if (id != null && e.getValue().isValid()) out.add(site(level, id, e.getValue()));
        }
        return List.copyOf(out);
    }

    /**
     * {@code start}, a structure {@code id}: how its first piece lies, and the blocks of the pieces that are the building.
     * Those are its templates, the first and what stands together with it: not the road that leads to one of apoc-land's
     * places, nor what lies by the way far off from it. Of one that has no templates (a railway) all the pieces are.
     */
    public static Site site(ServerLevel level, ResourceLocation id, StructureStart start) {
        StructurePiece first = start.getPieces().getFirst();
        List<BoundingBox> parts = drawn(first) ? together(start.getPieces()) : start.getPieces().stream().map(StructurePiece::getBoundingBox).toList();
        BlockPos corner;
        Optional<ResourceLocation> template = Optional.empty();
        if (first instanceof PoolElementStructurePiece piece) {
            corner = piece.getPosition();
        } else if (first instanceof TemplateStructurePiece piece) {
            corner = piece.templatePosition();
            // It keeps the name to itself, but for the tag it is saved as.
            template = Optional.ofNullable(ResourceLocation.tryParse(piece.createTag(StructurePieceSerializationContext.fromLevel(level)).getString("Template")));
        } else {
            BoundingBox box = BoundingBox.encapsulatingBoxes(parts).orElseThrow();
            return new Site(level.dimension(), Site.Kind.STRUCTURE, id, parts, new BlockPos(box.minX(), box.minY(), box.minZ()), Rotation.NONE, template);
        }
        return new Site(level.dimension(), Site.Kind.STRUCTURE, id, parts, corner, first.getRotation(), template);
    }

    private static boolean drawn(StructurePiece piece) {
        return piece instanceof PoolElementStructurePiece || piece instanceof TemplateStructurePiece;
    }

    /** The templates among {@code pieces} that are no further than {@link #APART} from the first, or from one that is not. */
    private static List<BoundingBox> together(List<StructurePiece> pieces) {
        List<BoundingBox> out = new ArrayList<>(List.of(pieces.getFirst().getBoundingBox()));
        List<BoundingBox> rest = new ArrayList<>(pieces.stream().skip(1).filter(Places::drawn).map(StructurePiece::getBoundingBox).toList());
        for (int i = 0; i < out.size(); i++) {
            BoundingBox near = out.get(i).inflatedBy(APART);
            List<BoundingBox> joined = rest.stream().filter(near::intersects).toList();
            out.addAll(joined);
            rest.removeAll(joined);
        }
        return List.copyOf(out);
    }

    // --- finding

    /** The one of {@code place} nearest the ark's anchorage, of those in its landing area; none without an ark. */
    public static Optional<Site> find(MinecraftServer server, Place place) {
        int now = server.getTickCount();
        Answer last = ANSWERS.get(place);
        if (last != null && now - last.tick >= 0 && now - last.tick < HOLDS) return last.site;
        Optional<Site> found = all(server, place).stream().findFirst();
        ANSWERS.put(place, new Answer(now, found));
        return found;
    }

    /** All of {@code place} in the ark's landing area, the nearest its anchorage first. */
    public static List<Site> all(MinecraftServer server, Place place) {
        GlobalPos anchorage = ArkQuery.get().anchorage(server).orElse(null);
        BoundingBox area = ArkQuery.get().landingArea(server).orElse(null);
        ServerLevel surface = anchorage == null ? null : server.getLevel(anchorage.dimension());
        if (surface == null || area == null) return List.of();
        List<Site> found = new ArrayList<>();
        Places places = of(surface);
        if (!place.structures().isEmpty()) {
            Registry<Structure> registry = surface.registryAccess().registryOrThrow(Registries.STRUCTURE);
            places.starts.values().forEach(sites -> sites.forEach(s -> {
                if (!in(area, s)) return;
                Holder<Structure> structure = registry.getHolder(s.what()).orElse(null);
                if (structure != null && place.is(structure)) found.add(s);
            }));
        }
        if (!place.buildings().isEmpty()) {
            places.lots.values().forEach(sites -> sites.forEach(s -> {
                if (in(area, s) && place.isBuilding(s.what())) found.add(s);
            }));
        }
        if (!place.moving().isEmpty()) {
            for (MovingStructures.Standing s : MovingStructures.get().standing(surface)) {
                Site site = moving(surface, s);
                if (place.moving().contains(s.kind()) && in(area, site)) found.add(site);
            }
        }
        BlockPos from = anchorage.pos();
        found.sort(Comparator.<Site>comparingDouble(s -> flat(s.middle(), from)).thenComparing(s -> s.middle().asLong()));
        return found;
    }

    private static Site moving(ServerLevel level, MovingStructures.Standing s) {
        return Site.whole(level.dimension(), Site.Kind.MOVING, s.kind(), s.box());
    }

    private static double flat(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    private static boolean in(BoundingBox area, Site site) {
        BlockPos middle = site.middle();
        return area.minX() <= middle.getX() && middle.getX() <= area.maxX() && area.minZ() <= middle.getZ() && middle.getZ() <= area.maxZ();
    }

    /** Where the building somebody was sent to is, as things stand. */
    public enum Stands {
        /** In the ark's landing area. */
        HERE,
        /** The ark has moored elsewhere. */
        AWAY,
        /** It is not there any more: one that changes place has gone. */
        GONE
    }

    public static Stands stands(MinecraftServer server, Site site) {
        if (site.kind() == Site.Kind.MOVING) {
            ServerLevel level = server.getLevel(site.dimension());
            if (level == null || MovingStructures.get().standing(level).stream().noneMatch(s -> s.kind().equals(site.what()) && s.box().equals(site.box()))) return Stands.GONE;
        }
        boolean surface = ArkQuery.get().anchorage(server).map(GlobalPos::dimension).filter(site.dimension()::equals).isPresent();
        return surface && ArkQuery.get().landingArea(server).filter(area -> in(area, site)).isPresent() ? Stands.HERE : Stands.AWAY;
    }

    /** Forgets what was answered: with a /reload, and for GameTests, which move the ark about within a tick. */
    public static void forget() {
        ANSWERS.clear();
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        forget();
    }

    // --- kept

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("structures", write(starts));
        tag.put("buildings", write(lots));
        return tag;
    }

    private static ListTag write(Map<Long, List<Site>> from) {
        ListTag list = new ListTag();
        from.forEach((chunk, sites) -> sites.forEach(s -> Site.CODEC.encodeStart(NbtOps.INSTANCE, s).result().ifPresent(t -> {
            ((CompoundTag) t).putLong("chunk", chunk);
            list.add(t);
        })));
        return list;
    }

    static Places load(CompoundTag tag, HolderLookup.Provider registries) {
        Places places = new Places();
        read(tag, "structures", places.starts);
        read(tag, "buildings", places.lots);
        return places;
    }

    private static void read(CompoundTag tag, String name, Map<Long, List<Site>> to) {
        for (Tag t : tag.getList(name, Tag.TAG_COMPOUND)) {
            @Nullable Site site = Site.CODEC.parse(NbtOps.INSTANCE, t).result().orElse(null);
            if (site != null) to.computeIfAbsent(((CompoundTag) t).getLong("chunk"), k -> new ArrayList<>()).add(site);
        }
        to.replaceAll((k, v) -> List.copyOf(v));
    }
}
