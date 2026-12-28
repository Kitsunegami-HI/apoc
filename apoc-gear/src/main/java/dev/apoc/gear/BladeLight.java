package dev.apoc.gear;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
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
import org.jetbrains.annotations.Nullable;

/** The relic light approach: the block supplies vanilla illumination, apoc-fx colours the surfaces it reaches. */
@EventBusSubscriber(modid = ApocGear.MODID)
public final class BladeLight extends Block {
    public enum Hue implements StringRepresentable {
        WHITE(0xADE6FF, 10), BLUE(0x368FFF, 10), GREEN(0x42FF83, 10), RED(0xFF353B, 10),
        GOLD(0xFFBF32, 10), PURPLE(0xAE57FF, 10),
        AMBER(0xFF7427, 7), CRIMSON(0xFF2038, 7), CYAN(0x22E5FF, 7), LIME(0x94FF31, 7);

        public final int rgb;
        public final int reach;

        Hue(int rgb, int reach) {
            this.rgb = rgb;
            this.reach = reach;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Hue> HUE = EnumProperty.create("hue", Hue.class);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocGear.MODID);
    public static final DeferredBlock<BladeLight> LIGHT = BLOCKS.registerBlock("blade_light", BladeLight::new,
            BlockBehaviour.Properties.of().replaceable().noCollission().noOcclusion().noLootTable()
                    .strength(-1, 3600000).sound(SoundType.EMPTY).pushReaction(PushReaction.DESTROY)
                    .lightLevel(state -> state.getValue(HUE).reach));
    private static final int UPDATE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Set<UUID> BURNING = new HashSet<>();
    private static final Set<GlobalPos> LIT = new HashSet<>();

    private BladeLight(Properties properties) {
        super(properties);
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }

    public static @Nullable Hue colour(ItemStack stack) {
        if (stack.is(Weapons.FLUORESCENT_TUBE.get())) {
            return switch (Pattern.of(stack)) {
                case "blue" -> Hue.BLUE;
                case "green" -> Hue.GREEN;
                case "red" -> Hue.RED;
                case "gold" -> Hue.GOLD;
                case "purple" -> Hue.PURPLE;
                case null, default -> Hue.WHITE;
            };
        }
        if (stack.is(Weapons.THERMAL_KATANA.get())) {
            return switch (Pattern.of(stack)) {
                case "murasama" -> Hue.CRIMSON;
                case "cyber_cyan" -> Hue.CYAN;
                case "overdrive" -> Hue.LIME;
                case null, default -> Hue.AMBER;
            };
        }
        return null;
    }

    static void sparks(ServerLevel level, LivingEntity target, LivingEntity attacker, ItemStack stack) {
        Hue hue = colour(stack);
        if (hue == null) return;
        var box = target.getBoundingBox();
        Vec3 centre = box.getCenter(), eye = attacker.getEyePosition();
        Vec3 at = box.inflate(.06).clip(eye, centre).orElse(centre);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 15, .13, .17, .13, .24);
        level.sendParticles(ParticleTypes.FIREWORK, at.x, at.y, at.z, 7, .09, .10, .09, .18);
        level.sendParticles(new DustParticleOptions(Vec3.fromRGB24(hue.rgb).toVector3f(), .85f),
                at.x, at.y, at.z, 9, .23, .2, .23, .03);
    }

    @SubscribeEvent
    static void follow(ServerTickEvent.Post event) {
        var server = event.getServer();
        boolean step = server.getTickCount() % 4 == 0;
        Map<GlobalPos, Hue> wanted = step ? new HashMap<>() : Map.of();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            // Read both hands together. Wear, pattern changes and swapping hands are not a new ignition.
            Hue a = colour(player.getMainHandItem()), b = colour(player.getOffhandItem());
            Hue hue = a == null || b != null && b.reach > a.reach ? b : a;
            boolean visible = player.isAlive() && !player.isSpectator() && !player.isRemoved();
            boolean on = visible && (player.getMainHandItem().is(Weapons.FLUORESCENT_TUBE.get())
                    || player.getOffhandItem().is(Weapons.FLUORESCENT_TUBE.get()));
            boolean changed = on ? BURNING.add(player.getUUID()) : BURNING.remove(player.getUUID());
            ServerLevel level = player.serverLevel();
            if (changed && visible) {
                level.playSound(null, player.getX(), player.getY() + 1, player.getZ(),
                        (on ? Weapons.TUBE_IGNITE : Weapons.TUBE_OUT).get(), SoundSource.PLAYERS, .68f, 1);
            }
            if (step && visible && hue != null) {
                BlockPos pos = room(level, player.blockPosition());
                if (pos != null) wanted.merge(GlobalPos.of(level.dimension(), pos), hue, (x, y) -> x.reach >= y.reach ? x : y);
            }
        }
        if (!step) return;
        BURNING.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (GlobalPos old : LIT) {
            if (wanted.containsKey(old)) continue;
            ServerLevel level = server.getLevel(old.dimension());
            if (level != null && level.isLoaded(old.pos())) removeLight(level, old.pos());
        }
        LIT.clear();
        wanted.forEach((at, hue) -> {
            ServerLevel level = server.getLevel(at.dimension());
            if (level == null) return;
            BlockState before = level.getBlockState(at.pos());
            if (!before.isAir() && !before.is(LIGHT)) return;
            BlockState light = LIGHT.get().defaultBlockState().setValue(HUE, hue);
            if (before == light || level.setBlock(at.pos(), light, UPDATE)) LIT.add(at);
        });
    }

    private static @Nullable BlockPos room(ServerLevel level, BlockPos feet) {
        for (BlockPos p : new BlockPos[] {feet.above(), feet}) {
            if (level.isOutsideBuildHeight(p) || !level.isLoaded(p)) continue;
            BlockState state = level.getBlockState(p);
            if (state.isAir() || state.is(LIGHT)) return p;
        }
        return null;
    }

    private static void removeLight(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).is(LIGHT)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), UPDATE);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        LIT.clear();
        BURNING.clear();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HUE);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        if (!level.isClientSide) level.scheduleTick(pos, this, 20);
    }

    /** A light left behind across an unload or a restart expires without touching anything put in its place. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (LIT.contains(GlobalPos.of(level.dimension(), pos))) level.scheduleTick(pos, this, 20);
        else removeLight(level, pos);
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
