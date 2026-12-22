package dev.apoc.raid.nest;

import dev.apoc.lib.service.DoorJams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** A level as veins find it. Its chunks must be loaded. */
record Ground(ServerLevel level) implements Growth.Space {
    private static final Direction[] SIDES = Direction.values();

    @Override
    public int cell(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return Growth.OPEN | Growth.AIR;
        if (!state.getFluidState().isEmpty()) return 0;
        if (DoorJams.get().door(level, pos).isPresent()) return Growth.OPEN | Growth.DOOR;
        int cell = state.isCollisionShapeFullBlock(level, pos) ? 0 : Growth.OPEN;
        for (Direction d : SIDES) if (state.isFaceSturdy(level, pos, d)) cell |= 1 << d.ordinal();
        // What is opened, pressed or holds things is to be got at: a vein over it would be hit instead.
        boolean worked = state.hasBlockEntity() || state.hasProperty(BlockStateProperties.OPEN) || state.getBlock() instanceof ButtonBlock
                || state.getBlock() instanceof LeverBlock;
        return worked ? cell | Growth.BARE : cell;
    }

    @Override
    public long door(BlockPos pos) {
        return DoorJams.get().door(level, pos).orElse(pos).asLong();
    }
}
