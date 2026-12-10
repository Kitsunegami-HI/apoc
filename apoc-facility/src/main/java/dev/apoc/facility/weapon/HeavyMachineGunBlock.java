package dev.apoc.facility.weapon;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.facility.military.HorizontalPropBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * A heavy machine gun. Used, it is manned ({@link GunSeat}): whoever does stands behind it, turns it by looking about and
 * fires it. What is left in it is in its {@link MachineGunBlockEntity}. A broken one is scrap.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public class HeavyMachineGunBlock extends FixedWeaponBlock implements EntityBlock {
    public static final MapCodec<HeavyMachineGunBlock> CODEC = simpleCodec(HeavyMachineGunBlock::new);

    public HeavyMachineGunBlock(Properties properties) {
        super(HorizontalPropBlock.ShapePreset.HEAVY_MG, properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MachineGunBlockEntity(pos, state);
    }

    /** Those placed before it had a block entity get one, or their gun would not be drawn. */
    @SubscribeEvent
    static void loaded(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide() || event.isNewChunk() || !(event.getChunk() instanceof LevelChunk chunk)) return;
        chunk.findBlocks(state -> state.getBlock() instanceof HeavyMachineGunBlock, (pos, state) -> chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(BROKEN)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer gunner) GunSeat.man(gunner, pos, state);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
