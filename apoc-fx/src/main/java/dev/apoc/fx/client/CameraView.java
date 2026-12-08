package dev.apoc.fx.client;

import javax.annotation.Nullable;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Applies the director's pose to the camera, once per frame at the end of {@code Camera.setup} (the only place the
 * camera is changed; the frustum, culling, fog and the sound listener all follow from there).
 *
 * <p>While the camera is away from the player's eyes the view is switched to third person, so the hand, the body and
 * every {@code isFirstPerson()} check treat the camera as outside; the player's own setting comes back when the camera
 * returns, when they leave the world, or when they change dimension.
 */
public final class CameraView {
    private static @Nullable CameraType saved;
    private static boolean away;

    private CameraView() {}

    /** What the camera mixin applies: a pose, and whether to draw the player from outside. */
    public record Result(CameraDirector.Pose pose, boolean away) {}

    /** The pose for this frame, or null to keep vanilla's. */
    public static @Nullable Result apply(Entity viewer, CameraDirector.Pose vanilla, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        away = false;
        if (mc.level == null || !CameraDirector.active()) {
            restore();
            return null;
        }
        Vec3 eyes = viewer.getEyePosition(partialTick);
        // The player's own view: the eyes if they were in first person before the shot moved the camera out.
        CameraDirector.Pose own = saved != null && saved.isFirstPerson()
                ? new CameraDirector.Pose(eyes, viewer.getViewYRot(partialTick), viewer.getViewXRot(partialTick))
                : vanilla;
        CameraDirector.Pose pose = CameraDirector.pose(mc.level, own, partialTick);
        if (pose == null) {
            restore();
            return null;
        }
        away = CameraDirector.away(pose, eyes);
        if (away && saved == null && mc.options.getCameraType().isFirstPerson()) {
            saved = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        } else if (!away && saved != null) {
            restore();
        }
        return new Result(pose, away || !mc.options.getCameraType().isFirstPerson());
    }

    /** Whether this frame's camera is away from the player's eyes (no walking bob, no hurt tilt then). */
    public static boolean away() {
        return away;
    }

    /** Gives the player back the camera type they had. */
    public static void restore() {
        if (saved == null) return;
        Minecraft.getInstance().options.setCameraType(saved);
        saved = null;
    }
}
