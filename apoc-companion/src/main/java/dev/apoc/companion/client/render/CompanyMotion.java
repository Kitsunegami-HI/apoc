package dev.apoc.companion.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.bond.Together.Pose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** Grounded poses share one clock with the player. No rotation is written back to the entity. */
public final class CompanyMotion {
    private CompanyMotion() {}

    static float weight(float tick, int ticks) {
        float x = Mth.clamp(Math.min(tick, ticks - tick) / 19, 0, 1);
        return x * x * (3 - 2 * x);
    }

    public static float seat(Player owner, float pt) {
        if (owner.isPassenger() || owner.isVehicle() || !owner.isAlive() || !owner.getMainHandItem().isEmpty()
                || !owner.getOffhandItem().isEmpty()) return 0;
        for (var c : owner.level().getEntitiesOfClass(CompanionEntity.class, owner.getBoundingBox().inflate(1.7),
                c -> c.togetherPose() == Pose.LAP && owner.getUUID().equals(c.getOwnerUUID()))) {
            if (c.isAlive() && !c.downed() && !c.limp() && !c.isPassenger() && !c.isInvisible()
                    && Pose.LAP.spot(owner.position(), owner.yBodyRot).distanceToSqr(c.position()) < .64)
                return weight(Together.age(c.reaction(), owner.level().getGameTime()) + pt, Pose.LAP.duration);
        }
        return 0;
    }

    static void place(CompanionEntity c, Rig rig, PoseStack pose, float pt) {
        Pose action = c.togetherPose();
        if (!action.company() || c.downed() || c.limp() || c.isPassenger()) return;
        float t = Together.age(c.reaction(), c.level().getGameTime()) + pt;
        float w = weight(t, action.duration);
        if (action.duet()) {
            DuetMotion.place(c, rig, pose, t, w);
        } else if (action == Pose.PILLOW) {
            var hip = rig.bone("RightLeg");
            pose.translate(0, (.139 - (hip == null ? .64 : hip.getPivotY() / 32.0)) * w, 0);
        } else if (action == Pose.LAP) {
            var head = rig.bone("Head");
            float length = head == null ? 1.07f : head.getPivotY() / 32f;
            float angle = w * 72;
            float rise = Mth.sin(angle * Mth.DEG_TO_RAD);
            // Center her nape above the seated player's knees, not at the origin of a hair or ear bone.
            pose.translate(0, .109 * rise + .58 * Mth.cos(angle * Mth.DEG_TO_RAD), (.58 - length + .49) * rise);
            pose.mulPose(Axis.XP.rotationDegrees(angle));
            pose.translate(0, -.58, 0);
        } else if (action == Pose.PARADE) {
            float spin = Mth.clamp((t - 10) / 65, 0, 1);
            pose.mulPose(Axis.YP.rotationDegrees(360 * spin * spin * (3 - 2 * spin)));
        }
    }

