package dev.apoc.mobs.ai;

import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.bandit.Gunhand;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.entity.Gunner;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Smoke;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Once the gun is up it keeps firing where it last saw someone, even after the hunt has lost them. */
public class ShootGoal extends Goal {
    private static final double CLUB = 2.5;
    private static final int MEMORY = 60;
    private static final int CLICK = 5;

    private final Gunner mob;
    private ItemStack weapon = ItemStack.EMPTY;
    private Firearm gun;
    private Marksmanship shooting;
    private Vec3 last, aim;
    private long seen, next;
    private int burst, clicks;
    private boolean done;

    public ShootGoal(Gunner mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive() || mob.getMainHandItem().isEmpty()) return false;
        try {
            if (weapon != mob.getMainHandItem()) {
                weapon = mob.getMainHandItem();
                gun = Firearms.of(weapon);
                if (gun != null) gun.taken(mob);
            }
            if (gun == null || !gun.loaded(mob)) return false;
            shooting = Marksmanship.of(Gunner.ID);
            double d = mob.distanceTo(target);
            return d > CLUB && d <= shooting.range() && Smoke.sees(mob, target);
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            gun = null;
            return false;
        }
    }

    @Override
    public boolean canContinueToUse() {
        return !done && weapon == mob.getMainHandItem() && !weapon.isEmpty() && !mob.isDormant();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        done = false;
        burst = clicks = 0;
        next = mob.level().getGameTime() + shooting.raise();
        mob.getNavigation().stop();
        mob.setAct(shooting.raise());
        mob.playSound(MobsSounds.GUNNER_RAISE.get(), 2, 1);
        raise(true);
    }

    @Override
    public void tick() {
        if (!canContinueToUse() || !(mob.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (mob.act() == -4 && mob.actProgress(0) >= 1) mob.setAct(-1);
        LivingEntity target = mob.getTarget();
        if (clicks > 0) {
            if (now < next) return;
            mob.playSound(MobsSounds.GUNNER_DRY.get(), 1, 1);
            next = now + CLICK;
            done = --clicks == 0;
            if (done && (target == null || !target.isAlive() || !Smoke.sees(mob, target))) mob.investigate(last);
            return;
        }
        if (target != null && target.isAlive() && Smoke.sees(mob, target)) {
            double d = mob.distanceTo(target);
            if (d <= CLUB || d > shooting.range()) {
                done = true;
                return;
            }
            last = target.position();
            aim = target.getBoundingBox().getCenter();
            seen = now;
        } else if (last == null || now - seen > MEMORY) {
            if (last != null) mob.investigate(last);
            done = true;
            return;
        }
        mob.getLookControl().setLookAt(aim.x, aim.y, aim.z, 30, 40);
        try {
            if (now < next) {
                if (mob.act() < 0) gun.cycle(mob);
                return;
            }
            mob.getNavigation().stop();
            if (!gun.loaded(mob)) {
                done = true;
                return;
            }
            if (burst == 0) burst = gun.automatic(mob) ? Math.max(1, shooting.burst().sample(mob.getRandom())) : 1;
            Vec3 eye = mob.getEyePosition();
            if (!gun.fire(mob, Gunhand.aim(eye, aim, shooting.spread(), mob.getRandom()), eye.distanceTo(aim))) return;
            mob.setAct(-4);
            Hearing.gunshot(level, mob);
            mob.spentBolt(gun);
            if (!gun.loaded(mob)) {
                clicks = 3;
                next = now + CLICK;
            } else if (--burst == 0) {
                next = now + shooting.pause().sample(mob.getRandom());
                mob.getNavigation().moveTo(last.x, last.y, last.z, 0.55);
            }
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            gun = null;
            done = true;
        }
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        mob.setAct(0);
        last = null;
        if (gun != null) raise(false);
    }

    private void raise(boolean up) {
        try {
            gun.raise(mob, up);
        } catch (LinkageError e) {
            Firearms.unlinked(e);
            gun = null;
            done = true;
        }
    }
}
