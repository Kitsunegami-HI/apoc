package dev.apoc.companion.shop;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.lib.service.MedicalApi;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

/**
 * 千两 keeping shop helps a player down near her shop up, when nothing threatens (design doc: the trader; the lead,
 * 2026-12-18, though later it will take her liking you): she goes to them and helps them up as a player holding the use
 * key does ({@code MedicalApi#help}), as long. Not one she holds a grudge against. (A companion helps her squad up as her
 * squad's brain sends her: {@code body.Body}.)
 */
public final class HelpUpGoal extends Goal {
    /** How far from her shop a player may be down for her to come (blocks); how near she must be to help (blocks). */
    static final double RANGE = 16, NEAR = 2.2;
    /** Ticks she gives it from close by without its counting before she gives up. */
    static final int GIVE_UP = 40;

    private final CompanionEntity her;
    private @Nullable LivingEntity who;
    private int stuck;
    private boolean began;

    public HelpUpGoal(CompanionEntity her) {
        this.her = her;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!dev.apoc.companion.hub.Duty.canAct(her) || !her.keepsShop()) return false;
        who = downNearShop();
        return who != null;
    }

    /** Keeping shop, when calm: the player down nearest her shop, within {@link #RANGE}. */
    private @Nullable LivingEntity downNearShop() {
        if (!her.calm()) return null;
        Player found = null;
        double best = RANGE * RANGE;
        for (Player p : her.level().players()) {
            if (!MedicalApi.get().isDowned(p) || her.holdsAgainst(p) || p.isSpectator()) continue;
            double d = p.distanceToSqr(her.shopOr(her.blockPosition()).getCenter());
            if (d < best) {
                best = d;
                found = p;
            }
        }
        return found;
    }

    @Override
    public boolean canContinueToUse() {
        return who != null && who.isAlive() && MedicalApi.get().isDowned(who) && her.calm() && her.keepsShop() && dev.apoc.companion.hub.Duty.canAct(her) && stuck < GIVE_UP;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        stuck = 0;
        began = false;
    }

    @Override
    public void stop() {
        who = null;
        her.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (who == null) return;
        her.getLookControl().setLookAt(who, 30, 30);
        if (her.distanceTo(who) > NEAR) {
            if (her.getNavigation().isDone()) her.getNavigation().moveTo(who, 1.1);
            return;
        }
        her.getNavigation().stop();
        if (MedicalApi.get().help(her, who)) {
            if (!began) {
                her.act("act_revive", 100);
                began = true;
            }
        } else {
            stuck++;
        }
    }
}
