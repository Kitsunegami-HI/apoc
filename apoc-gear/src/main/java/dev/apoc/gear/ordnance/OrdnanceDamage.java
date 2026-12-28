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
    public static final ResourceKey<DamageType> BEAR_TRAP = key("bear_trap");
    public static final ResourceKey<DamageType> RAZOR_WIRE = key("razor_wire");

    private OrdnanceDamage() {}

    private static ResourceKey<DamageType> key(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ApocGear.id(path));
    }

    /**
     * Directional damage source carrying an ephemeral vector {@link Marker} plus explicit {@code origin} so both
     * downstream per-part blast raycasts and vanilla shield blocking evaluate from the true in-air blast centre.
     */
    public static DamageSource directional(
            ServerLevel level, ResourceKey<DamageType> type, @Nullable Entity attacker, Vec3 origin, Vec3 dir) {
        Vec3 norm = dir.lengthSqr() > 1.0e-6 ? dir.normalize() : new Vec3(0.0, 1.0, 0.0);
        Marker marker = new Marker(EntityType.MARKER, level);
        marker.setPos(origin.subtract(norm.scale(0.5)));
        marker.setDeltaMovement(norm.scale(3.0));
        return new DamageSource(
                level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                marker, attacker, origin);
    }

    /** Non-directional area hazard damage source (fire pools, thermite burn). */
    public static DamageSource hazard(ServerLevel level, ResourceKey<DamageType> type, @Nullable Entity attacker) {
        return new DamageSource(
                level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type),
                attacker);
    }
}
