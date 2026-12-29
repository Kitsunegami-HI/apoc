package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.GunSkill;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.Blackboard;
import dev.apoc.companion.brain.Bounding;
import dev.apoc.companion.brain.CombatProfile;
import dev.apoc.companion.brain.FireControl;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Guns;
import dev.apoc.companion.brain.Jams;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.Positions;
import dev.apoc.companion.brain.Sidearms;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.Stances;
import dev.apoc.companion.brain.TacticalDirective;
import dev.apoc.companion.brain.Terrain;
import dev.apoc.companion.brain.Threats;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.bandit.Gunhand;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.entity.Boats;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Smoke;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A companion's body in a fight (the squad AI plan, 六: 打起来时), at a fighting job of her squad brain's ({@link Job.Kind#FIGHT},
 * a {@link Job.Kind#BOUND} of a retreat, a {@link Job.Kind#DRAG}):
 * <ul>
 *   <li>She picks a point to fight from ({@link Positions}), claims it, and goes there, running when it counts.</li>
 *   <li>There she stands, crouches or lies down by the rules ({@link Stances}), not flipping from one to another.</li>
 *   <li>She can track and fire while moving or peeking. The weapon cycles each shot. A sustained trigger
 *   increases dispersion and releasing it lets the sight settle. She checks sight and friends each shot.</li>
 *   <li>Her player's rule of engagement holds her: on his lead, before the fight begins, she is in cover, gun ready, facing
 *   it; holding fire, only what comes at her point blank.</li>
 *   <li>She reloads when her gun is dry, as the brain lets her (no more than half of them at once), in cover, calling it.</li>
 *   <li>Her gun jammed, she calls it at once, gets out of their sight and clears it there ({@link Unjamming}), then back to
 *   her point; one of the squad covers her meanwhile (the brain's).</li>
 *   <li>Her gun empty or jammed with them on her (or empty with nothing to load it with), she calls it and draws her
 *   sidearm if she has one, and fights with it; once the threat has eased she takes her primary back and reloads or clears
 *   it as ever ({@link Holster}).</li>
 *   <li>She throws what she judges to ({@link Throws}): a grenade at those dug in or bunched up, a flashbang before she
 *   closes in (and waits for it to go off), smoke where the brain asks for it.</li>
 *   <li>Dragging one of her squad who is down back in a retreat.</li>
 * </ul>
 */
public final class Fight {
    /** Ticks between looks for a better point (never while up). */
    static final int REPICK = 40;
    /** Suppression (apoc-mobs', 0–1) at which she stays down, and below which she may come up again; how long at least (ticks). */
    public static final float PINNED = 0.6F;
    static final float UNPINNED = 0.3F;
    static final int STAY_DOWN = 30;
    /**
     * Her speeds in a fight (times her own): running, jogging, dragging someone. Not her following paces ({@link Body}):
     * these are the fight's own, as it was tuned, about 9.7, 6.1 and 2.2 blocks a second (a mob's speed on the ground
     * goes with the square of the modifier).
     */
    static final double RUN = 1.9, JOG = 1.5, DRAG_PACE = 0.9;
    /** How far she slides a tick leaning out or back (blocks). */
    static final double STEP = 0.3;
    /** Within this of her point she is there; of where she leans out to; of its middle, down in cover (blocks). */
    static final double THERE = 0.6, LEANED = 0.1, CENTRE = 0.1;
    /** How long up she waits for a sight of her target before dropping again (ticks); after two such, another point. */
    static final int LOOK_MOST = 25;
    /** Up this long with no shot she can take (ticks), she drops and looks for another point. */
    static final int HELD = 20;
    /** Between looks at whether to throw something (ticks). */
    static final int THINK_THROW = 10;
    /** How much nearer to them a new point takes her (blocks) to throw a flashbang first. */
    static final double CLOSING = 3;
    /** How long at most she waits for her flashbang to go off (ticks): it goes off in two seconds or less. */
    static final int FLASH_WAIT = 80;
    /** How near someone down she gets hold of them (blocks); how near where she drags them into cover she goes. */
    static final double HOLD = 1.8, HAULED = 0.5;
    private static final long LONG_AGO = Long.MIN_VALUE / 2;

    enum Phase { MOVE, DOWN, UP }

    private final CompanionEntity her;
    private @Nullable String jobKey;
    private @Nullable Positions.Pick pick;
    private long pickedAt = LONG_AGO;
    /** Whom she picked her point against. */
    private @Nullable java.util.UUID pickFor;
    private Phase phase = Phase.MOVE;
    private long upAt;
    private int blind, held;
    private final AimTracker aim = new AimTracker();
    private boolean ads, trigger, settling;
    /** When she last had something to aim at: on the move her body stays turned to it {@link #KEEP_FACING} ticks more. */
    private long facedAt = LONG_AGO;
    static final int KEEP_FACING = 10;
    private @Nullable LivingEntity on;
    private long onSince;
    private @Nullable Marksmanship.Part part;
    private long reloadUntil = -1;
    private long pinnedUntil = LONG_AGO;
    private boolean pinned, drawn, dragging, firedSinceReload;
    /** Whether she holds where she stands, having found no point fit to fight from. */
    private boolean holding;
    private final Stances.Keeper stance = new Stances.Keeper();
    private long ownThrew = LONG_AGO, waitUntil = LONG_AGO, nextThrowLook;
    /** A flashbang of hers not yet gone off, that she waits for. */
    private @Nullable net.minecraft.world.entity.projectile.Projectile flashing;
    // getting there
    private @Nullable BlockPos pathedTo;
    private long pathAt = LONG_AGO, retryAt;
    private int fails;
    /** Points she could not get to (or see her target from under a directive), until when she does not try them again. */
    private final java.util.Map<BlockPos, Long> noWay = new java.util.HashMap<>();
    static final int NO_WAY = 200;
    static final int BLIND_WAY = 80;
    private String why = "";
    /** Her gun jammed: where she clears it (null till she knows), since when she makes for it, and whether she has called it. */
    private final Unjamming unjamming;
    private @Nullable Vec3 clearAt;
    private long clearSince;
    private boolean jamCalled;
    /** How long she makes for where she clears it before she clears it where she is (ticks). */
    static final int CLEAR_WAY = 100;
    /** With no sidearm to draw, she looks again this much later (ticks), and not till then. */
    static final int LOOK_AGAIN = 10;
    private long lookAgain;
    private long rlMedDone = -1;
    private int rlMedSlot = -1;
    private @Nullable net.minecraft.world.item.ItemStack rlMedItem;
    private long rlLastThrow = LONG_AGO;

    public Fight(CompanionEntity her) {
        this.her = her;
        this.unjamming = new Unjamming(her);
    }

    public void start() {
        her.getNavigation().stop();
        phase = Phase.MOVE;
        pickedAt = LONG_AGO;
        stance.set(her.stance(), her.level().getGameTime());
    }

    public void stop() {
        her.getNavigation().stop();
        SquadBrain brain = SquadBrains.of(her);
        if (reloadUntil >= 0) {
            // Cut short, nothing was loaded: the reload begins again next time.
            reloadUntil = -1;
            her.stopUsingItem();
            if (brain != null) brain.reloaded(her);
        }
        if (brain != null) brain.board().line(her.getUUID(), null, null);
        // Clearing a jam cut short: it begins again (she has called it already).
        unjamming.cancel();
        clearAt = null;
        Firearm gun = her.firearm();
        if (gun != null && drawn) gun.raise(her, false);
        drawn = ads = trigger = settling = false;
        aim.reset();
        on = null;
        part = null;
        dragging = false;
        rlMedDone = -1;
        rlMedSlot = -1;
        rlMedItem = null;
        her.setLean(Doing.Lean.NONE);
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.HOLD);
        noWay.clear();
        blind = 0;
        held = 0;
        pick = null;
        jobKey = null;
    }

    public void tick() {
        long now = her.level().getGameTime();
        SquadBrain brain = SquadBrains.of(her);
        Job j = her.body().job();
        trigger = false;
        aim.cool(now);
        if (brain == null || !j.kind().fighting()) return;
        // Where she fires along is this tick's only: she sets it anew as she fires (engage), or others keep off an old line.
        brain.board().line(her.getUUID(), null, null);
        if (!j.key().equals(jobKey)) {
            jobKey = j.key();
            rlMedDone = -1;
            rlMedItem = null;
            fails = 0;
            blind = 0;
            held = 0;
            noWay.clear();
            dragging = false;
            pickedAt = LONG_AGO;
            if (pick != null && !inLeash(pick.spot(), j)) pick = null;
            // Another job (an order): a jam she was clearing begins again, wherever it takes her.
            unjamming.cancel();
            clearAt = null;
        }
        Firearm gun = her.firearm();
        if (reloadUntil >= 0 && now >= reloadUntil) finishReload(gun, brain);
        if (j.kind() == Job.Kind.DRAG) {
            drag(j, now);
            return;
        }
        LivingEntity target = FireControl.engage(her, brain, now);
        // An outside directive counts at her fighting job only, not in a bound back or the like (see TacticalDirective).
        TacticalDirective directive = j.kind() == Job.Kind.FIGHT ? TacticalDirective.active(her, now) : null;
        if (directive != null && directive.targetId() != null && (her.getOwnerUUID() == null
                || Squads.orders(her.getOwnerUUID()).focus(her.getUUID()) == null)) {
            Blackboard.Known knownTarget = brain.board().known(directive.targetId());
            if (knownTarget != null && knownTarget.who().isAlive()) {
                target = knownTarget.who();
            }
        }
        boolean may = FireControl.mayFire(her, brain, now);
        if (target != null && pickFor != null && !target.getUUID().equals(pickFor) && phase != Phase.UP) pickedAt = LONG_AGO; // another target: another point, maybe
        Engagement rule = her.getOwnerUUID() == null ? Engagement.DEFAULT : Squads.orders(her.getOwnerUUID()).engagement();

        pinned(now);
        LivingEntity close = FireControl.pointBlank(her, brain, now);
        if (rlMedDone >= 0 && close == null && j.kind() == Job.Kind.FIGHT
                && dev.apoc.companion.brain.WorkCover.protectedWork(her)) {
            // A tactical self-treatment has its own timer, outside the normal Care job.
            her.getNavigation().stop();
            her.setGun(Doing.Gun.LOWERED);
            tickRlMed(now);
            return;
        }
        Holster holster = her.body().holster();
        if (directive == null) {
            // Her gun empty or jammed with them on her, or empty with nothing to load it with: her sidearm, if she has one (副武器).
            if (sidearm(gun, brain, now)) gun = her.firearm();
        } else if (directive.macro() == TacticalDirective.MacroAction.SWAP_WEAPON && !holster.switching()) {
            if (!holster.onSidearm()) {
                if (holster.draw(now)) {
                    her.say(Lines.SIDEARM);
                    gun = her.firearm();
                }
            } else if (holster.canSwitchBack()) {
                holster.back(now);
            }
        } else if (!holster.switching() && !holster.onSidearm() && gun != null
                && !Guns.wornOut(her.getMainHandItem()) && !Jams.jammed(her)
                && !gun.loaded(her) && reloadUntil < 0 && !gun.hasRounds(her, Carried.of(her))) {
            // Hard safety fallback: primary completely out of ammo with no spare rounds left.
            if (holster.draw(now)) {
                her.say(Lines.SIDEARM);
                gun = her.firearm();
            }
        }
        // Drawing a gun or putting one away, or her gun worn out (it does not fire): no shot, no reload, no throw meanwhile.
        boolean busy = holster.switching() || gun != null && Guns.wornOut(her.getMainHandItem());
        boolean jammed = gun != null && Jams.jammed(her);

        // A point to fight from: the directive's (one of those the rules rank best), else none yet, no longer good, or now
        // and then a better one (not while she clears a jam).
        noWay.values().removeIf(until -> until <= now);
        Positions.Pick told = directive == null ? null : directive.pick();
        boolean aboard = her.aboard() != null;
        boolean stay = directive != null && directive.move() == TacticalDirective.Move.HOLD && inLeash(her.blockPosition(), j);
        Vec3 deck = null;
        if (aboard) {
            // Out of the cabin to the nearer deck, then shoot from there. A posted guard keeps her place.
            var post = brain.post(her);
            if (post != null && post.on() == her.aboard()) deck = post.now();
            else if (!stay && BoatGoal.follows(her)) deck = Boats.walkable().deck(her.aboard(), her).orElse(null);
            stay = deck == null || flat(her.position(), deck) <= 0.2;
            holding = stay;
            pick = new Positions.Pick(stay ? her.blockPosition() : BlockPos.containing(deck), Stances.Cover.NONE, Doing.Lean.NONE, null, false, 0);
            if (stay) her.getNavigation().stop();
            brain.board().claim(her.getUUID(), stay ? her.position() : deck);
        } else if (stay) {
            if (pick == null || flat(her.position(), Vec3.atBottomCenterOf(pick.spot())) > THERE && phase != Phase.UP) {
                pick = new Positions.Pick(her.blockPosition(), Stances.Cover.NONE, Doing.Lean.NONE, null, false, 0);
                holding = true;
            }
            her.getNavigation().stop();
            brain.board().claim(her.getUUID(), her.position());
        } else if (told != null && inLeash(told.spot(), j) && !noWay.containsKey(told.spot()) && Spots.clear(her, brain, Vec3.atBottomCenterOf(told.spot()))) {
            if (pick == null || holding || !told.spot().equals(pick.spot())) {
                holding = false;
                blind = 0;
                held = 0;
                pick = told;
                phase = Phase.MOVE;
                pickedAt = now;
                pickFor = target == null ? null : target.getUUID();
                brain.board().claim(her.getUUID(), Vec3.atBottomCenterOf(told.spot()));
            }
        } else {
            boolean bad = pick != null && (!inLeash(pick.spot(), j) || !Spots.clear(her, brain, Vec3.atBottomCenterOf(pick.spot())));
            if (pick == null || bad || !jammed && phase != Phase.UP && reloadUntil < 0 && now - pickedAt >= REPICK && (now + her.getId()) % 5 == 0) {
                repick(j, brain, target, rule, now);
            }
        }

        // Her gun jammed (lib 1.35.0): under rules (or CLEAR_JAM directive) clear it in cover immediately; under another
        // RL directive (move, hunker, throw, medicate) cancel clearing and let the directive run while firing/reloading stay blocked.
        if (jammed && !holster.switching()) {
            if (directive == null || directive.macro() == TacticalDirective.MacroAction.CLEAR_JAM) {
                if (aboard) clearAt = her.position();
                else if (directive != null && directive.pick() != null && clearAt == null) {
                    Vec3 toldSpot = Vec3.atBottomCenterOf(directive.pick().spot());
                    if (!Jams.seen(her.level(), toldSpot, brain.board().known())) {
                        clearAt = toldSpot;
                        clearSince = now;
                    }
                }
                unjam(j, brain, target, now);
                return;
            }
            unjamming.cancel();
            clearAt = null;
        } else if (jamCalled || clearAt != null) {
            jamCalled = false;
            clearAt = null;
            unjamming.cancel();
        }

        if (close == null && !busy && !jammed && reloadUntil < 0) {
            if (directive != null) handleDirectiveThrow(directive, target, brain, now);
            else if (now >= nextThrowLook) {
                nextThrowLook = now + THINK_THROW;
                considerThrow(brain, now);
            }
        }
        boolean defend = !FireControl.silent(her) && close != null && gun != null && !busy && !jammed && gun.loaded(her) && reloadUntil < 0;
        if (defend) {
            rlMedDone = -1;
            rlMedItem = null;
            target = close;
            may = true;
        }
        // A flashbang of hers on its way: she waits for it to go off before closing in.
        if (!defend && waiting(now)) {
            her.getNavigation().stop();
            her.setLean(Doing.Lean.NONE);
            face(knownPoint(target), j.yaw());
            return;
        }

        // Tactical reload directive (even if magazine is not empty) or automatic dry reload.
        boolean wantTacticalReload = !defend && directive != null && directive.macro() == TacticalDirective.MacroAction.TACTICAL_RELOAD;
        if (gun != null && !busy && !jammed && reloadUntil < 0 && (!gun.loaded(her) || wantTacticalReload)) {
            reload(gun, brain, now, wantTacticalReload);
        }

        Vec3 spot = pick != null && !holding ? (deck != null ? deck : Vec3.atBottomCenterOf(pick.spot())) : her.position();
        boolean leaningOut = phase == Phase.UP && pick != null && pick.leanAt() != null;
        boolean ready = gun != null && !busy && !jammed && reloadUntil < 0 && gun.loaded(her);
        if (!stay && (aboard || flat(her.position(), spot) > THERE) && !leaningOut && !waiting(now)) {
            moveTo(spot, j, brain, target, now);
            if (target != null && may && ready) engage(target, gun, brain, j, now, directive, defend);
            else if (target != null && now - facedAt <= KEEP_FACING) keepFacing(target, j, now);
            return;
        }
        boolean arrived = phase == Phase.MOVE;
        if (arrived) phase = Phase.DOWN;
        if (pick != null) brain.board().claim(her.getUUID(), spot);
        takeStance(brain, target, arrived, now, aboard ? Doing.Stance.STAND : directive == null ? null : directive.stance());

        if (!defend && directive != null && directive.macro() == TacticalDirective.MacroAction.SELF_MEDICATE) {
            down(target, j);
            tickRlMed(now);
            return;
        } else {
            rlMedDone = -1;
            rlMedItem = null;
        }
        boolean cover = pick != null && pick.cover() != Stances.Cover.NONE;
        boolean tuck = directive == null ? pinned && cover : !directive.peek() && cover;
        if (!ready || target == null || !may || !defend && (tuck || wantTacticalReload)) {
            down(target, j);
            return;
        }
        if (phase != Phase.UP) {
            phase = Phase.UP;
            upAt = now;
        }
        Doing.Lean lean = pick == null ? Doing.Lean.NONE : pick.peek();
        if (pick != null && pick.leanAt() != null) {
            Vec3 out = Vec3.atBottomCenterOf(pick.leanAt());
            if (flat(her.position(), out) > LEANED) strafe(out);
            else her.getNavigation().stop();
        } else her.getNavigation().stop();
        her.setLean(lean);
        engage(target, gun, brain, j, now, directive, defend);
    }

    // --- her point

    private void repick(Job j, SquadBrain brain, @Nullable LivingEntity target, Engagement rule, long now) {
        BlockPos was = pick == null ? null : pick.spot();
        noWay.values().removeIf(until -> until <= now);
        Positions.Pick next = Positions.pick(her, brain, j, target, was, rule.quiet(), noWay::containsKey);
        why = Positions.last;
        pickedAt = now;
        pickFor = target == null ? null : target.getUUID();
        if (next == null) {
            // No point fit to fight from about her (in the open with those who shoot, say): she holds where she stands.
            holding = true;
            pick = new Positions.Pick(her.blockPosition(), Stances.Cover.NONE, Doing.Lean.NONE, null, target != null && her.hasLineOfSight(target), 0);
            return;
        }
        holding = false;
        // Closing in on them: a flashbang first, if she has one and it is hers to throw, and wait for it to go off.
        if (TacticalDirective.active(her, now) == null && target != null && !next.spot().equals(was) && Throws.carries(her, Throws.Kind.FLASH)) closingIn(next, target, brain, now);
        pick = next;
        brain.board().claim(her.getUUID(), Vec3.atBottomCenterOf(next.spot()));
    }

    private boolean inLeash(BlockPos spot, Job j) {
        return Math.hypot(spot.getX() + 0.5 - j.anchor().x, spot.getZ() + 0.5 - j.anchor().z) <= Math.max(1.5, j.leash()) + 1;
    }

    private void moveTo(Vec3 spot, Job j, SquadBrain brain, @Nullable LivingEntity target, long now) {
        phase = Phase.MOVE;
        her.setLean(Doing.Lean.NONE);
        stance.set(Doing.Stance.STAND, now);
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.HOLD);
        brain.board().line(her.getUUID(), null, null);
        double d = flat(her.position(), spot);
        boolean hurry = j.urgent() || d > 4 || brain.board().known().stream().anyMatch(k -> Threats.shoots(k.who()));
        go(spot, hurry ? RUN : JOG, now, j);
        if (target != null && d < 6) face(knownPoint(target), j.yaw());
    }

    // --- how she stands

    /** How she stands there: by the rules, as soon as she gets there (on the way she stood), else not flipping. */
    private void takeStance(SquadBrain brain, @Nullable LivingEntity target, boolean arrived, long now, @Nullable Doing.Stance override) {
        double infected = Double.POSITIVE_INFINITY;
        for (Blackboard.Known k : brain.board().known()) {
            if (Threats.kind(k.who()) == Threats.Kind.INFECTED || Threats.kind(k.who()) == Threats.Kind.ELITE) infected = Math.min(infected, k.at().distanceTo(her.position()));
        }
        Stances.Cover cover = pick == null ? Stances.Cover.NONE : pick.cover();
        boolean leaning = pick != null && (pick.peek() == Doing.Lean.LEFT || pick.peek() == Doing.Lean.RIGHT);
        double range = target == null ? Double.POSITIVE_INFINITY : target.distanceTo(her);
        WeaponClass w = her.weapon();
        Stances.Situation s = new Stances.Situation(false, Terrain.roofed(her.level(), her.blockPosition()), infected, cover, leaning, range,
                target != null && Threats.shoots(target), w == WeaponClass.MARKSMAN || w == WeaponClass.MG, pinned);
        Doing.Stance want = Stances.of(s);
        if (override != null && (override != Doing.Stance.PRONE || Stances.proneAllowed(s))) {
            want = override;
        }
        boolean forced = arrived || override != null && (want != Doing.Stance.PRONE || Stances.proneAllowed(s))
                || want == Doing.Stance.STAND && infected <= 8 || stance.now() == Doing.Stance.PRONE && !Stances.proneAllowed(s);
        her.setStance(stance.next(want, forced, now));
    }

    // --- down and up

    /** Down in cover (or as she is, with none): leaning no more, back on her point, gun ready, facing her target or her way. */
    private void down(@Nullable LivingEntity target, Job j) {
        if (phase == Phase.UP) phase = Phase.DOWN;
        her.setLean(Doing.Lean.NONE);
        // Right on her point: a little off it, the cover may not cover her.
        if (pick != null && pick.cover() != Stances.Cover.NONE && flat(her.position(), Vec3.atBottomCenterOf(pick.spot())) > CENTRE) strafe(Vec3.atBottomCenterOf(pick.spot()));
        else her.getNavigation().stop();
        her.setGun(Doing.Gun.HOLD);
        if (ads && her.firearm() != null) her.firearm().raise(her, false);
        ads = false;
        face(knownPoint(target), j.yaw());
    }

    private @Nullable Vec3 knownPoint(@Nullable LivingEntity target) {
        SquadBrain brain = SquadBrains.of(her);
        Blackboard.Known known = brain == null || target == null ? null : brain.board().known(target.getUUID());
        return known == null ? null : known.at().add(0, 1, 0);
    }

    /** The rules choose a trigger, never a mandatory burst length. The policy may keep firing at any range. */
    public boolean ruleTrigger(double range) {
        return range <= 24 || aim.multiplier() < (settling ? 1.18 : 1.65);
    }

    public boolean trigger() { return trigger; }
    public boolean ads() { return ads; }
    public double dispersion() { return aim.multiplier(); }
    public double aimError() { return aim.error(); }
    public long sinceShot(long now) { return aim.sinceShot(now); }
    public boolean aimed(long now) { return aim.ready(now); }

    /** Common moving, stationary and emergency fire. Gun timers, not policy frames, govern cycling. */
    private void engage(LivingEntity target, Firearm gun, SquadBrain brain, Job j, long now,
                        @Nullable TacticalDirective directive, boolean defend) {
        if (FireControl.silent(her)) return;
        Marksmanship m = GunSkill.with(her, CombatProfile.shooting(her.persona().specialty()));
        // A stale contact should not monopolize the gun when another known enemy is in plain sight.
        if (!defend && (directive == null || directive.targetId() == null) && !her.getSensing().hasLineOfSight(target)) {
            for (Blackboard.Known contact : brain.board().known()) {
                LivingEntity visible = contact.who();
                if (visible != target && visible.isAlive() && her.getSensing().hasLineOfSight(visible)
                        && sees(her.getEyePosition(), Gunhand.point(visible, Marksmanship.Part.CHEST))) {
                    target = visible;
                    break;
                }
            }
        }
        if (on != target) {
            on = target;
            part = null;
            held = 0;
        }
        Vec3 eye = her.getEyePosition();
        Vec3 point = aimPoint(target, eye, m);
        if (point == null) {
            keepFacing(target, j, now);
            if (phase == Phase.UP && now - upAt >= LOOK_MOST) {
                if (++blind >= (directive != null && pick != null && !pick.sees() ? 1 : 2)) {
                    blind = 0;
                    pickedAt = LONG_AGO;
                    if (directive != null && pick != null) noWay.put(pick.spot(), now + BLIND_WAY);
                }
                down(target, j);
            }
            return;
        }
        blind = 0;
        upAt = now;
        Vec3 delta = point.subtract(eye);
        double range = delta.length();
        boolean wantAds = !defend && (directive == null ? range >= 9 : directive.ads());
        if (!drawn) {
            gun.taken(her);
            drawn = true;
        }
        if (ads != wantAds) gun.raise(her, wantAds);
        ads = wantAds;
        her.setGun(Doing.Gun.AIM);
        trigger = defend || (directive == null ? ruleTrigger(range) : directive.trigger());
        settling = directive == null && !trigger;
        boolean acquire = aim.acquiring(target.getId(), now);
        if (acquire) onSince = now;
        boolean reacted = aim.track(now, target.getId(), her.getYHeadRot(), her.getXRot(),
                Math.toDegrees(Math.atan2(-delta.x, delta.z)), -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())),
                acquire ? her.getRandom().nextFloat() : 0, acquire ? GunSkill.times(her, Skills.REACTION_TIME) : 1);
        Vec3 sight = eye.add(Vec3.directionFromRotation((float) aim.pitch(), (float) aim.yaw()).scale(range));
        face(sight, j.yaw());
        her.footwork().hold();
        facedAt = now;
        if (!trigger || !reacted || aim.error() > Math.max(3, Math.toDegrees(Math.atan2(0.6, range)))) return;
        brain.board().line(her.getUUID(), eye, sight);
        if (!clearOfFriends(brain, target, eye, point) || !clearOfFriends(brain, target, eye, sight)) {
            if (++held >= HELD && phase == Phase.UP) {
                held = 0;
                pickedAt = LONG_AGO;
                if (directive != null && pick != null) noWay.put(pick.spot(), now + BLIND_WAY / 2);
                down(target, j);
            }
            return;
        }
        held = 0;
        double spread = m.spread() * m.straying((now - onSince) / 20.0, 0, her.awareness().gait(target), moving(),
                her.awareness().suppression(), her.getHealth() < her.getMaxHealth() / 2, false);
        Vec3 shot = Gunhand.aim(eye, sight, spread * aim.multiplier() * (ads ? 1 : 1.35), her.getRandom());
        if (!clearOfFriends(brain, target, eye, eye.add(shot.scale(range))) || !gun.fire(her, shot, range)) return;
        her.fired();
        brain.board().fired();
        firedSinceReload = true;
        aim.shot(now, m.burstClimb());
    }

    /**
     * Nothing to aim at this tick (out of sight, or she reloads): turned at where it was, and on the move her body with her a
     * moment longer, so that a tree passed does not spin her round; then she turns to where she goes.
     */
    private void keepFacing(LivingEntity target, Job j, long now) {
        face(knownPoint(target), j.yaw());
        if (now - facedAt <= KEEP_FACING) her.footwork().hold();
    }

    /** Retain a weighted body part only while it remains visible. */
    private @Nullable Vec3 aimPoint(LivingEntity target, Vec3 eye, Marksmanship m) {
        if (part != null && sees(eye, Gunhand.point(target, part))) return Gunhand.point(target, part);
        Set<Marksmanship.Part> sight = EnumSet.noneOf(Marksmanship.Part.class);
        for (Marksmanship.Part p : Marksmanship.Part.values()) if (sees(eye, Gunhand.point(target, p))) sight.add(p);
        part = m.pick(sight, eye.distanceTo(target.getEyePosition()), her.getRandom());
        return part == null ? null : Gunhand.point(target, part);
    }

    /** A clean potential shot. Do not sample a body part or wait for ADS before deciding how to aim. */
    public boolean firingLane(SquadBrain brain, LivingEntity target) {
        Vec3 eye = her.getEyePosition();
        for (Marksmanship.Part part : Marksmanship.Part.values()) {
            Vec3 point = Gunhand.point(target, part);
            if (sees(eye, point) && clearOfFriends(brain, target, eye, point)) return true;
        }
        return false;
    }

    private boolean sees(Vec3 eye, Vec3 point) {
        return her.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, her)).getType() == HitResult.Type.MISS
                && (!(her.level() instanceof ServerLevel level) || Smoke.through(level, eye, point));
    }

    /** Whether none of her squad is within half a block of the line from {@code eye} to {@code point}. */
    /** How near one of hers pressed up against her a round may pass (blocks). */
    private static final double BRUSH = 0.1;

    private boolean clearOfFriends(SquadBrain brain, LivingEntity target, Vec3 eye, Vec3 point) {
        AABB along = new AABB(eye, point).inflate(FireGoal.IN_THE_WAY);
        for (Entity e : her.level().getEntities(her, along, e -> e != target && e instanceof LivingEntity && brain.ours(e))) {
            AABB body = e.getBoundingBox(), danger = body.inflate(FireGoal.IN_THE_WAY);
            if (danger.contains(eye)) {
                // Pressed up against her, they are within the margin whichever way she fires: only a round through them counts.
                if (body.contains(eye) || body.inflate(BRUSH).clip(eye, point).isPresent()) return false;
            } else if (danger.contains(point) || danger.clip(eye, point).isPresent()) return false;
        }
        return true;
    }

    // --- reloading

    /** Her gun is dry: she reloads from what she carries, as the brain lets her (half of them at most at once), calling it. */
    private void reload(Firearm gun, SquadBrain brain, long now) {
        reload(gun, brain, now, false);
    }

    private void reload(Firearm gun, SquadBrain brain, long now, boolean allowPartial) {
        if (reloadUntil >= 0 || !gun.hasRounds(her, Carried.of(her))) return;
        if (allowPartial && Guns.full(her)) return;
        if (!brain.mayReload(her, 60, now)) return;
        int ticks = GunSkill.ticks(her, gun.reload(her), Skills.RELOAD_TIME);
        brain.reloadingUntil(her, now + ticks);
        reloadUntil = now + ticks;
        her.reloading(ticks, true);
        // She calls it when she has emptied it at them (not loading up before a shot, not sneaking about holding fire).
        if (firedSinceReload && brain.fighting() && !Squads.orders(her.getOwnerUUID()).engagement().quiet()) her.say(Lines.RELOADING);
        firedSinceReload = false;
    }

    public boolean medicating() { return rlMedDone >= 0; }

    private void tickRlMed(long now) {
        net.neoforged.neoforge.items.IItemHandlerModifiable carried = Carried.of(her);
        if (rlMedDone >= 0) {
            if (now < rlMedDone) return;
            if (rlMedSlot >= 0 && rlMedSlot < carried.getSlots() && rlMedItem != null) {
                net.minecraft.world.item.ItemStack there = carried.getStackInSlot(rlMedSlot);
                if (net.minecraft.world.item.ItemStack.isSameItemSameComponents(there, rlMedItem)
                        && dev.apoc.lib.service.MedicalApi.get().use(her, there)) {
                    net.minecraft.world.item.ItemStack kind = there.copyWithCount(1);
                    if (there.isDamageableItem() && there.getDamageValue() + 1 < there.getMaxDamage()) {
                        net.minecraft.world.item.ItemStack worn = there.copy();
                        worn.setDamageValue(there.getDamageValue() + 1);
                        carried.setStackInSlot(rlMedSlot, worn);
                    } else {
                        carried.extractItem(rlMedSlot, 1, false);
                    }
                    Carried.flush(her);
                    if (Carried.count(her, kind) == 0) her.say(Lines.LOW_MEDS);
                }
            }
            rlMedDone = -1;
            rlMedSlot = -1;
            rlMedItem = null;
            return;
        }
        for (int i = 0; i < carried.getSlots(); i++) {
            net.minecraft.world.item.ItemStack s = carried.getStackInSlot(i);
            if (s.isEmpty()) continue;
            dev.apoc.lib.service.MedicalApi.Use use = dev.apoc.lib.service.MedicalApi.get().plan(her, s);
            if (use == null) continue;
            rlMedSlot = i;
            rlMedItem = s.copy();
            int ticks = Math.max(1, use.ticks());
            rlMedDone = now + ticks;
            her.act("act_med_" + use.motion(), ticks);
            return;
        }
    }

    private void finishReload(@Nullable Firearm gun, SquadBrain brain) {
        reloadUntil = -1;
        brain.reloaded(her);
        if (gun == null) return;
        gun.load(her, Carried.of(her));
        Carried.flush(her);
        if (!gun.hasRounds(her, Carried.of(her))) her.say(Lines.LOW_AMMO); // her last magazine in
    }

    /** Whether {@code her} is reloading now (for tests and her screen). */
    public boolean reloadingNow() {
        return reloadUntil >= 0;
    }

    // --- her sidearm

    /**
     * Whether she draws her sidearm now (design doc: 副武器; {@link Holster}): her primary in her hand, empty or jammed, and
     * things urgent ({@link Sidearms#urgent}: one of them close, or one after her, or a hit on her just now), or empty with
     * nothing among what she carries to load it with; and a sidearm she can fire ({@link Sidearms#find}). A reload or a
     * clearing of her primary under way is cut short. She calls it ({@link Lines#SIDEARM}).
     */
    private boolean sidearm(@Nullable Firearm gun, SquadBrain brain, long now) {
        Holster holster = her.body().holster();
        if (gun == null || now < lookAgain || holster.switching() || holster.onSidearm() || Guns.wornOut(her.getMainHandItem())) return false;
        boolean jammed = Jams.jammed(her), dry = !gun.loaded(her);
        if (!jammed && !dry) return false;
        boolean urgent = Sidearms.urgent(her, brain.board().known(), now);
        boolean spent = dry && !jammed && reloadUntil < 0 && !gun.hasRounds(her, Carried.of(her));
        if (!urgent && !spent) return false;
        if (!holster.draw(now)) {
            lookAgain = now + LOOK_AGAIN;
            return false;
        }
        her.say(Lines.SIDEARM);
        return true;
    }

    /**
     * Another gun in her hand now (her sidearm drawn, or put away: {@link Holster}): a reload or a clearing of the one before
     * is cut short, nothing loaded; the new one is brought up anew when she fires.
     */
    void switched() {
        SquadBrain brain = SquadBrains.of(her);
        if (reloadUntil >= 0) {
            reloadUntil = -1;
            her.stopUsingItem();
            if (brain != null) brain.reloaded(her);
        }
        unjamming.cancel();
        clearAt = null;
        jamCalled = false;
        rlMedDone = -1;
        rlMedSlot = -1;
        rlMedItem = null;
        Firearm now = her.firearm();
        if (drawn && now != null) now.raise(her, false);
        drawn = ads = trigger = settling = false;
        aim.reset();
        on = null;
        part = null;
        firedSinceReload = false;
    }

    // --- a jam

    /**
     * Her gun jammed in a fight (design doc: 卡壳): she calls it at once, makes for where she clears it ({@link Jams#where}:
     * where she is, her point, or the nearest place near, out of the sight of the known enemies who shoot), running, and
     * there, crouched and facing them, clears it ({@link Unjamming}); then back to her point. Not got there in
     * {@link #CLEAR_WAY}, she clears it where she is. Moved off it (she goes back and begins again), hit hard, or another
     * job, it begins again.
     */
    private void unjam(Job j, SquadBrain brain, @Nullable LivingEntity target, long now) {
        if (!jamCalled) {
            jamCalled = true;
            her.say(Lines.JAMMED);
        }
        if (clearAt == null) {
            clearAt = Jams.where(her.level(), her.position(), pick == null || holding ? null : Vec3.atBottomCenterOf(pick.spot()), brain.board().known());
            clearSince = now;
        }
        if (phase == Phase.UP) phase = Phase.DOWN;
        her.setLean(Doing.Lean.NONE);
        brain.board().line(her.getUUID(), null, null);
        // Within her point's reach of it to begin; once at it, pushed about by less than a hit's knock, she keeps on.
        if (flat(her.position(), clearAt) > (unjamming.clearing() ? Unjamming.MOVED : THERE)) {
            if (now - clearSince < CLEAR_WAY) {
                unjamming.cancel();
                phase = Phase.MOVE;
                stance.set(Doing.Stance.STAND, now);
                her.setStance(Doing.Stance.STAND);
                her.setGun(Doing.Gun.HOLD);
                go(clearAt, RUN, now, j);
                return;
            }
            clearAt = her.position();
        }
        her.getNavigation().stop();
        stance.set(Doing.Stance.CROUCH, now);
        her.setStance(Doing.Stance.CROUCH);
        her.setGun(Doing.Gun.HOLD);
        if (ads && her.firearm() != null) her.firearm().raise(her, false);
        ads = false;
        face(knownPoint(target), j.yaw());
        if (!unjamming.tick(now)) return;
        // Cleared: resume her fighting job.
        clearAt = null;
        jamCalled = false;
        phase = Phase.DOWN;
    }

    /** Whether she is clearing a jam now, there (for tests). */
    public boolean clearing() {
        return unjamming.clearing();
    }

    // --- throwing

    /** Shared by the action mask and execution. The actual trajectory is also checked by Throws.throwAt. */
    public boolean canThrow(Throws.Kind kind, SquadBrain brain, @Nullable Vec3 at, long now) {
        if (at == null || reloadUntil >= 0 || her.body().holster().switching() || Jams.jammed(her)
                || now - rlLastThrow < 20 || now - ownThrew < Throws.OWN_EVERY
                || now - brain.board().threwAt() < Throws.SQUAD_EVERY || !Throws.allowed(her, brain, now)) return false;
        double distance = at.distanceTo(her.position());
        if (kind == Throws.Kind.FRAG && (distance < Throws.FRAG_NEAR || distance > Throws.FRAG_FAR)) return false;
        if (kind == Throws.Kind.FLASH && (distance < Throws.FLASH_NEAR || distance > Throws.FLASH_FAR)) return false;
        var carried = Carried.of(her);
        int slot = Throws.slot(carried, kind);
        return slot >= 0 && !Throws.catches(at, Throws.burst(carried.getStackInSlot(slot), kind), Throws.friends(her, brain));
    }

    public @Nullable Vec3 smokePoint(SquadBrain brain) {
        Vec3 requested = brain.smokeFor(her.getUUID());
        if (requested != null) return requested;
        Vec3 anchor = her.position();
        for (LivingEntity mate : brain.members()) {
            if (SquadBrain.down(mate)) {
                anchor = mate.position();
                break;
            }
        }
        Vec3 threat = null;
        for (Blackboard.Known k : brain.board().known()) {
            if (Threats.shoots(k.who()) && (threat == null || k.at().distanceToSqr(anchor) < threat.distanceToSqr(anchor))) {
                threat = k.at();
            }
        }
        return threat == null ? null : anchor.lerp(threat, 0.4);
    }

    private void handleDirectiveThrow(TacticalDirective directive, @Nullable LivingEntity target, SquadBrain brain, long now) {
        Throws.Kind kind = switch (directive.macro()) {
            case THROW_FRAG -> Throws.Kind.FRAG;
            case THROW_FLASH_PUSH -> Throws.Kind.FLASH;
            case THROW_SMOKE -> Throws.Kind.SMOKE;
            default -> null;
        };
        if (kind == null) return;
        Blackboard.Known k = target == null ? null : brain.board().known(target.getUUID());
        Vec3 at = kind == Throws.Kind.SMOKE ? smokePoint(brain) : k == null ? null : k.at();
        if (!canThrow(kind, brain, at, now)) return;
        rlLastThrow = now;
        var projectile = Throws.throwAt(her, brain, kind, at, now);
        if (projectile == null) return;
        ownThrew = now;
        if (kind == Throws.Kind.FLASH) {
            flashing = projectile;
            waitUntil = now + FLASH_WAIT;
        } else if (kind == Throws.Kind.SMOKE && brain.smokeFor(her.getUUID()) != null) brain.smoked(her.getUUID());
    }

    /** Whether to throw something now, as she judges: smoke the brain asked her for; a grenade at those dug in or bunched up. */
    private void considerThrow(SquadBrain brain, long now) {
        if (!Throws.allowed(her, brain, now) || reloadUntil >= 0 || now - ownThrew < Throws.OWN_EVERY || now - brain.board().threwAt() < Throws.SQUAD_EVERY) return;
        if (brain.smokeFor(her.getUUID()) != null) {
            if (Throws.askedSmoke(her, brain, now)) ownThrew = now;
            return;
        }
        if (!Throws.carries(her, Throws.Kind.FRAG)) return;
        List<Blackboard.Known> known = brain.board().known();
        List<Vec3> where = known.stream().map(Blackboard.Known::at).toList();
        Blackboard.Known best = null;
        int most = 0;
        for (Blackboard.Known k : known) {
            double d = k.at().distanceTo(her.position());
            if (d < Throws.FRAG_NEAR || d > Throws.FRAG_FAR || !k.who().isAlive()) continue;
            int bunched = Throws.bunched(k.at(), where);
            boolean shoots = Threats.shoots(k.who());
            boolean dugIn = shoots && now - k.seen() >= Throws.DUG_IN && Throws.hidden(her, k.who(), k.at());
            int worth = dugIn ? 2 + bunched : shoots && bunched >= 2 || bunched >= 3 ? bunched : 0;
            if (worth > most) {
                most = worth;
                best = k;
            }
        }
        if (best == null) return;
        if (Throws.throwAt(her, brain, Throws.Kind.FRAG, best.at(), now) != null) ownThrew = now;
    }

    /** About to close in on {@code target}'s lot by going to {@code next}: a flashbang at them first, and wait till it goes off. */
    private void closingIn(Positions.Pick next, LivingEntity target, SquadBrain brain, long now) {
        if (!Throws.allowed(her, brain, now) || now - ownThrew < Throws.OWN_EVERY || now - brain.board().threwAt() < Throws.SQUAD_EVERY) return;
        Blackboard.Known k = brain.board().known(target.getUUID());
        Vec3 at = k != null ? k.at() : target.position();
        double from = at.distanceTo(her.position()), to = at.distanceTo(Vec3.atBottomCenterOf(next.spot()));
        if (from < Throws.FLASH_NEAR || from > Throws.FLASH_FAR || from - to < CLOSING) return;
        flashing = Throws.throwAt(her, brain, Throws.Kind.FLASH, at, now);
        if (flashing == null) return;
        ownThrew = now;
        waitUntil = now + FLASH_WAIT;
    }

    /** Whether she waits for a flashbang of hers to go off (it is gone from the world once it has) before closing in. */
    public boolean waiting(long now) {
        if (flashing != null && flashing.isRemoved()) flashing = null;
        return flashing != null && now < waitUntil;
    }

    // --- dragging

    /** One of her squad down in a retreat: to them, hold of them, and back to the point, them behind her. */
    private void drag(Job j, long now) {
        her.setLean(Doing.Lean.NONE);
        her.setStance(Doing.Stance.STAND);
        her.setGun(Doing.Gun.LOWERED);
        Entity e = j.about() == null ? null : ((ServerLevel) her.level()).getEntity(j.about());
        if (!(e instanceof LivingEntity down) || !SquadBrain.down(down)) {
            dragging = false;
            her.getNavigation().stop();
            return;
        }
        if (!dragging) {
            if (her.distanceTo(down) > HOLD) {
                if (pinned(now)) {
                    // Too much fire to get to them: she stays down and says so.
                    her.getNavigation().stop();
                    her.setStance(Doing.Stance.CROUCH);
                    her.say(Lines.CANT_REACH);
                    return;
                }
                go(down.position(), RUN, now, j);
                return;
            }
            dragging = true;
            dev.apoc.companion.speech.Reactions.make(her, dev.apoc.companion.speech.Reactions.DRAG);
        }
        // Back to a point (a retreat), near enough; into cover, all the way, so the one behind her is in it too.
        if (flat(her.position(), j.anchor()) > (j.leash() < Bounding.THERE ? HAULED : 1.0)) go(j.anchor(), DRAG_PACE, now, j);
        else her.getNavigation().stop();
        Vec3 behind = her.position().subtract(Formation.travel(her.yBodyRot).scale(0.9));
        if (flat(down.position(), behind) > 0.3) {
            if (down instanceof ServerPlayer p) p.teleportTo(behind.x, her.getY(), behind.z);
            else down.teleportTo(behind.x, her.getY(), behind.z);
        }
    }

    /** Whether rounds keep her down now (apoc-mobs' suppression), from {@link #PINNED} until below {@link #UNPINNED}. */
    private boolean pinned(long now) {
        return pinned(now, PINNED);
    }

    private boolean pinned(long now, float threshold) {
        float suppression = her.awareness().suppression();
        if (suppression >= threshold) {
            pinned = true;
            pinnedUntil = now + STAY_DOWN;
        } else if (pinned && suppression < Math.min(UNPINNED, threshold * 0.5F) && now >= pinnedUntil) {
            pinned = false;
        }
        return pinned;
    }

    /** Whether she has hold of one down she is dragging (for tests). */
    public boolean dragging() {
        return dragging;
    }

    // --- moving and facing

    private void go(Vec3 to, double speed, long now, Job job) {
        if (now < retryAt || !her.onGround() && !her.isInWater()) return;
        var nav = her.getNavigation();
        if (her.aboard() != null) {
            if (nav.isDone() || now - pathAt >= Body.REPICK) {
                nav.moveTo(to.x, to.y, to.z, speed);
                pathAt = now;
            }
            return;
        }
        BlockPos target = BlockPos.containing(to);
        if (nav.isDone() || !target.equals(pathedTo) || now - pathAt >= Body.REPICK) {
            pathAt = now;
            pathedTo = target;
            Path path = nav.createPath(to.x, to.y, to.z, 0);
            boolean none = path == null || !path.canReach() && (path.getEndNode() == null || path.getEndNode().distanceTo(target) > 1.5F);
            if (none) {
                retryAt = now + Body.NO_PATH / 2;
                if (++fails >= Body.TRIES) {
                    // No way there: one she is dragging to, the brain hears of; a point to fight from, she looks for another.
                    if (job.kind() == Job.Kind.DRAG) SquadBrains.unreachable(her, job);
                    else if (pick != null) noWay.put(pick.spot(), now + NO_WAY);
                    pick = null;
                    pickedAt = LONG_AGO;
                    fails = 0;
                }
                if (path == null) return;
            } else {
                fails = 0;
            }
            nav.moveTo(path, speed);
        }
        nav.setSpeedModifier(speed);
    }

    /** A short step toward {@code to}, sideways as she faces, no path needed (leaning out and back): a slide, at most {@link #STEP} a tick. */
    private void strafe(Vec3 to) {
        her.getNavigation().stop();
        Vec3 d = new Vec3(to.x - her.getX(), 0, to.z - her.getZ());
        double len = d.length();
        if (len < 1e-3) return;
        her.move(net.minecraft.world.entity.MoverType.SELF, len > STEP ? d.scale(STEP / len) : d);
    }

    /** Turns her, body and head, toward {@code at} (or {@code yaw} for none). */
    private void face(@Nullable Vec3 at, float yaw) {
        float want = at == null ? yaw : (float) (Mth.atan2(-(at.x - her.getX()), at.z - her.getZ()) * Mth.RAD_TO_DEG);
        float body = Mth.approachDegrees(her.getYRot(), want, 20);
        her.setYRot(body);
        her.yBodyRot = body;
        if (at != null) her.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
        else {
            Vec3 eye = her.getEyePosition(), way = Formation.travel(yaw);
            her.getLookControl().setLookAt(eye.x + way.x * 8, eye.y, eye.z + way.z * 8, 30, 30);
        }
    }

    private boolean moving() {
        return her.getDeltaMovement().horizontalDistanceSqr() > 0.0009 || !her.getNavigation().isDone();
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    // --- for tests and her screen

    /** Her point now; null before she has one. */
    public @Nullable Positions.Pick pick() {
        return pick;
    }

    /** Whether {@code pos} is temporarily ruled out as unreachable or sightless. */
    public boolean blockedSpot(BlockPos pos, long now) {
        Long until = noWay.get(pos);
        return until != null && until > now;
    }

    /** Whether she is up to fire (over or out from her cover), rather than down in it or on her way. */
    public boolean up() {
        return phase == Phase.UP;
    }

    /** Whether rounds close by keep her down. */
    public boolean pinned() {
        return pinned;
    }

    public String describe() {
        SquadBrain brain = SquadBrains.of(her);
        Job j = her.body().job();
        String about = brain == null ? "no brain" : "job " + j.kind() + " " + j.key() + " anchor " + BlockPos.containing(j.anchor()) + " leash " + j.leash()
                + " known " + brain.board().known().size() + " target " + brain.board().target(her.getUUID());
        about += " running " + her.goalsRunning();
        return about + "; fight " + jobKey + " phase " + phase + " blind " + blind + " held " + held
                + " pick " + (pick == null ? null : pick.spot() + " " + pick.cover() + " " + pick.peek() + " sees " + pick.sees())
                + " at " + her.blockPosition() + " stance " + her.stance() + " lean " + her.lean() + " reload " + reloadUntil + " pinned " + pinned + " clear " + clearAt
                + " " + unjamming.clearing() + " " + her.body().holster().describe() + " [" + why + "]";
    }
}
