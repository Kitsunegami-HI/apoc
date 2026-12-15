package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Fixed weapons on the ground that anyone mans, a player or a mob: heavy machine guns, grenade launchers, recoilless
 * rifles and mortars (the ark's anti-aircraft guns are not among them). Provided by apoc-facility, whose weapons they
 * are; apoc-mobs has bandits man them. A weapon's rounds are one store: what a mob fires, the next player to man it finds
 * gone. Without a provider there are none. On the server. Lib 1.19.0.
 */
public interface FixedWeaponQuery {
    /** How a weapon shoots. */
    enum Kind {
        /** Rounds straight along where it points, many a second. */
        MACHINE_GUN(false),
        /** Grenades that drop on their way: pointed above what it aims at (the provider works it out); they go off only past their safety. */
        GRENADE_LAUNCHER(false),
        /** One heavy round straight along where it points; its blast goes out behind too. */
        RECOILLESS_RIFLE(false),
        /** Shells sent high over, to land where it aims: it needs no sight of where. */
        MORTAR(true);

        /** Whether it fires over what is between (it needs no sight of where it aims). */
        public final boolean indirect;

        Kind(boolean indirect) {
            this.indirect = indirect;
        }
    }

    /**
     * One fixed weapon as it stands.
     *
     * @param pos      its block
     * @param kind     how it shoots
     * @param stand    where its gunner stands (feet)
     * @param sights   where it is aimed from: whether it sees a target is judged from here
     * @param facing   the way it faces, level and of length 1: the middle of its arc
     * @param arc      how far it turns either side of {@code facing}, in degrees
     * @param up       how far it tilts up, in degrees (direct fire only)
     * @param down     how far it tilts down, in degrees (direct fire only)
     * @param minRange how near, in blocks from {@code sights}, it is of use at all: a mortar's least range, a grenade's
     *                 safety; 0 for none
     * @param maxRange how far it reaches, in blocks from {@code sights}
     * @param ammo     rounds left in it
     * @param manned   whether someone mans it
     */
    record Weapon(BlockPos pos, Kind kind, Vec3 stand, Vec3 sights, Vec3 facing, float arc, float up, float down,
                  double minRange, double maxRange, int ammo, boolean manned) {
        /**
         * Whether it can be pointed to hit {@code at}: within its arc, its reach and (for direct fire) how far it tilts.
         * Not whether anything is in the way.
         */
        public boolean covers(Vec3 at) {
            Vec3 to = at.subtract(sights);
            double level = to.horizontalDistance(), distance = to.length();
            if (distance < minRange || distance > maxRange) return false;
            if (level > 1.0e-6) {
                double cos = (to.x * facing.x + to.z * facing.z) / level;
                if (Math.toDegrees(Math.acos(Mth.clamp(cos, -1, 1))) > arc) return false;
            }
            if (kind.indirect) return true;
            double pitch = -Math.toDegrees(Math.atan2(to.y, level)); // as entities pitch: below is positive
            return pitch >= -up && pitch <= down;
        }
    }

    /** The working weapons (not broken) within {@code radius} blocks of {@code around}. */
    List<Weapon> near(ServerLevel level, Vec3 around, double radius);

    /** The working weapon at {@code pos}, or null. */
    @Nullable Weapon at(ServerLevel level, BlockPos pos);

    /** The weapon {@code gunner} mans, or null. */
    @Nullable Weapon manning(LivingEntity gunner);

    /**
     * {@code gunner} takes the weapon at {@code pos}, if it works, nobody mans it, and {@code gunner} stands within two
     * blocks of where its gunner stands (and, a player, may: {@code PlayerActionEvent}). Whether it now mans it.
     */
    boolean man(LivingEntity gunner, BlockPos pos);

    /**
     * {@code gunner}'s weapon is pointed to hit {@code at}: straight at it for direct fire (a grenade launcher above it,
     * for the drop), a mortar high over to land on it. Kept within its arc and how far it tilts: false if it cannot be
     * pointed to hit {@code at}, and then points as near as it can. Whoever aims a mob works out its spread and moves
     * {@code at} by it; the weapon itself adds none.
     */
    boolean aim(LivingEntity gunner, Vec3 at);

    /** {@code gunner} holds its weapon's trigger, or lets go: while held it fires at its own rate, while it has rounds. */
    void trigger(LivingEntity gunner, boolean held);

    /** {@code gunner} leaves its weapon. */
    void leave(LivingEntity gunner);

    FixedWeaponQuery ABSENT = new FixedWeaponQuery() {
        @Override
        public List<Weapon> near(ServerLevel level, Vec3 around, double radius) {
            return List.of();
        }

        @Override
        public @Nullable Weapon at(ServerLevel level, BlockPos pos) {
            return null;
        }

        @Override
        public @Nullable Weapon manning(LivingEntity gunner) {
            return null;
        }

        @Override
        public boolean man(LivingEntity gunner, BlockPos pos) {
            return false;
        }

        @Override
        public boolean aim(LivingEntity gunner, Vec3 at) {
            return false;
        }

        @Override
        public void trigger(LivingEntity gunner, boolean held) {}

        @Override
        public void leave(LivingEntity gunner) {}
    };

    ServiceKey<FixedWeaponQuery> KEY = new ServiceKey<>(ApocLib.id("fixed_weapon_query"), FixedWeaponQuery.class, ABSENT);

    static FixedWeaponQuery get() {
        return ApocServices.get(KEY);
    }
}
