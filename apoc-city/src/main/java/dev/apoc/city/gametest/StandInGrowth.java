package dev.apoc.city.gametest;

import dev.apoc.city.ApocCity;
import dev.apoc.city.dressing.Growth;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Vanilla blocks for those of apoc-facility the towns are dressed with, where it is not there or has them not yet: in the
 * GameTests and the scenes only.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocCity.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInGrowth {
    private static final Map<String, Block> FOR = Map.of("ivy", Blocks.VINE, "weeds", Blocks.MOSS_CARPET, "leaf_litter", Blocks.BROWN_CARPET,
            "shrub", Blocks.POTTED_AZALEA, "moss_carpet_patch", Blocks.MOSS_CARPET, "concrete_rubble", Blocks.TUFF_SLAB, "ivy_hanging", Blocks.CHAIN);

    private StandInGrowth() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        Growth.standIn(id -> {
            Optional<Block> real = BuiltInRegistries.BLOCK.getOptional(id);
            return real.isPresent() || !id.getNamespace().equals("apoc_facility") ? real : Optional.ofNullable(FOR.get(id.getPath()));
        });
    }
}
