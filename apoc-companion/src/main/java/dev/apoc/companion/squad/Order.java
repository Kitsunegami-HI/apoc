package dev.apoc.companion.squad;

import java.util.UUID;
import javax.annotation.Nullable;

/**
 * An order a player gave his companions.
 *
 * @param kind    what to do
 * @param target  what it is about; null for none (follow, regroup, hold where they stand)
 * @param to      the one companion it is for; null for all of them
 * @param givenAt when, in game time
 */
public record Order(OrderKind kind, @Nullable Target target, @Nullable UUID to, long givenAt) {
    /** What they do before any order: follow. */
    public static final Order START = new Order(OrderKind.FOLLOW, null, null, 0);
}
