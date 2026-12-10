package dev.apoc.raid.extraction;

import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.raid.RaidConfig;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The safehouses that are on ({@link SafehouseQuery}; decided item 51). As at the camp ({@link Camps}), the director
 * spawns nothing in one, though what walks in from outside may, and by its generator is an extraction point that is
 * always open. Both end when the generator breaks. Without apoc-facility there are none.
 */
public final class Safehouses {
    /** What the GameTests ask instead (there is no apoc-facility there); null for the real one. */
    private static @Nullable SafehouseQuery testQuery;

    private Safehouses() {}

    /** For the GameTests: {@code query} in place of apoc-facility's; null to take it away. */
    public static void setTestQuery(@Nullable SafehouseQuery query) {
        testQuery = query;
    }

    private static SafehouseQuery query() {
        return testQuery != null ? testQuery : SafehouseQuery.get();
    }

    /** The extraction points of the safehouses in {@code level}, each round its generator. */
    public static List<ExtractionPoint> points(ServerLevel level) {
        return query().active(level).stream().map(s -> new ExtractionPoint(GlobalPos.of(level.dimension(), s.generator()),
                ExtractionPoint.Kind.SAFEHOUSE, RaidConfig.campRadius(), Requirement.NONE)).toList();
    }

    /** Whether {@code pos} lies in a safehouse, where the director spawns nothing. */
    public static boolean noSpawnAt(ServerLevel level, BlockPos pos) {
        return query().at(level, pos).isPresent();
    }
}
