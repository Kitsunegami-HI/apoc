package dev.apoc.ark.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.ark.cabin.Cabins;
import dev.apoc.ark.protect.BlockProtection;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The item places its anchor. A shared secondary block stores the exact piece and model cell in its state. */
public class HomeBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private static final ThreadLocal<Boolean> EDITING = ThreadLocal.withInitial(() -> false);
    private static final MapCodec<HomeBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.xmap(s -> Furniture.valueOf(s.toUpperCase(Locale.ROOT)), Furniture::id)
                    .fieldOf("piece").forGetter(b -> b.type), propertiesCodec()
    ).apply(i, (kind, props) -> kind.storage() ? new Storage(kind, props) : new HomeBlock(kind, props)));
    private final Furniture type;

    HomeBlock(Furniture type, Properties props) {
        super(props);
        this.type = type;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(ACTIVE, type != null && type.litByDefault()));
    }

    @Override protected MapCodec<? extends HomeBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
    }

    static final class Storage extends HomeBlock implements EntityBlock {
        Storage(Furniture type, Properties props) { super(type, props); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Drawer(pos, state); }
    }

    static final class Part extends HomeBlock {
        static final IntegerProperty CELL = IntegerProperty.create("cell", 0, 168);
        private static final MapCodec<Part> PART_CODEC = simpleCodec(Part::new);
        Part(Properties props) { super(null, props); }
        @Override protected MapCodec<Part> codec() { return PART_CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(CELL);
        }
    }

    public static Furniture kind(BlockState state) {
        if (!(state.getBlock() instanceof HomeBlock b)) return null;
        return b.type != null ? b.type : Furniture.byIndex(state.getValue(Part.CELL));
    }

    private static int cell(BlockState s, Furniture type) {
        return s.hasProperty(Part.CELL) ? s.getValue(Part.CELL) - type.first : type.pivot();
    }

    public static BlockPos root(BlockPos p, BlockState s) {
        Furniture f = kind(s);
        return p.subtract(f.offset(s.getValue(FACING), cell(s, f)));
    }

    static int light(Furniture type, BlockState s) {
        if (type == null) type = Furniture.byIndex(s.getValue(Part.CELL));
        boolean on = s.getValue(ACTIVE);
        int i = cell(s, type);
        return switch (type) {
            case BERTH -> i == 0 || i == 2 ? 5 : i == 11 && !on ? 12 : 0;
            case TILE_STOVE -> on && i < 2 ? 14 : 0;
            case PENDANT, WALL_SCONCE, READING_LAMP, FLOOR_LIGHT, ORRERY -> on && type.row(i) == type.height - 1 ? 14 : 0;
            case WRITING_DESK -> on && i == 3 ? 13 : 0;
            case VALVE_RADIO -> on && i == 3 ? 8 : 0;
            case CLOUD_WINDOW -> i == 4 ? (on ? 5 : 11) : 0;
            case BOOK_WALL, PANTRY -> i == 4 ? 10 : 0;
            default -> 0;
        };
    }

    public static boolean seat(BlockState state) {
        var type = kind(state);
        if (type == null || type.row(cell(state, type)) != 0) return false;
        return switch (type) {
            case DESK_STOOL, SETTEE, WING_CHAIR, OTTOMAN, WINDOW_SEAT, FLOOR_CHAIR -> true;
            default -> false;
        };
    }

    public static double seatHeight(BlockState state) {
        if (kind(state) == Furniture.FLOOR_CHAIR) return .25;
        return .56;
    }

    private static boolean fits(Level level, Player player, Furniture type, BlockPos anchor, Direction face, @Nullable Direction was) {
        for (int i = 0; i < type.size(); i++) {
            var p = anchor.offset(type.offset(face, i));
            if (level.isOutsideBuildHeight(p) || !level.getWorldBorder().isWithinBounds(p) || !level.hasChunkAt(p)) return false;
            if (!level.isClientSide && BlockProtection.refusesUseAt(player, level, p)) return false;
            var existing = level.getBlockState(p);
            boolean own = was != null && kind(existing) == type && existing.getValue(FACING) == was && root(p, existing).equals(anchor);
            if (!own && (!existing.isAir() || level.getBlockEntity(p) != null)) return false;
            if (!level.getEntities((net.minecraft.world.entity.Entity)null, new AABB(p), e -> !(e instanceof ItemEntity) && !e.isSpectator()).isEmpty()) return false;
        }
        return true;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getHorizontalDirection().getOpposite();
        Player who = ctx.getPlayer();
        // A block-state override would turn the footprint after its space and permissions were checked.
        if (ctx.getItemInHand().has(net.minecraft.core.component.DataComponents.BLOCK_STATE)) return null;
        return type != null && who != null && fits(ctx.getLevel(), who, type, ctx.getClickedPos(), face, null)
                ? defaultBlockState().setValue(FACING, face) : null;
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack item) {
        if (type == null) return;
        Direction front = state.getValue(FACING);
        for (int i = 0; i < type.size(); i++) if (i != type.pivot()) {
            level.setBlock(pos.offset(type.offset(front, i)), type.state(front, i, state.getValue(ACTIVE)), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }
    }

    @Override public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
        return kind(state).block().asItem().getDefaultInstance();
    }

    @Override protected List<ItemStack> getDrops(BlockState s, LootParams.Builder params) {
        return List.of(kind(s).block().asItem().getDefaultInstance());
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (next.is(this)) return;
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Drawer drawer) Containers.dropContents(level, pos, drawer);
        super.onRemove(state, level, pos, next, moving);
        if (EDITING.get() || level.isClientSide || level.restoringBlockSnapshots) return;
        var f = kind(state);
        var anchor = root(pos, state);
        var face = state.getValue(FACING);
        EDITING.set(true);
        try {
            for (int i = 0; i < f.size(); i++) {
                BlockPos p = anchor.offset(f.offset(face, i));
                if (!p.equals(pos) && level.getBlockState(p) == f.state(face, i, state.getValue(ACTIVE))) level.removeBlock(p, false);
            }
        } finally {
            EDITING.remove();
        }
    }

    /** Changing facing never moves or replaces the inventory anchor. */
    private static boolean change(ServerPlayer player, Furniture f, BlockPos anchor, BlockState s, boolean rotate) {
        var level = player.serverLevel();
        Direction old = s.getValue(FACING), face = rotate ? old.getClockWise() : old;
        boolean on = s.getValue(ACTIVE);
        if (rotate && !fits(level, player, f, anchor, face, old)) return false;
        for (int i = 0; i < f.size(); i++) {
            var p = anchor.offset(f.offset(old, i));
            if (level.getBlockState(p) != f.state(old, i, on) || BlockProtection.refusesUseAt(player, level, p)) return false;
            if (rotate && !level.getEntitiesOfClass(LivingEntity.class, new AABB(p)).isEmpty()) return false;
        }
        EDITING.set(true);
        try {
            if (rotate) for (int i = 0; i < f.size(); i++) if (i != f.pivot())
                level.removeBlock(anchor.offset(f.offset(old, i)), false);
            for (int i = 0; i < f.size(); i++)
                level.setBlock(anchor.offset(f.offset(face, i)), f.state(face, i, rotate ? on : !on), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        } finally {
            EDITING.remove();
        }
        level.playSound(null, anchor, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, .45f, rotate ? .8f : 1.2f);
        return true;
    }

    @Override public boolean isBed(BlockState s, BlockGetter level, BlockPos pos, LivingEntity sleeper) {
        return kind(s) == Furniture.BERTH && cell(s, Furniture.BERTH) == 2;
    }

    @Override public Direction getBedDirection(BlockState s, LevelReader level, BlockPos pos) {
        return s.getValue(FACING).getClockWise();
    }

    @Override public void setBedOccupied(BlockState s, Level level, BlockPos pos, LivingEntity sleeper, boolean occupied) {
        // The sleeping player's actual position is authoritative, including after a disconnect.
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        var f = kind(state);
        var anchor = root(pos, state);
        if (!level.getBlockState(anchor).is(f.block()) || !player.isAlive() || player.isSpectator()
                || !PlayerActionEvent.allowed(sp, ApocArk.id("use_furniture"))) return InteractionResult.FAIL;
        if (player.isShiftKeyDown()) {
            if (!change(sp, f, anchor, state, true)) sp.displayClientMessage(Component.translatable("apoc_ark.home.blocked"), true);
            return InteractionResult.CONSUME;
        }
        boolean owner = !Cabins.inCabins(level) || Cabins.plotAt(level, pos).map(c -> c.owner().equals(sp.getUUID())).orElse(false);
        int i = cell(state, f);
        double y = hit.getLocation().y - anchor.getY();
        Direction front = state.getValue(FACING);
        if (owner && f == Furniture.SETTEE && player.getMainHandItem().is(Items.SHEARS)) {
            change(sp, f, anchor, state, false);
        } else if (f.storage() && (f != Furniture.WINDOW_SEAT && f != Furniture.BERTH || y < .34)) {
            if (owner && level.getBlockEntity(anchor) instanceof Drawer drawer) sp.openMenu(drawer);
        } else if (seat(f.state(front, i % (f.width * f.depth), false))) {
            WatchSeat.sit(sp, pos.below(f.row(i)));
        } else if (!owner) {
            return InteractionResult.FAIL;
        } else if (f == Furniture.BERTH && y < 1 && !state.getValue(ACTIVE)) {
            var pillow = anchor.offset(f.offset(front, 2));
            if (level.players().stream().anyMatch(p -> p.getSleepingPos().filter(pillow::equals).isPresent())) {
                sp.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
            } else if (level.dimensionType().bedWorks()) {
                sp.startSleepInBed(pillow).ifLeft(problem -> {
                    if (problem.getMessage() != null) sp.displayClientMessage(problem.getMessage(), true);
                });
            }
        } else if (f == Furniture.WRITING_DESK && y < 1) {
            var access = ContainerLevelAccess.create(level, anchor);
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new CraftingMenu(id, inv, access) {
                @Override public boolean stillValid(Player user) {
                    return user.level() == level && level.getBlockState(anchor).is(f.block())
                            && anchor.getCenter().closerThan(user.position(), 8);
                }
            }, f.block().getName()));
        } else {
            switch (f) {
                case BERTH, WRITING_DESK, TILE_STOVE, VALVE_RADIO, READING_LAMP, FLOOR_LIGHT, ORRERY,
                        TEA_TABLE, CLOUD_WINDOW, PENDANT, WALL_SCONCE -> change(sp, f, anchor, state, false);
                default -> { return InteractionResult.PASS; }
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
        if (!s.getValue(ACTIVE)) return;
        if (type == Furniture.VALVE_RADIO)
            level.playLocalSound(pos, SoundEvents.WEATHER_RAIN, SoundSource.BLOCKS, .14f, 1, false);
        if (type == Furniture.TILE_STOVE && r.nextInt(3) == 0)
            level.playLocalSound(pos, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, .35f, .88f, false);
    }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        var f = kind(s);
        int i = cell(s, f), y = f.row(i);
        Direction front = s.getValue(FACING);
        return switch (f) {
            case BERTH -> {
                if (y == 0) yield box(0, 0, 0, 16, 9, 16);
                if (y == 2) yield box(0, 10, 0, 16, 16, 16);
                if (f.back(i) > 0) yield CabinLiftBlock.wall(front, 3, 0, 16, 0);
                if (s.getValue(ACTIVE)) yield CabinLiftBlock.wall(front.getOpposite(), 2, 0, 16, 0);
                if (f.col(i) == 1) yield Shapes.empty();
                yield CabinLiftBlock.wall(f.col(i) == 0 ? front.getClockWise() : front.getCounterClockWise(), 4, 0, 16, 0);
            }
            case PENDANT -> box(2, 1, 2, 14, 16, 14);
            case WALL_SCONCE -> CabinLiftBlock.wall(front, 8, 0, 16, 4);
            case CLOUD_WINDOW, STAR_CHART, IVY, SHOJI -> CabinLiftBlock.wall(front, 3, 0, 16, 0);
            case SETTEE, WINDOW_SEAT -> Shapes.or(box(0, 0, 0, 16, 9, 16), CabinLiftBlock.wall(front, 3, 0, 16, 0));
            case WING_CHAIR -> y == 0 ? box(0, 0, 0, 16, 9, 16) : CabinLiftBlock.wall(front, 5, 0, 9, 0);
            case FLOOR_CHAIR -> Shapes.or(box(1, 0, 1, 15, 4, 15), CabinLiftBlock.wall(front, 3, 0, 12, 1));
            case PLUSH_FOX, TEA_SET -> box(2, 0, 2, 14, 9, 14);
            case DESK_STOOL, OTTOMAN -> box(1, 0, 1, 15, 9, 15);
            case TEA_TABLE -> box(0, 0, 0, 16, 9, 16);
            case WOVEN_RUG -> box(0, 0, 0, 16, 1, 16);
            case READING_LAMP, FLOWER_VASE, FLOOR_LIGHT, TELESCOPE, ORRERY -> box(3, 0, 3, 13, 15, 13);
            case WRITING_DESK -> y == 0 ? box(0, 0, 0, 16, 14, 16) : CabinLiftBlock.wall(front, 6, 0, 16, 0);
            case VALVE_RADIO -> y == 0 ? Shapes.block() : box(1, 0, 3, 15, 11, 15);
            case OLIVE_TREE -> y == 0 || y >= 3 || f.col(i) == 1 && f.back(i) == 1 ? Shapes.block() : Shapes.empty();
            default -> Shapes.block();
        };
    }
}
