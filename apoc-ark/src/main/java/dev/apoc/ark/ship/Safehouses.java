package dev.apoc.ark.ship;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The safehouses that are on ({@link SafehouseQuery}; decided item 51), as the ark uses them: warehouses open in them,
 * and the ferry flies to those under the ark. Without apoc-facility there are none.
 */
public final class Safehouses {
    /** What the GameTests ask instead (there is no apoc-facility there); null for the real one. */
    private static @Nullable SafehouseQuery testQuery;

    private Safehouses() {}

    /** For the GameTests: {@code query} in place of apoc-facility's; null to take it away. */
    public static void setTestQuery(@Nullable SafehouseQuery query) {
        testQuery = query;
    }

    public static SafehouseQuery query() {
        return testQuery != null ? testQuery : SafehouseQuery.get();
    }

    /** The safehouses the ferry flies to, by their generators: those in the landing area, the nearest the anchor first. */
    public static List<BlockPos> underTheArk(MinecraftServer server) {
        Optional<LandingArea> area = LandingArea.current(server);
        ServerLevel surface = server.getLevel(ArkConfig.ship().surface());
        if (area.isEmpty() || surface == null) return List.of();
        Predicate<BlockPos> landable = PodLaunches.landable(area.get(), surface.getWorldBorder());
        BlockPos anchor = new BlockPos(area.get().centerX(), 0, area.get().centerZ());
        return query().active(surface).stream().map(SafehouseQuery.Safehouse::generator).filter(landable)
                .sorted(Comparator.comparingDouble(g -> g.atY(0).distSqr(anchor))).toList();
    }
}
