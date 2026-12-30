package dev.apoc.mobs.entity;

import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.HitLocator;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The exposed belly and three moving spans per wing. The ray's own box is the trunk. */
public final class RayPart extends InfectedPiece<Ray> {
    public static final int LEFT = 1, RIGHT = -1, CORE = 0;
    private static final float[] LENGTH = {14F / 16, 12F / 16, 11F / 16};
    private final int side;

    private RayPart(Ray ray, int side) {
        super(ray);
        this.side = side;
    }

    public int side() {
        return side;
    }

    static RayPart[] make(Ray ray) {
        return new RayPart[] {new RayPart(ray, CORE),
                new RayPart(ray, LEFT), new RayPart(ray, LEFT), new RayPart(ray, LEFT),
                new RayPart(ray, RIGHT), new RayPart(ray, RIGHT), new RayPart(ray, RIGHT)};
    }

    /** Local coordinates are right, up and forward, about the middle of the body. */
    static Vec3 turn(Ray ray, Vec3 local) {
        return HitLocator.alongBody(ray.getYRot(), local.xRot(-ray.getXRot() * Mth.DEG_TO_RAD).zRot(-ray.bank()));
    }

    static void follow(Ray ray, RayPart[] parts) {
        Anatomy anatomy = Anatomies.of(ray.getType());
        parts[0].place(anatomy != null ? HitLocator.coreBox(ray, anatomy.core())
                : AABB.ofSize(ray.belly(new Vec3(0, -0.27, -0.0625)), 0.34, 0.34, 0.34));
        float phase = ray.phase(0);
        Vec3 centre = ray.position().add(0, 1.5, 0);
        Vec3 front = turn(ray, new Vec3(0, 0, 0.72));
        int index = 1;
        for (int side = LEFT; side >= RIGHT; side -= 2) {
            float roll = 0;
            Vec3 start = centre.add(turn(ray, new Vec3(-side * 0.375, 0, 0)));
            for (int i = 0; i < LENGTH.length; i++) {
                roll += Ray.fold(phase, i);
                Vec3 end = start.add(turn(ray, new Vec3(-side * LENGTH[i] * Mth.cos(roll), -LENGTH[i] * Mth.sin(roll), 0)));
                AABB box = new AABB(start, end).inflate(Math.abs(front.x), Math.abs(front.y) + 0.12, Math.abs(front.z));
                parts[index++].place(ray.lost(side) ? new AABB(start, start) : box);
                start = end;
            }
        }
    }

    private void place(AABB box) {
        setPos(box.getCenter());
        setOldPosAndRot();
        setBoundingBox(box);
    }

    @Override
    public boolean isPickable() {
        return getParent().isAlive() && (side == CORE || !getParent().lost(side));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!isPickable() || source.getDirectEntity() == null || source.is(DamageTypeTags.IS_EXPLOSION)) return false;
        return getParent().strike(this, source, amount);
    }
}
