package dev.apoc.medical.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.downed.Carry;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * Carrying on the shoulder as others see it ({@link Carry}), on vanilla's humanoid models: the carrier's left arm holds
 * whom he carries ({@code mixin.client.HumanoidModelMixin}); one carried who is drawn by a living renderer (a player) lies
 * over his left shoulder, the waist on it, head and arms hanging down his back and legs down his front. A companion draws
 * herself so ({@code carried_shoulder}, apoc-companion). In first person the carrier does not see whom he carries: they
 * would fill the corner of his eye.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class CarryPoses {
    /** Where a player's waist is over his feet (blocks): his hips, which go on the shoulder. */
    private static final float WAIST = 0.75f;
    /** How far past level the carried body leans, head down toward his back (degrees). */
    private static final float LEAN = 18;
    /** The ones whose pose stack is pushed for being carried, to be popped after. */
    private static final Set<LivingEntity> PUSHED = Collections.newSetFromMap(new WeakHashMap<>());

    private CarryPoses() {}

    /** After vanilla posed {@code model}: a carrier's left arm up round the legs of whom he carries; one carried hangs limp. */
    public static void apply(HumanoidModel<?> model, LivingEntity entity) {
        if (DrugPoses.firstPerson) return;
        if (entity instanceof Player carrier && Carry.carried(carrier) != null) {
            // Down and forward, the hand in front of his chest round her legs.
            model.leftArm.xRot = -1.05f;
            model.leftArm.yRot = 0.5f;
            model.leftArm.zRot = 0.05f;
        }
        if (Carry.carrier(entity) != null) {
            // In the carried body's own frame (laid over the shoulder): arms hang toward the ground behind him, legs in front.
            model.riding = false;
            model.head.xRot = 0.5f;
            model.head.yRot = 0;
            model.rightArm.xRot = model.leftArm.xRot = -2.6f;
            model.rightArm.yRot = model.leftArm.yRot = 0;
            model.rightArm.zRot = 0.12f;
            model.leftArm.zRot = -0.12f;
            model.rightLeg.xRot = 1.25f;
            model.leftLeg.xRot = 1.1f;
            model.rightLeg.yRot = model.leftLeg.yRot = 0;
            model.rightLeg.zRot = model.leftLeg.zRot = 0;
            model.hat.copyFrom(model.head);
        }
    }

    /** Whether {@code entity} is not to be drawn: carried by whom the camera is, in first person. */
    static boolean hidden(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        Player carrier = Carry.carrier(entity);
        return carrier != null && carrier == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    /**
     * One carried, drawn by a living renderer: from where it rides (its lerped place) to over its carrier's shoulder, its
     * waist on it, turned to his body's facing, then face down across it and leaning head down to his back. The renderer
     * turns it by its own body's facing after (a rider's is its mount's), which is undone here first.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void pre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity entity = event.getEntity();
        Player carrier = Carry.carrier(entity);
        if (carrier == null) return;
        if (hidden(entity)) {
            event.setCanceled(true);
            return;
        }
        float pt = event.getPartialTick();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        PUSHED.add(entity);
        Vec3 drawn = new Vec3(Mth.lerp(pt, entity.xo, entity.getX()), Mth.lerp(pt, entity.yo, entity.getY()), Mth.lerp(pt, entity.zo, entity.getZ()));
        Vec3 shoulder = Carry.feet(carrier, pt);
        pose.translate(shoulder.x - drawn.x, shoulder.y - drawn.y, shoulder.z - drawn.z);
        float carrierYaw = Mth.rotLerp(pt, carrier.yBodyRotO, carrier.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(180 - carrierYaw));
        pose.mulPose(Axis.XP.rotationDegrees(90 + LEAN));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate(0, -WAIST, 0);
        // The renderer's own turn, by the rider's body (its mount's), comes after: undone.
        float ownYaw = Mth.rotLerp(pt, carrier.yBodyRotO, carrier.yBodyRot);
        pose.mulPose(Axis.YP.rotationDegrees(-(180 - ownYaw)));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void post(RenderLivingEvent.Post<?, ?> event) {
        if (PUSHED.remove(event.getEntity())) event.getPoseStack().popPose();
    }
}
