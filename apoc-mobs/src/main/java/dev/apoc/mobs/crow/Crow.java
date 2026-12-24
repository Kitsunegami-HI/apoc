package dev.apoc.mobs.crow;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A crow of the dead towns (design doc, mobs: crows). It sits over people's heads on signs, wires, poles and gates, looks
 * down at whoever is in the street and now and then calls. It comes down only where there is nobody, flies up from whoever
 * comes near, and at a shot all of them are in the air at once. It does nothing to anybody and nothing for anybody.
 *
 * <p>It moves by itself, not by vanilla's goals and paths: it sits still on its foothold to the hair, and flies along a curve
 * laid out before it starts ({@link Flight}). What it decides, it decides now and then; between that it costs next to
 * nothing.
 */
public class Crow extends Mob {
    /** What lies on the ground and is worth a look: litter. */
    public static final TagKey<Block> LITTER = TagKey.create(Registries.BLOCK, ApocMobs.id("crow_litter"));
    /** The dead it comes down to. */
    public static final TagKey<EntityType<?>> CARRION = TagKey.create(Registries.ENTITY_TYPE, ApocMobs.id("crow_carrion"));

    /** What it is about. */
    public enum Way { PERCHED, GROUND, FLYING }

    /** What the client is told of, for its pose ({@link #handleEntityEvent}). */
    public static final byte CAW = 100, RATTLE = 101, ALARM = 102, PECK = 103, RUFFLE = 104, WIPE = 105, HOP = 106;

    /** How far off it looks at people, in blocks. */
    public static final double SEES = 24;
    /** How near one may come, and how near if they sneak. */
    public static final double NEAR = 5, NEAR_SNEAKING = 2.5;
    /** Nobody may be this near for it to come down to the ground. */
    public static final double ALONE = 12;
    /** How far a call carries to others who may answer. */
    private static final double ANSWERS = 28;
    /** Ticks from one caw to the next of several in a row. */
    private static final int EVERY = 15;

    private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(Crow.class, EntityDataSerializers.BYTE);
    private static final int WATCHING = 4, ASLEEP = 8, GLIDING = 16, LANDING = 32;

    /** How it moves on the client. */
    public final CrowGait gait = new CrowGait();

    private @Nullable Perch perch;
    private @Nullable Perch next;
    private @Nullable Flight flight;
    private double flown, speed;
    private @Nullable Player watched;
    private float bodyYaw;

    /** Game times: when it takes off, looks round again, calls, answers, moves along its perch, leaves it, ends its circling, preens. */
    private long leaves = Long.MAX_VALUE, looks, calls, answers = Long.MAX_VALUE, moves, restless, aloft, preens, cries = Long.MAX_VALUE;
    /** How many more caws there are in this call, and when the next is due. */
    private int more;
    private long again;
    /** What it flies up from, and whether that was a noise. */
    private Vec3 danger = Vec3.ZERO;
    private boolean loud;
    /** The middle it circles about, and which way round. */
    private Vec3 middle = Vec3.ZERO;
    private int round = 1, lost;
    /** Where it walks to, how often it pecks yet, and until when it stays down. */
    private @Nullable Vec3 goes;
    private int pecks;
    private long stays;
    private boolean leavesForGood, fresh = true;
    /** Walled in: not looked for a way out before then. */
    private long stuck;

