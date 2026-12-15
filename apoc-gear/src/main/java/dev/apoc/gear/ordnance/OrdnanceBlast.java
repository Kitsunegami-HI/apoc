package dev.apoc.gear.ordnance;

import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.Envelope;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenFlash;
import dev.apoc.fx.ScreenFx;
import dev.apoc.gear.FilterItem;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * Shared ordnance blast resolution: cover-occluded shrapnel damage, flashbang monochrome-to-blackout stun,
 * stinger rubber-pellet knockback, gas-mask filter mitigation, glass shattering, and noise alerts.
 */
public final class OrdnanceBlast {
    /** Identifies who triggered/placed an ordnance item so offline/cross-dimension placers never bypass block protection. */
    public record OrdnanceOwner(@Nullable UUID uuid, boolean playerPlaced) {
        public static final OrdnanceOwner NONE = new OrdnanceOwner(null, false);

        public static OrdnanceOwner of(@Nullable Entity entity) {
            return entity == null ? NONE : new OrdnanceOwner(entity.getUUID(), entity instanceof Player);
        }

        public @Nullable Entity resolve(ServerLevel level) {
            return uuid == null ? null : level.getEntity(uuid);
        }
    }

    private OrdnanceBlast() {}

    /** Deals cover-occluded blast/shrapnel damage, shatters glass, arms nearby charges, and posts noise/horde events. */
    public static void detonateShrapnel(
            ServerLevel level, OrdnanceOwner owner, Vec3 center, double radius, float maxDamage,
            double glassRadius, ResourceKey<DamageType> damageType, float noiseLoudness, ResourceLocation kind) {
        Entity attacker = owner.resolve(level);
        if (radius > 0.0 && maxDamage > 0.0F) {
            AABB area = new AABB(center, center).inflate(radius);
            double rSq = radius * radius;
            for (Entity target : level.getEntities((Entity) null, area,
                    e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
                double distSq = target.getBoundingBox().distanceToSqr(center);
                if (distSq > rSq) continue;
                float seen = Explosion.getSeenPercent(center, target);
                if (seen <= 0.0F) continue;
                double dist = Math.sqrt(distSq);
                double falloff = Math.max(0.2, 1.0 - 0.8 * (dist / radius)) * seen;
                Vec3 dir = target.getBoundingBox().getCenter().subtract(center);
                Vec3 norm = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : new Vec3(0.0, 1.0, 0.0);
                target.hurt(OrdnanceDamage.directional(level, damageType, attacker, center, norm),
                        (float) (maxDamage * falloff));
                double push = Math.max(0.15, (1.0 - dist / radius) * 0.85) * seen;
                target.push(norm.x * push, Math.min(0.45, Math.max(0.15, norm.y * push + 0.2)), norm.z * push);
                target.hurtMarked = true;
            }
        }

        if (glassRadius > 0.0) {
            shatterGlass(level, owner, center, glassRadius);
        }
        armNearbyCharges(level, center, Math.min(radius, 3.5));

        spawnExplosionVfx(level, center, radius);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.BLOCKS, 2.8F, 0.9F + level.random.nextFloat() * 0.15F);
        NoiseEvent.post(level, center, noiseLoudness, kind, attacker);
        AreaStrikeEvent.post(level, center, (float) radius, maxDamage, kind, attacker);
    }

