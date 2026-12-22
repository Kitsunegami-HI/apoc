package dev.apoc.facility.security;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.VoxelShapes;
import dev.apoc.facility.jam.Jams;
import dev.apoc.facility.site.Sites;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A keycard reader on the wall: a card its lock takes (which is not used up) opens the {@link SecurityGate} nearest to
 * it. Its light shows green for a moment, or red when the card is refused.
 */
public class KeycardReaderBlock extends BaseEntityBlock {
    public enum Status implements StringRepresentable {
        LOCKED("locked"),
        UNLOCKED("unlocked"),
        DENIED("denied");

        private final String name;

        Status(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final MapCodec<KeycardReaderBlock> CODEC = simpleCodec(KeycardReaderBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Status> STATUS = EnumProperty.create("status", Status.class);

    private static final VoxelShape SHAPE_NORTH = Block.box(4.5, 3, 13, 11.5, 13, 16);
    private static final ResourceLocation ACTION_SWIPE = ApocFacility.id("use_keycard_reader");
    /** How long its light shows what came of a swipe. */
    private static final int SHOW_TICKS = 60, SHOW_DENIED_TICKS = 20;

    public KeycardReaderBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(STATUS, Status.LOCKED));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SecurityLockBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return VoxelShapes.rotateHorizontal(SHAPE_NORTH, state.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clickedFace = context.getClickedFace();
        Direction facing = clickedFace.getAxis().isHorizontal() ? clickedFace : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STATUS);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && SecurityGate.allowed(player, ACTION_SWIPE)) swipe(server, pos, state, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private void swipe(ServerLevel level, BlockPos pos, BlockState state, Player player) {
        if (!(level.getBlockEntity(pos) instanceof SecurityLockBlockEntity be)) return;
        AccessLock lock = be.lock();
        SecurityGate gate = SecurityGate.nearest(level, pos);
        Optional<ResourceLocation> jam = gate == null ? Optional.empty() : gate.jam();
        if (jam.isPresent()) {
            // Nothing it could take would move the gate: the card keeps its use.
            level.setBlock(pos, state.setValue(STATUS, Status.DENIED), Block.UPDATE_ALL);
            level.scheduleTick(pos, this, SHOW_DENIED_TICKS);
            Jams.tried(level, pos, player, jam.get());
            return;
        }
        boolean taken = !lock.isLocked() || SecurityGate.present(player, lock, Sites.at(level, pos));
        level.setBlock(pos, state.setValue(STATUS, taken ? Status.UNLOCKED : Status.DENIED), Block.UPDATE_ALL);
        level.scheduleTick(pos, this, taken ? SHOW_TICKS : SHOW_DENIED_TICKS);
        if (taken) {
            if (gate != null) gate.open(lock.autoCloseSeconds(), player);
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.BLOCKS, 0.8f, 1.4f);
            player.displayClientMessage(Component.translatable("apoc_facility.security.unlocked"), true);
        } else {
            level.playSound(null, pos, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.9f, 0.8f);
            player.displayClientMessage(Component.translatable(
                    lock.mode() == LockMode.KEYCARD_ONLY ? "apoc_facility.security.keycard_required" : "apoc_facility.security.denied"), true);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(STATUS) != Status.LOCKED) {
            level.setBlock(pos, state.setValue(STATUS, Status.LOCKED), Block.UPDATE_ALL);
        }
    }
}
