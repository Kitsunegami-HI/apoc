package dev.apoc.ark.client.boat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.BoatCrate;
import dev.apoc.ark.boat.BoatPose;
import dev.apoc.ark.boat.BoatRig;
import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.boat.CabinBoat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Draws the cabin boat, made by {@code tools/art} ({@code cabin_boat.py}): a model for what lies still outside, one for the
 * house, one for the cabin, and one for each thing that moves, lights up or may be missing, all where they lie on her. What
 * is in the cabin is lit by its lamp, the rest by the world.
 */
final class BoatRenderer extends EntityRenderer<CabinBoat> {
    /** Of each lamp and switch its two models are drawn in turn; of the others the one there is. */
    private static final List<String> NAMES = List.of("hull", "house", "cabin", "glass", "wheel", "radar", "screw", "door_aft", "door_fore", "hatch",
            "lamp_off", "lamp_on", "lights_off", "lights_on", "heater_off", "heater_on", "pump", "belongings", "leeks", "salvage", "lifebuoy",
            "hull_wreck", "house_wreck", "cabin_wreck", "glass_wreck", "door_aft_wreck", "door_fore_wreck", "hatch_wreck", "hole", "engine", "growth", "crate");
    private static final Map<String, ModelResourceLocation> MODELS = new LinkedHashMap<>();
    /** From this far off, in blocks, what is small in the cabin is not drawn, nor the screw; and from this, what is small on deck. */
    private static final double SMALL_WITHIN = 48, SMALL_ON_DECK = 96;
    /** As bright as it is in the cabin under its lamp. */
    static final int LAMP = 13;

    static {
        for (String name : NAMES) MODELS.put(name, ModelResourceLocation.standalone(ApocArk.id("block/cabin_boat/" + name)));
    }

    BoatRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    static void register(ModelEvent.RegisterAdditional event) {
        MODELS.values().forEach(event::register);
    }

    @Override
    public void render(CabinBoat boat, float yaw, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
        BoatPose pose = boat.drawn(partialTick);
        BoatRig rig = boat.rig;
        double off = entityRenderDispatcher.distanceToSqr(boat);
        boolean near = off < SMALL_WITHIN * SMALL_WITHIN, middling = off < SMALL_ON_DECK * SMALL_ON_DECK;
        int inside = boat.on(Fixture.LAMP) ? lit(light) : light;
        // The doors and panes are of both: as light as it is on the side they are looked at from.
        int between = boat.inCabin(entityRenderDispatcher.camera.getPosition()) ? inside : light;
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees((float) -(pose.yaw() % 360)));
        Hand draw = new Hand(stack, buffers);
        boolean wreck = boat.derelict(), hole = wreck || boat.holed();
        draw.part(hole ? "hull_wreck" : "hull", light);
        if (hole) draw.part("hole", light);
        draw.part(wreck ? "house_wreck" : "house", light);
        if (wreck) {
            draw.part("growth", light);
            draw.part("engine", light);
            // The lid runs aft from its hinge. Turn about the axis pointing to starboard to lift it.
            draw.turned("hatch_wreck", light, Axis.XN, -100, 0, 8, -42, 0);
        } else draw.part("hatch", light);
        draw.part(boat.on(Fixture.LIGHTS) ? "lights_on" : "lights_off", light);
        draw.part(wreck ? "cabin_wreck" : "cabin", inside);
        if (middling) {
            for (String name : List.of("pump", "salvage", "lifebuoy")) draw.part(name, light);
            if (!wreck) draw.part("leeks", light);
            draw.turned("radar", light, Axis.YP, rig.at(BoatRig.Part.RADAR, partialTick), 0, 65, -8, 0);
        }
        if (near) {
            draw.turned("screw", light, Axis.ZP, rig.at(BoatRig.Part.SCREW, partialTick), 0, -8, -89.5f, 0);
            if (!wreck) draw.part("belongings", inside);
            draw.part(boat.on(Fixture.LAMP) ? "lamp_on" : "lamp_off", inside);
            draw.part(boat.on(Fixture.ENGINE) ? "heater_on" : "heater_off", inside);
            draw.turned("wheel", inside, Axis.ZP, rig.at(BoatRig.Part.WHEEL, partialTick), -14.4f, 20.4f, 28.9f, 24);
        }
        stack.pushPose();
        stack.translate(ease(rig.at(BoatRig.Part.DOOR_AFT, partialTick)) * -16.6f / 16, 0, 0);
        draw.part(wreck ? "door_aft_wreck" : "door_aft", between);
        stack.popPose();
        float swung = rig.at(BoatRig.Part.DOOR_FORE, partialTick);
        draw.turned(wreck ? "door_fore_wreck" : "door_fore", swung > 0.5f ? inside : between, Axis.YP, ease(swung) * -90, 30.4f, 0, 39.5f, 0);
        draw.part(wreck || boat.hullPercent() <= 66 ? "glass_wreck" : "glass", between);
        stack.popPose();
        super.render(boat, yaw, partialTick, stack, buffers, light);
    }

    static final class Crate extends EntityRenderer<BoatCrate> {
        Crate(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public void render(BoatCrate crate, float yaw, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
            new Hand(stack, buffers).part("crate", light);
            super.render(crate, yaw, partialTick, stack, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(BoatCrate crate) {
            return TextureAtlas.LOCATION_BLOCKS;
        }
    }

    /** {@code light} with the cabin's lamp on. */
    static int lit(int light) {
        return LightTexture.pack(Math.max(LAMP, LightTexture.block(light)), LightTexture.sky(light));
    }

    private static float ease(float t) {
        return t * t * (3 - 2 * t);
    }

    private record Hand(PoseStack stack, MultiBufferSource buffers) {
        void part(String name, int light) {
            Minecraft mc = Minecraft.getInstance();
            BakedModel model = mc.getModelManager().getModel(MODELS.get(name));
            // No block of any kind: what the renderer asks one for, a tint and a crack's side, these have none of.
            var state = Blocks.IRON_BLOCK.defaultBlockState();
            for (RenderType layer : model.getRenderTypes(state, RandomSource.create(42), ModelData.EMPTY)) {
                mc.getBlockRenderer().getModelRenderer().renderModel(stack.last(), buffers.getBuffer(RenderTypeHelper.getEntityRenderType(layer, false)), state, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, layer);
            }
        }

        /** Turned about a place on her, in sixteenths of a block, and an axis that leans over ahead by so many degrees. */
        void turned(String name, int light, Axis axis, float by, float x, float y, float z, float leans) {
            stack.pushPose();
            stack.translate(x / 16, y / 16, z / 16);
            stack.mulPose(Axis.XP.rotationDegrees(leans));
            stack.mulPose(axis.rotationDegrees(by));
            stack.mulPose(Axis.XP.rotationDegrees(-leans));
            stack.translate(-x / 16, -y / 16, -z / 16);
            part(name, light);
            stack.popPose();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(CabinBoat boat) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
