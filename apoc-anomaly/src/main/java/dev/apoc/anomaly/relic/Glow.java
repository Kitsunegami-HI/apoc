package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Lights up what is round a relic, for everyone: a block of light nobody can see or touch, in the air where the relic is,
 * that goes where it goes. It takes the place of nothing but air, and one that is left behind (the server gone down, the
 * chunk unloaded) goes out by itself within a second of being there again.
 *
 * @param level how brightly, 1–15
 * @param tint  what colour
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public record Glow(int level, Tint tint) implements RelicEffect {
    /** The colours it may be of. */
    public enum Tint implements StringRepresentable {
        WHITE("white", 0xFFFFFF), GREEN("green", 0x6CFFA8), BLUE("blue", 0x6CB4FF), VIOLET("violet", 0xB07CFF), GOLD("gold", 0xFFD27A), RED("red", 0xFF5A48);

        public static final Codec<Tint> CODEC = StringRepresentable.fromEnum(Tint::values);
        private final String name;
        public final int color;

        Tint(String name, int color) {
            this.name = name;
            this.color = color;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final MapCodec<Glow> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.intRange(1, 15).fieldOf("level").forGetter(Glow::level),
            Tint.CODEC.optionalFieldOf("tint", Tint.WHITE).forGetter(Glow::tint)
    ).apply(i, Glow::new));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocAnomaly.MODID);
    /** The light: no item, as nobody is to put one down. */
    public static final DeferredBlock<Light> LIGHT = BLOCKS.registerBlock("relic_light", Light::new, BlockBehaviour.Properties.of().replaceable().noCollission().noOcclusion().noLootTable()
            .strength(-1, 3_600_000).sound(SoundType.EMPTY).pushReaction(PushReaction.DESTROY).lightLevel(s -> s.getValue(Light.LEVEL)));
    /** How often it goes after its relic, and how soon one left behind goes out, in ticks. */
    private static final int FOLLOW = 4, OUT = 20;
    /** Neighbours need not know: nothing holds on to it, and it to nothing. */
    private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static Map<GlobalPos, BlockState> lit = new HashMap<>();

    @Override
    public MapCodec<Glow> codec() {
        return TYPE;
    }

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % FOLLOW == 0) follow(event.getServer().getAllLevels());
    }

    /** Puts the lights where their relics are now. Public for GameTests. */
    public static void follow(Iterable<ServerLevel> levels) {
        Map<GlobalPos, BlockState> now = new HashMap<>();
        for (ServerLevel level : levels) {
            Relics.working(level, Glow.class, (source, working) -> {
                Glow glow = (Glow) working.effect();
                BlockPos at = room(level, BlockPos.containing(source.pos()));
                if (at == null) return;
                BlockState light = LIGHT.get().defaultBlockState().setValue(Light.LEVEL, glow.level()).setValue(Light.TINT, glow.tint());
                // Of two in one place, the brighter.
                now.merge(GlobalPos.of(level.dimension(), at), light, (a, b) -> a.getValue(Light.LEVEL) >= b.getValue(Light.LEVEL) ? a : b);
            });
        }
        Map<GlobalPos, BlockState> before = lit;
        lit = now;
        for (ServerLevel level : levels) {
            now.forEach((at, light) -> {
                if (at.dimension() == level.dimension() && level.getBlockState(at.pos()) != light) level.setBlock(at.pos(), light, QUIETLY);
            });
            before.keySet().forEach(at -> {
                if (at.dimension() == level.dimension() && !now.containsKey(at) && level.isLoaded(at.pos())) out(level, at.pos());
            });
        }
    }

    /** Where there is air for it: where the relic is, or beside. */
    private static @Nullable BlockPos room(ServerLevel level, BlockPos at) {
        for (BlockPos p : new BlockPos[] {at, at.above(), at.north(), at.south(), at.east(), at.west(), at.below()}) {
            if (!level.isLoaded(p)) continue;
            BlockState there = level.getBlockState(p);
            if (there.isAir() || there.is(LIGHT)) return p;
        }
        return null;
    }

    private static void out(ServerLevel level, BlockPos at) {
        if (level.getBlockState(at).is(LIGHT)) level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIETLY);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        lit = new HashMap<>();
    }

    /** The light itself. It looks now and then whether it is still wanted. */
    public static final class Light extends Block {
        public static final IntegerProperty LEVEL = BlockStateProperties.LEVEL;
        public static final EnumProperty<Tint> TINT = EnumProperty.create("tint", Tint.class);

        Light(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(LEVEL, 10).setValue(TINT, Tint.WHITE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LEVEL, TINT);
        }

        @Override
        protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
            level.scheduleTick(pos, this, OUT);
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (lit.containsKey(GlobalPos.of(level.dimension(), pos))) level.scheduleTick(pos, this, OUT);
            else out(level, pos);
        }

        @Override
        protected RenderShape getRenderShape(BlockState state) {
            return RenderShape.INVISIBLE;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return Shapes.empty();
        }

        @Override
        protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
            return true;
        }

        @Override
        protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
            return 1;
        }
    }
}
