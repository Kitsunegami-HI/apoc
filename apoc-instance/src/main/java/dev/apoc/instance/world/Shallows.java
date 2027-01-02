package dev.apoc.instance.world;

import dev.apoc.instance.ApocInstance;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.DeferredSoundType;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Water over the ankles, for as far as one sees, that one runs through. To whatever draws it, a shader pack too, it is the
 * game's own water; to whatever moves in it there is none, and one walks on its {@link Ground bed}.
 * <p>
 * The two go by different heights of a fluid: it is drawn by {@link Fluid#getOwnHeight}, and something is in it by
 * {@link Fluid#getHeight}, which for this is none. Shader packs know water by the block a fluid is written as, which is
 * water's. The bed is a little lower than a block and the water fills it up to the top, so that whatever stands on the
 * block stands in the water, be it a rail, a pole or a house, and need not hold water itself. By just two sixteenths, as
 * mud is: from any lower a mob's path does not go up a whole block.
 */
public final class Shallows {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, ApocInstance.MODID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, ApocInstance.MODID);
    private static final DeferredRegister<FluidType> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, ApocInstance.MODID);

    private static final DeferredRegister<SoundEvent> HEARD = DeferredRegister.create(Registries.SOUND_EVENT, ApocInstance.MODID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, ApocInstance.MODID);

    public static final Supplier<SoundEvent> STEP = HEARD.register("shallows.step", () -> SoundEvent.createVariableRangeEvent(ApocInstance.id("shallows.step")));
    /** A ring that goes out on the water. */
    public static final Supplier<SimpleParticleType> RING = PARTICLES.register("ring", () -> new SimpleParticleType(false));
    private static final SoundType SOUNDS = new DeferredSoundType(1, 1, STEP, STEP, STEP, STEP, STEP);
    public static final Supplier<FluidType> TYPE = TYPES.register("shallows", () -> new FluidType(FluidType.Properties.create().descriptionId("block.minecraft.water")
            .canSwim(false).canDrown(false).canPushEntity(false).canConvertToSource(false).motionScale(0)
            // Nobody is to keep out of it, or think they swim.
            .pathType(null).adjacentPathType(null)));
    public static final Supplier<Fluid> FLUID = FLUIDS.register("shallows", Water::new);
    public static final Supplier<Block> BLOCK = BLOCKS.register("shallows", () -> new Bed(BlockBehaviour.Properties.of().mapColor(MapColor.WATER)
            .strength(-1, 3_600_000).noLootTable().sound(SOUNDS).isValidSpawn((state, level, pos, type) -> true)));

    private Shallows() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        FLUIDS.register(modBus);
        BLOCKS.register(modBus);
        HEARD.register(modBus);
        PARTICLES.register(modBus);
    }

    /** Whether {@code one} walks in them, not over them on something that stands there. */
    public static boolean under(Entity one) {
        return one.onGround() && !one.isPassenger() && one.level().getBlockState(BlockPos.containing(one.getX(), one.getY() - 0.01, one.getZ())).is(BLOCK.get());
    }

    /** What lies under it. */
    public enum Ground implements StringRepresentable {
        SAND("sand"), SILT("silt"), PAVED("paved");

        private final String name;

        Ground(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    static final class Bed extends Block {
        static final EnumProperty<Ground> GROUND = EnumProperty.create("ground", Ground.class);
        private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 14, 16);

        Bed(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(GROUND, Ground.SAND));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(GROUND);
        }

        @Override
        protected FluidState getFluidState(BlockState state) {
            return FLUID.get().defaultFluidState();
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        /** Whatever stands on a block stands on this. */
        @Override
        protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
            return Shapes.block();
        }

        @Override
        protected boolean useShapeForLightOcclusion(BlockState state) {
            return true;
        }

        @Override
        protected boolean isPathfindable(BlockState state, PathComputationType type) {
            return false;
        }

        /** No dust where somebody runs or comes down: {@link dev.apoc.instance.client.Ripples}. */
        @Override
        public boolean addRunningEffects(BlockState state, Level level, BlockPos pos, Entity entity) {
            return true;
        }

        @Override
        public boolean addLandingEffects(BlockState state, ServerLevel level, BlockPos pos, BlockState same, LivingEntity entity, int many) {
            return true;
        }

        /** Broken in creative mode it is gone: not water, as for a block that holds some. */
        @Override
        public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean harvests, FluidState fluid) {
            playerWillDestroy(level, pos, state, player);
            return level.setBlock(pos, Blocks.AIR.defaultBlockState(), level.isClientSide ? 11 : 3);
        }
    }

    private static final class Water extends Fluid {
        @Override
        public FluidType getFluidType() {
            return TYPE.get();
        }

        /** What a shader pack tells it by. */
        @Override
        protected BlockState createLegacyBlock(FluidState state) {
            return Blocks.WATER.defaultBlockState();
        }

        /** How high it is drawn. */
        @Override
        public float getOwnHeight(FluidState state) {
            return 1;
        }

        /** How far up something is in it: nowhere. */
        @Override
        public float getHeight(FluidState state, BlockGetter level, BlockPos pos) {
            return 0;
        }

        @Override
        public Item getBucket() {
            return Items.AIR;
        }

        @Override
        protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid by, Direction from) {
            return false;
        }

        @Override
        protected Vec3 getFlow(BlockGetter level, BlockPos pos, FluidState state) {
            return Vec3.ZERO;
        }

        @Override
        public int getTickDelay(LevelReader level) {
            return 5;
        }

        @Override
        protected float getExplosionResistance() {
            return 100;
        }

        @Override
        public boolean isSource(FluidState state) {
            return true;
        }

        @Override
        public int getAmount(FluidState state) {
            return 8;
        }

        @Override
        public VoxelShape getShape(FluidState state, BlockGetter level, BlockPos pos) {
            return Shapes.empty();
        }
    }
}
