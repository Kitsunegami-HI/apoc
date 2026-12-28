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

    /** Filling its throat: back and up, further and further, ready to throw its head forward. */
    public static final AnimationDefinition RETCH = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("body", rot(smooth(0, 0), smooth(0.4F, 8), smooth(1, -22)))
            .addAnimation("head", rot(smooth(0, 0), smooth(0.4F, 14), smooth(1, -34)))
            .addAnimation("right_arm", rot(smoothV(0, 0, 0, 0), smoothV(1, 30, 0, 16)))
            .addAnimation("left_arm", rot(smoothV(0, 0, 0, 0), smoothV(1, 30, 0, -16)))
            .build();

    /** Drawing a breath: the chest out, the arms back. */
    public static final AnimationDefinition INHALE = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("body", rot(smooth(0, 0), smooth(1, -20)))
            .addAnimation("head", rot(smooth(0, 0), smooth(1, -8)))
            .addAnimation("right_arm", rot(smoothV(0, 0, 0, 0), smoothV(1, 46, 0, 24)))
            .addAnimation("left_arm", rot(smoothV(0, 0, 0, 0), smoothV(1, 46, 0, -24)))
            .build();

    /** Breathing it out: bent forward behind it, shaking with it. */
    public static final AnimationDefinition BREATHE = AnimationDefinition.Builder.withLength(0.3F).looping()
            .addAnimation("body", rot(smoothV(0, 16, 0, -2), smoothV(0.15F, 18, 0, 2), smoothV(0.3F, 16, 0, -2)))
            .addAnimation("head", rot(smoothV(0, -26, -3, 0), smoothV(0.15F, -26, 3, 0), smoothV(0.3F, -26, -3, 0)))
            .addAnimation("right_arm", rot(smoothV(0, 30, 0, 30), smoothV(0.15F, 34, 0, 32), smoothV(0.3F, 30, 0, 30)))
            .addAnimation("left_arm", rot(smoothV(0, 34, 0, -32), smoothV(0.15F, 30, 0, -30), smoothV(0.3F, 34, 0, -32)))
            .build();

    /** Drawing breath to scream: further and further back, the arms spread, the head thrown up. */
    public static final AnimationDefinition DRAW_BREATH = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("body", rot(smooth(0, 0), smooth(0.5F, -12), smooth(1, -24)))
            .addAnimation("head", rot(smooth(0, 0), smooth(0.5F, -26), smooth(1, -44)))
            .addAnimation("right_arm", rot(smoothV(0, 0, 0, 0), smoothV(1, 34, 0, 38)))
            .addAnimation("left_arm", rot(smoothV(0, 0, 0, 0), smoothV(1, 34, 0, -38)))
            .build();

    /** Screaming: bent forward into it, shaking with it. */
    public static final AnimationDefinition SCREAM = AnimationDefinition.Builder.withLength(0.2F).looping()
            .addAnimation("body", rot(smoothV(0, 16, 0, -2), smoothV(0.1F, 19, 0, 2), smoothV(0.2F, 16, 0, -2)))
            .addAnimation("head", rot(smoothV(0, -22, -4, 0), smoothV(0.1F, -26, 4, 0), smoothV(0.2F, -22, -4, 0)))
            .addAnimation("right_arm", rot(smoothV(0, 48, 0, 26), smoothV(0.1F, 52, 0, 30), smoothV(0.2F, 48, 0, 26)))
            .addAnimation("left_arm", rot(smoothV(0, 52, 0, -30), smoothV(0.1F, 48, 0, -26), smoothV(0.2F, 52, 0, -30)))
            .build();

    /** Heaving the great right arm up over its head. */
    public static final AnimationDefinition HEAVE = AnimationDefinition.Builder.withLength(1.0F)
            .addAnimation("body", rot(smoothV(0, 0, 0, 0), smoothV(0.7F, -14, 16, 0), smoothV(1, -18, 20, 0)))
            .addAnimation("head", rot(smoothV(0, 0, 0, 0), smoothV(1, 4, -18, 0)))
            .addAnimation("right_arm", rot(smoothV(0, 0, 0, 0), smoothV(0.7F, -150, 0, 4), smoothV(1, -172, 0, 4)))
            .addAnimation("left_arm", rot(smoothV(0, 0, 0, 0), smoothV(1, 24, 0, -20)))
            .build();

    /** Bringing it down, and standing over it a moment. */
    public static final AnimationDefinition SMASH = AnimationDefinition.Builder.withLength(0.5F)
            .addAnimation("body", rot(linearV(0, -18, 20, 0), linearV(0.12F, 38, -10, 0), linearV(0.35F, 34, -8, 0), linearV(0.5F, 6, 0, 0)))
            .addAnimation("head", rot(linearV(0, 4, -18, 0), linearV(0.12F, -24, 8, 0), linearV(0.35F, -22, 8, 0), linearV(0.5F, 0, 0, 0)))
            .addAnimation("right_arm", rot(linearV(0, -172, 0, 4), linearV(0.12F, -62, 0, 0), linearV(0.35F, -60, 0, 0), linearV(0.5F, -10, 0, 0)))
            .addAnimation("left_arm", rot(linearV(0, 24, 0, -20), linearV(0.12F, 40, 0, -26), linearV(0.5F, 0, 0, 0)))
            .build();

    /** Going up something: one hand over the other, the head thrown back to see where. */
    public static final AnimationDefinition CLIMB = AnimationDefinition.Builder.withLength(0.8F).looping()
            .addAnimation("body", rot(smoothV(0, 4, 0, -5), smoothV(0.4F, 4, 0, 5), smoothV(0.8F, 4, 0, -5)))
            .addAnimation("head", rot(smooth(0, -34), smooth(0.4F, -38), smooth(0.8F, -34)))
            .addAnimation("right_arm", rot(smooth(0, -175), smooth(0.4F, -115), smooth(0.8F, -175)))
            .addAnimation("left_arm", rot(smooth(0, -115), smooth(0.4F, -175), smooth(0.8F, -115)))
            .addAnimation("right_leg", rot(smooth(0, 6), smooth(0.4F, -52), smooth(0.8F, 6)))
            .addAnimation("left_leg", rot(smooth(0, -52), smooth(0.4F, 6), smooth(0.8F, -52)))
            .build();

    /** Asleep on its feet under water: it sways with the sea, the arms lifted a little from its sides, the head back, its face to the top. */
    public static final AnimationDefinition STAND_UNDER = AnimationDefinition.Builder.withLength(6.0F).looping()
            .addAnimation("body", rot(smoothV(0, 3, -4, -4), smoothV(1.5F, 6, 0, 0), smoothV(3, 3, 4, 4), smoothV(4.5F, 0, 0, 0), smoothV(6, 3, -4, -4)))
            .addAnimation("head", rot(smoothV(0, -44, 4, -6), smoothV(1.5F, -50, 0, -2), smoothV(3, -44, -4, 6), smoothV(4.5F, -38, 0, 2), smoothV(6, -44, 4, -6)))
            .addAnimation("right_arm", rot(smoothV(0, -14, 0, 26), smoothV(1.5F, -20, 0, 32), smoothV(3, -14, 0, 38), smoothV(4.5F, -6, 0, 30), smoothV(6, -14, 0, 26)))
            .addAnimation("left_arm", rot(smoothV(0, -10, 0, -38), smoothV(1.5F, -4, 0, -30), smoothV(3, -10, 0, -26), smoothV(4.5F, -18, 0, -32), smoothV(6, -10, 0, -38)))
            .addAnimation("right_leg", rot(smoothV(0, -2, 0, 2), smoothV(3, 2, 0, 2), smoothV(6, -2, 0, 2)))
            .addAnimation("left_leg", rot(smoothV(0, 2, 0, -2), smoothV(3, -2, 0, -2), smoothV(6, 2, 0, -2)))
            .build();

    /** Straight up through the water: both arms over the head, the face after them, the legs trailing. */
    public static final AnimationDefinition RISE = AnimationDefinition.Builder.withLength(0.8F).looping()
            .addAnimation("body", rot(smoothV(0, -4, 0, -3), smoothV(0.4F, -4, 0, 3), smoothV(0.8F, -4, 0, -3)))
            .addAnimation("head", rot(smooth(0, -42), smooth(0.4F, -46), smooth(0.8F, -42)))
            .addAnimation("right_arm", rot(smoothV(0, -172, 0, -8), smoothV(0.4F, -156, 0, -4), smoothV(0.8F, -172, 0, -8)))
            .addAnimation("left_arm", rot(smoothV(0, -156, 0, 4), smoothV(0.4F, -172, 0, 8), smoothV(0.8F, -156, 0, 4)))
            .addAnimation("right_leg", rot(smooth(0, 16), smooth(0.4F, 4), smooth(0.8F, 16)))
            .addAnimation("left_leg", rot(smooth(0, 4), smooth(0.4F, 16), smooth(0.8F, 4)))
            .build();

    /** Hanging on to somebody, or to a boat: both arms up round them, jerking down, the head back. */
    public static final AnimationDefinition CLING = AnimationDefinition.Builder.withLength(1.2F).looping()
            .addAnimation("body", rot(smooth(0, 10), smooth(0.25F, 18), smooth(0.7F, 8), smooth(1.2F, 10)))
            .addAnimation("head", rot(smoothV(0, -30, 0, -4), smoothV(0.25F, -22, 0, 4), smoothV(0.7F, -34, 0, 4), smoothV(1.2F, -30, 0, -4)))
            .addAnimation("right_arm", rot(smoothV(0, -148, 0, -16), smoothV(0.25F, -128, 0, -20), smoothV(0.7F, -152, 0, -14), smoothV(1.2F, -148, 0, -16)))
            .addAnimation("left_arm", rot(smoothV(0, -144, 0, 18), smoothV(0.25F, -126, 0, 22), smoothV(0.7F, -150, 0, 14), smoothV(1.2F, -144, 0, 18)))
            .addAnimation("right_leg", rot(smooth(0, 12), smooth(0.6F, -8), smooth(1.2F, 12)))
            .addAnimation("left_leg", rot(smooth(0, -8), smooth(0.6F, 12), smooth(1.2F, -8)))
            .build();

    /** Flat in the water, at its pace: legs from the hips, the trunk rolling with them, over the pose of one that lies. Played through the walk. */
    public static final AnimationDefinition SWIM = AnimationDefinition.Builder.withLength(1.2F).looping()
            .addAnimation("body", rot(smoothV(0, 0, 5, 0), smoothV(0.6F, 0, -5, 0), smoothV(1.2F, 0, 5, 0)))
            .addAnimation("right_leg", rot(smooth(0, 16), smooth(0.6F, -16), smooth(1.2F, 16)))
            .addAnimation("left_leg", rot(smooth(0, -18), smooth(0.6F, 18), smooth(1.2F, -18)))
            .build();

    /** Asleep, flat in the water: arms and legs hang from it, the face forward and up. */
    public static final AnimationDefinition HANG = AnimationDefinition.Builder.withLength(6.0F).looping()
            .addAnimation("body", rot(smoothV(0, 0, -4, -2), smoothV(3, 0, 4, 2), smoothV(6, 0, -4, -2)))
            .addAnimation("head", rot(smoothV(0, -120, 0, -3), smoothV(3, -120, 0, 3), smoothV(6, -120, 0, -3)))
            .addAnimation("right_arm", rot(smoothV(0, -96, 0, 10), smoothV(3, -108, 0, 16), smoothV(6, -96, 0, 10)))
            .addAnimation("left_arm", rot(smoothV(0, -110, 0, -14), smoothV(3, -98, 0, -8), smoothV(6, -110, 0, -14)))
            .addAnimation("right_leg", rot(smoothV(0, -14, 0, 4), smoothV(3, -8, 0, 2), smoothV(6, -14, 0, 4)))
            .addAnimation("left_leg", rot(smoothV(0, -6, 0, -2), smoothV(3, -12, 0, -4), smoothV(6, -6, 0, -2)))
            .build();

    /** One arm swept round and under it, as it goes by. */
    public static final AnimationDefinition SLASH = AnimationDefinition.Builder.withLength(0.5F)
            .addAnimation("right_arm", rot(linearV(0, 0, 0, 0), linearV(0.1F, -10, 0, 50), linearV(0.25F, 90, 0, -30), linearV(0.5F, 0, 0, 0)))
            .addAnimation("body", rot(linearV(0, 0, 0, 0), linearV(0.1F, 0, 14, 0), linearV(0.25F, 0, -22, 0), linearV(0.5F, 0, 0, 0)))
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
        return linearV(time, degreesX, 0, 0);
    }

    private static Keyframe linearV(float time, float x, float y, float z) {
        return new Keyframe(time, KeyframeAnimations.degreeVec(x, y, z), AnimationChannel.Interpolations.LINEAR);
    }
}
