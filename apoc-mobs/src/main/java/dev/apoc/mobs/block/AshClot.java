package dev.apoc.mobs.block;

import dev.apoc.mobs.ApocMobs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A step of ash an infected grows to get at whoever it cannot reach ({@link dev.apoc.mobs.ai.BuildGoal}). It falls apart by
 * itself after {@link #LASTS}, and at a blow; there is no item of it and nothing is left of it.
 */
public final class AshClot extends Block {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocMobs.MODID);
    /** How long one stands, in ticks. */
    public static final int LASTS = 1200;
    public static final DeferredBlock<AshClot> BLOCK = BLOCKS.register("ash_clot", () -> new AshClot(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY).strength(0.4F).sound(SoundType.GRAVEL).noLootTable().pushReaction(PushReaction.DESTROY)));

    private AshClot(Properties properties) {
        super(properties);
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        // Not all those of one flight of steps at once.
        if (!old.is(this)) level.scheduleTick(pos, this, LASTS + level.random.nextInt(LASTS / 6));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.removeBlock(pos, false);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 16, 0.3, 0.3, 0.3, 0.02);
    }
}
