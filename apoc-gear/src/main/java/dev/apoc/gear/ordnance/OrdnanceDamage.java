package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.Vec3;

/** Damage type keys and directional {@link DamageSource} helpers for tactical ordnance. */
public final class OrdnanceDamage {
    public static final ResourceKey<DamageType> SHRAPNEL_BLAST = key("shrapnel_blast");
    public static final ResourceKey<DamageType> HIGH_EXPLOSIVE = key("high_explosive");
    public static final ResourceKey<DamageType> BREACH_BLAST = key("breach_blast");
    public static final ResourceKey<DamageType> MOLOTOV_FIRE = key("molotov_fire");
    public static final ResourceKey<DamageType> THERMITE_FIRE = key("thermite_fire");
    public static final ResourceKey<DamageType> GRENADE_THUD = key("grenade_thud");
    public static final ResourceKey<DamageType> RUBBER_PELLET = key("rubber_pellet");
    public static final ResourceKey<DamageType> TEAR_GAS = key("tear_gas");

    private OrdnanceDamage() {}

    private static ResourceKey<DamageType> key(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ApocGear.id(path));
    }

    /**
     * Directional damage source carrying an ephemeral vector {@link Marker} at {@code origin} so downstream medical
     * wound localization knows which body part faced the blast or projectile.
     */
    public static DamageSource directional(
            ServerLevel level, ResourceKey<DamageType> type, @Nullable Entity attacker, Vec3 origin, Vec3 dir) {
        Vec3 norm = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : new Vec3(0.0, 1.0, 0.0);
        Marker marker = new Marker(EntityType.MARKER, level);
        marker.setPos(origin.subtract(norm.scale(0.5)));
        marker.setDeltaMovement(norm.scale(3.0));
        return new DamageSource(
                level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                marker, attacker);
    }

    /** Non-directional area hazard damage source (fire pools, thermite burn). */
    public static DamageSource hazard(ServerLevel level, ResourceKey<DamageType> type, @Nullable Entity attacker) {
        return new DamageSource(
                level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                attacker);
    }
}
