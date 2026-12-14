package dev.apoc.raid;

import dev.apoc.lib.service.GearQuery;
import org.jetbrains.annotations.Nullable;

/**
 * apoc-gear's slots (eyes, face, rig, backpack) as raid asks after them, through the lib ({@link GearQuery}): without
 * apoc-gear nobody wears anything there. A GameTest may stand in a provider of its own.
 */
public final class Worn {
    @Nullable
    private static GearQuery standIn;

    private Worn() {}

    public static GearQuery query() {
        return standIn != null ? standIn : GearQuery.get();
    }

    /** GameTests only: {@code query} answers in apoc-gear's place until this is set back to null. */
    public static void standIn(@Nullable GearQuery query) {
        standIn = query;
    }
}
