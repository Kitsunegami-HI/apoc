package dev.apoc.ark.client.tram;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.tram.Tram;
import dev.apoc.ark.tram.TramShape;
import dev.apoc.lib.service.Trams.Side;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Draws the tram, made by {@code tools/art} ({@code tram.py}): a model for her outside, her roof, what lies under her, her
 * saloon and what stands in it, her panes, a door, and her lamps, each where it lies on her. What is within is lit by her
 * lamps, the rest by the world.
 */
final class TramRenderer extends EntityRenderer<Tram> {
    private static final Map<String, ModelResourceLocation> MODELS = new LinkedHashMap<>();
    /** How light it is in her with her lamps on. */
    private static final int LAMPS = 13;
    /** From this far off, in blocks, what stands and hangs in her is not drawn, nor her wheels. */
    private static final double SMALL_WITHIN = 64;
    /** How far a door slides, and from the middle of her doors ahead to that of those behind, in blocks. */
    private static final double SLIDES = 1.3, APART = TramShape.DOOR_FROM + TramShape.DOOR_TO;

    static {
        for (String name : List.of("shell", "roof", "under", "within", "fittings", "glass", "leaf", "lamps_off", "lamps_on", "lights_off", "lights_on")) {
            MODELS.put(name, ModelResourceLocation.standalone(ApocArk.id("block/tram/" + name)));
        }
    }

    TramRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    static void register(ModelEvent.RegisterAdditional event) {
        MODELS.values().forEach(event::register);
    }

    /** Before it has begun to form there is nothing to see of it. */
    @Override
    public boolean shouldRender(Tram tram, Frustum frustum, double x, double y, double z) {
        return (tram.formed() == 0 || tram.forming) && super.shouldRender(tram, frustum, x, y, z);
    }

    static int lit(int light) {
        return LightTexture.pack(Math.max(LAMPS, LightTexture.block(light)), LightTexture.sky(light));
    }

    @Override
    public void render(Tram tram, float yaw, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
        int in = tram.lit() ? lit(light) : light;
        boolean near = entityRenderDispatcher.distanceToSqr(tram) < SMALL_WITHIN * SMALL_WITHIN;
        // Her doors and panes are of both: as light as it is on the side they are looked at from.
        int between = tram.holds(entityRenderDispatcher.camera.getPosition()) ? in : light;
        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees((float) -tram.drawn(partialTick).yaw()));
        part("shell", stack, buffers, light);
        part("roof", stack, buffers, light);
        part("within", stack, buffers, in);
        part(tram.lit() ? "lights_on" : "lights_off", stack, buffers, light);
        stack.pushPose();
        // They hang: what shines is as bright from below as if one looked down on it.
        if (tram.lit()) stack.last().normal().scale(1, -1, 1);
        part(tram.lit() ? "lamps_on" : "lamps_off", stack, buffers, in);
        stack.popPose();
        if (near) {
            part("under", stack, buffers, light);
            part("fittings", stack, buffers, in);
        }
        float open = Mth.lerp(partialTick, tram.doorWas, tram.door);
        double slid = open * open * (3 - 2 * open) * SLIDES;
        for (Side side : Side.values()) for (int end = -1; end <= 1; end += 2) {
            stack.pushPose();
            // Turned half round, the one on her left ahead is the one on her right behind.
            boolean turned = side == Side.RIGHT, behind = end < 0 != turned;
            if (turned) stack.mulPose(Axis.YP.rotationDegrees(180));
            stack.translate(0, 0, (behind ? -APART : 0) + (side == tram.doorSide ? slid * (behind ? 1 : -1) : 0));
            part("leaf", stack, buffers, between);
            stack.popPose();
        }
        part("glass", stack, buffers, between);
        if (tram.lit() && (tram.formed() == 0 || !tram.forming) && !tram.fading) {
            Font font = getFont();
            stack.translate(0, 3.293, 6.5 + 1.42 / 16);
            stack.scale(0.022f, -0.022f, 0.022f);
            font.drawInBatch(tram.board(), -font.width(tram.board()) / 2f, 0, 0xFF2A211C, false, stack.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        }
        stack.popPose();
    }

    private static void part(String name, PoseStack stack, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getModelManager().getModel(MODELS.get(name));
        // No block of any kind: what the renderer asks one for, a tint and a crack's side, these have none of.
        var state = Blocks.IRON_BLOCK.defaultBlockState();
        for (RenderType layer : model.getRenderTypes(state, RandomSource.create(42), ModelData.EMPTY)) {
            mc.getBlockRenderer().getModelRenderer().renderModel(stack.last(), buffers.getBuffer(RenderTypeHelper.getEntityRenderType(layer, false)), state, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, layer);
        }
    }

    @Override
    public ResourceLocation getTextureLocation(Tram tram) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
