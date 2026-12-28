package dev.apoc.mobs.client;

import static dev.apoc.mobs.client.InfectedAnimations.linearV;
import static dev.apoc.mobs.client.InfectedAnimations.rot;
import static dev.apoc.mobs.client.InfectedAnimations.smooth;
import static dev.apoc.mobs.client.InfectedAnimations.smoothV;

import dev.apoc.mobs.entity.Floater;
import dev.apoc.mobs.entity.Hauler;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.Lurer;
import javax.annotation.Nullable;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** How the special ones of the water hang, stand and throw ({@link InfectedAnimations} has the others'), and what of their growths moves or is gone. */
final class WaterAnimations {
    private WaterAnimations() {}

    /** An animation, and how far into it one is, in milliseconds. */
    record Now(AnimationDefinition animation, long millis) {}

    /** Face down at the top of the water, the head, the arms and the legs hanging. */
    static final AnimationDefinition FLOAT = AnimationDefinition.Builder.withLength(5.0F).looping()
            .addAnimation("body", rot(smoothV(0, 0, -3, 0), smoothV(2.5F, 0, 3, 0), smoothV(5, 0, -3, 0)))
            .addAnimation("head", rot(smoothV(0, 48, 0, 6), smoothV(2.5F, 44, 0, -3), smoothV(5, 48, 0, 6)))
            .addAnimation("right_arm", rot(smoothV(0, -84, 0, 24), smoothV(2.5F, -76, 0, 18), smoothV(5, -84, 0, 24)))
            .addAnimation("left_arm", rot(smoothV(0, -70, 0, -30), smoothV(2.5F, -80, 0, -22), smoothV(5, -70, 0, -30)))
            .addAnimation("right_leg", rot(smoothV(0, -50, 0, 6), smoothV(2.5F, -58, 0, 4), smoothV(5, -50, 0, 6)))
            .addAnimation("left_leg", rot(smoothV(0, -66, 0, -8), smoothV(2.5F, -58, 0, -5), smoothV(5, -66, 0, -8)))
            .build();

    /** Face down on land, flat. */
    static final AnimationDefinition SPRAWL = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("head", rot(smoothV(0, 0, 38, 0), smoothV(1, 0, 38, 0)))
            .addAnimation("right_arm", rot(smoothV(0, -20, 0, 62), smoothV(1, -20, 0, 62)))
            .addAnimation("left_arm", rot(smoothV(0, -12, 0, -34), smoothV(1, -12, 0, -34)))
            .addAnimation("right_leg", rot(smoothV(0, -14, 0, 9), smoothV(1, -14, 0, 9)))
            .addAnimation("left_leg", rot(smoothV(0, -14, 0, -5), smoothV(1, -14, 0, -5)))
            .build();

    /** Upright under the top, the arms lifted a little from its sides. The body hardly stirs: the lamp is a buoy's to look at. */
    static final AnimationDefinition HANG = AnimationDefinition.Builder.withLength(6.0F).looping()
            .addAnimation("body", rot(smooth(0, 4), smooth(3, 4), smooth(6, 4)))
            .addAnimation("head", rot(smooth(0, -8), smooth(3, -4), smooth(6, -8)))
            .addAnimation("right_arm", rot(smoothV(0, -20, 0, 24), smoothV(3, -12, 0, 30), smoothV(6, -20, 0, 24)))
            .addAnimation("left_arm", rot(smoothV(0, -14, 0, -26), smoothV(3, -22, 0, -20), smoothV(6, -14, 0, -26)))
            .addAnimation("right_leg", rot(smoothV(0, 4, 0, 2), smoothV(3, -4, 0, 2), smoothV(6, 4, 0, 2)))
            .addAnimation("left_leg", rot(smoothV(0, -4, 0, -2), smoothV(3, 4, 0, -2), smoothV(6, -4, 0, -2)))
            .build();

    /** Asleep in lead shoes: he hardly sways, the helmet sunk forward. */
    static final AnimationDefinition STAND_HEAVY = AnimationDefinition.Builder.withLength(6.0F).looping()
            .addAnimation("body", rot(smoothV(0, 7, 0, -1), smoothV(3, 8, 0, 1), smoothV(6, 7, 0, -1)))
            .addAnimation("head", rot(smooth(0, 10), smooth(3, 7), smooth(6, 10)))
            .addAnimation("right_arm", rot(smoothV(0, -8, 0, 12), smoothV(3, -6, 0, 12), smoothV(6, -8, 0, 12)))
            .addAnimation("left_arm", rot(smoothV(0, -10, 0, -14), smoothV(3, -4, 0, -18), smoothV(6, -10, 0, -14)))
            .build();

    /** Swinging the anchor round over his head: three times in as long as he does. */
    static final AnimationDefinition SWING = AnimationDefinition.Builder.withLength(0.5F).looping()
            .addAnimation("body", rot(smoothV(0, -8, 14, -3), smoothV(0.25F, -4, 6, 3), smoothV(0.5F, -8, 14, -3)))
            .addAnimation("head", rot(smoothV(0, -10, -10, 0), smoothV(0.25F, -14, -4, 0), smoothV(0.5F, -10, -10, 0)))
            .addAnimation("right_arm", rot(smoothV(0, -158, 0, 26), smoothV(0.125F, -146, 0, 12), smoothV(0.25F, -158, 0, -2), smoothV(0.375F, -170, 0, 12), smoothV(0.5F, -158, 0, 26)))
            .addAnimation("left_arm", rot(smoothV(0, 30, 0, -24), smoothV(0.25F, 22, 0, -32), smoothV(0.5F, 30, 0, -24)))
            .addAnimation("right_leg", rot(smoothV(0, 14, 0, 3), smoothV(0.5F, 14, 0, 3)))
            .addAnimation("left_leg", rot(smoothV(0, -16, 0, -3), smoothV(0.5F, -16, 0, -3)))
            .build();

    /** Letting it go, and standing against the pull of it, his arm held out: it stays as it ends. */
    static final AnimationDefinition THROW = AnimationDefinition.Builder.withLength(0.4F)
            .addAnimation("body", rot(linearV(0, -14, 14, 0), linearV(0.15F, 16, -14, 0), linearV(0.4F, -10, -8, 0)))
            .addAnimation("head", rot(linearV(0, -10, -10, 0), linearV(0.15F, -30, 8, 0), linearV(0.4F, -16, 6, 0)))
            .addAnimation("right_arm", rot(linearV(0, -170, 0, 12), linearV(0.15F, -95, 0, 0), linearV(0.4F, -100, 0, 2)))
            .addAnimation("left_arm", rot(linearV(0, 26, 0, -24), linearV(0.15F, 40, 0, -20), linearV(0.4F, -58, 24, -6)))
            .addAnimation("right_leg", rot(linearV(0, 14, 0, 3), linearV(0.4F, 20, 0, 4)))
            .addAnimation("left_leg", rot(linearV(0, -16, 0, -3), linearV(0.4F, -20, 0, -4)))
            .build();

    /** Hauling it in, hand over hand. */
    static final AnimationDefinition HAUL_IN = AnimationDefinition.Builder.withLength(1.0F).looping()
            .addAnimation("body", rot(smooth(0, 4), smooth(0.5F, -10), smooth(1, 4)))
            .addAnimation("head", rot(smooth(0, -14), smooth(0.5F, -6), smooth(1, -14)))
            .addAnimation("right_arm", rot(smoothV(0, -100, 0, -4), smoothV(0.5F, -40, 0, 6), smoothV(1, -100, 0, -4)))
            .addAnimation("left_arm", rot(smoothV(0, -40, 0, -6), smoothV(0.5F, -100, 0, 4), smoothV(1, -40, 0, -6)))
            .addAnimation("right_leg", rot(smoothV(0, 16, 0, 4), smoothV(1, 16, 0, 4)))
            .addAnimation("left_leg", rot(smoothV(0, -16, 0, -4), smoothV(1, -16, 0, -4)))
            .build();

    /** What the whole of {@code of}'s body does by itself; null where it does as the others do. */
    static @Nullable Now of(Infected of, float ageInTicks) {
        long now = (long) ((ageInTicks + of.getId() * 37) * 50);
        if (of instanceof Floater) return new Now(of.isInWater() ? FLOAT : SPRAWL, now);
        if (of instanceof Lurer lurer && lurer.lamp() != Lurer.BROKEN && of.isInWater() && !of.isDeadOrDying()) return new Now(HANG, now);
        if (!(of instanceof Hauler hauler) || of.isDeadOrDying()) return null;
        if (of.dormancy() == Infected.STANDING) return new Now(STAND_HEAVY, now);
        if (of.act() > 0) return new Now(SWING, (long) (ageInTicks * 50));
        if (hauler.anchor() != Hauler.OUT || of.isLying()) return null;
        return of.act() < 0 ? new Now(HAUL_IN, (long) (ageInTicks * 50)) : new Now(THROW, (long) (since(hauler, ageInTicks) * 50));
    }

    /** For how many ticks his anchor has been out. */
    private static float since(Hauler hauler, float ageInTicks) {
        hauler.throwAnimation.updateTime(ageInTicks, 1);
        return hauler.throwAnimation.getAccumulatedTime() / 50F;
    }

    /** What is out, broken or thrown is not on {@code growth}, or does not shine; and the anchor hangs, drags or goes round. */
    static void pose(Growth growth, Infected of, float ageInTicks) {
        if (of instanceof Lurer lurer) {
            ModelPart bulb = growth.named("rod").getChild("lamp").getChild("bulb");
            bulb.visible = lurer.lamp() != Lurer.BROKEN;
            growth.dark = lurer.lamp() == Lurer.OUT ? bulb : null;
        } else if (of instanceof Hauler hauler) {
            growth.named("glass").visible = hauler.hasGlass();
            ModelPart anchor = growth.named("anchor");
            anchor.visible = hauler.anchor() == Hauler.IN_HAND;
            anchor.resetPose();
            if (of.act() > 0) {
                // It lags behind the hand, further out the faster it goes.
                float round = ageInTicks / 10 * Mth.TWO_PI, out = 0.45F + 0.5F * of.actProgress(0);
                anchor.xRot += out * Mth.sin(round);
                anchor.zRot += out * Mth.cos(round);
            } else {
                anchor.xRot += 60 * Mth.DEG_TO_RAD;
                anchor.zRot += 16 * Mth.DEG_TO_RAD;
            }
        }
    }
}
