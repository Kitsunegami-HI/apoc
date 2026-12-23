package dev.apoc.facility.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.kit.Shapes;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import dev.apoc.lib.tag.ApocTags;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The town's blocks and those of its rooms ({@link TownBlocks}, {@link InteriorBlocks}): what holds for all of a kind. */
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
        return Stream.concat(TownBlocks.TOWN.all().stream(), InteriorBlocks.INTERIOR.all().stream()).toList();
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
        h.assertTrue(big.size() == 52, big.size() + " big things");
        int turn = 0;
        for (BigBlock block : big) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockState front = putDown(h, player, block, origin, facing);
                h.assertTrue(front.is(block) && front.getValue(BigBlock.FACING) == facing && front.getValue(block.part()) == 0, block + " toward " + facing + " went down as " + front);
                h.assertTrue(block.isWhole(level, h.absolutePos(origin), front), block + " toward " + facing + " is not all there");
                level.destroyBlock(h.absolutePos(block.cell(origin, facing, turn++ * 7 % block.cells())), true);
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
                    h.assertTrue(cells.size() == block.cells(), block + ": " + cells.size() + " cells");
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
            BlockPos last = block.cell(origin, Direction.NORTH, block.cells() - 1);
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
        h.assertTrue(bigContainers().size() == 9, bigContainers().size() + " big containers");
        for (BigContainerBlock block : bigContainers()) {
            String name = "apoc_facility:" + id(block), main = name + "[part=" + block.main() + "]";
            List<JsonObject> of = files.stream().filter(file -> file.getAsJsonArray("blocks").asList().stream().anyMatch(b -> b.getAsString().split("\\[")[0].equals(name))).toList();
            h.assertTrue(of.size() == 1, block + " is in " + of.size() + " files");
            h.assertTrue(of.getFirst().getAsJsonArray("blocks").asList().stream().anyMatch(b -> b.getAsString().equals(main)), "no file has " + main);
            Map<Integer, String> sides = new HashMap<>();
            boolean rest = false;
            for (JsonElement e : of.getFirst().getAsJsonArray("parts")) {
                String part = e.getAsJsonObject().get("block").getAsString();
                if (!part.split("\\[")[0].equals(name)) continue;
                h.assertTrue(e.getAsJsonObject().get("main").getAsString().equals(main), part + " is a part of " + e);
                if (part.equals(name)) rest = true;
                else sides.put(Integer.parseInt(values(part).get("part")), e.getAsJsonObject().get("side").getAsString());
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
            boolean container = block.defaultBlockState().hasBlockEntity();
            h.assertTrue(container == named.containsKey(id(block)), block + (container ? " is in no data" : " is no container, but in the data"));
            if (!container) continue;
            for (String property : values(named.get(id(block))).keySet()) h.assertTrue(block.getStateDefinition().getProperty(property) != null, named.get(id(block)));
            boolean stocked = block instanceof PropBlock prop && prop.look() == Look.SHELF;
            h.assertTrue(stocked == named.get(id(block)).endsWith("[condition=stocked]"), named.get(id(block)));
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

    /** What grows goes with what it is on, and a hanging vine all the way down. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void plantsGoWithWhatTheyAreOn(GameTestHelper h) {
        BlockPos floor = new BlockPos(1, 1, 1), roof = new BlockPos(1, 5, 1);
        for (Block plant : List.of(TownBlocks.WEEDS.get(), TownBlocks.LEAF_LITTER.get(), TownBlocks.MOSS_CARPET_PATCH.get(), TownBlocks.SHRUB.get())) {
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

    /** None drops anything; each has a name in both languages. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachHasItsNameAndDropsNothing(GameTestHelper h) throws IOException {
        JsonObject english = file("lang/en_us.json"), chinese = file("lang/zh_cn.json");
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        List<Block> all = all();
        h.assertTrue(all.size() == 216, all.size() + " blocks");
        for (Block block : all) {
            h.assertTrue(english.has(block.getDescriptionId()) && chinese.has(block.getDescriptionId()), block + " has no name");
            h.assertTrue(Block.getDrops(block.defaultBlockState(), h.getLevel(), h.absolutePos(BlockPos.ZERO), null, player, new ItemStack(Items.NETHERITE_PICKAXE)).isEmpty(), block + " drops something");
        }
        h.succeed();
    }

    /**
     * Lost Cities turns the blocks its tag names and no others: so each of this mod's that turns is there, or in one of the
     * tags it goes by; and those that take several cells are among those it never breaks a cell out of.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void lostCitiesTurnsWhatTurns(GameTestHelper h) {
        TagKey<Block> rotatable = lostCities("rotatable"), notBreakable = lostCities("notbreakable");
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

    private static TagKey<Block> lostCities(String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("lostcities", name));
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
                    if (!when.isEmpty()) values("[" + when + "]").forEach((name, value) -> check(block, name, value, wrong));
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
        return Shapes.of(id(block)).body(width, height, depth).stream().anyMatch(box -> !room.minmax(box).equals(room));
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
