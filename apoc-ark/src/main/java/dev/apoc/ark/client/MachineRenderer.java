package dev.apoc.ark.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.battery.DeckMachine;
import dev.apoc.ark.battery.MachineEntity;
import dev.apoc.ark.battery.Machinery;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class MachineRenderer implements BlockEntityRenderer<MachineEntity> {
    private static final String[] HULL = {"plinth", "breech", "port", "starboard", "crown", "cabin"};
    private static final Map<String, ModelResourceLocation> PARTS = new LinkedHashMap<>();
    private static final RenderType LIGHT = RenderType.entityTranslucentEmissive(
            ResourceLocation.withDefaultNamespace("textures/misc/white.png"), false);

    private static float angle, delta;

    @SubscribeEvent
    static void turn(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (Minecraft.getInstance().isPaused()) return;
        var ship = WatchInstruments.data;
        delta = ship == null ? 1.5f : ship.engine() < dev.apoc.ark.ArkConfig.modules().disabledBelow()
                ? 0 : 1.5f + Math.min(4, ship.speed() / 6f);
        angle = (angle + delta) % 360;
    }

    @SubscribeEvent
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Machinery.MACHINE.get(), ctx -> new MachineRenderer());
    }

    @SubscribeEvent
    static void models(ModelEvent.RegisterAdditional event) {
        for (String name : HULL) registerPart(event, name);
        for (String name : new String[]{"slide", "round", "case", "bed", "reactor", "rotor", "thruster"}) registerPart(event, name);
    }

    private static void registerPart(ModelEvent.RegisterAdditional event, String name) {
        var id = ModelResourceLocation.standalone(ApocArk.id("block/drive_" + name));
        PARTS.put(name, id);
        event.register(id);
    }

    @Override public int getViewDistance() { return 128; }

    @Override
    public AABB getRenderBoundingBox(MachineEntity machine) {
        return new AABB(machine.getBlockPos()).inflate(17, 6, 17);
    }

    @Override
    public void render(MachineEntity machine, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        var state = machine.getBlockState();
        if (state.is(Machinery.MAIN_GUN.get()) && machine.elapsed() < 36)
            BatteryEffects.queueMuzzle(machine.getBlockPos(), state.getValue(DeckMachine.FACING), machine.elapsed() + partial);
        stack.pushPose();
        stack.translate(.5, 0, .5);
        stack.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(DeckMachine.FACING).toYRot()));
        var draw = new Assembly(stack, buffers, state, light, overlay);
        if (state.is(Machinery.MAIN_GUN.get())) {
            for (String name : HULL) draw.part(name);
            cycle(draw, Math.min(MachineEntity.CYCLE, machine.elapsed() + partial));
        } else {
            boolean nozzle = state.is(Machinery.THRUSTER.get());
            if (!nozzle) draw.part("bed");
            draw.part(nozzle ? "thruster" : "reactor");
            float time = machine.getLevel().getGameTime() % 3600 + partial;
            var ship = WatchInstruments.data;
            float speed = ship == null ? 0 : Math.min(1, ship.speed() / 24f);
            if (ship != null && ship.engine() < dev.apoc.ark.ArkConfig.modules().disabledBelow()) speed = -1;
            stack.translate(0, 25 / 16f, (nozzle ? -40.75 : -34.75) / 16);
            stack.mulPose(Axis.ZP.rotationDegrees((nozzle ? -1 : 1) * (angle + delta * partial)));
            draw.part("rotor");
            if (nozzle && speed > 0) {
                stack.translate(0, 0, -.11);
                jet(stack.last(), buffers.getBuffer(LIGHT), speed, time);
            }
        }
        stack.popPose();
    }

    private record Assembly(PoseStack stack, MultiBufferSource buffers, BlockState state, int light, int overlay) {
        void part(String name) {
            Minecraft mc = Minecraft.getInstance();
            var model = mc.getModelManager().getModel(PARTS.get(name));
            var renderer = mc.getBlockRenderer().getModelRenderer();
            for (var layer : model.getRenderTypes(state, RandomSource.create(42), ModelData.EMPTY)) {
                var out = buffers.getBuffer(RenderTypeHelper.getEntityRenderType(layer, false));
                renderer.renderModel(stack.last(), out, state, model, 1, 1, 1, light, overlay, ModelData.EMPTY, layer);
            }
        }
    }

    private static float ease(float t, int from, int to) {
        float u = Mth.clamp((t - from) / (to - from), 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static void cycle(Assembly draw, float t) {
        PoseStack stack = draw.stack();
        stack.pushPose();
        stack.translate(0, 0, .72f * (ease(t, 0, 3) - ease(t, 4, 28)));
        draw.part("slide");
        stack.popPose();
        // Extract towards the operator, then kick the empty case through the starboard slot.
        if (t < 33) {
            float flight = Mth.clamp((t - 8) / 24, 0, 1);
            stack.pushPose();
            stack.translate(1 + 4.3 * flight, 23 / 16.0 + .94 * flight - 2.4 * flight * flight,
                    (-32 + 23 * ease(t, 0, 8)) / 16);
            stack.mulPose(Axis.YP.rotationDegrees(55 * flight));
            stack.mulPose(Axis.XP.rotationDegrees(280 * ease(t, 18, 33)));
            draw.part("case");
            stack.popPose();
        }
        // Bring up a cartridge, push it into the breech and return the next to the cradle.
        float push = ease(t, 39, 77);
        stack.pushPose();
        stack.translate(-1, (21 + 2 * ease(t, 24, 39)) / 16, (17 - 50 * push) / 16);
        draw.part("round");
        stack.popPose();
        if (t > 78) {
            stack.pushPose();
            stack.translate(-1, (7 + 14 * ease(t, 78, 96)) / 16, 17 / 16.0);
            draw.part("round");
            stack.popPose();
        }
    }

    private static void jet(PoseStack.Pose pose, VertexConsumer out, float length, float time) {
        // Broken annuli, not a translucent cone: Iris can flatten a blended surface to a solid colour.
        float reach = .65f + 2.4f * length;
        for (int ring = 0; ring < 6; ring++) {
            float t = ((time * .085f + ring) % 6) / 6;
            float r = .61f - .29f * t;
            for (int n = 0; n < 24; n++) {
                if ((ring + n) % 4 == 0 && t > .4f) continue;
                float a = n * Mth.TWO_PI / 24, b = (n + 1) * Mth.TWO_PI / 24;
                int hot = (int) (218 * (1 - t));
                point(out, pose, a, r, -reach * t, hot);
                point(out, pose, a, r - .051f, -reach * t - .072f, hot / 2);
                point(out, pose, b, r - .051f, -reach * t - .072f, hot / 2);
                point(out, pose, b, r, -reach * t, hot);
            }
        }
        for (int n = 0; n < 12; n++) {
            float a = n * Mth.TWO_PI / 12, b = a + .092f;
            float end = -reach * (.64f + .22f * Mth.sin(time * .37f + n));
            point(out, pose, a, .29f, 0, 225);
            point(out, pose, a, .16f, end, 12);
            point(out, pose, b, .16f, end, 12);
            point(out, pose, b, .29f, 0, 225);
        }
    }

    private static void point(VertexConsumer out, PoseStack.Pose pose, float angle, float radius, float z, int alpha) {
        out.addVertex(pose, Mth.sin(angle) * radius, Mth.cos(angle) * radius, z)
                .setColor(59, 218, 227, alpha).setUv(.5f, .5f).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 0, -1);
    }
}
