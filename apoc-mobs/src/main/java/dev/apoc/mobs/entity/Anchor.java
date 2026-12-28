package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import org.joml.Vector3f;

/**
 * A {@link Hauler}'s anchor, out of its hand, and the chain between them. It flies straight, as far as the chain is long; the
 * first person or boat it comes to it hooks, and if it meets none it is hauled back in. A boat that is hooked gets no further off
 * than the chain is long; somebody is hauled in, as those are dragged down whom the sunken hold: the server says who is hooked,
 * and it is done where they are moved ({@link Held#tether}). The chain can be struck anywhere along it, and breaks.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public class Anchor extends Entity {
    /** How fast it flies, in blocks a tick, and how far beside it, in blocks, it still catches on somebody. */
    public static final double SPEED = 1.4;
    private static final double CATCHES = 0.45;
    /** How long it takes to haul it back in, in ticks. */
    public static final int HAULED = 60;
    /** How near to him somebody is hauled, middle to chest, in blocks. */
    private static final double NEAR = 1.3;
    /** So much further off than the chain is long, what it had hooked has been taken from it: a teleport. */
    private static final double TORN_OFF = 8;
    /** How long it keeps a boat with nobody aboard, in ticks. */
    private static final int EMPTY = 100;
    /** Of how many pieces the chain is, to be struck, and how long each is, at least. */
    private static final int PIECES = 24;
    private static final double PIECE = 0.5;

    private static final EntityDataAccessor<Integer> DATA_OF = SynchedEntityData.defineId(Anchor.class, EntityDataSerializers.INT);
    /** The id of what it has hooked, and one more; 0 for nothing. */
    private static final EntityDataAccessor<Integer> DATA_HOOKED = SynchedEntityData.defineId(Anchor.class, EntityDataSerializers.INT);
    /** Where on it: from its feet, turned with it. */
    private static final EntityDataAccessor<Vector3f> DATA_WHERE = SynchedEntityData.defineId(Anchor.class, EntityDataSerializers.VECTOR3);

    private final ChainPart[] chain;
    /** For how many ticks yet it is hauled in; below zero while it is not. */
    private int back = -1;
    private int empty;
    /** What the chain has taken so far. */
    private float taken;

    public Anchor(EntityType<? extends Anchor> type, Level level) {
        super(type, level);
        chain = IntStream.range(0, PIECES).mapToObj(i -> new ChainPart(this)).toArray(ChainPart[]::new);
        setId(ENTITY_COUNTER.getAndAdd(PIECES + 1) + 1);
        noPhysics = true;
        noCulling = true;
    }

    /** {@code hauler} throws it at {@code at}. */
    static Anchor thrown(ServerLevel level, Hauler hauler, Vec3 at) {
        Anchor anchor = new Anchor(InfectedTypes.ANCHOR.get(), level);
        anchor.entityData.set(DATA_OF, hauler.getId());
        Vec3 hand = hauler.hand();
        anchor.setPos(hand);
        anchor.setDeltaMovement(at.subtract(hand).normalize().scale(SPEED));
        level.addFreshEntity(anchor);
        anchor.sound(MobsSounds.CHAIN_THROW.get(), 2, 1);
        return anchor;
    }

    /** Hooked, no blow knocks them about, the hauler's least of all. */
    @SubscribeEvent
    static void knocked(LivingKnockBackEvent event) {
        if (Held.chained(event.getEntity())) event.setCanceled(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OF, 0);
        builder.define(DATA_HOOKED, 0);
        builder.define(DATA_WHERE, new Vector3f());
    }

    public @Nullable Hauler hauler() {
        return level().getEntity(entityData.get(DATA_OF)) instanceof Hauler hauler ? hauler : null;
    }

    /** Whom, or what boat, it has hooked; null for nobody. Either side knows. */
    public @Nullable Entity hooked() {
        int id = entityData.get(DATA_HOOKED);
        return id == 0 ? null : level().getEntity(id - 1);
    }

    /** Whether it is on its way back in. Server side. */
    public boolean comesBack() {
        return back >= 0;
    }

    /** Where on {@code hooked} it is, that being at {@code at} and turned to {@code yaw}. */
    public Vec3 where(Vec3 at, float yaw) {
        return at.add(HitLocator.alongBody(yaw, new Vec3(entityData.get(DATA_WHERE))));
    }

    @Override
    public void tick() {
        super.tick();
        Hauler hauler = hauler();
        if (level() instanceof ServerLevel) {
            if (hauler == null || !hauler.isAlive() || hauler.limb(Limb.RIGHT_ARM).gone()) {
                part(hauler);
                return;
            }
            if (hooked() != null || entityData.get(DATA_HOOKED) != 0) holds(hauler);
            else if (comesBack()) comesIn(hauler);
            else flies(hauler);
        }
        if (hauler == null || isRemoved()) return;
        Entity hooked = hooked();
        if (hooked != null) {
            setPos(where(hooked.position(), hooked.getYRot()));
            if (hooked instanceof LivingEntity) {
                Held.chain(hooked, hauler.chest(), NEAR);
                hooked.resetFallDistance();
            } else {
                Boats.moor(hooked, hauler.chest(), MobsConfig.chainLength());
            }
        }
        lay(hauler.hand());
    }

    private void flies(Hauler hauler) {
        Vec3 from = position(), to = from.add(getDeltaMovement());
        BlockHitResult wall = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
        Entity hit = catches(from, to);
        setPos(to);
        if (hit != null) hook(hit, to);
        else if (wall.getType() != HitResult.Type.MISS || to.distanceTo(hauler.chest()) >= MobsConfig.chainLength()) letGo();
    }

    /** What it comes to first on its way: somebody, or a boat, whoever is in it. */
    private @Nullable Entity catches(Vec3 from, Vec3 to) {
        Entity first = null;
        double least = Double.MAX_VALUE;
        for (Entity e : level().getEntities(this, getBoundingBox().expandTowards(to.subtract(from)).inflate(1), this::mayCatch)) {
            var box = e.getBoundingBox().inflate(CATCHES);
            double at = box.contains(from) ? 0 : box.clip(from, to).map(from::distanceTo).orElse(Double.MAX_VALUE);
            if (at < least) {
                least = at;
                first = e;
            }
        }
        if (first != null) return first;
        Entity boat = Boats.near((ServerLevel) level(), from.lerp(to, 0.5), CATCHES);
        return boat != null ? boat : Boats.near((ServerLevel) level(), to, CATCHES);
    }

    private boolean mayCatch(Entity e) {
        return Boats.is(e) || e instanceof LivingEntity one && !one.isPassenger() && hauler() instanceof Hauler hauler && Targets.fair(hauler, one);
    }

    private void hook(Entity e, Vec3 at) {
        Vec3 where = e instanceof LivingEntity ? new Vec3(0, e.getBbHeight() * 0.5, 0) : HitLocator.alongBody(-e.getYRot(), at.subtract(e.position()));
        entityData.set(DATA_WHERE, where.toVector3f());
        entityData.set(DATA_HOOKED, e.getId() + 1);
        setDeltaMovement(Vec3.ZERO);
        empty = 0;
        sound(MobsSounds.CHAIN_TAUT.get(), 2, 1);
    }

    /** It keeps what it has hooked, unless that is gone, or a boat nobody is in any more. */
    private void holds(Hauler hauler) {
        Entity e = hooked();
        if (e == null || e.isRemoved() || e instanceof LivingEntity one && !Targets.fair(hauler, one)
                || e.position().distanceTo(hauler.position()) > MobsConfig.chainLength() + TORN_OFF) {
            letGo();
            return;
        }
        if (e instanceof LivingEntity one) {
            // Into a boat with the hook in them: that is what it holds now.
            Entity boat = one.isPassenger() ? Boats.under(one) : null;
            if (boat != null) hook(boat, boat.position());
            return;
        }
        boolean manned = !level().getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(1), one -> Targets.fair(hauler, one) && Boats.under(one) == e).isEmpty();
        empty = manned ? 0 : empty + 1;
        if (empty > EMPTY) letGo();
    }

    /** It lets go of what it has, if anything, and is hauled in. */
    public void letGo() {
        entityData.set(DATA_HOOKED, 0);
        back = HAULED;
        setDeltaMovement(Vec3.ZERO);
    }

    private void comesIn(Hauler hauler) {
        if (back == 0) discard();
        else setPos(position().lerp(hauler.hand(), 1.0 / back--));
    }

    // --- the chain

    /** Its pieces from {@code hand} to here. */
    private void lay(Vec3 hand) {
        double length = position().distanceTo(hand);
        int there = Math.clamp((int) Math.ceil(length / PIECE), 1, PIECES);
        for (int i = 0; i < PIECES; i++) chain[i].follow(hand.lerp(position(), Math.min(1, (i + 0.5) / there)), i < there);
    }

    /** A blow or a shot meets the chain; it breaks once it has taken so much. */
    boolean strikeChain(DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel server) || isRemoved() || !(amount > 0)) return false;
        Hauler hauler = hauler();
        if (hauler == null || source.getEntity() != null && hauler.isAlliedTo(source.getEntity())) return false;
        taken += amount;
        if (taken < MobsConfig.chainHealth()) {
            sound(MobsSounds.CHAIN_HIT.get(), 1, 1);
            return true;
        }
        part(hauler);
        return true;
    }

    /** The chain parts, or there is no hand on it any more: the anchor is gone, and what it held is free. */
    private void part(@Nullable Hauler hauler) {
        if (level() instanceof ServerLevel server) {
            for (ChainPart piece : chain) {
                if (piece.isPickable()) server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CHAIN.defaultBlockState()), piece.getX(), piece.getY(), piece.getZ(), 2, 0.1, 0.1, 0.1, 0.05);
            }
            sound(MobsSounds.CHAIN_BREAK.get(), 2, 0.8F);
        }
        if (hauler != null) hauler.loseAnchor();
        discard();
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (chain != null) for (int i = 0; i < chain.length; i++) chain[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return chain;
    }

    // ---

    /** Clients: hooked, it is where that is, not where the server said it was a moment ago. */
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        if (hooked() == null) super.lerpTo(x, y, z, yaw, pitch, steps);
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
