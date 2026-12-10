package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * An indestructible door of a locked room: its lock is on the lower half's {@link SecurityLockBlockEntity}, and
 * {@link SecurityGate} works it. Redstone does not, and it stands whatever becomes of the block under it.
 */
public class SecurityDoorBlock extends DoorBlock implements EntityBlock {
    public enum Variant implements StringRepresentable {
        ARMORY_GRATE("armory_grate", LockMode.KEY_ONLY, false, false),
        VAULT_STEEL("vault_steel", LockMode.EITHER, false, false),
        BLAST_AIRLOCK("blast_airlock", LockMode.KEYCARD_ONLY, true, true);

        public static final Codec<Variant> CODEC = StringRepresentable.fromEnum(Variant::values);
        private final String serializedName;
        private final LockMode defaultMode;
        private final boolean requiresDevice;
        private final boolean heavy;

        Variant(String serializedName, LockMode defaultMode, boolean requiresDevice, boolean heavy) {
            this.serializedName = serializedName;
            this.defaultMode = defaultMode;
            this.requiresDevice = requiresDevice;
            this.heavy = heavy;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public static final MapCodec<SecurityDoorBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Variant.CODEC.fieldOf("variant").forGetter(d -> d.variant),
            propertiesCodec()
    ).apply(i, SecurityDoorBlock::new));

    private static final VoxelShape SOUTH_THICK = Block.box(0, 0, 0, 16, 16, 4);
    private static final VoxelShape NORTH_THICK = Block.box(0, 0, 12, 16, 16, 16);
    private static final VoxelShape EAST_THICK = Block.box(0, 0, 0, 4, 16, 16);
    private static final VoxelShape WEST_THICK = Block.box(12, 0, 0, 16, 16, 16);

    private final Variant variant;

    public SecurityDoorBlock(Variant variant, Properties properties) {
        super(BlockSetType.IRON, properties);
        this.variant = variant;
    }

    @Override
    public MapCodec<? extends DoorBlock> codec() {
        return CODEC;
    }

    public LockMode defaultLockMode() {
        return variant.defaultMode;
    }

    /** Opened only from a reader or an exit button, whatever its lock. */
    boolean needsDevice() {
        return variant.requiresDevice;
    }

    /** Thick, and loud. */
    boolean isHeavy() {
        return variant.heavy;
    }

    public static BlockPos lowerPos(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (!variant.heavy) {
            return super.getShape(state, level, pos, context);
        }
        Direction facing = state.getValue(FACING);
        boolean closed = !state.getValue(OPEN);
        boolean rightHinge = state.getValue(HINGE) == DoorHingeSide.RIGHT;
        return switch (facing) {
            case SOUTH -> closed ? SOUTH_THICK : (rightHinge ? EAST_THICK : WEST_THICK);
            case WEST -> closed ? WEST_THICK : (rightHinge ? SOUTH_THICK : NORTH_THICK);
            case NORTH -> closed ? NORTH_THICK : (rightHinge ? WEST_THICK : EAST_THICK);
            case EAST -> closed ? EAST_THICK : (rightHinge ? NORTH_THICK : SOUTH_THICK);
            default -> SOUTH_THICK;
        };
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SecurityLockBlockEntity(pos, state);
    }

    /** Redstone does nothing. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean isMoving) {}

    /** It does not go with the block under it. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return true;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        SecurityGate.use(level, pos, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Its time is up. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        SecurityGate gate = SecurityGate.at(level, pos);
        if (gate != null) gate.close();
    }
}
