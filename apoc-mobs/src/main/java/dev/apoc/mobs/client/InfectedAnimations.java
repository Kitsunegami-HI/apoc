package dev.apoc.mobs.client;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimations;

/**
 * The infected's keyframe animations, in code like vanilla's (the warden's, the camel's). They address
 * {@link InfectedModel}'s parts by name and add to the rest pose; angles in degrees. A positive x turn leans the trunk
 * and head forward, raises nothing, and swings a leg or arm back.
 */
public final class InfectedAnimations {
    private InfectedAnimations() {}

    /** Always on: a slack stoop and a slow sway, so even a still one looks wrong. */
    public static final AnimationDefinition IDLE = AnimationDefinition.Builder.withLength(4.0F).looping()
            .addAnimation("body", rot(smoothV(0, 8, 0, -2), smoothV(2, 10, 0, 2), smoothV(4, 8, 0, -2)))
            .addAnimation("head", rot(smoothV(0, -6, 0, 4), smoothV(1, -4, 8, 0), smoothV(2, -3, 0, -5), smoothV(3, -4, -6, 0), smoothV(4, -6, 0, 4)))
            .addAnimation("right_arm", rot(smooth(0, -12), smooth(2, -8), smooth(4, -12)))
            .addAnimation("left_arm", rot(smoothV(0, -6, 0, -4), smoothV(2, -10, 0, -4), smoothV(4, -6, 0, -4)))
            .build();

    /** The shamble: a lurching walk that drags the right leg, one arm half raised. */
    public static final AnimationDefinition SHAMBLE = AnimationDefinition.Builder.withLength(2.0F).looping()
            .addAnimation("body", rot(smoothV(0, 4, 0, -5), smoothV(0.5F, 7, 0, 0), smoothV(1, 4, 0, 5), smoothV(1.5F, 7, 0, 0), smoothV(2, 4, 0, -5)))
            .addAnimation("head", rot(smoothV(0, -2, 0, 6), smoothV(1, -2, 0, -8), smoothV(2, -2, 0, 6)))
            .addAnimation("right_leg", rot(smooth(0, -18), smooth(1.2F, 16), smooth(2, -18)))
            .addAnimation("left_leg", rot(smooth(0, 22), smooth(1, -22), smooth(2, 22)))
            .addAnimation("right_arm", rot(smoothV(0, -25, 0, 5), smoothV(1, -15, 0, 10), smoothV(2, -25, 0, 5)))
            .addAnimation("left_arm", rot(smoothV(0, -4, 0, -3), smoothV(1, 14, 0, -6), smoothV(2, -4, 0, -3)))
            .build();

    /** A runner's sprint: bent low, arms pumping. */
    public static final AnimationDefinition RUN = AnimationDefinition.Builder.withLength(0.6F).looping()
            .addAnimation("body", rot(smooth(0, 12), smooth(0.3F, 16), smooth(0.6F, 12)))
            .addAnimation("head", rot(smooth(0, -10), smooth(0.3F, -6), smooth(0.6F, -10)))
            .addAnimation("right_leg", rot(smooth(0, -50), smooth(0.3F, 45), smooth(0.6F, -50)))
            .addAnimation("left_leg", rot(smooth(0, 45), smooth(0.3F, -50), smooth(0.6F, 45)))
            .addAnimation("right_arm", rot(smooth(0, 40), smooth(0.3F, -50), smooth(0.6F, 40)))
            .addAnimation("left_arm", rot(smooth(0, -50), smooth(0.3F, 40), smooth(0.6F, -50)))
            .build();

    /**
     * Crawling on its belly (a leg gone): the renderer lays the body flat, head first; this raises the head to look
     * ahead and pulls with the arms in turn. Played through the walk, so it stops when the body does.
     */
    public static final AnimationDefinition CRAWL = AnimationDefinition.Builder.withLength(1.6F).looping()
            .addAnimation("body", rot(smoothV(0, 0, 0, -6), smoothV(0.8F, 0, 0, 6), smoothV(1.6F, 0, 0, -6)))
            .addAnimation("right_arm", rot(smoothV(0, -150, 0, 8), smoothV(0.8F, -195, 0, 4), smoothV(1.6F, -150, 0, 8)))
            .addAnimation("left_arm", rot(smoothV(0, -195, 0, -4), smoothV(0.8F, -150, 0, -8), smoothV(1.6F, -195, 0, -4)))
            .addAnimation("right_leg", rot(smoothV(0, 4, 0, 0), smoothV(0.8F, -6, 0, 0), smoothV(1.6F, 4, 0, 0)))
            .addAnimation("left_leg", rot(smoothV(0, -6, 0, 0), smoothV(0.8F, 4, 0, 0), smoothV(1.6F, -6, 0, 0)))
            .build();

