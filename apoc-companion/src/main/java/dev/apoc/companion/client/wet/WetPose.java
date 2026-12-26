package dev.apoc.companion.client.wet;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.client.wet.Wetness.Material;
import dev.apoc.companion.geo.cache.object.GeoBone;

/** Additive gestures on cosmetic branches only, before the secondary-motion pass. */
public final class WetPose {
    private WetPose() {}

    public static void apply(Rig rig, WetProfile profile, Wetness wet, float partial, boolean helmet, boolean idle, float weight) {
        float fur = wet.at(Material.FUR, 8) * weight;
        float t = idle ? wet.shoreTicks() + partial : 1000;
        if (!helmet) {
            float left = flick(t, 6), right = flick(t, 6);
            float ears = .12F, sweep = 0;
            switch (profile.response) {
                case RETRIEVER -> {
                    // Let the ear tips hang just forward. The shore clip owns the larger shake.
                    ears = -.012F;
                    left = right = 0;
                    rotate(rig, "Pony3", fur, .022F, 0, 0);
                    rotate(rig, "Pony5", fur, .033F, 0, 0);
                }
                case LOP -> {
                    // A small change at the base moves the tip of a long ear a long way.
                    ears = -.019F;
                    left = right = 0;
                }
                case GLIDER -> {
                    ears = .08F;
                    sweep = .09F * flick(t, 11);
                    rotate(rig, "RightBun", fur, .04F, 0, -.09F * flick(t, 8));
                    rotate(rig, "LeftBun", fur, .04F, 0, .09F * flick(t, 12));
                }
                case CURL -> {
                    sweep = .19F * flick(t, 5) - .13F * flick(t, 12);
                    left += .8F * flick(t, 13);
                    right = left;
                }
                case TWINS -> {
                    right = flick(t, 5) + .7F * flick(t, 11);
                    left = flick(t, 15) + .7F * flick(t, 21);
                }
                case BREEZE -> {
                    right = .42F * flick(t, 17);
                    left = .52F * flick(t, 23);
                    sweep = .18F * pulse(t, 5, 24);
                }
                case FOX -> {
                    ears += .2F * pulse(t, 4, 20);
                    sweep = -.12F * pulse(t, 4, 14);
                }
            }
            boolean floppy = profile.response == WetProfile.Response.LOP || profile.response == WetProfile.Response.RETRIEVER;
            float pitch = floppy ? .015F : .09F;
            rotate(rig, "Right_ear", fur, pitch, 0, -ears - .39F * right);
            rotate(rig, "Left_ear", fur, pitch, 0, ears + .39F * left);
            if (!floppy) {
                rotate(rig, "RightSideHair", fur, .045F, 0, -.053F + sweep);
                rotate(rig, "LeftSideHair", fur, .045F, 0, .053F + sweep * .7F);
            }
            rotate(rig, "LongHair", fur, .089F, sweep * .56F, 0);
        }
        float flick = switch (profile.response) {
            case LOP -> .09F * flick(t, 18);
            case RETRIEVER -> .15F * flick(t, 21);
            case GLIDER -> .12F * flick(t, 16);
            case CURL -> .30F * flick(t, 10);
            case TWINS -> .16F * flick(t, 14);
            case BREEZE -> .14F * pulse(t, 12, 21);
            case FOX -> .42F * flick(t, 15);
        };
        float tail = wet.at(Material.FUR, 3) * weight;
        rotate(rig, "Tail", tail, .074F, flick * .6F, 0);
        rotate(rig, "Tail5", tail, 0, flick, 0);
        rotate(rig, "Twin1", tail, 0, -.25F * flick(t, 18), 0);
    }

    private static void rotate(Rig rig, String name, float w, float x, float y, float z) {
        GeoBone bone = rig.bone(name);
        if (bone != null && w > 0) bone.updateRotation(bone.getRotX() + x * w, bone.getRotY() + y * w, bone.getRotZ() + z * w);
    }

    private static float pulse(float t, int start, int duration) {
        return t <= start || t >= start + duration ? 0 : (float) Math.sin((t - start) * Math.PI / duration);
    }

    private static float flick(float t, int start) {
        return pulse(t, start, 8) * (float) Math.sin((t - start) * Math.PI * .25);
    }
}
