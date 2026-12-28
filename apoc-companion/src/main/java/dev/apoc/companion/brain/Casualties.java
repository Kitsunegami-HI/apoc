package dev.apoc.companion.brain;

import dev.apoc.companion.character.Specialty;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * How the squad brain weighs its casualties (design doc: companions, squad AI, 实际做法：救治; the squad AI plan, 六: 包扎和救人：
 * 大脑统一派): one job for each of the squad who needs care, never two, and who does it.
 * <ul>
 *   <li>Who first: a player down ({@link #PLAYER_DOWN}), then a companion down ({@link #COMPANION_DOWN}), then the worst
 *   wounds ({@link #WOUNDS}, more the less health is left, up to {@link #WORSE} more). Each is more than any other job.
 *   Last, one held (待救), brought round with a surgery kit on their own ({@link #HELD}): past harm and in no hurry, less than
 *   anyone living and the cover of anyone, more than a place or a point.</li>
 *   <li>Who does it: she herself if she can ({@link #SELF} over anyone else); else a medic, unless she is more than
 *   {@link #MEDIC} / {@link #PER_BLOCK} = 8 blocks further off than the nearest other who could ({@link #fit}).</li>
 *   <li>Another covers it, for half its weight: more than a place in a fight, so one of them leaves hers to do it; a
 *   support or machine gunner first ({@link #coverFit}). Who covers pulls little on who goes: a medic at most 10 blocks
 *   further goes when the nearer one is the gunner who covers instead.</li>
 * </ul>
 */
public final class Casualties {
    /** A player down; a companion down; the wounded, at the least, and how much more at the worst. */
    public static final double PLAYER_DOWN = 100, COMPANION_DOWN = 90, WOUNDS = 50, WORSE = 25;
    /**
     * One held (待救) brought round with a surgery kit on their own (free fire): less than any living casualty and its cover
     * (half the least wounded's), more than any standing job; only one within {@link #HELD_NEAR} of her goes (blocks).
     */
    public static final double HELD = 20, HELD_NEAR = 16;
    /** How much more treating herself counts than anyone else treating her. */
    public static final double SELF = 1;
    /** How much more a medic counts; how much each block off counts against one (so a medic up to 8 blocks further still goes). */
    public static final double MEDIC = 0.4, PER_BLOCK = 0.05;
    /** What the cover of a treatment counts, against the treatment's own weight; a gunner more for it; each block off less. */
    static final double COVER_SHARE = 0.5, COVER_GUNNER = 0.1, COVER_PER_BLOCK = 0.005;
    /** What being kept down by fire (or an enemy on her) counts against one going to a casualty: another goes if another can. */
    static final double PINNED = 5;
    /** How far one down is dragged to cover at most (blocks); within this of where she is dragged to, the one dragging her is there. */
    static final int HAUL = 6;
    static final double HAULED = 1;
    /** How far off an enemy is looked at for whether it sees one (blocks); within this, it is on her whatever is between. */
    static final double SIGHT = 64, ON_HER = 2;

    private Casualties() {}

    /** Scouts have the advantage on a haul, medics at the patient's side. Keep distance and injury penalties. */
    public static double rescueFit(Specialty role, boolean hauling, double distance, double wounds) {
        double bonus = switch (role) {
            case SCOUT -> hauling ? 0.65 : 0.22;
            case MEDIC -> MEDIC;
            default -> 0;
        };
        return fit(false, distance, wounds) + bonus;
    }

    /** How much a casualty's job weighs: a player down, a companion down, else by the health left ({@code health}, 0–1). */
    public static double weight(boolean player, boolean down, float health) {
        if (down) return player ? PLAYER_DOWN : COMPANION_DOWN;
        return WOUNDS + WORSE * (1 - Mth.clamp(health, 0, 1));
    }

    /**
     * How well one who is not the casualty fits her job, past its weight: a medic {@link #MEDIC} more, {@link #PER_BLOCK}
     * less for each block off, less as hurt as she is herself ({@code wounds}).
     */
    public static double fit(boolean medic, double distance, double wounds) {
        return (medic ? MEDIC : 0) - PER_BLOCK * distance - wounds;
    }

    /** What the cover of a casualty's job weighs. */
    public static double cover(double weight) {
        return weight * COVER_SHARE;
    }

    /**
     * How well one fits covering a casualty, past its weight: a support or machine gunner ({@code gunner}) a little more,
     * a little less for each block off. Both are small beside {@link #fit}, so who goes to the casualty is settled first.
     */
    public static double coverFit(boolean gunner, double distance) {
        return (gunner ? COVER_GUNNER : 0) - COVER_PER_BLOCK * distance;
    }

    /** The way one watches, as her player has it: ahead of him, to his right, behind him, to his left. */
    public enum Sector {
        FRONT, RIGHT, REAR, LEFT;

        /** The fill for {@code {sector}}. */
        public Component text() {
            return Component.translatable("apoc_companion.squad.sector." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** Which way {@code watched} (a yaw) is from one facing {@code facing}: within 45° of it ahead, and so round. */
    public static Sector sector(float watched, float facing) {
        float d = Mth.wrapDegrees(watched - facing);
        if (Math.abs(d) <= 45) return Sector.FRONT;
        if (d > 45 && d <= 135) return Sector.RIGHT;
        if (d < -45 && d >= -135) return Sector.LEFT;
        return Sector.REAR;
    }

    // --- in sight of them

    /**
     * Whether one of the {@code known} enemies (only those who shoot, if {@code shooters}) sees one {@code height} tall at
     * {@code feet}, crouched or lying as one seen to is: a clear line from its eyes (where it was last seen) to her body
     * low or high. Any within {@link #ON_HER} is on her, whatever is between; none further than {@link #SIGHT} counts.
     */
    public static boolean seen(Level level, Vec3 feet, double height, List<Blackboard.Known> known, boolean shooters) {
        Vec3 low = feet.add(0, 0.3, 0), high = feet.add(0, Math.min(Positions.EYE_CROUCH, 0.8 * height), 0);
        for (Blackboard.Known k : known) {
            LivingEntity e = k.who();
            if (!e.isAlive() || shooters && !Threats.shoots(e)) continue;
            boolean there = e.position().distanceToSqr(k.at()) < 0.25;
            Vec3 eye = there ? e.getEyePosition() : k.at().add(0, e.getEyeHeight(), 0);
            double d = eye.distanceTo(feet);
            if (d > SIGHT) continue;
            if (d <= ON_HER || Positions.clear(level, eye, low) || Positions.clear(level, eye, high)) return true;
        }
        return false;
    }

    /**
     * Where one down at {@code from} is dragged to, out of the sight of the {@code known} who shoot: the nearest place within
     * {@link #HAUL} one can stand on (no doorway) where they would not see her, with a step on past it that they would not
     * see either. Where the one dragging her goes is two steps on past it (one, if there is no standing there): she drags
     * her behind her, so the one dragged ends between, out of their sight. Null for none.
     */
    public static @Nullable Vec3 coverNear(Level level, Vec3 from, double height, List<Blackboard.Known> known) {
        BlockPos o = BlockPos.containing(from);
        Vec3 best = null;
        double nearest = Double.MAX_VALUE;
        for (int dx = -HAUL; dx <= HAUL; dx++) {
            for (int dz = -HAUL; dz <= HAUL; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos pos = o.offset(dx, dy, dz);
                    Vec3 feet = Vec3.atBottomCenterOf(pos);
                    double d = Math.hypot(feet.x - from.x, feet.z - from.z);
                    if (d > HAUL || d < 0.5 || d >= nearest) continue;
                    if (!Positions.cheapStand(level, pos) || Terrain.doorway(level, pos) || seen(level, feet, height, known, true)) continue;
                    Vec3 way = new Vec3((feet.x - from.x) / d, 0, (feet.z - from.z) / d);
                    BlockPos past = BlockPos.containing(feet.add(way)), further = BlockPos.containing(feet.add(way.scale(2)));
                    if (!Positions.cheapStand(level, past) || seen(level, Vec3.atBottomCenterOf(past), height, known, true)) continue;
                    best = Vec3.atBottomCenterOf(Positions.cheapStand(level, further) ? further : past);
                    nearest = d;
                }
            }
        }
        return best;
    }
}
