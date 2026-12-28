package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Closeness;
import dev.apoc.companion.bond.Together.Pose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/** On top of the shared paired clips, give each companion a different anticipation and settling rhythm. */
final class PairMotion {
    private PairMotion() {}

    static void apply(CompanionEntity c, Rig rig, Pose pose, float t, boolean helmet) {
        if (!(c.getOwner() instanceof Player p) || t < 0 || t >= 1) return;
        var actor = Closeness.of(c.character().getPath());
        float delay = switch (actor) {
            case NEKOYASHIKI -> .18f;
            case UZUKI_AKARI -> .14f;
            case KOSAKA_AKANE -> .09f;
            case MAKINO_HARU -> .01f;
            default -> .05f;
        };
        float w = Mth.clamp(Math.min((t - delay) * 5, (1 - t) * 5), 0, 1);
        w *= w * (3 - 2 * w);
        float pulse = Mth.sin(t * 12.56637f), side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float lean = switch (actor) {
            case SENRYOU -> .13f + .07f * pulse;
            case NEKOYASHIKI -> .06f;
            case KOTOBA -> .235f;
            case KOSAKA_AKANE -> .11f - .045f * pulse;
            case UZUKI_AKARI -> .095f;
            case MAKINO_HARU -> .13f + .105f * Mth.sin(t * 20);
            case HAIBARA_YUI -> t < .5f ? .16f : .16f * Mth.cos((t - .5f) * 7);
            default -> .1f;
        };
        boolean close = pose == Pose.NEST;
        float nod = switch (actor) {
            case KOTOBA -> close ? -.105f : .075f;
            case KOSAKA_AKANE -> .095f;
            case UZUKI_AKARI -> -.09f;
            default -> .032f * pulse;
        };
        bend(rig, "AllHead", w * nod, w * (close ? .16f : side * -.07f),
                w * lean * (close ? -.48f : pose == Pose.CUP ? .38f : side));
        if (actor == Closeness.NEKOYASHIKI || actor == Closeness.UZUKI_AKARI)
            bend(rig, "Head", 0, -.19f * Mth.sin(Math.min(t * 10, Mth.PI)), 0);
        if (!helmet) {
            float flick = w * actor.ears * (.13f + pulse * .065f);
            bend(rig, "Left_ear", -.06f * w, .07f * w, -flick);
            bend(rig, "Right_ear", -.07f * w, -.06f * w, flick * .72f);
            bend(rig, "LeftLop", 0, 0, -.15f * w);
            bend(rig, "RightLop", 0, 0, .15f * w);
        }
        // Sweep the tail away from the supporting arm. Leave spring rotation on the tips.
        bend(rig, "Tail", -.055f * w, (close ? -.38f : .085f * pulse) * w * actor.tail, 0);
        bend(rig, "Tail2", 0, (close ? -.16f : .05f * pulse) * w, 0);
        bend(rig, "Tail3", 0, -.055f * w, 0);
    }

    private static void bend(Rig rig, String name, float x, float y, float z) {
        var b = rig.bone(name);
        if (b != null) b.updateRotation(b.getRotX() + x, b.getRotY() + y, b.getRotZ() + z);
    }
}
