package dev.apoc.mobs.client;

import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * What grows on the special infected, over the body ({@link InfectedModel}), whose parts it names so that they carry it
 * ({@link GrowthLayer}). Written by tools/art (strains.py): change that, not this.
 */
public final class Growths {
    /** The growths by entity type (this mod's). */
    public static final Map<String, Supplier<LayerDefinition>> ALL = Map.ofEntries(
            Map.entry("lunger", Growths::lunger),
            Map.entry("bloater", Growths::bloater),
            Map.entry("festerer", Growths::festerer));

    private Growths() {}

    private static LayerDefinition lunger() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("sac_7", CubeListBuilder.create().texOffs(16, 10).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-2.5F, 0.9F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("sac_1", CubeListBuilder.create().texOffs(20, 0).addBox(-2F, -2F, -2F, 4F, 4F, 4F), PartPose.offset(-1.6F, -4F, -3.4F));
        body.addOrReplaceChild("sac_2", CubeListBuilder.create().texOffs(36, 0).addBox(-2F, -2F, -2F, 4F, 4F, 4F), PartPose.offset(2.4F, -6.4F, -3.4F));
        body.addOrReplaceChild("sac_3", CubeListBuilder.create().texOffs(28, 10).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-0.1F, -8.9F, -3.1F));
        body.addOrReplaceChild("sac_4", CubeListBuilder.create().texOffs(0, 0).addBox(-2.5F, -2.5F, -2.5F, 5F, 5F, 5F), PartPose.offset(-0.5F, -7.5F, 1.9F));
        body.addOrReplaceChild("sac_5", CubeListBuilder.create().texOffs(0, 10).addBox(-2F, -2F, -2F, 4F, 4F, 4F), PartPose.offset(3F, -4.4F, 2F));
        body.addOrReplaceChild("sac_6", CubeListBuilder.create().texOffs(40, 10).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(2.9F, -9.7F, 2.5F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, -12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, -12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static LayerDefinition bloater() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(52, 0).addBox(-5F, -13.5F, -5.5F, 10F, 4F, 9F), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("swell", CubeListBuilder.create().texOffs(0, 0).addBox(-7F, -6.5F, -6F, 14F, 12F, 12F).texOffs(90, 0).addBox(-4F, -3.5F, -6.4F, 8F, 7F, 1F), PartPose.offset(0F, -4F, -2F));
        body.addOrReplaceChild("sac_1", CubeListBuilder.create().texOffs(108, 0).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-5.1F, -7.9F, -7.2F));
        body.addOrReplaceChild("sac_2", CubeListBuilder.create().texOffs(0, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(5.9F, -8.5F, -7.2F));
        body.addOrReplaceChild("sac_3", CubeListBuilder.create().texOffs(12, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(7.7F, -2.5F, -2.5F));
        body.addOrReplaceChild("sac_4", CubeListBuilder.create().texOffs(24, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-7.1F, -2.5F, -0.5F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, -12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, -12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition festerer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-4.5F, -12.5F, 1.6F, 9F, 10F, 6F), PartPose.offset(0F, -12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("sac_6", CubeListBuilder.create().texOffs(32, 16).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(2.1F, -7.5F, 4.1F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("sac_1", CubeListBuilder.create().texOffs(30, 0).addBox(-3F, -3F, -3F, 6F, 6F, 6F), PartPose.offset(-1.6F, -13.4F, 4F));
        body.addOrReplaceChild("sac_2", CubeListBuilder.create().texOffs(0, 16).addBox(-2F, -2F, -2F, 4F, 4F, 4F), PartPose.offset(3.4F, -11F, 6.4F));
        body.addOrReplaceChild("sac_3", CubeListBuilder.create().texOffs(16, 16).addBox(-2F, -2F, -2F, 4F, 4F, 4F), PartPose.offset(0F, -5F, 7.4F));
        body.addOrReplaceChild("sac_4", CubeListBuilder.create().texOffs(44, 16).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(4.1F, -5.1F, 7.1F));
        body.addOrReplaceChild("sac_5", CubeListBuilder.create().texOffs(0, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-3.9F, -7.5F, 5.5F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, -12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, -12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }
}
