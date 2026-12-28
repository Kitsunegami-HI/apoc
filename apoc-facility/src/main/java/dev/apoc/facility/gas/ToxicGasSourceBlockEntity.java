package dev.apoc.facility.gas;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenFx;
import dev.apoc.fx.Smokes;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.tag.ApocTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Block entity for a persistent industrial toxic gas cloud. Optional NBT: {@code radius} (default 8, 1..64),
 * {@code height} (default 3.5, 1..32), {@code strength} (default 1.5 damage/sec before protection, 0..1000).
 *
 * <p>Spawns overlapping pale grey-green {@link Smokes} clouds while any player is within range so there is never a
 * fade-out gap, and pulses wall-occluded gas exposure every 20 ticks.
 */
public class ToxicGasSourceBlockEntity extends BlockEntity {
    public static final ResourceKey<DamageType> DAMAGE_TYPE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ApocFacility.id("toxic_gas"));

    static final double DEFAULT_RADIUS = 8.0, DEFAULT_HEIGHT = 3.5, DEFAULT_STRENGTH = 1.5;
    private static final double MAX_RADIUS = 64.0, MAX_HEIGHT = 32.0, MAX_STRENGTH = 1000.0;
    private static final int GAS_COLOR = 0x8F9E7A;
    private static final float GAS_DENSITY = 0.34F;
    private static final int RENEW_BEFORE = 55;
    private static final double SPAWN_RANGE = 144.0, CLEAR_RANGE = 160.0;

    private double radius = DEFAULT_RADIUS;
    private double height = DEFAULT_HEIGHT;
    private double strength = DEFAULT_STRENGTH;
    private int smokeId;
    private int fadingSmokeId;
    private long smokeSpawnedAt;
    private final float seed;
    private final int phase;

    public ToxicGasSourceBlockEntity(BlockPos pos, BlockState state) {
        super(FacilityBlocks.TOXIC_GAS_SOURCE_ENTITY.get(), pos, state);
        long s = Mth.getSeed(pos);
        this.seed = (Math.floorMod(s, 10000) / 100.0F);
        this.phase = Math.floorMod(s, 20);
    }

    public double radius() {
        return radius;
    }

    public double height() {
        return height;
    }

    public double strength() {
        return strength;
    }

    public int smokeId() {
        return smokeId;
    }

    public int fadingSmokeId() {
        return fadingSmokeId;
    }

    private Vec3 cloudCenter() {
        return new Vec3(
                worldPosition.getX() + 0.5,
                worldPosition.getY() + Math.min(height * 0.42, 1.8),
                worldPosition.getZ() + 0.5);
    }

    private boolean playerWithin(ServerLevel server, double extra) {
        double reach = extra + radius;
        double reachSq = reach * reach;
        Vec3 center = cloudCenter();
        for (ServerPlayer player : server.players()) {
            if (player.position().distanceToSqr(center) <= reachSq) return true;
        }
        return false;
    }

    public void clearSmokes() {
        if (fadingSmokeId > 0) Smokes.remove(fadingSmokeId);
        if (smokeId > 0) Smokes.remove(smokeId);
        fadingSmokeId = 0;
        smokeId = 0;
        smokeSpawnedAt = 0;
    }

    private void maintainMist(ServerLevel server) {
        long now = server.getGameTime();
        boolean hasMist = smokeId > 0 || fadingSmokeId > 0;
        if (!playerWithin(server, hasMist ? CLEAR_RANGE : SPAWN_RANGE)) {
            if (hasMist) clearSmokes();
            return;
        }
        if (!Smokes.active(smokeId) || now - smokeSpawnedAt >= Smokes.MAX_TICKS - RENEW_BEFORE) {
            if (fadingSmokeId > 0 && fadingSmokeId != smokeId) Smokes.remove(fadingSmokeId);
            fadingSmokeId = smokeId;
            smokeId = Smokes.spawn(
                    server, cloudCenter(), (float) radius, (float) height, GAS_COLOR, GAS_DENSITY, Smokes.MAX_TICKS, seed);
            smokeSpawnedAt = now;
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ToxicGasSourceBlockEntity be) {
        if (!(level instanceof ServerLevel server)) return;
        be.maintainMist(server);
        long now = server.getGameTime();
        if (Math.floorMod(now, 20) != be.phase) return;
        boolean spend = ((now / 20) & 1) == 0;
        be.pulse(server, spend);
    }

    /** Applies one second of wall-occluded toxic gas exposure to all susceptible living entities in the cylinder. */
    public void pulse(ServerLevel server, boolean spendFilter) {
        if (strength <= 0.0) return;
        double cx = worldPosition.getX() + 0.5;
        double baseY = worldPosition.getY();
        double cz = worldPosition.getZ() + 0.5;
        double rSq = radius * radius;
        Vec3 origin = new Vec3(cx, baseY + Math.min(1.0, height * 0.4), cz);
        AABB box = new AABB(cx - radius, baseY - 1.0, cz - radius, cx + radius, baseY + height, cz + radius);
        DamageSource source = new DamageSource(
                server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE_TYPE));

        for (LivingEntity target : server.getEntitiesOfClass(LivingEntity.class, box)) {
            if (!target.isAlive() || target.isSpectator()) continue;
            if (target instanceof Player player && player.getAbilities().invulnerable) continue;
            if (target.getType().is(ApocTags.Entities.INFECTED)) continue;
            double dx = target.getX() - cx;
            double dz = target.getZ() - cz;
            if (dx * dx + dz * dz > rSq) continue;
            if (target.getY() > baseY + height || target.getEyeY() < baseY - 0.5) continue;
            if (Explosion.getSeenPercent(origin, target) <= 0.0F) continue;

            float kept = GasProtection.protect(target, spendFilter);
            float exposure = 1.0F - kept;
            if (exposure <= 1e-4F) continue;

            target.hurt(source, (float) (strength * exposure));
            target.addEffect(new MobEffectInstance(
                    MobEffects.MOVEMENT_SLOWDOWN, 50, exposure >= 0.75F ? 1 : 0, true, false, true));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 50, 0, true, false, true));
            if (exposure >= 0.5F) {
                target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0, true, false, true));
            }
            if (target instanceof ServerPlayer sp) {
                ScreenFx.blur(sp, ScreenBlur.of(Math.min(0.65F, 0.55F * exposure), 4, 18, 20));
            }
            if (spendFilter && exposure >= 0.25F) {
                server.playSound(
                        null, target.blockPosition(), SoundEvents.PLAYER_BREATH,
                        target instanceof Player ? SoundSource.PLAYERS : SoundSource.NEUTRAL,
                        0.7F * exposure, 0.65F);
                if (target instanceof Player) {
                    NoiseEvent.post(server, target.position(), 18.0F * exposure, ApocFacility.id("toxic_gas_cough"), target);
                }
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) ToxicGasSources.loaded(server, this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        clearSmokes();
        if (level instanceof ServerLevel server) ToxicGasSources.unloaded(server, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (radius != DEFAULT_RADIUS) tag.putDouble("radius", radius);
        if (height != DEFAULT_HEIGHT) tag.putDouble("height", height);
        if (strength != DEFAULT_STRENGTH) tag.putDouble("strength", strength);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        double newRadius = number(tag, "radius", DEFAULT_RADIUS, 1.0, MAX_RADIUS);
        double newHeight = number(tag, "height", DEFAULT_HEIGHT, 1.0, MAX_HEIGHT);
        strength = number(tag, "strength", DEFAULT_STRENGTH, 0.0, MAX_STRENGTH);
        if (newRadius != radius || newHeight != height) {
            radius = newRadius;
            height = newHeight;
            clearSmokes();
        }
    }

    private static double number(CompoundTag tag, String name, double otherwise, double least, double most) {
        double value = tag.contains(name, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(name) : otherwise;
        return Double.isFinite(value) ? Math.clamp(value, least, most) : otherwise;
    }
}
