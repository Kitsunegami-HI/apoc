package dev.apoc.ark.ship;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.battery.DeckMachine;
import dev.apoc.ark.battery.Machinery;
import dev.apoc.ark.block.CabinLiftBlock;
import dev.apoc.map.Silhouette;
import dev.apoc.map.Silhouettes;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/**
 * Places the hull: a structure template ({@code [ark] hullTemplate}), once, the first time the server starts with the
 * ark, or again on {@code /apoc_ark hull place}. Its data markers (structure blocks in data mode, metadata
 * {@code apoc_ark:<point> [facing]}) give the {@link ArkPoint}s, one each but for the ferry berths, of which there may
 * be any number; two {@code apoc_ark:infirmary_bounds} give the infirmary's corners. The markers are removed once read.
 * M1 places a placeholder; the real city is moved in for M3a.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkHull {
    private static final Logger LOG = LogUtils.getLogger();
    static final ResourceLocation INFIRMARY_BOUNDS = ApocArk.id("infirmary_bounds");
    /** What apoc-map keeps the hull's silhouette under: the ark as seen from the ground. */
    public static final ResourceLocation SILHOUETTE = ApocArk.id("hull");

    private ArkHull() {}

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        ServerLevel ark = ArkDimension.level(server);
        if (ark != null) {
            ArkState state = ArkState.get(server);
            if (!state.placedIn(ArkDimension.key())) {
                place(server);
            } else {
                // The old placeholder had just the lower block, two east and three south of arrivals.
                if (state.hull().filter(ApocArk.id("ark/placeholder_hull")::equals).isPresent()) {
                    state.spot(ArkPoint.ARRIVALS).ifPresent(spot -> CabinLiftBlock.upgradeDeck(ark, spot.pos().offset(2, 0, 3)));
                }
                // Placed before its box was noted: where it would go now, for want of anything better.
                if (state.box().isEmpty()) {
                    state.hull().flatMap(server.getStructureManager()::get).ifPresent(t -> state.noteBox(box(t.getSize(), ArkConfig.ship().hullCenter())));
                }
                // The silhouette is taken at every start: it is not kept, and shows what was built since.
                sampleSilhouette(server);
            }
        }
        warnIfNoFreeBuildZone();
    }

    /**
     * A server config written before apoc-ark had a default free-build zone keeps its old, empty list (NeoForge fills in
     * only missing keys), and then the whole ark is hull: only builders may build in the middle. Says so in the log.
     */
    static void warnIfNoFreeBuildZone() {
        ArkConfig.Rules rules = ArkConfig.rules();
        ArkConfig.Ship ship = ArkConfig.ship();
        BlockPos middle = ship.hullCenter().above();
        if (!rules.protectBlocks() || rules.inFreeBuildZone(ship.dimension(), middle)) return;
        LOG.warn("The middle of the ark's hull ({} in {}) is in no free-build zone, so only builders may build there. A server"
                + " config written before apoc-ark had a default zone keeps its empty [blockProtection] freeBuildZones; the"
                + " placeholder hull's grass is \"{} {} {} 20\".", middle, ship.dimension().location(),
                ship.dimension().location(), ship.hullCenter().getX(), ship.hullCenter().getZ());
    }

    /** Places the configured hull (over whatever is there) and records its points. False if it could not. */
    public static boolean place(MinecraftServer server) {
        ArkConfig.Ship ship = ArkConfig.ship();
        return place(server, ship.hullTemplate(), ship.hullCenter());
    }

    public static boolean place(MinecraftServer server, ResourceLocation templateId, BlockPos center) {
        ResourceKey<Level> where = ArkDimension.key();
        ServerLevel ark = ArkDimension.level(server);
        if (ark == null) {
            LOG.error("No ark dimension {}: is its data pack off?", where.location());
            return false;
        }
        Optional<StructureTemplate> found = server.getStructureManager().get(templateId);
        if (found.isEmpty()) {
            LOG.error("No hull template {}", templateId);
            return false;
        }
        StructureTemplate template = found.get();
        Vec3i size = template.getSize();
        BlockPos corner = corner(size, center);
        StructurePlaceSettings settings = new StructurePlaceSettings();
        List<StructureTemplate.StructureBlockInfo> markers = template.filterBlocks(corner, settings, Blocks.STRUCTURE_BLOCK);
        template.placeInWorld(ark, corner, corner, settings, ark.getRandom(), Block.UPDATE_CLIENTS);

        Map<ArkPoint, ArkState.Spot> spots = new EnumMap<>(ArkPoint.class);
        List<ArkState.Spot> berths = new ArrayList<>();
        List<BlockPos> bounds = new ArrayList<>();
        for (StructureTemplate.StructureBlockInfo info : markers) {
            CompoundTag nbt = info.nbt();
            if (nbt == null || !"DATA".equals(nbt.getString("mode"))) continue;
            Marker marker = Marker.parse(nbt.getString("metadata"));
            if (marker == null || !marker.id().getNamespace().equals(ApocArk.MODID)) continue;
            ark.setBlock(info.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (marker.id().equals(INFIRMARY_BOUNDS)) {
                bounds.add(info.pos());
                continue;
            }
            DeckMachine machine = switch (marker.id().getPath()) {
                case "main_gun" -> Machinery.MAIN_GUN.get();
                case "drive_engine" -> Machinery.ENGINE.get();
                case "vector_thruster" -> Machinery.THRUSTER.get();
                default -> null;
            };
            if (machine != null) {
                if (!machine.install(ark, info.pos(), marker.facing() == null ? Direction.NORTH : marker.facing()))
                    LOG.warn("No room for {} at {}", marker.id(), info.pos());
                continue;
            }
            Optional<ArkPoint> point = ArkPoint.byId(marker.id());
            if (point.isEmpty()) {
                LOG.warn("Hull template {} has an unknown marker {} at {}", templateId, marker.id(), info.pos());
                continue;
            }
            float yaw = marker.facing() == null ? 0 : marker.facing().toYRot();
            ArkState.Spot spot = new ArkState.Spot(info.pos(), yaw);
            if (point.get() == ArkPoint.BERTH) {
                berths.add(spot);
            } else if (spots.putIfAbsent(point.get(), spot) != null) {
                LOG.warn("Hull template {} has more than one {} marker: the one at {} counts, not the one at {}", templateId, point.get().id(),
                        spots.get(point.get()).pos(), info.pos());
            }
        }
        if (!spots.containsKey(ArkPoint.ARRIVALS)) LOG.warn("Hull template {} has no {} marker: nobody can come aboard", templateId, ArkPoint.ARRIVALS.id());
        if (bounds.size() == 1) LOG.warn("Hull template {} has one {} marker; it needs two corners", templateId, INFIRMARY_BOUNDS);
        BoundingBox infirmary = bounds.size() >= 2 ? BoundingBox.encapsulatingPositions(bounds).orElse(null) : null;
        if (templateId.equals(ApocArk.id("ark/placeholder_hull")) && spots.containsKey(ArkPoint.ARRIVALS))
            CabinLiftBlock.upgradeDeck(ark, spots.get(ArkPoint.ARRIVALS).pos().offset(2, 0, 3));
        ArkState.get(server).placed(templateId, where, box(size, center), spots, berths, infirmary);
        LOG.info("Placed the ark's hull {} in {} at {} with {} and {} ferry berths", templateId, where.location(), corner, spots.keySet(), berths.size());
        sampleSilhouette(server);
        return true;
    }

    private static BlockPos corner(Vec3i size, BlockPos center) {
        return center.offset(-size.getX() / 2, 0, -size.getZ() / 2);
    }

    /** The box a template of {@code size} fills, centred on {@code center}. */
    private static BoundingBox box(Vec3i size, BlockPos center) {
        BlockPos corner = corner(size, center);
        return BoundingBox.fromCorners(corner, corner.offset(Math.max(size.getX(), 1) - 1, Math.max(size.getY(), 1) - 1, Math.max(size.getZ(), 1) - 1));
    }

    /**
     * The box the hull filled when it was placed, aboard: a {@code hullCenter} changed since counts once the hull is
     * placed again. Empty with no hull placed.
     */
    public static Optional<BoundingBox> box(MinecraftServer server) {
        ArkState state = ArkState.get(server);
        return state.placedIn(ArkDimension.key()) ? state.box() : Optional.empty();
    }

    /**
     * Has apoc-map take the hull's silhouette as it is now: the blocks inside the hull's box (which nobody has to be
     * near: chunks not loaded are read from disk). Empty with no hull, or one too big for a silhouette; a failure is
     * logged, and the last silhouette stays.
     */
    public static Optional<CompletableFuture<Silhouette>> sampleSilhouette(MinecraftServer server) {
        ServerLevel ark = ArkDimension.level(server);
        Optional<BoundingBox> box = ark == null ? Optional.empty() : box(server);
        if (box.isEmpty()) return Optional.empty();
        try {
            CompletableFuture<Silhouette> sampling = Silhouettes.sample(ark, box.get(), SILHOUETTE);
            sampling.whenComplete((s, e) -> {
                if (e != null) LOG.warn("The ark's silhouette could not be taken; the one from before stays", e);
            });
            return Optional.of(sampling);
        } catch (IllegalArgumentException e) {
            LOG.warn("The ark's hull has no silhouette: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * A data marker's metadata: {@code <id> [facing]}, such as {@code apoc_ark:arrivals north}.
     *
     * @param facing which way someone put there faces, or null
     */
    public record Marker(ResourceLocation id, @Nullable Direction facing) {
        /** The marker, or null if {@code metadata} is not one. */
        public static @Nullable Marker parse(String metadata) {
            String[] parts = metadata.trim().split("\\s+");
            if (parts.length < 1 || parts.length > 2 || parts[0].isEmpty()) return null;
            ResourceLocation id = ResourceLocation.tryParse(parts[0]);
            if (id == null) return null;
            if (parts.length == 1) return new Marker(id, null);
            Direction facing = Direction.byName(parts[1]);
            if (facing == null || facing.getAxis().isVertical()) return null;
            return new Marker(id, facing);
        }
    }
}
