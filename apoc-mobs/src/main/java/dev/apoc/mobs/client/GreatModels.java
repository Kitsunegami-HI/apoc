package dev.apoc.mobs.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * The infected that are no longer the shape of a person: whole models, the parts with a name for the game to move. The ray's
 * middle is a block and a half over where it is, whoever it carries hangs from its hands. Written by tools/art (great_kinds.py):
 * change that, not this.
 */
public final class GreatModels {
    private GreatModels() {}

    public static LayerDefinition ray() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 27).addBox(-6F, -2.5F, -11F, 12F, 5F, 22F).texOffs(68, 27).addBox(-4F, -4F, -8F, 8F, 2F, 18F).texOffs(120, 27).addBox(-5F, 2.4F, -9F, 10F, 1F, 18F).texOffs(68, 54).addBox(-5F, -2F, -16F, 10F, 4F, 5F).texOffs(28, 65).addBox(-4F, 0F, -16.6F, 8F, 1F, 1F).texOffs(46, 65).addBox(-4F, 1F, -16.4F, 8F, 1F, 1F).texOffs(98, 54).addBox(-2.5F, 2.8F, -2F, 5F, 3F, 6F), PartPose.ZERO);
        body.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(238, 54).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(0F, -4.4672F, -6.6881F, -0.2094F, 0F, 0F));
        body.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(196, 54).addBox(-0.5F, -2F, -1F, 1F, 4F, 2F), PartPose.offsetAndRotation(0F, -4.8794F, -1.316F, -0.3491F, 0F, 0F));
        body.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(244, 54).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(0F, -4.3244F, 3.7042F, -0.4887F, 0F, 0F));
        body.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(250, 54).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(-2.7129F, 4.5525F, 3.9F, 0F, 0F, -0.2443F));
        body.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(0, 65).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(-2.7129F, 4.5525F, 0.9F, 0F, 0F, -0.2443F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(4, 65).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(-2.7129F, 4.5525F, -2.1F, 0F, 0F, -0.2443F));
        body.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(8, 65).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(2.7129F, 4.5525F, 3.9F, 0F, 0F, 0.2443F));
        body.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(12, 65).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(2.7129F, 4.5525F, 0.9F, 0F, 0F, 0.2443F));
        body.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(16, 65).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(2.7129F, 4.5525F, -2.1F, 0F, 0F, 0.2443F));
        body.addOrReplaceChild("fin_left", CubeListBuilder.create().texOffs(38, 54).addBox(-1F, -1.4F, -6F, 2F, 3F, 7F).texOffs(64, 65).addBox(0.2F, -1F, -0.4F, 1F, 1F, 1F), PartPose.offset(5F, 0F, -14F));
        body.addOrReplaceChild("fin_right", CubeListBuilder.create().mirror().texOffs(38, 54).addBox(-1F, -1.4F, -6F, 2F, 3F, 7F).mirror(false).mirror().texOffs(64, 65).addBox(-1.2F, -1F, -0.4F, 1F, 1F, 1F).mirror(false), PartPose.offset(-5F, 0F, -14F));
        PartDefinition wingLeft = body.addOrReplaceChild("wing_left", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -0.5F, -12F, 14F, 1F, 26F).texOffs(120, 54).addBox(0F, -1.5F, -9.6888F, 4F, 3F, 4F).texOffs(136, 54).addBox(4F, -1.5F, -8.8792F, 4F, 3F, 4F).texOffs(152, 54).addBox(8F, -1.5F, -7.82F, 4F, 3F, 4F).texOffs(168, 54).addBox(12F, -1.5F, -6.5112F, 2F, 3F, 4F), PartPose.offset(6F, 0F, 0F));
        PartDefinition wingLeft2 = wingLeft.addOrReplaceChild("wing_left_2", CubeListBuilder.create().texOffs(80, 0).addBox(0F, -0.5F, -12F, 12F, 1F, 26F).texOffs(202, 54).addBox(0F, -1F, -5.7632F, 6F, 2F, 3F).texOffs(220, 54).addBox(6F, -1F, -3.1448F, 6F, 2F, 3F), PartPose.offset(14F, 0F, 0F));
        wingLeft2.addOrReplaceChild("wing_left_3", CubeListBuilder.create().texOffs(156, 0).addBox(0F, -0.5F, -12F, 11F, 1F, 26F), PartPose.offset(12F, 0F, 0F));
        PartDefinition wingRight = body.addOrReplaceChild("wing_right", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-14F, -0.5F, -12F, 14F, 1F, 26F).mirror(false).mirror().texOffs(120, 54).addBox(-4F, -1.5F, -9.6888F, 4F, 3F, 4F).mirror(false).mirror().texOffs(136, 54).addBox(-8F, -1.5F, -8.8792F, 4F, 3F, 4F).mirror(false).mirror().texOffs(152, 54).addBox(-12F, -1.5F, -7.82F, 4F, 3F, 4F).mirror(false).mirror().texOffs(168, 54).addBox(-14F, -1.5F, -6.5112F, 2F, 3F, 4F).mirror(false), PartPose.offset(-6F, 0F, 0F));
        PartDefinition wingRight2 = wingRight.addOrReplaceChild("wing_right_2", CubeListBuilder.create().mirror().texOffs(80, 0).addBox(-12F, -0.5F, -12F, 12F, 1F, 26F).mirror(false).mirror().texOffs(202, 54).addBox(-6F, -1F, -5.7632F, 6F, 2F, 3F).mirror(false).mirror().texOffs(220, 54).addBox(-12F, -1F, -3.1448F, 6F, 2F, 3F).mirror(false), PartPose.offset(-14F, 0F, 0F));
        wingRight2.addOrReplaceChild("wing_right_3", CubeListBuilder.create().mirror().texOffs(156, 0).addBox(-11F, -0.5F, -12F, 11F, 1F, 26F).mirror(false), PartPose.offset(-12F, 0F, 0F));
        PartDefinition tail1 = body.addOrReplaceChild("tail_1", CubeListBuilder.create().texOffs(176, 27).addBox(-2F, -2F, -0.5F, 4F, 4F, 10F), PartPose.offset(0F, 0F, 11F));
        PartDefinition tail2 = tail1.addOrReplaceChild("tail_2", CubeListBuilder.create().texOffs(204, 27).addBox(-1.5F, -1.5F, -0.5F, 3F, 3F, 10F), PartPose.offset(0F, 0F, 9F));
        tail2.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(180, 54).addBox(-0.5F, -1.5F, -1.5F, 1F, 3F, 3F), PartPose.offsetAndRotation(0F, -1.5232F, 4.4243F, -0.5934F, 0F, 0F));
        PartDefinition tail3 = tail2.addOrReplaceChild("tail_3", CubeListBuilder.create().texOffs(230, 27).addBox(-1F, -1F, -0.5F, 2F, 2F, 10F), PartPose.offset(0F, 0F, 9F));
        tail3.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(188, 54).addBox(-0.5F, -1.5F, -1.5F, 1F, 3F, 3F), PartPose.offsetAndRotation(0F, -1.5232F, 4.4243F, -0.5934F, 0F, 0F));
        tail3.addOrReplaceChild("tail_4", CubeListBuilder.create().texOffs(0, 54).addBox(-0.5F, -0.5F, -0.5F, 1F, 1F, 10F).texOffs(56, 54).addBox(-0.5F, -2.5F, 8F, 1F, 5F, 5F), PartPose.offset(0F, 0F, 9F));
        PartDefinition armLeft = body.addOrReplaceChild("arm_left", CubeListBuilder.create().texOffs(22, 54).addBox(-1F, -0.5F, -1F, 2F, 9F, 2F), PartPose.offset(4F, 3F, -6F));
        PartDefinition handLeft = armLeft.addOrReplaceChild("hand_left", CubeListBuilder.create().texOffs(30, 54).addBox(-1F, -0.5F, -1F, 2F, 9F, 2F), PartPose.offset(0F, 8F, 0F));
        handLeft.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(20, 65).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(-0.5308F, 9.4282F, 1.3F, 0F, 0F, -0.384F));
        handLeft.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(24, 65).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(-0.5308F, 9.4282F, -1.3F, 0F, 0F, -0.384F));
        PartDefinition armRight = body.addOrReplaceChild("arm_right", CubeListBuilder.create().mirror().texOffs(22, 54).addBox(-1F, -0.5F, -1F, 2F, 9F, 2F).mirror(false), PartPose.offset(-4F, 3F, -6F));
        PartDefinition handRight = armRight.addOrReplaceChild("hand_right", CubeListBuilder.create().mirror().texOffs(30, 54).addBox(-1F, -0.5F, -1F, 2F, 9F, 2F).mirror(false), PartPose.offset(0F, 8F, 0F));
        handRight.addOrReplaceChild("p14", CubeListBuilder.create().mirror().texOffs(20, 65).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F).mirror(false), PartPose.offsetAndRotation(0.5308F, 9.4282F, 1.3F, 0F, 0F, 0.384F));
        handRight.addOrReplaceChild("p15", CubeListBuilder.create().mirror().texOffs(24, 65).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F).mirror(false), PartPose.offsetAndRotation(0.5308F, 9.4282F, -1.3F, 0F, 0F, 0.384F));
        return LayerDefinition.create(mesh, 256, 256);
    }

    public static LayerDefinition bulwark() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition hips = root.addOrReplaceChild("hips", CubeListBuilder.create().texOffs(116, 29).addBox(-8F, -4F, -5.5F, 16F, 8F, 11F).texOffs(224, 82).addBox(-4F, 0F, -7F, 8F, 7F, 2F), PartPose.offset(0F, -10F, 0F));
        PartDefinition body = hips.addOrReplaceChild("body", CubeListBuilder.create().texOffs(140, 0).addBox(-10F, -12F, -7F, 20F, 12F, 13F).texOffs(22, 0).addBox(-13F, -23F, -7F, 26F, 13F, 15F).texOffs(0, 51).addBox(-11F, -28F, -1F, 22F, 6F, 11F), PartPose.offset(0F, -3F, 0F));
        body.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(214, 68).addBox(-6.5F, -4.5F, -1F, 13F, 9F, 2F), PartPose.offsetAndRotation(-6.5F, -16.3708F, -8.6649F, 0.1037F, 0.0145F, -0.1389F));
        body.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(0, 82).addBox(-6.5F, -4.5F, -1F, 13F, 9F, 2F), PartPose.offsetAndRotation(7.1F, -17.3708F, -9.2649F, 0.1034F, -0.0164F, 0.1562F));
        body.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(146, 82).addBox(-5.5F, -4F, -1F, 11F, 8F, 2F), PartPose.offsetAndRotation(-5.9F, -8.2736F, -7.8126F, 0.1031F, -0.0182F, 0.1736F));
        body.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(172, 82).addBox(-5.5F, -4F, -1F, 11F, 8F, 2F), PartPose.offsetAndRotation(6.5F, -7.8736F, -8.4126F, 0.1039F, 0.0127F, -0.1215F));
        body.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(0, 93).addBox(-6F, -3F, -1F, 12F, 6F, 2F), PartPose.offsetAndRotation(0F, -1.879F, -7.9081F, 0.1047F, 0.0036F, -0.0347F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(0, 68).addBox(-5F, -1F, -6F, 10F, 2F, 12F), PartPose.offsetAndRotation(-10.4067F, -24.9135F, 3F, 0F, 0F, -0.4189F));
        body.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(44, 68).addBox(-5F, -1F, -6F, 10F, 2F, 12F), PartPose.offsetAndRotation(10.3746F, -25.3272F, 3F, 0F, 0F, 0.384F));
        body.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(110, 68).addBox(-6F, -1F, -5F, 12F, 2F, 10F), PartPose.offsetAndRotation(-0.0523F, -27.5986F, 6.5F, 0F, 0F, -0.0524F));
        body.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(136, 82).addBox(-1.5F, -4.5F, -1F, 3F, 9F, 2F), PartPose.offsetAndRotation(-9.5391F, -28.8007F, 11.8537F, -0.4298F, -0.1505F, -0.3162F));
        body.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(100, 68).addBox(-1.5F, -6F, -1F, 3F, 12F, 2F), PartPose.offsetAndRotation(-3.6272F, -32.3632F, 12.6158F, -0.4516F, -0.0458F, -0.0942F));
        body.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(204, 68).addBox(-1.5F, -5F, -1F, 3F, 10F, 2F), PartPose.offsetAndRotation(3.8682F, -31.4257F, 12.1586F, -0.4478F, 0.0762F, 0.1572F));
        body.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(214, 82).addBox(-1.5F, -4F, -1F, 3F, 8F, 2F), PartPose.offsetAndRotation(9.6269F, -27.2844F, 11.6019F, -0.4192F, 0.1793F, 0.3807F));
        body.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(54, 82).addBox(-3.5F, -3.5F, -2F, 7F, 7F, 4F), PartPose.offsetAndRotation(-7.5F, -13F, 9F, 0F, 0F, -0.2443F));
        body.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(132, 93).addBox(-0.5F, -0.5F, -0.5F, 1F, 1F, 1F), PartPose.offsetAndRotation(-9.0764F, -13.1223F, 10.8F, 0F, 0F, -0.2443F));
        body.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(136, 93).addBox(-0.5F, -0.5F, -0.5F, 1F, 1F, 1F), PartPose.offsetAndRotation(-6.1655F, -13.848F, 10.8F, 0F, 0F, -0.2443F));
        body.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(96, 93).addBox(-1.5F, -0.5F, -0.5F, 3F, 1F, 1F), PartPose.offsetAndRotation(-7.0403F, -11.1564F, 10.7F, 0F, 0F, -0.2443F));
        body.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(76, 82).addBox(-3.5F, -3.5F, -2F, 7F, 7F, 4F), PartPose.offsetAndRotation(4F, -15.6F, 9F, 0F, 0F, 0.3491F));
        body.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(140, 93).addBox(-0.5F, -0.5F, -0.5F, 1F, 1F, 1F), PartPose.offsetAndRotation(2.7615F, -16.5829F, 10.8F, 0F, 0F, 0.3491F));
        body.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(144, 93).addBox(-0.5F, -0.5F, -0.5F, 1F, 1F, 1F), PartPose.offsetAndRotation(5.5805F, -15.5568F, 10.8F, 0F, 0F, 0.3491F));
        body.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(104, 93).addBox(-1.5F, -0.5F, -0.5F, 3F, 1F, 1F), PartPose.offsetAndRotation(3.3502F, -13.8146F, 10.7F, 0F, 0F, 0.3491F));
        body.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(98, 82).addBox(-3.5F, -3.5F, -2F, 7F, 7F, 4F), PartPose.offsetAndRotation(-1.4F, -5F, 9F, 0F, 0F, -0.0698F));
        body.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(148, 93).addBox(-0.5F, -0.5F, -0.5F, 1F, 1F, 1F), PartPose.offsetAndRotation(-2.9312F, -5.3941F, 10.8F, 0F, 0F, -0.0698F));
        body.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(152, 93).addBox(-0.5F, -0.5F, -0.5F, 1F, 1F, 1F), PartPose.offsetAndRotation(0.0615F, -5.6034F, 10.8F, 0F, 0F, -0.0698F));
        body.addOrReplaceChild("p24", CubeListBuilder.create().texOffs(112, 93).addBox(-1.5F, -0.5F, -0.5F, 3F, 1F, 1F), PartPose.offsetAndRotation(-1.2675F, -3.1046F, 10.7F, 0F, 0F, -0.0698F));
        body.addOrReplaceChild("p25", CubeListBuilder.create().texOffs(88, 68).addBox(-1.5F, -5.5F, -1.5F, 3F, 11F, 3F), PartPose.offsetAndRotation(-7.089F, -6.1793F, 10.0989F, 0.2205F, 0.1063F, -0.442F));
        body.addOrReplaceChild("p26", CubeListBuilder.create().texOffs(206, 51).addBox(-1.5F, -6F, -1.5F, 3F, 12F, 3F), PartPose.offsetAndRotation(8.6459F, -4.439F, 10.2835F, 0.2328F, -0.0748F, 0.3054F));
        body.addOrReplaceChild("p27", CubeListBuilder.create().texOffs(192, 68).addBox(-1.5F, -4.5F, -1.5F, 3F, 9F, 3F), PartPose.offsetAndRotation(3.1263F, 2.348F, 9.981F, 0.2421F, 0.0337F, -0.1355F));
        body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(174, 51).addBox(-4F, -6F, -6F, 8F, 8F, 8F).texOffs(64, 93).addBox(-4F, -3.4F, -6.6F, 8F, 2F, 1F).texOffs(120, 93).addBox(-3F, -2.8F, -7F, 2F, 1F, 1F).texOffs(126, 93).addBox(1F, -2.8F, -7F, 2F, 1F, 1F).texOffs(82, 93).addBox(-3F, -0.4F, -6.7F, 6F, 2F, 1F).texOffs(156, 93).addBox(-2.5F, -0.6F, -7F, 1F, 1F, 1F).texOffs(160, 93).addBox(-0.5F, -0.6F, -7F, 1F, 1F, 1F).texOffs(164, 93).addBox(1.5F, -0.6F, -7F, 1F, 1F, 1F).texOffs(154, 68).addBox(-5F, -7F, -6.4F, 10F, 3F, 9F).texOffs(52, 93).addBox(-2F, -6.6F, -7.4F, 4F, 3F, 2F), PartPose.offset(0F, -22F, -6F));
        PartDefinition armLeft = body.addOrReplaceChild("arm_left", CubeListBuilder.create().texOffs(104, 0).addBox(-2F, -1F, -4.5F, 9F, 18F, 9F), PartPose.offset(14F, -21F, 1F));
        armLeft.addOrReplaceChild("p28", CubeListBuilder.create().texOffs(0, 29).addBox(-6F, -4.5F, -6.5F, 12F, 9F, 13F), PartPose.offsetAndRotation(3.4515F, 1.0099F, 0F, 0F, 0F, 0.2094F));
        armLeft.addOrReplaceChild("p29", CubeListBuilder.create().texOffs(170, 29).addBox(-4.5F, -3.5F, -5.5F, 9F, 7F, 11F), PartPose.offsetAndRotation(4.1931F, 8.2883F, 0F, 0F, 0F, 0.1396F));
        PartDefinition forearmLeft = armLeft.addOrReplaceChild("forearm_left", CubeListBuilder.create().texOffs(206, 0).addBox(-4.5F, 1F, -4.5F, 9F, 16F, 9F).texOffs(210, 29).addBox(-5F, 16.5F, -5F, 10F, 8F, 10F).texOffs(28, 93).addBox(-5.9F, 23.6F, 2.4F, 2F, 4F, 2F).texOffs(36, 93).addBox(-5.9F, 23.6F, -1F, 2F, 4F, 2F).texOffs(44, 93).addBox(-5.9F, 23.6F, -4.4F, 2F, 4F, 2F), PartPose.offset(2.5F, 16F, 0F));
        forearmLeft.addOrReplaceChild("p30", CubeListBuilder.create().texOffs(66, 51).addBox(-7.5F, -7.5F, -1F, 15F, 15F, 2F), PartPose.offsetAndRotation(0.0059F, 4.874F, -5.6F, 0F, 0F, 0.0524F));
        forearmLeft.addOrReplaceChild("p31", CubeListBuilder.create().texOffs(100, 51).addBox(-7F, -7.5F, -1F, 14F, 15F, 2F), PartPose.offsetAndRotation(0.034F, 18.9372F, -6.4F, 0F, 0F, -0.0698F));
        forearmLeft.addOrReplaceChild("p32", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -10F, -4.5F, 2F, 20F, 9F), PartPose.offsetAndRotation(5.2989F, 12.0419F, -0.5F, 0F, 0F, 0.0524F));
        PartDefinition armRight = body.addOrReplaceChild("arm_right", CubeListBuilder.create().mirror().texOffs(104, 0).addBox(-7F, -1F, -4.5F, 9F, 18F, 9F).mirror(false), PartPose.offset(-14F, -21F, 1F));
        armRight.addOrReplaceChild("p33", CubeListBuilder.create().mirror().texOffs(0, 29).addBox(-6F, -4.5F, -6.5F, 12F, 9F, 13F).mirror(false), PartPose.offsetAndRotation(-3.4515F, 1.0099F, 0F, 0F, 0F, -0.2094F));
        armRight.addOrReplaceChild("p34", CubeListBuilder.create().mirror().texOffs(170, 29).addBox(-4.5F, -3.5F, -5.5F, 9F, 7F, 11F).mirror(false), PartPose.offsetAndRotation(-4.1931F, 8.2883F, 0F, 0F, 0F, -0.1396F));
        PartDefinition forearmRight = armRight.addOrReplaceChild("forearm_right", CubeListBuilder.create().mirror().texOffs(206, 0).addBox(-4.5F, 1F, -4.5F, 9F, 16F, 9F).mirror(false).mirror().texOffs(210, 29).addBox(-5F, 16.5F, -5F, 10F, 8F, 10F).mirror(false).mirror().texOffs(28, 93).addBox(3.9F, 23.6F, 2.4F, 2F, 4F, 2F).mirror(false).mirror().texOffs(36, 93).addBox(3.9F, 23.6F, -1F, 2F, 4F, 2F).mirror(false).mirror().texOffs(44, 93).addBox(3.9F, 23.6F, -4.4F, 2F, 4F, 2F).mirror(false), PartPose.offset(-2.5F, 16F, 0F));
        forearmRight.addOrReplaceChild("p35", CubeListBuilder.create().mirror().texOffs(66, 51).addBox(-7.5F, -7.5F, -1F, 15F, 15F, 2F).mirror(false), PartPose.offsetAndRotation(-0.0059F, 4.874F, -5.6F, 0F, 0F, -0.0524F));
        forearmRight.addOrReplaceChild("p36", CubeListBuilder.create().mirror().texOffs(100, 51).addBox(-7F, -7.5F, -1F, 14F, 15F, 2F).mirror(false), PartPose.offsetAndRotation(-0.034F, 18.9372F, -6.4F, 0F, 0F, 0.0698F));
        forearmRight.addOrReplaceChild("p37", CubeListBuilder.create().mirror().texOffs(0, 0).addBox(-1F, -10F, -4.5F, 2F, 20F, 9F).mirror(false), PartPose.offsetAndRotation(-5.2989F, 12.0419F, -0.5F, 0F, 0F, -0.0524F));
        PartDefinition legLeft = root.addOrReplaceChild("leg_left", CubeListBuilder.create().texOffs(50, 29).addBox(-3.8F, 0F, -4.5F, 8F, 13F, 9F), PartPose.offset(5F, -9F, 0F));
        legLeft.addOrReplaceChild("p38", CubeListBuilder.create().texOffs(120, 82).addBox(-3F, -4.5F, -1F, 6F, 9F, 2F), PartPose.offsetAndRotation(0.5863F, 5.1622F, -5.2F, 0F, 0F, 0.1047F));
        PartDefinition shinLeft = legLeft.addOrReplaceChild("shin_left", CubeListBuilder.create().texOffs(30, 82).addBox(-2.8F, -2F, -3.6F, 6F, 5F, 6F).texOffs(84, 29).addBox(-3.8F, 3F, -3.5F, 8F, 14F, 8F).texOffs(132, 51).addBox(-4.3F, 16F, -7.5F, 9F, 4F, 12F), PartPose.offset(0F, 13F, 0F));
        shinLeft.addOrReplaceChild("p39", CubeListBuilder.create().texOffs(198, 82).addBox(-3F, -4F, -1F, 6F, 8F, 2F), PartPose.offsetAndRotation(0.1992F, 9.9826F, -4.4F, 0F, 0F, -0.0873F));
        PartDefinition legRight = root.addOrReplaceChild("leg_right", CubeListBuilder.create().mirror().texOffs(50, 29).addBox(-4.2F, 0F, -4.5F, 8F, 13F, 9F).mirror(false), PartPose.offset(-5F, -9F, 0F));
        legRight.addOrReplaceChild("p40", CubeListBuilder.create().mirror().texOffs(120, 82).addBox(-3F, -4.5F, -1F, 6F, 9F, 2F).mirror(false), PartPose.offsetAndRotation(-0.5863F, 5.1622F, -5.2F, 0F, 0F, -0.1047F));
        PartDefinition shinRight = legRight.addOrReplaceChild("shin_right", CubeListBuilder.create().mirror().texOffs(30, 82).addBox(-3.2F, -2F, -3.6F, 6F, 5F, 6F).mirror(false).mirror().texOffs(84, 29).addBox(-4.2F, 3F, -3.5F, 8F, 14F, 8F).mirror(false).mirror().texOffs(132, 51).addBox(-4.7F, 16F, -7.5F, 9F, 4F, 12F).mirror(false), PartPose.offset(0F, 13F, 0F));
        shinRight.addOrReplaceChild("p41", CubeListBuilder.create().mirror().texOffs(198, 82).addBox(-3F, -4F, -1F, 6F, 8F, 2F).mirror(false), PartPose.offsetAndRotation(-0.1992F, 9.9826F, -4.4F, 0F, 0F, 0.0873F));
        return LayerDefinition.create(mesh, 256, 256);
    }
}
