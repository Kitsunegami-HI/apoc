package dev.apoc.facility.weapon;

import dev.apoc.facility.military.MilitaryBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Places a {@code 3x3x3} {@link BallTurretBlock} multi-block centered on its core cell. When clicking a ceiling
 * underside ({@link Direction#DOWN}), shifts placement downward so the top collar bolts flush beneath the hull.
 */
public class BallTurretItem extends BlockItem {
    public BallTurretItem(BallTurretBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (!context.canPlace()) return InteractionResult.FAIL;
        BallTurretBlock turret = (BallTurretBlock) getBlock();
        boolean hanging = turret.hanging();
        Level level = context.getLevel();
        Player player = context.getPlayer();
        BlockPos core = targetCore(context, hanging);
        Direction facing = context.getHorizontalDirection();
        Direction right = facing.getClockWise();

        BlockState coreState = turret.defaultBlockState().setValue(BallTurretBlock.FACING, facing);
        BlockState partBase = MilitaryBlocks.ARK_AA_TURRET_PART.get().defaultBlockState()
                .setValue(BallTurretPartBlock.FACING, facing)
                .setValue(BallTurretPartBlock.HANGING, hanging);

        for (int lx = 0; lx < 3; lx++) {
            for (int ly = 0; ly < 3; ly++) {
                for (int lz = 0; lz < 3; lz++) {
                    BlockPos cell = core.relative(right, lx - 1).relative(Direction.UP, ly - 1).relative(facing, 1 - lz);
                    if (!level.isInWorldBounds(cell)
                            || !level.getWorldBorder().isWithinBounds(cell)
                            || (player != null && !level.mayInteract(player, cell))
                            || !level.getBlockState(cell).canBeReplaced(context)) {
                        return InteractionResult.FAIL;
                    }
                    BlockState cellState = (lx == 1 && ly == 1 && lz == 1)
                            ? coreState
                            : partBase.setValue(BallTurretPartBlock.LX, lx)
                                    .setValue(BallTurretPartBlock.LY, ly)
                                    .setValue(BallTurretPartBlock.LZ, lz);
                    var shape = cellState.getCollisionShape(level, cell);
                    if (!shape.isEmpty() && !level.isUnobstructed(null, shape.move(cell.getX(), cell.getY(), cell.getZ()))) {
                        return InteractionResult.FAIL;
                    }
                }
            }
        }

        if (!level.isClientSide) {
            level.setBlock(core, coreState, Block.UPDATE_ALL);
            BallTurretBlock.placeParts(level, core, facing, hanging);
            level.gameEvent(GameEvent.BLOCK_PLACE, core, GameEvent.Context.of(player, coreState));
        }

        SoundType soundType = coreState.getSoundType(level, core, player);
        level.playSound(player, core, soundType.getPlaceSound(), SoundSource.BLOCKS,
                (soundType.getVolume() + 1.0F) / 2.0F, soundType.getPitch() * 0.8F);

        ItemStack stack = context.getItemInHand();
        if (player == null || !player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static BlockPos targetCore(BlockPlaceContext context, boolean hanging) {
        Direction face = context.getClickedFace();
        BlockPos clicked = context.getClickedPos();
        if (face == Direction.UP) return clicked.above();
        if (face == Direction.DOWN) return clicked.below();
        return clicked.relative(face).relative(hanging ? Direction.DOWN : Direction.UP);
    }
}
