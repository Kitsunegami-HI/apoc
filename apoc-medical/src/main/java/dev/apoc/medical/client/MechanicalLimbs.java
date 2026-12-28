package dev.apoc.medical.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;

/**
 * A mechanical arm or leg in the place of the one that came off ({@link Body#prosthetic}), as everyone sees it: the limb of
 * the player's own skin and its sleeve are not drawn ({@link #hide}, once vanilla has posed the model), and this is, where
 * they would be. Armour is worn over it and things are held in it as before; in first person it is the hand one sees.
 */
public final class MechanicalLimbs extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation TEXTURE = ApocMedical.id("textures/entity/mechanical_limbs.png");
    private static final int SHEET_WIDTH = 64, SHEET_HEIGHT = 32;

    /** One box of the right limb: where its texture is, its place and size in the limb's own units, and how much it is grown. */
    private record Box(int u, int v, int x, int y, int z, int w, int h, int d, float grow) {}

    /** The right arm and leg; the left ones are these mirrored. The same table as {@code tools/art}'s {@code limbs.py}, which paints them. */
    private static final List<Box> ARM = List.of(
            new Box(0, 0, -3, -2, -2, 4, 3, 4, 0.1F),
            new Box(16, 0, -3, 1, -2, 4, 1, 4, -0.45F),
            new Box(32, 0, -1, 1, -1, 2, 4, 2, -0.15F),
            new Box(40, 0, -3, 1, -1, 1, 4, 1, -0.12F),
            new Box(44, 0, -3, 1, 0, 1, 4, 1, -0.12F),
            new Box(48, 0, -3, 4, -1, 4, 2, 2, -0.05F),
            new Box(0, 7, -3, 6, -2, 4, 3, 4, -0.1F),
            new Box(16, 7, -2, 8, -1, 2, 1, 2, 0.2F),
            new Box(24, 7, -3, 9, -2, 4, 1, 4, -0.3F),
            new Box(40, 7, -3, 10, -2, 1, 1, 1, -0.05F),
            new Box(44, 7, -3, 10, 0, 1, 1, 1, -0.05F),
            new Box(48, 7, 0, 10, -1, 1, 1, 1, -0.05F)), LEG = List.of(
            new Box(0, 14, -2, 0, -2, 4, 4, 4, 0.1F),
            new Box(16, 14, -2, 4, -2, 4, 1, 4, -0.4F),
            new Box(32, 14, -1, 4, -1, 2, 4, 2, -0.1F),
            new Box(40, 14, -2, 4, 1, 1, 5, 1, -0.12F),
            new Box(44, 14, 1, 4, 1, 1, 5, 1, -0.12F),
            new Box(48, 14, -2, 5, -2, 4, 2, 3, -0.25F),
            new Box(0, 22, -2, 7, -2, 4, 3, 4, -0.2F),
            new Box(16, 22, -1, 10, -1, 2, 1, 2, 0.25F),
            new Box(24, 22, -2, 11, -3, 4, 1, 5, 0.0F));

    private static final Map<Part, ModelPart> LIMBS = Map.of(Part.RIGHT_ARM, build(ARM, false), Part.LEFT_ARM, build(ARM, true),
            Part.RIGHT_LEG, build(LEG, false), Part.LEFT_LEG, build(LEG, true));

    private MechanicalLimbs(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    private static ModelPart build(List<Box> boxes, boolean mirrored) {
        MeshDefinition mesh = new MeshDefinition();
        CubeListBuilder cubes = CubeListBuilder.create().mirror(mirrored);
        for (Box b : boxes) cubes.texOffs(b.u, b.v).addBox(mirrored ? -b.x - b.w : b.x, b.y, b.z, b.w, b.h, b.d, new CubeDeformation(b.grow));
        mesh.getRoot().addOrReplaceChild("limb", cubes, PartPose.ZERO);
        return LayerDefinition.create(mesh, SHEET_WIDTH, SHEET_HEIGHT).bakeRoot().getChild("limb");
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        Body body = Bodies.peek(player);
        if (body == null || player.isInvisible() || player.isSpectator()) return;
        LIMBS.forEach((part, limb) -> {
            if (!body.prosthetic(part)) return;
            limb.copyFrom(Stumps.limb(getParentModel(), part));
            limb.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, LivingEntityRenderer.getOverlayCoords(player, 0));
        });
    }

    /**
     * After vanilla posed {@code model} for {@code entity} ({@code mixin.client.HumanoidModelMixin}): the player's own limbs
     * that are prosthetics are not to be drawn. Vanilla has every part of a player's model drawn again before it draws the next.
     */
    public static void hide(HumanoidModel<?> model, LivingEntity entity) {
        Body body = entity instanceof AbstractClientPlayer && model instanceof PlayerModel<?> ? Bodies.peek(entity) : null;
        if (body == null) return;
        PlayerModel<?> player = (PlayerModel<?>) model;
        if (body.prosthetic(Part.LEFT_ARM)) player.leftArm.visible = player.leftSleeve.visible = false;
        if (body.prosthetic(Part.RIGHT_ARM)) player.rightArm.visible = player.rightSleeve.visible = false;
        if (body.prosthetic(Part.LEFT_LEG)) player.leftLeg.visible = player.leftPants.visible = false;
        if (body.prosthetic(Part.RIGHT_LEG)) player.rightLeg.visible = player.rightPants.visible = false;
    }

    @EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Setup {
        private Setup() {}

        @SubscribeEvent
        static void layers(EntityRenderersEvent.AddLayers event) {
            for (PlayerSkin.Model model : event.getSkins()) {
                if (event.getSkin(model) instanceof PlayerRenderer renderer) renderer.addLayer(new MechanicalLimbs(renderer));
            }
        }
    }

    @EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
    static final class FirstPerson {
        private FirstPerson() {}

        /** The arm vanilla, or a gun mod through it, draws in first person: posed as {@code PlayerRenderer} poses it. */
        @SubscribeEvent
        static void arm(RenderArmEvent event) {
            boolean right = event.getArm() == HumanoidArm.RIGHT;
            Part part = right ? Part.RIGHT_ARM : Part.LEFT_ARM;
            Body body = Bodies.peek(event.getPlayer());
            if (body == null || !body.prosthetic(part)) return;
            event.setCanceled(true);
            if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(event.getPlayer()) instanceof PlayerRenderer renderer)) return;
            PlayerModel<AbstractClientPlayer> model = renderer.getModel();
            model.attackTime = 0;
            model.crouching = false;
            model.swimAmount = 0;
            model.setupAnim(event.getPlayer(), 0, 0, 0, 0, 0);
            ModelPart limb = LIMBS.get(part);
            limb.copyFrom(right ? model.rightArm : model.leftArm);
            limb.xRot = 0;
            limb.render(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), event.getPackedLight(),
                    OverlayTexture.NO_OVERLAY);
        }
    }
}
