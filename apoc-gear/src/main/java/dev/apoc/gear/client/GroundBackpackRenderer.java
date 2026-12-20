package dev.apoc.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ground.GroundBackpackEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/**
 * Renders {@link GroundBackpackEntity} directly using the backpack's bare-fit 3D {@link GearModels} mesh and pattern
 * texture. Shoulder-strap cubes that arch forward over a player's torso ({@code minZ < 0.175} blocks) are omitted when
 * resting on the ground so every backpack stands as a clean freestanding 3D bag centered on its shadow and flush at y=0.
 */
public final class GroundBackpackRenderer extends EntityRenderer<GroundBackpackEntity> {
    /** Bare pack shells start at z = 6.08 / 32 = 0.19 blocks; worn shoulder straps extend forward below 0.16 blocks. */
    private static final float STRAP_CUTOFF_Z = 0.175F;

    private final EntityRendererProvider.Context context;
    private final Map<String, BakedPack> baked = new HashMap<>();

    public GroundBackpackRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.context = context;
        this.shadowRadius = 0.26F;
    }

    @Override
    public void render(GroundBackpackEntity entity, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        ItemStack stack = entity.getBackpack();
        ResourceLocation item = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String name = item.getNamespace().equals(ApocGear.MODID) && GearModels.LAYERS.contains(item.getPath()) ? item.getPath() : "daypack";
        BakedPack pack = baked.computeIfAbsent(name, this::bake);

        String pattern = Patterns.listed(stack);
        String sheet = pattern == null ? name : name + "__" + pattern;

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - entityYaw));
        pose.scale(-1.0F, -1.0F, 1.0F);
        pose.translate(0.0F, -pack.maxBlockY, -pack.centerBlockZ);

        VertexConsumer buffer = buffers.getBuffer(RenderType.armorCutoutNoCull(ApocGear.id("textures/models/gear/" + sheet + ".png")));
        renderFiltered(pack, pose, buffer, packedLight);
        if (GearModels.GLOWS.contains(sheet)) {
            VertexConsumer glow = buffers.getBuffer(RenderType.eyes(ApocGear.id("textures/models/gear/" + sheet + "_glow.png")));
            renderFiltered(pack, pose, glow, LightTexture.FULL_BRIGHT);
        }
        pose.popPose();
        super.render(entity, entityYaw, partialTick, pose, buffers, packedLight);
    }

    private static void renderFiltered(BakedPack pack, PoseStack pose, VertexConsumer buffer, int light) {
        int[] index = {0};
        pack.body.visit(pose, (p, path, i, cube) -> {
            if (pack.keep[index[0]++]) {
                cube.compile(p, buffer, light, OverlayTexture.NO_OVERLAY, -1);
            }
        });
    }

    @Override
    public ResourceLocation getTextureLocation(GroundBackpackEntity entity) {
        ItemStack stack = entity.getBackpack();
        ResourceLocation item = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String name = item.getNamespace().equals(ApocGear.MODID) && GearModels.LAYERS.contains(item.getPath()) ? item.getPath() : "daypack";
        String pattern = Patterns.listed(stack);
        String sheet = pattern == null ? name : name + "__" + pattern;
        return ApocGear.id("textures/models/gear/" + sheet + ".png");
    }

    private BakedPack bake(String name) {
        ModelPart root = context.bakeLayer(GearLayer.layer(name));
        ModelPart body = root.getChild("body");
        if (body.hasChild("shell")) {
            ModelPart shell = body.getChild("shell");
            shell.xScale = shell.yScale = shell.zScale = 0.5F;
        }
        List<Boolean> keepList = new ArrayList<>();
        float[] bounds = {Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
        Vector3f tmp = new Vector3f();
        body.visit(new PoseStack(), (p, path, i, cube) -> {
            float cubeMinZ = Float.POSITIVE_INFINITY;
            float cubeMaxZ = Float.NEGATIVE_INFINITY;
            float cubeMaxY = Float.NEGATIVE_INFINITY;
            for (int bx = 0; bx < 2; bx++) {
                float x = (bx == 0 ? cube.minX : cube.maxX) / 16.0F;
                for (int by = 0; by < 2; by++) {
                    float y = (by == 0 ? cube.minY : cube.maxY) / 16.0F;
                    for (int bz = 0; bz < 2; bz++) {
                        float z = (bz == 0 ? cube.minZ : cube.maxZ) / 16.0F;
                        p.pose().transformPosition(x, y, z, tmp);
                        if (tmp.z < cubeMinZ) cubeMinZ = tmp.z;
                        if (tmp.z > cubeMaxZ) cubeMaxZ = tmp.z;
                        if (tmp.y > cubeMaxY) cubeMaxY = tmp.y;
                    }
                }
            }
            boolean keep = cubeMinZ >= STRAP_CUTOFF_Z;
            keepList.add(keep);
            if (keep) {
                if (cubeMaxY > bounds[0]) bounds[0] = cubeMaxY;
                if (cubeMinZ < bounds[1]) bounds[1] = cubeMinZ;
                if (cubeMaxZ > bounds[2]) bounds[2] = cubeMaxZ;
            }
        });
        boolean[] keep = new boolean[keepList.size()];
        for (int i = 0; i < keep.length; i++) keep[i] = keepList.get(i);
        float maxY = bounds[0] == Float.NEGATIVE_INFINITY ? 0.5F : bounds[0];
        float centerZ = bounds[1] <= bounds[2] ? (bounds[1] + bounds[2]) * 0.5F : 0.0F;
        return new BakedPack(body, keep, maxY, centerZ);
    }

    private record BakedPack(ModelPart body, boolean[] keep, float maxBlockY, float centerBlockZ) {}
}
