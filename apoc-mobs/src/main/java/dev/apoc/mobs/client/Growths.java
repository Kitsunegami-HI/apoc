package dev.apoc.mobs.client;

import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * What grows on the special infected and on some strains, over the body ({@link InfectedModel}), whose parts it names so that they carry it
 * ({@link GrowthLayer}). Written by tools/art (strains.py): change that, not this.
 */
public final class Growths {
    /** The growths by entity type or strain (this mod's). */
    public static final Map<String, Supplier<LayerDefinition>> ALL = Map.ofEntries(
            Map.entry("lunger", Growths::lunger),
            Map.entry("bloater", Growths::bloater),
            Map.entry("festerer", Growths::festerer),
            Map.entry("spitter", Growths::spitter),
            Map.entry("scorcher", Growths::scorcher),
            Map.entry("screamer", Growths::screamer),
            Map.entry("resonator", Growths::resonator),
            Map.entry("breaker", Growths::breaker),
            Map.entry("frozen", Growths::frozen),
            Map.entry("rotten", Growths::rotten));

    private Growths() {}

    private static LayerDefinition lunger() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0F, 12F, 0F));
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
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static LayerDefinition bloater() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(52, 0).addBox(-5F, -13.5F, -5.5F, 10F, 4F, 9F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("swell", CubeListBuilder.create().texOffs(0, 0).addBox(-7F, -6.5F, -6F, 14F, 12F, 12F).texOffs(90, 0).addBox(-4F, -3.5F, -6.4F, 8F, 7F, 1F), PartPose.offset(0F, -4F, -2F));
        body.addOrReplaceChild("sac_1", CubeListBuilder.create().texOffs(108, 0).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-5.1F, -7.9F, -7.2F));
        body.addOrReplaceChild("sac_2", CubeListBuilder.create().texOffs(0, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(5.9F, -8.5F, -7.2F));
        body.addOrReplaceChild("sac_3", CubeListBuilder.create().texOffs(12, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(7.7F, -2.5F, -2.5F));
        body.addOrReplaceChild("sac_4", CubeListBuilder.create().texOffs(24, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-7.1F, -2.5F, -0.5F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition festerer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-4.5F, -12.5F, 1.6F, 9F, 10F, 6F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("sac_6", CubeListBuilder.create().texOffs(32, 16).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(2.1F, -7.5F, 4.1F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("sac_1", CubeListBuilder.create().texOffs(30, 0).addBox(-3F, -3F, -3F, 6F, 6F, 6F), PartPose.offset(-1.6F, -13.4F, 4F));
        body.addOrReplaceChild("sac_2", CubeListBuilder.create().texOffs(0, 16).addBox(-2F, -2F, -2F, 4F, 4F, 4F), PartPose.offset(3.4F, -11F, 6.4F));
        body.addOrReplaceChild("sac_3", CubeListBuilder.create().texOffs(16, 16).addBox(-2F, -2F, -2F, 4F, 4F, 4F), PartPose.offset(0F, -5F, 7.4F));
        body.addOrReplaceChild("sac_4", CubeListBuilder.create().texOffs(44, 16).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(4.1F, -5.1F, 7.1F));
        body.addOrReplaceChild("sac_5", CubeListBuilder.create().texOffs(0, 24).addBox(-1.5F, -1.5F, -1.5F, 3F, 3F, 3F), PartPose.offset(-3.9F, -7.5F, 5.5F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static LayerDefinition spitter() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(32, 0).addBox(-3F, -9F, 1.6F, 6F, 8F, 4F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 14).addBox(-6.6F, -4F, -3F, 3F, 4F, 4F).texOffs(14, 14).addBox(3.6F, -4F, -3F, 3F, 4F, 4F).texOffs(32, 14).addBox(-1.5F, -1F, -5.2F, 1F, 4F, 1F).texOffs(28, 14).addBox(0.8F, -1F, -5.2F, 1F, 6F, 1F), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("throat", CubeListBuilder.create().texOffs(0, 0).addBox(-4.5F, -3.5F, -6.6F, 9F, 7F, 7F), PartPose.offset(0F, -9.9F, -1F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static LayerDefinition scorcher() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(26, 16).addBox(-3F, -11F, -2.3F, 6F, 8F, 1F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(76, 0).addBox(-5F, -9.6F, -5F, 10F, 3F, 10F).texOffs(24, 0).addBox(-6F, -7F, -6F, 12F, 1F, 14F).texOffs(0, 16).addBox(-1F, -11.4F, -5.6F, 2F, 2F, 11F).texOffs(64, 16).addBox(-2F, -10F, -6F, 4F, 3F, 1F), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -6.5F, -1.5F, 3F, 13F, 3F), PartPose.offsetAndRotation(-2.9F, -10.2206F, 5.8878F, -0.2793F, 0F, 0F));
        body.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(40, 16).addBox(-1.5F, -0.5F, -1.5F, 3F, 1F, 3F), PartPose.offsetAndRotation(-2.9F, -16.9495F, 7.8172F, -0.2793F, 0F, 0F));
        body.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(12, 0).addBox(-1.5F, -6.5F, -1.5F, 3F, 13F, 3F), PartPose.offsetAndRotation(2.9F, -10.2206F, 5.8878F, -0.2793F, 0F, 0F));
        body.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(52, 16).addBox(-1.5F, -0.5F, -1.5F, 3F, 1F, 3F), PartPose.offsetAndRotation(2.9F, -16.9495F, 7.8172F, -0.2793F, 0F, 0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition screamer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(8, 0).addBox(-4F, -9.6F, -5.8F, 8F, 2F, 7F).texOffs(104, 11).addBox(-4F, -10.6F, -5.8F, 8F, 1F, 1F).texOffs(32, 11).addBox(-4F, -10.6F, -5F, 1F, 1F, 5F).texOffs(44, 11).addBox(3F, -10.6F, -5F, 1F, 1F, 5F).texOffs(118, 0).addBox(-2F, -7.6F, -2.5F, 4F, 6F, 1F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        PartDefinition rank1 = body.addOrReplaceChild("rank_1", CubeListBuilder.create(), PartPose.offset(0F, -6F, 4F));
        rank1.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(56, 11).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(-3.1086F, -2.479F, 0.4371F, -0.1105F, -0.1354F, -0.8826F));
        rank1.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(0, 11).addBox(-1F, -2.5F, -1F, 2F, 5F, 2F), PartPose.offsetAndRotation(-2.5164F, -3.674F, 0.6478F, -0.1452F, -0.0973F, -0.5863F));
        rank1.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(38, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(-1.608F, -5.1798F, 0.9133F, -0.1671F, -0.0508F, -0.2925F));
        rank1.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(46, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(0F, -5.4164F, 0.9551F, -0.1745F, 0F, 0F));
        rank1.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(54, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(1.608F, -5.1798F, 0.9133F, -0.1671F, 0.0508F, 0.2925F));
        rank1.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(8, 11).addBox(-1F, -2.5F, -1F, 2F, 5F, 2F), PartPose.offsetAndRotation(2.5164F, -3.674F, 0.6478F, -0.1452F, 0.0973F, 0.5863F));
        rank1.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(64, 11).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(3.1086F, -2.479F, 0.4371F, -0.1105F, 0.1354F, 0.8826F));
        PartDefinition rank2 = body.addOrReplaceChild("rank_2", CubeListBuilder.create(), PartPose.offset(0F, -6F, 4F));
        rank2.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(72, 11).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(-6.2172F, -4.9581F, 0.8742F, -0.1105F, -0.1354F, -0.8826F));
        rank2.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(16, 11).addBox(-1F, -2.5F, -1F, 2F, 5F, 2F), PartPose.offsetAndRotation(-5.3123F, -7.7562F, 1.3676F, -0.1452F, -0.0973F, -0.5863F));
        rank2.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(62, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(-3.6546F, -11.7722F, 2.0758F, -0.1671F, -0.0508F, -0.2925F));
        rank2.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(70, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(0F, -12.3101F, 2.1706F, -0.1745F, 0F, 0F));
        rank2.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(78, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(3.6546F, -11.7722F, 2.0758F, -0.1671F, 0.0508F, 0.2925F));
        rank2.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(24, 11).addBox(-1F, -2.5F, -1F, 2F, 5F, 2F), PartPose.offsetAndRotation(5.3123F, -7.7562F, 1.3676F, -0.1452F, 0.0973F, 0.5863F));
        rank2.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(80, 11).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(6.2172F, -4.9581F, 0.8742F, -0.1105F, 0.1354F, 0.8826F));
        PartDefinition rank3 = body.addOrReplaceChild("rank_3", CubeListBuilder.create(), PartPose.offset(0F, -6F, 4F));
        rank3.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(88, 11).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(-9.3258F, -7.4371F, 1.3114F, -0.1105F, -0.1354F, -0.8826F));
        rank3.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(86, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(-8.6675F, -12.6549F, 2.2314F, -0.1452F, -0.0973F, -0.5863F));
        rank3.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(94, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(-5.7012F, -18.3646F, 3.2382F, -0.1671F, -0.0508F, -0.2925F));
        rank3.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -4.5F, -1F, 2F, 9F, 2F), PartPose.offsetAndRotation(0F, -20.1886F, 3.5598F, -0.1745F, 0F, 0F));
        rank3.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(102, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(5.7012F, -18.3646F, 3.2382F, -0.1671F, 0.0508F, 0.2925F));
        rank3.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(110, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(8.6675F, -12.6549F, 2.2314F, -0.1452F, 0.0973F, 0.5863F));
        rank3.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(96, 11).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(9.3258F, -7.4371F, 1.3114F, -0.1105F, 0.1354F, 0.8826F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition resonator() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 12).addBox(-4F, -9.6F, -5.8F, 8F, 2F, 7F).texOffs(74, 21).addBox(-4F, -10.6F, -5.8F, 8F, 1F, 1F).texOffs(8, 21).addBox(-4F, -10.6F, -5F, 1F, 1F, 5F).texOffs(20, 21).addBox(3F, -10.6F, -5F, 1F, 1F, 5F).texOffs(118, 12).addBox(-2F, -7.6F, -2.5F, 4F, 6F, 1F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(56, 21).addBox(-4F, -4.6F, -4.7F, 8F, 2F, 1F), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(32, 21).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(-4.0135F, -9.3271F, -1.5F, 0F, 0F, -0.4189F));
        head.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(0, 21).addBox(-1F, -2.5F, -1F, 2F, 5F, 2F), PartPose.offsetAndRotation(0.2256F, -9.9939F, -1.5F, 0F, 0F, -0.0698F));
        head.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(40, 21).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(4.2767F, -9.2976F, -1.5F, 0F, 0F, 0.4538F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(102, 12).addBox(-1F, -3F, -1F, 2F, 6F, 2F), PartPose.offsetAndRotation(-3.2776F, -3.4871F, 0F, 0F, 0F, -0.5934F));
        rightArm.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(48, 21).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(-3.3526F, 1.0365F, -1.5F, 0F, 0F, -1.0681F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(110, 12).addBox(-1F, -3F, -1F, 2F, 6F, 2F), PartPose.offsetAndRotation(3.2776F, -3.4871F, 0F, 0F, 0F, 0.5934F));
        leftArm.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(52, 21).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(3.3526F, 1.0365F, -1.5F, 0F, 0F, 1.0681F));
        PartDefinition rank1 = body.addOrReplaceChild("rank_1", CubeListBuilder.create(), PartPose.offset(0F, -6F, 4F));
        rank1.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(30, 12).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(-3.6406F, -2.6386F, 0.1845F, -0.0411F, -0.0565F, -0.9413F));
        rank1.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(36, 0).addBox(-1.5F, -3.5F, -1.5F, 3F, 7F, 3F), PartPose.offsetAndRotation(-2.4969F, -4.8886F, 0.3418F, -0.0622F, -0.0317F, -0.4703F));
        rank1.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4.5F, -1.5F, 3F, 9F, 3F), PartPose.offsetAndRotation(0F, -6.4842F, 0.4534F, -0.0698F, 0F, 0F));
        rank1.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(48, 0).addBox(-1.5F, -3.5F, -1.5F, 3F, 7F, 3F), PartPose.offsetAndRotation(2.4969F, -4.8886F, 0.3418F, -0.0622F, 0.0317F, 0.4703F));
        rank1.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(42, 12).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(3.6406F, -2.6386F, 0.1845F, -0.0411F, 0.0565F, 0.9413F));
        PartDefinition rank2 = body.addOrReplaceChild("rank_2", CubeListBuilder.create(), PartPose.offset(0F, -6F, 4F));
        rank2.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(54, 12).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(-7.6857F, -5.5704F, 0.3895F, -0.0411F, -0.0565F, -0.9413F));
        rank2.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(60, 0).addBox(-1.5F, -3.5F, -1.5F, 3F, 7F, 3F), PartPose.offsetAndRotation(-5.6749F, -11.1105F, 0.7769F, -0.0622F, -0.0317F, -0.4703F));
        rank2.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(12, 0).addBox(-1.5F, -4.5F, -1.5F, 3F, 9F, 3F), PartPose.offsetAndRotation(0F, -15.4622F, 1.0812F, -0.0698F, 0F, 0F));
        rank2.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(72, 0).addBox(-1.5F, -3.5F, -1.5F, 3F, 7F, 3F), PartPose.offsetAndRotation(5.6749F, -11.1105F, 0.7769F, -0.0622F, 0.0317F, 0.4703F));
        rank2.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(66, 12).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(7.6857F, -5.5704F, 0.3895F, -0.0411F, 0.0565F, 0.9413F));
        PartDefinition rank3 = body.addOrReplaceChild("rank_3", CubeListBuilder.create(), PartPose.offset(0F, -6F, 4F));
        rank3.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(78, 12).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(-11.7307F, -8.5021F, 0.5945F, -0.0411F, -0.0565F, -0.9413F));
        rank3.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(84, 0).addBox(-1.5F, -3.5F, -1.5F, 3F, 7F, 3F), PartPose.offsetAndRotation(-8.8528F, -17.3323F, 1.212F, -0.0622F, -0.0317F, -0.4703F));
        rank3.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(24, 0).addBox(-1.5F, -4.5F, -1.5F, 3F, 9F, 3F), PartPose.offsetAndRotation(0F, -24.4403F, 1.709F, -0.0698F, 0F, 0F));
        rank3.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(96, 0).addBox(-1.5F, -3.5F, -1.5F, 3F, 7F, 3F), PartPose.offsetAndRotation(8.8528F, -17.3323F, 1.212F, -0.0622F, 0.0317F, 0.4703F));
        rank3.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(90, 12).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(11.7307F, -8.5021F, 0.5945F, -0.0411F, 0.0565F, 0.9413F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition breaker() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(36, 0).addBox(-7.6F, -15F, -3F, 14F, 8F, 8F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(28, 21).addBox(-4.5F, -9.6F, -4.5F, 9F, 3F, 9F).texOffs(0, 35).addBox(-4.5F, -7.2F, -7.2F, 9F, 1F, 3F).texOffs(84, 21).addBox(-1F, -10.4F, -4.5F, 2F, 1F, 9F), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(0, 21).addBox(-7F, -2F, -3.5F, 7F, 7F, 7F).texOffs(0, 0).addBox(-8.4F, 4F, -4.5F, 9F, 12F, 9F).texOffs(80, 0).addBox(-8.9F, 13F, -5F, 10F, 4F, 10F).texOffs(106, 21).addBox(-8.5F, 1F, 2F, 2F, 4F, 2F).texOffs(114, 21).addBox(-9F, 6F, -4F, 2F, 3F, 2F), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(64, 21).addBox(-0.4F, -1F, -2.5F, 5F, 6F, 5F), PartPose.offset(5F, -10F, 0F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition frozen() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(40, 0).addBox(-3.6F, -1F, -2.7F, 1F, 3F, 1F).texOffs(60, 0).addBox(-1F, -1F, -2.9F, 1F, 2F, 1F).texOffs(28, 0).addBox(2.4F, -1F, -2.7F, 1F, 4F, 1F).texOffs(44, 0).addBox(-2.6F, -1F, 1.8F, 1F, 3F, 1F).texOffs(0, 8).addBox(1.6F, -1F, 1.9F, 1F, 2F, 1F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(4, 8).addBox(-2F, -0.4F, -4.6F, 1F, 2F, 1F).texOffs(48, 0).addBox(1F, -0.4F, -4.6F, 1F, 3F, 1F).texOffs(20, 0).addBox(-2F, -10.6F, 0F, 2F, 3F, 2F), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(32, 0).addBox(-2.6F, 6F, -3F, 1F, 4F, 1F).texOffs(52, 0).addBox(-1F, 6F, -3F, 1F, 3F, 1F).texOffs(12, 0).addBox(-3F, 5F, -1F, 1F, 5F, 1F), PartPose.offset(-5F, -10F, 0F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(16, 0).addBox(-0.4F, 6F, -3F, 1F, 5F, 1F).texOffs(56, 0).addBox(1.4F, 7F, -3F, 1F, 3F, 1F).texOffs(36, 0).addBox(2.2F, 5F, 0F, 1F, 4F, 1F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -2.5F, -1.5F, 3F, 5F, 3F), PartPose.offsetAndRotation(1.6357F, -1.461F, 0F, 0F, 0F, 0.4189F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static LayerDefinition rotten() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 10).addBox(2F, -9.8F, 0F, 1F, 2F, 1F).texOffs(16, 0).addBox(1F, -10.8F, -1F, 3F, 1F, 3F).texOffs(4, 10).addBox(-2.4F, -9.8F, -2F, 1F, 2F, 1F).texOffs(28, 0).addBox(-3.4F, -10.8F, -3F, 3F, 1F, 3F), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(8, 10).addBox(-1.6F, -4F, -1F, 1F, 2F, 1F).texOffs(40, 0).addBox(-2.6F, -5F, -2F, 3F, 1F, 3F), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(12, 10).addBox(1F, -4F, 0F, 1F, 2F, 1F).texOffs(52, 0).addBox(0F, -5F, -1F, 3F, 1F, 3F), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(0, 0).addBox(-0.5F, -4.5F, -0.5F, 1F, 9F, 1F), PartPose.offsetAndRotation(-5.6711F, -14.208F, 2.5F, 0F, 0F, -0.4887F));
        body.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(12, 0).addBox(-0.5F, -2.5F, -0.5F, 1F, 5F, 1F), PartPose.offsetAndRotation(-8.9726F, -16.6152F, 2.5F, 0F, 0F, -1.0821F));
        body.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(4, 0).addBox(-0.5F, -4F, -0.5F, 1F, 8F, 1F), PartPose.offsetAndRotation(6.6513F, -12.0366F, 2.5F, 0F, 0F, 0.5934F));
        body.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(8, 0).addBox(-0.5F, -4F, -0.5F, 1F, 8F, 1F), PartPose.offsetAndRotation(-0.0616F, -13.0307F, 2.9F, 0F, 0F, -0.1396F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }
}