    static void apply(CompanionEntity c, Rig rig, float t) {
        Pose pose = c.togetherPose();
        var role = Closeness.of(c.character().getPath());
        float w = weight(t, pose.duration);
        if (pose.duet()) {
            DuetMotion.animate(c, rig, t, w);
            return;
        }
        float pace = switch (role) {
            case MAKINO_HARU -> .235f;
            case KOTOBA -> .062f;
            case NEKOYASHIKI -> .078f;
            case UZUKI_AKARI -> .16f;
            default -> .11f;
        };
        float beat = Mth.sin(t * pace), pulse = Mth.sin(t * .1f);
        float tilt = switch (role) {
            case SENRYOU -> .14f + .09f * beat;
            case NEKOYASHIKI -> -.045f;
            case KOTOBA -> -.21f;
            case KOSAKA_AKANE -> .16f;
            case UZUKI_AKARI -> -.13f;
            case MAKINO_HARU -> .16f * beat;
            case HAIBARA_YUI -> -.18f * pulse;
            default -> .07f;
        };
        if (pose == Pose.LAP) {
            float settle = Mth.clamp((t - 65) / 65, 0, 1);
            turn(rig, "AllHead", w * (.03f - settle * .06f), w * (.52f + tilt), w * .07f * pulse);
            turn(rig, "RightLowerLeg", -.14f * w * settle, 0, 0);
            turn(rig, "LeftLeg", .12f * w * settle, 0, 0);
            turn(rig, "RightArm", .45f * w, 0, -.16f * w);
            turn(rig, "LeftArm", .40f * w, 0, .16f * w);
            turn(rig, "RightForeArm", 1.61f * w, -.94f * w, 0);
            turn(rig, "LeftForeArm", 1.54f * w, .97f * w, 0);
            turn(rig, "UpperBody", .025f * w * pulse, 0, 0);
        } else if (pose == Pose.LINGER) {
            float cuddle = role == Closeness.NEKOYASHIKI ? .38f : role == Closeness.KOTOBA ? .97f : .74f;
            turn(rig, "UpBody", w * .1f, -.18f * w, -.10f * w);
            turn(rig, "AllHead", .18f * w, -.17f * w, tilt * w);
            // The first few seconds carry her signature gesture, then settle into a walking hold.
            float greet = w * Mth.clamp((128 - t) / 36, 0, 1);
            switch (role) {
                case NEKOYASHIKI -> turn(rig, "RightForeArm", greet * (.36f + .22f * beat), -.15f * greet, 0);
                case SENRYOU -> turn(rig, "LeftArm", .43f * greet, .15f * greet, .23f * greet);
                case KOTOBA -> turn(rig, "UpperBody", .12f * greet, 0, -.09f * greet);
                case KOSAKA_AKANE -> turn(rig, "AllHead", .18f * greet, .2f * greet, 0);
                case UZUKI_AKARI -> turn(rig, "LeftLop", .24f * greet * beat, 0, -.07f * greet);
                case MAKINO_HARU -> turn(rig, "UpBody", .13f * beat * greet, .07f * greet, .055f * beat * greet);
                case HAIBARA_YUI -> turn(rig, "LeftForeArm", .28f * greet, .18f * greet, .13f * greet);
                default -> { }
            }
            turn(rig, "RightArm", w * (cuddle + .085f * beat), -.34f * w, -.47f * w);
            turn(rig, "RightForeArm", .86f * w, -.58f * w, 0);
            turn(rig, "LeftArm", w * cuddle, .27f * w, .30f * w);
            turn(rig, "LeftForeArm", (.94f + .15f * pulse) * w, .40f * w, 0);
        } else if (pose == Pose.BRUSH) {
            boolean tail = Together.opposite(c.reaction());
            boolean dry = Together.reply(c.reaction()) == Closeness.Reply.DRY;
            float pat = dry ? .09f * Mth.cos(t * .28f) : 0;
            turn(rig, "AllHead", (-.16f + pat) * w, w * ((tail ? .55f : .25f) + .12f * beat), tilt * w);
            if (tail) turn(rig, "UpperBody", 0, .17f * w, 0);
            turn(rig, "UpBody", -.065f * w, 0, 0);
            turn(rig, "LeftForeArm", .57f * w, .2f * w, 0);
        } else {
            turn(rig, "AllHead", w * (role == Closeness.KOSAKA_AKANE ? .23f : .085f), -.13f * w, w * tilt);
            turn(rig, "LeftArm", .17f * w, 0, (.72f + .1f * beat) * w);
            turn(rig, "RightArm", .32f * w, 0, -.62f * w);
            turn(rig, "RightForeArm", .94f * w, -.6f * w, 0);
        }
        float ear = w * (pose == Pose.LAP || pose == Pose.BRUSH ? .35f : .13f) * (1 + .23f * beat);
        turn(rig, "Left_ear", -.11f * w, .08f * w, -ear);
        turn(rig, "Right_ear", -.14f * w, -.08f * w, ear);
        turn(rig, "LeftLop", .09f * pulse * w, 0, -.21f * w);
        turn(rig, "RightLop", -.09f * pulse * w, 0, .21f * w);
        float sweep = pose == Pose.LAP ? (role == Closeness.NEKOYASHIKI ? .78f : -.74f) : pose == Pose.LINGER ? -.6f : .12f;
        turn(rig, "Tail", 0, (sweep + .14f * role.tail * beat) * w, 0);
        turn(rig, "Tail2", 0, (.28f * sweep + .06f * beat) * w, 0);
    }

    static void request(CompanionEntity c, Rig rig, float t) {
        var style = Closeness.of(c.character().getPath());
        float w = weight(t, Pose.OFFER.duration);
        float wave = Mth.sin(t * .22f);
        float lean = switch (style) {
            case NEKOYASHIKI -> -.18f;
            case KOTOBA -> .23f;
            case KOSAKA_AKANE -> .12f;
            case UZUKI_AKARI -> -.11f * wave;
            case MAKINO_HARU -> .16f * wave;
            case HAIBARA_YUI -> -.24f;
            default -> .14f;
        };
        turn(rig, "AllHead", .06f * w, -.12f * w, lean * w);
        if (Together.part(c.reaction()).tender()) {
            var request = Together.part(c.reaction());
            float beckon = w * (.68f + .24f * wave);
            turn(rig, "RightArm", request == Pose.PILLOW ? .48f * w : beckon, -.1f * w, -.34f * w);
            turn(rig, "RightForeArm", request == Pose.PILLOW ? .32f * w : beckon, -.22f * w, 0);
            if (request == Pose.PILLOW) turn(rig, "LeftArm", .48f * w, .15f * w, .21f * w);
            turn(rig, "Left_ear", 0, .09f * w, -.2f * w * wave);
        }
        turn(rig, "LeftForeArm", (.21f + .12f * wave) * w, .14f * w, 0);
        turn(rig, "RightForeArm", (.19f - .15f * wave) * w, -.28f * w, 0);
        turn(rig, "Tail", 0, style.tail * w * .25f * wave, 0);
    }

    private static void turn(Rig rig, String name, float a, float b, float c) {
        var bone = rig.bone(name);
        if (bone != null) bone.updateRotation(bone.getRotX() + a, bone.getRotY() + b, bone.getRotZ() + c);
    }
}
