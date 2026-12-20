package dev.apoc.ark.warehouse;

import dev.apoc.lib.service.GearQuery;
import javax.annotation.Nullable;

/**
 * apoc-gear's rig and backpack, as the warehouse's and the delivery machine's menus show them, through the lib
 * ({@link GearQuery}): without apoc-gear nobody wears any. A GameTest may stand in a provider of its own.
 */
public final class WornGear {
    /** What the GameTests ask instead (there is no apoc-gear there); null for the real one. */
    private static @Nullable GearQuery testQuery;

    private WornGear() {}

    /** For the GameTests: {@code query} in place of apoc-gear's; null to take it away. */
    public static void setTestQuery(@Nullable GearQuery query) {
        testQuery = query;
    }

    public static GearQuery query() {
        return testQuery != null ? testQuery : GearQuery.get();
    }
}
