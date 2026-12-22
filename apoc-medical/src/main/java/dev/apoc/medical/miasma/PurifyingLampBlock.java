package dev.apoc.medical.miasma;

import com.mojang.serialization.MapCodec;
import dev.apoc.medical.drug.MedicalItems;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The purifying lamp (净化灯): set down and lit, the air round it is a tenth as foul ({@link PurifyingLamps}), through walls
 * as well. It burns what it holds, a second each second, and goes out when that is gone; {@link LampFuel} in the hand puts
 * more in, an empty hand puts it out and lights it again. Taken up by hand in a moment, with what it has left. It gives
 * light, and is seen by it.
 */
public class PurifyingLampBlock extends BaseEntityBlock {
    public static final MapCodec<PurifyingLampBlock> CODEC = simpleCodec(PurifyingLampBlock::new);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** What it holds at most, in seconds: a wave of a surge. */
    public static final int FULL = 600;
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);

    public PurifyingLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Vanilla would have mobs walk into anything that is not a full cube. */
    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PurifyingLampBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || !state.getValue(LIT) ? null
                : createTickerHelper(type, MedicalItems.PURIFYING_LAMP_ENTITY.get(), PurifyingLampBlockEntity::tick);
    }

    /** It is lit as it is set down, with anything to burn. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof PurifyingLampBlockEntity lamp && lamp.left() > 0) light(level, pos, state, true);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        LampFuel fuel = stack.getItemHolder().getData(LampFuel.TYPE);
        if (fuel == null || !(level.getBlockEntity(pos) instanceof PurifyingLampBlockEntity lamp)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (lamp.left() < FULL) {
            lamp.fill(fuel.seconds());
            stack.consume(1, player);
            level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 0.6f, 1.4f);
            light(level, pos, state, true);
        }
        tell(player, lamp);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PurifyingLampBlockEntity lamp)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        light(level, pos, state, !state.getValue(LIT) && lamp.left() > 0);
        tell(player, lamp);
        return InteractionResult.CONSUME;
    }

    private static void tell(Player player, PurifyingLampBlockEntity lamp) {
        player.displayClientMessage(lamp.left() > 0 ? Component.translatable("apoc_medical.purifying_lamp.left", lamp.left() / 60, "%02d".formatted(lamp.left() % 60))
                : Component.translatable("apoc_medical.purifying_lamp.empty"), true);
    }

    static void light(Level level, BlockPos pos, BlockState state, boolean lit) {
        if (state.getValue(LIT) == lit) return;
        level.setBlockAndUpdate(pos, state.setValue(LIT, lit));
        level.playSound(null, pos, lit ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 0.7f, lit ? 1.3f : 0.8f);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        ItemStack stack = super.getCloneItemStack(level, pos, state);
        if (level.getBlockEntity(pos) instanceof PurifyingLampBlockEntity lamp) stack.applyComponents(lamp.collectComponents());
        return stack;
    }

    /** Foul air going in: motes of violet drawn to the flame. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        for (int i = 0; i < 2; i++) {
            level.addParticle(ParticleTypes.PORTAL, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, (random.nextDouble() - 0.5) * 5, random.nextDouble() * 2 - 0.5,
                    (random.nextDouble() - 0.5) * 5);
        }
    }
}
