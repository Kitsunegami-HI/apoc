package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Additive poses in bed space. The hips and feet stay on the mattress. */
final class BedsidePose {
    private static final int[] BEND = {8, 17, 41, 64, 82, 94, 112, 142, 167};
    private static final String[] TAIL = {"Tail", "Tail2", "Tail3", "Tail4", "Tail5", "Tail6", "Tail7", "Tail8", "Tail9", "Tail10"};
    private static final String[] SIDES = {"Right", "Left"};
    private final Quaternionf frame = new Quaternionf(), joint = new Quaternionf();
    private final Vector3f direction = new Vector3f(), segment = new Vector3f();
    private int previous;
    private float since, last, upright, attention, response;

    void apply(CompanionEntity her, Rig rig, float time, boolean bed) {
        if (!bed || her.limp() || her.downed()) {
            previous = 0;
            upright = attention = response = 0;
            last = time;
            return;
        }
        int state = her.bedside();
        int phase = state & 7;
        boolean visiting = (state & 8) != 0;
        if (previous != state) {
            since = time;
            previous = state;
        }
        float dt = Mth.clamp(time - last, 0, .12f);
        last = time;
        float age = time - since;
        float goal = switch (phase) {
            case 1 -> visiting ? 7 : 0;
            case 2 -> 13;
            case 3 -> 29;
            case 4 -> 44;
            default -> 0;
        };
        upright = Mth.lerp(1 - (float)Math.exp(-3.1 * dt), upright, goal);
        attention = Mth.lerp(1 - (float)Math.exp(-4 * dt), attention, visiting ? 1 : 0);
        response = Mth.lerp(1 - (float)Math.exp(-5 * dt), response, (state & 16) != 0 ? 1 : 0);
        float breath = Mth.sin(time * 1.85f + her.getId() * .61f);
        float slow = Mth.sin(time * 1.12f);
        float gesture = attention * (.5f - .5f * Mth.cos(2.3f * Math.min(age, 2.73f)));
        float flex = phase == 4 ? attention * (.5f + .5f * Mth.sin(2.6f * age)) : 0;
        boolean cat = her.character().getPath().equals("nekoyashiki");
        boolean medic = her.character().getPath().equals("kotoba");
        boolean merchant = her.character().getPath().equals("senryou");
        boolean fox = her.character().getPath().equals("kosaka_akane");
        float lean = upright * (medic ? .83f : 1);
        turn(rig, "UpBody", -lean, 0, 0);
        turn(rig, "UpperBody", -.85f - .75f * breath, 0, 0);
        float look = phase == 4 && response > 0 ? ((state & 32) != 0 ? -27 : 27) * response : (cat ? -12 : 9);
        turn(rig, "AllHead", -3 - 3 * attention - 3 * gesture + breath, look * attention + 2 * slow,
                medic ? 7 * attention : -2 * slow);
        float twitch = Math.max(0, Mth.sin(3.4f * time)) * Math.max(0, Mth.cos(time * .83f));
        turn(rig, "Right_ear", 0, 0, 6 - 6 * attention + twitch * (cat ? 15 : 6));
        turn(rig, "Left_ear", 0, 0, -6 + 6 * attention - 5 * gesture);
        // Compensate parent pitch. Bend the elbows toward the blanket instead of through it.
        for (String arm : SIDES) {
            int side = arm.equals("Right") ? -1 : 1;
            float reach = phase >= 3 ? attention * (merchant ? 26 : fox ? 14 : medic ? 21 : 9) : 0;
            float lift = side < 0 ? 13 * gesture + 12 * response : 0;
            turn(rig, arm + "Arm", lean + 4 + lift + flex * 9, 0, side * (6 + 3 * breath));
            turn(rig, arm + "ForeArm", 7 + reach + lift + flex * 29, side * reach * .7f, -side * reach * .7f);
            turn(rig, arm + "Hand", -5 * flex, 0, side * (4 * slow + 11 * gesture));
        }
        tail(rig, lean, time, cat ? 1 : -1, fox, merchant);
        turn(rig, "RightFoot", (fox ? 4 : 9) * flex, 0, 0);
        turn(rig, "LeftFoot", -4 * flex, 0, 0);
    }

    // Lay the chain along the open side of the mattress. Preserve the model's link lengths
    // and compensate for the parent turning as the torso rises.
    private void tail(Rig rig, float lean, float time, int side, boolean fox, boolean merchant) {
        var root = rig.bone("Tail");
        if (root == null || rig.bone("Tail2") == null) return;
        frame.rotationX(-lean * Mth.DEG_TO_RAD);
        for (int i = 0; i < BEND.length; i++) {
            var bone = rig.bone(TAIL[i]);
            var next = rig.bone(TAIL[i + 1]);
            if (next == null || next.getParent() != bone) return;
            segment.set(next.getPivotX() - bone.getPivotX(), next.getPivotY() - bone.getPivotY(), next.getPivotZ() - bone.getPivotZ());
            if (segment.lengthSquared() < .0001f) return;
            float wave = Mth.sin(time * 1.8f - .42f * i) * (merchant ? 6 : 3) * i / 9;
            float angle = (BEND[i] - (fox ? 12 : 0) + wave) * Mth.DEG_TO_RAD;
            direction.set(side * Mth.cos(angle), -Mth.sin(angle), i < 2 ? (fox ? -.76f : -.48f) : i < 4 ? -.13f : 0);
            frame.transformInverse(direction);
            joint.rotationTo(segment, direction);
            frame.mul(joint).normalize();
            joint.getEulerAnglesZYX(direction);
            bone.updateRotation(direction.x, direction.y, direction.z);
        }
    }

    private static void turn(Rig rig, String name, float pitch, float yaw, float roll) {
        var b = rig.bone(name);
        if (b != null) b.updateRotation(b.getRotX() + pitch * Mth.DEG_TO_RAD, b.getRotY() + yaw * Mth.DEG_TO_RAD,
                b.getRotZ() + roll * Mth.DEG_TO_RAD);
    }
}
