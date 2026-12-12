package dev.apoc.facility.client;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.medical.MedicalBlocks;
import net.minecraft.client.renderer.BiomeColors;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Biome water tinting for the recessed surgical scrub sink water surface. */
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FacilityColors {
    private static final int DEFAULT_WATER_COLOR = 0x3F76E4;

    private FacilityColors() {}

    @SubscribeEvent
    static void registerBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register(
                (state, level, pos, tintIndex) -> tintIndex == 0
                        ? (level != null && pos != null ? BiomeColors.getAverageWaterColor(level, pos) : DEFAULT_WATER_COLOR)
                        : -1,
                MedicalBlocks.SCRUB_SINK.get());
    }

    @SubscribeEvent
    static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tintIndex) -> tintIndex == 0 ? DEFAULT_WATER_COLOR : -1, MedicalBlocks.SCRUB_SINK.get());
    }
}
