package dev.apoc.gear.ordnance;

import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.Envelope;
import dev.apoc.fx.FlashBursts;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenFlash;
import dev.apoc.fx.ScreenFx;
import dev.apoc.fx.ScreenStun;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.FilterItem;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.FireEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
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
 * stinger rubber-pellet knockback, gas-mask filter mitigation, block breaking (one explosion event per blast), and noise
 * alerts.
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

    /** {@code #apoc_gear:gas_suits}: suits that let no gas in, the four pieces worn together ({@link #wearsGasSuit}); apoc-medical's hazmat suit is one. */
    public static final TagKey<Item> GAS_SUITS = TagKey.create(Registries.ITEM, ApocGear.id("gas_suits"));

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

    /** White phosphorus burst: incandescent flash, burning splash, glass shatter, and persistent burning smoke cloud. */
    public static void detonateWhitePhosphorus(
            ServerLevel level, OrdnanceOwner owner, Vec3 center, OrdnanceSpec spec) {
        Entity attacker = owner.resolve(level);
        FlashBursts.emit(level, center, 8.0F, 0.85F, 5);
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
            target.hurt(OrdnanceDamage.hazard(level, OrdnanceDamage.THERMITE_FIRE, attacker),
                    (float) (spec.maxDamage * falloff));
            target.igniteForSeconds(6);
        }
        shatterGlass(level, owner, center, spec.glassRadius);
        HazardZoneEntity wp = HazardZoneEntity.whitePhosphorus(
                level, center.subtract(0.0, 0.15, 0.0), attacker, 5.0, spec.cloudDurationTicks());
        level.addFreshEntity(wp);

        level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.FIREWORK, center.x, center.y + 0.35, center.z, 40, 1.4, 0.9, 1.4, 0.25);
        level.sendParticles(ParticleTypes.LAVA, center.x, center.y + 0.25, center.z, 16, 1.1, 0.5, 1.1, 0.15);
        level.sendParticles(ParticleTypes.FLAME, center.x, center.y + 0.2, center.z, 24, 1.2, 0.6, 1.2, 0.12);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, center.x, center.y + 0.4, center.z, 14, 0.9, 0.6, 0.9, 0.06);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.BLOCKS, 2.2F, 1.15F);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.FIRECHARGE_USE,
                SoundSource.BLOCKS, 1.6F, 0.85F);
        NoiseEvent.post(level, center, spec.noiseLoudness, spec.noiseKind, attacker);
        FireEvent.post(level, center, 5.0, 3.0, attacker);
        AreaStrikeEvent.post(level, center, (float) radius, spec.maxDamage, spec.noiseKind, attacker);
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
     * Acoustic concussion profile for one victim of a flashbang/stun grenade. Unlike {@link #computeFlashHoldTicks},
     * concussion depends only on distance and unobstructed line-of-sight — turning away or wearing eye gear does NOT
     * diminish the shockwave.
     */
    public record StunHit(float strength, int holdTicks, int fadeTicks) {
        public static final StunHit NONE = new StunHit(0.0F, 0, 0);

        public boolean active() {
            return strength > 0.0F;
        }
    }

    /**
     * Computes orientation-independent acoustic concussion for {@code viewer} against a stun/flashbang detonation at
     * {@code flashAt} ({@link StunHit#NONE} if wall-blocked or outside {@code spec.radius}).
     */
    public static StunHit computeStun(LivingEntity viewer, Vec3 flashAt, OrdnanceSpec spec, float scale) {
        Vec3 eyes = viewer.getEyePosition();
        double distSq = eyes.distanceToSqr(flashAt);
        if (distSq > spec.radius * spec.radius) return StunHit.NONE;
        if (viewer.level().clip(new ClipContext(
                flashAt, eyes, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, viewer))
                .getType() != HitResult.Type.MISS) {
            return StunHit.NONE;
        }
        double dist = Math.sqrt(distSq);
        float distFactor = Mth.clamp(1.15F - (float) (dist / spec.radius) * 0.78F, 0.32F, 1.0F);
        return switch (spec) {
            case ZARYA3_FLASHBANG -> new StunHit(
                    Mth.clamp(1.00F * distFactor * scale, 0.35F, 1.00F),
                    Math.max(8, Math.round(46.0F * distFactor * scale)),
                    Math.max(24, Math.round(74.0F * distFactor * scale)));
            case M84_FLASHBANG -> new StunHit(
                    Mth.clamp(0.90F * distFactor * scale, 0.30F, 0.92F),
                    Math.max(6, Math.round(36.0F * distFactor * scale)),
                    Math.max(20, Math.round(60.0F * distFactor * scale)));
            case NINE_BANG -> new StunHit(
                    Mth.clamp(0.52F * distFactor, 0.20F, 0.52F),
                    Math.max(4, Math.round(14.0F * distFactor)),
                    Math.max(16, Math.round(34.0F * distFactor)));
            default -> StunHit.NONE;
        };
    }

    /**
     * Triggers one flashbang/stun pulse: world-space whitish area illumination burst (0.2–0.3 s recovery),
     * orientation-dependent flash blindness (strictly prioritized while blinded) plus orientation-independent
     * concussion post-processing for players with line-of-sight, and vanilla blindness + slow for mobs/bandits.
     */
    public static void detonateFlashbang(
            ServerLevel level, @Nullable Entity owner, @Nullable Entity clipEntity,
            Vec3 flashAt, OrdnanceSpec spec, float scale) {
        float burstRadius = switch (spec) {
            case ZARYA3_FLASHBANG -> 13.0F;
            case M84_FLASHBANG -> 11.0F;
            default -> 9.0F;
        };
        float burstIntensity = switch (spec) {
            case ZARYA3_FLASHBANG -> 1.30F;
            case M84_FLASHBANG -> 1.15F;
            default -> 0.90F;
        };
        int burstTicks = switch (spec) {
            case ZARYA3_FLASHBANG -> 6;
            case M84_FLASHBANG -> 5;
            default -> 4;
        };
        FlashBursts.emit(level, flashAt, burstRadius, burstIntensity, burstTicks);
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
                    // Turned away (dot <= -0.25) within 4.5m gets only a weak indirect flash (< IMPACT_THRESHOLD).
                    float strength = dot > 0.40 ? 1.0F : (dot > -0.25 ? 0.85F : 0.35F);
                    int baseFade = dot > 0.40 ? 55 : (dot > -0.25 ? 35 : 18);
                    int fade = Math.max(18, Math.round(baseFade * eyeProtectionFactor(sp) * scale));
                    ScreenFx.flash(sp, ScreenFlash.of(CameraPoint.world(flashAt), strength, hold, fade));
                }
                StunHit stun = computeStun(sp, flashAt, spec, scale);
                if (stun.active()) {
                    ScreenFx.stun(sp, ScreenStun.of(stun.strength(), stun.holdTicks(), stun.fadeTicks()));
                }
                sp.playNotifySound(SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.65F, 1.85F);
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

    /**
     * Whether {@code target} wears a whole {@code #apoc_gear:gas_suits}, a piece on each of head, chest, legs and feet. One
     * piece missing or worn through, and the gas gets in; a piece at its last point of durability is worn through, as the
     * hazmat suit, which does not break, stays.
     */
    public static boolean wearsGasSuit(LivingEntity target) {
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            ItemStack piece = target.getItemBySlot(slot);
            if (!piece.is(GAS_SUITS) || piece.isDamageableItem() && piece.getDamageValue() >= piece.getMaxDamage() - 1) return false;
        }
        return true;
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
        destroyBlocks(level, owner, center, breakablesWithin(level, center, radius));
    }

    /** Shatters fragile glass blocks and glass panes within {@code radius}. */
    public static void shatterGlass(ServerLevel level, OrdnanceOwner owner, Vec3 center, double radius) {
        destroyBlocks(level, owner, center, glassWithin(level, center, radius));
    }

    /** {@code #apoc:breakable} obstacles and glass whose centres lie within {@code radius} of {@code center}. */
    public static List<BlockPos> breakablesWithin(ServerLevel level, Vec3 center, double radius) {
        return within(level, center, radius, state -> state.is(ApocTags.Blocks.BREAKABLE) || isGlass(state));
    }

    /** Glass blocks and panes whose centres lie within {@code radius} of {@code center}. */
    public static List<BlockPos> glassWithin(ServerLevel level, Vec3 center, double radius) {
        return within(level, center, radius, OrdnanceBlast::isGlass);
    }

    public static boolean isGlass(BlockState state) {
        return state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES);
    }

    private static List<BlockPos> within(ServerLevel level, Vec3 center, double radius, Predicate<BlockState> wanted) {
        List<BlockPos> out = new ArrayList<>();
        if (radius <= 0.0) return out;
        int r = Mth.ceil(radius);
        double rSq = radius * radius;
        BlockPos origin = BlockPos.containing(center);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
            if (Vec3.atCenterOf(pos).distanceToSqr(center) > rSq) continue;
            if (wanted.test(level.getBlockState(pos))) out.add(pos.immutable());
        }
        return out;
    }

    /**
     * An explosion that is never set off, only asked: block explosion resistance can depend on the explosion (NeoForge),
     * so charges measure what they would break against one centred where they sit.
     */
    public static Explosion probe(ServerLevel level, Vec3 center) {
        return new Explosion(level, null, center.x, center.y, center.z, 1.0F, false, Explosion.BlockInteraction.DESTROY);
    }

    /** Whether a blast that breaks up to {@code maxResistance} breaks the block at {@code pos}: not air, not unbreakable. */
    public static boolean yields(ServerLevel level, BlockPos pos, float maxResistance, Explosion probe) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F) return false;
        return state.getExplosionResistance(level, pos, probe) <= maxResistance;
    }

    /**
     * Breaks {@code candidates} for a blast at {@code center} the way every ordnance item breaks blocks, as one explosion.
     *
     * <p>First whoever set it off is asked about each block: a player owner must be online in this level and allowed to
     * break it ({@code mayInteract} and the break event); a recorded non-player owner must still be in this level and
     * allowed ({@code canEntityDestroy}); a blast with no owner (a dispenser) asks no one. Then one
     * {@link ExplosionEvent.Detonate} is posted with what is left, so protection (the ark's hull, cabins) and anything
     * else that watches explosions sees one blast. A door goes whole or not at all, before and after the event. What is
     * still listed is destroyed without drops, but for blocks that hold things (chests, shulker boxes), which drop as
     * they are.
     *
     * <p>The explosion has no source entity: the ordnance posts its own {@code NoiseEvent}, and a source would have
     * explosion noise added on top.
     *
     * @return the positions destroyed
     */
    public static List<BlockPos> destroyBlocks(
            ServerLevel level, OrdnanceOwner owner, Vec3 center, Collection<BlockPos> candidates) {
        if (candidates.isEmpty()) return List.of();
        Entity actor = owner.resolve(level);
        if (!ownerPresent(level, owner, actor)) return List.of();

        Set<BlockPos> wanted = new LinkedHashSet<>();
        for (BlockPos candidate : candidates) {
            BlockPos pos = candidate.immutable();
            wanted.add(pos);
            BlockPos partner = doorPartner(level, pos);
            if (partner != null) wanted.add(partner);
        }
        List<BlockPos> allowed = new ArrayList<>();
        for (BlockPos pos : wanted) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F) continue;
            if (ownerAllows(level, owner, actor, pos, state)) allowed.add(pos);
        }
        keepDoorsWhole(level, allowed);
        if (allowed.isEmpty()) return List.of();

        double reach = 1.0;
        for (BlockPos pos : allowed) reach = Math.max(reach, Math.sqrt(Vec3.atCenterOf(pos).distanceToSqr(center)) + 0.5);
        Explosion explosion = new Explosion(level, null, center.x, center.y, center.z, (float) reach, false,
                Explosion.BlockInteraction.DESTROY, allowed);
        NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, explosion, new ArrayList<>()));

        List<BlockPos> blown = new ArrayList<>(new LinkedHashSet<>(explosion.getToBlow().stream().map(BlockPos::immutable).toList()));
        keepDoorsWhole(level, blown);
        // All of it goes first, with no shape updates, so nothing listed breaks off (and drops) because something under or
        // beside it went first (a door whose floor is blown); then the neighbours are told, so what hung on the blown
        // blocks and was not blown itself comes off as it would.
        List<BlockPos> destroyed = new ArrayList<>();
        List<BlockState> was = new ArrayList<>();
        for (BlockPos pos : blown) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F) continue;
            // A block that holds things (a chest, a shulker box) drops as it is, its things with it or inside it;
            // the rest is blown to nothing.
            boolean holds = level.getBlockEntity(pos) instanceof net.minecraft.world.Container;
            if (level.destroyBlock(pos, holds, actor, 0)) {
                destroyed.add(pos);
                was.add(state);
            }
        }
        for (int i = 0; i < destroyed.size(); i++) {
            BlockPos pos = destroyed.get(i);
            BlockState now = level.getBlockState(pos);
            was.get(i).updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
            now.updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
            now.updateIndirectNeighbourShapes(level, pos, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
        }
        return destroyed;
    }

    /** A player owner online in this level, a recorded non-player owner still in it, or no owner at all. */
    private static boolean ownerPresent(ServerLevel level, OrdnanceOwner owner, @Nullable Entity actor) {
        if (owner.playerPlaced()) {
            // A player who set it off and is now offline or in another dimension breaks nothing, so a delayed
            // detonation or a chunk unload never gets round the ark or other protected zones.
            return actor instanceof ServerPlayer sp
                    && sp.level() == level
                    && !sp.hasDisconnected()
                    && sp.server.getPlayerList().getPlayer(sp.getUUID()) == sp;
        }
        if (owner.uuid() != null) {
            // Recorded non-player owner (e.g. a bandit) removed or in another dimension before detonation.
            return actor instanceof LivingEntity living && living.level() == level;
        }
        return true;
    }

    private static boolean ownerAllows(
            ServerLevel level, OrdnanceOwner owner, @Nullable Entity actor, BlockPos pos, BlockState state) {
        if (owner.playerPlaced() && actor instanceof ServerPlayer sp) {
            if (!level.mayInteract(sp, pos)) return false;
            return !CommonHooks.fireBlockBreak(level, sp.gameMode.getGameModeForPlayer(), sp, pos, state).isCanceled();
        }
        if (owner.uuid() != null && actor instanceof LivingEntity living) {
            return CommonHooks.canEntityDestroy(level, pos, living);
        }
        return owner.uuid() == null;
    }

    /** Drops each door half whose other half is standing but not listed. */
    private static void keepDoorsWhole(ServerLevel level, List<BlockPos> positions) {
        Set<BlockPos> listed = new HashSet<>(positions);
        positions.removeIf(pos -> {
            BlockPos partner = doorPartner(level, pos);
            return partner != null && !listed.contains(partner);
        });
    }

    /** The other half of the door at {@code pos}, if a door stands there whole. */
    private static @Nullable BlockPos doorPartner(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock)) return null;
        DoubleBlockHalf half = state.getValue(DoorBlock.HALF);
        BlockPos other = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        BlockState otherState = level.getBlockState(other);
        return otherState.is(state.getBlock()) && otherState.getValue(DoorBlock.HALF) != half ? other : null;
    }

    /** Arms any adjacent placed charges and mines within {@code radius} with a short sympathetic fuse. */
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
            } else if (level.getBlockEntity(pos) instanceof PressureMineBlockEntity mine) {
                mine.triggerIn(2);
            } else if (level.getBlockEntity(pos) instanceof BouncingBettyBlockEntity betty) {
                betty.triggerLeap();
            } else if (level.getBlockEntity(pos) instanceof SlamMineBlockEntity slam) {
                slam.triggerIn(2);
            } else if (level.getBlockEntity(pos) instanceof IedChargeBlockEntity ied) {
                ied.triggerIn(2);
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
