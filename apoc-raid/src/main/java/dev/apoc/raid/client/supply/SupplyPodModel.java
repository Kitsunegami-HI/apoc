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
 * The ark's supply pod. Written by tools/art (supply_pod.py): change that, not this.
 *
 * <p>As {@link SupplyCrateModel} is: {@code pod}; {@code band}, painted in greys, to be tinted; {@code lid}, hinged at the
 * back ({@code xRot}).
 */
public final class SupplyPodModel {
    private static final Set<Direction> SIDES = EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH);
    private static final Set<Direction> FRONT = EnumSet.of(Direction.NORTH);
    private static final Set<Direction> BACK = EnumSet.of(Direction.SOUTH);

    private SupplyPodModel() {}

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition pod = root.addOrReplaceChild("pod", CubeListBuilder.create().texOffs(0, 23).addBox(-7.5F, -18.5F, -11F, 15F, 14F, 1F, FRONT).texOffs(32, 23).addBox(-7.5F, -18.5F, -11.3F, 15F, 14F, 1F, BACK).texOffs(14, 68).addBox(-9F, -15F, -7F, 9F, 6F, 8F, EnumSet.of(Direction.DOWN, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH)).texOffs(48, 68).addBox(1F, -14F, -7F, 8F, 5F, 7F, EnumSet.of(Direction.DOWN, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH)).texOffs(78, 68).addBox(-6F, -13F, 2F, 13F, 4F, 7F, EnumSet.of(Direction.DOWN, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH)).texOffs(96, 117).addBox(-13.5F, -1F, -13.5F, 4F, 1F, 4F).texOffs(64, 111).addBox(-6.5F, -3F, -6.5F, 3F, 2.5F, 3F).texOffs(96, 117).addBox(-13.5F, -1F, 9.5F, 4F, 1F, 4F).texOffs(64, 111).addBox(-6.5F, -3F, 3.5F, 3F, 2.5F, 3F).texOffs(96, 117).addBox(9.5F, -1F, -13.5F, 4F, 1F, 4F).texOffs(64, 111).addBox(3.5F, -3F, -6.5F, 3F, 2.5F, 3F).texOffs(96, 117).addBox(9.5F, -1F, 9.5F, 4F, 1F, 4F).texOffs(64, 111).addBox(3.5F, -3F, 3.5F, 3F, 2.5F, 3F), PartPose.offset(0F, 24F, 0F));
        pod.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(64, 104).addBox(0F, 0F, 0F, 15F, 5F, 1F, FRONT), PartPose.offsetAndRotation(-7.5F, -5.2678F, -11.2678F, 0.7854F, 0F, 0F));
        pod.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(-7F, -4.5F, -11F, 0F, -0.5667F, 3.1416F));
        pod.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(90, 0).addBox(-1F, 0F, -1F, 2F, 14F, 2F, SIDES), PartPose.offsetAndRotation(-7F, -17.5F, -11F, -1.5708F, -1.5708F, 0F));
        pod.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(30, 53).addBox(0F, 0F, 0F, 6F, 14F, 1F, FRONT), PartPose.offsetAndRotation(6.8787F, -18.5F, -11.1213F, 0F, -0.7854F, 0F));
        pod.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(44, 53).addBox(0F, 0F, 0F, 6F, 14F, 1F, BACK), PartPose.offsetAndRotation(7.0908F, -18.5F, -11.3335F, 0F, -0.7854F, 0F));
        pod.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(0, 104).addBox(0F, 0F, 0F, 7F, 6F, 1F, FRONT), PartPose.offsetAndRotation(6.8926F, -5.441F, -11.8424F, 0.8672F, -0.7854F, 0F));
        pod.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(7F, -4.5F, -11F, 0F, 0.5667F, -3.1416F));
        pod.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(120, 94).addBox(-1F, 0F, -1F, 2F, 5.6569F, 2F, SIDES), PartPose.offsetAndRotation(7F, -17.8F, -11F, 1.5708F, -0.7854F, 3.1416F));
        pod.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(64, 23).addBox(0F, 0F, 0F, 15F, 14F, 1F, FRONT), PartPose.offsetAndRotation(11F, -18.5F, -7.5F, 0F, -1.5708F, 0F));
        pod.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(96, 23).addBox(0F, 0F, 0F, 15F, 14F, 1F, BACK), PartPose.offsetAndRotation(11.3F, -18.5F, -7.5F, 0F, -1.5708F, 0F));
        pod.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(96, 104).addBox(0F, 0F, 0F, 15F, 5F, 1F, FRONT), PartPose.offsetAndRotation(11.2678F, -5.2678F, -7.5F, 0.7854F, -1.5708F, 0F));
        pod.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(11F, -4.5F, -7F, 0F, 1.0041F, -3.1416F));
        pod.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(90, 0).addBox(-1F, 0F, -1F, 2F, 14F, 2F, SIDES), PartPose.offsetAndRotation(11F, -17.5F, -7F, 1.5708F, 0F, 3.1416F));
        pod.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(58, 53).addBox(0F, 0F, 0F, 6F, 14F, 1F, FRONT), PartPose.offsetAndRotation(11.1213F, -18.5F, 6.8787F, -3.1416F, -0.7854F, 3.1416F));
        pod.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(72, 53).addBox(0F, 0F, 0F, 6F, 14F, 1F, BACK), PartPose.offsetAndRotation(11.3335F, -18.5F, 7.0908F, -3.1416F, -0.7854F, 3.1416F));
        pod.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(16, 104).addBox(0F, 0F, 0F, 7F, 6F, 1F, FRONT), PartPose.offsetAndRotation(11.8424F, -5.441F, 6.8926F, -2.2744F, -0.7854F, 3.1416F));
        pod.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(11F, -4.5F, 7F, 3.1416F, 1.0041F, 0F));
        pod.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(120, 94).addBox(-1F, 0F, -1F, 2F, 5.6569F, 2F, SIDES), PartPose.offsetAndRotation(11F, -17.8F, 7F, 1.5708F, 0.7854F, -3.1416F));
        pod.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(0, 38).addBox(0F, 0F, 0F, 15F, 14F, 1F, FRONT), PartPose.offsetAndRotation(7.5F, -18.5F, 11F, -3.1416F, 0F, 3.1416F));
        pod.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(32, 38).addBox(0F, 0F, 0F, 15F, 14F, 1F, BACK), PartPose.offsetAndRotation(7.5F, -18.5F, 11.3F, -3.1416F, 0F, 3.1416F));
        pod.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(0, 111).addBox(0F, 0F, 0F, 15F, 5F, 1F, FRONT), PartPose.offsetAndRotation(7.5F, -5.2678F, 11.2678F, -2.3562F, 0F, 3.1416F));
        pod.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(7F, -4.5F, 11F, 3.1416F, 0.5667F, 0F));
        pod.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(90, 0).addBox(-1F, 0F, -1F, 2F, 14F, 2F, SIDES), PartPose.offsetAndRotation(7F, -17.5F, 11F, -1.5708F, 1.5708F, 0F));
        pod.addOrReplaceChild("p24", CubeListBuilder.create().texOffs(86, 53).addBox(0F, 0F, 0F, 6F, 14F, 1F, FRONT), PartPose.offsetAndRotation(-6.8787F, -18.5F, 11.1213F, 3.1416F, 0.7854F, 3.1416F));
        pod.addOrReplaceChild("p25", CubeListBuilder.create().texOffs(100, 53).addBox(0F, 0F, 0F, 6F, 14F, 1F, BACK), PartPose.offsetAndRotation(-7.0908F, -18.5F, 11.3335F, 3.1416F, 0.7854F, 3.1416F));
        pod.addOrReplaceChild("p26", CubeListBuilder.create().texOffs(32, 104).addBox(0F, 0F, 0F, 7F, 6F, 1F, FRONT), PartPose.offsetAndRotation(-6.8926F, -5.441F, 11.8424F, -2.2744F, 0.7854F, 3.1416F));
        pod.addOrReplaceChild("p27", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(-7F, -4.5F, 11F, 3.1416F, -0.5667F, 0F));
        pod.addOrReplaceChild("p28", CubeListBuilder.create().texOffs(120, 94).addBox(-1F, 0F, -1F, 2F, 5.6569F, 2F, SIDES), PartPose.offsetAndRotation(-7F, -17.8F, 11F, -1.5708F, 0.7854F, 0F));
        pod.addOrReplaceChild("p29", CubeListBuilder.create().texOffs(64, 38).addBox(0F, 0F, 0F, 15F, 14F, 1F, FRONT), PartPose.offsetAndRotation(-11F, -18.5F, 7.5F, 0F, 1.5708F, 0F));
        pod.addOrReplaceChild("p30", CubeListBuilder.create().texOffs(96, 38).addBox(0F, 0F, 0F, 15F, 14F, 1F, BACK), PartPose.offsetAndRotation(-11.3F, -18.5F, 7.5F, 0F, 1.5708F, 0F));
        pod.addOrReplaceChild("p31", CubeListBuilder.create().texOffs(32, 111).addBox(0F, 0F, 0F, 15F, 5F, 1F, FRONT), PartPose.offsetAndRotation(-11.2678F, -5.2678F, 7.5F, 0.7854F, 1.5708F, 0F));
        pod.addOrReplaceChild("p32", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(-11F, -4.5F, 7F, 3.1416F, -1.0041F, 0F));
        pod.addOrReplaceChild("p33", CubeListBuilder.create().texOffs(90, 0).addBox(-1F, 0F, -1F, 2F, 14F, 2F, SIDES), PartPose.offsetAndRotation(-11F, -17.5F, 7F, -1.5708F, 0F, 0F));
        pod.addOrReplaceChild("p34", CubeListBuilder.create().texOffs(114, 53).addBox(0F, 0F, 0F, 6F, 14F, 1F, FRONT), PartPose.offsetAndRotation(-11.1213F, -18.5F, -6.8787F, 0F, 0.7854F, 0F));
        pod.addOrReplaceChild("p35", CubeListBuilder.create().texOffs(0, 68).addBox(0F, 0F, 0F, 6F, 14F, 1F, BACK), PartPose.offsetAndRotation(-11.3335F, -18.5F, -7.0908F, 0F, 0.7854F, 0F));
        pod.addOrReplaceChild("p36", CubeListBuilder.create().texOffs(48, 104).addBox(0F, 0F, 0F, 7F, 6F, 1F, FRONT), PartPose.offsetAndRotation(-11.8424F, -5.441F, -6.8926F, 0.8672F, 0.7854F, 0F));
        pod.addOrReplaceChild("p37", CubeListBuilder.create().texOffs(82, 0).addBox(-1F, 0F, -1F, 2F, 13.5F, 2F, SIDES), PartPose.offsetAndRotation(-11F, -4.5F, -7F, 0F, -1.0041F, 3.1416F));
        pod.addOrReplaceChild("p38", CubeListBuilder.create().texOffs(120, 94).addBox(-1F, 0F, -1F, 2F, 5.6569F, 2F, SIDES), PartPose.offsetAndRotation(-11F, -17.8F, -7F, -1.5708F, -0.7854F, 0F));
        pod.addOrReplaceChild("p39", CubeListBuilder.create().texOffs(46, 0).addBox(0F, 0F, 0F, 17F, 17F, 1F, FRONT), PartPose.offsetAndRotation(-8.5F, -2F, -8.5F, 1.5708F, 0F, 0F));
        pod.addOrReplaceChild("p40", CubeListBuilder.create().texOffs(0, 0).addBox(0F, 0F, 0F, 22F, 22F, 1F, FRONT), PartPose.offsetAndRotation(-11F, -9F, 11F, -1.5708F, 0F, 0F));
        pod.addOrReplaceChild("p41", CubeListBuilder.create().texOffs(108, 94).addBox(-1F, 0F, -1F, 2F, 7.2284F, 2F, SIDES), PartPose.offsetAndRotation(-7.5F, -5.5F, -7.5F, -0.8988F, 0.7854F, 0F));
        pod.addOrReplaceChild("p42", CubeListBuilder.create().texOffs(108, 94).addBox(-1F, 0F, -1F, 2F, 7.2284F, 2F, SIDES), PartPose.offsetAndRotation(-7.5F, -5.5F, 7.5F, 2.2428F, 0.7854F, 3.1416F));
        pod.addOrReplaceChild("p43", CubeListBuilder.create().texOffs(108, 94).addBox(-1F, 0F, -1F, 2F, 7.2284F, 2F, SIDES), PartPose.offsetAndRotation(7.5F, -5.5F, -7.5F, -0.8988F, -0.7854F, 0F));
        pod.addOrReplaceChild("p44", CubeListBuilder.create().texOffs(108, 94).addBox(-1F, 0F, -1F, 2F, 7.2284F, 2F, SIDES), PartPose.offsetAndRotation(7.5F, -5.5F, 7.5F, 2.2428F, -0.7854F, 3.1416F));
        PartDefinition band = root.addOrReplaceChild("band", CubeListBuilder.create().texOffs(76, 111).addBox(-7.5F, -17F, -11.6F, 15F, 4F, 1F, FRONT), PartPose.offset(0F, 24F, 0F));
        band.addOrReplaceChild("p45", CubeListBuilder.create().texOffs(112, 117).addBox(0F, 0F, 0F, 7F, 4F, 1F, FRONT), PartPose.offsetAndRotation(7.0001F, -17F, -11.9499F, 0F, -0.7854F, 0F));
        band.addOrReplaceChild("p46", CubeListBuilder.create().texOffs(0, 117).addBox(0F, 0F, 0F, 15F, 4F, 1F, FRONT), PartPose.offsetAndRotation(11.6F, -17F, -7.5F, 0F, -1.5708F, 0F));
        band.addOrReplaceChild("p47", CubeListBuilder.create().texOffs(0, 122).addBox(0F, 0F, 0F, 7F, 4F, 1F, FRONT), PartPose.offsetAndRotation(11.9499F, -17F, 7.0001F, -3.1416F, -0.7854F, 3.1416F));
        band.addOrReplaceChild("p48", CubeListBuilder.create().texOffs(32, 117).addBox(0F, 0F, 0F, 15F, 4F, 1F, FRONT), PartPose.offsetAndRotation(7.5F, -17F, 11.6F, -3.1416F, 0F, 3.1416F));
        band.addOrReplaceChild("p49", CubeListBuilder.create().texOffs(16, 122).addBox(0F, 0F, 0F, 7F, 4F, 1F, FRONT), PartPose.offsetAndRotation(-7.0001F, -17F, 11.9499F, 3.1416F, 0.7854F, 3.1416F));
        band.addOrReplaceChild("p50", CubeListBuilder.create().texOffs(64, 117).addBox(0F, 0F, 0F, 15F, 4F, 1F, FRONT), PartPose.offsetAndRotation(-11.6F, -17F, 7.5F, 0F, 1.5708F, 0F));
        band.addOrReplaceChild("p51", CubeListBuilder.create().texOffs(32, 122).addBox(0F, 0F, 0F, 7F, 4F, 1F, FRONT), PartPose.offsetAndRotation(-11.9499F, -17F, -7.0001F, 0F, 0.7854F, 0F));
        PartDefinition lid = root.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(48, 122).addBox(-1.5F, -7F, -12.5F, 3F, 2F, 3F), PartPose.offset(0F, 6F, 11F));
        lid.addOrReplaceChild("p52", CubeListBuilder.create().texOffs(72, 83).addBox(0F, 0F, 0F, 17F, 9F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(-8.5F, -5.5004F, -16.8134F, -0.941F, 0F, 0F));
        lid.addOrReplaceChild("p53", CubeListBuilder.create().texOffs(0, 83).addBox(0F, 0F, 0F, 8F, 10F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(1.8592F, -5.496F, -18.5161F, -1.0131F, -0.7854F, 0F));
        lid.addOrReplaceChild("p54", CubeListBuilder.create().texOffs(0, 94).addBox(0F, 0F, 0F, 17F, 9F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(5.8134F, -5.5004F, -19.5F, -0.941F, -1.5708F, 0F));
        lid.addOrReplaceChild("p55", CubeListBuilder.create().texOffs(18, 83).addBox(0F, 0F, 0F, 8F, 10F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(7.5161F, -5.496F, -9.1408F, 2.1285F, -0.7854F, 3.1416F));
        lid.addOrReplaceChild("p56", CubeListBuilder.create().texOffs(36, 94).addBox(0F, 0F, 0F, 17F, 9F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(8.5F, -5.5004F, -5.1866F, 2.2006F, 0F, 3.1416F));
        lid.addOrReplaceChild("p57", CubeListBuilder.create().texOffs(36, 83).addBox(0F, 0F, 0F, 8F, 10F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(-1.8592F, -5.496F, -3.4839F, 2.1285F, 0.7854F, 3.1416F));
        lid.addOrReplaceChild("p58", CubeListBuilder.create().texOffs(72, 94).addBox(0F, 0F, 0F, 17F, 9F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(-5.8134F, -5.5004F, -2.5F, -0.941F, 1.5708F, 0F));
        lid.addOrReplaceChild("p59", CubeListBuilder.create().texOffs(54, 83).addBox(0F, 0F, 0F, 8F, 10F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(-7.5161F, -5.496F, -12.8592F, -1.0131F, 0.7854F, 0F));
        lid.addOrReplaceChild("p60", CubeListBuilder.create().texOffs(0, 53).addBox(0F, 0F, 0F, 14F, 14F, 1F, EnumSet.of(Direction.NORTH, Direction.SOUTH)), PartPose.offsetAndRotation(-7F, -5F, -4F, -1.5708F, 0F, 0F));
        lid.addOrReplaceChild("p61", CubeListBuilder.create().texOffs(116, 94).addBox(-0.5F, 0F, -0.5F, 1F, 8F, 1F, SIDES), PartPose.offsetAndRotation(4.5F, -5F, -6.5F, 3.1416F, 1.5708F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }
}
