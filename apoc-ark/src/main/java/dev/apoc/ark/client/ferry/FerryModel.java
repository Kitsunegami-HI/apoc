package dev.apoc.ark.client.ferry;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * The ferry's shape: a placeholder, until the art is done (#222). As vanilla's entity models are: its nose towards -z,
 * its left towards +x, the ground at y = 24, the origin over the middle of the pad. It is modelled standing, its doors and
 * ramp shut. {@link FerryRenderer} moves the parts it finds by these names, wherever they hang: {@code ring_left},
 * {@code ring_right}, {@code thruster_left}, {@code thruster_right}, {@code door_left}, {@code door_right}, {@code ramp}
 * and every {@code leg_*}.
 */
public final class FerryModel {
    /** Where on the placeholder's sheet its colours are: the hull, the dark parts, what glows. */
    private static final int HULL = 0, DARK = 256, GLOW = 384;

    private FerryModel() {}

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, HULL).addBox(-20, 12, -48, 40, 2, 100) // floor
                .texOffs(0, HULL).addBox(-20, -30, -48, 40, 3, 100) // roof
                .texOffs(0, HULL).addBox(18, -27, -48, 2, 39, 28).addBox(18, -27, 6, 2, 39, 46) // left side
                .texOffs(0, HULL).addBox(-20, -27, -48, 2, 39, 28).addBox(-20, -27, 6, 2, 39, 46) // right side
                .texOffs(0, HULL).addBox(-17, -24, -60, 34, 36, 12).addBox(-12, -10, -66, 24, 18, 6) // nose
                .texOffs(0, DARK).addBox(-18, -32, -40, 36, 2, 70) // back
                .texOffs(0, DARK).addBox(-2, -44, 34, 4, 14, 18), // fin
                PartPose.ZERO);
        root.addOrReplaceChild("window", CubeListBuilder.create()
                .texOffs(0, GLOW).addBox(-14, -20, -60.5f, 28, 12, 1), PartPose.ZERO);
        root.addOrReplaceChild("crystal", CubeListBuilder.create()
                .texOffs(0, GLOW).addBox(-4, -40, -4, 8, 12, 8), PartPose.rotation(0, (float) Math.PI / 4, 0));
        side(root, "left", 1);
        side(root, "right", -1);
        root.addOrReplaceChild("ramp", CubeListBuilder.create()
                .texOffs(0, HULL).addBox(-18, -38, 0, 36, 38, 2), PartPose.offset(0, 12, 52));
        for (int x : new int[] {-1, 1}) {
            for (int z : new int[] {-1, 1}) {
                root.addOrReplaceChild("leg_" + (z < 0 ? "front_" : "back_") + (x > 0 ? "left" : "right"), CubeListBuilder.create()
                        .texOffs(0, DARK).addBox(-2, -4, -2, 4, 12, 4).addBox(-4, 8, -4, 8, 2, 8), PartPose.offset(x * 16, 14, z * 36));
            }
        }
        return LayerDefinition.create(mesh, 512, 512);
    }

    /** The wing, thruster and door of one side: {@code x} is 1 for the left. */
    private static void side(PartDefinition root, String name, int x) {
        root.addOrReplaceChild("wing_" + name, CubeListBuilder.create()
                .texOffs(0, HULL).addBox(x > 0 ? 20 : -48, -22, -12, 28, 4, 24), PartPose.ZERO);
        PartDefinition thruster = root.addOrReplaceChild("thruster_" + name, CubeListBuilder.create()
                .texOffs(0, DARK).addBox(-10, -10, -14, 20, 16, 28), PartPose.offset(x * 58, -20, 0));
        thruster.addOrReplaceChild("ring_" + name, CubeListBuilder.create()
                .texOffs(0, GLOW).addBox(-14, -1, -14, 28, 2, 2).addBox(-14, -1, 12, 28, 2, 2)
                .addBox(-14, -1, -12, 2, 2, 24).addBox(12, -1, -12, 2, 2, 24), PartPose.offset(0, 10, 0));
        root.addOrReplaceChild("door_" + name, CubeListBuilder.create()
                .texOffs(0, DARK).addBox(-1, -27, -20, 2, 39, 26), PartPose.offset(x * 19, 0, 0));
    }
}
