package dev.apoc.ark.client;

import static dev.apoc.ark.client.BridgeRelief.SIDE;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.BridgeStation;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.ArkPlace;
import dev.apoc.map.client.FarTerrain;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Only the light over the well is dynamic. Keep world depth testing, with no depth writes into the world. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class BridgeProjector implements BlockEntityRenderer<BridgeStation.Projector> {
    // Photon replaces lightning vertices with pure white. A full-bright entity pass retains the map's colour.
    private static final RenderType LIGHT = RenderType.entityTranslucentEmissive(
            ResourceLocation.withDefaultNamespace("textures/misc/white.png"), false);
    private static final int JADE = 0x40c9d4, AMBER = 0xf7a636;
    private static final float HALF = 1.64f;
    private static final float STEP = HALF * 2 / (SIDE - 1);
    private @Nullable ArkPlace place;
    private @Nullable BridgeRelief map;

    @SubscribeEvent
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ArkBlocks.PROJECTOR.get(), ctx -> new BridgeProjector());
    }

    @Override
    public int getViewDistance() {
        return 36;
    }

    @Override
    public AABB getRenderBoundingBox(BridgeStation.Projector projector) {
        return new AABB(projector.getBlockPos()).inflate(2, 2, 2);
    }

    @Override
    public void render(BridgeStation.Projector projector, float partial, PoseStack stack,
                       MultiBufferSource buffers, int light, int overlay) {
        if (projector.getBlockState().is(ArkBlocks.BRIDGE_CONSOLE.get())) {
            WatchInstruments.draw(projector, stack, buffers);
            return;
        }
        if (!projector.getBlockState().getValue(BridgeStation.Table.WIDE)) return;
        ArkPlace mooring = ArkSights.place().orElse(null);
        var level = projector.getLevel();
        if (mooring == null || level == null || !mooring.dimension().equals(level.dimension())) return;
        int radius = ArkConfig.ship().landingRadius();
        if (mooring != place || map == null || map.area.radius() != radius) {
            place = mooring;
            map = new BridgeRelief(new LandingArea(place.surface(), place.over().getX(), place.over().getZ(), radius));
        }
        // Even under way the landing area stays at the last mooring until the server announces the next one.
        map.refresh(level.getGameTime());
        float time = (level.getGameTime() % 2400) + partial;
        stack.pushPose();
        stack.translate(.5, 0, .5);
        VertexConsumer out = buffers.getBuffer(LIGHT);
        var pose = stack.last();
        surface(pose, out, map, time);
        beacon(pose, out, map.height[map.height.length / 2], time);
        stack.popPose();
    }

    private static void surface(PoseStack.Pose pose, VertexConsumer out, BridgeRelief grid, float time) {
        // Some shader packs draw translucent block entities as solid. Space the scan lines
        // geometrically, so that the projection bed is still visible through the hologram.
        boolean packed = FarTerrain.shaderPackInUse();
        float band = packed ? .52f : .80f;
        float scan = (time % 120) / 120 * (SIDE + 5) - 2;
        float[] h = grid.height;
        for (int z = 0; z < SIDE - 1; z++) {
            float v = z * STEP - HALF;
            float sweep = Math.max(0, 1 - Math.abs(z - scan) * .42f);
            int alpha = 164 + (int) (65 * sweep);
            for (int x = 0; x < SIDE - 1; x++) {
                int i = z * SIDE + x;
                if (Float.isNaN(h[i] + h[i + 1] + h[i + SIDE] + h[i + SIDE + 1])) continue;
                float u = x * STEP - HALF;
                float next = v + STEP * band;
                float left = Mth.lerp(band, h[i], h[i + SIDE]);
                float right = Mth.lerp(band, h[i + 1], h[i + SIDE + 1]);
                float pulse = Math.max(sweep * .8f, z % 4 == 0 ? .21f : 0);
                int a = FastColor.ARGB32.lerp(pulse, grid.colour[i], JADE);
                int b = FastColor.ARGB32.lerp(pulse, grid.colour[i + 1], JADE);
                point(pose, out, u, h[i], v, a, alpha);
                point(pose, out, u, left, next, a, alpha);
                point(pose, out, u + STEP, right, next, b, alpha);
                point(pose, out, u + STEP, h[i + 1], v, b, alpha);
                if (x % 4 == 0) stroke(pose, out, u, left, next, u, h[i + SIDE], v + STEP, .0036f, JADE, 165);
                if (x == 0) curtain(pose, out, u, v, h[i], u, v + STEP, h[i + SIDE]);
                if (z == 0) curtain(pose, out, u, v, h[i], u + STEP, v, h[i + 1]);
                if (x == SIDE - 2) curtain(pose, out, HALF, v, h[i + 1], HALF, v + STEP, h[i + SIDE + 1]);
                if (z == SIDE - 2) curtain(pose, out, u, HALF, h[i + SIDE], u + STEP, HALF, h[i + SIDE + 1]);
            }
        }
    }

    private static void curtain(PoseStack.Pose pose, VertexConsumer out, float x, float z, float y, float xx, float zz, float yy) {
        // Separate light stems at the edge stop the side from turning into an opaque wall.
        if (Math.round((x + z + HALF * 2) / STEP) % 4 == 0) {
            float dx = (xx - x) * .2f, dz = (zz - z) * .2f;
            point(pose, out, x, .83f, z, JADE, 30);
            point(pose, out, x, y, z, JADE, 100);
            point(pose, out, x + dx, Mth.lerp(.2f, y, yy), z + dz, JADE, 100);
            point(pose, out, x + dx, .83f, z + dz, JADE, 30);
        }
        stroke(pose, out, x, y + .01f, z, xx, yy + .01f, zz, .007f, JADE, 180);
    }

    private static void beacon(PoseStack.Pose pose, VertexConsumer out, float ground, float time) {
        // A slow sweep while the survey loads, then the ark's anchor and a floating heading diamond.
        boolean ready = Float.isFinite(ground);
        float y = ready ? ground + .09f : .93f;
        float r = ready ? .19f + .018f * Mth.sin(time * Mth.TWO_PI / 60) : .3f + time % 80 * .014f;
        for (int i = 0; i < 40; i++) {
            float a = i * Mth.TWO_PI / 40, b = (i + 1) * Mth.TWO_PI / 40;
            stroke(pose, out, r * Mth.sin(a), y, r * Mth.cos(a), r * Mth.sin(b), y, r * Mth.cos(b),
                    .009f, ready ? AMBER : JADE, 204);
        }
        if (!ready) return;
        float top = Math.max(y + .35f, 1.8f);
        for (int i = 0; i < 4; i++) {
            float a = i * Mth.HALF_PI, b = (i + 1) * Mth.HALF_PI;
            float x = Mth.cos(a), z = Mth.sin(a);
            point(pose, out, x * .011f, y, z * .011f, AMBER, 150);
            point(pose, out, x * .011f, top, z * .011f, AMBER, 120);
            point(pose, out, Mth.cos(b) * .011f, top, Mth.sin(b) * .011f, AMBER, 120);
            point(pose, out, Mth.cos(b) * .011f, y, Mth.sin(b) * .011f, AMBER, 150);
            point(pose, out, 0, top, 0, AMBER, 225);
            point(pose, out, x * .085f, top + .11f, z * .085f, AMBER, 100);
            point(pose, out, 0, top + .22f, 0, AMBER, 240);
            point(pose, out, Mth.cos(b) * .085f, top + .11f, Mth.sin(b) * .085f, AMBER, 100);
        }
    }

    private static void stroke(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, float xx, float yy,
                               float zz, float half, int colour, int alpha) {
        float size = half / Mth.sqrt((x - xx) * (x - xx) + (z - zz) * (z - zz));
        float dx = (z - zz) * size, dz = (xx - x) * size;
        point(pose, out, x - dx, y, z - dz, colour, alpha);
        point(pose, out, x + dx, y, z + dz, colour, alpha);
        point(pose, out, xx + dx, yy, zz + dz, colour, alpha);
        point(pose, out, xx - dx, yy, zz - dz, colour, alpha);
    }

    private static void point(PoseStack.Pose pose, VertexConsumer out, float x, float y, float z, int rgb, int alpha) {
        out.addVertex(pose, x, y, z).setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha)
                .setUv(.5f, .5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }
}