    /** Lying still on its belly: head up, arms ahead. */
    public static final AnimationDefinition LIE = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("head", rot(smoothV(0, -80, 0, 0), smoothV(1, -80, 0, 0)))
            .addAnimation("right_arm", rot(smoothV(0, -170, 0, 8), smoothV(1, -170, 0, 8)))
            .addAnimation("left_arm", rot(smoothV(0, -170, 0, -8), smoothV(1, -170, 0, -8)))
            .build();

    /** Dormant against a wall: slumped back, chin on the chest, arms hanging dead. */
    public static final AnimationDefinition SLUMP = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("body", rot(smoothV(0, -6, 0, 3), smoothV(1, -6, 0, 3)))
            .addAnimation("head", rot(smoothV(0, 45, 0, 14), smoothV(1, 45, 0, 14)))
            .addAnimation("right_arm", rot(smoothV(0, 4, 0, 4), smoothV(1, 4, 0, 4)))
            .addAnimation("left_arm", rot(smoothV(0, 4, 0, -4), smoothV(1, 4, 0, -4)))
            .addAnimation("right_leg", rot(smoothV(0, -4, 0, 3), smoothV(1, -4, 0, 3)))
            .build();

    /** Dormant on the ground, playing dead (laid flat by the renderer): head half up and lolling, arms flung ahead. */
    public static final AnimationDefinition PLAY_DEAD = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("head", rot(smoothV(0, -55, 0, 25), smoothV(1, -55, 0, 25)))
            .addAnimation("right_arm", rot(smoothV(0, -150, 0, 25), smoothV(1, -150, 0, 25)))
            .addAnimation("left_arm", rot(smoothV(0, -20, 0, -10), smoothV(1, -20, 0, -10)))
            .addAnimation("left_leg", rot(smoothV(0, 0, 0, -8), smoothV(1, 0, 0, -8)))
            .build();

    /** About to go off: arms thrown out, shaking all over. */
    public static final AnimationDefinition SWELL = AnimationDefinition.Builder.withLength(0.2F).looping()
            .addAnimation("body", rot(smoothV(0, -10, 0, -4), smoothV(0.1F, -10, 0, 4), smoothV(0.2F, -10, 0, -4)))
            .addAnimation("head", rot(smoothV(0, -20, 0, 6), smoothV(0.1F, -20, 0, -6), smoothV(0.2F, -20, 0, 6)))
            .addAnimation("right_arm", rot(smoothV(0, 10, 0, 42), smoothV(0.1F, 4, 0, 50), smoothV(0.2F, 10, 0, 42)))
            .addAnimation("left_arm", rot(smoothV(0, 4, 0, -50), smoothV(0.1F, 10, 0, -42), smoothV(0.2F, 4, 0, -50)))
            .build();

    /** A bite: the head drops and snaps forward with the trunk behind it. */
    public static final AnimationDefinition BITE = AnimationDefinition.Builder.withLength(0.4F)
            .addAnimation("head", rot(linear(0, 0), linear(0.1F, -25), linear(0.2F, 30), linear(0.4F, 0)))
            .addAnimation("body", rot(linear(0, 0), linear(0.1F, -5), linear(0.2F, 18), linear(0.4F, 0)))
            .build();

    /** A two-handed swipe: arms up, then down across the target, with the trunk following through. */
    public static final AnimationDefinition ATTACK = AnimationDefinition.Builder.withLength(0.5F)
            .addAnimation("right_arm", rot(linear(0, 0), linear(0.15F, -150), linear(0.3F, -40), linear(0.5F, 0)))
            .addAnimation("left_arm", rot(linear(0, 0), linear(0.2F, -140), linear(0.35F, -30), linear(0.5F, 0)))
            .addAnimation("body", rot(linear(0, 0), linear(0.15F, -8), linear(0.3F, 15), linear(0.5F, 0)))
            .build();

    private static AnimationChannel rot(Keyframe... keyframes) {
        return new AnimationChannel(AnimationChannel.Targets.ROTATION, keyframes);
    }

    private static Keyframe smooth(float time, float degreesX) {
        return smoothV(time, degreesX, 0, 0);
    }

    private static Keyframe smoothV(float time, float x, float y, float z) {
        return new Keyframe(time, KeyframeAnimations.degreeVec(x, y, z), AnimationChannel.Interpolations.CATMULLROM);
    }

    private static Keyframe linear(float time, float degreesX) {
        return new Keyframe(time, KeyframeAnimations.degreeVec(degreesX, 0, 0), AnimationChannel.Interpolations.LINEAR);
    }
}
