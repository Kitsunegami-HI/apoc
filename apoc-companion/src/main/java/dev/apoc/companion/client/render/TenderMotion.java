package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Together;
import dev.apoc.companion.bond.Together.Pose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/** One timeline for both participants. Rotations layer over current animation and simulated hair. */
public final class TenderMotion {
    private TenderMotion() {}

    public static float reclining(Player p, float pt) {
        if (!p.isAlive() || p.isPassenger() || p.isVehicle() || p.isSleeping() || p.isShiftKeyDown()
                || !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty() || p.isUsingItem() || p.swinging) return 0;
        for (var c : p.level().getEntitiesOfClass(CompanionEntity.class, p.getBoundingBox().inflate(1.6),
                c -> c.togetherPose() == Pose.PILLOW && p.getUUID().equals(c.getOwnerUUID()))) {
            if (c.downed() || c.limp() || !c.isAlive() || c.isInvisible() || Together.part(c.reaction()) != Pose.PILLOW
                    || Pose.PILLOW.spot(p.position(), p.yBodyRot).distanceToSqr(c.position()) > .64) continue;
            return CompanyMotion.weight(Together.age(c.reaction(), p.level().getGameTime()) + pt, Pose.PILLOW.duration);
        }
        return 0;
    }

    static void apply(CompanionEntity c, Rig rig, float ticks) {
        if (!(c.getOwner() instanceof Player p)) return;
        var action = c.togetherPose();
        var style = Closeness.of(c.character().getPath());
        float w = CompanyMotion.weight(ticks, action.duration);
        float side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float frequency = switch (style) {
            case MAKINO_HARU -> .23f;
            case SENRYOU -> .16f;
            case NEKOYASHIKI -> .078f;
            case KOTOBA -> .062f;
            case HAIBARA_YUI -> .124f;
            default -> .105f;
        };
        float rhythm = Mth.sin(ticks * frequency);
        float tilt = switch (style) {
            case NEKOYASHIKI -> -.06f;
            case KOTOBA -> .18f;
            case KOSAKA_AKANE -> -.14f;
            case UZUKI_AKARI -> .12f;
            case MAKINO_HARU -> .08f * rhythm;
            case HAIBARA_YUI -> -.17f * rhythm;
            default -> .115f;
        };
        boolean lop = style == Closeness.UZUKI_AKARI;
        float ear = w * (.12f + .084f * rhythm) * style.ears;
        if (action == Pose.PILLOW) {
            // Feet forward, her thighs horizontal. Settle before the first stroke.
            for (String prefix : new String[]{"Left", "Right"}) {
                float sign = prefix.equals("Left") ? 1 : -1;
                bend(rig, prefix + "Leg", w * 1.56f, sign * .16f * w, 0);
                bend(rig, prefix + "LowerLeg", -.07f * w, 0, 0);
            }
            float pat = w * Mth.clamp((ticks - 17) / 15, 0, 1);
            bend(rig, "UpBody", .044f * w, 0, 0);
            bend(rig, "AllHead", -.32f * w, -.12f * w, tilt * w);
            bend(rig, "RightArm", 1.09f * w + .15f * pat * rhythm, -.22f * w, -.32f * w);
            bend(rig, "RightForeArm", (.39f + .14f * rhythm) * pat, -.24f * w, 0);
            bend(rig, "LeftArm", .56f * w, .09f * w, .45f * w);
            bend(rig, "LeftForeArm", .57f * w, .18f * w, 0);
            bend(rig, "Tail", -.42f * w, (.70f + .075f * rhythm) * w, 0);
        } else if (action == Pose.RUB || lop) {
            float press = style == Closeness.NEKOYASHIKI ? Mth.clamp((ticks - 14) / 19, 0, 1) : 1;
            float sway = w * press * (action == Pose.CURL ? .24f : 1f) * side;
            bend(rig, "UpBody", .08f * w, 0, .10f * sway);
            bend(rig, "AllHead", -.18f * w, .16f * sway, (.23f + .115f * rhythm) * sway + tilt * w);
            bend(rig, "LeftForeArm", .78f * w, .32f * w, 0);
            bend(rig, "RightForeArm", .84f * w, -.31f * w, 0);
            bend(rig, "Tail", 0, .28f * rhythm * style.tail * w, 0);
            ear += .23f * w;
            if (lop) {
                bend(rig, "LeftLop", .16f * w, .13f * sway, -.31f * w);
                bend(rig, "RightLop", .18f * w, -.12f * sway, .31f * w);
            }
        } else {
            float wave = style == Closeness.MAKINO_HARU ? .24f : .105f;
            bend(rig, "UpperBody", 0, .23f * w, 0);
            bend(rig, "AllHead", .02f * w, .76f * w, tilt * w);
            bend(rig, "Tail", -.12f * w, (.18f + wave * rhythm) * w, 0);
            for (int n = 2; n <= 10; n++)
                bend(rig, "Tail" + n, -.03f * w, w * (.05f * Mth.sin(ticks * frequency - n * .4f) - .055f), 0);
        }
        bend(rig, "Left_ear", -.11f * w, -.07f * w, -ear);
        bend(rig, "Right_ear", -.11f * w, .07f * w, ear);
    }

    private static void bend(Rig rig, String name, float x, float y, float z) {
        var b = rig.bone(name);
        if (b != null) b.updateRotation(b.getRotX() + x, b.getRotY() + y, b.getRotZ() + z);
    }
}
