package dev.apoc.facility.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.crossing.CrossingSignalBlock;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Shapes;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.manor.ManorBlocks;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.SandbagBlock;
import dev.apoc.facility.land.BareTrunkBlock;
import dev.apoc.facility.land.BranchBlock;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.stop.StopBlocks;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.town.TownGroundBlock;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import dev.apoc.lib.tag.ApocTags;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** What the blocks of the town, its rooms, the manor, the countryside and the sea have in common. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class KitBlockGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty", ROOM = "gametest/empty_48", BATCH = "kit_blocks";
    /**
     * Whether every block of the kit has its pictures and its shape. Until then {@link #eachIsDrawn} only says in the log
     * which do not; set it once they are in, and one without fails.
     */
    private static final boolean ALL_DRAWN = true;

    private KitBlockGameTests() {}

    private static List<Block> all() {
        return Stream.of(TownBlocks.TOWN, InteriorBlocks.INTERIOR, ManorBlocks.MANOR, LandBlocks.LAND, SeaBlocks.SEA, StopBlocks.STOP).flatMap(set -> set.all().stream()).toList();
    }

    private static List<BigBlock> big() {
        return all().stream().filter(BigBlock.class::isInstance).map(BigBlock.class::cast).toList();
    }

    private static List<BigContainerBlock> bigContainers() {
        return all().stream().filter(BigContainerBlock.class::isInstance).map(BigContainerBlock.class::cast).toList();
    }

    private static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }

    /** Puts {@code block} down by its item on the stone below {@code origin}, for it to face {@code facing}. */
    private static BlockState putDown(GameTestHelper h, Player player, Block block, BlockPos origin, Direction facing) {
        h.setBlock(origin.below(), Blocks.STONE);
        player.setYRot(facing.getOpposite().toYRot());
        BlockPos floor = h.absolutePos(origin.below());
        ItemStack stack = new ItemStack(block);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
        return h.getBlockState(origin);
    }

    /** Whichever way it faces, a big thing goes up whole by its item, and with any one of its cells all of it goes; nothing drops. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void bigThingsGoUpAndComeDownWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos origin = new BlockPos(24, 2, 24);
        List<BigBlock> big = big();
        h.assertTrue(big.size() == 112, big.size() + " big things");
        int turn = 0;
        for (BigBlock block : big) {
            // The space between the feet of an arch is not part of it.
            List<Integer> parts = List.copyOf(block.part().getPossibleValues());
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockState front = putDown(h, player, block, origin, facing);
                h.assertTrue(front.is(block) && front.getValue(BigBlock.FACING) == facing && front.getValue(block.part()) == 0, block + " toward " + facing + " went down as " + front);
                h.assertTrue(block.isWhole(level, h.absolutePos(origin), front), block + " toward " + facing + " is not all there");
                level.destroyBlock(h.absolutePos(block.cell(origin, facing, parts.get(turn++ * 7 % parts.size()))), true);
                for (int part = 0; part < block.cells(); part++) {
                    h.assertTrue(h.getBlockState(block.cell(origin, facing, part)).isAir(), "cell " + part + " of " + block + " toward " + facing + " is left");
                }
            }
        }
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(origin)).inflate(12)).isEmpty(), "something dropped");
        h.succeed();
    }

    /** Turned and mirrored as structures (and Lost Cities) put it, it is whole. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void bigThingsTurnAndMirrorWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos origin = new BlockPos(2, 2, 2), at = h.absolutePos(new BlockPos(24, 2, 24));
        for (BigBlock block : big()) {
            BlockState front = putDown(h, player, block, origin, Direction.NORTH);
            BlockPos last = block.cell(origin, Direction.NORTH, block.cells() - 1);
            StructureTemplate template = new StructureTemplate();
            template.fillFromWorld(level, h.absolutePos(origin), new Vec3i(last.getX() - 1, last.getY() - 1, last.getZ() - 1), false, Blocks.STRUCTURE_VOID);
            level.destroyBlock(h.absolutePos(origin), false);
            for (Mirror mirror : Mirror.values()) {
                for (Rotation rotation : Rotation.values()) {
                    StructurePlaceSettings settings = new StructurePlaceSettings().setMirror(mirror).setRotation(rotation);
                    template.placeInWorld(level, at, at, settings, RandomSource.create(0), Block.UPDATE_CLIENTS);
                    List<StructureTemplate.StructureBlockInfo> cells = template.filterBlocks(at, settings, block);
                    h.assertTrue(cells.size() == block.part().getPossibleValues().size(), block + ": " + cells.size() + " cells");
                    for (StructureTemplate.StructureBlockInfo cell : cells) {
                        BlockState state = level.getBlockState(cell.pos());
                        h.assertTrue(state.is(block) && block.isWhole(level, cell.pos(), state), block + ", " + mirror + ", " + rotation + ": " + state + " finds no whole one");
                        h.assertTrue(state.getValue(BigBlock.FACING) == rotation.rotate(mirror.mirror(front.getValue(BigBlock.FACING))), block + ", " + mirror + ", " + rotation + ": " + state);
                    }
                    level.destroyBlock(cells.getFirst().pos(), false);
                    h.assertTrue(cells.stream().allMatch(cell -> level.isEmptyBlock(cell.pos())), block + ", " + mirror + ", " + rotation + ": some is left");
                }
            }
        }
        h.succeed();
    }

    /** One cell in the way, and none of it goes up; and each cell that stands in water has water in it. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void bigThingsNeedTheirRoom(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos origin = new BlockPos(24, 2, 24);
        for (BigBlock block : big()) {
            // The last it has: a hollow one may have nothing in its far upper corner, and then what stands there is in nobody's way.
            BlockPos last = block.cell(origin, Direction.NORTH, Collections.max(block.part().getPossibleValues()));
            h.setBlock(last, Blocks.STONE);
            BlockState there = putDown(h, player, block, origin, Direction.NORTH);
            h.assertTrue(there.isAir(), block + " went up with a stone in its way: " + there);
            h.setBlock(last, Blocks.WATER);
            BlockState dry = putDown(h, player, block, origin, Direction.NORTH), wet = h.getBlockState(last);
            h.assertTrue(!dry.getValue(BigBlock.WATERLOGGED) && wet.is(block) && wet.getValue(BigBlock.WATERLOGGED), block + " half in water: " + dry + ", " + wet);
            h.getLevel().destroyBlock(h.absolutePos(origin), false);
            h.setBlock(last, Blocks.AIR);
        }
        h.succeed();
    }

    // --- What is searched ---

    /** What the data says of one block or part: of which block, in which state. */
    private static Map<String, String> values(String named) {
        Map<String, String> values = new HashMap<>();
        if (named.contains("[")) {
            for (String pair : named.substring(named.indexOf('[') + 1, named.length() - 1).split(",")) values.put(pair.split("=")[0], pair.split("=")[1]);
        }
        return values;
    }

    private static List<JsonObject> searchables(ServerLevel level) throws IOException {
        List<JsonObject> files = new ArrayList<>();
        for (Resource file : level.getServer().getResourceManager().listResources("apoc_raid/searchable_block",
                id -> id.getNamespace().equals(ApocFacility.MODID) && id.getPath().endsWith(".json")).values()) {
            try (Reader reader = file.openAsReader()) {
                files.add(JsonParser.parseReader(reader).getAsJsonObject());
            }
        }
        return files;
    }

    /**
     * A big thing is one container: its main cell alone has the block entity, and is the block the data names; the cells
     * beside it are parts, each with the main one where the data says it is; and no other cell is left out, so that none
     * of it can be broken away.
     */
    @GameTest(template = ROOM, batch = BATCH)
    public static void aBigThingIsOneContainer(GameTestHelper h) throws IOException {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos origin = new BlockPos(24, 2, 24);
        List<JsonObject> files = searchables(level);
        h.assertTrue(bigContainers().size() == 15, bigContainers().size() + " big containers");
        for (BigContainerBlock block : bigContainers()) {
            String name = "apoc_facility:" + id(block);
            boolean shelf = block.defaultBlockState().hasProperty(Look.SHELF.property());
            Map<String, String> expected = new HashMap<>();
            expected.put("part", Integer.toString(block.main()));
            if (shelf) expected.put("condition", "stocked");
            List<JsonObject> of = files.stream().filter(file -> file.getAsJsonArray("blocks").asList().stream().anyMatch(b -> b.getAsString().split("\\[")[0].equals(name))).toList();
            h.assertTrue(of.size() == 1, block + " is in " + of.size() + " files");
            List<String> mains = of.getFirst().getAsJsonArray("blocks").asList().stream().map(JsonElement::getAsString)
                    .filter(b -> b.startsWith(name + "[") || b.equals(name)).toList();
            h.assertTrue(mains.size() == 1 && values(mains.getFirst()).equals(expected), name + " has main cells " + mains + ", expected " + expected);
            String main = mains.getFirst();
            Map<Integer, String> sides = new HashMap<>();
            boolean rest = false;
            for (JsonElement e : of.getFirst().getAsJsonArray("parts")) {
                String part = e.getAsJsonObject().get("block").getAsString();
                if (!part.split("\\[")[0].equals(name)) continue;
                h.assertTrue(e.getAsJsonObject().get("main").getAsString().equals(main), part + " is a part of " + e);
                Map<String, String> properties = values(part);
                if (shelf) h.assertTrue("stocked".equals(properties.get("condition")), part + " includes an empty shelf");
                if (!properties.containsKey("part")) rest = true;
                else sides.put(Integer.parseInt(properties.get("part")), e.getAsJsonObject().get("side").getAsString());
            }
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                putDown(h, player, block, origin, facing);
                BlockPos loot = block.cell(origin, facing, block.main());
                for (int part = 0; part < block.cells(); part++) {
                    BlockPos cell = block.cell(origin, facing, part);
                    boolean shell = level.getBlockEntity(h.absolutePos(cell)) instanceof ContainerShellBlockEntity;
                    h.assertTrue(shell == (part == block.main()), "cell " + part + " of " + block + (shell ? " is" : " is not") + " a container");
                    if (part == block.main()) continue;
                    BlockPos said = sides.containsKey(part) ? ContainerPropGameTests.main(cell, facing, sides.get(part)) : null;
                    boolean beside = cell.distManhattan(loot) == 1;
                    h.assertTrue(beside ? loot.equals(said) : said == null && rest, "cell " + part + " of " + block + " toward " + facing + ": the data has its container " + sides.get(part) + " of it");
                }
                level.destroyBlock(h.absolutePos(origin), false);
            }
        }
        h.succeed();
    }

    /** What has the block entity is what the data names, and the other way round; one that comes stocked or not, only stocked. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theDataNamesEveryContainer(GameTestHelper h) throws IOException {
        Map<String, String> named = new HashMap<>();
        for (JsonObject file : searchables(h.getLevel())) {
            for (JsonElement e : file.getAsJsonArray("blocks")) named.put(ResourceLocation.parse(e.getAsString().split("\\[")[0]).getPath(), e.getAsString());
        }
        for (Block block : all()) {
            // A level crossing's signal has one of its own: when it rings.
            boolean container = block.defaultBlockState().hasBlockEntity() && !(block instanceof CrossingSignalBlock);
            h.assertTrue(container == named.containsKey(id(block)), block + (container ? " is in no data" : " is no container, but in the data"));
            if (!container) continue;
            Map<String, String> properties = values(named.get(id(block)));
            for (String property : properties.keySet()) h.assertTrue(block.getStateDefinition().getProperty(property) != null, named.get(id(block)));
            boolean shelf = block.defaultBlockState().hasProperty(Look.SHELF.property());
            h.assertTrue(shelf == "stocked".equals(properties.get("condition")), named.get(id(block)));
        }
        h.succeed();
    }

    /** Used at its far end, a car is searched where its loot is: that cell has the use, and hears of it as of any other. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void aUseReachesTheContainer(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BigContainerBlock bus = TownBlocks.BUS_WRECK.get();
        BlockPos origin = new BlockPos(24, 2, 24);
        putDown(h, h.makeMockPlayer(GameType.CREATIVE), bus, origin, Direction.EAST);
        @SuppressWarnings("removal")
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
        BlockPos far = h.absolutePos(origin), loot = h.absolutePos(bus.cell(origin, Direction.EAST, bus.main()));
        player.teleportTo(far.getX() + 2.5, far.getY(), far.getZ() + 0.5);
        List<BlockPos> used = new ArrayList<>();
        Consumer<PlayerInteractEvent.RightClickBlock> heard = event -> {
            if (event.getEntity() == player) used.add(event.getPos());
        };
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, heard);
        try {
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(far), Direction.EAST, far, false));
        } finally {
            NeoForge.EVENT_BUS.unregister(heard);
            player.discard();
            level.getServer().getPlayerList().remove(player);
        }
        h.assertTrue(used.equals(List.of(far, loot)), "used: " + used + ", not " + far + " and then " + loot);
        h.succeed();
    }

    // --- The rest ---

    /** Every door opens by hand, both its halves, and to mobs that open doors; those that break doors down take it for one. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void doorsOpen(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = new BlockPos(1, 2, 1);
        List<Block> doors = all().stream().filter(DoorBlock.class::isInstance).toList();
        h.assertTrue(doors.size() == 4, doors.size() + " doors");
        for (Block door : doors) {
            BlockState below = putDown(h, player, door, at, Direction.NORTH);
            h.assertTrue(below.is(door) && h.getBlockState(at.above()).is(door) && h.getBlockState(at.above()).getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER, door + " went down as " + below);
            h.assertTrue(DoorBlock.isWoodenDoor(below), "no mob opens " + door);
            BlockPos upper = h.absolutePos(at.above());
            h.getLevel().getBlockState(upper).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(upper), Direction.NORTH, upper, false));
            h.assertTrue(h.getBlockState(at).getValue(DoorBlock.OPEN) && h.getBlockState(at.above()).getValue(DoorBlock.OPEN), door + " does not open");
            if (door == TownBlocks.SLIDING_DOOR_WOOD.get()) {
                AABB leaf = h.getBlockState(at).getCollisionShape(h.getLevel(), h.absolutePos(at)).bounds();
                h.assertTrue(leaf.getXsize() < 0.2 && leaf.getZsize() < 0.2, "the open leaf did not slide away: " + leaf);
            }
            // That wooden doors may be broken is in the data of the mods that break them.
            h.assertTrue(below.is(BlockTags.DOORS) && below.is(BlockTags.MOB_INTERACTABLE_DOORS)
                    && (below.is(BlockTags.WOODEN_DOORS) || below.is(ApocTags.Blocks.DOORLIKE) && below.is(ApocTags.Blocks.BREAKABLE)), door + " is not a door to all by its tags");
            h.getLevel().destroyBlock(h.absolutePos(at), false);
            h.assertTrue(h.getBlockState(at.above()).isAir(), "half of " + door + " is left");
        }
        h.succeed();
    }

    /** Sacks go down one course high and are stacked by hand up to three, each by one more of the item; one that is not said how high is full. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void sacksAreStackedByHand(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = new BlockPos(1, 2, 1), on = h.absolutePos(at);
        Block sacks = InteriorBlocks.RICE_SACK.get();
        h.assertValueEqual(sacks.defaultBlockState().getValue(SandbagBlock.LAYERS), 3, "how high they are if nobody says");
        h.assertValueEqual(putDown(h, player, sacks, at, Direction.NORTH).getValue(SandbagBlock.LAYERS), 1, "how high one is put down");
        double low = 0;
        for (int layers = 1; layers <= 3; layers++) {
            double high = h.getBlockState(at).getCollisionShape(h.getLevel(), on).max(Direction.Axis.Y);
            h.assertTrue(h.getBlockState(at).getValue(SandbagBlock.LAYERS) == layers && high > low, "with " + layers + " it is " + h.getBlockState(at) + ", " + high + " high");
            low = high;
            ItemStack more = new ItemStack(sacks, 5);
            player.setItemInHand(InteractionHand.MAIN_HAND, more);
            h.getBlockState(at).useItemOn(more, h.getLevel(), player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on), Direction.UP, on, false));
            h.assertValueEqual(more.getCount(), layers < 3 ? 4 : 5, "what is left of five in hand after stacking on " + layers);
        }
        // Not by a sandbag.
        h.setBlock(at, sacks.defaultBlockState().setValue(SandbagBlock.LAYERS, 1));
        ItemStack other = new ItemStack(MilitaryBlocks.SANDBAG.get());
        h.getBlockState(at).useItemOn(other, h.getLevel(), player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on), Direction.UP, on, false));
        h.assertTrue(h.getBlockState(at).getValue(SandbagBlock.LAYERS) == 1 && other.getCount() == 1, "a sandbag went among the rice");
        h.succeed();
    }

    /** A porthole of which nobody says how its lid is, as in all buildings from before there was one to shut, has it up; so has one that is put up by hand. Nobody gets through either. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aPortholeIsOpenUnlessSaid(GameTestHelper h) {
        CompoundTag old = new CompoundTag(), properties = new CompoundTag();
        properties.putString("facing", "east");
        old.putString("Name", "apoc_facility:porthole");
        old.put("Properties", properties);
        BlockState drawn = NbtUtils.readBlockState(h.getLevel().holderLookup(Registries.BLOCK), old);
        h.assertTrue(drawn.is(InteriorBlocks.PORTHOLE) && drawn.getValue(HorizontalDirectionalBlock.FACING) == Direction.EAST && drawn.getValue(Look.LID.property()) == Look.Lid.OPEN, "an old one is " + drawn);
        BlockPos at = new BlockPos(1, 2, 1);
        h.assertTrue(putDown(h, h.makeMockPlayer(GameType.CREATIVE), InteriorBlocks.PORTHOLE.get(), at, Direction.EAST) == drawn, "by hand it is " + h.getBlockState(at));
        for (Look.Lid lid : Look.Lid.values()) h.assertTrue(Block.isShapeFullBlock(drawn.setValue(Look.LID.property(), lid).getCollisionShape(h.getLevel(), h.absolutePos(at))), "one gets through a porthole whose lid is " + lid);
        h.succeed();
    }

    /** What grows goes with what it is on, and a hanging vine all the way down. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void plantsGoWithWhatTheyAreOn(GameTestHelper h) {
        BlockPos floor = new BlockPos(1, 1, 1), roof = new BlockPos(1, 5, 1);
        for (Block plant : List.of(TownBlocks.WEEDS.get(), TownBlocks.LEAF_LITTER.get(), TownBlocks.MOSS_CARPET_PATCH.get(), TownBlocks.SHRUB.get(),
                LandBlocks.DRY_GRASS.get(), LandBlocks.DRY_BUSH.get(), LandBlocks.ASH_COVER.get(), LandBlocks.TWIGS.get(), ManorBlocks.MANOR_ROSE.get())) {
            h.setBlock(floor, Blocks.STONE_SLAB);
            h.setBlock(floor.above(), plant);
            h.setBlock(floor, Blocks.STONE);
            h.assertBlockPresent(plant, floor.above());
            h.setBlock(floor, Blocks.AIR);
            h.assertTrue(h.getBlockState(floor.above()).isAir(), plant + " floats");
        }
        h.setBlock(roof, Blocks.STONE);
        for (int down = 1; down <= 3; down++) h.setBlock(roof.below(down), TownBlocks.IVY_HANGING.get());
        h.assertBlockPresent(TownBlocks.IVY_HANGING.get(), roof.below(3));
        h.setBlock(roof, Blocks.AIR);
        h.runAfterDelay(5, () -> {
            for (int down = 1; down <= 3; down++) h.assertTrue(h.getBlockState(roof.below(down)).isAir(), "the vine floats, " + down + " down");
            h.succeed();
        });
    }

    /** Put on a wall by its item, a barber's pole faces away from it and is dark until it is used; a building's number is a 1. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void whatIsPutOnAWallFacesAwayFromIt(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos wall = new BlockPos(1, 2, 1);
        h.setBlock(wall, Blocks.STONE);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos at = wall.relative(side);
            for (Block block : List.of(TownBlocks.BARBER_POLE.get(), TownBlocks.WALL_NUMBER.get())) {
                ItemStack stack = new ItemStack(block);
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                BlockPos on = h.absolutePos(wall);
                stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on).relative(side, 0.5), side, on, false)));
                BlockState state = h.getBlockState(at);
                h.assertTrue(state.is(block) && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == side, block + " on the " + side + " of a wall is " + state);
                if (block == TownBlocks.BARBER_POLE.get()) {
                    h.assertTrue(state.getValue(PowerState.STATE) == PowerState.OFF && state.getLightEmission() == 0, block + " is put up as " + state);
                    BlockPos used = h.absolutePos(at);
                    state.useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(used), side, used, false));
                    h.assertTrue(h.getBlockState(at).getValue(PowerState.STATE) == PowerState.ON && h.getBlockState(at).getLightEmission() > 0, block + " used is " + h.getBlockState(at));
                } else {
                    h.assertTrue(state.getValue(BlockStateProperties.ATTACH_FACE) == AttachFace.WALL && state.getValue(Look.NUMBER.property()) == 1, block + " is put up as " + state);
                }
                h.setBlock(at, Blocks.AIR);
            }
        }
        h.succeed();
    }

    /** Beams and posts are as long as their block and as thin as they look, whichever way they run. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void postsAreAsThinAsTheyLook(GameTestHelper h) {
        Map<Block, Double> thick = Map.of(TownBlocks.BURNT_BEAM.get(), 10.0, TownBlocks.TIMBER_POST.get(), 4.0, TownBlocks.STEEL_POST.get(), 3.0);
        thick.forEach((block, width) -> {
            for (Direction.Axis axis : Direction.Axis.values()) {
                AABB body = block.defaultBlockState().setValue(BlockStateProperties.AXIS, axis).getCollisionShape(h.getLevel(), h.absolutePos(new BlockPos(1, 2, 1))).bounds();
                for (Direction.Axis of : Direction.Axis.values()) {
                    double size = 16 * (body.max(of) - body.min(of));
                    h.assertTrue(Math.abs(size - (of == axis ? 16 : width)) < 1e-6, block + " along " + axis + " is " + size + " in " + of);
                }
            }
        });
        h.succeed();
    }

    /**
     * What a bullet breaks for others is a pane: so are ours. One that is boarded up stops whoever wants to climb in, and one
     * that is whole; where the glass is out nothing does, nor a look or a shot.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void oneClimbsThroughAWindowWithoutGlass(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 2, 1);
        Vec3 before = h.absoluteVec(new Vec3(1.5, 2.6, 0.5)), behind = h.absoluteVec(new Vec3(1.5, 2.6, 2.5));
        for (Block window : List.of(TownBlocks.WINDOW_SLIDING.get(), TownBlocks.WINDOW_RIBBON.get(), TownBlocks.WINDOW_FROSTED.get(), TownBlocks.SHOPFRONT_GLASS.get(), InteriorBlocks.SAWTOOTH_SKYLIGHT.get())) {
            h.assertTrue(window.defaultBlockState().is(Tags.Blocks.GLASS_PANES), id(window) + " is no pane");
            Property<Look.Condition> condition = (window == TownBlocks.WINDOW_FROSTED.get() || window == InteriorBlocks.SAWTOOTH_SKYLIGHT.get() ? Look.PANE : Look.WINDOW).property();
            for (Look.Condition look : condition.getPossibleValues()) {
                h.setBlock(at, window.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH).setValue(condition, look));
                boolean stopped = h.getLevel().clip(new ClipContext(before, behind, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS;
                h.assertValueEqual(stopped, look != Look.Condition.BROKEN, "whether a " + id(window) + " that is " + look.getSerializedName() + " stops one");
            }
        }
        h.succeed();
    }

    /** Cars in a row are of several colours; one has the same in all of its cells, and wherever it is put down again. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void carsAreOfSeveralColours(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        for (BigContainerBlock car : List.of(TownBlocks.KEI_CAR.get(), TownBlocks.KEI_VAN.get(), TownBlocks.KEI_TRUCK.get())) {
            Set<Integer> coats = new TreeSet<>();
            for (int i = 0; i < 12; i++) {
                BlockPos origin = new BlockPos(4 + 3 * i, 2, 24);
                int coat = putDown(h, player, car, origin, Direction.NORTH).getValue(Look.PAINT.property());
                coats.add(coat);
                for (int cell = 0; cell < car.cells(); cell++) h.assertValueEqual(h.getBlockState(car.cell(origin, Direction.NORTH, cell)).getValue(Look.PAINT.property()), coat, "the coat of cell " + cell + " of a " + id(car));
                h.destroyBlock(origin);
                h.assertValueEqual(putDown(h, player, car, origin, Direction.NORTH).getValue(Look.PAINT.property()), coat, "the coat of a " + id(car) + " put down again");
                h.destroyBlock(origin);
            }
            h.assertTrue(coats.size() > 1, "twelve of " + id(car) + " in a row are all of coat " + coats);
        }
        h.succeed();
    }

    /**
     * Machines stand in rows as cars do: put down one beside another they are not all alike, each the same in all of its cells, and off.
     * What is laid end to end goes down whole and straight, wherever it is; only who builds a scene turns it.
     */
    @GameTest(template = ROOM, batch = BATCH)
    public static void machinesInARowAreNotAllAlike(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        for (BigBlock machine : List.of(InteriorBlocks.STAMPING_PRESS.get(), InteriorBlocks.INDUSTRIAL_LATHE.get(), InteriorBlocks.CHEMICAL_REACTOR.get())) {
            Property<Integer> variant = (machine == InteriorBlocks.CHEMICAL_REACTOR.get() ? Look.VARIANT : Look.VARIANT3).property();
            Set<Integer> looks = new TreeSet<>();
            for (int i = 0; i < 12; i++) {
                BlockPos origin = new BlockPos(4 + 3 * i, 2, 24);
                BlockState down = putDown(h, player, machine, origin, Direction.NORTH);
                looks.add(down.getValue(variant));
                if (machine == InteriorBlocks.STAMPING_PRESS.get()) h.assertTrue(down.getValue(PowerState.STATE) == PowerState.OFF, id(machine) + " is put down as " + down);
                for (int cell = 0; cell < machine.cells(); cell++) h.assertValueEqual(h.getBlockState(machine.cell(origin, Direction.NORTH, cell)).getValue(variant), down.getValue(variant), "the look of cell " + cell + " of a " + id(machine));
                h.destroyBlock(origin);
            }
            h.assertTrue(looks.size() > 1, "twelve of " + id(machine) + " in a row are all of look " + looks);
        }
        for (Block laid : List.of(InteriorBlocks.CONVEYOR_BELT.get(), InteriorBlocks.CABLE_TRENCH_GRATE.get(), InteriorBlocks.INSULATOR_FRAME.get())) {
            for (int i = 0; i < 8; i++) {
                BlockPos at = new BlockPos(4 + i, 2, 24);
                BlockState down = putDown(h, player, laid, at, Direction.NORTH);
                h.assertTrue(down.toString().contains("variant=0"), id(laid) + " is put down as " + down);
                h.setBlock(at, Blocks.AIR);
            }
        }
        h.succeed();
    }

    /** Which cells of a tank wagon are ladders (the two columns in the middle of its flanks, no other), and that before each of them there is
     *  room for a climber. Nobody climbs here. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void aTankWagonsLaddersAreClimbed(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BigBlock wagon = InteriorBlocks.RAIL_TANK_CAR.get();
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos origin = new BlockPos(24, 2, 24);
            BlockState down = putDown(h, player, wagon, origin, facing);
            for (int cell = 0; cell < wagon.cells(); cell++) {
                BlockPos at = wagon.cell(origin, facing, cell);
                boolean beside = cell / 9 == 3 && cell % 3 != 1;
                h.assertValueEqual(h.getBlockState(at).isLadder(h.getLevel(), h.absolutePos(at), player), beside, "whether one climbs cell " + cell + " of a wagon that looks " + facing);
                if (!beside) continue;
                Direction out = cell % 3 == 0 ? facing.getCounterClockWise() : facing.getClockWise();
                boolean along = out.getAxis() == Direction.Axis.X;
                AABB outer = AABB.ofSize(new Vec3(0.5 + 0.25 * out.getStepX(), 0.5, 0.5 + 0.25 * out.getStepZ()), along ? 0.48 : 0.98, 0.98, along ? 0.98 : 0.48);
                VoxelShape body = h.getBlockState(at).getCollisionShape(h.getLevel(), h.absolutePos(at));
                h.assertFalse(net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(body, net.minecraft.world.phys.shapes.Shapes.create(outer), BooleanOp.AND),
                        "no room for a climber in cell " + cell + " of a wagon that looks " + facing);
            }
            h.destroyBlock(origin);
        }
        h.succeed();
    }

    /** None drops anything but the ground ({@link LandBlockGameTests}); each has a name in both languages. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachHasItsNameAndDropsNothing(GameTestHelper h) throws IOException {
        JsonObject english = file("lang/en_us.json"), chinese = file("lang/zh_cn.json");
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        List<Block> all = all();
        h.assertTrue(all.size() == 363, all.size() + " blocks");
        for (Block block : all) {
            h.assertTrue(english.has(block.getDescriptionId()) && chinese.has(block.getDescriptionId()), block + " has no name");
            if (!(block instanceof TownGroundBlock || block == TownBlocks.TOWN_TRUNK.get() || block instanceof BareTrunkBlock || block instanceof BranchBlock)) h.assertTrue(Block.getDrops(block.defaultBlockState(), h.getLevel(), h.absolutePos(BlockPos.ZERO), null, player, new ItemStack(Items.NETHERITE_PICKAXE)).isEmpty(), block + " drops something");
        }
        h.succeed();
    }

    /**
     * Lost Cities turns the blocks its tag names and no others: so each of this mod's that turns is there, or in one of the
     * tags it goes by; and those that take several cells are among those it never breaks a cell out of.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void lostCitiesTurnsWhatTurns(GameTestHelper h) {
        TagKey<Block> rotatable = tag("lostcities", "rotatable"), notBreakable = tag("lostcities", "notbreakable");
        Set<String> left = new TreeSet<>(), fragile = new TreeSet<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(ApocFacility.MODID)) continue;
            BlockState usual = block.defaultBlockState();
            boolean turns = block.getStateDefinition().getPossibleStates().stream().anyMatch(s -> s.rotate(h.getLevel(), BlockPos.ZERO, Rotation.CLOCKWISE_90) != s);
            if (turns && !usual.is(rotatable) && !usual.is(BlockTags.STAIRS) && !usual.is(BlockTags.DOORS)) left.add(id(block));
            if (block instanceof WreckVehicleBlock && !usual.is(notBreakable)) fragile.add(id(block));
        }
        h.assertTrue(left.isEmpty(), "not in #lostcities:rotatable: " + left);
        h.assertTrue(fragile.isEmpty(), "not in #lostcities:notbreakable: " + fragile);
        h.succeed();
    }

    /** What holds the manor together, what cuts it and what a shot or a blast can break. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void manorBlocksHaveTheirTags(GameTestHelper h) {
        TagKey<Block> fixed = tag("create", "non_movable"), stays = tag("c", "relocation_not_supported");
        Set<Block> panes = Set.of(ManorBlocks.MANOR_WINDOW.get(), ManorBlocks.MANOR_SASH.get(), ManorBlocks.MANOR_GLASS_DOOR.get());
        for (Block block : ManorBlocks.MANOR.all()) {
            BlockState state = block.defaultBlockState();
            if (block instanceof BigBlock) h.assertTrue(state.is(fixed) && state.is(stays), id(block) + " can be moved in parts");
            h.assertValueEqual(state.is(BlockTags.STAIRS), id(block).endsWith("_stairs"), id(block) + " in #minecraft:stairs");
            h.assertValueEqual(state.is(BlockTags.SLABS), id(block).endsWith("_slab"), id(block) + " in #minecraft:slabs");
            if (state.getDestroySpeed(h.getLevel(), BlockPos.ZERO) > 0.5f)
                h.assertTrue(state.is(BlockTags.MINEABLE_WITH_AXE) || state.is(BlockTags.MINEABLE_WITH_PICKAXE), id(block) + " has no tool");
            if (panes.contains(block)) h.assertTrue(state.is(Tags.Blocks.GLASS_PANES), id(block) + " is no pane");
            if (panes.contains(block) || state.is(ManorBlocks.MANOR_SHUTTER) || state.is(ManorBlocks.MANOR_CURTAIN) || state.is(ManorBlocks.MANOR_BALUSTRADE))
                h.assertTrue(state.is(ApocTags.Blocks.BREAKABLE), id(block) + " is not breakable");
        }
        h.succeed();
    }

    private static TagKey<Block> tag(String namespace, String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(namespace, name));
    }

    // --- Their pictures ---

    private static InputStream open(String path) {
        return KitBlockGameTests.class.getResourceAsStream("/assets/apoc_facility/" + path);
    }

    private static JsonObject file(String path) throws IOException {
        try (Reader reader = new InputStreamReader(open(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static boolean has(String path) throws IOException {
        try (InputStream in = open(path)) {
            return in != null;
        }
    }

    /** How wide and high a PNG is. */
    private static long size(Path png) throws IOException {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(png))) {
            in.skipNBytes(16);
            return in.readLong();
        }
    }

    /**
     * What shader packs read of a block's texture (x_n.png, x_s.png beside x.png) is as big as it is and moves as it does;
     * every texture says at least what it is of (x_s.png). So no texture's own name may end like that.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void whatShadersReadFitsItsTexture(GameTestHelper h) throws IOException {
        Path textures = ModList.get().getModFileById(ApocFacility.MODID).getFile().findResource("assets", ApocFacility.MODID, "textures", "block");
        Set<String> wrong = new TreeSet<>();
        try (Stream<Path> files = Files.walk(textures)) {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".png"))::iterator) {
                String name = file.getFileName().toString().replace(".png", "");
                if (name.endsWith("_n") || name.endsWith("_s")) {
                    if (!Files.exists(file.resolveSibling(name.substring(0, name.length() - 2) + ".png"))) wrong.add(name + " without its texture");
                    continue;
                }
                for (String kind : List.of("_n", "_s")) {
                    Path map = file.resolveSibling(name + kind + ".png");
                    if (!Files.exists(map)) {
                        if (kind.equals("_s")) wrong.add(name + " without " + kind);
                    } else if (size(map) != size(file) || Files.exists(file.resolveSibling(name + ".png.mcmeta")) != Files.exists(file.resolveSibling(name + kind + ".png.mcmeta"))) {
                        wrong.add(name + kind);
                    }
                }
            }
        }
        h.assertTrue(wrong.isEmpty(), "shader maps: " + wrong);
        h.succeed();
    }

    /**
     * Each block has its blockstates, its item's model and, if it is no plain cube, its shape: see {@link #ALL_DRAWN}. The
     * blockstates that are there say something of every state, and neither they nor the shapes name properties or values
     * the block has not.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachIsDrawn(GameTestHelper h) throws IOException {
        Set<String> blockstates = new TreeSet<>(), items = new TreeSet<>(), shapes = Shapes.missing(), wrong = new TreeSet<>();
        for (Block block : all()) {
            String id = id(block);
            if (!has("models/item/" + id + ".json")) items.add(id);
            if (has("shapes/" + id + ".json")) {
                for (String when : file("shapes/" + id + ".json").keySet()) {
                    if (when.contains("=")) values("[" + when + "]").forEach((name, value) -> check(block, name, value, wrong));
                }
            }
            if (!has("blockstates/" + id + ".json")) {
                blockstates.add(id);
                continue;
            }
            JsonObject drawn = file("blockstates/" + id + ".json");
            if (drawn.has("variants")) wrong.addAll(wrongs(block, drawn.getAsJsonObject("variants").keySet()));
            if (drawn.has("multipart")) {
                for (JsonElement part : drawn.getAsJsonArray("multipart")) {
                    if (part.getAsJsonObject().has("when")) unknown(block, part.getAsJsonObject().getAsJsonObject("when"), wrong);
                }
            }
        }
        shapes.removeIf(id -> all().stream().noneMatch(block -> id(block).equals(id)));
        LOGGER.info("Of {} blocks of the kit, {} have no blockstates: {}", all().size(), blockstates.size(), blockstates);
        LOGGER.info("... {} no item model: {}", items.size(), items);
        LOGGER.info("... {} no shape: {}", shapes.size(), shapes);
        LOGGER.info("... that reach out of their cells, where nothing is bumped into: {}", big().stream().filter(KitBlockGameTests::reachesOut).map(KitBlockGameTests::id).toList());
        h.assertTrue(wrong.isEmpty(), "blockstates or shapes that are not the block's: " + wrong);
        if (ALL_DRAWN) h.assertTrue(blockstates.isEmpty() && items.isEmpty() && shapes.isEmpty(), "without blockstates: " + blockstates + ", item model: " + items + ", shape: " + shapes);
        h.succeed();
    }

    private static boolean reachesOut(BigBlock block) {
        BlockPos last = block.cell(BlockPos.ZERO, Direction.NORTH, block.cells() - 1);
        int width = last.getX() + 1, height = last.getY() + 1, depth = last.getZ() + 1;
        AABB room = new AABB(0, 0, 0, 16 * width, 16 * height, 16 * depth);
        return Shapes.of(id(block)).body(block.defaultBlockState(), width, height, depth).stream().anyMatch(box -> !room.minmax(box).equals(room));
    }

    /** What is wrong with {@code variants}, the keys of the blockstates of {@code block}. */
    private static Set<String> wrongs(Block block, Set<String> variants) {
        Set<String> wrong = new TreeSet<>();
        List<Map<String, String>> keys = new ArrayList<>();
        for (String variant : variants) {
            Map<String, String> key = variant.isEmpty() ? Map.of() : values("[" + variant + "]");
            key.forEach((name, value) -> check(block, name, value, wrong));
            keys.add(key);
        }
        if (!wrong.isEmpty()) return wrong;
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            long fit = keys.stream().filter(key -> key.entrySet().stream().allMatch(e -> value(state, block.getStateDefinition().getProperty(e.getKey())).equals(e.getValue()))).count();
            if (fit != 1) wrong.add(state + " has " + fit);
        }
        return wrong;
    }

    private static void unknown(Block block, JsonObject when, Set<String> wrong) {
        for (Map.Entry<String, JsonElement> e : when.entrySet()) {
            if (e.getValue() instanceof JsonArray several) {
                several.forEach(one -> unknown(block, one.getAsJsonObject(), wrong));
            } else {
                for (String value : e.getValue().getAsString().split("\\|")) check(block, e.getKey(), value, wrong);
            }
        }
    }

    private static void check(Block block, String name, String value, Set<String> wrong) {
        Property<?> property = block.getStateDefinition().getProperty(name);
        if (property == null || property.getValue(value).isEmpty()) wrong.add(id(block) + "[" + name + "=" + value + "]");
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
