package dev.apoc.medical.drug;

import com.mojang.serialization.MapCodec;
import dev.apoc.medical.client.MedicalKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** A surgery bed: using it opens the medical screen on oneself, with surgery ({@link Surgery}). */
public class SurgeryBedBlock extends Block {
    public static final MapCodec<SurgeryBedBlock> CODEC = simpleCodec(SurgeryBedBlock::new);

    public SurgeryBedBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) MedicalKeys.atBed(pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
