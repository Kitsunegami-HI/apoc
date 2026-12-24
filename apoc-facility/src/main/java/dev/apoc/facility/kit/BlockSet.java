package dev.apoc.facility.kit;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.commercial.DirectionalFullBlock;
import dev.apoc.facility.crossing.CrossingSignalBlock;
import dev.apoc.facility.military.PowerState;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A set of the kit's blocks: registers each with its item, in the order they are to stand in their creative mode tab. None
 * drops anything but the ground and what is left of trees, and nothing spawns on what is not a whole block of a building.
 */
public final class BlockSet {
    private final DeferredRegister.Blocks blocks = DeferredRegister.createBlocks(ApocFacility.MODID);
    private final DeferredRegister.Items items = DeferredRegister.createItems(ApocFacility.MODID);
    private final List<DeferredBlock<? extends Block>> all = new ArrayList<>();

    public void register(IEventBus modBus) {
        blocks.register(modBus);
        items.register(modBus);
    }

    public void acceptAll(CreativeModeTab.Output output) {
        all.forEach(block -> output.accept(block.get()));
    }

    public List<Block> all() {
        return all.stream().<Block>map(DeferredBlock::get).toList();
    }

    /** Those with a block entity other mods keep things on. */
    public Stream<Block> containers() {
        return all().stream().filter(block -> block instanceof EntityBlock && !(block instanceof CrossingSignalBlock));
    }

    public <T extends Block> DeferredBlock<T> add(String id, Supplier<T> block) {
        DeferredBlock<T> made = blocks.register(id, block);
        items.registerSimpleBlockItem(made);
        all.add(made);
        return made;
    }

    // --- Whole blocks ---

    public DeferredBlock<Block> cube(String id, Stuff stuff, MapColor color) {
        return add(id, () -> new Block(material(stuff, color)));
    }

    /** A whole block with a front. */
    public DeferredBlock<DirectionalFullBlock> face(String id, Stuff stuff, MapColor color) {
        return add(id, () -> new DirectionalFullBlock(material(stuff, color)));
    }

    public DeferredBlock<StairBlock> stairs(String id, Supplier<Block> of, Stuff stuff, MapColor color) {
        return add(id, () -> new StairBlock(of.get().defaultBlockState(), material(stuff, color)));
    }

    public DeferredBlock<SlabBlock> slab(String id, Stuff stuff, MapColor color) {
        return add(id, () -> new SlabBlock(material(stuff, color)));
    }

    // --- Things of one cell ---

    public DeferredBlock<PropBlock> prop(String id, Stuff stuff, MapColor color) {
        return prop(id, stuff, color, null);
    }

    public DeferredBlock<PropBlock> prop(String id, Stuff stuff, MapColor color, @Nullable Look<?> look) {
        return prop(id, stuff, color, look, false);
    }

    /** {@code yields}: it is good for something, and has a loot table that says what for. */
    public DeferredBlock<PropBlock> prop(String id, Stuff stuff, MapColor color, @Nullable Look<?> look, boolean yields) {
        return add(id, () -> new PropBlock(id, false, look, yields ? yielding(stuff, color) : thing(stuff, color)));
    }

    /** One that is put on a wall. */
    public DeferredBlock<PropBlock> panel(String id, Stuff stuff, MapColor color) {
        return add(id, () -> new PropBlock(id, true, null, thing(stuff, color)));
    }

    /** One that is walked through: wires, a curtain. */
    public DeferredBlock<PropBlock> loose(String id, boolean onWall, Stuff stuff, MapColor color) {
        return loose(id, onWall, stuff, color, null);
    }

    public DeferredBlock<PropBlock> loose(String id, boolean onWall, Stuff stuff, MapColor color, @Nullable Look<?> look) {
        return add(id, () -> new PropBlock(id, onWall, look, thing(stuff, color).noCollission()));
    }

    public DeferredBlock<ContainerBlock> container(String id, boolean onWall, Stuff stuff, MapColor color, @Nullable Look<?> look) {
        return add(id, () -> new ContainerBlock(id, onWall, look, thing(stuff, color)));
    }

    /** It shines when it is broken too, if none too well: the client has it flicker. */
    public DeferredBlock<LampPropBlock> lamp(String id, Stuff stuff, MapColor color, int light) {
        return add(id, () -> new LampPropBlock(id, false, true, shining(stuff, color, light)));
    }

    /** One on a wall, dark until somebody turns it on. */
    public DeferredBlock<LampPropBlock> wallLamp(String id, Stuff stuff, MapColor color, int light) {
        return add(id, () -> new LampPropBlock(id, true, false, shining(stuff, color, light)));
    }

