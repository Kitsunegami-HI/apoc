package dev.apoc.guns.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.bench.BenchBlockEntity;
import dev.apoc.guns.bench.ReloadingBenchBlock;
import dev.apoc.guns.bench.Tier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/** A reloading bench's lever, on the bench its block draws. */
final class BenchRenderer implements BlockEntityRenderer<BenchBlockEntity> {
    /** What the models have it turn about, on a bench that looks north; and how far it is turned when up, and all the way down, in degrees. */
    private static final float X = 2.75F / 16, Y = 15.25F / 16, Z = 7.5F / 16, UP = 14, DOWN = -81;

    private BenchRenderer() {}

    static void register(IEventBus modBus) {
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> event.registerBlockEntityRenderer(ApocGuns.BENCH_ENTITY.get(), context -> new BenchRenderer()));
        modBus.addListener((ModelEvent.RegisterAdditional event) -> {
            for (Tier tier : Tier.values()) event.register(model(tier));
        });
    }

    private static ModelResourceLocation model(Tier tier) {
        return ModelResourceLocation.standalone(ApocGuns.id("block/" + tier.block() + "_lever"));
    }

    @Override
    public void render(BenchBlockEntity bench, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = bench.getBlockState();
        if (!(state.getBlock() instanceof ReloadingBenchBlock block)) return;
        pose.pushPose();
        pose.translate(0.5F, 0, 0.5F);
        pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(ReloadingBenchBlock.FACING).toYRot()));
        pose.translate(X - 0.5F, Y, Z - 0.5F);
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(bench.down(partialTick), UP, DOWN)));
        pose.translate(-X, -Y, -Z);
        Minecraft mc = Minecraft.getInstance();
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), state,
                mc.getModelManager().getModel(model(block.tier())), 1, 1, 1, light, overlay, ModelData.EMPTY, null);
        pose.popPose();
    }

    /** It stands out of its block. */
    @Override
    public AABB getRenderBoundingBox(BenchBlockEntity bench) {
        return new AABB(bench.getBlockPos()).inflate(0.5).expandTowards(0, 1, 0);
    }
}
