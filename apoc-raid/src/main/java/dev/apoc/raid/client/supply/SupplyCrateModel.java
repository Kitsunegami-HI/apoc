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
 * The survivors' supply crate. Written by tools/art (supply.py): change that, not this.
 *
 * <p>As vanilla's entity models are: its front towards -z, the ground at y = 24. {@link SupplyCrateRenderer} moves its
 * parts by name: {@code crate}; {@code lid}, hinged at the back ({@code xRot}); {@code parachute}, held by the lid, in the
 * air; {@code cloth}, the parachute on the ground beside it.
 */
public final class SupplyCrateModel {
    private static final Set<Direction> SIDES = EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH);
    private static final Set<Direction> FRONT = EnumSet.of(Direction.NORTH);

    private SupplyCrateModel() {}

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("crate", CubeListBuilder.create().texOffs(440, 0).addBox(-11F, -2F, -10F, 3F, 2F, 20F).texOffs(392, 0).addBox(-2F, -2F, -10F, 4F, 2F, 20F).texOffs(440, 0).addBox(8F, -2F, -10F, 3F, 2F, 20F).texOffs(46, 73).addBox(-11F, -4F, -9F, 22F, 2F, 18F).texOffs(234, 113).addBox(-12F, -17F, -10F, 24F, 13F, 1F, EnumSet.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH)).texOffs(284, 113).addBox(-12F, -17F, 9F, 24F, 13F, 1F, EnumSet.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH)).texOffs(4, 0).addBox(11F, -17F, -9F, 1F, 13F, 18F, EnumSet.of(Direction.DOWN, Direction.WEST, Direction.EAST)).texOffs(42, 0).addBox(-12F, -17F, -9F, 1F, 13F, 18F, EnumSet.of(Direction.DOWN, Direction.WEST, Direction.EAST)).texOffs(52, 95).addBox(-12.3F, -16.7F, -10.5F, 3F, 14.7F, 3F).addBox(-12.3F, -16.7F, 7.5F, 3F, 14.7F, 3F).addBox(9.3F, -16.7F, -10.5F, 3F, 14.7F, 3F).addBox(9.3F, -16.7F, 7.5F, 3F, 14.7F, 3F).texOffs(222, 113).addBox(-7F, -17F, -10.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST)).texOffs(228, 113).addBox(-7F, -17F, 9.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.EAST, Direction.SOUTH)).texOffs(222, 113).addBox(5F, -17F, -10.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST)).texOffs(228, 113).addBox(5F, -17F, 9.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.EAST, Direction.SOUTH)), PartPose.offset(0F, 24F, 0F));
        root.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(84, 0).addBox(-12.5F, -2F, -20.5F, 25F, 2F, 21F).texOffs(426, 73).addBox(-11F, -3F, -19.5F, 3F, 1F, 19F).addBox(8F, -3F, -19.5F, 3F, 1F, 19F).texOffs(0, 73).addBox(-7F, -2.35F, -20.8F, 2F, 1F, 21F, EnumSet.of(Direction.DOWN, Direction.NORTH)).texOffs(224, 129).addBox(-7.5F, -1.7F, -21.2F, 3F, 2.7F, 1F).texOffs(0, 73).addBox(5F, -2.35F, -20.8F, 2F, 1F, 21F, EnumSet.of(Direction.DOWN, Direction.NORTH)).texOffs(224, 129).addBox(4.5F, -1.7F, -21.2F, 3F, 2.7F, 1F).texOffs(232, 129).addBox(-12F, -3.5F, -20F, 2F, 1.5F, 2F).addBox(-12F, -3.5F, -2F, 2F, 1.5F, 2F).addBox(10F, -3.5F, -20F, 2F, 1.5F, 2F).addBox(10F, -3.5F, -2F, 2F, 1.5F, 2F), PartPose.offset(0F, 7F, 10F));
        PartDefinition parachute = root.addOrReplaceChild("parachute", CubeListBuilder.create(), PartPose.offset(0F, 4F, 0F));
        parachute.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(176, 0).addBox(0F, 0F, 0F, 17F, 22F, 1F, FRONT), PartPose.offsetAndRotation(-6.2943F, -107.7796F, -9.3509F, -1.2723F, -0.2618F, 0F));
        parachute.addOrReplaceChild("p2", CubeListBuilder.create().mirror().texOffs(176, 0).addBox(-17F, 0F, 0F, 17F, 22F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(6.2943F, -107.7796F, -9.3509F, -1.2723F, 0.2618F, 0F));
        parachute.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(126, 73).addBox(0F, 0F, 0F, 24F, 19F, 1F, FRONT), PartPose.offsetAndRotation(-4.7143F, -102.3071F, -28.7704F, -0.867F, -0.2618F, 0F));
        parachute.addOrReplaceChild("p4", CubeListBuilder.create().mirror().texOffs(126, 73).addBox(-24F, 0F, 0F, 24F, 19F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(4.7143F, -102.3071F, -28.7704F, -0.867F, 0.2618F, 0F));
        parachute.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(64, 95).addBox(0F, 0F, 0F, 26F, 16F, 1F, FRONT), PartPose.offsetAndRotation(-2.2417F, -91.94F, -41.862F, -0.3173F, -0.2618F, 0F));
        parachute.addOrReplaceChild("p6", CubeListBuilder.create().mirror().texOffs(64, 95).addBox(-26F, 0F, 0F, 26F, 16F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(2.2417F, -91.94F, -41.862F, -0.3173F, 0.2618F, 0F));
        parachute.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(212, 0).addBox(0F, 0F, 0F, 17F, 22F, 1F, FRONT), PartPose.offsetAndRotation(-0.5884F, -108.6398F, -11.4324F, -1.2723F, -0.7854F, 0F));
        parachute.addOrReplaceChild("p8", CubeListBuilder.create().mirror().texOffs(212, 0).addBox(-17F, 0F, 0F, 17F, 22F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(0.5884F, -108.6398F, -11.4324F, -1.2723F, 0.7854F, 0F));
        parachute.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(176, 73).addBox(0F, 0F, 0F, 24F, 19F, 1F, FRONT), PartPose.offsetAndRotation(10.7143F, -102.9933F, -27.6848F, -0.867F, -0.7854F, 0F));
        parachute.addOrReplaceChild("p10", CubeListBuilder.create().mirror().texOffs(176, 73).addBox(-24F, 0F, 0F, 24F, 19F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-10.7143F, -102.9933F, -27.6848F, -0.867F, 0.7854F, 0F));
        parachute.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(118, 95).addBox(0F, 0F, 0F, 26F, 16F, 1F, FRONT), PartPose.offsetAndRotation(19.5943F, -92.2208F, -37.979F, -0.3173F, -0.7854F, 0F));
        parachute.addOrReplaceChild("p12", CubeListBuilder.create().mirror().texOffs(118, 95).addBox(-26F, 0F, 0F, 26F, 16F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-19.5943F, -92.2208F, -37.979F, -0.3173F, 0.7854F, 0F));
        parachute.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(248, 0).addBox(0F, 0F, 0F, 17F, 22F, 1F, FRONT), PartPose.offsetAndRotation(4.951F, -107.7796F, -10.1265F, -1.2723F, -1.309F, 0F));
        parachute.addOrReplaceChild("p14", CubeListBuilder.create().mirror().texOffs(248, 0).addBox(-17F, 0F, 0F, 17F, 22F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-4.951F, -107.7796F, -10.1265F, -1.2723F, 1.309F, 0F));
        parachute.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(226, 73).addBox(0F, 0F, 0F, 24F, 19F, 1F, FRONT), PartPose.offsetAndRotation(22.5587F, -102.3071F, -18.4679F, -0.867F, -1.309F, 0F));
        parachute.addOrReplaceChild("p16", CubeListBuilder.create().mirror().texOffs(226, 73).addBox(-24F, 0F, 0F, 24F, 19F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-22.5587F, -102.3071F, -18.4679F, -0.867F, 1.309F, 0F));
        parachute.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(172, 95).addBox(0F, 0F, 0F, 26F, 16F, 1F, FRONT), PartPose.offsetAndRotation(35.1327F, -91.94F, -22.8724F, -0.3173F, -1.309F, 0F));
        parachute.addOrReplaceChild("p18", CubeListBuilder.create().mirror().texOffs(172, 95).addBox(-26F, 0F, 0F, 26F, 16F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-35.1327F, -91.94F, -22.8724F, -0.3173F, 1.309F, 0F));
        parachute.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(284, 0).addBox(0F, 0F, 0F, 17F, 22F, 1F, FRONT), PartPose.offsetAndRotation(9.6066F, -108.6398F, -6.2258F, 1.8693F, -1.309F, 3.1416F));
        parachute.addOrReplaceChild("p20", CubeListBuilder.create().mirror().texOffs(284, 0).addBox(-17F, 0F, 0F, 17F, 22F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-9.6066F, -108.6398F, -6.2258F, 1.8693F, 1.309F, -3.1416F));
        parachute.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(276, 73).addBox(0F, 0F, 0F, 24F, 19F, 1F, FRONT), PartPose.offsetAndRotation(29.3329F, -102.9933F, -4.5636F, 2.2746F, -1.309F, 3.1416F));
        parachute.addOrReplaceChild("p22", CubeListBuilder.create().mirror().texOffs(276, 73).addBox(-24F, 0F, 0F, 24F, 19F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-29.3329F, -102.9933F, -4.5636F, 2.2746F, 1.309F, -3.1416F));
        parachute.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(226, 95).addBox(0F, 0F, 0F, 26F, 16F, 1F, FRONT), PartPose.offsetAndRotation(42.688F, -92.2208F, -2.0204F, 2.8243F, -1.309F, 3.1416F));
        parachute.addOrReplaceChild("p24", CubeListBuilder.create().mirror().texOffs(226, 95).addBox(-26F, 0F, 0F, 26F, 16F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-42.688F, -92.2208F, -2.0204F, 2.8243F, 1.309F, -3.1416F));
        parachute.addOrReplaceChild("p25", CubeListBuilder.create().texOffs(320, 0).addBox(0F, 0F, 0F, 17F, 22F, 1F, FRONT), PartPose.offsetAndRotation(11.2453F, -107.7796F, -0.7755F, 1.8693F, -0.7854F, 3.1416F));
        parachute.addOrReplaceChild("p26", CubeListBuilder.create().mirror().texOffs(320, 0).addBox(-17F, 0F, 0F, 17F, 22F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-11.2453F, -107.7796F, -0.7755F, 1.8693F, 0.7854F, -3.1416F));
        parachute.addOrReplaceChild("p27", CubeListBuilder.create().texOffs(326, 73).addBox(0F, 0F, 0F, 24F, 19F, 1F, FRONT), PartPose.offsetAndRotation(27.273F, -102.3071F, 10.3025F, 2.2746F, -0.7854F, 3.1416F));
        parachute.addOrReplaceChild("p28", CubeListBuilder.create().mirror().texOffs(326, 73).addBox(-24F, 0F, 0F, 24F, 19F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-27.273F, -102.3071F, 10.3025F, 2.2746F, 0.7854F, -3.1416F));
        parachute.addOrReplaceChild("p29", CubeListBuilder.create().texOffs(280, 95).addBox(0F, 0F, 0F, 26F, 16F, 1F, FRONT), PartPose.offsetAndRotation(37.3744F, -91.94F, 18.9896F, 2.8243F, -0.7854F, 3.1416F));
        parachute.addOrReplaceChild("p30", CubeListBuilder.create().mirror().texOffs(280, 95).addBox(-26F, 0F, 0F, 26F, 16F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-37.3744F, -91.94F, 18.9896F, 2.8243F, 0.7854F, -3.1416F));
        parachute.addOrReplaceChild("p31", CubeListBuilder.create().texOffs(356, 0).addBox(0F, 0F, 0F, 17F, 22F, 1F, FRONT), PartPose.offsetAndRotation(10.195F, -108.6398F, 5.2067F, 1.8693F, -0.2618F, 3.1416F));
        parachute.addOrReplaceChild("p32", CubeListBuilder.create().mirror().texOffs(356, 0).addBox(-17F, 0F, 0F, 17F, 22F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-10.195F, -108.6398F, 5.2067F, 1.8693F, 0.2618F, -3.1416F));
        parachute.addOrReplaceChild("p33", CubeListBuilder.create().texOffs(376, 73).addBox(0F, 0F, 0F, 24F, 19F, 1F, FRONT), PartPose.offsetAndRotation(18.6186F, -102.9933F, 23.1213F, 2.2746F, -0.2618F, 3.1416F));
        parachute.addOrReplaceChild("p34", CubeListBuilder.create().mirror().texOffs(376, 73).addBox(-24F, 0F, 0F, 24F, 19F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-18.6186F, -102.9933F, 23.1213F, 2.2746F, 0.2618F, -3.1416F));
        parachute.addOrReplaceChild("p35", CubeListBuilder.create().texOffs(334, 95).addBox(0F, 0F, 0F, 26F, 16F, 1F, FRONT), PartPose.offsetAndRotation(23.0937F, -92.2208F, 35.9587F, 2.8243F, -0.2618F, 3.1416F));
        parachute.addOrReplaceChild("p36", CubeListBuilder.create().mirror().texOffs(334, 95).addBox(-26F, 0F, 0F, 26F, 16F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-23.0937F, -92.2208F, 35.9587F, 2.8243F, 0.2618F, -3.1416F));
        parachute.addOrReplaceChild("p37", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.467F, 1F, SIDES), PartPose.offsetAndRotation(1.5F, -23F, 0F, -2.449F, -0.23F, 0F));
        parachute.addOrReplaceChild("p38", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.467F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-1.5F, -23F, 0F, -2.449F, 0.23F, 0F));
        parachute.addOrReplaceChild("p39", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.0329F, 1F, SIDES), PartPose.offsetAndRotation(1.5F, -23F, 0F, -2.4564F, -0.7618F, 0F));
        parachute.addOrReplaceChild("p40", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.0329F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-1.5F, -23F, 0F, -2.4564F, 0.7618F, 0F));
        parachute.addOrReplaceChild("p41", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 70.781F, 1F, SIDES), PartPose.offsetAndRotation(1.5F, -23F, 0F, -2.4608F, -1.3003F, 0F));
        parachute.addOrReplaceChild("p42", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 70.781F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-1.5F, -23F, 0F, -2.4608F, 1.3003F, 0F));
        parachute.addOrReplaceChild("p43", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 70.781F, 1F, SIDES), PartPose.offsetAndRotation(1.5F, -23F, 0F, 0.6808F, -1.3003F, 3.1416F));
        parachute.addOrReplaceChild("p44", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 70.781F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-1.5F, -23F, 0F, 0.6808F, 1.3003F, -3.1416F));
        parachute.addOrReplaceChild("p45", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.0329F, 1F, SIDES), PartPose.offsetAndRotation(1.5F, -23F, 0F, 0.6852F, -0.7618F, 3.1416F));
        parachute.addOrReplaceChild("p46", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.0329F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-1.5F, -23F, 0F, 0.6852F, 0.7618F, -3.1416F));
        parachute.addOrReplaceChild("p47", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.467F, 1F, SIDES), PartPose.offsetAndRotation(1.5F, -23F, 0F, 0.6926F, -0.23F, 3.1416F));
        parachute.addOrReplaceChild("p48", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-0.5F, 0F, -0.5F, 1F, 71.467F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-1.5F, -23F, 0F, 0.6926F, 0.23F, -3.1416F));
        parachute.addOrReplaceChild("p49", CubeListBuilder.create().texOffs(80, 0).addBox(-0.5F, 0F, -0.5F, 1F, 26.4622F, 1F, SIDES), PartPose.offsetAndRotation(11F, 0F, -9F, 0.5173F, 0.8124F, 3.1416F));
        parachute.addOrReplaceChild("p50", CubeListBuilder.create().mirror().texOffs(80, 0).addBox(-0.5F, 0F, -0.5F, 1F, 26.4622F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-11F, 0F, -9F, 0.5173F, -0.8124F, -3.1416F));
        parachute.addOrReplaceChild("p51", CubeListBuilder.create().texOffs(80, 0).addBox(-0.5F, 0F, -0.5F, 1F, 26.4622F, 1F, SIDES), PartPose.offsetAndRotation(11F, 0F, 9F, -2.6243F, 0.8124F, 0F));
        parachute.addOrReplaceChild("p52", CubeListBuilder.create().mirror().texOffs(80, 0).addBox(-0.5F, 0F, -0.5F, 1F, 26.4622F, 1F, SIDES).mirror(false), PartPose.offsetAndRotation(-11F, 0F, 9F, -2.6243F, -0.8124F, 0F));
        PartDefinition cloth = root.addOrReplaceChild("cloth", CubeListBuilder.create(), PartPose.offset(0F, 24F, 0F));
        cloth.addOrReplaceChild("p53", CubeListBuilder.create().texOffs(76, 129).addBox(0F, 0F, 0F, 16F, 12F, 1F, FRONT), PartPose.offsetAndRotation(44.6505F, -9.5055F, -0.0242F, 1.9367F, -0.1153F, 3.1416F));
        cloth.addOrReplaceChild("p54", CubeListBuilder.create().texOffs(88, 113).addBox(0F, 0F, 0F, 12F, 15F, 1F, FRONT), PartPose.offsetAndRotation(44.9656F, -9.5732F, 1.8348F, 2.2662F, -0.5679F, 3.1416F));
        cloth.addOrReplaceChild("p55", CubeListBuilder.create().texOffs(0, 129).addBox(0F, 0F, 0F, 18F, 12F, 1F, FRONT), PartPose.offsetAndRotation(44.8452F, -6.4125F, 3.573F, 2.1893F, -0.6913F, 3.1416F));
        cloth.addOrReplaceChild("p56", CubeListBuilder.create().texOffs(118, 113).addBox(0F, 0F, 0F, 12F, 14F, 1F, FRONT), PartPose.offsetAndRotation(29.7914F, -9.712F, 1.4821F, 1.8633F, -0.8579F, 3.1416F));
        cloth.addOrReplaceChild("p57", CubeListBuilder.create().texOffs(406, 113).addBox(0F, 0F, 0F, 12F, 13F, 1F, FRONT), PartPose.offsetAndRotation(37.8072F, -7.8254F, 8.8475F, 2.1992F, -0.7148F, 3.1416F));
        cloth.addOrReplaceChild("p58", CubeListBuilder.create().texOffs(144, 129).addBox(0F, 0F, 0F, 19F, 11F, 1F, FRONT), PartPose.offsetAndRotation(36.9971F, -7.1236F, 13.8951F, 2.3455F, -0.2165F, 3.1416F));
        cloth.addOrReplaceChild("p59", CubeListBuilder.create().texOffs(418, 95).addBox(0F, 0F, 0F, 13F, 16F, 1F, FRONT), PartPose.offsetAndRotation(31.0659F, -9.2686F, 1.4549F, 1.768F, -0.1686F, 3.1416F));
        cloth.addOrReplaceChild("p60", CubeListBuilder.create().texOffs(0, 95).addBox(0F, 0F, 0F, 12F, 17F, 1F, FRONT), PartPose.offsetAndRotation(31.7432F, -8.7634F, 13.8636F, 2.1102F, 0.245F, 3.1416F));
        cloth.addOrReplaceChild("p61", CubeListBuilder.create().texOffs(458, 113).addBox(0F, 0F, 0F, 19F, 12F, 1F, FRONT), PartPose.offsetAndRotation(27.8287F, -8.3004F, 21.8012F, 2.409F, 1.0206F, 3.1416F));
        cloth.addOrReplaceChild("p62", CubeListBuilder.create().texOffs(388, 95).addBox(0F, 0F, 0F, 14F, 16F, 1F, FRONT), PartPose.offsetAndRotation(26.0785F, -9.7296F, 15.3403F, -1.273F, 1.1715F, 0F));
        cloth.addOrReplaceChild("p63", CubeListBuilder.create().texOffs(144, 113).addBox(0F, 0F, 0F, 12F, 14F, 1F, FRONT), PartPose.offsetAndRotation(21.7273F, -9.1878F, 12.9429F, 2.3028F, 1.3485F, 3.1416F));
        cloth.addOrReplaceChild("p64", CubeListBuilder.create().texOffs(184, 129).addBox(0F, 0F, 0F, 19F, 10F, 1F, FRONT), PartPose.offsetAndRotation(18.8398F, -5.9264F, 9.8271F, 2.2925F, 1.3301F, 3.1416F));
        cloth.addOrReplaceChild("p65", CubeListBuilder.create().texOffs(170, 113).addBox(0F, 0F, 0F, 12F, 14F, 1F, FRONT), PartPose.offsetAndRotation(25.4749F, -9.3459F, 11.0437F, -1.2363F, 0.9503F, 0F));
        cloth.addOrReplaceChild("p66", CubeListBuilder.create().texOffs(446, 95).addBox(0F, 0F, 0F, 12F, 16F, 1F, FRONT), PartPose.offsetAndRotation(16.8748F, -6.5116F, 4.9263F, -1.1744F, 0.9302F, 0F));
        cloth.addOrReplaceChild("p67", CubeListBuilder.create().texOffs(46, 113).addBox(0F, 0F, 0F, 20F, 15F, 1F, FRONT), PartPose.offsetAndRotation(15.7823F, -6.048F, 3.8102F, -1.1264F, 0.7459F, 0F));
        cloth.addOrReplaceChild("p68", CubeListBuilder.create().texOffs(432, 113).addBox(0F, 0F, 0F, 12F, 13F, 1F, FRONT), PartPose.offsetAndRotation(29.9989F, -9.7065F, 4.6217F, -1.2374F, 0.9287F, 0F));
        cloth.addOrReplaceChild("p69", CubeListBuilder.create().texOffs(26, 95).addBox(0F, 0F, 0F, 12F, 17F, 1F, FRONT), PartPose.offsetAndRotation(23.871F, -7.972F, -1.1292F, -1.106F, 0.811F, 0F));
        cloth.addOrReplaceChild("p70", CubeListBuilder.create().texOffs(0, 113).addBox(0F, 0F, 0F, 22F, 15F, 1F, FRONT), PartPose.offsetAndRotation(21.9455F, -7.1978F, -6.2238F, -1.0333F, 0.1766F, 0F));
        cloth.addOrReplaceChild("p71", CubeListBuilder.create().texOffs(378, 113).addBox(0F, 0F, 0F, 13F, 13F, 1F, FRONT), PartPose.offsetAndRotation(24.7688F, -9.5125F, -7.7936F, -1.0562F, -1.1952F, 0F));
        cloth.addOrReplaceChild("p72", CubeListBuilder.create().texOffs(470, 73).addBox(0F, 0F, 0F, 18F, 17F, 1F, FRONT), PartPose.offsetAndRotation(26.466F, -7.6939F, -18.9954F, -1.1135F, -1.3148F, 0F));
        cloth.addOrReplaceChild("p73", CubeListBuilder.create().texOffs(334, 113).addBox(0F, 0F, 0F, 21F, 13F, 1F, FRONT), PartPose.offsetAndRotation(29.7694F, -4.1336F, -18.1807F, -1.2181F, -1.1587F, 0F));
        cloth.addOrReplaceChild("p74", CubeListBuilder.create().texOffs(110, 129).addBox(0F, 0F, 0F, 16F, 12F, 1F, FRONT), PartPose.offsetAndRotation(28.8811F, -10.0114F, 3.7787F, -0.9664F, -0.0639F, 0F));
        cloth.addOrReplaceChild("p75", CubeListBuilder.create().texOffs(196, 113).addBox(0F, 0F, 0F, 12F, 14F, 1F, FRONT), PartPose.offsetAndRotation(34.6116F, -9.8799F, -0.0748F, -0.7796F, -0.3413F, 0F));
        cloth.addOrReplaceChild("p76", CubeListBuilder.create().texOffs(38, 129).addBox(0F, 0F, 0F, 18F, 12F, 1F, FRONT), PartPose.offsetAndRotation(42.2876F, -9.5019F, -4.8921F, -0.5112F, -1.4476F, 0F));
        cloth.addOrReplaceChild("p77", CubeListBuilder.create().texOffs(114, 113).addBox(-0.5F, 0F, -0.5F, 1F, 14.8661F, 1F, SIDES), PartPose.offsetAndRotation(12F, -16F, -9F, 2.4038F, -0.9273F, 3.1416F));
        cloth.addOrReplaceChild("p78", CubeListBuilder.create().texOffs(114, 113).addBox(-0.5F, 0F, -0.5F, 1F, 14.8661F, 1F, SIDES), PartPose.offsetAndRotation(12F, -16F, 9F, -0.7378F, -0.9273F, 0F));
        return LayerDefinition.create(mesh, 512, 512);
    }
}
