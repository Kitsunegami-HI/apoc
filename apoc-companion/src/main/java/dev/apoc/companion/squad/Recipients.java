package dev.apoc.companion.squad;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * Whom a player's orders are for (the lead, 2026-12-19: Alt + the mouse wheel): the whole squad, or one of his own
 * companions alone. The mouse wheel steps through them in a ring: the whole squad first, then each of his companions in
 * the order he took them on, and round to the whole squad again.
 */
public final class Recipients {
    private Recipients() {}

    /**
     * Who comes {@code step} places on from {@code current} (null: the whole squad) in the ring of the whole squad and then
     * {@code his}: null for the whole squad. One not among {@code his} (gone, off duty) counts as the whole squad.
     */
    public static @Nullable UUID step(List<UUID> his, @Nullable UUID current, int step) {
        int size = his.size() + 1;
        int at = current == null ? 0 : his.indexOf(current) + 1;
        int next = Math.floorMod(at + step, size);
        return next == 0 ? null : his.get(next - 1);
    }
}
