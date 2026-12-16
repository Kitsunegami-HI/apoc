package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.FixedWeaponQuery;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A stand-in for apoc-facility's fixed weapons (none is on this server): weapons where a test puts them, manned by whom
 * it lets, firing a round every {@link Gun#every} ticks while the trigger is held, each round noted where it was aimed.
 * The gunner is not seated: it stays where it stood. As on apoc-facility's seats, a gunner that is not a player looks
 * where it has the weapon pointed, kept to its arc: a bandit sees only what is in front of it, and nothing else turns it
 * to whom it fires at. {@link #tick} must be called each tick.
 */
final class StubWeapons implements FixedWeaponQuery {
    static final class Gun {
        final BlockPos pos;
        final Kind kind;
        final Vec3 stand, sights, facing;
        final float arc;
        final double min, max;
        int ammo;
        int every = 2;
        @Nullable LivingEntity gunner;
        @Nullable Vec3 aimedAt;
        boolean trigger;
        long next;
        final List<Vec3> shots = new ArrayList<>();
        /** When each round went (game time). */
        final List<Long> shotAt = new ArrayList<>();

        Gun(BlockPos pos, Kind kind, Vec3 stand, Vec3 sights, Vec3 facing, float arc, double min, double max, int ammo) {
            this.pos = pos;
            this.kind = kind;
            this.stand = stand;
            this.sights = sights;
            this.facing = facing;
            this.arc = arc;
            this.min = min;
            this.max = max;
            this.ammo = ammo;
        }

        Weapon view() {
            return new Weapon(pos, kind, stand, sights, facing, arc, 25, 35, min, max, ammo, gunner != null);
        }
    }

    final List<Gun> guns = new ArrayList<>();

    /** A weapon at {@code pos} facing {@code facing} (level): its gunner stands one block behind it, its sights above it. */
    Gun add(BlockPos pos, Kind kind, Vec3 facing, double min, double max, int ammo) {
        Vec3 centre = Vec3.atBottomCenterOf(pos);
        Gun g = new Gun(pos.immutable(), kind, centre.subtract(facing), centre.add(0, 1.4, 0), facing, 60, min, max, ammo);
        guns.add(g);
        return g;
    }

    @Override
    public List<Weapon> near(ServerLevel level, Vec3 around, double radius) {
        List<Weapon> out = new ArrayList<>();
        for (Gun g : guns) if (Vec3.atCenterOf(g.pos).distanceTo(around) <= radius) out.add(g.view());
        return out;
    }

    @Override
    public @Nullable Weapon at(ServerLevel level, BlockPos pos) {
        Gun g = gun(pos);
        return g == null ? null : g.view();
    }

    @Override
    public @Nullable Weapon manning(LivingEntity gunner) {
        for (Gun g : guns) if (g.gunner == gunner) return g.view();
        return null;
    }

    @Override
    public boolean man(LivingEntity gunner, BlockPos pos) {
        Gun g = gun(pos);
        if (g == null || g.gunner != null || manning(gunner) != null || gunner.position().distanceTo(g.stand) > 2) return false;
        g.gunner = gunner;
        return true;
    }

    @Override
    public boolean aim(LivingEntity gunner, Vec3 at) {
        Gun g = of(gunner);
        if (g == null) return false;
        g.aimedAt = at;
        turn(gunner, g, at);
        return g.view().covers(at);
    }

    /** As apoc-facility's {@code GunSeat} and {@code EmplacementSeat} turn a gunner that is not a player. */
    private static void turn(LivingEntity gunner, Gun g, Vec3 at) {
        Vec3 to = at.subtract(g.sights);
        if (gunner instanceof Player || to.horizontalDistanceSqr() < 1.0e-12) return;
        float facing = (float) (Mth.atan2(-g.facing.x, g.facing.z) * Mth.RAD_TO_DEG);
        float yaw = facing + Mth.clamp(Mth.wrapDegrees((float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG) - facing), -g.arc, g.arc);
        gunner.setYRot(yaw);
        gunner.setYHeadRot(yaw);
        gunner.setYBodyRot(yaw);
        gunner.setXRot((float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    @Override
    public void trigger(LivingEntity gunner, boolean held) {
        Gun g = of(gunner);
        if (g != null) g.trigger = held;
    }

    @Override
    public void leave(LivingEntity gunner) {
        Gun g = of(gunner);
        if (g == null) return;
        g.gunner = null;
        g.trigger = false;
    }

    /** Each tick: what is held fires. */
    void tick(long now) {
        for (Gun g : guns) {
            if (g.gunner != null && !g.gunner.isAlive()) g.gunner = null;
            if (g.gunner == null || !g.trigger || g.ammo <= 0 || now < g.next || g.aimedAt == null) continue;
            g.ammo--;
            g.shots.add(g.aimedAt);
            g.shotAt.add(now);
            g.next = now + g.every;
            if (g.ammo <= 0) g.trigger = false;
        }
    }

    private @Nullable Gun gun(BlockPos pos) {
        for (Gun g : guns) if (g.pos.equals(pos)) return g;
        return null;
    }

    private @Nullable Gun of(LivingEntity gunner) {
        for (Gun g : guns) if (g.gunner == gunner) return g;
        return null;
    }
}
