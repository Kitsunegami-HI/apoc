package dev.apoc.raid.extraction;

import dev.apoc.lib.service.SafehouseQuery;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The safehouses that are on ({@link SafehouseQuery}; decided item 51). As at the camp ({@link Camps}), the director
 * spawns nothing in one, though what walks in from outside may, and a pickup comes to its pad ({@link Pickups}). Both
 * end when the generator breaks. Without apoc-facility there are none.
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

    /** Whether {@code pos} lies in a safehouse that is on. */
    public static boolean covers(ServerLevel level, BlockPos pos) {
        return query().at(level, pos).isPresent();
    }
}
