package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.GunSkill;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.TopOff;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.bandit.gun.Firearm;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * After a fight, a companion topping off her gun where she stands, as her squad's brain has her ({@link Job.Kind#RELOAD};
 * design doc: companions, squad AI, 打完补弹): she stops, her gun to hand, facing the way she watched; on her sidearm she
 * takes her primary back first ({@link Holster}); then she reloads it from what she carries ({@link Carried}), as long as
 * the gun takes, saying nothing (a reload not dry). Her last magazine in, she says she is low, as after any reload. Done, or
 * nothing to do, the brain hears of it: once only ({@link SquadBrain#toppedOff}). Cut short (her job changed, an enemy
 * known, another gun in her hand), nothing is loaded.
 */
final class Reloading {
    private final CompanionEntity her;
    /** When the reload she is at is done (game time; -1 for none), and the gun she is reloading. */
    private long doneAt = -1;
    private @Nullable ItemStack gun;

    Reloading(CompanionEntity her) {
        this.her = her;
    }

    void tick(Job j, long now) {
        her.getNavigation().stop();
        her.setGun(Doing.Gun.HOLD);
        float yaw = Mth.approachDegrees(her.getYRot(), j.yaw(), 12);
        her.setYRot(yaw);
        her.yBodyRot = yaw;
        SquadBrain brain = SquadBrains.of(her);
        // An enemy known: she stops at once, nothing loaded (her brain gives her a fight next).
        if (brain == null || brain.fighting()) {
            cancel();
            return;
        }
        Holster holster = her.body().holster();
        if (holster.onSidearm()) holster.back(now);
        if (holster.switching() || holster.onSidearm()) {
            cancel();
            return;
        }
        ItemStack held = her.getMainHandItem();
        if (doneAt >= 0 && held != gun) cancel();
        Firearm f = her.firearm();
        if (doneAt < 0) {
            if (f == null || !TopOff.needs(her)) {
                brain.toppedOff(her);
                return;
            }
            int ticks = GunSkill.ticks(her, f.reload(her), Skills.RELOAD_TIME);
            doneAt = now + ticks;
            gun = held;
            her.reloading(ticks, false);
            return;
        }
        if (now < doneAt) return;
        doneAt = -1;
        gun = null;
        if (f == null) return;
        f.load(her, Carried.of(her));
        Carried.flush(her);
        if (!f.hasRounds(her, Carried.of(her))) her.say(Lines.LOW_AMMO); // her last magazine in
        brain.toppedOff(her);
    }

    /** Stops the reload she was at, nothing loaded. */
    void cancel() {
        if (doneAt >= 0) her.stopUsingItem();
        doneAt = -1;
        gun = null;
    }
}
