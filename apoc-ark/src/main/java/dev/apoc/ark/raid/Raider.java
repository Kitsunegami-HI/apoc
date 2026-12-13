package dev.apoc.ark.raid;

import dev.apoc.ark.ship.HullModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * An air raider ({@code apoc_ark:raider}): a phantom that does not burn by day and goes by an air raid
 * ({@link ArkRaids}), not by sleepless players. It circles over the hull, dives at a module's roof (taking
 * {@code [raids] diveDamage} off it, up to {@code maxDamagePerRaid} a raid for each module) or at a player aboard (a
 * bite), and climbs away to circle again. One that outlives its raid, or belongs to none, is gone at once.
 */
public class Raider extends Phantom {
    private enum Mode { CIRCLE, DIVE, CLIMB }

    /** Ticks a dive may last before the raider gives it up. */
    static final int DIVE_TICKS = 200;
    /** How near a module's roof counts as hitting it. */
    static final double STRIKE_REACH = 2.5;
    private static final double CRUISE = 0.45, DIVE_SPEED = 0.9;

    private int raid;
    private Mode mode = Mode.CIRCLE;
    private Vec3 goal = Vec3.ZERO;
    private @Nullable HullModule diveAt;
    private @Nullable ServerPlayer biting;
    private int timer, cooldown;
    private float circleAngle, circleRadius, circleHeight, circleWay = 1;

    public Raider(EntityType<? extends Raider> type, Level level) {
        super(type, level);
        this.moveControl = new Steer(this);
        this.xpReward = 5;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.FOLLOW_RANGE, 96);
    }

    /** The raid it belongs to ({@link ArkRaids#number}). */
    public int raid() {
        return raid;
    }

    void joinRaid(int number) {
        raid = number;
        circleAngle = random.nextFloat() * Mth.TWO_PI;
        circleRadius = 18 + random.nextFloat() * 14;
        circleHeight = 10 + random.nextFloat() * 10;
        circleWay = random.nextBoolean() ? 1 : -1;
        cooldown = 40 + random.nextInt(80);
    }

    /** No vanilla phantom goals: it goes by {@link #customServerAiStep}. */
    @Override
    protected void registerGoals() {}

    @Override
    public boolean isSunBurnTick() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        Optional<Vec3> over = ArkRaids.over(level.getServer());
        if (!ArkRaids.raiding(level.getServer(), raid) || over.isEmpty() || !level.dimension().equals(dev.apoc.ark.ship.ArkDimension.key())) {
            discard();
            return;
        }
        Vec3 middle = over.get();
        switch (mode) {
            case CIRCLE -> {
                circleAngle += circleWay * 0.035f;
                goal = middle.add(Mth.cos(circleAngle) * circleRadius, circleHeight, Mth.sin(circleAngle) * circleRadius);
                setSpeed(CRUISE);
                if (--cooldown <= 0) pick(level);
            }
            case DIVE -> {
                timer++;
                if (diveAt != null) {
                    Optional<Vec3> roof = ArkRaids.target(level, diveAt);
                    if (roof.isEmpty()) {
                        climb();
                        return;
                    }
                    goal = roof.get();
                    if (position().distanceTo(goal) <= STRIKE_REACH) {
                        ArkRaids.strike(level, diveAt, goal);
                        climb();
                    }
                } else if (biting != null && biting.isAlive() && biting.level() == level && !biting.isSpectator() && !biting.isCreative()) {
                    goal = biting.getEyePosition();
                    if (getBoundingBox().inflate(0.3).intersects(biting.getBoundingBox())) {
                        doHurtTarget(biting);
                        climb();
                    }
                } else {
                    climb();
                }
                setSpeed(DIVE_SPEED);
                if (timer > DIVE_TICKS) climb();
            }
            case CLIMB -> {
                timer++;
                setSpeed(CRUISE * 1.4);
                if (timer > 50 || position().distanceTo(goal) < 2) {
                    mode = Mode.CIRCLE;
                    cooldown = 40 + random.nextInt(80);
                }
            }
        }
    }

    private void setSpeed(double speed) {
        moveControl.setWantedPosition(goal.x, goal.y, goal.z, speed);
    }

    /** Picks what to dive at: most often a module that this raid may still damage, otherwise a player aboard. */
    private void pick(ServerLevel level) {
        List<HullModule> modules = new ArrayList<>();
        for (HullModule m : HullModule.values()) {
            if (ArkRaids.mayStrike(level.getServer(), m) && ArkRaids.target(level, m).isPresent()) modules.add(m);
        }
        List<ServerPlayer> players = level.getPlayers(p -> p.isAlive() && !p.isSpectator() && !p.isCreative() && p.distanceToSqr(this) < 64 * 64);
        boolean atPlayer = !players.isEmpty() && (modules.isEmpty() || random.nextFloat() < 0.3f);
        diveAt = null;
        biting = null;
        if (atPlayer) {
            biting = players.get(random.nextInt(players.size()));
        } else if (!modules.isEmpty()) {
            diveAt = modules.get(random.nextInt(modules.size()));
        } else {
            cooldown = 60;
            return;
        }
        mode = Mode.DIVE;
        timer = 0;
    }

    private void climb() {
        mode = Mode.CLIMB;
        timer = 0;
        diveAt = null;
        biting = null;
        Vec3 away = new Vec3(random.nextFloat() - 0.5, 0, random.nextFloat() - 0.5).normalize().scale(12);
        goal = position().add(away).add(0, 14, 0);
    }

    /** Killed, it leaves its raid's count at once, not when its body is gone. */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) ArkRaids.gone(level.getServer(), raid, getUUID());
    }

    /** It stays aboard: it never changes dimension. */
    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    /** Killed or discarded, it leaves its raid's count; unloaded with its chunk, it still counts. */
    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy() && level() instanceof ServerLevel level) ArkRaids.gone(level.getServer(), raid, getUUID());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("ApocRaid", raid);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        raid = tag.getInt("ApocRaid");
        joinRaid(raid);
    }

    /**
     * Flies at where it is told, its speed and heading turning a little each tick (a phantom's way of flying, not its
     * code). A flying mob's own travel then slows it by a tenth a tick, so it cruises at about 0.6 of the speed asked.
     */
    static final class Steer extends MoveControl {
        private double speed = 0.1;

        Steer(Raider raider) {
            super(raider);
        }

        @Override
        public void tick() {
            if (operation != Operation.MOVE_TO) return;
            Vec3 to = new Vec3(wantedX - mob.getX(), wantedY - mob.getY(), wantedZ - mob.getZ());
            double distance = to.length();
            if (distance < 1e-4) return;
            speed = Mth.approach((float) speed, (float) speedModifier, 0.03f);
            Vec3 v = mob.getDeltaMovement();
            Vec3 want = to.scale(speed / distance);
            Vec3 now = v.add(want.subtract(v).scale(0.15));
            mob.setDeltaMovement(now);
            if (now.horizontalDistanceSqr() > 1e-6) {
                float yaw = (float) (Mth.atan2(now.z, now.x) * Mth.RAD_TO_DEG) - 90f;
                mob.setYRot(yaw);
                mob.yBodyRot = yaw;
                mob.yHeadRot = yaw;
            }
            mob.setXRot((float) -(Mth.atan2(now.y, Math.sqrt(now.horizontalDistanceSqr())) * Mth.RAD_TO_DEG));
        }
    }
}
