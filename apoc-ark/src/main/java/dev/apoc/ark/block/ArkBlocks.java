package dev.apoc.ark.block;

import dev.apoc.ark.ApocArk;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** apoc-ark's blocks; their items are in {@code ArkItems}. */
public final class ArkBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocArk.MODID);

    /**
     * Two blocks tall. It fills neither block, so it hides none of the faces next to it ({@code noOcclusion}) and stops
     * no light; pistons cannot move it.
     */
    public static final DeferredBlock<LandingPodBlock> LANDING_POD = BLOCKS.register("landing_pod",
            () -> new LandingPodBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 6f).sound(SoundType.METAL)
                    .noOcclusion().pushReaction(PushReaction.BLOCK)));
    /** The drop hatch a landing pod stands on in the pod bay: only for looks, a plain full block. */
    public static final DeferredBlock<Block> LANDING_POD_BASE = BLOCKS.registerSimpleBlock("landing_pod_base",
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5f, 6f).sound(SoundType.METAL));

    private ArkBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
