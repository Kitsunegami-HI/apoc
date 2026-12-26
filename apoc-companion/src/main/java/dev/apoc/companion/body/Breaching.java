package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.brain.Blast;
import dev.apoc.companion.brain.Breach;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.gear.ordnance.C2ChargeBlock;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceBlast;
import dev.apoc.gear.ordnance.PlacedChargeBlockEntity;
import dev.apoc.lib.service.DoorJams;
import dev.apoc.mobs.bandit.Throwing;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * A companion's hands at the door of a way in (design doc: 实际做法：突入), as her brain gives her the work
 * ({@link Breach.Work}): she opens the door (a wooden one: an iron one she cannot, as villagers cannot, nor a jammed
 * one); throws a flashbang in from just before it, crouched, to come down inside where it blinds none of the squad (as apoc-gear's
 * flashbangs blind: within their reach and in sight of it); sticks a charge on it, her player's, so his detonator sets it
 * off too; sets it off, with a detonator from where she is, else by hand on its own fuse, and gets away. Until the
 * signal and action clips come (the companion spec's 第四批, proposed), the nearest she has stands in.
 */
final class Breaching {
    /** Within this of the door's foot she opens it (blocks); of her work's spot, she is there. */
    static final double DOOR_REACH = 2.2, THERE = 0.6;
    /** How long sticking a charge on takes, and priming one by hand (ticks). */
    static final int PLACE_TICKS = 30, PRIME_TICKS = 10;
    /** Between tries at a throw that would blind one of the squad (ticks). */
    static final int THROW_AGAIN = 10;
    /** A charge's own fuse primed by hand (ticks): apoc-gear's, C2 and C4. */
    static final int C2_FUSE = 30, C4_FUSE = 60;
    /** How far round where it comes down a flashbang may bounce and roll (blocks). */
    static final double ROLL = 1.5;

    private final CompanionEntity her;
    private @Nullable String key;
    private long pathAt = Long.MIN_VALUE / 2, workSince = Long.MIN_VALUE / 2, triedAt = Long.MIN_VALUE / 2;
    private boolean saidNoWay;

    Breaching(CompanionEntity her) {
        this.her = her;
    }

    void tick(Job j, long now) {
        SquadBrain brain = SquadBrains.of(her);
        Breach.Work w = brain == null ? null : brain.work(her.getUUID());
        if (w == null || w.task() != Breach.Task.OPEN && dev.apoc.companion.brain.FireControl.silent(her)) {
            her.getNavigation().stop();
            return;
        }
        if (!j.key().equals(key)) {
            key = j.key();
            workSince = Long.MIN_VALUE / 2;
            triedAt = Long.MIN_VALUE / 2;
        }
        her.setLean(Doing.Lean.NONE);
        switch (w.task()) {
            case OPEN -> open(brain, w, now);
            case THROW -> throwIn(brain, w, now);
            case PLACE -> place(brain, w, now);
            case FIRE -> fire(brain, w, now);
        }
    }

    void stop() {
        key = null;
    }

    // --- opening

    private void open(SquadBrain brain, Breach.Work w, long now) {
        ServerLevel level = (ServerLevel) her.level();
        Vec3 foot = Vec3.atBottomCenterOf(w.door());
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.HOLD);
        if (flat(her.position(), foot) > DOOR_REACH || Math.abs(her.getY() - foot.y) > 1.2) {
            go(w.at(), now);
            return;
        }
        her.getNavigation().stop();
        face(foot);
        BlockState state = level.getBlockState(w.door());
        if (DoorJams.jammed(level, w.door()) || state.getBlock() instanceof DoorBlock d && !d.type().canOpenByHand()) {
            // Jammed, or an iron door: no hand opens it. She says she cannot get through.
            if (!saidNoWay) her.say(dev.apoc.companion.Lines.CANT_REACH);
            saidNoWay = true;
            return;
        }
        if (state.getBlock() instanceof DoorBlock door) {
            door.setOpen(her, level, state, w.door(), true);
        } else if (state.hasProperty(BlockStateProperties.OPEN)) {
            level.setBlock(w.door(), state.setValue(BlockStateProperties.OPEN, true), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        }
        her.act("act_door_push", 12);
        brain.done(her, Breach.Task.OPEN, null);
    }

    // --- a flashbang in

    private void throwIn(SquadBrain brain, Breach.Work w, long now) {
        if (flat(her.position(), w.at()) > THERE) {
            her.setStance(Doing.Stance.STAND);
            go(w.at(), now);
            return;
        }
        her.getNavigation().stop();
        her.setStance(Doing.Stance.CROUCH);
        her.setGun(Doing.Gun.LOWERED);
        Vec3 landing = w.landing();
        if (landing == null) return;
        face(landing);
        if (now - triedAt < THROW_AGAIN) return;
        triedAt = now;
        IItemHandler carried = Carried.of(her);
        int slot = Throws.slot(carried, Throws.Kind.FLASH);
        if (slot < 0) return;
        double blinds = Throwing.blindsWithin(carried.getStackInSlot(slot));
        ServerLevel level = (ServerLevel) her.level();
        Projectile thrown = Throws.throwAt(her, brain, Throws.Kind.FLASH, landing, now, lands -> blindsNone(level, lands, blinds, w.eyes()));
        if (thrown != null) brain.done(her, Breach.Task.THROW, thrown);
    }

    /**
     * Whether a flashbang coming down at {@code lands}, and anywhere it may roll to, blinds none of {@code eyes}: as
     * apoc-gear's blind, within {@code blinds} and in sight of where it goes off.
     */
    static boolean blindsNone(ServerLevel level, Vec3 lands, double blinds, List<Vec3> eyes) {
        for (double[] off : new double[][] {{0, 0}, {ROLL, 0}, {-ROLL, 0}, {0, ROLL}, {0, -ROLL}}) {
            for (double up : new double[] {0.25, 0.9}) {
                Vec3 at = lands.add(off[0], up, off[1]);
                for (Vec3 eye : eyes) if (eye.distanceTo(at) <= blinds && Blast.sees(level, at, eye, List.of())) return false;
            }
        }
        return true;
    }

    // --- a charge

    private void place(SquadBrain brain, Breach.Work w, long now) {
        BlockPos at = w.charge();
        if (at == null) return;
        if (flat(her.position(), w.at()) > THERE) {
            her.setStance(Doing.Stance.STAND);
            go(w.at(), now);
            return;
        }
        her.getNavigation().stop();
        her.setGun(Doing.Gun.LOWERED);
        her.setStance(Doing.Stance.CROUCH);
        face(Vec3.atCenterOf(w.door()));
        if (workSince == Long.MIN_VALUE / 2) {
            workSince = now;
            her.act(her.character().equals(dev.apoc.companion.character.Persona.AKARI) ? "act_knock_twice" : "act_place_charge", PLACE_TICKS);
        }
        if (now - workSince < PLACE_TICKS) return;
        ServerLevel level = (ServerLevel) her.level();
        Item item = (w.c4() ? Ordnance.C4_CHARGE : Ordnance.C2_CHARGE).get();
        Block block = w.c4() ? Ordnance.C4_CHARGE_BLOCK.get() : Ordnance.C2_CHARGE_BLOCK.get();
        BlockState state = block.defaultBlockState().setValue(C2ChargeBlock.FACING, w.out());
        IItemHandler carried = Carried.of(her);
        int slot = -1;
        for (int i = 0; i < carried.getSlots(); i++) if (carried.getStackInSlot(i).is(item)) slot = i;
        if (slot < 0 || !state.canSurvive(level, at)) {
            workSince = Long.MIN_VALUE / 2;
            return;
        }
        level.setBlock(at, state, Block.UPDATE_ALL);
        // Her player's charge: his detonator sets it off as well as hers.
        if (level.getBlockEntity(at) instanceof PlacedChargeBlockEntity be && her.getOwnerUUID() != null) {
            be.setOwner(new OrdnanceBlast.OrdnanceOwner(her.getOwnerUUID(), true));
        }
        carried.extractItem(slot, 1, false);
        Carried.flush(her);
        brain.done(her, Breach.Task.PLACE, null);
    }

    private void fire(SquadBrain brain, Breach.Work w, long now) {
        BlockPos at = w.charge();
        if (at == null) return;
        ServerLevel level = (ServerLevel) her.level();
        boolean detonator = Carried.count(her, new ItemStack(Ordnance.M57_DETONATOR.get())) > 0;
        if (!detonator && flat(her.position(), w.at()) > THERE + 0.4) {
            her.setStance(Doing.Stance.STAND);
            go(w.at(), now);
            return;
        }
        her.getNavigation().stop();
        face(Vec3.atCenterOf(at));
        if (!detonator) {
            if (workSince == Long.MIN_VALUE / 2) {
                workSince = now;
                her.setStance(Doing.Stance.CROUCH);
                her.act("act_place_charge", PRIME_TICKS);
            }
            if (now - workSince < PRIME_TICKS) return;
        }
        if (level.getBlockEntity(at) instanceof PlacedChargeBlockEntity be) be.arm(detonator ? 1 : w.c4() ? C4_FUSE : C2_FUSE);
        brain.done(her, Breach.Task.FIRE, null);
    }

    // --- moving and facing

    private void go(Vec3 to, long now) {
        var nav = her.getNavigation();
        if (nav.isDone() || now - pathAt >= Body.REPICK) {
            pathAt = now;
            // All the way: her work is done in that very cell.
            nav.moveTo(nav.createPath(to.x, to.y, to.z, 0), Fight.JOG);
        }
    }

    private void face(Vec3 at) {
        float want = (float) (Mth.atan2(-(at.x - her.getX()), at.z - her.getZ()) * Mth.RAD_TO_DEG);
        float body = Mth.approachDegrees(her.getYRot(), want, 20);
        her.setYRot(body);
        her.yBodyRot = body;
        her.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    /** For tests' messages. */
    String describe() {
        return "breaching " + key + " since " + workSince;
    }
}
