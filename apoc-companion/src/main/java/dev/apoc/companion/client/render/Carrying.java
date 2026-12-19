package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.geo.cache.object.GeoBone;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Where she is drawn while carried on someone's shoulder (apoc-medical's carrying; the companion spec, 十 第三批 7 and
 * 十二): her {@code AllBody} pivot, her middle, on the carrier's left shoulder, turned as his body is (she faces his back:
 * her clip {@code carried_shoulder} hangs her head and arms down behind him and her legs down his front), between ticks as
 * he moves. Not carried, her own place and facing. In first person her carrier does not see her (she would fill the corner
 * of his eye).
 */
public final class Carrying {
    /** How far to her carrier's left her middle is, and at what share of his height (his shoulder's top). */
    static final double SIDE = 0.3, SHOULDER = 0.81;
    /** Her facing against her carrier's (degrees): turned round, facing his back. */
    static final float TURN = 180;

    private Carrying() {}

    /** Where she is drawn from: her feet, and her body's facing (degrees, as {@code yBodyRot}). */
    public record Frame(double x, double y, double z, float yaw) {}

    /** Who carries her, if anyone: the player she rides. */
    public static @Nullable Player carrier(CompanionEntity her) {
        return her.getVehicle() instanceof Player p ? p : null;
    }

    /** Whether she is not to be drawn: carried by whom the camera is, in first person. */
    public static boolean hidden(CompanionEntity her) {
        Minecraft mc = Minecraft.getInstance();
        Player carrier = carrier(her);
        return carrier != null && carrier == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    /** Whether she lies on a surgery bed (laid there down: lib {@code MedicalApi#onSurgeryBed}), drawn lying along it. */
    public static boolean onBed(CompanionEntity her) {
        return her.getVehicle() != null && dev.apoc.lib.service.MedicalApi.get().onSurgeryBed(her);
    }

    /** How far from the bed's head toward its foot she lies (blocks), and how much lower than its seat. */
    static final double BED_ALONG = 0.6, BED_DOWN = 0.1;

    /** Where she is drawn from at {@code partialTick}, with {@code rig} her outfit's (its {@code AllBody} pivot). */
    public static Frame frame(CompanionEntity her, Rig rig, float partialTick) {
        if (onBed(her)) {
            // Lying along the bed: a little from its seat at the head toward the foot, turned to the foot (her head on the
            // pillow, as {@code act_rest} lies).
            net.minecraft.world.entity.Entity seat = her.getVehicle();
            float yaw = seat.getYRot();
            double rad = yaw * Mth.DEG_TO_RAD;
            return new Frame(seat.getX() + Math.sin(rad) * BED_ALONG, seat.getY() - BED_DOWN, seat.getZ() - Math.cos(rad) * BED_ALONG, yaw + 180);
        }
        Player p = carrier(her);
        if (p == null) {
            return new Frame(Mth.lerp(partialTick, her.xo, her.getX()), Mth.lerp(partialTick, her.yo, her.getY()), Mth.lerp(partialTick, her.zo, her.getZ()),
                    Mth.rotLerp(partialTick, her.yBodyRotO, her.yBodyRot));
        }
        float yaw = Mth.rotLerp(partialTick, p.yBodyRotO, p.yBodyRot);
        double rad = yaw * Mth.DEG_TO_RAD;
        // Facing yaw 0 (south, +z), his left hand is to the east (+x).
        double x = Mth.lerp(partialTick, p.xo, p.getX()) + Math.cos(rad) * SIDE, z = Mth.lerp(partialTick, p.zo, p.getZ()) + Math.sin(rad) * SIDE;
        double y = Mth.lerp(partialTick, p.yo, p.getY()) + p.getBbHeight() * SHOULDER - middle(rig);
        return new Frame(x, y, z, yaw + TURN);
    }

    /** How high her middle ({@code AllBody}'s pivot) is over her feet at rest, in blocks. */
    static double middle(Rig rig) {
        GeoBone body = rig.bone("AllBody");
        return body == null ? 0.65 : body.getPivotY() / 16.0 * CompanionRenderer.SCALE;
    }
}
