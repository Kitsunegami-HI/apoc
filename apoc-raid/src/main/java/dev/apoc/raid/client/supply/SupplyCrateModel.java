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
        root.addOrReplaceChild("crate", CubeListBuilder.create().texOffs(224, 0).addBox(-11F, -2F, -10F, 3F, 2F, 20F).texOffs(176, 0).addBox(-2F, -2F, -10F, 4F, 2F, 20F).texOffs(224, 0).addBox(8F, -2F, -10F, 3F, 2F, 20F).texOffs(34, 73).addBox(-11F, -4F, -9F, 22F, 2F, 18F).texOffs(458, 95).addBox(-11F, -17F, -10F, 22F, 13F, 1F, EnumSet.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH)).texOffs(0, 111).addBox(-11F, -17F, 9F, 22F, 13F, 1F, EnumSet.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH)).texOffs(4, 0).addBox(11F, -17F, -9F, 1F, 13F, 18F, EnumSet.of(Direction.DOWN, Direction.WEST, Direction.EAST)).texOffs(42, 0).addBox(-12F, -17F, -9F, 1F, 13F, 18F, EnumSet.of(Direction.DOWN, Direction.WEST, Direction.EAST)).texOffs(446, 73).addBox(-12.5F, -17F, -10.5F, 3F, 15F, 3F).addBox(-12.5F, -17F, 7.5F, 3F, 15F, 3F).addBox(9.5F, -17F, -10.5F, 3F, 15F, 3F).addBox(9.5F, -17F, 7.5F, 3F, 15F, 3F).texOffs(446, 95).addBox(-7F, -17F, -10.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST)).texOffs(452, 95).addBox(-7F, -17F, 9.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.EAST, Direction.SOUTH)).texOffs(446, 95).addBox(5F, -17F, -10.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.NORTH, Direction.EAST)).texOffs(452, 95).addBox(5F, -17F, 9.6F, 2F, 14F, 1F, EnumSet.of(Direction.WEST, Direction.EAST, Direction.SOUTH)), PartPose.offset(0F, 24F, 0F));
        root.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(84, 0).addBox(-12.5F, -2F, -20.5F, 25F, 2F, 21F).texOffs(114, 73).addBox(-11F, -3F, -19.5F, 3F, 1F, 19F).addBox(8F, -3F, -19.5F, 3F, 1F, 19F).texOffs(270, 0).addBox(-7F, -2.3F, -20.7F, 2F, 1F, 21F, EnumSet.of(Direction.DOWN, Direction.NORTH)).texOffs(102, 125).addBox(-7.5F, -2F, -21.2F, 3F, 3F, 1F).texOffs(270, 0).addBox(5F, -2.3F, -20.7F, 2F, 1F, 21F, EnumSet.of(Direction.DOWN, Direction.NORTH)).texOffs(102, 125).addBox(4.5F, -2F, -21.2F, 3F, 3F, 1F).texOffs(110, 125).addBox(-12F, -3.5F, -20F, 2F, 1.5F, 2F).addBox(-12F, -3.5F, -2F, 2F, 1.5F, 2F).addBox(10F, -3.5F, -20F, 2F, 1.5F, 2F).addBox(10F, -3.5F, -2F, 2F, 1.5F, 2F), PartPose.offset(0F, 7F, 10F));
        PartDefinition parachute = root.addOrReplaceChild("parachute", CubeListBuilder.create(), PartPose.offset(0F, 4F, 0F));
        parachute.addOrReplaceChild("p1", CubeListBuilder.create().texOffs(316, 0).addBox(0F, 0F, 0F, 16F, 21F, 1F, FRONT), PartPose.offsetAndRotation(-5.6876F, -107.6325F, -9.6831F, -1.2723F, -0.2618F, 0F));
        parachute.addOrReplaceChild("p2", CubeListBuilder.create().mirror().texOffs(316, 0).addBox(-16F, 0F, 0F, 16F, 21F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(5.6876F, -107.6325F, -9.6831F, -1.2723F, 0.2618F, 0F));
        parachute.addOrReplaceChild("p3", CubeListBuilder.create().texOffs(158, 73).addBox(0F, 0F, 0F, 23F, 18F, 1F, FRONT), PartPose.offsetAndRotation(-4.1327F, -101.9836F, -29.0091F, -0.867F, -0.2618F, 0F));
        parachute.addOrReplaceChild("p4", CubeListBuilder.create().mirror().texOffs(158, 73).addBox(-23F, 0F, 0F, 23F, 18F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(4.1327F, -101.9836F, -29.0091F, -0.867F, 0.2618F, 0F));
        parachute.addOrReplaceChild("p5", CubeListBuilder.create().texOffs(458, 73).addBox(0F, 0F, 0F, 25F, 15F, 1F, FRONT), PartPose.offsetAndRotation(-1.7184F, -91.465F, -41.8833F, -0.3173F, -0.2618F, 0F));
        parachute.addOrReplaceChild("p6", CubeListBuilder.create().mirror().texOffs(458, 73).addBox(-25F, 0F, 0F, 25F, 15F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(1.7184F, -91.465F, -41.8833F, -0.3173F, 0.2618F, 0F));
        parachute.addOrReplaceChild("p7", CubeListBuilder.create().texOffs(350, 0).addBox(0F, 0F, 0F, 16F, 21F, 1F, FRONT), PartPose.offsetAndRotation(-0.0841F, -107.6325F, -11.2296F, -1.2723F, -0.7854F, 0F));
        parachute.addOrReplaceChild("p8", CubeListBuilder.create().mirror().texOffs(350, 0).addBox(-16F, 0F, 0F, 16F, 21F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(0.0841F, -107.6325F, -11.2296F, -1.2723F, 0.7854F, 0F));
        parachute.addOrReplaceChild("p9", CubeListBuilder.create().texOffs(206, 73).addBox(0F, 0F, 0F, 23F, 18F, 1F, FRONT), PartPose.offsetAndRotation(10.9256F, -101.9836F, -27.189F, -0.867F, -0.7854F, 0F));
        parachute.addOrReplaceChild("p10", CubeListBuilder.create().mirror().texOffs(206, 73).addBox(-23F, 0F, 0F, 23F, 18F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-10.9256F, -101.9836F, -27.189F, -0.867F, 0.7854F, 0F));
        parachute.addOrReplaceChild("p11", CubeListBuilder.create().texOffs(0, 95).addBox(0F, 0F, 0F, 25F, 15F, 1F, FRONT), PartPose.offsetAndRotation(19.4535F, -91.465F, -37.1311F, -0.3173F, -0.7854F, 0F));
        parachute.addOrReplaceChild("p12", CubeListBuilder.create().mirror().texOffs(0, 95).addBox(-25F, 0F, 0F, 25F, 15F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-19.4535F, -91.465F, -37.1311F, -0.3173F, 0.7854F, 0F));
        parachute.addOrReplaceChild("p13", CubeListBuilder.create().texOffs(384, 0).addBox(0F, 0F, 0F, 16F, 21F, 1F, FRONT), PartPose.offsetAndRotation(5.542F, -107.6325F, -9.7672F, -1.2723F, -1.309F, 0F));
        parachute.addOrReplaceChild("p14", CubeListBuilder.create().mirror().texOffs(384, 0).addBox(-16F, 0F, 0F, 16F, 21F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-5.542F, -107.6325F, -9.7672F, -1.2723F, 1.309F, 0F));
        parachute.addOrReplaceChild("p15", CubeListBuilder.create().texOffs(254, 73).addBox(0F, 0F, 0F, 23F, 18F, 1F, FRONT), PartPose.offsetAndRotation(23.0563F, -101.9836F, -18.0836F, -0.867F, -1.309F, 0F));
        parachute.addOrReplaceChild("p16", CubeListBuilder.create().mirror().texOffs(254, 73).addBox(-23F, 0F, 0F, 23F, 18F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-23.0563F, -101.9836F, -18.0836F, -0.867F, 1.309F, 0F));
        parachute.addOrReplaceChild("p17", CubeListBuilder.create().texOffs(52, 95).addBox(0F, 0F, 0F, 25F, 15F, 1F, FRONT), PartPose.offsetAndRotation(35.4128F, -91.465F, -22.4298F, -0.3173F, -1.309F, 0F));
        parachute.addOrReplaceChild("p18", CubeListBuilder.create().mirror().texOffs(52, 95).addBox(-25F, 0F, 0F, 25F, 15F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-35.4128F, -91.465F, -22.4298F, -0.3173F, 1.309F, 0F));
        parachute.addOrReplaceChild("p19", CubeListBuilder.create().texOffs(418, 0).addBox(0F, 0F, 0F, 16F, 21F, 1F, FRONT), PartPose.offsetAndRotation(9.6831F, -107.6325F, -5.6876F, 1.8693F, -1.309F, 3.1416F));
        parachute.addOrReplaceChild("p20", CubeListBuilder.create().mirror().texOffs(418, 0).addBox(-16F, 0F, 0F, 16F, 21F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-9.6831F, -107.6325F, -5.6876F, 1.8693F, 1.309F, -3.1416F));
        parachute.addOrReplaceChild("p21", CubeListBuilder.create().texOffs(302, 73).addBox(0F, 0F, 0F, 23F, 18F, 1F, FRONT), PartPose.offsetAndRotation(29.0091F, -101.9836F, -4.1327F, 2.2746F, -1.309F, 3.1416F));
        parachute.addOrReplaceChild("p22", CubeListBuilder.create().mirror().texOffs(302, 73).addBox(-23F, 0F, 0F, 23F, 18F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-29.0091F, -101.9836F, -4.1327F, 2.2746F, 1.309F, -3.1416F));
        parachute.addOrReplaceChild("p23", CubeListBuilder.create().texOffs(104, 95).addBox(0F, 0F, 0F, 25F, 15F, 1F, FRONT), PartPose.offsetAndRotation(41.8833F, -91.465F, -1.7184F, 2.8243F, -1.309F, 3.1416F));
        parachute.addOrReplaceChild("p24", CubeListBuilder.create().mirror().texOffs(104, 95).addBox(-25F, 0F, 0F, 25F, 15F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-41.8833F, -91.465F, -1.7184F, 2.8243F, 1.309F, -3.1416F));
        parachute.addOrReplaceChild("p25", CubeListBuilder.create().texOffs(452, 0).addBox(0F, 0F, 0F, 16F, 21F, 1F, FRONT), PartPose.offsetAndRotation(11.2296F, -107.6325F, -0.0841F, 1.8693F, -0.7854F, 3.1416F));
        parachute.addOrReplaceChild("p26", CubeListBuilder.create().mirror().texOffs(452, 0).addBox(-16F, 0F, 0F, 16F, 21F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-11.2296F, -107.6325F, -0.0841F, 1.8693F, 0.7854F, -3.1416F));
        parachute.addOrReplaceChild("p27", CubeListBuilder.create().texOffs(350, 73).addBox(0F, 0F, 0F, 23F, 18F, 1F, FRONT), PartPose.offsetAndRotation(27.189F, -101.9836F, 10.9256F, 2.2746F, -0.7854F, 3.1416F));
        parachute.addOrReplaceChild("p28", CubeListBuilder.create().mirror().texOffs(350, 73).addBox(-23F, 0F, 0F, 23F, 18F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-27.189F, -101.9836F, 10.9256F, 2.2746F, 0.7854F, -3.1416F));
        parachute.addOrReplaceChild("p29", CubeListBuilder.create().texOffs(156, 95).addBox(0F, 0F, 0F, 25F, 15F, 1F, FRONT), PartPose.offsetAndRotation(37.1311F, -91.465F, 19.4535F, 2.8243F, -0.7854F, 3.1416F));
        parachute.addOrReplaceChild("p30", CubeListBuilder.create().mirror().texOffs(156, 95).addBox(-25F, 0F, 0F, 25F, 15F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-37.1311F, -91.465F, 19.4535F, 2.8243F, 0.7854F, -3.1416F));
        parachute.addOrReplaceChild("p31", CubeListBuilder.create().texOffs(0, 73).addBox(0F, 0F, 0F, 16F, 21F, 1F, FRONT), PartPose.offsetAndRotation(9.7672F, -107.6325F, 5.542F, 1.8693F, -0.2618F, 3.1416F));
        parachute.addOrReplaceChild("p32", CubeListBuilder.create().mirror().texOffs(0, 73).addBox(-16F, 0F, 0F, 16F, 21F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-9.7672F, -107.6325F, 5.542F, 1.8693F, 0.2618F, -3.1416F));
        parachute.addOrReplaceChild("p33", CubeListBuilder.create().texOffs(398, 73).addBox(0F, 0F, 0F, 23F, 18F, 1F, FRONT), PartPose.offsetAndRotation(18.0836F, -101.9836F, 23.0563F, 2.2746F, -0.2618F, 3.1416F));
        parachute.addOrReplaceChild("p34", CubeListBuilder.create().mirror().texOffs(398, 73).addBox(-23F, 0F, 0F, 23F, 18F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-18.0836F, -101.9836F, 23.0563F, 2.2746F, 0.2618F, -3.1416F));
        parachute.addOrReplaceChild("p35", CubeListBuilder.create().texOffs(208, 95).addBox(0F, 0F, 0F, 25F, 15F, 1F, FRONT), PartPose.offsetAndRotation(22.4298F, -91.465F, 35.4128F, 2.8243F, -0.2618F, 3.1416F));
        parachute.addOrReplaceChild("p36", CubeListBuilder.create().mirror().texOffs(208, 95).addBox(-25F, 0F, 0F, 25F, 15F, 1F, FRONT).mirror(false), PartPose.offsetAndRotation(-22.4298F, -91.465F, 35.4128F, 2.8243F, 0.2618F, -3.1416F));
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
        cloth.addOrReplaceChild("p53", CubeListBuilder.create().texOffs(0, 125).addBox(0F, 0F, 0F, 15F, 10F, 1F, FRONT), PartPose.offsetAndRotation(44.2613F, -9.1477F, 0.9609F, 1.9367F, -0.1153F, 3.1416F));
        cloth.addOrReplaceChild("p54", CubeListBuilder.create().texOffs(398, 95).addBox(0F, 0F, 0F, 11F, 14F, 1F, FRONT), PartPose.offsetAndRotation(44.5265F, -8.7538F, 2.0762F, 2.2662F, -0.5679F, 3.1416F));
        cloth.addOrReplaceChild("p55", CubeListBuilder.create().texOffs(374, 111).addBox(0F, 0F, 0F, 17F, 11F, 1F, FRONT), PartPose.offsetAndRotation(44.7197F, -6.1225F, 4.2056F, 2.1893F, -0.6913F, 3.1416F));
        cloth.addOrReplaceChild("p56", CubeListBuilder.create().texOffs(178, 111).addBox(0F, 0F, 0F, 11F, 12F, 1F, FRONT), PartPose.offsetAndRotation(30.1124F, -9.0885F, 2.4205F, 1.8633F, -0.8579F, 3.1416F));
        cloth.addOrReplaceChild("p57", CubeListBuilder.create().texOffs(250, 111).addBox(0F, 0F, 0F, 10F, 12F, 1F, FRONT), PartPose.offsetAndRotation(36.9703F, -6.8034F, 9.4088F, 2.1992F, -0.7148F, 3.1416F));
        cloth.addOrReplaceChild("p58", CubeListBuilder.create().texOffs(410, 111).addBox(0F, 0F, 0F, 18F, 10F, 1F, FRONT), PartPose.offsetAndRotation(36.5855F, -6.7738F, 14.3515F, 2.3455F, -0.2165F, 3.1416F));
        cloth.addOrReplaceChild("p59", CubeListBuilder.create().texOffs(422, 95).addBox(0F, 0F, 0F, 11F, 14F, 1F, FRONT), PartPose.offsetAndRotation(30.2446F, -9.0727F, 2.5894F, 1.768F, -0.1686F, 3.1416F));
        cloth.addOrReplaceChild("p60", CubeListBuilder.create().texOffs(296, 95).addBox(0F, 0F, 0F, 11F, 15F, 1F, FRONT), PartPose.offsetAndRotation(31.131F, -7.692F, 14.2508F, 2.1102F, 0.245F, 3.1416F));
        cloth.addOrReplaceChild("p61", CubeListBuilder.create().texOffs(336, 111).addBox(0F, 0F, 0F, 18F, 11F, 1F, FRONT), PartPose.offsetAndRotation(27.2822F, -7.9286F, 21.5498F, 2.409F, 1.0206F, 3.1416F));
        cloth.addOrReplaceChild("p62", CubeListBuilder.create().texOffs(370, 95).addBox(0F, 0F, 0F, 13F, 14F, 1F, FRONT), PartPose.offsetAndRotation(25.4867F, -9.1017F, 14.5478F, -1.273F, 1.1715F, 0F));
        cloth.addOrReplaceChild("p63", CubeListBuilder.create().texOffs(202, 111).addBox(0F, 0F, 0F, 11F, 12F, 1F, FRONT), PartPose.offsetAndRotation(21.4783F, -7.85F, 12.4865F, 2.3028F, 1.3485F, 3.1416F));
        cloth.addOrReplaceChild("p64", CubeListBuilder.create().texOffs(64, 125).addBox(0F, 0F, 0F, 18F, 8F, 1F, FRONT), PartPose.offsetAndRotation(17.9916F, -5.2657F, 9.5205F, 2.2925F, 1.3301F, 3.1416F));
        cloth.addOrReplaceChild("p65", CubeListBuilder.create().texOffs(128, 111).addBox(0F, 0F, 0F, 11F, 13F, 1F, FRONT), PartPose.offsetAndRotation(25.3813F, -9.1817F, 10.3623F, -1.2363F, 0.9503F, 0F));
        cloth.addOrReplaceChild("p66", CubeListBuilder.create().texOffs(320, 95).addBox(0F, 0F, 0F, 11F, 15F, 1F, FRONT), PartPose.offsetAndRotation(17.0051F, -5.719F, 4.3997F, -1.1744F, 0.9302F, 0F));
        cloth.addOrReplaceChild("p67", CubeListBuilder.create().texOffs(88, 111).addBox(0F, 0F, 0F, 19F, 13F, 1F, FRONT), PartPose.offsetAndRotation(15.5368F, -5.6181F, 2.8077F, -1.1264F, 0.7459F, 0F));
        cloth.addOrReplaceChild("p68", CubeListBuilder.create().texOffs(272, 111).addBox(0F, 0F, 0F, 10F, 12F, 1F, FRONT), PartPose.offsetAndRotation(30.3111F, -9.2121F, 3.6065F, -1.2374F, 0.9287F, 0F));
        cloth.addOrReplaceChild("p69", CubeListBuilder.create().texOffs(344, 95).addBox(0F, 0F, 0F, 10F, 15F, 1F, FRONT), PartPose.offsetAndRotation(24.2041F, -6.7192F, -2.192F, -1.106F, 0.811F, 0F));
        cloth.addOrReplaceChild("p70", CubeListBuilder.create().texOffs(46, 111).addBox(0F, 0F, 0F, 20F, 13F, 1F, FRONT), PartPose.offsetAndRotation(22.7791F, -6.6858F, -7.2451F, -1.0333F, 0.1766F, 0F));
        cloth.addOrReplaceChild("p71", CubeListBuilder.create().texOffs(152, 111).addBox(0F, 0F, 0F, 12F, 12F, 1F, FRONT), PartPose.offsetAndRotation(25.3571F, -9.2665F, -7.4882F, -1.0562F, -1.1952F, 0F));
        cloth.addOrReplaceChild("p72", CubeListBuilder.create().texOffs(260, 95).addBox(0F, 0F, 0F, 17F, 15F, 1F, FRONT), PartPose.offsetAndRotation(27.1829F, -6.6692F, -18.6662F, -1.1135F, -1.3148F, 0F));
        cloth.addOrReplaceChild("p73", CubeListBuilder.create().texOffs(294, 111).addBox(0F, 0F, 0F, 20F, 11F, 1F, FRONT), PartPose.offsetAndRotation(30.8295F, -3.7882F, -18.0984F, -1.2181F, -1.1587F, 0F));
        cloth.addOrReplaceChild("p74", CubeListBuilder.create().texOffs(32, 125).addBox(0F, 0F, 0F, 15F, 10F, 1F, FRONT), PartPose.offsetAndRotation(29.4199F, -9.1551F, 3.1879F, -0.9664F, -0.0639F, 0F));
        cloth.addOrReplaceChild("p75", CubeListBuilder.create().texOffs(226, 111).addBox(0F, 0F, 0F, 11F, 12F, 1F, FRONT), PartPose.offsetAndRotation(35.1038F, -8.536F, 0.0333F, -0.7796F, -0.3413F, 0F));
        cloth.addOrReplaceChild("p76", CubeListBuilder.create().texOffs(448, 111).addBox(0F, 0F, 0F, 16F, 10F, 1F, FRONT), PartPose.offsetAndRotation(42.8959F, -8.6297F, -3.9598F, -0.5112F, -1.4476F, 0F));
        cloth.addOrReplaceChild("p77", CubeListBuilder.create().texOffs(366, 95).addBox(-0.5F, 0F, -0.5F, 1F, 14.8661F, 1F, SIDES), PartPose.offsetAndRotation(12F, -16F, -9F, 2.4038F, -0.9273F, 3.1416F));
        cloth.addOrReplaceChild("p78", CubeListBuilder.create().texOffs(366, 95).addBox(-0.5F, 0F, -0.5F, 1F, 14.8661F, 1F, SIDES), PartPose.offsetAndRotation(12F, -16F, 9F, -0.7378F, -0.9273F, 0F));
        return LayerDefinition.create(mesh, 512, 512);
    }
}