    public Crow(EntityType<? extends Crow> type, Level level) {
        super(type, level);
        xpReward = 0;
        lookControl = new LookControl(this) {
            @Override
            public void tick() {}
        };
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 4).add(Attributes.FOLLOW_RANGE, SEES);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, (byte) Way.GROUND.ordinal());
    }

    public Way way() {
        return Way.values()[entityData.get(STATE) & 3];
    }

    private void way(Way way) {
        entityData.set(STATE, (byte) (entityData.get(STATE) & (WATCHING | ASLEEP) | way.ordinal()));
    }

    private void flag(int flag, boolean on) {
        byte was = entityData.get(STATE);
        entityData.set(STATE, (byte) (on ? was | flag : was & ~flag));
    }

    private boolean flag(int flag) {
        return (entityData.get(STATE) & flag) != 0;
    }

    /** Whether it is looking at somebody. */
    public boolean watching() {
        return flag(WATCHING);
    }

    public boolean asleep() {
        return flag(ASLEEP);
    }

    public boolean gliding() {
        return flag(GLIDING);
    }

    public boolean landing() {
        return flag(LANDING);
    }

    /** Whom it looks at; null for nobody. Server side. */
    public @Nullable Player watched() {
        return watched;
    }

    /** What it sits on; null in the air and on the ground. Server side. */
    public @Nullable Perch perch() {
        return perch;
    }

    /** Where it will sit when it is down. Server side. */
    @Nullable Perch bound() {
        return next != null ? next : perch;
    }

    // ---- coming ---------------------------------------------------------------------------------------------------------------

    /** Sits it down on {@code perch}, as one that has been there for a while. */
    public void sit(Perch perch) {
        setPos(perch.foot());
        settle(perch);
        bodyYaw = turnOn(perch, random.nextFloat() * 360);
        setYRot(bodyYaw);
        yBodyRot = yBodyRotO = yRotO = bodyYaw;
        setYHeadRot(bodyYaw);
        yHeadRotO = bodyYaw;
    }

    /** Has it come in by air to {@code perch} from where it is; false if there is no way there. */
    boolean comeTo(ServerLevel level, Perch perch) {
        Flight way = Flight.to(level, position(), Vec3.ZERO, perch.foot());
        if (way == null) return false;
        begin(way, perch);
        speed = 0.4;
        return true;
    }

    private void settle(Perch on) {
        long now = level().getGameTime();
        perch = on;
        next = null;
        flight = null;
        leaves = Long.MAX_VALUE;
        lost = 0;
        way(Way.PERCHED);
        setDeltaMovement(Vec3.ZERO);
        setOnGround(true);
        looks = now + 6;
        moves = now + 300 + random.nextInt(900);
        preens = now + 100 + random.nextInt(900);
        if (calls < now + 60) calls = now + 60 + random.nextInt(600);
        // Minutes, not seconds.
        restless = now + 2400 + random.nextInt(4800);
    }

    // ---- each tick --------------------------------------------------------------------------------------------------------------

    @Override
    protected void customServerAiStep() {
        ServerLevel level = (ServerLevel) level();
        long now = level.getGameTime();
        int beat = tickCount + getId();
        if (fresh) {
            // Come out of the save, or put there by hand.
            fresh = false;
            Perch under = perch == null && flight == null ? Perches.under(level, position()) : null;
            if (under != null) settle(under);
            else if (way() == Way.GROUND && !Double.isNaN(Perches.ground(level, getX(), getZ(), getY(), 0.1))) stays = now + 200 + random.nextInt(400);
        }
        if (beat % 4 == 0 && leaves == Long.MAX_VALUE && now >= stuck && !aloft(now)) watchOut(level, beat);
        if (now >= cries) {
            cries = Long.MAX_VALUE;
            call(MobsSounds.CROW_ALARM, ALARM);
        }
        switch (way()) {
            case FLYING -> fly(level, now);
            case PERCHED -> perched(level, now, beat);
            case GROUND -> grounded(level, now, beat);
        }
    }

    private boolean aloft(long now) {
        return way() == Way.FLYING && now < aloft;
    }

    /** Someone come too near, or something big. */
    private void watchOut(ServerLevel level, int beat) {
        Vec3 at = way() == Way.FLYING && next != null ? next.foot() : position();
        for (Player p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            double near = p.isShiftKeyDown() ? NEAR_SNEAKING : NEAR;
            if (gap(p, at) < near) {
                frighten(p.position(), false, 0);
                return;
            }
        }
        if (beat % 20 != 0 || way() == Way.FLYING) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(NEAR), e -> e.getBbWidth() >= 0.55F && !(e instanceof Player) && e.isAlive())) {
            // One that stands about, or lies there, is part of the street.
            if (gap(e, at) < NEAR && e.position().distanceToSqr(e.xOld, e.yOld, e.zOld) > 1e-4) {
                frighten(e.position(), false, 0);
                return;
            }
        }
    }

    /** From the nearest part of {@code e} to {@code at}. */
    private static double gap(Entity e, Vec3 at) {
        return Math.sqrt(e.getBoundingBox().distanceToSqr(at));
    }

    /**
     * Has it fly up from {@code from} in {@code delay} ticks: at a noise high over the roofs with the others, for half a minute
     * or more; at someone come near only to another perch. Those right beside it go too.
     */
    void frighten(Vec3 from, boolean noise, int delay) {
        long now = level().getGameTime();
        if (noise && way() == Way.FLYING) {
            // Up there already, or on the way down: it stays up.
            danger = from;
            loud = true;
            aloft = now + 600 + random.nextInt(600);
            if (flight != null && flight.lands) circle((ServerLevel) level(), from);
            return;
        }
        if (leaves != Long.MAX_VALUE && !(noise && !loud)) return;
        danger = from;
        loud = noise;
        leaves = now + delay;
        if (noise) {
            if (random.nextFloat() < 0.6F) cries = leaves + random.nextInt(30);
            return;
        }
        if (random.nextFloat() < 0.3F) cries = leaves + random.nextInt(8);
        for (Crow c : level().getEntitiesOfClass(Crow.class, getBoundingBox().inflate(6), c -> c != this && c.isAlive())) {
            if (c.leaves == Long.MAX_VALUE && c.way() != Way.FLYING && random.nextFloat() < 0.75F) c.follow(from, delay + 2 + random.nextInt(10));
        }
    }

    private void follow(Vec3 from, int delay) {
        danger = from;
        loud = false;
        leaves = level().getGameTime() + delay;
    }

    // ---- in the air ------------------------------------------------------------------------------------------------------------

    private void begin(@Nullable Flight way, @Nullable Perch to) {
        if (way() != Way.FLYING) {
            playSound(MobsSounds.CROW_WINGS.get(), 1, 0.92F + random.nextFloat() * 0.16F);
            speed = 0.12;
        }
        flight = way;
        flown = 0;
        next = to;
        perch = null;
        goes = null;
        leaves = Long.MAX_VALUE;
        watched = null;
        more = 0;
        way(Way.FLYING);
        flag(WATCHING, false);
        flag(ASLEEP, false);
        setOnGround(false);
    }

    private void fly(ServerLevel level, long now) {
        if (leaves <= now) {
            leaves = Long.MAX_VALUE;
            // Somebody came to where it was going to sit.
            if (flight != null && flight.lands) {
                next = null;
                circle(level, danger);
            }
        }
        if (flight == null && !onward(level, now)) return;
        double left = flight.length() - flown;
        double wanted = flight.lands ? Math.min(0.44, 0.1 + left * 0.075) : 0.42;
        speed += Mth.clamp(wanted - speed, -0.06, 0.035);
        flown += speed;
        Vec3 was = position(), to = flight.at(flown);
        setPos(to);
        setDeltaMovement(to.subtract(was));
        Vec3 ahead = flight.at(flown + 1.5).subtract(to);
        if (ahead.horizontalDistanceSqr() > 0.01) {
            float yaw = (float) (Mth.atan2(ahead.z, ahead.x) * Mth.RAD_TO_DEG) - 90;
            setYRot(Mth.approachDegrees(getYRot(), yaw, 18));
            setYHeadRot(getYRot());
            bodyYaw = getYRot();
        }
        setXRot(0);
        // Down a slope it sails; on the level it beats a few times and sails a little.
        boolean sinks = to.y < was.y - 0.035;
        flag(GLIDING, left > 3 && flown > 4 && (sinks || (tickCount + getId() * 7) % 58 > 34));
        flag(LANDING, flight.lands && left < 2.2);
        if (flown < flight.length()) return;
        boolean lands = flight.lands;
        flight = null;
        if (!lands) return;
        if (next == null) {
            // Down on the ground.
            way(Way.GROUND);
            setOnGround(true);
            setDeltaMovement(Vec3.ZERO);
            stays = now + 400 + random.nextInt(800);
            moves = now + 10;
        } else if (Perches.stands(level, next)) {
            Perch on = next;
            settle(on);
            bodyYaw = turnOn(on, getYRot());
            setYRot(bodyYaw);
        } else {
            next = null;
        }
    }

    /** Its next way through the air: on round, or down somewhere. False if it is gone. */
    private boolean onward(ServerLevel level, long now) {
        next = null;
        if (leavesForGood) {
            Player nearest = level.getNearestPlayer(this, -1);
            if (nearest == null || nearest.distanceToSqr(this) > 56 * 56 || lost > 6) {
                discard();
                return false;
            }
            flight = Flight.away(level, position(), nearest.position(), 40, random);
            lost++;
        } else if (now >= aloft && (flight = down(level, loud ? 24 : 10)) != null) {
            loud = false;
            flown = 0;
            return true;
        }
        if (flight == null) circle(level, danger);
        if (flight != null) return true;
        // Nowhere to go: it waits, and one nobody sees is gone.
        if (++lost > 60) {
            leavesForGood = true;
            if (lost > 200) discard();
        }
        setDeltaMovement(Vec3.ZERO);
        return false;
    }

    private void circle(ServerLevel level, Vec3 about) {
        next = null;
        if (middle.distanceToSqr(position()) > 50 * 50) middle = position();
        double wide = 13 + random.nextInt(8);
        flight = Flight.round(level, position(), getDeltaMovement(), middle, wide, round, random);
        if (flight == null) {
            round = -round;
            flight = Flight.round(level, position(), getDeltaMovement(), middle, wide, round, random);
        }
        if (flight == null) flight = Flight.away(level, position(), about, 14 + random.nextInt(8), random);
        flown = 0;
    }

    /** Off from its perch, or the ground. */
    private void takeOff(ServerLevel level, long now) {
        Flight up = null;
        Perch to = null;
        middle = position();
        round = random.nextBoolean() ? 1 : -1;
        if (!loud && !leavesForGood) {
            up = down(level, 10);
            to = next;
        }
        if (up == null) up = Flight.away(level, position(), danger, 12 + random.nextInt(9), random);
        leaves = Long.MAX_VALUE;
        if (up == null) {
            // Walled in: it stays, and tries again later.
            stuck = now + 40;
            restless = Math.max(restless, now + 200);
            return;
        }
        aloft = loud ? now + 600 + random.nextInt(600) : now + 60;
        begin(up, to);
    }

    /**
     * A way to a perch: over people's heads, best one it sees them from; at night as high as there is. No nearer than
     * {@code clear} blocks to what frightened it. Sets {@link #next}; null if it finds none.
     */
    private @Nullable Flight down(ServerLevel level, double clear) {
        boolean night = Crows.night(level);
        List<Player> people = level.players().stream().filter(p -> !p.isSpectator() && p.distanceToSqr(this) < 80 * 80).map(p -> (Player) p).toList();
        Player nearest = people.stream().min(Comparator.comparingDouble(p -> p.distanceToSqr(this))).orElse(null);
        // Half the time it goes where it has somebody to look at.
        boolean after = nearest != null && !night && !loud && random.nextFloat() < 0.6F;
        List<Perch> found = after ? Perches.around(level, nearest.position(), 8, 24, 72, random) : Perches.around(level, position(), 3, 34, 72, random);
        if (danger != Vec3.ZERO) found.removeIf(p -> p.foot().distanceToSqr(danger) < clear * clear);
        List<Vec3> seats = level.getEntitiesOfClass(Crow.class, new AABB(position(), position()).inflate(48), c -> c != this).stream().map(Crow::seat).toList();
        List<Perch> best = Crows.best(level, found, people, seats, random, night ? p -> Mth.clamp(p.foot().y - level.getSeaLevel(), 0, 60) * 0.25 : p -> 0);
        for (Perch p : best) {
            Flight way = Flight.to(level, position(), way() == Way.FLYING ? getDeltaMovement() : Vec3.ZERO, p.foot());
            if (way == null) continue;
            next = p;
            return way;
        }
        return null;
    }

    /** Where it sits, or will. */
    Vec3 seat() {
        Perch p = bound();
        return p == null ? position() : p.foot();
    }

    // ---- on its perch ----------------------------------------------------------------------------------------------------------

    private void perched(ServerLevel level, long now, int beat) {
        if (perch == null) {
            land(level, now);
            return;
        }
        if (now >= leaves) {
            takeOff(level, now);
            return;
        }
        if (flight != null) {
            hopOn(level, now);
            return;
        }
        if (beat % 60 == 0 && !Perches.stands(level, perch)) {
            perch = null;
            danger = position();
            loud = false;
            takeOff(level, now);
            if (way() == Way.PERCHED) land(level, now);
            return;
        }
        boolean night = Crows.night(level);
        if (beat % 100 == 50 && Crows.storm(level, blockPosition())) {
            leavesForGood = true;
            danger = position();
            leaves = now + random.nextInt(200);
            return;
        }
        if (beat % 10 == 0) look(level, night);
        if (night && watched == null) {
            sleep(level, now);
            return;
        }
        if (asleep()) {
            flag(ASLEEP, false);
            restless = now + 200 + random.nextInt(2400);
            calls = now + 60 + random.nextInt(900);
        }
        if (now >= looks) glance(now);
        speak(level, now);
        if (now >= preens) {
            preens = now + 400 + random.nextInt(1600);
            level.broadcastEntityEvent(this, random.nextBoolean() ? RUFFLE : WIPE);
        } else if (now >= moves) {
            moves = now + 300 + random.nextInt(900);
            shuffle(level);
        } else if (now >= restless) {
            leaves = now;
            danger = Vec3.ZERO;
            loud = false;
        } else if (beat % 100 == 0) {
            // Alone it comes down; with nobody to look at, it goes after them sooner.
            if (!level.isRaining() && random.nextFloat() < 0.12F && goDown()) return;
            if (watched == null && level.getNearestPlayer(this, 72) != null && random.nextFloat() < 0.08F) restless = now;
        }
    }

    /** Whom it looks at: the nearest it sees. */
    private void look(ServerLevel level, boolean night) {
        Player best = null;
        double near = night ? 10 * 10 : SEES * SEES;
        for (Player p : level.players()) {
            double d = p.distanceToSqr(this);
            if (d < near && !p.isSpectator() && p.isAlive() && !p.isInvisible() && (perch == null ? hasLineOfSight(p) : Crows.sees(level, perch, p))) {
                near = d;
                best = p;
            }
        }
        if (best != watched) looks = Math.min(looks, level.getGameTime() + 2 + random.nextInt(12));
        watched = best;
        flag(WATCHING, best != null);
    }

    /** One quick turn of the head, to him or anywhere; the body comes after it when the neck will not reach. */
    private void glance(long now) {
        if (watched == null) {
            looks = now + 60 + random.nextInt(140);
            if (random.nextFloat() < 0.4F) bodyYaw = perch == null ? random.nextFloat() * 360 : turnOn(perch, bodyYaw + (random.nextFloat() - 0.5F) * 160);
            setYHeadRot(bodyYaw);
            setXRot(0);
        } else {
            looks = now + 5 + random.nextInt(22);
            Vec3 to = watched.getEyePosition().subtract(getEyePosition());
            float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
            setXRot((float) -(Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
            if (Math.abs(Mth.degreesDifference(bodyYaw, yaw)) > 65) bodyYaw = perch == null ? yaw : turnOn(perch, yaw);
            setYHeadRot(yaw);
        }
        setYRot(bodyYaw);
    }

    /** The way it faces on {@code perch} that is nearest to {@code yaw}: on a wire or the edge of a sign only across it. */
    private static float turnOn(Perch perch, float yaw) {
        if (perch.along() == null) return Mth.wrapDegrees(yaw);
        float across = perch.along() == Direction.Axis.X ? 0 : 90;
        return Math.abs(Mth.degreesDifference(yaw, across)) <= 90 ? across : across - 180;
    }

    /** A step along what it sits on. */
    private void shuffle(ServerLevel level) {
        if (perch == null) return;
        List<Perch> beside = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 1; dy++) {
            BlockState state = level.getBlockState(pos.setWithOffset(perch.block(), dx, dy, dz));
            if (!state.isAir() && (state.is(Perches.LIKED) || Footholds.has(state) || state.is(level.getBlockState(perch.block()).getBlock()))) Perches.on(level, pos, state, beside::add);
        }
        double wide = getBbWidth();
        List<Crow> others = level.getEntitiesOfClass(Crow.class, getBoundingBox().inflate(3), c -> c != this);
        beside.removeIf(p -> {
            double off = p.foot().distanceToSqr(position());
            return off < 0.15 || off > 1.7 * 1.7 || Math.abs(p.foot().y - getY()) > 0.6 || !Perches.free(level, p.foot(), p.block())
                    || others.stream().anyMatch(c -> c.seat().distanceToSqr(p.foot()) < 4 * wide * wide);
        });
        if (beside.isEmpty()) return;
        next = beside.get(random.nextInt(beside.size()));
        flight = Flight.hop(position(), next.foot());
        flown = 0;
        level.broadcastEntityEvent(this, HOP);
    }

    private void hopOn(ServerLevel level, long now) {
        flown += flight.length() / 6;
        setPos(flight.at(flown));
        if (flown < flight.length() - 1e-6) return;
        Perch on = next;
        long stay = restless;
        settle(on);
        restless = stay;
    }

    /** Perched on nothing: down on the ground under it if there is some, else up. */
    private void land(ServerLevel level, long now) {
        double y = Perches.ground(level, getX(), getZ(), getY(), 1.1);
        if (!Double.isNaN(y)) {
            setPos(getX(), y, getZ());
            way(Way.GROUND);
            stays = now + 100 + random.nextInt(300);
            return;
        }
        danger = Vec3.ZERO;
        loud = false;
        middle = position();
        aloft = now;
        begin(null, null);
    }

    // ---- its voice ------------------------------------------------------------------------------------------------------------

    /** Now and then a call at whom it looks at, one or a few in a row; one or two of those near answer. */
    private void speak(ServerLevel level, long now) {
        if (more > 0) {
            if (now < again) return;
            more--;
            again = now + EVERY;
            call(MobsSounds.CROW_CAW, CAW);
            return;
        }
        if (now >= answers) {
            answers = Long.MAX_VALUE;
            caw(level, false);
            calls = Math.max(calls, now + 200 + random.nextInt(600));
            return;
        }
        if (now < calls) return;
        // 15 to 60 seconds with somebody there; without, it has less to say.
        calls = now + 300 + random.nextInt(901) + (watched == null ? 600 + random.nextInt(1200) : 0);
        if (watched != null && random.nextFloat() < 0.15F && watched.distanceToSqr(this) < 14 * 14) {
            call(MobsSounds.CROW_RATTLE, RATTLE);
            return;
        }
        caw(level, true);
    }

    /** Once, or three or four times in a row. */
    private void caw(ServerLevel level, boolean first) {
        more = random.nextFloat() < (first ? 0.4F : 0.25F) ? 2 + random.nextInt(2) : 0;
        call(MobsSounds.CROW_CAW, CAW);
        long now = level.getGameTime();
        again = now + EVERY;
        if (!first) return;
        int answer = 0;
        for (Crow c : level.getEntitiesOfClass(Crow.class, getBoundingBox().inflate(ANSWERS), c -> c != this && c.way() != Way.FLYING && !c.asleep())) {
            if (answer < 2 && random.nextFloat() < 0.35F) {
                c.answers = now + (more + 1) * EVERY + 5 + random.nextInt(40);
                answer++;
            }
            // The others let it be: ten of them in a street, and still it is quiet most of the time.
            c.calls = Math.max(c.calls, now + 200 + random.nextInt(500));
        }
    }

    private void call(Holder<SoundEvent> sound, byte act) {
        level().broadcastEntityEvent(this, act);
        // Each has a voice of its own.
        float own = 0.93F + 0.14F * (getUUID().getLeastSignificantBits() & 255) / 255F;
        level().playSound(null, getX(), getY() + 0.3, getZ(), sound, SoundSource.NEUTRAL, 1, own * (0.97F + random.nextFloat() * 0.06F));
    }

    // ---- the night -------------------------------------------------------------------------------------------------------------

    /** It sleeps, high up: one that sat low goes to a better place first. Only a rattle now and then. */
    private void sleep(ServerLevel level, long now) {
        if (!asleep()) {
            flag(ASLEEP, true);
            calls = now + 1200 + random.nextInt(4800);
            restless = perch != null && perch.foot().y - Perches.surface(level, Mth.floor(getX()) + 3, Mth.floor(getZ()) + 3) < 5 ? now + random.nextInt(300) : Long.MAX_VALUE;
        }
        answers = Long.MAX_VALUE;
        if (now >= restless) {
            restless = Long.MAX_VALUE;
            leaves = now;
            danger = Vec3.ZERO;
            loud = false;
        } else if (now >= calls) {
            calls = now + 2400 + random.nextInt(4800);
            call(MobsSounds.CROW_RATTLE, RATTLE);
        }
    }

    // ---- on the ground --------------------------------------------------------------------------------------------------------

    /**
     * Down to the ground, if nobody is near it or near where it would come down: to the dead first, then to litter, else
     * anywhere. Whether it goes.
     */
    public boolean goDown() {
        ServerLevel level = (ServerLevel) level();
        if (way() != Way.PERCHED || flight != null || somebody(level, position())) return false;
        Vec3 to = null;
        for (Entity e : level.getEntities(this, getBoundingBox().inflate(16, 14, 16), e -> e.getType().is(CARRION))) {
            to = spot(level, e.position(), 0.7, 1.1);
            if (to != null) break;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Vec3 plain = null;
        for (int i = 0; i < 24 && to == null; i++) {
            int x = Mth.floor(getX()) + random.nextInt(23) - 11, z = Mth.floor(getZ()) + random.nextInt(23) - 11;
            int y = Perches.surface(level, x, z);
            if (y == Integer.MIN_VALUE || y > getY() - 1.5 || y < getY() - 24) continue;
            if (level.getBlockState(pos.set(x, y, z)).is(LITTER)) to = spot(level, new Vec3(x + 0.5, y, z + 0.5), 0, 0.4);
            else if (plain == null && low(level, x, y, z)) plain = spot(level, new Vec3(x + 0.5, y, z + 0.5), 0, 0.4);
        }
        if (to == null) to = plain;
        if (to == null || somebody(level, to)) return false;
        Flight way = Flight.to(level, position(), Vec3.ZERO, to);
        if (way == null) return false;
        begin(way, null);
        return true;
    }

    /** Whether anybody is nearer to {@code at} than it likes, to come down there. */
    private static boolean somebody(ServerLevel level, Vec3 at) {
        return level.players().stream().anyMatch(p -> !p.isSpectator() && p.distanceToSqr(at) < ALONE * ALONE);
    }

    /** Whether it is ground there, not the top of something. */
    private static boolean low(ServerLevel level, int x, int y, int z) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (Perches.surface(level, x + 2 * d.getStepX(), z + 2 * d.getStepZ()) < y - 1) return false;
        return true;
    }

    /** Somewhere to stand from {@code least} to {@code most} blocks beside {@code by}; null if there is nowhere. */
    private @Nullable Vec3 spot(ServerLevel level, Vec3 by, double least, double most) {
        for (int i = 0; i < 6; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI, off = Mth.lerp(random.nextDouble(), least, most);
            double x = by.x + off * Math.cos(angle), z = by.z + off * Math.sin(angle), y = Perches.ground(level, x, z, by.y, 1.1);
            if (!Double.isNaN(y) && level.getBrightness(LightLayer.SKY, BlockPos.containing(x, y + 0.1, z)) > 9) return new Vec3(x, y, z);
        }
        return null;
    }

    /** About on the ground: a few steps, a few pecks, a look round; then up again. */
    private void grounded(ServerLevel level, long now, int beat) {
        if (now >= leaves) {
            takeOff(level, now);
            return;
        }
        if (beat % 10 == 0) look(level, false);
        // The ground may be gone from under it.
        if (beat % 60 == 0 && Double.isNaN(Perches.ground(level, getX(), getZ(), getY(), 0.6))) stays = now;
        if (now >= stays || Crows.night(level) || beat % 100 == 50 && Crows.storm(level, blockPosition())) {
            danger = Vec3.ZERO;
            loud = false;
            stays = now + 100; // tried again, if there is nowhere to go
            takeOff(level, now);
            return;
        }
        speak(level, now);
        if (goes != null) {
            step(level);
        } else if (pecks > 0) {
            if (now < moves) return;
            pecks--;
            moves = now + 9 + random.nextInt(8);
            level.broadcastEntityEvent(this, PECK);
            playSound(MobsSounds.CROW_PECK.get(), 1, 0.9F + random.nextFloat() * 0.2F);
        } else if (now < moves) {
            if (now >= looks) glance(now);
        } else if (random.nextFloat() < 0.5F) {
            pecks = 1 + random.nextInt(4);
            Entity dead = level.getEntities(this, getBoundingBox().inflate(1.6), e -> e.getType().is(CARRION)).stream().findFirst().orElse(null);
            if (dead != null) face(dead.position());
            setYHeadRot(bodyYaw);
            moves = now + 4;
        } else {
            goes = spot(level, position(), 0.5, 2.6);
            moves = now + 10 + random.nextInt(50);
        }
    }

    private void face(Vec3 to) {
        bodyYaw = (float) (Mth.atan2(to.z - getZ(), to.x - getX()) * Mth.RAD_TO_DEG) - 90;
        setYRot(bodyYaw);
    }

    /** One step on over the ground, up and down single steps. */
    private void step(ServerLevel level) {
        Vec3 off = goes.subtract(position()).multiply(1, 0, 1);
        double far = off.length(), pace = 0.055;
        if (far < pace) {
            goes = null;
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        face(goes);
        setYHeadRot(bodyYaw);
        setXRot(0);
        double x = getX() + off.x / far * pace, z = getZ() + off.z / far * pace, y = getY();
        // Every half a block is enough: a stair is no finer.
        if (Mth.floor(2 * x) != Mth.floor(2 * getX()) || Mth.floor(2 * z) != Mth.floor(2 * getZ())) y = Perches.ground(level, x, z, y, 1.05);
        if (Double.isNaN(y)) {
            goes = null;
            return;
        }
        if (Math.abs(y - getY()) > 0.3) level.broadcastEntityEvent(this, HOP);
        setPos(x, y, z);
    }

    // ---- what it is not -------------------------------------------------------------------------------------------------------

    /** Its own way of moving is in {@link #customServerAiStep}; dead it drops as anything does. */
    @Override
    public void travel(Vec3 input) {
        if (isDeadOrDying()) super.travel(input);
    }

    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = Mth.approachDegrees(yBodyRot, getYRot(), 40);
            }
        };
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {}

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && isAlive() && !level().isClientSide()) {
            Vec3 from = source.getSourcePosition() != null ? source.getSourcePosition() : position();
            frighten(from, true, 0);
            cries = level().getGameTime();
            for (Crow c : level().getEntitiesOfClass(Crow.class, getBoundingBox().inflate(16), c -> c != this && c.isAlive())) c.frighten(from, true, 2 + random.nextInt(10));
        }
        return hurt;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return MobsSounds.CROW_ALARM.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return MobsSounds.CROW_RATTLE.get();
    }

    /** One far from everybody is gone, as others are; not one across the street. */
    @Override
    public boolean removeWhenFarAway(double distanceSqr) {
        return distanceSqr > Crows.GONE * Crows.GONE;
    }

    /** A small thing, but one that is to be seen on a roof across the town. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSqr) {
        double far = 96 * getViewScale();
        return distanceSqr < far * far;
    }

    /**
     * Ticked in full only now and then, but on the client and while something ails it: it moves by itself, and vanilla looks each
     * tick for what it wears, what it stands in and what pushes it.
     */
    @Override
    public void tick() {
        if (!level().isClientSide() && (tickCount + getId()) % 40 != 0 && !fresh && !isNoAi() && isAlive() && hurtTime == 0 && invulnerableTime == 0 && getActiveEffects().isEmpty() && !isOnFire()) {
            customServerAiStep();
            return;
        }
        super.tick();
        if (level().isClientSide()) gait.tick(this);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id >= CAW && id <= HOP) gait.act(id, tickCount);
        else super.handleEntityEvent(id);
    }
}
