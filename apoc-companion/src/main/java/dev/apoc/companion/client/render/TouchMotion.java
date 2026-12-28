package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Closeness.Reply;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.bond.Together.Pose;

/** Short offsets on this frame's animated skeleton. No spring state or rest pose is changed. */
final class TouchMotion {
    private static final String[] CHAIN = {"Tail", "Tail2", "Tail3", "Tail4", "Tail5", "Tail6", "Tail7", "Tail8", "Tail9", "Tail10"};

    static void apply(CompanionEntity c, Rig rig, float partialTick, boolean helmet) {
        long stamp = c.reaction();
        if (stamp == 0 || c.limp() || c.downed() || c.isPassenger()) return;
        Reply reply = Together.reply(stamp);
        float t = Together.age(stamp, c.level().getGameTime()) + partialTick;
        if (dev.apoc.companion.bond.Memento.handing(c)) {
            float w = Math.clamp(Math.min(t / 11f, (38 - t) / 16f), 0f, 1f);
            w *= w * (3 - 2 * w);
            var style = Closeness.of(c.character().getPath());
            bend(rig, "AllHead", .14f * w, 0, -.12f * w * style.ears);
            bend(rig, "RightArm", 1.08f * w, -.18f * w, -.12f * w);
            bend(rig, "RightForeArm", .59f * w, -.16f * w, 0);
            bend(rig, "LeftForeArm", .5f * w, .12f * w, 0);
            bend(rig, "Tail", 0, style.tail * .22f * w, 0);
            return;
        }
        if (c.togetherPose() == Pose.OFFER && Together.part(stamp).company()) {
            CompanyMotion.request(c, rig, t);
            return;
        }
        if (c.togetherPose().tender()) {
            TenderMotion.apply(c, rig, t);
            return;
        }
        if (c.togetherPose().company()) {
            CompanyMotion.apply(c, rig, t);
            return;
        }
        if (c.togetherPose().closeUp()) {
            PairMotion.apply(c, rig, c.togetherPose(), t / c.togetherPose().duration, helmet);
            return;
        }
        if (reply == Reply.ENVY || reply == Reply.BID || reply == Reply.RELIEF) {
            attention(rig, Closeness.of(c.character().getPath()), reply, t, helmet);
            return;
        }
        boolean ask = reply == Reply.INVITE, back = !ask && !reply.accepts();
        float end = ask ? 180 : back ? 32 : Together.part(stamp).duration;
        if (t < 0 || t >= end || end == 0) return;
        var style = Closeness.of(c.character().getPath());
        boolean ear = Together.part(stamp) == Pose.EAR;
        float weight = Math.min(1, Math.min(t / 4, (end - t) / 9)) * (reply == Reply.PLAYFUL ? 1.2f : ask ? .55f : 1);
        float twitch = (float) Math.sin(t * .95) * (float) Math.exp(-t / 12);
        float fold = weight * (back ? -.48f : .20f + .38f * twitch + .06f * (float) Math.sin(t * .22));
        float ears = fold * style.ears * (ear ? 1 : .63f);
        if (!helmet) {
            bend(rig, "Right_ear", ears * .35f, 0, -ears * .73f);
            bend(rig, "Left_ear", -ears * .45f, 0, ears);
        }
        float nod = switch (style) {
            case NEKOYASHIKI -> Math.max(0, Math.min(1, (t - 9) / 12)) * .09f;
            case KOTOBA -> -.20f;
            case KOSAKA_AKANE -> .17f;
            case MAKINO_HARU -> .11f * (float) Math.sin(t * .39);
            case HAIBARA_YUI -> t < 16 ? .17f : -.10f;
            case UZUKI_AKARI -> -.1f + twitch * .18f;
            default -> .09f;
        };
        bend(rig, "AllHead", back ? -.15f * weight : .025f * weight, 0, weight * nod);
        float beat = switch (style) {
            case MAKINO_HARU -> .59f;
            case UZUKI_AKARI -> .88f;
            case KOSAKA_AKANE, KOTOBA -> .135f;
            case NEKOYASHIKI -> .28f;
            default -> .32f;
        };
        for (int i = 0; i < CHAIN.length; i++) {
            if (rig.bone(CHAIN[i]) == null) break;
            float wave = (float) Math.sin(beat * t - i * .62);
            if (style == Closeness.HAIBARA_YUI) wave = t < 13 ? -.86f : .46f + wave * .42f;
            if (style == Closeness.UZUKI_AKARI) wave *= (float) Math.exp(-t / 18);
            if (back) wave = -.82f;
            float amplitude = style.tail * weight * (ear ? .58f : 1) * (i == 0 ? .34f : .074f);
            bend(rig, CHAIN[i], amplitude * (back ? .42f : .2f * wave), amplitude * wave, 0);
        }
    }

    private static void attention(Rig rig, Closeness role, Reply reply, float t, boolean helmet) {
        boolean relief = reply == Reply.RELIEF, ask = reply == Reply.BID;
        float length = ask ? 180 : 60;
        if (t < 0 || t >= length) return;
        float w = Math.min(1, Math.min(t / 6, (length - t) / 9));
        float beat = (float) Math.sin(t * (role == Closeness.MAKINO_HARU ? .56 : .25));
        float turn = switch (role) {
            case NEKOYASHIKI -> .47f;
            case KOSAKA_AKANE -> -.31f;
            case UZUKI_AKARI -> .21f;
            case KOTOBA -> -.14f;
            default -> .09f;
        };
        float glance = w * (relief ? -.25f : ask ? .15f : t < 15 ? -.25f : 1);
        bend(rig, "AllHead", w * (relief ? .07f : role == Closeness.UZUKI_AKARI ? -.16f : -.04f),
                turn * glance, w * (role == Closeness.HAIBARA_YUI ? -.22f : role == Closeness.KOTOBA ? .20f : .045f * beat));
        float tilt = w * (relief ? .16f : ask ? .08f : -.21f);
        if (!helmet) {
            bend(rig, "Right_ear", tilt, 0, -tilt * role.ears);
            bend(rig, "Left_ear", -.6f * tilt, 0, tilt * (role.ears + .2f * beat));
        }
        for (String side : new String[]{"Right", "Left"}) {
            var eye = rig.bone(side + "Iris");
            if (eye != null) eye.setPosX(eye.getPosX() - turn * glance * .48f);
            bend(rig, side + "Brow", 0, 0, (side.equals("Left") ? 1 : -1) * tilt * .52f);
        }
        for (int i = 0; i < CHAIN.length && rig.bone(CHAIN[i]) != null; i++) {
            float curl = relief ? beat : ask ? .7f * beat : (role == Closeness.NEKOYASHIKI ? -.9f : .36f * beat);
            bend(rig, CHAIN[i], i == 0 ? tilt * .54f : 0, w * curl * role.tail * (i == 0 ? .34f : .068f), 0);
        }
    }

    private static void bend(Rig rig, String name, float x, float y, float z) {
        var bone = rig.bone(name);
        if (bone != null) bone.updateRotation(bone.getRotX() + x, bone.getRotY() + y, bone.getRotZ() + z);
    }
}
