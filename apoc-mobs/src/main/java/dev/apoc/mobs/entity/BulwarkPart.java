package dev.apoc.mobs.entity;

import dev.apoc.mobs.anatomy.HitLocator;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The plates stand proud of the knees so an arrow from ahead reaches them first. */
public final class BulwarkPart extends InfectedPiece<Bulwark> {
    public enum Place { WALL, LEFT, RIGHT, HEAD }

    public final Place place;

    BulwarkPart(Bulwark mob, Place place) {
        super(mob);
        this.place = place;
    }

    void follow() {
        Bulwark mob = getParent();
        boolean down = mob.kneeling(), crawl = mob.crawling();
        Vec3 centre = switch (place) {
            case WALL -> new Vec3(0, 1.85, 1.32);
            case LEFT, RIGHT -> new Vec3(place == Place.LEFT ? -0.33 : 0.33, 1.23, down ? 0.8 : 0.12);
            case HEAD -> crawl ? new Vec3(0, 1.1, 1.75) : down ? new Vec3(0, 2.05, 1.45)
                    : mob.guarding() ? new Vec3(0, 3.55, 0.94) : new Vec3(0, 3.75, 0.7);
        };
        setPos(mob.position().add(HitLocator.alongBody(mob.getYRot(), centre)));
        setOldPosAndRot();
        if (!isPickable()) {
            setBoundingBox(new AABB(position(), position()));
        } else if (place == Place.WALL) {
            Vec3 across = HitLocator.alongBody(mob.getYRot(), new Vec3(0.91, 0, 0));
            setBoundingBox(new AABB(position().add(across), position().subtract(across)).inflate(0.16, 1.1, 0.16));
        } else {
            setBoundingBox(AABB.ofSize(position(), 0.64, 0.62, 0.72));
        }
    }

    @Override
    public boolean isPickable() {
        Bulwark mob = getParent();
        return mob.isAlive() && switch (place) {
            case WALL -> mob.guarding();
            case LEFT -> !mob.broken(true);
            case RIGHT -> !mob.broken(false);
            case HEAD -> true;
        };
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return getParent().strike(place, source, amount);
    }
}
