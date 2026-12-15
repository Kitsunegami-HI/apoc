package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class FixedWeaponQueryTest {
    /** A gun facing north (-z), turning 60 either side, tilting 20 up and 30 down, reaching 4 to 50 blocks. */
    private static FixedWeaponQuery.Weapon gun(FixedWeaponQuery.Kind kind) {
        return new FixedWeaponQuery.Weapon(BlockPos.ZERO, kind, new Vec3(0.5, 0, 1.5), new Vec3(0.5, 1.2, 0.5),
                new Vec3(0, 0, -1), 60, 20, 30, 4, 50, 100, false);
    }

    @Test
    void coversItsArcReachAndTilt() {
        FixedWeaponQuery.Weapon mg = gun(FixedWeaponQuery.Kind.MACHINE_GUN);
        assertTrue(mg.covers(new Vec3(0.5, 1.2, -20)), "straight ahead");
        assertTrue(mg.covers(new Vec3(10, 1.2, -20)), "within the arc");
        assertFalse(mg.covers(new Vec3(30, 1.2, -5)), "past the arc");
        assertFalse(mg.covers(new Vec3(0.5, 1.2, 20)), "behind it");
        assertFalse(mg.covers(new Vec3(0.5, 1.2, -1.5)), "nearer than it is of use");
        assertFalse(mg.covers(new Vec3(0.5, 1.2, -60)), "beyond its reach");
        assertTrue(mg.covers(new Vec3(0.5, 5, -20)), "a little up");
        assertFalse(mg.covers(new Vec3(0.5, 15, -10)), "too steep up");
        assertTrue(mg.covers(new Vec3(0.5, -4, -10)), "a little down");
        assertFalse(mg.covers(new Vec3(0.5, -10, -8)), "too steep down");
        assertTrue(gun(FixedWeaponQuery.Kind.MORTAR).covers(new Vec3(0.5, 15, -10)), "a mortar fires over at any height");
    }

    @Test
    void absentHasNone() {
        FixedWeaponQuery none = FixedWeaponQuery.ABSENT;
        assertNull(none.manning(null));
        assertFalse(none.man(null, BlockPos.ZERO));
        assertFalse(none.aim(null, Vec3.ZERO));
    }
}
