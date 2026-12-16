// Adapted from GeckoLib 4.9.6 (https://github.com/bernie-g/geckolib, branch 1.21.1), under the MIT License,
// Copyright (c) 2026 GeckoLib; the licence is in GECKOLIB_LICENSE in this mod's resources. Changed: package renamed;
// only the bone and cube transforms the companion renderer uses.
package dev.apoc.companion.geo.util;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The transforms GeckoLib applies for a bone and for a cube, in its units (a sixteenth of a block). */
public final class RenderUtil {
    private RenderUtil() {}

    public static void translateMatrixToBone(PoseStack poseStack, GeoBone bone) {
        poseStack.translate(-bone.getPosX() / 16f, bone.getPosY() / 16f, bone.getPosZ() / 16f);
    }

    public static void rotateMatrixAroundBone(PoseStack poseStack, GeoBone bone) {
        optionalRotateZYX(poseStack, bone.getRotZ(), bone.getRotY(), bone.getRotX());
    }

    public static void rotateMatrixAroundCube(PoseStack poseStack, GeoCube cube) {
        Vec3 rotation = cube.rotation();
        optionalRotateZYX(poseStack, rotation.z(), rotation.y(), rotation.x());
    }

    public static void scaleMatrixForBone(PoseStack poseStack, GeoBone bone) {
        poseStack.scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
    }

    public static void translateToPivotPoint(PoseStack poseStack, GeoCube cube) {
        Vec3 pivot = cube.pivot();
        poseStack.translate(pivot.x() / 16f, pivot.y() / 16f, pivot.z() / 16f);
    }

    public static void translateToPivotPoint(PoseStack poseStack, GeoBone bone) {
        poseStack.translate(bone.getPivotX() / 16f, bone.getPivotY() / 16f, bone.getPivotZ() / 16f);
    }

    public static void translateAwayFromPivotPoint(PoseStack poseStack, GeoCube cube) {
        Vec3 pivot = cube.pivot();
        poseStack.translate(-pivot.x() / 16f, -pivot.y() / 16f, -pivot.z() / 16f);
    }

    public static void translateAwayFromPivotPoint(PoseStack poseStack, GeoBone bone) {
        poseStack.translate(-bone.getPivotX() / 16f, -bone.getPivotY() / 16f, -bone.getPivotZ() / 16f);
    }

    /** Moves the pose to the bone: its offset, then its rotation and scale about its pivot. */
    public static void prepMatrixForBone(PoseStack poseStack, GeoBone bone) {
        translateMatrixToBone(poseStack, bone);
        if (bone.getRotX() == 0 && bone.getRotY() == 0 && bone.getRotZ() == 0
                && bone.getScaleX() == 1 && bone.getScaleY() == 1 && bone.getScaleZ() == 1) return;
        translateToPivotPoint(poseStack, bone);
        rotateMatrixAroundBone(poseStack, bone);
        scaleMatrixForBone(poseStack, bone);
        translateAwayFromPivotPoint(poseStack, bone);
    }

    /** Turns the pose by a cube's own rotation about its pivot, if it has one. */
    public static void prepMatrixForCube(PoseStack poseStack, GeoCube cube) {
        Vec3 rotation = cube.rotation();
        if (rotation.x() == 0 && rotation.y() == 0 && rotation.z() == 0) return;
        translateToPivotPoint(poseStack, cube);
        rotateMatrixAroundCube(poseStack, cube);
        translateAwayFromPivotPoint(poseStack, cube);
    }

    public static Vec3 arrayToVec(double[] array) {
        double x, y, z;
        if (array.length == 1) {
            x = y = z = array[0];
        } else {
            x = array[0];
            y = array[1];
            z = array[2];
        }
        if (x == 0 && y == 0 && z == 0) return Vec3.ZERO;
        return new Vec3(x, y, z);
    }

    public static boolean isFlatQuad(GeoCube cube, GeoQuad quad) {
        return cube.size().get(quad.direction().getAxis()) == 0;
    }

    /** Whether the normal faces the camera (or forwards, in a screen). */
    public static boolean isFacingCamera(Vector3f normal, Vector3f position) {
        if (RenderSystem.getVertexSorting() == VertexSorting.ORTHOGRAPHIC_Z) return normal.z() >= 0;
        return normal.dot(position) <= 0;
    }

    /** Rotates by z, then y, then x, doing no more work than the angles need. */
    public static void optionalRotateZYX(PoseStack poseStack, double z, double y, double x) {
        if (z == 0 && y == 0 && x == 0) return;
        Quaternionf quat = new Quaternionf();
        if (x == 0 && y == 0) quat.rotationZ((float) z);
        else if (x == 0 && z == 0) quat.rotationY((float) y);
        else if (y == 0 && z == 0) quat.rotationX((float) x);
        else quat.rotationZYX((float) z, (float) y, (float) x);
        poseStack.mulPose(quat);
    }
}
