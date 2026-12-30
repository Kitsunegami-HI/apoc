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
            Map.entry("gunner", Growths::gunner),
            Map.entry("frozen", Growths::frozen),
            Map.entry("rotten", Growths::rotten),
            Map.entry("sunken", Growths::sunken),
            Map.entry("finned", Growths::finned),
            Map.entry("floater", Growths::floater),
            Map.entry("lurer", Growths::lurer),
            Map.entry("hauler", Growths::hauler),
            Map.entry("sunken_frozen", Growths::sunken_frozen),
            Map.entry("sunken_barnacled", Growths::sunken_barnacled),
            Map.entry("sunken_weeded", Growths::sunken_weeded),
            Map.entry("finned_frozen", Growths::finned_frozen),
            Map.entry("finned_barnacled", Growths::finned_barnacled),
            Map.entry("finned_weeded", Growths::finned_weeded));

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

    private static LayerDefinition gunner() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 11).addBox(-4.5F, -10.6F, -2.8F, 9F, 9F, 1F).texOffs(20, 49).addBox(-3F, -11.6F, -2.8F, 6F, 1F, 1F).texOffs(36, 0).addBox(-4.5F, -11.2F, 1.9F, 9F, 10F, 1F).texOffs(0, 36).addBox(-4.5F, -12.4F, -3F, 2F, 1F, 6F).texOffs(16, 36).addBox(2.5F, -12.4F, -3F, 2F, 1F, 6F).texOffs(44, 36).addBox(-4.4F, -5.8F, -4.4F, 3F, 4F, 2F).texOffs(54, 36).addBox(-1.3F, -5.8F, -4.4F, 3F, 4F, 2F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4.5F, -8.6F, -4.4F, 9F, 2F, 9F).texOffs(0, 21).addBox(-3.5F, -9.6F, -3.3F, 7F, 1F, 7F).texOffs(0, 49).addBox(-4.5F, -7.8F, -5.2F, 9F, 1F, 1F).texOffs(0, 29).addBox(-4.5F, -6.6F, -1.4F, 9F, 1F, 6F).texOffs(30, 29).addBox(-4.5F, -5.6F, -0.4F, 9F, 2F, 5F).texOffs(34, 43).addBox(-1.5F, -9.8F, -5F, 3F, 2F, 1F), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(0, 43).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(3.284F, -9.2794F, 2.4F, 0F, 0F, 0.3491F));
        head.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(18, 43).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(4.5388F, -8.6436F, 0.7F, 0F, 0F, 0.5934F));
        head.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(22, 43).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(0.8912F, -9.4854F, 4.1F, 0F, 0F, -0.1396F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(20, 11).addBox(-3.5F, 4.8F, -2.5F, 5F, 5F, 5F).texOffs(32, 36).addBox(-4.6F, 4.6F, -1.4F, 3F, 4F, 3F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(14, 43).addBox(-0.5F, -2F, -0.5F, 1F, 4F, 1F), PartPose.offsetAndRotation(-4.6992F, 3.9383F, -0.7F, 0F, 0F, -0.4538F));
        rightArm.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(26, 43).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(0.5586F, 4.6043F, -2.3F, 0F, 0F, 0.3142F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(28, 21).addBox(-1.5F, -1F, -2.5F, 5F, 3F, 5F), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(8, 43).addBox(-1F, -2F, -0.5F, 2F, 4F, 1F), PartPose.offsetAndRotation(2.4838F, -8.5406F, -2.8F, 0F, 0F, 0.2443F));
        body.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(30, 43).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(4.25F, -6.899F, -2.8F, 0F, 0F, 0.5236F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(42, 43).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0.4933F, -6.3135F, -2.9F, 0F, 0F, -0.4189F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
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

    private static LayerDefinition sunken() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        PartDefinition hair = head.addOrReplaceChild("hair", CubeListBuilder.create().texOffs(14, 36).addBox(-4.1F, -1.4F, 1.2F, 2F, 1.5F, 2F).texOffs(46, 36).addBox(-2.1F, -2.4F, 2.8F, 2F, 2.5F, 1F).texOffs(22, 36).addBox(0.3F, -1.9F, 1.4F, 2F, 2F, 2F).texOffs(108, 36).addBox(1.9F, -1.34F, 1.6F, 2F, 1.5F, 1F).texOffs(30, 36).addBox(-4.3F, -1.4F, -1.6F, 2F, 1.5F, 2F).texOffs(52, 36).addBox(-2.3F, -2.4F, 0F, 2F, 2.5F, 1F).texOffs(74, 27).addBox(0.1F, -2.4F, -1.4F, 2F, 2.5F, 2F).texOffs(114, 36).addBox(1.8F, -1.34F, -1F, 2F, 1.5F, 1F).texOffs(38, 36).addBox(-3.1F, -1.4F, -3.8F, 2F, 1.5F, 2F).texOffs(120, 36).addBox(-0.3F, -1.9F, -2.6F, 2F, 2F, 1F), PartPose.offset(0F, -7.5F, 0F));
        hair.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(30, 40).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-1.9825F, -1.7697F, 2.5F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(58, 36).addBox(-1F, -1.45F, -0.5F, 2F, 2.9F, 1F), PartPose.offsetAndRotation(0.6236F, -3.1339F, 3.1F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(76, 36).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(2.478F, -2.5123F, 2.7F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(0, 40).addBox(-1F, -0.95F, -0.5F, 2F, 1.9F, 1F), PartPose.offsetAndRotation(4.5026F, -1.6487F, 1.9F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(34, 40).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-2.1825F, -1.7697F, -0.3F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(64, 36).addBox(-1F, -1.45F, -0.5F, 2F, 2.9F, 1F), PartPose.offsetAndRotation(0.4236F, -3.1339F, 0.3F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(80, 36).addBox(-0.5F, -1.45F, -0.5F, 1F, 2.9F, 1F), PartPose.offsetAndRotation(2.3384F, -3.2548F, -0.1F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(6, 40).addBox(-1F, -0.95F, -0.5F, 2F, 1.9F, 1F), PartPose.offsetAndRotation(4.4026F, -1.6487F, -0.7F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(38, 40).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-0.9825F, -1.7697F, -2.5F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(70, 36).addBox(-1F, -1.2F, -0.5F, 2F, 2.4F, 1F), PartPose.offsetAndRotation(2.3631F, -2.3913F, -2.3F, 0F, 0F, 0.2443F));
        head.addOrReplaceChild("water", CubeListBuilder.create().texOffs(12, 40).addBox(-1F, 0.06F, -0.3F, 2F, 2F, 1F).texOffs(84, 36).addBox(-1.3F, 1.2F, -0.7F, 1F, 3F, 1F).texOffs(88, 36).addBox(0.2F, 1.6F, -0.9F, 1F, 3F, 1F).texOffs(82, 27).addBox(-1.4F, 4.1F, -1F, 3F, 4F, 1F).texOffs(66, 27).addBox(-1.2F, 8.4F, -4.9F, 1F, 6F, 1F).texOffs(70, 27).addBox(0.6F, 8.6F, -4.8F, 1F, 5F, 1F), PartPose.offset(0F, -2F, -4F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(42, 40).addBox(-0.2F, 9.8F, 0.4F, 1F, 1.6F, 1F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(46, 40).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(-2.4F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(92, 36).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(-1.1F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(96, 36).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(0.2F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(50, 40).addBox(-0.8F, 9.8F, 0.4F, 1F, 1.6F, 1F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(54, 40).addBox(-0.44F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(100, 36).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(1.3F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(104, 36).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(2.6F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        body.addOrReplaceChild("belly", CubeListBuilder.create().texOffs(0, 16).addBox(-4.5F, -7F, -3.1F, 9F, 4F, 7F).texOffs(0, 0).addBox(-5.5F, -3F, -4.6F, 11F, 7F, 9F).texOffs(40, 0).addBox(-6.5F, -1.8F, -3.4F, 13F, 5F, 7F).texOffs(44, 27).addBox(-4.5F, -1.8F, -6.6F, 9F, 5F, 2F).texOffs(94, 27).addBox(-3F, -0.6F, -7.6F, 6F, 3F, 1F).texOffs(18, 40).addBox(1.8F, -1.2F, -7.1F, 2F, 2F, 1F).texOffs(58, 40).addBox(-3.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(62, 40).addBox(2.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(80, 0).addBox(-6F, -3.4F, -5.1F, 12F, 1F, 10F).texOffs(24, 40).addBox(-4.4F, -3.9F, -6.2F, 2F, 2F, 1F).texOffs(90, 27).addBox(-4.6F, -2.1F, -7.4F, 1F, 4F, 1F), PartPose.offset(0F, -3F, -1F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(80, 16).addBox(-3.1F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(0, 27).addBox(-3.16F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(32, 16).addBox(-3.1F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(108, 27).addBox(-3.1F, 10.3F, -5.8F, 5F, 2F, 2F), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(100, 16).addBox(-1.9F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(22, 27).addBox(-1.84F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(56, 16).addBox(-1.9F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(0, 36).addBox(-1.9F, 10.3F, -5.8F, 5F, 2F, 2F), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition finned() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(50, 18).addBox(-2F, -9.4F, 2F, 4F, 4F, 2F).texOffs(36, 30).addBox(-1F, -8.4F, 3.8F, 2F, 2F, 1F).texOffs(0, 18).addBox(-4.5F, -7.8F, -2.5F, 9F, 1F, 5F).texOffs(36, 24).addBox(0F, -6.4F, -4.1F, 3F, 2F, 2F).texOffs(54, 30).addBox(-3.8F, -3F, -2.7F, 1F, 2F, 1F).texOffs(58, 30).addBox(-1.6F, -3F, -2.7F, 1F, 2F, 1F).texOffs(0, 33).addBox(0.6F, -3F, -2.7F, 1F, 2F, 1F).texOffs(4, 33).addBox(2.8F, -3F, -2.7F, 1F, 2F, 1F).texOffs(42, 30).addBox(-3F, -3F, 1.7F, 2F, 2F, 1F).texOffs(48, 30).addBox(1F, -3F, 1.7F, 2F, 2F, 1F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 30).addBox(-0.4F, -4.3F, -5.5F, 5F, 1F, 2F).texOffs(24, 24).addBox(3.66F, -3.9F, -5.4F, 1F, 3F, 2F).texOffs(14, 30).addBox(-0.4F, -1.4F, -5.51F, 5F, 1F, 2F).texOffs(30, 24).addBox(-0.6F, -4F, -5.61F, 1F, 3F, 2F).texOffs(28, 30).addBox(0.5F, -3.3F, -5F, 3F, 2F, 1F).texOffs(36, 33).addBox(-1.5F, -3.94F, -4.9F, 1F, 1F, 1F).texOffs(40, 33).addBox(-1.4F, -1.5F, -4.8F, 1F, 1F, 1F).texOffs(0, 24).addBox(4.1F, -3F, -3.8F, 1F, 1F, 5F).texOffs(12, 24).addBox(3.4F, -2.8F, 3.9F, 1F, 5F, 1F), PartPose.offset(0F, -12F, 0F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(8, 33).addBox(-0.2F, 9.8F, 0.4F, 1F, 1.4F, 1F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(12, 33).addBox(-0.5F, -0.9F, -0.5F, 1F, 1.8F, 1F), PartPose.offsetAndRotation(-2.4F, 10.4475F, -1.2996F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(46, 24).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(-1.1F, 10.7409F, -1.362F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(16, 33).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0.2F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(20, 33).addBox(-0.8F, 9.8F, 0.4F, 1F, 1.4F, 1F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(24, 33).addBox(-0.5F, -0.9F, -0.5F, 1F, 1.8F, 1F), PartPose.offsetAndRotation(0F, 10.4475F, -1.2996F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(50, 24).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(1.3F, 10.7409F, -1.362F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(28, 33).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(2.6F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        PartDefinition hose1 = body.addOrReplaceChild("hose_1", CubeListBuilder.create(), PartPose.offset(0F, -7F, 4.6F));
        hose1.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, 0F, -1F, 2F, 7.29F, 2F), PartPose.offsetAndRotation(-0.037F, -0.3698F, -0.1479F, 2.7628F, 0F, 3.0419F));
        PartDefinition hose2 = hose1.addOrReplaceChild("hose_2", CubeListBuilder.create(), PartPose.offset(0.6F, 6F, 2.4F));
        hose2.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(38, 0).addBox(-1F, 0F, -1F, 2F, 6.9644F, 2F), PartPose.offsetAndRotation(-0.0649F, -0.3893F, -0.0649F, 2.9787F, 0F, 2.9764F));
        PartDefinition hose3 = hose2.addOrReplaceChild("hose_3", CubeListBuilder.create(), PartPose.offset(1F, 6F, 1F));
        hose3.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(8, 0).addBox(-1F, 0F, -1F, 2F, 7.4302F, 2F), PartPose.offsetAndRotation(-0.1086F, -0.3258F, -0.2051F, 2.6031F, 0F, 2.8198F));
        hose3.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(42, 10).addBox(-1F, 0F, -1F, 2F, 4.6158F, 2F), PartPose.offsetAndRotation(1.7581F, 5.2742F, 3.0226F, 1.8907F, -0.1107F, 3.1416F));
        hose3.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(32, 33).addBox(-0.5F, 0F, -0.5F, 1F, 1.6763F, 1F), PartPose.offsetAndRotation(2.2F, 6.6F, 7F, 1.2679F, 0F, 2.2143F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(50, 10).addBox(-0.5F, 0F, -0.5F, 1F, 5.265F, 1F), PartPose.offsetAndRotation(2.6F, -7.6F, 3F, -0.3897F, 0F, -2.8069F));
        body.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(16, 24).addBox(-0.56F, 0F, -0.5F, 1F, 4.4632F, 1F), PartPose.offsetAndRotation(4.2F, -12.2F, 1F, -1.0187F, 0F, 0.3488F));
        body.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(20, 24).addBox(-0.5F, 0F, -0.5F, 1F, 4.3909F, 1F), PartPose.offsetAndRotation(3.4F, -10F, -2.8F, -0.0456F, 0F, 0.4229F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        PartDefinition leftLeg = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        leftLeg.addOrReplaceChild("flipper", CubeListBuilder.create().texOffs(16, 0).addBox(-2.4F, -1.3F, -3F, 5F, 3F, 6F).texOffs(28, 18).addBox(-2.9F, 0.3F, -8F, 6F, 1F, 5F).texOffs(16, 10).addBox(-3.4F, 0.5F, -14F, 7F, 1F, 6F).texOffs(46, 0).addBox(-3F, -0.3F, -9.6F, 1F, 1F, 7F).texOffs(0, 10).addBox(2.2F, -0.3F, -9.6F, 1F, 1F, 7F), PartPose.offset(0.5F, 10.5F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static LayerDefinition floater() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(84, 36).addBox(-5F, -16.6F, 4.4F, 10F, 5F, 3F).texOffs(0, 36).addBox(-6.6F, -15.2F, -3F, 2F, 3F, 9F).texOffs(22, 36).addBox(4.6F, -15.2F, -3F, 2F, 3F, 9F).texOffs(0, 70).addBox(-2.6F, 0F, 3.6F, 1F, 5F, 1F).texOffs(4, 70).addBox(1.6F, 0F, 3.6F, 1F, 5F, 1F), PartPose.offset(0F, 12F, 0F));
        body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5F, -10F, 0F));
        PartDefinition swell = body.addOrReplaceChild("swell", CubeListBuilder.create().texOffs(0, 0).addBox(-6F, -4.9F, -5.1F, 12F, 11F, 11F).texOffs(0, 64).addBox(-3F, -1.6F, 5.2F, 6F, 4F, 2F).texOffs(80, 64).addBox(-6.9F, 3.5F, 4.6F, 4F, 3.2F, 2F).texOffs(60, 56).addBox(-2F, 3.5F, 4.6F, 4F, 3.2F, 3F).texOffs(92, 64).addBox(2.9F, 3.5F, 4.6F, 4F, 3.2F, 2F).texOffs(16, 64).addBox(-6.5F, 3.5F, -6.6F, 6F, 3.2F, 2F).texOffs(32, 64).addBox(0.5F, 3.5F, -6.6F, 6F, 3.2F, 2F).texOffs(56, 48).addBox(-7.6F, 3.5F, 0.5F, 2F, 3.2F, 4F).texOffs(68, 48).addBox(-7.6F, 3.5F, -4.5F, 2F, 3.2F, 4F).texOffs(80, 48).addBox(5.6F, 3.5F, 0.5F, 2F, 3.2F, 4F).texOffs(92, 48).addBox(5.6F, 3.5F, -4.5F, 2F, 3.2F, 4F).texOffs(74, 56).addBox(-6.9F, -1.5F, 4.6F, 4F, 3.8F, 3F).texOffs(110, 36).addBox(-2F, -1.5F, 4.6F, 4F, 3.8F, 4F).texOffs(88, 56).addBox(2.9F, -1.5F, 4.6F, 4F, 3.8F, 3F).texOffs(24, 56).addBox(-6.5F, -1.5F, -7.6F, 6F, 3.8F, 3F).texOffs(42, 56).addBox(0.5F, -1.5F, -7.6F, 6F, 3.8F, 3F).texOffs(0, 48).addBox(-8.6F, -1.5F, 0.5F, 3F, 3.8F, 4F).texOffs(14, 48).addBox(-8.6F, -1.5F, -4.5F, 3F, 3.8F, 4F).texOffs(28, 48).addBox(5.6F, -1.5F, 0.5F, 3F, 3.8F, 4F).texOffs(42, 48).addBox(5.6F, -1.5F, -4.5F, 3F, 3.8F, 4F).texOffs(104, 64).addBox(-6.9F, -5.9F, 4.6F, 4F, 3.2F, 2F).texOffs(102, 56).addBox(-2F, -5.9F, 4.6F, 4F, 3.2F, 3F).texOffs(116, 64).addBox(2.9F, -5.9F, 4.6F, 4F, 3.2F, 2F).texOffs(48, 64).addBox(-6.5F, -5.9F, -6.6F, 6F, 3.2F, 2F).texOffs(64, 64).addBox(0.5F, -5.9F, -6.6F, 6F, 3.2F, 2F).texOffs(104, 48).addBox(-7.6F, -5.9F, 0.5F, 2F, 3.2F, 4F).texOffs(116, 48).addBox(-7.6F, -5.9F, -4.5F, 2F, 3.2F, 4F).texOffs(0, 56).addBox(5.6F, -5.9F, 0.5F, 2F, 3.2F, 4F).texOffs(12, 56).addBox(5.6F, -5.9F, -4.5F, 2F, 3.2F, 4F).texOffs(56, 22).addBox(-6.2F, -7F, -4.8F, 5F, 2F, 10F).texOffs(86, 22).addBox(1.2F, -7F, -4.8F, 5F, 2F, 10F).texOffs(44, 36).addBox(-5.5F, 6F, -4.5F, 11F, 1F, 9F).texOffs(46, 0).addBox(-7.5F, 2.6F, -6.5F, 15F, 0.6F, 13F).texOffs(16, 70).addBox(-1F, 1.9F, -7.54F, 2F, 2F, 1F).texOffs(0, 22).addBox(-7.5F, -2.4F, -6.5F, 15F, 0.6F, 13F).texOffs(22, 70).addBox(-1F, -3.1F, -7.54F, 2F, 2F, 1F), PartPose.offset(0F, -5.5F, 0F));
        swell.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(8, 70).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(-1.5083F, 4.8253F, -8.2F, 0F, 0F, 0.2443F));
        swell.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(12, 70).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(-1.5083F, -0.1747F, -8.2F, 0F, 0F, 0.2443F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition lurer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(44, 16).addBox(-8.5F, -13F, -3.3F, 17F, 3F, 7F).texOffs(0, 27).addBox(-6F, -10.6F, -3.8F, 12F, 2F, 8F).texOffs(8, 0).addBox(-5F, -8.94F, -3F, 10F, 9F, 6F).texOffs(98, 27).addBox(5.4F, -17.4F, 0F, 3F, 5F, 3F).texOffs(30, 37).addBox(4.4F, -16.4F, 0.06F, 5F, 3F, 3F).texOffs(82, 27).addBox(5.46F, -16.34F, -1F, 3F, 3F, 5F).texOffs(86, 37).addBox(-7.6F, -16.4F, -0.6F, 2F, 4F, 2F).texOffs(114, 37).addBox(-8.6F, -15.4F, -0.54F, 4F, 2F, 2F).texOffs(62, 37).addBox(-7.54F, -15.34F, -1.6F, 2F, 2F, 4F).texOffs(94, 37).addBox(-5.4F, -9.4F, 4.6F, 2F, 4F, 2F).texOffs(0, 44).addBox(-6.4F, -8.4F, 4.66F, 4F, 2F, 2F).texOffs(74, 37).addBox(-5.34F, -8.34F, 3.6F, 2F, 2F, 4F).texOffs(64, 27).addBox(-3F, -9F, 2F, 6F, 6F, 3F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(80, 0).addBox(-4.5F, -9.1F, -4.5F, 9F, 2F, 9F).texOffs(24, 44).addBox(4.2F, -8.8F, -2.4F, 1F, 2F, 2F), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(24, 37).addBox(-0.5F, -2.5F, -1F, 1F, 5F, 2F), PartPose.offsetAndRotation(4.8F, -5.0361F, -0.9555F, -0.1745F, 0F, 0F));
        body.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5F, -10F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(60, 0).addBox(-1.2F, -0.4F, -2.5F, 5F, 7F, 5F), PartPose.offset(5F, -10F, 0F));
        PartDefinition rod = body.addOrReplaceChild("rod", CubeListBuilder.create(), PartPose.offset(0F, -7F, 3F));
        rod.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, 0F, -1F, 2F, 13.5873F, 2F), PartPose.offsetAndRotation(0F, 2.4767F, 1.4491F, 2.8349F, 0F, 0F));
        rod.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(44, 0).addBox(-0.94F, 0F, -1F, 2F, 10.0554F, 2F), PartPose.offsetAndRotation(0F, -9.5031F, 5.4552F, -3.0309F, 0F, 0F));
        rod.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(36, 16).addBox(-1F, 0F, -1F, 2F, 8.0937F, 2F), PartPose.offsetAndRotation(0F, -18.6194F, 4.7242F, -2.436F, 0F, 0F));
        rod.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(52, 0).addBox(-0.94F, 0F, -1F, 2F, 10.0355F, 2F), PartPose.offsetAndRotation(0F, -24.3557F, 0.298F, -1.6595F, 0F, 0F));
        rod.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(40, 0).addBox(-0.5F, 0F, -0.5F, 1F, 12.1745F, 1F), PartPose.offsetAndRotation(1.3974F, 1.2851F, 2.5067F, 2.8253F, -0.0135F, 0.0135F));
        rod.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(40, 27).addBox(-0.44F, 0F, -0.5F, 1F, 8.6225F, 1F), PartPose.offsetAndRotation(1.5F, -9.7008F, 6.2224F, -3.0667F, 0F, 0F));
        rod.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(110, 27).addBox(-0.56F, 0F, -0.5F, 1F, 6.762F, 1F), PartPose.offsetAndRotation(1.5049F, -17.7566F, 5.7753F, -2.5176F, 0.0116F, -0.0116F));
        PartDefinition lamp = rod.addOrReplaceChild("lamp", CubeListBuilder.create().texOffs(46, 37).addBox(-2F, -0.2F, -2F, 4F, 2F, 4F).texOffs(0, 37).addBox(-3F, 1.5F, -3F, 6F, 1F, 6F).texOffs(12, 44).addBox(-1.5F, 2.4F, -1.5F, 3F, 1F, 3F).texOffs(110, 37).addBox(-0.5F, 3.2F, -0.5F, 1F, 4F, 1F).texOffs(38, 44).addBox(-1.8F, 3.5F, 0.8F, 1F, 2F, 1F).texOffs(46, 44).addBox(0.8F, 3.5F, 0.8F, 1F, 1F, 1F).texOffs(30, 44).addBox(0.8F, 3.5F, -1.8F, 1F, 2.6F, 1F).texOffs(42, 44).addBox(-1.8F, 3.5F, -1.8F, 1F, 1.4F, 1F), PartPose.offset(0F, -24.4F, -9.4F));
        lamp.addOrReplaceChild("bulb", CubeListBuilder.create().texOffs(20, 16).addBox(-2F, -3.14F, -2F, 4F, 7F, 4F).texOffs(44, 27).addBox(-3F, -2.1F, -1.94F, 6F, 5F, 4F).texOffs(0, 16).addBox(-1.94F, -2.04F, -3F, 4F, 5F, 6F), PartPose.offset(0F, 6.4F, 0F));
        body.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(102, 37).addBox(-1F, -1.5F, -1F, 2F, 3F, 2F), PartPose.offsetAndRotation(-1.6F, -8.6744F, 5.4023F, -0.4189F, 0F, 0F));
        body.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(34, 44).addBox(-0.5F, -1.5F, -0.5F, 1F, 3F, 1F), PartPose.offsetAndRotation(2.6201F, -8.1469F, 4.9F, 0F, 0F, 0.4189F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition hauler() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 32).addBox(-7.5F, -11.6F, -5F, 15F, 3F, 10F).texOffs(50, 32).addBox(-5.5F, -12.6F, -5.5F, 11F, 2F, 11F).texOffs(42, 86).addBox(-6.4F, -10.5F, -5.5F, 1F, 1F, 1F).texOffs(46, 86).addBox(-6.4F, -10.5F, 4.5F, 1F, 1F, 1F).texOffs(50, 86).addBox(-2.6F, -10.5F, -5.5F, 1F, 1F, 1F).texOffs(54, 86).addBox(-2.6F, -10.5F, 4.5F, 1F, 1F, 1F).texOffs(58, 86).addBox(1.6F, -10.5F, -5.5F, 1F, 1F, 1F).texOffs(62, 86).addBox(1.6F, -10.5F, 4.5F, 1F, 1F, 1F).texOffs(66, 86).addBox(5.4F, -10.5F, -5.5F, 1F, 1F, 1F).texOffs(70, 86).addBox(5.4F, -10.5F, 4.5F, 1F, 1F, 1F).texOffs(80, 0).addBox(-5.5F, -9.2F, -4F, 11F, 10F, 8F).texOffs(0, 57).addBox(-6F, -1.94F, -4.5F, 12F, 2F, 9F).texOffs(28, 82).addBox(-4.4F, -2.4F, -5.3F, 3F, 3F, 1F).texOffs(36, 82).addBox(1.4F, -2.4F, -5.3F, 3F, 3F, 1F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 18).addBox(-6F, -6.7F, -3.94F, 12F, 6F, 8F).texOffs(0, 0).addBox(-3.94F, -6.6F, -6F, 8F, 6F, 12F).texOffs(40, 0).addBox(-5F, -7.7F, -5.1F, 10F, 8F, 10F).texOffs(76, 68).addBox(-3F, -8.6F, -3F, 6F, 1F, 6F).texOffs(68, 82).addBox(-4F, -7.7F, -7.6F, 8F, 1F, 2F).texOffs(88, 82).addBox(-4F, -0.7F, -7.6F, 8F, 1F, 2F).texOffs(64, 68).addBox(-4F, -6.7F, -7.6F, 1F, 6F, 2F).texOffs(70, 68).addBox(3F, -6.7F, -7.6F, 1F, 6F, 2F).texOffs(16, 86).addBox(-3F, -2.7F, -6.7F, 1F, 2F, 1F).texOffs(74, 86).addBox(-2F, -1.7F, -6.7F, 1F, 1F, 1F).texOffs(20, 86).addBox(2F, -6.7F, -6.7F, 1F, 1.8F, 1F).texOffs(78, 86).addBox(2F, -1.7F, -6.7F, 1F, 1F, 1F).texOffs(42, 57).addBox(-6.8F, -6.4F, -2.5F, 1F, 5F, 5F).texOffs(54, 57).addBox(5.8F, -6.4F, -2.5F, 1F, 5F, 5F).texOffs(36, 76).addBox(1F, -6F, 5.6F, 3F, 3F, 2F).texOffs(44, 82).addBox(-3.6F, -3.6F, 5.4F, 2F, 2F, 2F), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("glass", CubeListBuilder.create().texOffs(100, 68).addBox(-2.94F, -2.94F, -1F, 6F, 6F, 1F), PartPose.offset(0F, -3.7F, -6F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(56, 45).addBox(-3.94F, 0.4F, -2.5F, 5F, 7F, 5F).texOffs(0, 68).addBox(-4.5F, 6F, -3F, 6F, 2F, 6F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(114, 68).addBox(-1.5F, 0F, -0.5F, 3F, 4.4986F, 1F), PartPose.offsetAndRotation(-2.3428F, -0.0287F, -3F, 0F, 0F, 0.5404F));
        rightArm.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(102, 76).addBox(-0.5F, 0F, -0.44F, 1F, 3.4597F, 1F), PartPose.offsetAndRotation(-4.8472F, 3.1764F, -3F, 0F, 0F, -1.1071F));
        rightArm.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(46, 76).addBox(-1.5F, 0F, -0.5F, 3F, 3.4597F, 1F), PartPose.offsetAndRotation(-2.6472F, 4.2764F, -3F, 0F, 0F, -1.1071F));
        rightArm.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(54, 76).addBox(-1.5F, 0F, -0.5F, 3F, 3.6401F, 1F), PartPose.offsetAndRotation(-4.5F, 3.3917F, -2.8545F, 1.5708F, 0.4298F, 1.5708F));
        rightArm.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(106, 76).addBox(-0.5F, 0F, -0.44F, 1F, 3.6401F, 1F), PartPose.offsetAndRotation(-4.5F, 4.4917F, -0.4545F, 1.5708F, 0.4298F, 1.5708F));
        PartDefinition anchor = rightArm.addOrReplaceChild("anchor", CubeListBuilder.create().texOffs(62, 76).addBox(-1.5F, -1.1F, -0.5F, 3F, 3.6667F, 1F).texOffs(110, 76).addBox(-0.5F, 1.5667F, -0.44F, 1F, 3.6667F, 1F).texOffs(70, 76).addBox(-1.5F, 4.2333F, -0.5F, 3F, 3.6667F, 1F).texOffs(32, 86).addBox(-2F, 7.8F, -0.44F, 4F, 1F, 1F).texOffs(24, 86).addBox(-1.94F, 8.4F, -0.5F, 1F, 2F, 1F).texOffs(28, 86).addBox(1.06F, 8.4F, -0.5F, 1F, 2F, 1F).texOffs(84, 18).addBox(-1F, 10F, -1F, 2F, 12F, 2F).texOffs(94, 32).addBox(-0.5F, 11.4F, -6F, 1F, 1F, 12F).texOffs(52, 82).addBox(-1F, 10.9F, 4.8F, 2F, 2F, 2F).texOffs(60, 82).addBox(-1F, 10.9F, -6.8F, 2F, 2F, 2F), PartPose.offset(-1.2F, 9.6F, 0F));
        anchor.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(90, 57).addBox(-0.94F, 0F, -1F, 2F, 6.5852F, 2F), PartPose.offsetAndRotation(0.5571F, 22.0228F, 0F, -1.9513F, 1.5708F, 0F));
        anchor.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(48, 68).addBox(-1F, 0F, -1F, 2F, 5.9666F, 2F), PartPose.offsetAndRotation(-4.8658F, 20.2683F, 0F, 0F, 0F, 2.6779F));
        anchor.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(66, 57).addBox(-0.5F, -0.06F, -2.5F, 1F, 4.2048F, 5F), PartPose.offsetAndRotation(-5F, 18.4F, 0F, 2.6992F, -1.5708F, 0F));
        anchor.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(98, 57).addBox(-0.94F, 0F, -1F, 2F, 6.5852F, 2F), PartPose.offsetAndRotation(-0.5571F, 22.0228F, 0F, -1.9513F, -1.5708F, 0F));
        anchor.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(56, 68).addBox(-1F, 0F, -1F, 2F, 5.9666F, 2F), PartPose.offsetAndRotation(4.8658F, 20.2683F, 0F, 0F, 0F, -2.6779F));
        anchor.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(78, 57).addBox(-0.5F, -0.06F, -2.5F, 1F, 4.2048F, 5F), PartPose.offsetAndRotation(5F, 18.4F, 0F, 2.6992F, 1.5708F, 0F));
        body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(76, 45).addBox(-0.94F, 0.4F, -2.5F, 5F, 7F, 5F).texOffs(24, 68).addBox(-1.5F, 6F, -3F, 6F, 2F, 6F), PartPose.offset(5F, -10F, 0F));
        body.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(78, 76).addBox(-1.5F, 0F, -0.5F, 3F, 3.7238F, 1F), PartPose.offsetAndRotation(6.6332F, -8.6496F, -5.2F, 0F, 0F, 1.048F));
        body.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(114, 76).addBox(-0.5F, 0F, -0.44F, 1F, 3.7238F, 1F), PartPose.offsetAndRotation(4.2732F, -7.2896F, -5.2F, 0F, 0F, 1.048F));
        body.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(86, 76).addBox(-1.5F, 0F, -0.5F, 3F, 3.7238F, 1F), PartPose.offsetAndRotation(1.9132F, -5.9296F, -5.2F, 0F, 0F, 1.048F));
        body.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(118, 76).addBox(-0.5F, 0F, -0.44F, 1F, 3.7238F, 1F), PartPose.offsetAndRotation(-0.4468F, -4.5696F, -5.2F, 0F, 0F, 1.048F));
        body.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(94, 76).addBox(-1.5F, 0F, -0.5F, 3F, 3.7238F, 1F), PartPose.offsetAndRotation(-2.8068F, -3.2096F, -5.2F, 0F, 0F, 1.048F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(0, 76).addBox(-1.5F, 0F, -0.5F, 3F, 4.7121F, 1F), PartPose.offsetAndRotation(-6.2F, -1.7596F, -3.8984F, 1.5708F, -0.0809F, 1.5708F));
        body.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(24, 76).addBox(-0.5F, 0F, -0.44F, 1F, 4.7121F, 1F), PartPose.offsetAndRotation(-6.2F, -2.0596F, -0.1984F, 1.5708F, -0.0809F, 1.5708F));
        body.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(8, 76).addBox(-1.5F, 0F, -0.5F, 3F, 4.2206F, 1F), PartPose.offsetAndRotation(-6.0502F, -2.3827F, 4.9922F, 3.1261F, 0F, 1.121F));
        body.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(28, 76).addBox(-0.5F, 0F, -0.44F, 1F, 4.2206F, 1F), PartPose.offsetAndRotation(-3.1502F, -3.7827F, 5.0422F, 3.1261F, 0F, 1.121F));
        body.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(16, 76).addBox(-1.5F, 0F, -0.5F, 3F, 4.2206F, 1F), PartPose.offsetAndRotation(-0.2502F, -5.1827F, 5.0922F, 3.1261F, 0F, 1.121F));
        body.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(32, 76).addBox(-0.5F, 0F, -0.44F, 1F, 4.2206F, 1F), PartPose.offsetAndRotation(2.6498F, -6.5827F, 5.1422F, 3.1261F, 0F, 1.121F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(40, 18).addBox(-3.7F, 1F, -3F, 5F, 8F, 6F).texOffs(0, 45).addBox(-3.7F, 9.3F, -5.4F, 5F, 3F, 9F).texOffs(0, 82).addBox(-3.64F, 10.2F, -6.9F, 5F, 2F, 2F).texOffs(108, 82).addBox(-4.2F, 8.8F, -1.4F, 6F, 1F, 2F), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(62, 18).addBox(-1.3F, 1F, -3F, 5F, 8F, 6F).texOffs(28, 45).addBox(-1.3F, 9.3F, -5.4F, 5F, 3F, 9F).texOffs(14, 82).addBox(-1.24F, 10.2F, -6.9F, 5F, 2F, 2F).texOffs(0, 86).addBox(-1.8F, 8.8F, -1.4F, 6F, 1F, 2F), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition sunken_frozen() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(38, 43).addBox(-2.1F, -1.2F, -4.4F, 1F, 2.4F, 1F).texOffs(12, 36).addBox(-0.9F, -1.6F, -4.7F, 1F, 5F, 1F).texOffs(44, 36).addBox(0.3F, -1.5F, -4.6F, 1F, 3.4F, 1F).texOffs(120, 43).addBox(1.4F, -1.2F, -4.4F, 1F, 1.6F, 1F), PartPose.offset(0F, -12F, 0F));
        PartDefinition hair = head.addOrReplaceChild("hair", CubeListBuilder.create().texOffs(102, 36).addBox(-4.1F, -1.4F, 1.2F, 2F, 1.5F, 2F).texOffs(8, 43).addBox(-2.1F, -2.4F, 2.8F, 2F, 2.5F, 1F).texOffs(110, 36).addBox(0.3F, -1.9F, 1.4F, 2F, 2F, 2F).texOffs(78, 43).addBox(1.9F, -1.34F, 1.6F, 2F, 1.5F, 1F).texOffs(118, 36).addBox(-4.3F, -1.4F, -1.6F, 2F, 1.5F, 2F).texOffs(14, 43).addBox(-2.3F, -2.4F, 0F, 2F, 2.5F, 1F).texOffs(36, 36).addBox(0.1F, -2.4F, -1.4F, 2F, 2.5F, 2F).texOffs(84, 43).addBox(1.8F, -1.34F, -1F, 2F, 1.5F, 1F).texOffs(0, 43).addBox(-3.1F, -1.4F, -3.8F, 2F, 1.5F, 2F).texOffs(90, 43).addBox(-0.3F, -1.9F, -2.6F, 2F, 2F, 1F), PartPose.offset(0F, -7.5F, 0F));
        hair.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(124, 43).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-1.9825F, -1.7697F, 2.5F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(20, 43).addBox(-1F, -1.45F, -0.5F, 2F, 2.9F, 1F), PartPose.offsetAndRotation(0.6236F, -3.1339F, 3.1F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(42, 43).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(2.478F, -2.5123F, 2.7F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(96, 43).addBox(-1F, -0.95F, -0.5F, 2F, 1.9F, 1F), PartPose.offsetAndRotation(4.5026F, -1.6487F, 1.9F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(0, 47).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-2.1825F, -1.7697F, -0.3F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(26, 43).addBox(-1F, -1.45F, -0.5F, 2F, 2.9F, 1F), PartPose.offsetAndRotation(0.4236F, -3.1339F, 0.3F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(46, 43).addBox(-0.5F, -1.45F, -0.5F, 1F, 2.9F, 1F), PartPose.offsetAndRotation(2.3384F, -3.2548F, -0.1F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(102, 43).addBox(-1F, -0.95F, -0.5F, 2F, 1.9F, 1F), PartPose.offsetAndRotation(4.4026F, -1.6487F, -0.7F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(4, 47).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-0.9825F, -1.7697F, -2.5F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(32, 43).addBox(-1F, -1.2F, -0.5F, 2F, 2.4F, 1F), PartPose.offsetAndRotation(2.3631F, -2.3913F, -2.3F, 0F, 0F, 0.2443F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(8, 47).addBox(-0.2F, 9.8F, 0.4F, 1F, 1.6F, 1F).texOffs(82, 27).addBox(-3.5F, 7.8F, -2.5F, 5F, 2F, 5F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(12, 47).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(-2.4F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(50, 43).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(-1.1F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(54, 43).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(0.2F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(16, 36).addBox(-0.44F, -2.2F, -0.5F, 1F, 4.4F, 1F), PartPose.offsetAndRotation(-2.4F, 11.0896F, -1.7509F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(122, 27).addBox(-0.5F, -3F, -0.5F, 1F, 6F, 1F), PartPose.offsetAndRotation(-1.2F, 11.8721F, -1.9172F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(20, 36).addBox(-0.44F, -2.5F, -0.5F, 1F, 5F, 1F), PartPose.offsetAndRotation(0F, 11.383F, -1.8132F, -0.2094F, 0F, 0F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(16, 47).addBox(-0.8F, 9.8F, 0.4F, 1F, 1.6F, 1F).texOffs(102, 27).addBox(-1.5F, 7.8F, -2.5F, 5F, 2F, 5F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(20, 47).addBox(-0.44F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(58, 43).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(1.3F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(62, 43).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(2.6F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(24, 36).addBox(-0.5F, -2.2F, -0.5F, 1F, 4.4F, 1F), PartPose.offsetAndRotation(0.4F, 11.0896F, -1.7509F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(0, 36).addBox(-0.5F, -3F, -0.5F, 1F, 6F, 1F), PartPose.offsetAndRotation(1.6F, 11.8721F, -1.9172F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(28, 36).addBox(-0.5F, -2.5F, -0.5F, 1F, 5F, 1F), PartPose.offsetAndRotation(2.8F, 11.383F, -1.8132F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(44, 27).addBox(-2F, -2F, -1.94F, 4F, 4F, 4F), PartPose.offsetAndRotation(1.8953F, -1.1482F, 0F, 0F, 0F, 0.384F));
        leftArm.addOrReplaceChild("p24", CubeListBuilder.create().texOffs(4, 36).addBox(-1F, -2F, -1F, 2F, 4F, 2F), PartPose.offsetAndRotation(3.666F, -2.6177F, 0.4F, 0F, 0F, 0.5236F));
        body.addOrReplaceChild("belly", CubeListBuilder.create().texOffs(0, 16).addBox(-4.5F, -7F, -3.1F, 9F, 4F, 7F).texOffs(0, 0).addBox(-5.5F, -3F, -4.6F, 11F, 7F, 9F).texOffs(40, 0).addBox(-6.5F, -1.8F, -3.4F, 13F, 5F, 7F).texOffs(60, 27).addBox(-4.5F, -1.8F, -6.6F, 9F, 5F, 2F).texOffs(60, 36).addBox(-3F, -0.6F, -7.6F, 6F, 3F, 1F).texOffs(108, 43).addBox(1.8F, -1.2F, -7.1F, 2F, 2F, 1F).texOffs(24, 47).addBox(-3.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(28, 47).addBox(2.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(80, 0).addBox(-6F, -3.4F, -5.1F, 12F, 1F, 10F).texOffs(114, 43).addBox(-4.4F, -3.9F, -6.2F, 2F, 2F, 1F).texOffs(48, 36).addBox(-4.6F, -2.1F, -7.4F, 1F, 4F, 1F).texOffs(66, 43).addBox(-5.6F, 3.4F, -4F, 1F, 3F, 1F).texOffs(52, 36).addBox(-3F, 3.6F, -5.4F, 1F, 4F, 1F).texOffs(32, 47).addBox(-0.6F, 3.6F, -6.1F, 1F, 2F, 1F).texOffs(32, 36).addBox(1.6F, 3.6F, -5.3F, 1F, 5F, 1F).texOffs(70, 43).addBox(4.4F, 3.4F, -3.6F, 1F, 3F, 1F).texOffs(56, 36).addBox(-3.6F, 3.8F, 3.2F, 1F, 4F, 1F).texOffs(74, 43).addBox(2F, 3.8F, 3.2F, 1F, 3F, 1F), PartPose.offset(0F, -3F, -1F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(80, 16).addBox(-3.1F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(0, 27).addBox(-3.16F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(32, 16).addBox(-3.1F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(74, 36).addBox(-3.1F, 10.3F, -5.8F, 5F, 2F, 2F), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(100, 16).addBox(-1.9F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(22, 27).addBox(-1.84F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(56, 16).addBox(-1.9F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(88, 36).addBox(-1.9F, 10.3F, -5.8F, 5F, 2F, 2F), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition sunken_barnacled() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(36, 51).addBox(-4.2F, -9.94F, -4.6F, 2F, 2F, 1F).texOffs(72, 36).addBox(-4.1F, -4.7F, -8F, 3F, 3F, 2F).texOffs(82, 36).addBox(-3.9F, -10.1F, 1.6F, 3F, 3F, 2F).texOffs(92, 36).addBox(-4.5F, -3.7F, 3F, 3F, 3F, 2F).texOffs(42, 51).addBox(-1.4F, -6.34F, 2.5F, 2F, 2F, 1F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(24, 36).addBox(-5.1F, -9.6F, -3.1F, 3F, 2F, 3F).texOffs(36, 36).addBox(-3.04F, -9.6F, 0.3F, 3F, 2F, 3F).texOffs(12, 51).addBox(-4.4F, -8.54F, 1.4F, 2F, 1F, 2F).texOffs(20, 51).addBox(-1.6F, -8.6F, -2.4F, 2F, 1F, 2F).texOffs(104, 27).addBox(-5.6F, -7.1F, -2.1F, 2F, 3F, 3F).texOffs(60, 47).addBox(-4.6F, -3.2F, 0.6F, 1F, 2F, 2F).texOffs(102, 36).addBox(-4.4F, -3.4F, -5.6F, 3F, 3F, 2F).texOffs(48, 51).addBox(-4.2F, -5.2F, -4.54F, 2F, 2F, 1F), PartPose.offset(0F, -12F, 0F));
        PartDefinition hair = head.addOrReplaceChild("hair", CubeListBuilder.create().texOffs(28, 47).addBox(-4.1F, -1.4F, 1.2F, 2F, 1.5F, 2F).texOffs(66, 47).addBox(-2.1F, -2.4F, 2.8F, 2F, 2.5F, 1F).texOffs(36, 47).addBox(0.3F, -1.9F, 1.4F, 2F, 2F, 2F).texOffs(54, 51).addBox(1.9F, -1.34F, 1.6F, 2F, 1.5F, 1F).texOffs(44, 47).addBox(-4.3F, -1.4F, -1.6F, 2F, 1.5F, 2F).texOffs(72, 47).addBox(-2.3F, -2.4F, 0F, 2F, 2.5F, 1F).texOffs(30, 42).addBox(0.1F, -2.4F, -1.4F, 2F, 2.5F, 2F).texOffs(60, 51).addBox(1.8F, -1.34F, -1F, 2F, 1.5F, 1F).texOffs(52, 47).addBox(-3.1F, -1.4F, -3.8F, 2F, 1.5F, 2F).texOffs(66, 51).addBox(-0.3F, -1.9F, -2.6F, 2F, 2F, 1F), PartPose.offset(0F, -7.5F, 0F));
        hair.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(108, 51).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-1.9825F, -1.7697F, 2.5F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(78, 47).addBox(-1F, -1.45F, -0.5F, 2F, 2.9F, 1F), PartPose.offsetAndRotation(0.6236F, -3.1339F, 3.1F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(108, 47).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(2.478F, -2.5123F, 2.7F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(72, 51).addBox(-1F, -0.95F, -0.5F, 2F, 1.9F, 1F), PartPose.offsetAndRotation(4.5026F, -1.6487F, 1.9F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(112, 51).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-2.1825F, -1.7697F, -0.3F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(84, 47).addBox(-1F, -1.45F, -0.5F, 2F, 2.9F, 1F), PartPose.offsetAndRotation(0.4236F, -3.1339F, 0.3F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(112, 47).addBox(-0.5F, -1.45F, -0.5F, 1F, 2.9F, 1F), PartPose.offsetAndRotation(2.3384F, -3.2548F, -0.1F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(78, 51).addBox(-1F, -0.95F, -0.5F, 2F, 1.9F, 1F), PartPose.offsetAndRotation(4.4026F, -1.6487F, -0.7F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(116, 51).addBox(-0.5F, -0.95F, -0.5F, 1F, 1.9F, 1F), PartPose.offsetAndRotation(-0.9825F, -1.7697F, -2.5F, 0F, 0F, 0.2443F));
        hair.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(90, 47).addBox(-1F, -1.2F, -0.5F, 2F, 2.4F, 1F), PartPose.offsetAndRotation(2.3631F, -2.3913F, -2.3F, 0F, 0F, 0.2443F));
        head.addOrReplaceChild("water", CubeListBuilder.create().texOffs(84, 51).addBox(-1F, 0.06F, -0.3F, 2F, 2F, 1F).texOffs(116, 47).addBox(-1.3F, 1.2F, -0.7F, 1F, 3F, 1F).texOffs(120, 47).addBox(0.2F, 1.6F, -0.9F, 1F, 3F, 1F).texOffs(38, 42).addBox(-1.4F, 4.1F, -1F, 3F, 4F, 1F).texOffs(88, 27).addBox(-1.2F, 8.4F, -4.9F, 1F, 6F, 1F).texOffs(20, 36).addBox(0.6F, 8.6F, -4.8F, 1F, 5F, 1F), PartPose.offset(0F, -2F, -4F));
        head.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(46, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.448F, -1.2999F, 0.8471F, -0.2791F, 0.0096F, 0.0336F));
        head.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(52, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-5.5228F, 0.2288F, -0.8F, 0F, 0F, -0.2094F));
        head.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(58, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.9082F, -1.731F, -1.8933F, 0.2522F, 0.1211F, -0.4384F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(120, 51).addBox(-0.2F, 9.8F, 0.4F, 1F, 1.6F, 1F).texOffs(44, 27).addBox(-3.8F, -3.4F, -3F, 5F, 2F, 6F).texOffs(48, 36).addBox(-3.9F, -5F, -2.3F, 3F, 2F, 3F).texOffs(60, 36).addBox(-2.02F, -4.94F, -0.1F, 3F, 2F, 3F).texOffs(28, 51).addBox(-4F, -4F, 0.8F, 2F, 1F, 2F).texOffs(114, 27).addBox(-4.8F, -0.1F, -1.1F, 2F, 3F, 3F).texOffs(96, 47).addBox(-3.6F, 4F, -1.9F, 1F, 2F, 2F).texOffs(0, 36).addBox(-4.54F, 5.7F, -0.9F, 2F, 3F, 3F).texOffs(112, 36).addBox(-3.1F, 2.9F, -3.6F, 3F, 3F, 2F).texOffs(0, 42).addBox(-2.9F, 0.5F, 1.6F, 3F, 3F, 2F).texOffs(90, 51).addBox(-2.6F, 4.6F, 1.66F, 2F, 2F, 1F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(124, 51).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(-2.4F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(124, 47).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(-1.1F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(0, 51).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(0.2F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(92, 27).addBox(-2.5F, -2.5F, -0.5F, 5F, 5F, 1F), PartPose.offsetAndRotation(-1.6762F, -0.8188F, -2.0855F, -0.1708F, -0.0361F, -0.2063F));
        rightArm.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(64, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-3.5681F, -1.1791F, 1.8698F, -0.2752F, -0.0479F, -0.1679F));
        rightArm.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(70, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.6533F, 0.4263F, 0.2F, 0F, 0F, -0.4189F));
        rightArm.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(76, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.0295F, -1.4565F, -0.8719F, 0.2222F, 0.1705F, -0.6442F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(0, 55).addBox(-0.8F, 9.8F, 0.4F, 1F, 1.6F, 1F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(4, 55).addBox(-0.44F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(4, 51).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(1.3F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(8, 51).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(2.6F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        body.addOrReplaceChild("belly", CubeListBuilder.create().texOffs(0, 16).addBox(-4.5F, -7F, -3.1F, 9F, 4F, 7F).texOffs(0, 0).addBox(-5.5F, -3F, -4.6F, 11F, 7F, 9F).texOffs(40, 0).addBox(-6.5F, -1.8F, -3.4F, 13F, 5F, 7F).texOffs(66, 27).addBox(-4.5F, -1.8F, -6.6F, 9F, 5F, 2F).texOffs(104, 42).addBox(-3F, -0.6F, -7.6F, 6F, 3F, 1F).texOffs(96, 51).addBox(1.8F, -1.2F, -7.1F, 2F, 2F, 1F).texOffs(8, 55).addBox(-3.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(12, 55).addBox(2.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(80, 0).addBox(-6F, -3.4F, -5.1F, 12F, 1F, 10F).texOffs(102, 51).addBox(-4.4F, -3.9F, -6.2F, 2F, 2F, 1F).texOffs(100, 42).addBox(-4.6F, -2.1F, -7.4F, 1F, 4F, 1F), PartPose.offset(0F, -3F, -1F));
        body.addOrReplaceChild("p24", CubeListBuilder.create().texOffs(10, 42).addBox(-2F, -2F, -0.5F, 4F, 4F, 1F), PartPose.offsetAndRotation(-3.8724F, -2.6372F, -6.3F, 0F, 0F, 0.3142F));
        PartDefinition rightLeg = root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(80, 16).addBox(-3.1F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(0, 27).addBox(-3.16F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(32, 16).addBox(-3.1F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(0, 47).addBox(-3.1F, 10.3F, -5.8F, 5F, 2F, 2F).texOffs(10, 36).addBox(-4.64F, 1.1F, -1.1F, 2F, 3F, 3F).texOffs(102, 47).addBox(-3.7F, 5.4F, -1.8F, 1F, 2F, 2F).texOffs(20, 42).addBox(-3F, 2.7F, -4F, 3F, 3F, 2F), PartPose.offset(-1.9F, 12F, 0F));
        rightLeg.addOrReplaceChild("p25", CubeListBuilder.create().texOffs(82, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-2.8966F, 7.7195F, 0.0416F, -0.2786F, 0.0192F, 0.0671F));
        rightLeg.addOrReplaceChild("p26", CubeListBuilder.create().texOffs(88, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-3.9681F, 9.236F, -1.6F, 0F, 0F, -0.1745F));
        rightLeg.addOrReplaceChild("p27", CubeListBuilder.create().texOffs(94, 42).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-3.3533F, 7.2629F, -2.695F, 0.2562F, 0.1123F, -0.4044F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(100, 16).addBox(-1.9F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(22, 27).addBox(-1.84F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(56, 16).addBox(-1.9F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(14, 47).addBox(-1.9F, 10.3F, -5.8F, 5F, 2F, 2F), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition sunken_weeded() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(56, 27).addBox(-5.2F, -13F, -3.4F, 3F, 9F, 1F).texOffs(62, 0).addBox(1.6F, -13F, -3.2F, 3F, 12F, 1F).texOffs(58, 38).addBox(-1.2F, -9.94F, -3.6F, 2F, 6F, 1F).texOffs(46, 0).addBox(-4.4F, -13F, 3.06F, 3F, 13F, 1F).texOffs(0, 27).addBox(1.4F, -13F, 2.8F, 3F, 10F, 1F).texOffs(40, 0).addBox(-1.4F, -12F, 3.2F, 2F, 15F, 1F).texOffs(22, 38).addBox(-5.3F, -13.5F, -2.6F, 3F, 1F, 6F).texOffs(40, 38).addBox(1.7F, -13.5F, -2.7F, 3F, 1F, 6F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("water", CubeListBuilder.create().texOffs(78, 50).addBox(-1F, 0.06F, -0.3F, 2F, 2F, 1F).texOffs(42, 50).addBox(-1.3F, 1.2F, -0.7F, 1F, 3F, 1F).texOffs(46, 50).addBox(0.2F, 1.6F, -0.9F, 1F, 3F, 1F).texOffs(118, 38).addBox(-1.4F, 4.1F, -1F, 3F, 4F, 1F).texOffs(76, 38).addBox(-1.2F, 8.4F, -4.9F, 1F, 6F, 1F).texOffs(100, 38).addBox(0.6F, 8.6F, -4.8F, 1F, 5F, 1F), PartPose.offset(0F, -2F, -4F));
        PartDefinition hair = head.addOrReplaceChild("hair", CubeListBuilder.create().texOffs(0, 50).addBox(-4.2F, -1.75F, 2.4F, 2F, 2.25F, 1F).texOffs(0, 45).addBox(-2.2F, -2.75F, 2.8F, 2F, 3.25F, 1F).texOffs(6, 50).addBox(0.4F, -2.25F, 2.6F, 2F, 2.75F, 1F).texOffs(84, 50).addBox(2.06F, -1.44F, 1.8F, 2F, 2F, 1F).texOffs(12, 50).addBox(-3.94F, -2.5F, -0.2F, 2F, 3F, 1F).texOffs(6, 45).addBox(-1.6F, -3.5F, 0.2F, 2F, 4F, 1F).texOffs(12, 45).addBox(0.8F, -3F, -0.2F, 2F, 3.5F, 1F).texOffs(18, 50).addBox(2.4F, -1.75F, -1.4F, 2F, 2.25F, 1F).texOffs(90, 50).addBox(-3F, -1.5F, -2.4F, 2F, 2F, 1F).texOffs(24, 50).addBox(-0.2F, -2F, -2.6F, 2F, 2.5F, 1F), PartPose.offset(0F, -7.5F, 0F));
        hair.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(50, 50).addBox(-0.5F, -1.275F, -0.5F, 1F, 2.55F, 1F), PartPose.offsetAndRotation(-2.2536F, -2.6348F, 2.6F, 0F, 0F, 0.1571F));
        hair.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(18, 45).addBox(-1F, -1.775F, -0.5F, 2F, 3.55F, 1F), PartPose.offsetAndRotation(0.7062F, -3.9622F, 3F, 0F, 0F, 0.2269F));
        hair.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(24, 45).addBox(-1F, -1.525F, -0.5F, 2F, 3.05F, 1F), PartPose.offsetAndRotation(3.6145F, -3.1291F, 2.8F, 0F, 0F, 0.2967F));
        hair.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(54, 50).addBox(-0.5F, -1.15F, -0.5F, 1F, 2.3F, 1F), PartPose.offsetAndRotation(3.9268F, -2.2613F, 2F, 0F, 0F, 0.1571F));
        hair.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(30, 45).addBox(-1F, -1.65F, -0.5F, 2F, 3.3F, 1F), PartPose.offsetAndRotation(-1.1219F, -3.5904F, 0F, 0F, 0F, 0.2269F));
        hair.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(94, 38).addBox(-1F, -2.15F, -0.5F, 2F, 4.3F, 1F), PartPose.offsetAndRotation(1.7972F, -4.9768F, 0.4F, 0F, 0F, 0.2967F));
        hair.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(42, 45).addBox(-0.5F, -1.9F, -0.5F, 1F, 3.8F, 1F), PartPose.offsetAndRotation(2.8441F, -4.5021F, 0F, 0F, 0F, 0.1571F));
        hair.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(30, 50).addBox(-1F, -1.275F, -0.5F, 2F, 2.55F, 1F), PartPose.offsetAndRotation(5.1937F, -2.4751F, -1.2F, 0F, 0F, 0.2269F));
        hair.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(36, 50).addBox(-1F, -1.15F, -0.5F, 2F, 2.3F, 1F), PartPose.offsetAndRotation(0.1048F, -2.0205F, -2.2F, 0F, 0F, 0.2967F));
        hair.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(58, 50).addBox(-0.5F, -1.4F, -0.5F, 1F, 2.8F, 1F), PartPose.offsetAndRotation(1.7659F, -3.0082F, -2.4F, 0F, 0F, 0.1571F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(108, 50).addBox(-0.2F, 9.8F, 0.4F, 1F, 1.6F, 1F).texOffs(54, 0).addBox(-3.8F, -2.6F, -1.4F, 1F, 11F, 3F).texOffs(108, 27).addBox(-2F, 4.06F, -2.8F, 2F, 7F, 1F).texOffs(50, 45).addBox(-3.9F, -3.2F, -1.3F, 6F, 1F, 3F).texOffs(104, 38).addBox(-2.6F, -3.9F, -1.4F, 3F, 1F, 4F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(112, 50).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(-2.4F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(62, 50).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(-1.1F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(66, 50).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(0.2F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(116, 50).addBox(-0.8F, 9.8F, 0.4F, 1F, 1.6F, 1F).texOffs(8, 27).addBox(2.8F, -2.6F, -1.94F, 1F, 8F, 3F).texOffs(64, 38).addBox(0F, 5.4F, -2.9F, 2F, 6F, 1F).texOffs(68, 45).addBox(-1.1F, -3.2F, -1.84F, 5F, 1F, 3F).texOffs(80, 38).addBox(0F, -3.8F, -2.8F, 2F, 1F, 5F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(120, 50).addBox(-0.44F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(70, 50).addBox(-0.5F, -1.3F, -0.5F, 1F, 2.6F, 1F), PartPose.offsetAndRotation(1.3F, 10.8388F, -1.3828F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(74, 50).addBox(-0.5F, -1.1F, -0.5F, 1F, 2.2F, 1F), PartPose.offsetAndRotation(2.6F, 10.6431F, -1.3412F, -0.2094F, 0F, 0F));
        body.addOrReplaceChild("belly", CubeListBuilder.create().texOffs(44, 16).addBox(-4.5F, -7F, -3.1F, 9F, 4F, 7F).texOffs(0, 0).addBox(-5.5F, -3F, -4.6F, 11F, 7F, 9F).texOffs(70, 0).addBox(-6.5F, -1.8F, -3.4F, 13F, 5F, 7F).texOffs(0, 38).addBox(-4.5F, -1.8F, -6.6F, 9F, 5F, 2F).texOffs(84, 45).addBox(-3F, -0.6F, -7.6F, 6F, 3F, 1F).texOffs(96, 50).addBox(1.8F, -1.2F, -7.1F, 2F, 2F, 1F).texOffs(124, 50).addBox(-3.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(0, 54).addBox(2.7F, -7.2F, -3.5F, 1F, 2F, 1F).texOffs(0, 16).addBox(-6F, -3.4F, -5.1F, 12F, 1F, 10F).texOffs(102, 50).addBox(-4.4F, -3.9F, -6.2F, 2F, 2F, 1F).texOffs(46, 45).addBox(-4.6F, -2.1F, -7.4F, 1F, 4F, 1F).texOffs(70, 38).addBox(-5.4F, -3.2F, -5.8F, 2F, 6F, 1F).texOffs(36, 45).addBox(-2.6F, -3.2F, -6.7F, 2F, 4F, 1F).texOffs(114, 27).addBox(3.2F, -3.2F, -6.7F, 2F, 7F, 1F), PartPose.offset(0F, -3F, -1F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(16, 27).addBox(-3.1F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(64, 27).addBox(-3.16F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(76, 16).addBox(-3.1F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(98, 45).addBox(-3.1F, 10.3F, -5.8F, 5F, 2F, 2F), PartPose.offset(-1.9F, 12F, 0F));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(36, 27).addBox(-1.9F, 1.2F, -2.5F, 5F, 4.6F, 5F).texOffs(86, 27).addBox(-1.84F, 5.6F, -3F, 5F, 2.8F, 6F).texOffs(100, 16).addBox(-1.9F, 8.3F, -3.8F, 5F, 4F, 7F).texOffs(112, 45).addBox(-1.9F, 10.3F, -5.8F, 5F, 2F, 2F), PartPose.offset(1.9F, 12F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition finned_frozen() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(50, 32).addBox(-2F, -9.4F, 2F, 4F, 4F, 2F).texOffs(36, 49).addBox(-1F, -8.4F, 3.8F, 2F, 2F, 1F).texOffs(0, 32).addBox(-4.5F, -7.8F, -2.5F, 9F, 1F, 5F).texOffs(16, 44).addBox(0F, -6.4F, -4.1F, 3F, 2F, 2F).texOffs(34, 44).addBox(-3.6F, -0.6F, -2.8F, 1F, 3F, 1F).texOffs(42, 49).addBox(0.8F, -0.6F, -3F, 1F, 2F, 1F).texOffs(0, 44).addBox(2.8F, -0.6F, -2.8F, 1F, 4F, 1F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 49).addBox(-0.4F, -4.3F, -5.5F, 5F, 1F, 2F).texOffs(50, 38).addBox(3.66F, -3.9F, -5.4F, 1F, 3F, 2F).texOffs(14, 49).addBox(-0.4F, -1.4F, -5.51F, 5F, 1F, 2F).texOffs(56, 38).addBox(-0.6F, -4F, -5.61F, 1F, 3F, 2F).texOffs(28, 49).addBox(0.5F, -3.3F, -5F, 3F, 2F, 1F).texOffs(54, 49).addBox(-1.5F, -3.94F, -4.9F, 1F, 1F, 1F).texOffs(58, 49).addBox(-1.4F, -1.5F, -4.8F, 1F, 1F, 1F).texOffs(0, 38).addBox(4.1F, -3F, -3.8F, 1F, 1F, 5F).texOffs(12, 38).addBox(3.4F, -2.8F, 3.9F, 1F, 5F, 1F).texOffs(46, 49).addBox(-2.6F, -0.4F, -4.4F, 1F, 2F, 1F).texOffs(4, 44).addBox(-1.4F, -0.4F, -4.6F, 1F, 4F, 1F).texOffs(38, 44).addBox(-0.2F, -0.4F, -4.5F, 1F, 3F, 1F).texOffs(42, 44).addBox(2F, -10.6F, 0F, 1F, 3F, 1F), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(40, 38).addBox(-1.5F, -1.5F, -1F, 3F, 3F, 2F), PartPose.offsetAndRotation(0.1F, -8.9454F, 3.4304F, -0.5236F, 0F, 0F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(26, 18).addBox(-3.5F, 7.8F, -2.5F, 5F, 2F, 5F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(16, 38).addBox(-0.5F, -2.2F, -0.5F, 1F, 4.4F, 1F), PartPose.offsetAndRotation(-2.4F, 11.0896F, -1.7509F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(28, 25).addBox(-0.5F, -3F, -0.5F, 1F, 6F, 1F), PartPose.offsetAndRotation(-1.2F, 11.8721F, -1.9172F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(20, 38).addBox(-0.5F, -2.5F, -0.5F, 1F, 5F, 1F), PartPose.offsetAndRotation(0F, 11.383F, -1.8132F, -0.2094F, 0F, 0F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(0, 25).addBox(-1.5F, 7.8F, -2.5F, 5F, 2F, 5F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(24, 38).addBox(-0.5F, -2.2F, -0.5F, 1F, 4.4F, 1F), PartPose.offsetAndRotation(0.4F, 11.0896F, -1.7509F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(32, 25).addBox(-0.5F, -3F, -0.5F, 1F, 6F, 1F), PartPose.offsetAndRotation(1.6F, 11.8721F, -1.9172F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(28, 38).addBox(-0.5F, -2.5F, -0.5F, 1F, 5F, 1F), PartPose.offsetAndRotation(2.8F, 11.383F, -1.8132F, -0.2094F, 0F, 0F));
        PartDefinition hose1 = body.addOrReplaceChild("hose_1", CubeListBuilder.create().texOffs(46, 44).addBox(-0.6F, 3.6F, 1.4F, 1F, 3F, 1F).texOffs(8, 44).addBox(0.8F, 5F, 2.2F, 1F, 4F, 1F), PartPose.offset(0F, -7F, 4.6F));
        hose1.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, 0F, -1F, 2F, 7.29F, 2F), PartPose.offsetAndRotation(-0.037F, -0.3698F, -0.1479F, 2.7628F, 0F, 3.0419F));
        PartDefinition hose2 = hose1.addOrReplaceChild("hose_2", CubeListBuilder.create().texOffs(12, 44).addBox(-0.2F, 3.2F, 1.4F, 1F, 4F, 1F).texOffs(50, 44).addBox(1F, 5.4F, 1.6F, 1F, 3F, 1F), PartPose.offset(0.6F, 6F, 2.4F));
        hose2.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(38, 0).addBox(-1F, 0F, -1F, 2F, 6.9644F, 2F), PartPose.offsetAndRotation(-0.0649F, -0.3893F, -0.0649F, 2.9787F, 0F, 2.9764F));
        PartDefinition hose3 = hose2.addOrReplaceChild("hose_3", CubeListBuilder.create(), PartPose.offset(1F, 6F, 1F));
        hose3.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(8, 0).addBox(-1F, 0F, -1F, 2F, 7.4302F, 2F), PartPose.offsetAndRotation(-0.1086F, -0.3258F, -0.2051F, 2.6031F, 0F, 2.8198F));
        hose3.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(20, 25).addBox(-1F, 0F, -1F, 2F, 4.6158F, 2F), PartPose.offsetAndRotation(1.7581F, 5.2742F, 3.0226F, 1.8907F, -0.1107F, 3.1416F));
        hose3.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(50, 49).addBox(-0.5F, 0F, -0.5F, 1F, 1.6763F, 1F), PartPose.offsetAndRotation(2.2F, 6.6F, 7F, 1.2679F, 0F, 2.2143F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(36, 25).addBox(-0.5F, 0F, -0.5F, 1F, 5.265F, 1F), PartPose.offsetAndRotation(2.6F, -7.6F, 3F, -0.3897F, 0F, -2.8069F));
        body.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(32, 38).addBox(-0.56F, 0F, -0.5F, 1F, 4.4632F, 1F), PartPose.offsetAndRotation(4.2F, -12.2F, 1F, -1.0187F, 0F, 0.3488F));
        body.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(36, 38).addBox(-0.5F, 0F, -0.5F, 1F, 4.3909F, 1F), PartPose.offsetAndRotation(3.4F, -10F, -2.8F, -0.0456F, 0F, 0.4229F));
        body.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(32, 10).addBox(-1F, -3F, -1F, 2F, 6F, 2F), PartPose.offsetAndRotation(-4.7151F, -11.2624F, 3.7361F, -0.4458F, -0.2073F, -0.4066F));
        body.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(46, 0).addBox(-1F, -3.5F, -1F, 2F, 7F, 2F), PartPose.offsetAndRotation(4.8236F, -11.5048F, 3.9713F, -0.4522F, 0.1921F, 0.3746F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        PartDefinition leftLeg = root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(26, 44).addBox(-1.3F, 3.6F, -2.7F, 3F, 3F, 1F), PartPose.offset(1.9F, 12F, 0F));
        leftLeg.addOrReplaceChild("flipper", CubeListBuilder.create().texOffs(16, 0).addBox(-2.4F, -1.3F, -3F, 5F, 3F, 6F).texOffs(28, 32).addBox(-2.9F, 0.3F, -8F, 6F, 1F, 5F).texOffs(0, 18).addBox(-3.4F, 0.5F, -14F, 7F, 1F, 6F).texOffs(0, 10).addBox(-3F, -0.3F, -9.6F, 1F, 1F, 7F).texOffs(16, 10).addBox(2.2F, -0.3F, -9.6F, 1F, 1F, 7F), PartPose.offset(0.5F, 10.5F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    private static LayerDefinition finned_barnacled() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(62, 10).addBox(-2F, -9.4F, 2F, 4F, 4F, 2F).texOffs(64, 28).addBox(-1F, -8.4F, 3.8F, 2F, 2F, 1F).texOffs(12, 10).addBox(-4.5F, -7.8F, -2.5F, 9F, 1F, 5F).texOffs(96, 23).addBox(0F, -6.4F, -4.1F, 3F, 2F, 2F).texOffs(106, 28).addBox(-3.8F, -3F, -2.7F, 1F, 2F, 1F).texOffs(110, 28).addBox(-1.6F, -3F, -2.7F, 1F, 2F, 1F).texOffs(114, 28).addBox(0.6F, -3F, -2.7F, 1F, 2F, 1F).texOffs(118, 28).addBox(2.8F, -3F, -2.7F, 1F, 2F, 1F).texOffs(70, 28).addBox(-3F, -3F, 1.7F, 2F, 2F, 1F).texOffs(76, 28).addBox(1F, -3F, 1.7F, 2F, 2F, 1F).texOffs(82, 28).addBox(-4.2F, -10F, -3F, 2F, 2F, 1F).texOffs(70, 17).addBox(-4.1F, -4.7F, -3.6F, 3F, 3F, 2F).texOffs(80, 17).addBox(-3.9F, -10.1F, 1.6F, 3F, 3F, 2F).texOffs(90, 17).addBox(-4.5F, -3.7F, 1.6F, 3F, 3F, 2F).texOffs(88, 28).addBox(-1.4F, -6.4F, 1.8F, 2F, 2F, 1F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(4, 28).addBox(-0.4F, -4.3F, -5.5F, 5F, 1F, 2F).texOffs(30, 23).addBox(3.66F, -3.9F, -5.4F, 1F, 3F, 2F).texOffs(18, 28).addBox(-0.4F, -1.4F, -5.51F, 5F, 1F, 2F).texOffs(36, 23).addBox(-0.6F, -4F, -5.61F, 1F, 3F, 2F).texOffs(32, 28).addBox(0.5F, -3.3F, -5F, 3F, 2F, 1F).texOffs(24, 32).addBox(-1.5F, -3.94F, -4.9F, 1F, 1F, 1F).texOffs(28, 32).addBox(-1.4F, -1.5F, -4.8F, 1F, 1F, 1F).texOffs(74, 10).addBox(4.1F, -3F, -3.8F, 1F, 1F, 5F).texOffs(10, 17).addBox(3.4F, -2.8F, 3.9F, 1F, 5F, 1F).texOffs(22, 17).addBox(-5.1F, -9.6F, -3.1F, 3F, 2F, 3F).texOffs(34, 17).addBox(-3.1F, -9.6F, 0.3F, 3F, 2F, 3F).texOffs(40, 28).addBox(-4.4F, -8.54F, 1.4F, 2F, 1F, 2F).texOffs(48, 28).addBox(-1.6F, -8.6F, -2.4F, 2F, 1F, 2F).texOffs(98, 10).addBox(-5.6F, -7.1F, -2.1F, 2F, 3F, 3F).texOffs(106, 23).addBox(-4.6F, -3.2F, 0.6F, 1F, 2F, 2F).texOffs(100, 17).addBox(-4.4F, -3.4F, -5.6F, 3F, 3F, 2F).texOffs(94, 28).addBox(-4.2F, -5.2F, -4.54F, 2F, 2F, 1F), PartPose.offset(0F, -12F, 0F));
        head.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(42, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.448F, -1.2999F, 0.8471F, -0.2791F, 0.0096F, 0.0336F));
        head.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(48, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-5.5228F, 0.2288F, -0.8F, 0F, 0F, -0.2094F));
        head.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(54, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.9082F, -1.731F, -1.8933F, 0.2522F, 0.1211F, -0.4384F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(122, 28).addBox(-0.2F, 9.8F, 0.4F, 1F, 1.4F, 1F).texOffs(46, 0).addBox(-3.8F, -3.4F, -3F, 5F, 2F, 6F).texOffs(46, 17).addBox(-3.9F, -5F, -2.3F, 3F, 2F, 3F).texOffs(58, 17).addBox(-2.02F, -4.94F, -0.1F, 3F, 2F, 3F).texOffs(56, 28).addBox(-4F, -4F, 0.8F, 2F, 1F, 2F).texOffs(108, 10).addBox(-4.8F, -0.1F, -1.1F, 2F, 3F, 3F).texOffs(112, 23).addBox(-3.6F, 4F, -1.9F, 1F, 2F, 2F).texOffs(118, 10).addBox(-4.54F, 5.7F, -0.9F, 2F, 3F, 3F).texOffs(110, 17).addBox(-3.1F, 2.9F, -3.6F, 3F, 3F, 2F).texOffs(0, 23).addBox(-2.9F, 0.5F, 1.6F, 3F, 3F, 2F).texOffs(100, 28).addBox(-2.6F, 4.6F, 1.6F, 2F, 2F, 1F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -0.9F, -0.5F, 1F, 1.8F, 1F), PartPose.offsetAndRotation(-2.4F, 10.4475F, -1.2996F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(124, 23).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(-1.1F, 10.7409F, -1.362F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(4, 32).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0.2F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(86, 10).addBox(-2.5F, -2.5F, -0.5F, 5F, 5F, 1F), PartPose.offsetAndRotation(-1.6762F, -0.8188F, -2.0855F, -0.1708F, -0.0361F, -0.2063F));
        rightArm.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(60, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-3.5681F, -1.1791F, 1.8698F, -0.2752F, -0.0479F, -0.1679F));
        rightArm.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(66, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.6533F, 0.4263F, 0.2F, 0F, 0F, -0.4189F));
        rightArm.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(72, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-4.0295F, -1.4565F, -0.8719F, 0.2222F, 0.1705F, -0.6442F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(8, 32).addBox(-0.8F, 9.8F, 0.4F, 1F, 1.4F, 1F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(12, 32).addBox(-0.5F, -0.9F, -0.5F, 1F, 1.8F, 1F), PartPose.offsetAndRotation(0F, 10.4475F, -1.2996F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(0, 28).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(1.3F, 10.7409F, -1.362F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(16, 32).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(2.6F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        PartDefinition hose1 = body.addOrReplaceChild("hose_1", CubeListBuilder.create(), PartPose.offset(0F, -7F, 4.6F));
        hose1.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, 0F, -1F, 2F, 7.29F, 2F), PartPose.offsetAndRotation(-0.037F, -0.3698F, -0.1479F, 2.7628F, 0F, 3.0419F));
        PartDefinition hose2 = hose1.addOrReplaceChild("hose_2", CubeListBuilder.create(), PartPose.offset(0.6F, 6F, 2.4F));
        hose2.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(38, 0).addBox(-1F, 0F, -1F, 2F, 6.9644F, 2F), PartPose.offsetAndRotation(-0.0649F, -0.3893F, -0.0649F, 2.9787F, 0F, 2.9764F));
        PartDefinition hose3 = hose2.addOrReplaceChild("hose_3", CubeListBuilder.create(), PartPose.offset(1F, 6F, 1F));
        hose3.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(8, 0).addBox(-1F, 0F, -1F, 2F, 7.4302F, 2F), PartPose.offsetAndRotation(-0.1086F, -0.3258F, -0.2051F, 2.6031F, 0F, 2.8198F));
        hose3.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, 0F, -1F, 2F, 4.6158F, 2F), PartPose.offsetAndRotation(1.7581F, 5.2742F, 3.0226F, 1.8907F, -0.1107F, 3.1416F));
        hose3.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(20, 32).addBox(-0.5F, 0F, -0.5F, 1F, 1.6763F, 1F), PartPose.offsetAndRotation(2.2F, 6.6F, 7F, 1.2679F, 0F, 2.2143F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(8, 10).addBox(-0.5F, 0F, -0.5F, 1F, 5.265F, 1F), PartPose.offsetAndRotation(2.6F, -7.6F, 3F, -0.3897F, 0F, -2.8069F));
        body.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(14, 17).addBox(-0.56F, 0F, -0.5F, 1F, 4.4632F, 1F), PartPose.offsetAndRotation(4.2F, -12.2F, 1F, -1.0187F, 0F, 0.3488F));
        body.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(18, 17).addBox(-0.5F, 0F, -0.5F, 1F, 4.3909F, 1F), PartPose.offsetAndRotation(3.4F, -10F, -2.8F, -0.0456F, 0F, 0.4229F));
        body.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(10, 23).addBox(-2F, -2F, -0.5F, 4F, 4F, 1F), PartPose.offsetAndRotation(-1.3724F, -2.6372F, -1.9F, 0F, 0F, 0.3142F));
        PartDefinition rightLeg = root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(0, 17).addBox(-3.6F, 1.1F, -1.1F, 2F, 3F, 3F).texOffs(118, 23).addBox(-2.6F, 5.4F, -1.8F, 1F, 2F, 2F).texOffs(20, 23).addBox(-1.9F, 2.7F, -4F, 3F, 3F, 2F), PartPose.offset(-1.9F, 12F, 0F));
        rightLeg.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(78, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-1.7966F, 7.7195F, 0.0416F, -0.2786F, 0.0192F, 0.0671F));
        rightLeg.addOrReplaceChild("p24", CubeListBuilder.create().texOffs(84, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-2.8681F, 9.236F, -1.6F, 0F, 0F, -0.1745F));
        rightLeg.addOrReplaceChild("p25", CubeListBuilder.create().texOffs(90, 23).addBox(-0.5F, -1.5F, -1F, 1F, 3F, 2F), PartPose.offsetAndRotation(-2.2533F, 7.2629F, -2.695F, 0.2562F, 0.1123F, -0.4044F));
        PartDefinition leftLeg = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        leftLeg.addOrReplaceChild("flipper", CubeListBuilder.create().texOffs(16, 0).addBox(-2.4F, -1.3F, -3F, 5F, 3F, 6F).texOffs(40, 10).addBox(-2.9F, 0.3F, -8F, 6F, 1F, 5F).texOffs(100, 0).addBox(-3.4F, 0.5F, -14F, 7F, 1F, 6F).texOffs(68, 0).addBox(-3F, -0.3F, -9.6F, 1F, 1F, 7F).texOffs(84, 0).addBox(2.2F, -0.3F, -9.6F, 1F, 1F, 7F), PartPose.offset(0.5F, 10.5F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition finned_weeded() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(72, 24).addBox(-2F, -9.4F, 2F, 4F, 4F, 2F).texOffs(56, 37).addBox(-1F, -8.4F, 3.8F, 2F, 2F, 1F).texOffs(8, 24).addBox(-4.5F, -7.8F, -2.5F, 9F, 1F, 5F).texOffs(114, 31).addBox(0F, -6.4F, -4.1F, 3F, 2F, 2F).texOffs(74, 37).addBox(-3.8F, -3F, -2.7F, 1F, 2F, 1F).texOffs(78, 37).addBox(-1.6F, -3F, -2.7F, 1F, 2F, 1F).texOffs(82, 37).addBox(0.6F, -3F, -2.7F, 1F, 2F, 1F).texOffs(86, 37).addBox(2.8F, -3F, -2.7F, 1F, 2F, 1F).texOffs(62, 37).addBox(-3F, -3F, 1.7F, 2F, 2F, 1F).texOffs(68, 37).addBox(1F, -3F, 1.7F, 2F, 2F, 1F).texOffs(46, 0).addBox(-5.2F, -13F, -3.4F, 3F, 9F, 1F).texOffs(22, 0).addBox(1.6F, -12.94F, -3.2F, 3F, 12F, 1F).texOffs(98, 16).addBox(-1.2F, -10F, -3.6F, 2F, 6F, 1F).texOffs(6, 0).addBox(-4.4F, -13F, 3.06F, 3F, 13F, 1F).texOffs(30, 0).addBox(1.4F, -13F, 2.8F, 3F, 10F, 1F).texOffs(0, 0).addBox(-1.4F, -12F, 3.2F, 2F, 15F, 1F).texOffs(54, 16).addBox(-5.3F, -13.5F, -2.6F, 3F, 1F, 6F).texOffs(72, 16).addBox(1.7F, -13.5F, -2.7F, 3F, 1F, 6F), PartPose.offset(0F, 12F, 0F));
        PartDefinition head = body.addOrReplaceChild("head", CubeListBuilder.create().texOffs(20, 37).addBox(-0.4F, -4.3F, -5.5F, 5F, 1F, 2F).texOffs(30, 31).addBox(3.66F, -3.9F, -5.4F, 1F, 3F, 2F).texOffs(34, 37).addBox(-0.4F, -1.4F, -5.51F, 5F, 1F, 2F).texOffs(36, 31).addBox(-0.6F, -4F, -5.61F, 1F, 3F, 2F).texOffs(48, 37).addBox(0.5F, -3.3F, -5F, 3F, 2F, 1F).texOffs(118, 37).addBox(-1.5F, -3.94F, -4.9F, 1F, 1F, 1F).texOffs(122, 37).addBox(-1.4F, -1.5F, -4.8F, 1F, 1F, 1F).texOffs(84, 24).addBox(4.1F, -3F, -3.8F, 1F, 1F, 5F).texOffs(0, 31).addBox(3.4F, -2.8F, 3.9F, 1F, 5F, 1F), PartPose.offset(0F, -12F, 0F));
        PartDefinition hair = head.addOrReplaceChild("hair", CubeListBuilder.create(), PartPose.offset(0F, -7.5F, 0F));
        hair.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(42, 31).addBox(-1F, -1.6875F, -0.5F, 2F, 3.375F, 1F), PartPose.offsetAndRotation(-3.2F, 0.8497F, 3.0163F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p16", CubeListBuilder.create().texOffs(72, 31).addBox(-0.5F, -1.8375F, -0.5F, 1F, 3.675F, 1F), PartPose.offsetAndRotation(-2.1656F, -1.7998F, 4.7056F, -0.6572F, 0.0965F, 0.1242F));
        hair.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(96, 24).addBox(-1F, -2.4375F, -0.5F, 2F, 4.875F, 1F), PartPose.offsetAndRotation(-1.2F, 0.5049F, 3.7933F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p18", CubeListBuilder.create().texOffs(104, 16).addBox(-1F, -2.5875F, -0.5F, 2F, 5.175F, 1F), PartPose.offsetAndRotation(0.8889F, -3.1797F, 6.2913F, -0.6507F, 0.1389F, 0.18F));
        hair.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(102, 24).addBox(-1F, -2.0625F, -0.5F, 2F, 4.125F, 1F), PartPose.offsetAndRotation(1.4F, 0.6773F, 3.4048F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p20", CubeListBuilder.create().texOffs(108, 24).addBox(-1F, -2.2125F, -0.5F, 2F, 4.425F, 1F), PartPose.offsetAndRotation(3.8155F, -2.3435F, 5.3842F, -0.6417F, 0.181F, 0.2364F));
        hair.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(0, 37).addBox(-0.94F, -1.44F, -0.5F, 2F, 3F, 1F), PartPose.offsetAndRotation(3F, 0.628F, 2.4281F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p22", CubeListBuilder.create().texOffs(76, 31).addBox(-0.5F, -1.65F, -0.5F, 1F, 3.3F, 1F), PartPose.offsetAndRotation(4.005F, -1.7278F, 3.8879F, -0.6572F, 0.0965F, 0.1242F));
        hair.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(114, 24).addBox(-0.94F, -2.25F, -0.5F, 2F, 4.5F, 1F), PartPose.offsetAndRotation(-3F, -1.1943F, 1.3138F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p24", CubeListBuilder.create().texOffs(120, 24).addBox(-1F, -2.4F, -0.5F, 2F, 4.8F, 1F), PartPose.offsetAndRotation(-0.9532F, -4.5872F, 3.5839F, -0.6507F, 0.1389F, 0.18F));
        hair.addOrReplaceChild("p25", CubeListBuilder.create().texOffs(110, 16).addBox(-1F, -3F, -0.5F, 2F, 6F, 1F), PartPose.offsetAndRotation(-0.6F, -1.5391F, 2.0908F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p26", CubeListBuilder.create().texOffs(16, 16).addBox(-1F, -3.15F, -0.5F, 2F, 6.3F, 1F), PartPose.offsetAndRotation(2.0896F, -6.0051F, 5.1993F, -0.6417F, 0.181F, 0.2364F));
        hair.addOrReplaceChild("p27", CubeListBuilder.create().texOffs(116, 16).addBox(-1F, -2.625F, -0.5F, 2F, 5.25F, 1F), PartPose.offsetAndRotation(1.8F, -1.4898F, 1.5447F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p28", CubeListBuilder.create().texOffs(0, 24).addBox(-0.5F, -2.775F, -0.5F, 1F, 5.55F, 1F), PartPose.offsetAndRotation(2.981F, -5.6077F, 4.3812F, -0.6572F, 0.0965F, 0.1242F));
        hair.addOrReplaceChild("p29", CubeListBuilder.create().texOffs(48, 31).addBox(-1F, -1.6875F, -0.5F, 2F, 3.375F, 1F), PartPose.offsetAndRotation(3.4F, -1.4899F, 0.0219F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p30", CubeListBuilder.create().texOffs(54, 31).addBox(-1F, -1.8375F, -0.5F, 2F, 3.675F, 1F), PartPose.offsetAndRotation(5.3202F, -4.0076F, 1.6082F, -0.6507F, 0.1389F, 0.18F));
        hair.addOrReplaceChild("p31", CubeListBuilder.create().texOffs(6, 37).addBox(-1F, -1.5F, -0.5F, 2F, 3F, 1F), PartPose.offsetAndRotation(-2F, -1.9578F, -0.8816F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p32", CubeListBuilder.create().texOffs(60, 31).addBox(-1F, -1.65F, -0.5F, 2F, 3.3F, 1F), PartPose.offsetAndRotation(0.251F, -4.1114F, 0.4204F, -0.6417F, 0.181F, 0.2364F));
        hair.addOrReplaceChild("p33", CubeListBuilder.create().texOffs(66, 31).addBox(-1F, -1.875F, -0.5F, 2F, 3.75F, 1F), PartPose.offsetAndRotation(0.8F, -2.3764F, -0.8083F, -0.6632F, 0F, 0F));
        hair.addOrReplaceChild("p34", CubeListBuilder.create().texOffs(4, 31).addBox(-0.5F, -2.025F, -0.5F, 1F, 4.05F, 1F), PartPose.offsetAndRotation(1.8637F, -5.3196F, 1.1105F, -0.6572F, 0.0965F, 0.1242F));
        PartDefinition rightArm = body.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(90, 37).addBox(-0.2F, 9.8F, 0.4F, 1F, 1.4F, 1F).texOffs(14, 0).addBox(-3.8F, -2.6F, -1.4F, 1F, 11F, 3F).texOffs(22, 16).addBox(-2F, 4F, -2.8F, 2F, 7F, 1F).texOffs(80, 31).addBox(-3.9F, -3.2F, -1.3F, 6F, 1F, 3F).texOffs(16, 31).addBox(-2.6F, -3.9F, -1.4F, 3F, 1F, 4F), PartPose.offset(-5F, -10F, 0F));
        rightArm.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(94, 37).addBox(-0.5F, -0.9F, -0.5F, 1F, 1.8F, 1F), PartPose.offsetAndRotation(-2.4F, 10.4475F, -1.2996F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p10", CubeListBuilder.create().texOffs(12, 37).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(-1.1F, 10.7409F, -1.362F, -0.2094F, 0F, 0F));
        rightArm.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(98, 37).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(0.2F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        PartDefinition leftArm = body.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(102, 37).addBox(-0.8F, 9.8F, 0.4F, 1F, 1.4F, 1F).texOffs(38, 0).addBox(2.8F, -2.6F, -1.94F, 1F, 8F, 3F).texOffs(122, 16).addBox(0F, 5.4F, -2.9F, 2F, 6F, 1F).texOffs(98, 31).addBox(-1.1F, -3.2F, -1.84F, 5F, 1F, 3F).texOffs(58, 24).addBox(0F, -3.8F, -2.8F, 2F, 1F, 5F), PartPose.offset(5F, -10F, 0F));
        leftArm.addOrReplaceChild("p12", CubeListBuilder.create().texOffs(106, 37).addBox(-0.5F, -0.9F, -0.5F, 1F, 1.8F, 1F), PartPose.offsetAndRotation(0F, 10.4475F, -1.2996F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(16, 37).addBox(-0.5F, -1.2F, -0.5F, 1F, 2.4F, 1F), PartPose.offsetAndRotation(1.3F, 10.7409F, -1.362F, -0.2094F, 0F, 0F));
        leftArm.addOrReplaceChild("p14", CubeListBuilder.create().texOffs(110, 37).addBox(-0.5F, -1F, -0.5F, 1F, 2F, 1F), PartPose.offsetAndRotation(2.6F, 10.5453F, -1.3204F, -0.2094F, 0F, 0F));
        PartDefinition hose1 = body.addOrReplaceChild("hose_1", CubeListBuilder.create(), PartPose.offset(0F, -7F, 4.6F));
        hose1.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(54, 0).addBox(-1F, 0F, -1F, 2F, 7.29F, 2F), PartPose.offsetAndRotation(-0.037F, -0.3698F, -0.1479F, 2.7628F, 0F, 3.0419F));
        PartDefinition hose2 = hose1.addOrReplaceChild("hose_2", CubeListBuilder.create(), PartPose.offset(0.6F, 6F, 2.4F));
        hose2.addOrReplaceChild("p2", CubeListBuilder.create().texOffs(92, 0).addBox(-1F, 0F, -1F, 2F, 6.9644F, 2F), PartPose.offsetAndRotation(-0.0649F, -0.3893F, -0.0649F, 2.9787F, 0F, 2.9764F));
        PartDefinition hose3 = hose2.addOrReplaceChild("hose_3", CubeListBuilder.create(), PartPose.offset(1F, 6F, 1F));
        hose3.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(62, 0).addBox(-1F, 0F, -1F, 2F, 7.4302F, 2F), PartPose.offsetAndRotation(-0.1086F, -0.3258F, -0.2051F, 2.6031F, 0F, 2.8198F));
        hose3.addOrReplaceChild("p4", CubeListBuilder.create().texOffs(90, 16).addBox(-1F, 0F, -1F, 2F, 4.6158F, 2F), PartPose.offsetAndRotation(1.7581F, 5.2742F, 3.0226F, 1.8907F, -0.1107F, 3.1416F));
        hose3.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(114, 37).addBox(-0.5F, 0F, -0.5F, 1F, 1.6763F, 1F), PartPose.offsetAndRotation(2.2F, 6.6F, 7F, 1.2679F, 0F, 2.2143F));
        body.addOrReplaceChild("p6", CubeListBuilder.create().texOffs(4, 24).addBox(-0.5F, 0F, -0.5F, 1F, 5.265F, 1F), PartPose.offsetAndRotation(2.6F, -7.6F, 3F, -0.3897F, 0F, -2.8069F));
        body.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(8, 31).addBox(-0.56F, 0F, -0.5F, 1F, 4.4632F, 1F), PartPose.offsetAndRotation(4.2F, -12.2F, 1F, -1.0187F, 0F, 0.3488F));
        body.addOrReplaceChild("p8", CubeListBuilder.create().texOffs(12, 31).addBox(-0.5F, 0F, -0.5F, 1F, 4.3909F, 1F), PartPose.offsetAndRotation(3.4F, -10F, -2.8F, -0.0456F, 0F, 0.4229F));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12F, 0F));
        PartDefinition leftLeg = root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12F, 0F));
        leftLeg.addOrReplaceChild("flipper", CubeListBuilder.create().texOffs(70, 0).addBox(-2.4F, -1.3F, -3F, 5F, 3F, 6F).texOffs(36, 24).addBox(-2.9F, 0.3F, -8F, 6F, 1F, 5F).texOffs(28, 16).addBox(-3.4F, 0.5F, -14F, 7F, 1F, 6F).texOffs(100, 0).addBox(-3F, -0.3F, -9.6F, 1F, 1F, 7F).texOffs(0, 16).addBox(2.2F, -0.3F, -9.6F, 1F, 1F, 7F), PartPose.offset(0.5F, 10.5F, 0F));
        return LayerDefinition.create(mesh, 128, 128);
    }
}
