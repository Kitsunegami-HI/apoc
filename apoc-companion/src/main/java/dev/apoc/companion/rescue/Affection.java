package dev.apoc.companion.rescue;

import java.util.UUID;

/**
 * Her affection for her owner (design doc: companions: 放弃营救 costs affection, 先定扣好感，具体等好感度系统). There is no
 * affection yet: this is where giving up her rescue will take some away, once it comes. Nothing is kept or done now.
 */
public final class Affection {
    private Affection() {}

    /** {@code owner} gave up rescuing {@code companion}: her affection for him drops (when there is affection to drop). */
    public static void gaveUp(UUID companion, UUID owner) {
        // The affection system is not built: nothing to take away yet.
    }
}
