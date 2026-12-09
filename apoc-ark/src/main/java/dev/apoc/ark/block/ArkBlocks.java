package dev.apoc.ark.block;

import dev.apoc.ark.ApocArk;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** apoc-ark's blocks; their items are in {@code ArkItems}. */
public final class ArkBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocArk.MODID);

    public static final DeferredBlock<LandingPodBlock> LANDING_POD = BLOCKS.register("landing_pod",
            () -> new LandingPodBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 6f).sound(SoundType.METAL)));

    private ArkBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
