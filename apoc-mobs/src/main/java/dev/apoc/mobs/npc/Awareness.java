package dev.apoc.mobs.npc;

import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.mobs.ai.Targets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a mob knows of those it would fight, by its {@link Senses} (design doc, mobs: the first block of the creature AI).
 * Someone in sight it comes to notice slowly, over the notice time; once noticed they are known, where they were last
 * seen or heard, until it has not had sight of them for its memory. A noise it hears is a clue to go and look at. What
 * flies past it from its foes, and what hits it, suppresses it a while.
 *
 * <p>Looked at every {@link #UPDATE} ticks, on the server; suppression each tick.
 */
public final class Awareness {
    public static final int UPDATE = 2;
    /** How fast noticing falls off, out of sight, a second. */
    private static final float FADE = 0.5F;
    /** How fast suppression goes, a second; what a round past adds, and one that hits. */
    private static final float CALM = 0.25F, PAST = 0.3F, HIT = 0.6F;
    /** How close a round goes past to count, in blocks. */
    private static final double NEAR_MISS = 2;
    /** Less light than this where their eyes are is dark. */
    private static final int DARK = 5;
    /** It looks closely at no more than this many of those in view at a time, the nearest. */
    private static final int MOST_LOOKED_AT = 16;
    /** How far off what is heard may be, as a share of how far off it is. */
    private static final double HEARD_ERROR = 0.15;
    /** Points looked at on one seen: head, chest and legs, as shares of their height. */
    private static final double[] LOOKED_AT = {Marksmanship.Part.HEAD.height, Marksmanship.Part.CHEST.height, Marksmanship.Part.LEGS.height};

    /** Where one known was last seen (or heard), and when; whether in sight now, and how much of them. */
    public record Sighting(Vec3 at, long tick, boolean inSight, float share, boolean hard) {}

    /** A noise heard, to look into. */
    public record Clue(Vec3 at, long tick) {}

    /** How one in view has been moving. */
    private static final class Track {
        Vec3 at;
        long moved;
        double speed;

        Track(Vec3 at, long now) {
            this.at = at;
            this.moved = now;
        }

        void update(Vec3 now, long tick, int ticks) {
            double d = now.subtract(at).horizontalDistance();
            speed = d / ticks;
            if (d > 0.02) moved = tick;
            at = now;
        }
    }

    /** What hides one ({@link Concealment}); tests put their own in its place. */
    private static java.util.function.ToDoubleFunction<LivingEntity> concealment = Concealment::of;

    private final Mob self;
    private final Map<LivingEntity, Float> noticing = new IdentityHashMap<>();
    private final Map<LivingEntity, Sighting> known = new IdentityHashMap<>();
    private final Map<LivingEntity, Track> tracks = new IdentityHashMap<>();
    /** When each it knows of was last in its sight (game time). */
    private final Map<LivingEntity, Long> lastSeen = new IdentityHashMap<>();
    /** Those it looked at last and could have seen but for smoke. */
    private final Set<LivingEntity> smoked = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    /** Whether the last {@link #look} saw nothing only for smoke. */
    private boolean lookSmoked;
    /** Sightings others have told it of, to take in at their tick. */
    private final List<Map.Entry<LivingEntity, Sighting>> told = new ArrayList<>();
    private final Set<Integer> past = new HashSet<>();
    private @Nullable Clue clue;
    private float suppression;
    private Consumer<LivingEntity> onNotice = e -> {};

    public Awareness(Mob self) {
        this.self = self;
    }

    /** What to do when it notices someone it did not know of (a bandit calls out). */
    public void onNotice(Consumer<LivingEntity> onNotice) {
        this.onNotice = onNotice;
    }

    // --- what it knows

    public Map<LivingEntity, Sighting> known() {
        return known;
    }

    public @Nullable Sighting of(LivingEntity e) {
        return known.get(e);
    }

    /** Whether it lost {@code e} to smoke: as it last looked, nothing solid was between, only smoke. */
    public boolean smoked(LivingEntity e) {
        return smoked.contains(e);
    }

    /** When {@code e} was last in its sight (game time); long ago for never. */
    public long lastSeen(LivingEntity e) {
        return lastSeen.getOrDefault(e, Long.MIN_VALUE / 2);
    }

    public boolean inSight(LivingEntity e) {
        Sighting s = known.get(e);
        return s != null && s.inSight();
    }

    /** How far it has come to noticing {@code e}: 0–1, 1 once known. */
    public float noticing(LivingEntity e) {
        return known.containsKey(e) ? 1 : noticing.getOrDefault(e, 0F);
    }

    /** The one it most nearly notices, if at least {@code least} of the way; null for none. */
    public @Nullable LivingEntity suspected(float least) {
        LivingEntity best = null;
        float most = least;
        for (Map.Entry<LivingEntity, Float> e : noticing.entrySet()) {
            if (e.getValue() >= most) {
                most = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    public @Nullable Clue clue() {
        return clue;
    }

    public void forgetClue() {
        clue = null;
    }

    public float suppression() {
        return suppression;
    }

    /** How {@code e} moves, as last looked at: 0 still, 1 walking, 2 running. */
    public int gait(LivingEntity e) {
        Track t = tracks.get(e);
        if (t == null) return 0;
        return t.speed > 0.16 ? 2 : t.speed > 0.04 ? 1 : 0;
    }

    // --- looking

    /** Every {@link #UPDATE} ticks: who is in sight, and how far it has come to noticing them. */
    public void update(Senses senses, Predicate<LivingEntity> foe, double height) {
        ServerLevel level = (ServerLevel) self.level();
        long now = level.getGameTime();
        smoked.clear();
        double dt = UPDATE / 20.0;
        double reach = senses.sight() * Math.max(1, senses.modifiers().lampSight());
        Set<LivingEntity> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, self.getBoundingBox().inflate(reach, height, reach),
                e -> e != self && e.distanceToSqr(self) <= reach * reach && foe.test(e));
        // Those it knows of first, then the nearest in view: a horde is not looked over one by one.
        near.sort(java.util.Comparator.comparing((LivingEntity e) -> !known.containsKey(e)).thenComparingDouble(e -> e.distanceToSqr(self)));
        boolean hazy = hazy(level, BlockPos.containing(self.getEyePosition()));
        int looked = 0;
        for (LivingEntity e : near) {
            Track track = tracks.get(e);
            if (track == null) tracks.put(e, track = new Track(e.position(), now));
            else track.update(e.position(), now, UPDATE);
            if (!known.containsKey(e) && (looked >= MOST_LOOKED_AT || !inView(senses.fov(), e.position()))) continue;
            looked++;
            View view = look(senses, e, track, now, true, hazy);
            if (view == null) {
                if (lookSmoked) smoked.add(e);
                continue;
            }
            lastSeen.put(e, now);
            seen.add(e);
            if (known.containsKey(e)) {
                known.put(e, new Sighting(e.position(), now, true, view.share, view.hard));
                continue;
            }
            float got = noticing.getOrDefault(e, 0F) + (float) (dt / Math.max(0.05, view.seconds));
            if (got >= 1) notice(e, view);
            else noticing.put(e, got);
        }
        tracks.keySet().removeIf(e -> !near.contains(e));
        for (Iterator<Map.Entry<LivingEntity, Float>> it = noticing.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Float> e = it.next();
            if (seen.contains(e.getKey())) continue;
            float left = e.getValue() - (float) (FADE * dt);
            if (left <= 0) it.remove();
            else e.setValue(left);
        }
        for (Iterator<Map.Entry<LivingEntity, Sighting>> it = known.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Sighting> e = it.next();
            LivingEntity who = e.getKey();
            Sighting s = e.getValue();
            if (!who.isAlive() || who.isRemoved() || !foe.test(who) || now - s.tick() > senses.memory() * 20) it.remove();
            else if (!seen.contains(who) && s.inSight()) e.setValue(new Sighting(s.at(), s.tick(), false, 0, true));
        }
        for (Iterator<Map.Entry<LivingEntity, Sighting>> it = told.iterator(); it.hasNext(); ) {
            Map.Entry<LivingEntity, Sighting> e = it.next();
            if (e.getValue().tick() > now) continue;
            it.remove();
            LivingEntity who = e.getKey();
            if (!who.isAlive() || known.containsKey(who) && known.get(who).tick() >= e.getValue().tick()) continue;
            known.put(who, new Sighting(e.getValue().at(), now, false, 0, true));
            noticing.remove(who);
        }
        if (clue != null && now - clue.tick() > senses.memory() * 20) clue = null;
        lastSeen.keySet().removeIf(e -> !known.containsKey(e));
        suppression = Math.max(0, suppression - (float) (CALM * dt));
    }

    private void notice(LivingEntity e, View view) {
        noticing.remove(e);
        lastSeen.put(e, self.level().getGameTime());
        known.put(e, new Sighting(e.position(), self.level().getGameTime(), true, view.share, view.hard));
        onNotice.accept(e);
    }

    /** What is seen of {@code e}: none if it cannot be. */
    private record View(float share, double seconds, boolean hard) {}

    private @Nullable View look(Senses senses, LivingEntity e, @Nullable Track track, long now, boolean facing, boolean hazy) {
        lookSmoked = false;
        if (self.hasEffect(MobEffects.BLINDNESS)) return null;
        Vec3 eye = self.getEyePosition();
        if (facing && !inView(senses.fov(), e.position())) return null;
        Senses.Modifiers m = senses.modifiers();
        ServerLevel level = (ServerLevel) self.level();
        BlockPos eyes = BlockPos.containing(e.getEyePosition());
        boolean dark = level.getMaxLocalRawBrightness(eyes) < DARK, lamp = dark && Targets.lamplit(e);
        double range = senses.sight() * (lamp ? m.lampSight() : dark ? m.darkSight() : 1);
        if (level.isRainingAt(eyes) || level.isRainingAt(eyes.above())) range *= m.weatherSight();
        if (hazy) range *= m.hazeSight();
        double distance = eye.distanceTo(e.getEyePosition());
        if (distance > range) return null;
        int points = 0, open = 0;
        for (double height : LOOKED_AT) {
            Vec3 point = e.position().add(0, e.getBbHeight() * height, 0);
            if (level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, self)).getType() != HitResult.Type.MISS) continue;
            open++;
            if (Smoke.through(level, eye, point)) points++;
        }
        if (points == 0) {
            lookSmoked = open > 0;
            return null;
        }
        boolean still = track != null && now - track.moved >= 20;
        double seconds = senses.noticeSeconds(distance);
        if (e.isCrouching()) seconds *= m.crouching();
        if (still) seconds *= m.still();
        if (e.isSprinting()) seconds *= m.sprinting();
        seconds *= lamp ? m.lampNotice() : dark ? m.darkNotice() : 1;
        if (points < LOOKED_AT.length) seconds *= m.partial();
        if (e.isCrouching() || still) seconds *= 1 + concealment.applyAsDouble(e) * m.concealment();
        return new View(points / (float) LOOKED_AT.length, seconds, dark || hazy || points < LOOKED_AT.length);
    }

    /** Whether {@code at} is within {@code fov} degrees, side to side, of where it looks. */
    public boolean inView(float fov, Vec3 at) {
        if (fov >= 360) return true;
        Vec3 to = at.subtract(self.position());
        if (to.horizontalDistanceSqr() < 1e-6) return true;
        float toward = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
        return Math.abs(Mth.wrapDegrees(toward - self.getYHeadRot())) <= fov / 2;
    }

    /** A surge from its warning to its ebb, a disaster at full strength, or thick miasma, where it is: all seen half as far. */
    private static boolean hazy(ServerLevel level, BlockPos at) {
        RegionQuery query = RegionQuery.get();
        RegionQuery.Info here = query.at(level, at);
        SurgePhase surge = here.surge();
        if (surge == SurgePhase.WARNING || surge == SurgePhase.WAVE || surge == SurgePhase.EBB || here.miasma() >= 60) return true;
        for (RegionQuery.ActiveDisaster d : query.disasters(level, at)) if (d.phase() == DisasterEvent.Phase.ACTIVE && d.intensity() >= 0.5F) return true;
        return false;
    }

    // --- hearing, being told, being hit

    /** It hears a noise at {@code at}, made by {@code source} if anyone. */
    public void hear(Vec3 at, @Nullable Entity source) {
        long now = self.level().getGameTime();
        if (source instanceof LivingEntity who && known.containsKey(who)) {
            Sighting s = known.get(who);
            // Where they stand is where the noise was (a shot is heard at their eyes): a sighting is where one stands.
            if (!s.inSight()) known.put(who, new Sighting(new Vec3(at.x, who.getY(), at.z), now, false, 0, true));
            return;
        }
        double off = self.position().distanceTo(at) * HEARD_ERROR;
        Vec3 guess = at.add((self.getRandom().nextDouble() * 2 - 1) * off, 0, (self.getRandom().nextDouble() * 2 - 1) * off);
        clue = new Clue(guess, now);
    }

    /** Another tells it {@code e} is at {@code at}; it takes that in {@code delay} ticks from now (at once for none). */
    public void tell(LivingEntity e, Vec3 at, int delay) {
        long now = self.level().getGameTime();
        if (delay > 0) {
            told.add(Map.entry(e, new Sighting(at, now + delay, false, 0, true)));
        } else if (!known.containsKey(e)) {
            known.put(e, new Sighting(at, now, false, 0, true));
            noticing.remove(e);
        }
    }

    /**
     * {@code by} hits it: if it can be seen at all, whichever way it looks, it is known at once; else heard. Hit from afar
     * ({@code ranged}: a round, an arrow), it is shaken too. One in another dimension (the ark's gunner) is nowhere here
     * to look for: what is heard is where the shell struck.
     */
    public void hitBy(Senses senses, LivingEntity by, boolean ranged) {
        if (ranged) suppression = Math.min(1, suppression + HIT);
        if (by.level() != self.level()) return;
        if (known.containsKey(by)) {
            Sighting s = known.get(by);
            known.put(by, new Sighting(s.inSight() ? by.position() : s.at(), self.level().getGameTime(), s.inSight(), s.share(), s.hard()));
            return;
        }
        View view = look(senses, by, tracks.get(by), self.level().getGameTime(), false, hazy((ServerLevel) self.level(), BlockPos.containing(self.getEyePosition())));
        if (view != null) notice(by, view);
        else hear(by.position(), null);
    }

    /** Each tick: rounds of its foes' going past it suppress it. */
    public void suppress(Predicate<LivingEntity> foe) {
        AABB box = self.getBoundingBox().inflate(NEAR_MISS);
        List<Projectile> flying = self.level().getEntitiesOfClass(Projectile.class, self.getBoundingBox().inflate(16),
                p -> p.getOwner() instanceof LivingEntity o && foe.test(o));
        for (Projectile p : flying) {
            Vec3 from = p.position(), to = from.add(p.getDeltaMovement());
            if ((box.contains(from) || box.clip(from, to).isPresent()) && past.add(p.getId())) suppression = Math.min(1, suppression + PAST);
        }
        if (past.size() > 64) past.clear();
    }

    /** A round that is not an entity went past it, {@code miss} blocks from it: near enough, it suppresses it as one that is. */
    public void wentPast(double miss) {
        if (miss <= NEAR_MISS) suppression = Math.min(1, suppression + PAST);
    }

    /** For tests: what hides one, in place of {@link Concealment}. Returns what it replaced, to put back. */
    public static java.util.function.ToDoubleFunction<LivingEntity> setConcealmentForTests(java.util.function.ToDoubleFunction<LivingEntity> test) {
        java.util.function.ToDoubleFunction<LivingEntity> was = concealment;
        concealment = test;
        return was;
    }

    /** For tests and commands: how suppressed it is. */
    public void setSuppression(float suppression) {
        this.suppression = Mth.clamp(suppression, 0, 1);
    }
}
