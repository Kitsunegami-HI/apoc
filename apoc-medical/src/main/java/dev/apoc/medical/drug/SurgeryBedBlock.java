package dev.apoc.medical.drug;

import com.mojang.serialization.MapCodec;
import dev.apoc.medical.ApocMedical;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * A surgery bed, two blocks long as vanilla's beds are, and placed and broken as they are: it faces from its foot to its
 * head. Using it lies the player down on it ({@link SurgeryBedSeat}), for surgery ({@link Surgery}) and to recover faster.
 *
 * <p>The default is a head, so one placed while the bed was a single block is a head without a foot: it can be lain on
 * and broken like any.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public class SurgeryBedBlock extends HorizontalDirectionalBlock {
    /** A compatible couch has bed part and horizontal facing properties, and a matching other half. */
    public static final TagKey<Block> RECOVERY_PODS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(ApocMedical.MODID, "recovery_pods"));

    public static boolean recovery(BlockState state) {
        return state.is(RECOVERY_PODS) && state.hasProperty(PART) && state.hasProperty(FACING);
    }

    /** Use the block phase so denied interactions, sneaking and item priority keep their usual semantics. */
    @SubscribeEvent
    static void usePod(UseItemOnBlockEvent event) {
        if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.BLOCK || event.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = event.getPlayer();
        if (player == null) return;
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (!recovery(state) || headOf(level, pos) == null) return;
        useBed(state, pos, player);
        event.cancelWithResult(ItemInteractionResult.sidedSuccess(level.isClientSide));
    }

    public static final MapCodec<SurgeryBedBlock> CODEC = simpleCodec(SurgeryBedBlock::new);
    public static final EnumProperty<BedPart> PART = BlockStateProperties.BED_PART;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 9, 16);

    public SurgeryBedBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, BedPart.HEAD));
    }

    @Override
    protected MapCodec<SurgeryBedBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Which way a half's other half is. */
    private static Direction other(BlockState state) {
        return state.getValue(PART) == BedPart.FOOT ? state.getValue(FACING) : state.getValue(FACING).getOpposite();
    }

    private static BlockPos head(BlockState state, BlockPos pos) {
        return state.getValue(PART) == BedPart.HEAD ? pos : pos.relative(other(state));
    }

    // --- the two halves

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        BlockPos head = context.getClickedPos().relative(facing);
        Level level = context.getLevel();
        return level.getBlockState(head).canBeReplaced(context) && level.getWorldBorder().isWithinBounds(head)
                ? defaultBlockState().setValue(FACING, facing).setValue(PART, BedPart.FOOT) : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        level.setBlock(pos.relative(other(state)), state.setValue(PART, BedPart.HEAD), Block.UPDATE_ALL);
        level.blockUpdated(pos, Blocks.AIR);
        state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (direction != other(state)) return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
        return neighbour.is(this) && neighbour.getValue(PART) != state.getValue(PART) ? state : Blocks.AIR.defaultBlockState();
    }

    /** The head, which is what drops, goes first when the foot is broken and nothing should drop: in creative, or without the tool. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        boolean drops = !player.isCreative() && player.hasCorrectToolForDrops(state, level, pos);
        if (!level.isClientSide && !drops && state.getValue(PART) == BedPart.FOOT) {
            BlockPos head = head(state, pos);
            BlockState there = level.getBlockState(head);
            if (there.is(this) && there.getValue(PART) == BedPart.HEAD) {
                level.setBlock(head, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, head, Block.getId(there));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected long getSeed(BlockState state, BlockPos pos) {
        return Mth.getSeed(head(state, pos));
    }

    // --- lying on it

    /** Where one carried is laid on the bed at {@code pos} (either half): its head, and which way it faces. Null if it is no bed. */
    public static @javax.annotation.Nullable BlockPos headOf(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SurgeryBedBlock) return head(state, pos);
        if (!recovery(state)) return null;
        return level.getBlockState(pos.relative(other(state))) == state.cycle(PART) ? head(state, pos) : null;
    }

    /** Which way the bed at {@code pos} faces, from its foot to its head. */
    public static Direction facing(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).getValue(FACING);
    }

    /** Lies the player down; carrying someone, he lays them on it instead ({@link dev.apoc.medical.downed.Carry#lay}). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        useBed(state, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void useBed(BlockState state, BlockPos pos, Player player) {
        if (player instanceof ServerPlayer user && !(user instanceof FakePlayer) && dev.apoc.medical.downed.Carry.carried(user) != null) {
            dev.apoc.medical.downed.Carry.lay(user, pos);
        } else if (player instanceof ServerPlayer user && !(user instanceof FakePlayer) && !SurgeryBedSeat.lie(user, head(state, pos), state.getValue(FACING))) {
            user.displayClientMessage(Component.translatable("apoc_medical.surgery_bed.occupied"), true);
        }
    }
}
