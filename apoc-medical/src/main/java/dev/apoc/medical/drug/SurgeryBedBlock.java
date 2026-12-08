package dev.apoc.medical.drug;

import com.mojang.serialization.MapCodec;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.downed.Downed;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A surgery bed, as an M1 placeholder (decision 30): using it ends the user's lethal wound (design doc: only a surgery
 * bed lifts it), the chest an ordinary heavily hurt part again. Restoring disabled parts and fitting prostheses come
 * with the medical bay later.
 */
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
        if (!(player instanceof ServerPlayer server)) return InteractionResult.SUCCESS;
        Body body = Bodies.of(server);
        if (!body.lethal()) {
            server.displayClientMessage(Component.translatable("apoc_medical.surgery_bed.nothing"), true);
            return InteractionResult.CONSUME;
        }
        Downed.operate(server);
        server.displayClientMessage(Component.translatable("apoc_medical.surgery_bed.done"), true);
        return InteractionResult.CONSUME;
    }
}