    /** Non-lethal rubber-ball Stinger blast: low blunt sting, high knockback, brief slow + weakness + blur. */
    public static void detonateStinger(
            ServerLevel level, OrdnanceOwner owner, Vec3 center, OrdnanceSpec spec) {
        Entity attacker = owner.resolve(level);
        double radius = spec.radius;
        AABB area = new AABB(center, center).inflate(radius);
        double rSq = radius * radius;
        for (Entity target : level.getEntities((Entity) null, area,
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isAlive())) {
            double distSq = target.getBoundingBox().distanceToSqr(center);
            if (distSq > rSq) continue;
            float seen = Explosion.getSeenPercent(center, target);
            if (seen <= 0.0F) continue;
            double dist = Math.sqrt(distSq);
            double falloff = Math.max(0.25, 1.0 - 0.75 * (dist / radius)) * seen;
            Vec3 dir = target.getBoundingBox().getCenter().subtract(center);
            Vec3 norm = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : new Vec3(0.0, 1.0, 0.0);
            target.hurt(OrdnanceDamage.directional(level, OrdnanceDamage.RUBBER_PELLET, attacker, center, norm),
                    (float) (spec.maxDamage * falloff));
            double push = Math.max(0.28, (1.0 - dist / radius) * 0.95) * seen;
            target.push(norm.x * push, Math.min(0.40, Math.max(0.18, norm.y * push + 0.16)), norm.z * push);
            target.hurtMarked = true;
            if (target instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 1));
                living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 0));
            }
            if (target instanceof ServerPlayer sp) {
                ScreenFx.blur(sp, new ScreenBlur(0.65F * (float) seen, new Envelope(2, 18, 25)));
            }
        }
        shatterGlass(level, owner, center, spec.glassRadius);
        level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y + 0.2, center.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.CRIT, center.x, center.y + 0.25, center.z, 26, 0.85, 0.55, 0.85, 0.28);
        level.sendParticles(ParticleTypes.CLOUD, center.x, center.y + 0.25, center.z, 14, 0.7, 0.4, 0.7, 0.06);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.BLOCKS, 2.2F, 1.35F);
        NoiseEvent.post(level, center, spec.noiseLoudness, spec.noiseKind, attacker);
    }

    /** Eye/visor protection reduces flashbang blackout duration by 35%. */
    public static float eyeProtectionFactor(LivingEntity entity) {
        Gear gear = Gear.of(entity);
        if (!gear.get(GearSlot.EYES).isEmpty()) return 0.65F;
        if (gear.get(GearSlot.FACE).is(ApocTags.Items.COVERS_EYES)) return 0.65F;
        if (entity.getItemBySlot(EquipmentSlot.HEAD).is(ApocTags.Items.COVERS_EYES)) return 0.65F;
        return 1.0F;
    }

    /**
     * Computes scaled blackout hold ticks for {@code viewer} against a flashbang at {@code flashAt} (0 if blocked,
     * out of reach, or turned away past the 4.5m concussion ring).
     */
    public static int computeFlashHoldTicks(LivingEntity viewer, Vec3 flashAt, OrdnanceSpec spec) {
        Vec3 eyes = viewer.getEyePosition();
        double distSq = eyes.distanceToSqr(flashAt);
        if (distSq > spec.radius * spec.radius) return 0;
        if (viewer.level().clip(new ClipContext(
                flashAt, eyes, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer))
                .getType() != HitResult.Type.MISS) {
            return 0;
        }
        double dist = Math.sqrt(distSq);
        double distFactor = Mth.clamp(1.15 - (dist / spec.radius) * 0.75, 0.35, 1.0);
        Vec3 toFlash = dist > 1.0e-5 ? flashAt.subtract(eyes).normalize() : viewer.getLookAngle();
        double dot = viewer.getLookAngle().normalize().dot(toFlash);
        int baseHold;
        if (dot > 0.40) {
            baseHold = spec == OrdnanceSpec.ZARYA3_FLASHBANG ? 78 : 65;
        } else if (dot > -0.25) {
            baseHold = spec == OrdnanceSpec.ZARYA3_FLASHBANG ? 38 : 30;
        } else if (dist <= 4.5) {
            baseHold = 12;
        } else {
            return 0;
        }
        return Math.max(4, Math.round(baseHold * (float) distFactor * eyeProtectionFactor(viewer)));
    }

    /**
     * Triggers one flashbang pulse: monochrome impact-to-blackout for players with line-of-sight, and vanilla
     * blindness + slow for affected mobs/bandits.
     */
    public static void detonateFlashbang(
            ServerLevel level, @Nullable Entity owner, @Nullable Entity clipEntity,
            Vec3 flashAt, OrdnanceSpec spec, float scale) {
        level.sendParticles(ParticleTypes.FLASH, flashAt.x, flashAt.y, flashAt.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.SMOKE, flashAt.x, flashAt.y + 0.15, flashAt.z, 8, 0.3, 0.2, 0.3, 0.04);
        level.playSound(null, flashAt.x, flashAt.y, flashAt.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.BLOCKS, 2.6F, 1.75F);
        NoiseEvent.post(level, flashAt, spec.noiseLoudness, spec.noiseKind, owner);

        double reach = spec.radius;
        Entity clipRef = clipEntity != null ? clipEntity : owner;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(flashAt, flashAt).inflate(reach),
                ent -> ent.isAlive() && !ent.isSpectator())) {
            Vec3 eyes = e.getEyePosition();
            double distSq = eyes.distanceToSqr(flashAt);
            if (distSq > reach * reach) continue;
            HitResult ray = level.clip(new ClipContext(
                    flashAt, eyes, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    clipRef != null ? clipRef : e));
            if (ray.getType() != HitResult.Type.MISS) continue;

            if (e instanceof ServerPlayer sp) {
                int hold = Math.round(computeFlashHoldTicks(sp, flashAt, spec) * scale);
                double dist = Math.sqrt(distSq);
                if (hold > 0) {
                    Vec3 toFlash = dist > 1.0e-5 ? flashAt.subtract(eyes).normalize() : sp.getLookAngle();
                    double dot = sp.getLookAngle().normalize().dot(toFlash);
                    float strength = dot > 0.40 ? 1.0F : (dot > -0.25 ? 0.85F : 0.65F);
                    int fade = Math.max(18, Math.round((dot > 0.40 ? 55 : 35) * eyeProtectionFactor(sp) * scale));
                    ScreenFx.flash(sp, ScreenFlash.of(CameraPoint.world(flashAt), strength, hold, fade));
                    ScreenFx.blur(sp, new ScreenBlur(0.75F * strength, new Envelope(1, Math.max(8, hold / 2), fade)));
                    sp.playNotifySound(SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.65F, 1.85F);
                } else {
                    // Turned completely away beyond 4.5m: mild concussion blur without full blackout.
                    ScreenFx.blur(sp, new ScreenBlur(0.35F, new Envelope(2, 10, 20)));
                }
            } else {
                int blindTicks = Math.round((spec == OrdnanceSpec.ZARYA3_FLASHBANG ? 100 : 80) * scale);
                e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, Math.max(30, blindTicks), 0));
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1));
            }
        }
    }

    /**
     * Checks whether {@code target} wears a {@code #apoc_gear:takes_filters} mask with unspent filter durability,
     * consuming 1 point when {@code spendPoint} is true without destroying the mask item.
     */
    public static boolean tryFilterTearGas(LivingEntity target, boolean spendPoint) {
        Gear gear = Gear.of(target);
        ItemStack face = gear.get(GearSlot.FACE);
        if (hasUsableFilter(face)) {
            if (spendPoint) {
                consumeFilterPoint(face);
                gear.changed();
            }
            return true;
        }
        ItemStack head = target.getItemBySlot(EquipmentSlot.HEAD);
        if (hasUsableFilter(head)) {
            if (spendPoint) consumeFilterPoint(head);
            return true;
        }
        return false;
    }

    private static boolean hasUsableFilter(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(FilterItem.TAKES_FILTERS)) return false;
        if (stack.has(DataComponents.UNBREAKABLE)) return true;
        return stack.isDamageableItem() && stack.getDamageValue() < stack.getMaxDamage();
    }

    private static void consumeFilterPoint(ItemStack stack) {
        if (!stack.isDamageableItem() || stack.has(DataComponents.UNBREAKABLE)) return;
        stack.setDamageValue(Math.min(stack.getMaxDamage(), stack.getDamageValue() + 1));
    }

    /** Breaks {@code #apoc:breakable} obstacles and glass within {@code radius} (never bedrock or security blocks). */
    public static void breakBreakables(ServerLevel level, OrdnanceOwner owner, Vec3 center, double radius) {
        int r = Mth.ceil(radius);
        double rSq = radius * radius;
        BlockPos origin = BlockPos.containing(center);
        Entity actor = owner.resolve(level);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (Vec3.atCenterOf(pos).distanceToSqr(center) > rSq) continue;
            BlockState state = level.getBlockState(pos);
            if (!state.is(ApocTags.Blocks.BREAKABLE)
                    && !state.is(Tags.Blocks.GLASS_BLOCKS)
                    && !state.is(Tags.Blocks.GLASS_PANES)) {
                continue;
            }
            if (!canModifyBlock(level, owner, pos, state)) continue;
            level.destroyBlock(pos, false, actor);
        }
    }

    /** Shatters fragile glass blocks and glass panes within {@code radius}. */
    public static void shatterGlass(ServerLevel level, OrdnanceOwner owner, Vec3 center, double radius) {
        int r = Mth.ceil(radius);
        double rSq = radius * radius;
        BlockPos origin = BlockPos.containing(center);
        Entity actor = owner.resolve(level);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (Vec3.atCenterOf(pos).distanceToSqr(center) > rSq) continue;
            BlockState state = level.getBlockState(pos);
            if (!state.is(Tags.Blocks.GLASS_BLOCKS) && !state.is(Tags.Blocks.GLASS_PANES)) continue;
            if (!canModifyBlock(level, owner, pos, state)) continue;
            level.destroyBlock(pos, false, actor);
        }
    }

    /** Checks destructibility, claim/protection hooks, and atomic door halves before an ordnance effect removes a block. */
    public static boolean canModifyBlock(
            ServerLevel level, OrdnanceOwner owner, BlockPos pos, BlockState state) {
        if (!canModifySingleBlock(level, owner, pos, state)) return false;
        if (state.getBlock() instanceof DoorBlock) {
            BlockPos otherPos = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState otherState = level.getBlockState(otherPos);
            if (otherState.is(state.getBlock()) && !canModifySingleBlock(level, owner, otherPos, otherState)) {
                return false;
            }
        }
        return true;
    }

    private static boolean canModifySingleBlock(
            ServerLevel level, OrdnanceOwner owner, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F) return false;
        Entity attacker = owner.resolve(level);
        if (owner.playerPlaced()) {
            // If a player placed/threw this ordnance and is now offline or in another dimension, refuse block edits
            // so Ark/protected zones cannot be bypassed via delayed detonation or chunk unload.
            if (!(attacker instanceof ServerPlayer sp)
                    || sp.level() != level
                    || sp.hasDisconnected()
                    || sp.server.getPlayerList().getPlayer(sp.getUUID()) != sp) {
                return false;
            }
            if (!level.mayInteract(sp, pos)) return false;
            if (CommonHooks.fireBlockBreak(level, sp.gameMode.getGameModeForPlayer(), sp, pos, state).isCanceled()) {
                return false;
            }
        } else if (owner.uuid() != null) {
            // Recorded non-player owner (e.g. Bandit NPC) removed or in another dimension before detonation.
            if (!(attacker instanceof LivingEntity living) || living.level() != level) {
                return false;
            }
            if (!CommonHooks.canEntityDestroy(level, pos, living)) {
                return false;
            }
        }
        // Check region/explosion guards (e.g. Ark hull/cabins) even for ownerless dispenser launches.
        BlockPos target = pos.immutable();
        Explosion explosion = new Explosion(
                level, null,
                target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5,
                1.0F, false, Explosion.BlockInteraction.DESTROY, new ArrayList<>(List.of(target)));
        NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, explosion, new ArrayList<>()));
        return explosion.getToBlow().contains(target);
    }

    /** Arms any adjacent placed charges within {@code radius} with a short 2-tick sympathetic fuse. */
    public static void armNearbyCharges(ServerLevel level, Vec3 center, double radius) {
        int r = Mth.ceil(radius);
        double rSq = radius * radius;
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (Vec3.atCenterOf(pos).distanceToSqr(center) > rSq) continue;
            if (level.getBlockEntity(pos) instanceof PlacedChargeBlockEntity charge) {
                charge.arm(2);
            } else if (level.getBlockEntity(pos) instanceof ClaymoreBlockEntity claymore) {
                claymore.triggerIn(2);
            }
        }
    }

    public static void spawnExplosionVfx(ServerLevel level, Vec3 center, double radius) {
        level.sendParticles(radius >= 5.0 ? ParticleTypes.EXPLOSION_EMITTER : ParticleTypes.EXPLOSION,
                center.x, center.y, center.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE,
                center.x, center.y + 0.3, center.z, 12, 0.6, 0.4, 0.6, 0.05);
        level.sendParticles(ParticleTypes.CRIT,
                center.x, center.y + 0.3, center.z, 18, 0.8, 0.6, 0.8, 0.25);
    }

    public static @Nullable Entity resolveOwner(ServerLevel level, @Nullable UUID ownerUuid) {
        return ownerUuid == null ? null : level.getEntity(ownerUuid);
    }
}
