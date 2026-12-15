package dev.apoc.gear.ordnance;

import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.tag.ApocTags;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;

/**
 * Shared ordnance blast resolution: cover-occluded entity damage, glass shattering, optional {@code #apoc:breakable}
 * obstacle destruction (C4/Thermite), sympathetic charge detonation, noise alerts, and horde thinning.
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

    /** Checks destructibility and block-modification hooks before an ordnance effect removes a block. */
    public static boolean canModifyBlock(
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
            return !CommonHooks.fireBlockBreak(level, sp.gameMode.getGameModeForPlayer(), sp, pos, state).isCanceled();
        }
        if (attacker instanceof LivingEntity living && !CommonHooks.canEntityDestroy(level, pos, living)) {
            return false;
        }
        return true;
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
