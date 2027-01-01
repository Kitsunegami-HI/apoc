package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Together.Pose;
import net.minecraft.world.phys.Vec3;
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

    /**
     * Where she is drawn from: her feet, and her body's facing (degrees, as {@code yBodyRot}). Lying in a bed ({@code lying}),
     * her feet are toward its foot and {@code yaw} is the turn (degrees, about y) that points her head along the bed to its
     * pillow; she is then laid on her back (a quarter turn about x first).
     */
    public record Frame(double x, double y, double z, float yaw, boolean lying) {
        Frame(double x, double y, double z, float yaw) {
            this(x, y, z, yaw, false);
        }
    }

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

    /** Whether she lies in a bed ({@link CompanionEntity#bed}): drawn on her back along it. */
    public static boolean inBed(CompanionEntity her) {
        return her.bed() != null;
    }

    /** The mattress's top over the bed's block (both beds are nine sixteenths high), her back a little over it (blocks). */
    static final double MATTRESS = 9 / 16.0, BACK = 0.08;
    /** How far her head's top is from the middle of the bed's head block, toward its head end (blocks). */
    static final double PILLOW = 0.3;

    /** Where she is drawn from at {@code partialTick}, with {@code rig} her outfit's (its {@code AllBody} pivot). */
    public static Frame frame(CompanionEntity her, Rig rig, float partialTick) {
        CompanionEntity.InBed bed = her.bed();
        if (bed != null && com.mojang.blaze3d.systems.RenderSystem.getVertexSorting()
                != com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z) {
            // On her back along the bed, her head at the pillow, in the middle of it, as one sleeping lies.
            net.minecraft.core.Direction toHead = bed.toHead();
            double along = PILLOW - height(rig);
            float turn = (float) Math.toDegrees(Math.atan2(toHead.getStepX(), toHead.getStepZ()));
            return new Frame(bed.head().getX() + 0.5 + toHead.getStepX() * along, bed.head().getY() + MATTRESS + BACK,
                    bed.head().getZ() + 0.5 + toHead.getStepZ() * along, turn, true);
        }
        Player p = carrier(her);
        Pose pair = her.togetherPose();
        if (p == null && pair.paired() && her.getOwner() instanceof Player owner && !her.isPassenger()) {
            float yaw = Mth.rotLerp(partialTick, owner.yBodyRotO, owner.yBodyRot);
            Vec3 at = pair.spot(owner.getPosition(partialTick), yaw);
            Vec3 feet = her.getPosition(partialTick);
            // Never move a distant model onto the player, including during a delayed dismount packet.
            if (at.distanceToSqr(feet) < .64) {
                float turn = switch (pair) { case HUG, PAT, EAR, CHEEK, CUP -> 180; case PILLOW, RUB -> 180;
                    case CURL -> her.character().getPath().equals("uzuki_akari") ? 180 : 9;
                    case DANCE -> 180; case SNUG -> 88;
                    case NEST -> 104; case LAP -> -90; case LINGER -> 117;
                    case BRUSH -> 3; case PARADE -> 180; case OFFER -> 157; case TAIL -> 18; case LEAN -> 14; default -> 0; };
                return new Frame(at.x, feet.y, at.z, yaw + turn);
            }
        }
        if (p == null) {
            return new Frame(Mth.lerp(partialTick, her.xo, her.getX()), Mth.lerp(partialTick, her.yo, her.getY()), Mth.lerp(partialTick, her.zo, her.getZ()),
                    Mth.rotLerp(partialTick, her.yBodyRotO, her.yBodyRot));
        }
        float yaw = Mth.rotLerp(partialTick, p.yBodyRotO, p.yBodyRot);
        if (pair == Pose.CRADLE && !her.downed() && !her.limp()) {
            Vec3 at = cradle(p.getPosition(partialTick), yaw, p.getBbHeight(), middle(rig));
            return new Frame(at.x, at.y, at.z, yaw + 88);
        }
        double rad = yaw * Mth.DEG_TO_RAD;
        // Facing yaw 0 (south, +z), his left hand is to the east (+x).
        double x = Mth.lerp(partialTick, p.xo, p.getX()) + Math.cos(rad) * SIDE, z = Mth.lerp(partialTick, p.zo, p.getZ()) + Math.sin(rad) * SIDE;
        double y = Mth.lerp(partialTick, p.yo, p.getY()) + p.getBbHeight() * SHOULDER - middle(rig);
        return new Frame(x, y, z, yaw + TURN);
    }

    static Vec3 cradle(Vec3 feet, float yaw, float height, double middle) {
        double rad = yaw * Mth.DEG_TO_RAD;
        return feet.add(-Math.sin(rad) * .44, height - .77 - middle, Math.cos(rad) * .44);
    }

    /** How tall she is at rest, her head's top over her feet (blocks): twice her middle's height, near enough. */
    static double height(Rig rig) {
        GeoBone head = rig.bone("AllHead");
        return head == null ? 2 * middle(rig) : head.getPivotY() / 16.0 * CompanionRenderer.SCALE + 0.3;
    }

    /** How high her middle ({@code AllBody}'s pivot) is over her feet at rest, in blocks. */
    static double middle(Rig rig) {
        GeoBone body = rig.bone("AllBody");
        return body == null ? 0.65 : body.getPivotY() / 16.0 * CompanionRenderer.SCALE;
    }
}
