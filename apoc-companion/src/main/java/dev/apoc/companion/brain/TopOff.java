package dev.apoc.companion.brain;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.body.Holster;
import net.minecraft.world.item.ItemStack;

/**
 * After a fight, each tops off her gun once (design doc: companions, squad AI, 打完补弹; the lead, 2026-12-19: 打完一架，确认
 * 当前没什么威胁的话就主动换弹一次): at the brain's fight-over moment (no enemy known for {@link SquadBrain#FIGHT_OVER}), each
 * whose gun is not full and who carries rounds for it, or who is on her sidearm (she takes her primary back first), is
 * given a job of her own ({@link Job.Kind#RELOAD}) where she stands, one after another, {@link #APART} apart at least, each
 * after her own reaction; her body does it ({@code body.Reloading}). An enemy known again before she is done, it is off.
 * A gun jammed after a fight she clears at once, as ever ({@link Jams#CLEAR}).
 */
public final class TopOff {
    /**
     * What the job weighs (placeholder): more than her place, a point or a door (13 at most) and mending her armour
     * ({@link ArmourRepair#WEIGHT}), less than clearing a jam ({@link Jams#CLEAR}: that first) and any casualty or its cover.
     */
    public static final double WEIGHT = 15.5;
    /** Between one of them beginning and the next (ticks, at least; placeholder): not all at the same moment. */
    public static final int APART = 20;

    private TopOff() {}

    /**
     * Whether {@code her} would top off now: on her sidearm (or changing guns), or her gun neither worn out nor jammed, not
     * full, and rounds for it among what she carries.
     */
    public static boolean needs(CompanionEntity her) {
        Holster holster = her.body().holster();
        if (holster.onSidearm() || holster.switching()) return true;
        ItemStack gun = her.getMainHandItem();
        return her.firearm() != null && !Guns.wornOut(gun) && !Jams.jammed(her) && !Guns.full(her) && Guns.hasRounds(her, gun);
    }
}
