package dev.apoc.medical.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.compat.tacz.TaczCompat;
import dev.apoc.medical.injury.Severed;
import java.util.EnumMap;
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
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

/**
 * A player short of an arm or a leg ({@link Severed}), as everyone sees it. The limb is drawn at no size at all
 * ({@link #hide}, once vanilla has posed the model): its sleeve, the armour on it, what its hand holds and the arm in first
 * person all take the limb's place and size from it, so they go with it, whoever draws them. In its place is what is left
 * of it, in the player's own skin, with a dressing round the end: soaked while it bleeds, clean once seared.
 */
public final class Stumps extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation RAW = ApocMedical.id("textures/entity/stump_raw.png"), BOUND = ApocMedical.id("textures/entity/stump_bound.png");
    /** How much of a limb is left, and where the dressing round it starts and ends, down from its top, in model units (it is 12 long). */
    private static final int LEFT = 4, DRESSED_FROM = 2, DRESSED = 3;

    private static final boolean TACZ = ModList.get().isLoaded("tacz");

    /** What is left of one limb: the skin, its second layer, and the dressing. */
    private record Stump(ModelPart skin, ModelPart sleeve, ModelPart dressing, PlayerModelPart worn) {}

    private final Map<Part, Stump> stumps = new EnumMap<>(Part.class);

    private Stumps(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, boolean slim) {
        super(parent);
        int arm = slim ? 3 : 4;
        stumps.put(Part.RIGHT_ARM, stump(slim ? -2 : -3, -2, arm, 40, 16, 40, 32, PlayerModelPart.RIGHT_SLEEVE));
        stumps.put(Part.LEFT_ARM, stump(-1, -2, arm, 32, 48, 48, 48, PlayerModelPart.LEFT_SLEEVE));
        stumps.put(Part.RIGHT_LEG, stump(-2, 0, 4, 0, 16, 0, 32, PlayerModelPart.RIGHT_PANTS_LEG));
        stumps.put(Part.LEFT_LEG, stump(-2, 0, 4, 16, 48, 0, 48, PlayerModelPart.LEFT_PANTS_LEG));
    }

    /** The top of a limb {@code w} wide whose box starts at x,y, with the skin's texture for it at u,v and its second layer's at su,sv. */
    private static Stump stump(int x, int y, int w, int u, int v, int su, int sv, PlayerModelPart worn) {
        return new Stump(box(x, y, w, LEFT, u, v, 0, 64), box(x, y, w, LEFT, su, sv, 0.25F, 64),
                box(x, y + DRESSED_FROM, w, DRESSED, 0, 0, 0.4F, 16), worn);
    }

    private static ModelPart box(int x, int y, int w, int h, int u, int v, float grow, int texture) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("box", CubeListBuilder.create().texOffs(u, v).addBox(x, y, -2, w, h, 4, new CubeDeformation(grow)), PartPose.ZERO);
        return LayerDefinition.create(mesh, texture, texture).bakeRoot().getChild("box");
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        Body body = Bodies.peek(player);
        if (body == null || player.isInvisible() || player.isSpectator()) return;
        for (Map.Entry<Part, Stump> e : stumps.entrySet()) {
            Part part = e.getKey();
            if (!body.severed(part)) continue;
            Stump stump = e.getValue();
            ModelPart limb = limb(getParentModel(), part);
            int overlay = LivingEntityRenderer.getOverlayCoords(player, 0);
            RenderType skin = RenderType.entityTranslucent(player.getSkin().texture());
            draw(stump.skin, limb, pose, buffers, skin, light, overlay);
            if (player.isModelPartShown(stump.worn)) draw(stump.sleeve, limb, pose, buffers, skin, light, overlay);
            draw(stump.dressing, limb, pose, buffers, RenderType.entityCutoutNoCull(body.raw(part) ? RAW : BOUND), light, overlay);
        }
        if (leftHandedGun(player, body)) gun(pose, buffers, light, player);
    }

    /** Whether {@code player} holds a gun of TaCZ's in the left hand for want of the right one: TaCZ holds, and draws, guns in the right alone. */
    private static boolean leftHandedGun(LivingEntity player, Body body) {
        return TACZ && body.severed(Part.RIGHT_ARM) && !body.severed(Part.LEFT_ARM) && TaczCompat.gun(player.getMainHandItem());
    }

    /** The gun in the left hand, as vanilla draws what the right one holds. */
    private void gun(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player) {
        pose.pushPose();
        getParentModel().translateToHand(HumanoidArm.LEFT, pose);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate(-1 / 16F, 0.125F, -0.625F);
        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer()
                .renderItem(player, player.getMainHandItem(), ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, pose, buffers, light);
        pose.popPose();
    }

    /** {@code box} where {@code limb} is and turned as it is, at its own size. */
    private static void draw(ModelPart box, ModelPart limb, PoseStack pose, MultiBufferSource buffers, RenderType type, int light, int overlay) {
        box.copyFrom(limb);
        box.xScale = box.yScale = box.zScale = 1;
        box.render(pose, buffers.getBuffer(type), light, overlay);
    }

    private static ModelPart limb(HumanoidModel<?> model, Part part) {
        return switch (part) {
            case LEFT_ARM -> model.leftArm;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_LEG -> model.leftLeg;
            case RIGHT_LEG -> model.rightLeg;
            default -> throw new IllegalArgumentException(part.id());
        };
    }

    /**
     * After vanilla posed {@code model} for {@code entity} ({@code mixin.client.HumanoidModelMixin}): the limbs that are off
     * at no size, and those put so for the one drawn before back at theirs, as everyone of a kind shares one model.
     */
    public static void hide(HumanoidModel<?> model, LivingEntity entity) {
        Body body = Bodies.peek(entity);
        if (body != null && leftHandedGun(entity, body)) {
            // The left arm holds the gun as the right one would.
            model.leftArm.xRot = model.rightArm.xRot;
            model.leftArm.yRot = -model.rightArm.yRot;
            model.leftArm.zRot = -model.rightArm.zRot;
        }
        for (Part part : Part.ALL) {
            if (!part.limb()) continue;
            ModelPart limb = limb(model, part);
            if (body != null && body.severed(part)) limb.xScale = limb.yScale = limb.zScale = 0;
            else if (limb.xScale == 0) limb.xScale = limb.yScale = limb.zScale = 1;
        }
    }

    @EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Setup {
        private Setup() {}

        @SubscribeEvent
        static void layers(EntityRenderersEvent.AddLayers event) {
            for (PlayerSkin.Model model : event.getSkins()) {
                if (event.getSkin(model) instanceof PlayerRenderer renderer) renderer.addLayer(new Stumps(renderer, model == PlayerSkin.Model.SLIM));
            }
        }
    }

    @EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
    static final class Hands {
        private Hands() {}

        /** With no hand there, nothing is held up in first person either. */
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        static void hand(RenderHandEvent event) {
            var player = Minecraft.getInstance().player;
            if (player == null) return;
            int lost = Severed.lostArms(player);
            if (lost == 2 || lost == 1 && event.getHand() == InteractionHand.OFF_HAND) event.setCanceled(true);
        }
    }
}
