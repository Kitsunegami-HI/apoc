package dev.apoc.mobs.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A piece of the chain on an {@link Anchor}, for what is aimed at it to strike. */
public final class ChainPart extends InfectedPiece<Anchor> {
    private static final double EDGE = 0.5;

    private boolean there;

    ChainPart(Anchor of) {
        super(of);
    }

    /** Puts it at {@code at}, or nowhere if the chain is not so long now. */
    void follow(Vec3 at, boolean there) {
        this.there = there;
        setPos(at);
        setOldPosAndRot();
        double edge = there ? EDGE : 0;
        setBoundingBox(AABB.ofSize(at, edge, edge, edge));
    }

    @Override
    public boolean isPickable() {
        return there && !getParent().isRemoved();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return getParent().strikeChain(source, amount);
    }
}
