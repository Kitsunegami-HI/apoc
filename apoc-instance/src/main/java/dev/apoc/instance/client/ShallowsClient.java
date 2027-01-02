package dev.apoc.instance.client;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.world.Shallows;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** The {@link Shallows} look as water does, in the biome's own colour. */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
final class ShallowsClient {
    private static final ResourceLocation STILL = ResourceLocation.withDefaultNamespace("block/water_still"), FLOWS = ResourceLocation.withDefaultNamespace("block/water_flow"),
            OVERLAY = ResourceLocation.withDefaultNamespace("block/water_overlay");

    private ShallowsClient() {}

    @SubscribeEvent
    static void extensions(RegisterClientExtensionsEvent event) {
        event.registerFluidType(new IClientFluidTypeExtensions() {
            @Override
            public ResourceLocation getStillTexture() {
                return STILL;
            }

            @Override
            public ResourceLocation getFlowingTexture() {
                return FLOWS;
            }

            @Override
            public ResourceLocation getOverlayTexture() {
                return OVERLAY;
            }

            @Override
            public int getTintColor() {
                return 0xFF3F76E4;
            }

            @Override
            public int getTintColor(FluidState state, BlockAndTintGetter level, BlockPos pos) {
                return BiomeColors.getAverageWaterColor(level, pos) | 0xFF000000;
            }
        }, Shallows.TYPE.get());
    }

    @SubscribeEvent
    @SuppressWarnings("deprecation")
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemBlockRenderTypes.setRenderLayer(Shallows.FLUID.get(), RenderType.translucent()));
    }
}
