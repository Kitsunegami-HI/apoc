package dev.apoc.companion.body;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.hub.Duty;
import dev.apoc.lib.service.CraftCabin;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;

/**
 * Her player aboard a craft that stands (the ark's ferry, lib {@link CraftCabin}), a companion who follows him goes in
 * after him and takes a place there: on a bench, or on her feet once those are full. She keeps it until he goes out
 * again, or anything but following him calls (a fight, an order, someone to see to), and then gets up
 * ({@link GettingUp}). It is only where she waits for him: what she does is her squad's brain's to say, as ever.
 */
public final class BoardGoal extends Goal {
    /** Ticks between two looks for a way to a place. */
    private static final int AGAIN = 10;

    private final CompanionEntity her;
    private long next;

    public BoardGoal(CompanionEntity her) {
        this.her = her;
        // Not her head's: seated, she looks at whom she would look at.
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** Her player, if she is his and free to go where he goes, and he is aboard; else null. */
    private static @Nullable ServerPlayer aboard(CompanionEntity her) {
        return her.getOwnerUUID() != null && !her.keepsShop() && Duty.free(her) && her.getOwner() instanceof ServerPlayer him
                && him.level() == her.level() && CraftCabin.get().aboard(him) ? him : null;
    }

    @Override
    public boolean canUse() {
        if (her.level().isClientSide() || her.body().job().kind() != Job.Kind.FORMATION) return false;
        ServerPlayer him = aboard(her);
        return him != null && (CraftCabin.get().placedWith(him, her) || CraftCabin.get().placeWith(him).isPresent());
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        next = 0;
        if (her.stance() != Doing.Stance.STAND) her.setStance(Doing.Stance.STAND);
    }

    @Override
    public void stop() {
        her.getNavigation().stop();
    }

    @Override
    public void tick() {
        CraftCabin cabin = CraftCabin.get();
        ServerPlayer him = aboard(her);
        if (him == null || cabin.placedWith(him, her)) return;
        if (cabin.takePlace(him, her)) {
            her.getNavigation().stop();
            return;
        }
        long now = her.level().getGameTime();
        if (now < next) return;
        next = now + AGAIN;
        // To the very block, not one beside it.
        cabin.placeWith(him).ifPresent(at -> her.getNavigation().moveTo(her.getNavigation().createPath(at.x, at.y, at.z, 0), Body.JOG));
    }

    /**
     * Whatever else she is at, she gets up from her place once her player is not aboard with her any more, or she has
     * something to do but follow him or stay. Taken along, she stays in it.
     */
    public static final class GettingUp extends Goal {
        private final CompanionEntity her;

        public GettingUp(CompanionEntity her) {
            this.her = her;
        }

        @Override
        public boolean canUse() {
            CraftCabin cabin = CraftCabin.get();
            if (her.level().isClientSide() || !cabin.placed(her) || cabin.takenAlong(her)) return false;
            ServerPlayer him = aboard(her);
            Job.Kind kind = her.body().job().kind();
            return him == null || !cabin.placedWith(him, her) || kind != Job.Kind.FORMATION && kind != Job.Kind.STAY;
        }

        @Override
        public boolean canContinueToUse() {
            return false;
        }

        @Override
        public void start() {
            her.stopRiding();
        }
    }
}
