package dev.apoc.raid.client.supply;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;

/**
 * The extraction beacon, burning. Written by tools/art (beacon.py): change that, not this.
 *
 * <p>As {@link SupplyCrateModel} is: {@code body}; {@code mast}, {@code ring} (the wide one) and {@code halo} (the narrow),
 * all lying down in the body until {@link LitBeaconRenderer} lifts them.
 */
public final class BeaconModel {
    private static final Set<Direction> SIDES = EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH);

    private BeaconModel() {}

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-5F, -5F, -5F, 10F, 4F, 10F), PartPose.offset(0F, 24F, 0F));
        body.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(48, 0).addBox(-1F, 0F, -0.5F, 2F, 3.6139F, 1F, SIDES), PartPose.offsetAndRotation(0F, -1.4F, -4F, -1.3191F, 0F, 0F));
        body.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(48, 0).addBox(-1F, 0F, -0.5F, 2F, 3.6139F, 1F, SIDES), PartPose.offsetAndRotation(3.4641F, -1.4F, 2F, 1.8225F, -1.0472F, 3.1416F));
        body.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(48, 0).addBox(-1F, 0F, -0.5F, 2F, 3.6139F, 1F, SIDES), PartPose.offsetAndRotation(-3.4641F, -1.4F, 2F, 1.8225F, 1.0472F, 3.1416F));
        root.addOrReplaceChild("mast", CubeListBuilder.create().texOffs(40, 0).addBox(-1F, 0F, -1F, 2F, 6F, 2F), PartPose.offset(0F, 19F, 0F));
        PartDefinition ring = root.addOrReplaceChild("ring", CubeListBuilder.create(), PartPose.offset(0F, 19F, 0F));
        ring.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(6F, 0F, 0F, 1.5708F, 0.3142F, -3.1416F));
        ring.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(4.8541F, 0F, 3.5267F, 1.5708F, 0.9425F, -3.1416F));
        ring.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(1.8541F, 0F, 5.7063F, -1.5708F, 1.5708F, 0F));
        ring.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(-1.8541F, 0F, 5.7063F, -1.5708F, 0.9425F, 0F));
        ring.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(-4.8541F, 0F, 3.5267F, -1.5708F, 0.3142F, 0F));
        ring.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(-6F, 0F, 0F, -1.5708F, -0.3142F, 0F));
        ring.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(-4.8541F, 0F, -3.5267F, -1.5708F, -0.9425F, 0F));
        ring.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(-1.8541F, 0F, -5.7063F, -1.5708F, -1.5708F, 0F));
        ring.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(1.8541F, 0F, -5.7063F, 1.5708F, -0.9425F, 3.1416F));
        ring.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(54, 0).addBox(-0.5F, 0F, -0.5F, 1F, 3.7082F, 1F, SIDES), PartPose.offsetAndRotation(4.8541F, 0F, -3.5267F, 1.5708F, -0.3142F, 3.1416F));
        PartDefinition halo = root.addOrReplaceChild("halo", CubeListBuilder.create(), PartPose.offset(0F, 19F, 0F));
        halo.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(3.5F, 0F, 0F, 1.5708F, 0.3927F, -3.1416F));
        halo.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(2.4749F, 0F, 2.4749F, 1.5708F, 1.1781F, -3.1416F));
        halo.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(0F, 0F, 3.5F, -1.5708F, 1.1781F, 0F));
        halo.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(-2.4749F, 0F, 2.4749F, -1.5708F, 0.3927F, 0F));
        halo.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(-3.5F, 0F, 0F, -1.5708F, -0.3927F, 0F));
        halo.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(-2.4749F, 0F, -2.4749F, -1.5708F, -1.1781F, 0F));
        halo.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(0F, 0F, -3.5F, 1.5708F, -1.1781F, 3.1416F));
        halo.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(58, 0).addBox(-0.5F, 0F, -0.5F, 1F, 2.6788F, 1F, SIDES), PartPose.offsetAndRotation(2.4749F, 0F, -2.4749F, 1.5708F, -0.3927F, 3.1416F));
        return LayerDefinition.create(mesh, 128, 128);
    }
}
