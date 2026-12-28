package dev.apoc.mobs.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Several short boxes follow one curved limb. All its pieces hit the same pool of health. */
public final class TendrilPart extends InfectedPiece<WreckMimic> {
    static final int SEGMENTS = 4;
    static final int TOTAL = SEGMENTS * TendrilPose.COUNT;
    private final int index;

    TendrilPart(WreckMimic car, int index) {
        super(car);
        this.index = index;
    }

    public int index() {
        return index;
    }

    static void follow(WreckMimic car, TendrilPart[] parts) {
        TendrilPose pose = TendrilPose.of(car, 0);
        float turn = (180 - car.getYRot()) * (float) (Math.PI / 180);
        Vector3f point = new Vector3f();
        for (int i = 0; i < TendrilPose.COUNT; i++) {
            if (car.gone(i)) continue;
            TendrilPose.Curve curve = pose.curve(i);
            // The first sixth is inside the shell. Include the middle of each arc as well as both ends.
            Vec3 start = null;
            AABB box = null;
            for (int j = 0; j <= SEGMENTS * 2; j++) {
                float t = (1 + 5F * j / (SEGMENTS * 2)) / 6;
                curve.point(t, point);
                point.rotateY(turn);
                Vec3 at = car.position().add(point.x, point.y, point.z);
                if (j > 0) box = box.minmax(new AABB(at, at));
                if (j % 2 != 0) continue;
                if (start != null) {
                    TendrilPart part = parts[i * SEGMENTS + j / 2 - 1];
                    part.setPos(start.lerp(at, 0.5));
                    part.setOldPosAndRot();
                    part.setBoundingBox(box.inflate(Math.max(0.06F, curve.radius(t - 0.1F))));
                }
                start = at;
                box = new AABB(at, at);
            }
        }
    }

    @Override
    public boolean isPickable() {
        WreckMimic car = getParent();
        return car.isAlive() && !car.parked() && !car.gone(index);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return getParent().strike(this, source, amount);
    }
}
