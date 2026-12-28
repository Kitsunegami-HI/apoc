package dev.apoc.instance;

import com.mojang.serialization.MapCodec;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * An instance's deploy points ({@link InstanceKind.DeployPoint}): a post stands at each of those markers. Whoever uses it
 * switches it on, for the whole squad, and from then on one can choose at the way in to come down there instead of at the
 * gate. Which are on goes with the instance ({@link Instance#active}). The post is put there as the building is read
 * ({@code Drawing}), so whoever builds it only marks the place; nothing breaks it.
 */
public final class DeployPoints {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, ApocInstance.MODID);
    public static final Supplier<Block> BLOCK = BLOCKS.register("deploy_point", () -> new Post(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE)
            .strength(-1, 3_600_000).sound(SoundType.METAL).noLootTable().noOcclusion().pushReaction(PushReaction.BLOCK).lightLevel(state -> state.getValue(LIT) ? 9 : 0)));

    private DeployPoints() {}

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }

    /** {@code player} uses the post at {@code pos}. */
    private static void use(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        Instances instances = Instances.of(player.server);
        Instance instance = instances.at(level, pos).orElse(null);
        Optional<InstanceKind.DeployPoint> point = instance == null ? Optional.empty() : instance.deployPoint(pos);
        if (point.isEmpty() || !instance.activate(point.get().at())) {
            player.displayClientMessage(Component.translatable("apoc_instance.deploy_point." + (point.isEmpty() ? "nothing" : "already")), true);
            return;
        }
        level.setBlock(pos, state.setValue(LIT, true), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1, 1.4F);
        instances.tell(instance, Component.translatable("apoc_instance.deploy_point.on", player.getDisplayName(), point.get().name(), instance.name()));
    }

    static final class Post extends HorizontalDirectionalBlock {
        private static final MapCodec<Post> CODEC = simpleCodec(Post::new);
        private static final VoxelShape SHAPE = Shapes.or(box(3, 0, 3, 13, 2, 13), box(4, 2, 4, 12, 7, 12), box(5, 7, 5, 11, 16, 11));

        Post(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
        }

        @Override
        protected MapCodec<Post> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, LIT);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer one) use(one, one.serverLevel(), pos, state);
            return InteractionResult.sidedSuccess(level.isClientSide());
        }
    }
}
