package dev.apoc.mobs.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;

/** The lamp of a {@link Lurer}, for what is aimed at it to strike: it is over the body and before it, out of its box. */
public final class LampPart extends InfectedPiece<Lurer> {
    private static final double EDGE = 0.6;

    LampPart(Lurer of) {
        super(of);
    }

    /** Puts it where the lamp is now. */
    void follow() {
        setPos(getParent().lampAt());
        setOldPosAndRot();
        setBoundingBox(AABB.ofSize(position(), EDGE, EDGE, EDGE));
    }

    @Override
    public boolean isPickable() {
        return getParent().isAlive() && getParent().lamp() != Lurer.BROKEN;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return getParent().struckInTheLamp(source, amount);
    }
}
