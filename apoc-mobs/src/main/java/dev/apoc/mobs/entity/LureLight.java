package dev.apoc.mobs.entity;

import dev.apoc.mobs.ApocMobs;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The light round a {@link Lurer}'s lamp, that is a buoy's: nothing else of the game shines but blocks. Clients put it where the
 * lamp is, each for itself; no server's level has any, and there is no item of it.
 */
public final class LureLight extends Block {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocMobs.MODID);
    /** As bright as apoc-facility's {@code nav_buoy}. */
    public static final int LIGHT = 12;
    public static final DeferredBlock<LureLight> BLOCK = BLOCKS.register("lure_light", () -> new LureLight(BlockBehaviour.Properties.of()
            .replaceable().noCollission().noOcclusion().noLootTable().pushReaction(PushReaction.DESTROY).lightLevel(state -> LIGHT)));

    private LureLight(Properties properties) {
        super(properties);
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }
}
