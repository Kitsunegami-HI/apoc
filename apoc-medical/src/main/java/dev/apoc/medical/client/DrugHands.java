package dev.apoc.medical.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.drug.MedicalItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * The drug use motions in first person (#132). The hand holding the drug is placed by
 * {@link #applyForgeHandTransform}, instead of vanilla's placing, while a motion of apoc-medical's own is under way.
 * For the motions that take both hands, the other hand comes in too: vanilla draws no empty off hand, so it is drawn
 * here, in {@link RenderHandEvent}; whatever that hand holds is kept out of sight until the use is over. Positions are
 * in vanilla's first-person space: x to the right (mirrored for the left hand), y up, z away from the camera.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class DrugHands implements IClientItemExtensions {
    static final DrugHands INSTANCE = new DrugHands();
    private static final float TAU = (float) (Math.PI * 2);

    private DrugHands() {}

    /** Mod bus: every medical item draws its use this way. */
    public static void registerExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(INSTANCE, MedicalItems.ALL.stream().map(i -> (Item) i.get()).toArray(Item[]::new));
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack item, float partialTick,
            float equip, float swing) {
        DrugUse use = DrugUse.of(player, partialTick);
        if (use == null || use.itemArm() != arm) return false;
        float i = arm == HumanoidArm.RIGHT ? 1 : -1;
        // Where the hand goes (x toward its own side), and how the drug is turned: about Y toward the camera, so it shows
        // its face rather than its edge as it comes in front; about X its top away; about Z rolled.
        float x, y, z, turn, tip = 0, roll = 0, scale = 0.7f;
        switch (use.animation()) {
            case WRAP -> {
                float a = TAU * use.phase();
                x = 0.22f + 0.1f * (float) Math.cos(a);
                y = -0.42f + 0.07f * (float) Math.sin(a);
                z = -0.75f;
                turn = 65;
                roll = 25 * (float) Math.sin(a);
            }
            case TIGHTEN -> {
                float pull = use.pulse();
                x = 0.18f + 0.2f * pull;
                y = -0.45f;
                z = -0.75f;
                turn = 65;
                roll = -15 * pull;
            }
            case SPLINT, SEAR -> {
                float press = use.pulse();
                x = 0.2f;
                y = -0.42f - 0.1f * press;
                z = -0.72f;
                turn = 60;
                tip = -30;
            }
            case PILL -> {
                float r = use.raise();
                // Up to just under the eyes, small there, as a hand at the mouth is seen.
                x = lerp(r, 0.56f, 0.08f);
                y = lerp(r, -0.52f, -0.3f);
                z = lerp(r, -0.72f, -0.52f);
                turn = 40 * r;
                tip = 30 * r;
                scale = lerp(r, 1, 0.45f);
            }
            case KIT -> {
                x = 0.28f;
                y = -0.52f;
                z = -0.7f;
                turn = 70;
                tip = -30;
            }
            case INJECT -> {
                float p = use.pulse();
                x = 0.24f - 0.1f * p;
                y = -0.38f - 0.08f * p;
                z = -0.68f - 0.08f * p;
                turn = 25;
                tip = -55 - 20 * p;
                scale = 0.75f;
            }
            default -> {
                return false;
            }
        }
        pose.translate(i * x, y + equip * -0.6f, z);
        pose.mulPose(Axis.YP.rotationDegrees(i * turn));
        pose.mulPose(Axis.XP.rotationDegrees(tip));
        pose.mulPose(Axis.ZP.rotationDegrees(i * roll));
        pose.scale(scale, scale, scale);
        return true;
    }

    /**
     * The other hand during a two-handed motion: drawn bare and helping if it is empty, kept out of sight if it holds
     * something. Vanilla's hand is drawn for the hand holding the drug, and for every other case.
     */
    @SubscribeEvent
    static void renderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) return;
        DrugUse use = DrugUse.of(player, event.getPartialTick());
        if (use == null || !use.animation().twoHanded() || event.getHand() == use.hand()) return;
        event.setCanceled(true);
        if (!event.getItemStack().isEmpty() || player.isInvisible()) return;
        HumanoidArm side = use.itemArm().getOpposite();
        float in, up, forward = 0;
        switch (use.animation()) {
            case WRAP -> {
                float a = TAU * use.phase() + (float) Math.PI;
                in = 0.34f + 0.1f * (float) Math.cos(a);
                up = 0.16f + 0.07f * (float) Math.sin(a);
            }
            case TIGHTEN -> {
                in = 0.4f - 0.22f * use.pulse();
                up = 0.12f;
            }
            case SPLINT -> {
                in = 0.4f;
                up = 0.14f - 0.1f * use.pulse();
            }
            case KIT -> {
                float reach = use.pulse();
                in = 0.32f + 0.12f * reach;
                up = 0.06f - 0.05f * reach;
                forward = 0.1f * reach;
            }
            default -> {
                in = 0;
                up = 0;
            }
        }
        arm(mc, player, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), side, in, up + event.getEquipProgress() * -0.6f, forward);
    }

    /**
     * Draws the player's bare arm as vanilla draws an empty main hand (with no swing), moved {@code in} toward the middle,
     * {@code up} and {@code forward}.
     */
    private static void arm(Minecraft mc, LocalPlayer player, PoseStack pose, MultiBufferSource buffers, int light, HumanoidArm side,
            float in, float up, float forward) {
        float f = side == HumanoidArm.RIGHT ? 1 : -1;
        pose.pushPose();
        pose.translate(f * (0.64f - in), -0.6f + up, -0.72f - forward);
        pose.mulPose(Axis.YP.rotationDegrees(f * 45));
        pose.translate(f * -1, 3.6f, 3.5f);
        pose.mulPose(Axis.ZP.rotationDegrees(f * 120));
        pose.mulPose(Axis.XP.rotationDegrees(200));
        pose.mulPose(Axis.YP.rotationDegrees(f * -135));
        pose.translate(f * 5.6f, 0, 0);
        PlayerRenderer renderer = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(player);
        // Drawing the arm poses the player model; the third-person motion must not turn this arm (DrugPoses#firstPerson).
        DrugPoses.firstPerson = true;
        try {
            if (side == HumanoidArm.RIGHT) renderer.renderRightHand(pose, buffers, light, player);
            else renderer.renderLeftHand(pose, buffers, light, player);
        } finally {
            DrugPoses.firstPerson = false;
        }
        pose.popPose();
    }

    private static float lerp(float t, float from, float to) {
        return from + (to - from) * t;
    }
}
