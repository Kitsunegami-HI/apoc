package dev.apoc.raid.region;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/**
 * The region profiles the data packs carry ({@code data/<namespace>/apoc_raid/region_profile/}), and which one each
 * region has: the one an admin pinned to it ({@code /apoc_raid region profile}), or else the best match for the surface
 * biome at the region's centre ({@link #biomeAt}) and for how much of it is town ({@link #townShare}). Reading a biome never loads a chunk (an unloaded one is asked of the biome source).
 * Each region's answer is kept in memory until the profiles are read again or its pin changes.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class RegionProfiles {
    private static final Logger LOG = LogUtils.getLogger();

    public static final CodecJsonLoader<RegionProfile> LOADER = new CodecJsonLoader<>("apoc_raid/region_profile", RegionProfile.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, RegionProfile> profiles) {
            ordered = order(profiles);
            CACHE.clear();
        }
    };

    private static volatile List<Map.Entry<ResourceLocation, RegionProfile>> ordered = List.of();
    private static final Map<ResourceKey<Level>, Map<Long, Optional<ResourceLocation>>> CACHE = new ConcurrentHashMap<>();

    private RegionProfiles() {}

    /** The profiles, best first: highest priority, then by id. */
    public static List<Map.Entry<ResourceLocation, RegionProfile>> order(Map<ResourceLocation, RegionProfile> profiles) {
        List<Map.Entry<ResourceLocation, RegionProfile>> list = new ArrayList<>(profiles.entrySet());
        list.sort(Comparator.<Map.Entry<ResourceLocation, RegionProfile>>comparingInt(e -> -e.getValue().priority())
                .thenComparing(Map.Entry::getKey));
        return List.copyOf(list);
    }

    /** The first of {@code ordered} that applies in {@code dimension}, matches {@code biome} and asks for no more town than there is; that is only looked at if one asks. */
    public static Optional<ResourceLocation> match(List<Map.Entry<ResourceLocation, RegionProfile>> ordered, ResourceKey<Level> dimension,
                                                   Holder<Biome> biome, DoubleSupplier town) {
        for (Map.Entry<ResourceLocation, RegionProfile> e : ordered) {
            RegionProfile profile = e.getValue();
            if (profile.appliesIn(dimension) && profile.matches(biome) && (profile.townShare() == 0 || town.getAsDouble() >= profile.townShare())) return Optional.of(e.getKey());
        }
        return Optional.empty();
    }

    /** The region's profile, if any profile applies. */
    public static Optional<RegionProfile> of(ServerLevel level, RegionPos region) {
        return idOf(level, region).flatMap(LOADER::get);
    }

    /** The id of the region's profile: the pinned one if it is loaded, else the best match for its biome. */
    public static Optional<ResourceLocation> idOf(ServerLevel level, RegionPos region) {
        Map<Long, Optional<ResourceLocation>> cache = CACHE.computeIfAbsent(level.dimension(), d -> new ConcurrentHashMap<>());
        Optional<ResourceLocation> known = cache.get(region.asLong());
        if (known != null) return known;
        Optional<ResourceLocation> pinned = Regions.store(level).pin(region).filter(id -> LOADER.get(id).isPresent());
        Optional<ResourceLocation> id = pinned.isPresent() ? pinned : match(ordered, level.dimension(), biomeAt(level, region), () -> townShare(level, region));
        cache.put(region.asLong(), id);
        return id;
    }

    /** One chunk in so many each way is looked at for how much of a region is town. */
    private static final int TOWN_STEP = 4;

    /** How much of the region is town land, 0-1: of one chunk in sixteen. */
    public static double townShare(ServerLevel level, RegionPos region) {
        int size = RegionPos.sizeChunks(), looked = 0, town = 0;
        ChunkPos corner = new ChunkPos(new BlockPos(region.minBlockX(), 0, region.minBlockZ()));
        for (int x = TOWN_STEP / 2; x < size; x += TOWN_STEP) {
            for (int z = TOWN_STEP / 2; z < size; z += TOWN_STEP) {
                looked++;
                if (TownQuery.get().isTown(level, new ChunkPos(corner.x + x, corner.z + z))) town++;
            }
        }
        return looked == 0 ? 0 : (double) town / looked;
    }

    /** Heights from the top of the world down, in blocks, at which a region's centre is sampled until a surface biome turns up. */
    private static final int[] SAMPLE_DEPTHS = {16, 64, 128};

    /**
     * The surface biome at the region's centre: sampled near the top of the world (well above any ground, where the
     * biome source gives the surface's biome), lower if that is a cave biome ({@code #c:is_cave}), and at sea level as a
     * last resort. Sampling at sea level alone would find the caves under high ground (a snowy peak read as dripstone
     * caves).
     */
    public static Holder<Biome> biomeAt(ServerLevel level, RegionPos region) {
        int top = level.getMaxBuildHeight() - 1;
        for (int depth : SAMPLE_DEPTHS) {
            int y = Math.max(level.getSeaLevel(), top - depth);
            Holder<Biome> biome = level.getBiome(region.center(y));
            if (!biome.is(Tags.Biomes.IS_CAVE)) return biome;
        }
        return level.getBiome(region.center(level.getSeaLevel()));
    }

    /** Forgets the region's answer, so the next question works it out again (after its pin changed). */
    static void forget(ServerLevel level, RegionPos region) {
        Map<Long, Optional<ResourceLocation>> cache = CACHE.get(level.dimension());
        if (cache != null) cache.remove(region.asLong());
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** Warns of profiles naming a region type the registry does not have. */
    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        Registry<RegionType> types = event.getServer().registryAccess().registryOrThrow(RegionType.KEY);
        LOADER.entries().forEach((id, profile) -> {
            if (!types.containsKey(profile.regionType())) {
                LOG.warn("Region profile {} gives region type {}, which no data pack defines (data/<namespace>/apoc/region_type/)",
                        id, profile.regionType());
            }
        });
        LOG.info("{} region profile(s), {} region type(s)", LOADER.entries().size(), types.size());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        CACHE.clear();
    }
}
