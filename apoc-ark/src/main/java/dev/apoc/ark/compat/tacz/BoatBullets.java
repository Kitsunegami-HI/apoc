package dev.apoc.ark.compat.tacz;

import com.mojang.logging.LogUtils;
import com.tacz.guns.entity.EntityKineticBullet;
import java.lang.reflect.Method;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Let the bullet itself strike the wall, so that a rocket bursts there too. */
public final class BoatBullets {
    private static final Method HIT = find();

    private BoatBullets() {}

    private static @Nullable Method find() {
        try {
            Method hit = EntityKineticBullet.class.getDeclaredMethod("onHitBlock", BlockHitResult.class, Vec3.class, Vec3.class);
            return hit.trySetAccessible() ? hit : null;
        } catch (ReflectiveOperationException | SecurityException e) {
            LogUtils.getLogger().warn("Cannot call the bullet's onHitBlock", e);
            return null;
        }
    }

    public static boolean bullet(Projectile shot) {
        return shot instanceof EntityKineticBullet;
    }

    public static float hit(Projectile shot, Vec3 at, Vec3 start, Vec3 end) {
        float damage = ((EntityKineticBullet) shot).getDamage(at);
        if (HIT != null) {
            Vec3 back = start.subtract(end);
            BlockHitResult hit = new BlockHitResult(at, Direction.getNearest(back.x, back.y, back.z), BlockPos.containing(at), false);
            try {
                HIT.invoke(shot, hit, start, end);
            } catch (ReflectiveOperationException e) {
                LogUtils.getLogger().warn("Bullet could not strike the boat", e);
            }
        }
        return damage;
    }
}
