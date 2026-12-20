package dev.apoc.companion.brain;

import dev.apoc.lib.service.GunWear;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Guns that jam, in a companion's hands or her player's (design doc: companions, squad AI, 卡壳; the lead, 2026-12-19; lib
 * 1.35.0 {@code GunWear#jammed}): apoc-guns jams a hired companion's worn gun as it does a player's. In a fight she calls
 * it, gets into cover and clears it there ({@code body.Fight}), and one of the squad covers her meanwhile, as one covers
 * a casualty; one covers her player too while his is jammed ({@link SquadBrain}). Out of a fight she clears it where she
 * stands, a job of her own ({@link Job.Kind#CLEAR}). Clearing takes her as long as it takes a player
 * ({@code GunWear#clearTicks}); cut short (moved off the place, hit hard, her job changed), it begins again.
 */
public final class Jams {
    /**
     * What covering one whose gun is jammed weighs (placeholder): more than a place in a fight, a point or a door (13 at
     * most, and the job one is on counts 0.3 more), so that one leaves hers for it; less than the cover of any casualty
     * (25 at the least).
     */
    public static final double COVER = 14;
    /**
     * Out of a fight, clearing her gun where she stands (placeholder): more than her place, a point, a door and mending her
     * armour ({@link ArmourRepair#WEIGHT}), less than any casualty and its cover (one held brought round, at the least,
     * about 18.7).
     */
    public static final double CLEAR = 16;
    /** A hit of this much or more (two hearts, as dealt, before armour; placeholder) cuts her clearing short. */
    public static final float HIT_HARD = 4;
    /** Her clip as she clears it (the spec's fourth batch, proposed); till it comes, her reload clip plays under it. */
    public static final String CLIP = "act_clear_jam";
    /** How far about her she looks for a place out of their sight to clear it (blocks). */
    static final int NEAR = 6;
    /** Her height standing, as {@link Casualties#seen} takes it (it looks at her body crouched). */
    private static final double HEIGHT = 1.8;

    private Jams() {}

    /** Whether the gun in {@code who}'s hand is jammed (lib 1.35.0). */
    public static boolean jammed(LivingEntity who) {
        return GunWear.get().jammed(who.getMainHandItem());
    }

    /** How long she takes to clear it (ticks): as long as a player (lib 1.35.0), a tick at least. */
    public static int ticks() {
        return Math.max(1, GunWear.get().clearTicks());
    }

    /** Whether the known enemies who shoot would see one crouched at {@code feet}. */
    public static boolean seen(Level level, Vec3 feet, List<Blackboard.Known> known) {
        return Casualties.seen(level, feet, HEIGHT, known, true);
    }

    /**
     * Where she clears her jammed gun in a fight, out of the sight of the known enemies who shoot: where she stands, if
     * they would not see her there crouched; else her point to fight from ({@code point}, null for none), if they would not
     * see her there; else the nearest place within {@link #NEAR} one can stand on (no doorway) where they would not; else
     * where she stands.
     */
    public static Vec3 where(Level level, Vec3 at, @Nullable Vec3 point, List<Blackboard.Known> known) {
        if (!seen(level, at, known)) return at;
        if (point != null && !seen(level, point, known)) return point;
        BlockPos o = BlockPos.containing(at);
        Vec3 best = null;
        double nearest = Double.MAX_VALUE;
        for (int dx = -NEAR; dx <= NEAR; dx++) {
            for (int dz = -NEAR; dz <= NEAR; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos pos = o.offset(dx, dy, dz);
                    Vec3 feet = Vec3.atBottomCenterOf(pos);
                    double d = Math.hypot(feet.x - at.x, feet.z - at.z);
                    if (d > NEAR || d >= nearest) continue;
                    if (!Positions.cheapStand(level, pos) || Terrain.doorway(level, pos) || seen(level, feet, known)) continue;
                    best = feet;
                    nearest = d;
                }
            }
        }
        return best != null ? best : at;
    }
}
