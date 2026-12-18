package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;

/**
 * Whether a companion is on duty: in her owner's squad, following him and taking his orders. Off duty she takes no
 * place, holds where she is and keeps only her reflexes and self-defence. The switch itself comes with the companion
 * list (branch {@code companion/hub}); until it lands every hired companion is on duty.
 */
public final class Duty {
    private Duty() {}

    public static boolean onDuty(CompanionEntity her) {
        return true;
    }
}
