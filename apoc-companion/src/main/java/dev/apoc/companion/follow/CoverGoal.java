package dev.apoc.companion.follow;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.shop.GuardGoal;
import java.util.EnumSet;

/**
 * A companion shoots what comes at her and her owner ({@link CompanionEntity#threat}: the infected in her sight, and
 * whoever has hurt her or him, until they are down; bandits, bosses and players who leave them alone she leaves be), as
 * she did keeping shop ({@link GuardGoal}): standing to shoot, so she stops following meanwhile, until he gets so far
 * off that she runs after him. Her rounds are what she carries: out of them, she stops (and says so).
 */
public final class CoverGoal extends GuardGoal {
    public CoverGoal(CompanionEntity her) {
        super(her, EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    protected boolean on() {
        return her.getOwnerUUID() != null && !her.keepsShop();
    }

    @Override
    protected boolean endless() {
        return false;
    }
}
