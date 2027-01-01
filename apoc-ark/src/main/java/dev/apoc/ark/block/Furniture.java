package dev.apoc.ark.block;

import dev.apoc.ark.ApocArk;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** One purchasable/craftable item per piece. Cell numbers are persisted, never renumber an existing range. */
public enum Furniture {
    BERTH(0, 3, 3, 2),
    WINDOW_SEAT(18, 3, 1, 1),
    WRITING_DESK(21, 2, 2, 1),
    COAT_LOCKER(25, 1, 2, 1),
    TILE_STOVE(27, 2, 3, 1),
    SETTEE(33, 2, 1, 1),
    WING_CHAIR(35, 1, 2, 1),
    OTTOMAN(37, 1, 1, 1),
    TEA_TABLE(38, 2, 1, 2),
    FLOOR_CHAIR(42, 1, 1, 1),
    VALVE_RADIO(43, 2, 2, 1),
    ORRERY(47, 1, 2, 1),
    PLUSH_FOX(49, 1, 1, 1),
    BOOK_WALL(50, 2, 3, 1),
    SIDEBOARD(56, 2, 1, 1),
    CITRUS(58, 2, 3, 2),
    CLOUD_WINDOW(70, 3, 3, 1),
    SHOJI(79, 2, 2, 1),
    READING_LAMP(83, 1, 1, 1),
    DESK_STOOL(84, 1, 1, 1),
    IVY(85, 2, 1, 1),
    TEA_SET(87, 1, 1, 1),
    PANTRY(88, 3, 3, 1),
    OLIVE_TREE(97, 3, 5, 3),
    STAR_CHART(142, 3, 2, 1),
    WOVEN_RUG(148, 3, 1, 3),
    FLOOR_LIGHT(157, 1, 2, 1),
    TELESCOPE(159, 1, 2, 1),
    BREAKFAST(161, 2, 1, 1),
    FLOWER_VASE(163, 1, 1, 1),
    PENDANT(164, 1, 1, 1),
    WALL_SCONCE(165, 1, 2, 1),
    CREST_PANEL(167, 1, 1, 1),
    TATAMI(168, 1, 1, 1);

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocArk.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocArk.MODID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocArk.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ApocArk.MODID);
    static final DeferredBlock<HomeBlock> PART = BLOCKS.register("furniture_part", () -> new HomeBlock.Part(properties(null)));
    private static final Furniture[] INDEX = new Furniture[169];
    private DeferredBlock<HomeBlock> block;
    static {
        for (Furniture type : values()) {
            for (int i = 0; i < type.size(); i++) INDEX[type.first + i] = type;
            type.block = BLOCKS.register(type.id(), () -> type.storage()
                    ? new HomeBlock.Storage(type, properties(type)) : new HomeBlock(type, properties(type)));
            ITEMS.register(type.id(), () -> new HomeItem(type));
        }
        TABS.register("cabin_furniture", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.apoc_ark.cabin_furniture"))
                .icon(() -> PLUSH_FOX.block().asItem().getDefaultInstance())
                .displayItems((p, out) -> { for (Furniture piece : values()) out.accept(piece.block()); }).build());
    }
    static final Supplier<BlockEntityType<Drawer>> DRAWER = ENTITIES.register("cabin_drawer",
            () -> BlockEntityType.Builder.of(Drawer::new, BERTH.block(), COAT_LOCKER.block(), SIDEBOARD.block(),
                    PANTRY.block(), WINDOW_SEAT.block()).build(null));

    private static BlockBehaviour.Properties properties(Furniture type) {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).strength(.85f, 6f)
                .noOcclusion().pushReaction(PushReaction.BLOCK).noLootTable().lightLevel(state -> HomeBlock.light(type, state))
                .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false).isValidSpawn((s, l, p, t) -> false);
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        TABS.register(bus);
    }

    public final int first, width, height, depth;

    Furniture(int first, int width, int height, int depth) {
        this.first = first;
        this.width = width;
        this.height = height;
        this.depth = depth;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
    public HomeBlock block() { return block.get(); }
    public int size() { return width * height * depth; }
    public int pivot() { return (depth - 1) * width + width / 2; }
    public int row(int cell) { return cell / (width * depth); }
    public int back(int cell) { return cell / width % depth; }
    public int col(int cell) { return cell % width; }

    static Furniture byIndex(int index) { return INDEX[index]; }

    public boolean storage() {
        return this == BERTH || this == COAT_LOCKER || this == SIDEBOARD || this == PANTRY || this == WINDOW_SEAT;
    }

    public boolean litByDefault() {
        return this == PENDANT || this == WALL_SCONCE || this == READING_LAMP || this == FLOOR_LIGHT || this == TILE_STOVE || this == ORRERY || this == WRITING_DESK;
    }

    public BlockPos offset(Direction front, int cell) {
        return BlockPos.ZERO.relative(front.getClockWise(), col(cell) - width / 2)
                .relative(front, depth - 1 - back(cell)).above(row(cell));
    }

    public BlockState state(Direction facing, int cell, boolean active) {
        BlockState s = cell == pivot() ? block().defaultBlockState()
                : PART.get().defaultBlockState().setValue(HomeBlock.Part.CELL, first + cell);
        return s.setValue(HomeBlock.FACING, facing).setValue(HomeBlock.ACTIVE, active);
    }

    /** Manual placement and all five templates use exactly this footprint and these states. */
    public void add(Map<BlockPos, BlockState> plan, BlockPos anchor, Direction front, boolean active) {
        for (int i = 0; i < size(); i++) {
            if (plan.put(anchor.offset(offset(front, i)), state(front, i, active)) != null)
                throw new IllegalArgumentException("Overlapping furniture: " + id());
        }
    }
}