    /** One two blocks high, dark until somebody turns it on. */
    public DeferredBlock<TallLampBlock> tallLamp(String id, Stuff stuff, MapColor color, int light) {
        return add(id, () -> new TallLampBlock(id, shining(stuff, color, light)));
    }

    private static BlockBehaviour.Properties shining(Stuff stuff, MapColor color, int light) {
        return thing(stuff, color).lightLevel(s -> s.getValue(PowerState.STATE) == PowerState.OFF ? 0 : light);
    }

    public DeferredBlock<DoorBlock> door(String id, BlockSetType type, Stuff stuff, MapColor color) {
        return add(id, () -> new DoorBlock(type, thing(stuff, color).pushReaction(PushReaction.DESTROY)));
    }

    // --- Things of several cells ---

    public DeferredBlock<BigBlock> big(String id, int width, int height, int depth, Stuff stuff, MapColor color) {
        return big(id, width, height, depth, stuff, color, null);
    }

    public DeferredBlock<BigBlock> big(String id, int width, int height, int depth, Stuff stuff, MapColor color, @Nullable Look<?> look) {
        return big(id, width, height, depth, stuff, color, look, false);
    }

    /** {@code yields}: as {@link #prop}. Whichever cell is broken, that one's loot table says what all of it leaves; the others go without. */
    public DeferredBlock<BigBlock> big(String id, int width, int height, int depth, Stuff stuff, MapColor color, @Nullable Look<?> look, boolean yields) {
        return add(id, () -> new BigBlock(id, width, height, depth, look, big(yields ? yielding(stuff, color) : thing(stuff, color))));
    }

    /** One of a class of its own, made of its id, its size and how it is. */
    public <T extends BigBlock> DeferredBlock<T> big(String id, int width, int height, int depth, BigMaker<T> maker, Stuff stuff, MapColor color) {
        return add(id, () -> maker.make(id, width, height, depth, big(thing(stuff, color))));
    }

    @FunctionalInterface
    public interface BigMaker<T extends BigBlock> {
        T make(String id, int width, int height, int depth, BlockBehaviour.Properties properties);
    }

    /** One that is searched, as one: {@code main} is the cell its loot is in, by its number in the whole box, x + width * (y + height * z). */
    public DeferredBlock<BigContainerBlock> bigContainer(String id, int width, int height, int depth, int main, Stuff stuff, MapColor color) {
        return bigContainer(id, width, height, depth, main, stuff, color, null);
    }

    public DeferredBlock<BigContainerBlock> bigContainer(String id, int width, int height, int depth, int main, Stuff stuff, MapColor color, @Nullable Look<?> look) {
        return add(id, () -> new BigContainerBlock(id, width, height, depth, main, look, big(thing(stuff, color))));
    }

    // --- What grows, and marks ---

    public DeferredBlock<PlantBlock> plant(String id, boolean hangs, @Nullable Look<?> look) {
        return add(id, () -> new PlantBlock(id, hangs, look, plant()));
    }

    public DeferredBlock<DecalBlock> decal(String id, @Nullable Look<?> look) {
        return add(id, () -> new DecalBlock(look, BlockBehaviour.Properties.of()
                .mapColor(MapColor.NONE).noCollission().replaceable().noLootTable().instabreak().noOcclusion()));
    }

    // --- How they are ---

    public static BlockBehaviour.Properties material(Stuff stuff, MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(stuff.hardness, stuff.blast).sound(stuff.sound).noLootTable();
    }

    public static BlockBehaviour.Properties thing(Stuff stuff, MapColor color) {
        return material(stuff, color).noOcclusion().isValidSpawn((state, level, pos, type) -> false);
    }

    /** One that is good for something: it leaves what its loot table says. */
    public static BlockBehaviour.Properties yielding(Stuff stuff, MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(stuff.hardness, stuff.blast).sound(stuff.sound).noOcclusion().isValidSpawn((state, level, pos, type) -> false);
    }

    /** Solid to water wherever it is hollow, or that would wash a cell away and the rest with it; and nothing pushes one cell of it. */
    private static BlockBehaviour.Properties big(BlockBehaviour.Properties of) {
        return of.forceSolidOn().pushReaction(PushReaction.BLOCK);
    }

    /** On a map of the dull green they have, not of the bright one of the game's plants. */
    public static BlockBehaviour.Properties plant() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_LIGHT_GREEN).noCollission().replaceable().noLootTable().instabreak().noOcclusion()
                .sound(SoundType.GRASS).pushReaction(PushReaction.DESTROY);
    }
}
