package dev.apoc.facility.sea;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.reactor.Reactors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Fuel out of a reactor. A bundle of it that is stuck half out of a reactor can be pushed ({@link Reactors#push}); any other does nothing. */
public class FuelLatticeBlock extends Block {
    public FuelLatticeBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    /** Only the server knows which can: the hand is swung once it says so. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return level instanceof ServerLevel server && Reactors.push(server, pos) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }
}
