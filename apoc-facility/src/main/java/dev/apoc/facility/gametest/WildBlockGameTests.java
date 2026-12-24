package dev.apoc.facility.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Shapes;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.town.TownGroundBlock;
import dev.apoc.facility.wild.BankBlock;
import dev.apoc.facility.wild.WildBlocks;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The blocks of the open country's places ({@link WildBlocks}): what holds for all of a kind, hollow things among them. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class WildBlockGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty", ROOM = "gametest/empty_48", BATCH = "wild_blocks";
    /** How many there are of all, of the big ones and of those that are searched, batch by batch. */
    private static final int ALL = 48, BIG = 18, SEARCHED = 2;
    /**
     * Whether every one has its pictures. Until then {@link #eachIsDrawn} only says in the log which have not; set it once
     * they are in, and one without fails.
     */
    private static final boolean ALL_DRAWN = true;

    private static final BlockPos MIDDLE = new BlockPos(24, 2, 24);

    private WildBlockGameTests() {}

    private static List<Block> all() {
        return WildBlocks.WILD.all();
    }

    private static List<BigBlock> big() {
        return all().stream().filter(BigBlock.class::isInstance).map(BigBlock.class::cast).toList();
    }

    private static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }

    private static List<Integer> parts(BigBlock block) {
        return IntStream.range(0, block.cells()).filter(block::has).boxed().toList();
    }

    /** Puts {@code block} down by its item on the stone below {@code at}, for it to face {@code facing}. */
    private static BlockState putDown(GameTestHelper h, Player player, Block block, BlockPos at, Direction facing) {
        h.setBlock(at.below(), Blocks.STONE);
        player.setYRot(facing.getOpposite().toYRot());
        BlockPos floor = h.absolutePos(at.below());
        ItemStack stack = new ItemStack(block);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
        h.setBlock(at.below(), Blocks.AIR);
        return h.getBlockState(at);
    }

    /** The corner of the box of {@code block} if its lowest cell stands at {@code at}. */
    private static BlockPos corner(BigBlock block, BlockPos at, Direction facing) {
        return block.origin(at, block.defaultBlockState().setValue(BigBlock.FACING, facing));
    }

    // --- Big things, hollow ones too ---

    /**
     * Whichever way it faces, a big thing goes up whole by its item, its lowest cell where one aims, and with any one of its
     * cells all of it goes; nothing drops.
     */
    @GameTest(template = ROOM, batch = BATCH)
    public static void bigThingsGoUpAndComeDownWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        h.assertValueEqual(big().size(), BIG, "big things");
        int turn = 0;
        for (BigBlock block : big()) {
            List<Integer> parts = parts(block);
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockState foot = putDown(h, player, block, MIDDLE, facing);
                h.assertTrue(foot.is(block) && foot.getValue(BigBlock.FACING) == facing && foot.getValue(block.part()) == block.foot(), block + " toward " + facing + " went down as " + foot);
                h.assertTrue(block.isWhole(level, h.absolutePos(MIDDLE), foot), block + " toward " + facing + " is not all there");
                BlockPos corner = corner(block, MIDDLE, facing);
                for (int part = 0; part < block.cells(); part++) {
                    h.assertTrue(h.getBlockState(block.cell(corner, facing, part)).is(block) == block.has(part), "cell " + part + " of " + block + " toward " + facing + (block.has(part) ? " is missing" : " is there"));
                }
                level.destroyBlock(h.absolutePos(block.cell(corner, facing, parts.get(turn++ * 7 % parts.size()))), true);
                for (int part : parts) h.assertTrue(h.getBlockState(block.cell(corner, facing, part)).isAir(), "cell " + part + " of " + block + " toward " + facing + " is left");
            }
        }
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(MIDDLE)).inflate(16)).isEmpty(), "something dropped");
        h.succeed();
    }

    /** One goes up by the cell that is lowest, of these foremost, of these on its left; no other cell is lower. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aBigThingStandsOnItsLowestCell(GameTestHelper h) {
        for (BigBlock block : big()) {
            BlockPos foot = block.cell(BlockPos.ZERO, Direction.NORTH, block.foot());
            h.assertTrue(block.has(block.foot()) && block.defaultBlockState().getValue(block.part()) == block.foot(), block + " has no foot " + block.foot());
            for (int part : parts(block)) {
                BlockPos cell = block.cell(BlockPos.ZERO, Direction.NORTH, part);
                h.assertTrue(cell.getY() > foot.getY() || cell.getY() == foot.getY() && (cell.getZ() > foot.getZ() || cell.getZ() == foot.getZ() && cell.getX() >= foot.getX()), block + ": cell " + part + " is before its foot " + block.foot());
            }
            h.assertValueEqual(Set.copyOf(block.part().getPossibleValues()), Set.copyOf(parts(block)), "the parts of " + block);
        }
        h.succeed();
    }

    /** What stands in the opening of a hollow one is neither in its way nor touched as it goes up and comes down. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void aHollowOneGoesUpRoundWhatIsThere(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        List<BigBlock> hollow = big().stream().filter(block -> parts(block).size() < block.cells()).toList();
        LOGGER.info("Hollow: {}", hollow.stream().map(block -> id(block) + " " + parts(block).size() + "/" + block.cells()).toList());
        h.assertTrue(hollow.contains(WildBlocks.TORII.get()), "one cannot walk through a gate");
        for (BigBlock block : hollow) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockPos corner = corner(block, MIDDLE, facing);
                List<BlockPos> free = IntStream.range(0, block.cells()).filter(part -> !block.has(part)).mapToObj(part -> block.cell(corner, facing, part)).toList();
                free.forEach(cell -> h.setBlock(cell, Blocks.BRICKS));
                BlockState foot = putDown(h, player, block, MIDDLE, facing);
                h.assertTrue(foot.is(block) && block.isWhole(level, h.absolutePos(MIDDLE), foot), block + " toward " + facing + " does not go up round what stands in it: " + foot);
                h.assertTrue(free.stream().filter(cell -> !cell.equals(MIDDLE.below())).allMatch(cell -> h.getBlockState(cell).is(Blocks.BRICKS)), block + " toward " + facing + " took what stood in it as it went up");
                level.destroyBlock(h.absolutePos(MIDDLE), false);
                h.assertTrue(free.stream().filter(cell -> !cell.equals(MIDDLE.below())).allMatch(cell -> h.getBlockState(cell).is(Blocks.BRICKS)), block + " toward " + facing + " took what stood in it with it");
                h.assertTrue(parts(block).stream().allMatch(part -> h.getBlockState(block.cell(corner, facing, part)).isAir()), block + " toward " + facing + ": some is left");
                free.forEach(cell -> h.setBlock(cell, Blocks.AIR));
            }
        }
        h.succeed();
    }

    /** Under a gate one walks and shoots; not through its posts. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void oneWalksThroughTheGate(GameTestHelper h) {
        BigBlock torii = WildBlocks.TORII.get();
        putDown(h, h.makeMockPlayer(GameType.CREATIVE), torii, MIDDLE, Direction.NORTH);
        BlockPos corner = corner(torii, MIDDLE, Direction.NORTH);
        for (int x = 0; x < 7; x++) {
            Vec3 from = h.absoluteVec(new Vec3(corner.getX() + x + 0.5, corner.getY() + 1.5, corner.getZ() - 1)), to = from.add(0, 0, 3);
            boolean stopped = h.getLevel().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS;
            h.assertValueEqual(stopped, x == 1 || x == 5, "whether the gate stops one " + x + " from its end");
        }
        h.succeed();
    }

    /** Turned and mirrored as structures put it, it is whole. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void bigThingsTurnAndMirrorWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        BlockPos at = h.absolutePos(MIDDLE), first = new BlockPos(2, 2, 2);
        for (BigBlock block : big()) {
            BlockPos foot = first.offset(block.cell(BlockPos.ZERO, Direction.NORTH, block.foot())), last = block.cell(first, Direction.NORTH, block.cells() - 1);
            BlockState front = putDown(h, player, block, foot, Direction.NORTH);
            StructureTemplate template = new StructureTemplate();
            template.fillFromWorld(level, h.absolutePos(first), new Vec3i(last.getX() - 1, last.getY() - 1, last.getZ() - 1), false, Blocks.STRUCTURE_VOID);
            level.destroyBlock(h.absolutePos(foot), false);
            for (Mirror mirror : Mirror.values()) {
                for (Rotation rotation : Rotation.values()) {
                    StructurePlaceSettings settings = new StructurePlaceSettings().setMirror(mirror).setRotation(rotation);
                    template.placeInWorld(level, at, at, settings, RandomSource.create(0), Block.UPDATE_CLIENTS);
                    List<StructureTemplate.StructureBlockInfo> cells = template.filterBlocks(at, settings, block);
                    h.assertValueEqual(cells.size(), parts(block).size(), "the cells of " + block);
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

    /** One of its cells in the way, and none of it goes up; and each cell that stands in water has water in it. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void bigThingsNeedTheirRoom(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        for (BigBlock block : big()) {
            BlockPos last = block.cell(corner(block, MIDDLE, Direction.NORTH), Direction.NORTH, parts(block).getLast());
            h.setBlock(last, Blocks.STONE);
            BlockState there = putDown(h, player, block, MIDDLE, Direction.NORTH);
            h.assertTrue(there.isAir(), block + " went up with a stone in its way: " + there);
            h.setBlock(last, Blocks.WATER);
            BlockState dry = putDown(h, player, block, MIDDLE, Direction.NORTH), wet = h.getBlockState(last);
            h.assertTrue(!dry.getValue(BigBlock.WATERLOGGED) && wet.is(block) && wet.getValue(BigBlock.WATERLOGGED), block + " half in water: " + dry + ", " + wet);
            h.getLevel().destroyBlock(h.absolutePos(MIDDLE), false);
            h.setBlock(last, Blocks.AIR);
        }
        h.succeed();
    }

    // --- What is searched ---

    /** What the data says of one block or part: in which state. */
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
     * What has the block entity is what the data names, and the other way round. A big thing is one container: its main cell
     * alone has it; the cells beside that one are parts, each with the main one where the data says it is, and no other cell is
     * left out, so that none of it can be broken away.
     */
    @GameTest(template = ROOM, batch = BATCH)
    public static void theDataNamesEveryContainer(GameTestHelper h) throws IOException {
        ServerLevel level = h.getLevel();
        Player player = h.makeMockPlayer(GameType.CREATIVE);
        List<JsonObject> files = searchables(level);
        int searched = 0;
        for (Block block : all()) {
            String name = "apoc_facility:" + id(block);
            List<JsonObject> of = files.stream().filter(file -> file.getAsJsonArray("blocks").asList().stream().anyMatch(b -> b.getAsString().split("\\[")[0].equals(name))).toList();
            boolean container = block instanceof BigContainerBlock || block.defaultBlockState().hasBlockEntity();
            h.assertValueEqual(of.size(), container ? 1 : 0, "the files with " + block);
            if (!container) continue;
            searched++;
            if (!(block instanceof BigContainerBlock big)) continue;
            String main = name + "[part=" + big.main() + "]";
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
                putDown(h, player, big, MIDDLE, facing);
                BlockPos corner = corner(big, MIDDLE, facing), loot = big.cell(corner, facing, big.main());
                for (int part : parts(big)) {
                    BlockPos cell = big.cell(corner, facing, part);
                    h.assertValueEqual(level.getBlockEntity(h.absolutePos(cell)) instanceof ContainerShellBlockEntity, part == big.main(), "whether cell " + part + " of " + big + " is a container");
                    if (part == big.main()) continue;
                    BlockPos said = sides.containsKey(part) ? ContainerPropGameTests.main(cell, facing, sides.get(part)) : null;
                    h.assertTrue(cell.distManhattan(loot) == 1 ? loot.equals(said) : said == null && rest, "cell " + part + " of " + big + " toward " + facing + ": the data has its container " + sides.get(part) + " of it");
                }
                level.destroyBlock(h.absolutePos(MIDDLE), false);
            }
        }
        h.assertValueEqual(searched, SEARCHED, "containers");
        h.succeed();
    }

    // --- The rest ---

    /** Each has a name in both languages. None drops anything but the ground, which is itself; and nothing grows on that by itself. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachHasItsNameAndOnlyTheGroundDrops(GameTestHelper h) throws IOException {
        JsonObject english = file("lang/en_us.json"), chinese = file("lang/zh_cn.json");
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        h.assertValueEqual(all().size(), ALL, "blocks");
        for (Block block : all()) {
            BlockState state = block.defaultBlockState();
            h.assertTrue(english.has(block.getDescriptionId()) && chinese.has(block.getDescriptionId()), block + " has no name");
            List<ItemStack> got = Block.getDrops(state, h.getLevel(), h.absolutePos(BlockPos.ZERO), null, player, new ItemStack(Items.NETHERITE_PICKAXE));
            boolean ground = block instanceof TownGroundBlock;
            h.assertTrue(ground ? got.size() == 1 && got.getFirst().is(block.asItem()) && got.getFirst().getCount() == 1 : got.isEmpty(), block + " drops " + got);
            if (ground) h.assertTrue(!state.is(BlockTags.DIRT) && state.isSolidRender(h.getLevel(), h.absolutePos(BlockPos.ZERO)), block + " is earth for grass, or no whole block");
        }
        h.succeed();
    }

    /** The tags it goes by with others: what turns, what is of several cells and must not lose one, what is felled with a tree. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachIsInItsTags(GameTestHelper h) {
        Set<String> wrong = new TreeSet<>();
        for (Block block : all()) {
            BlockState usual = block.defaultBlockState();
            boolean turns = block.getStateDefinition().getPossibleStates().stream().anyMatch(s -> s.rotate(h.getLevel(), BlockPos.ZERO, Rotation.CLOCKWISE_90) != s);
            if (turns && !usual.is(tag("lostcities", "rotatable")) && !usual.is(BlockTags.STAIRS)) wrong.add(id(block) + ": lostcities:rotatable");
            if (block instanceof BigBlock) {
                for (TagKey<Block> tag : List.of(tag("lostcities", "notbreakable"), tag("c", "relocation_not_supported"), tag("create", "non_movable"))) if (!usual.is(tag)) wrong.add(id(block) + ": " + tag.location());
            }
            if (id(block).startsWith("great_") && !usual.is(BlockTags.LOGS)) wrong.add(id(block) + ": minecraft:logs");
            if (id(block).endsWith("_stairs") != usual.is(BlockTags.STAIRS) || id(block).endsWith("_slab") != usual.is(BlockTags.SLABS)) wrong.add(id(block) + ": minecraft:stairs, slabs");
            boolean tool = usual.is(BlockTags.MINEABLE_WITH_AXE) || usual.is(BlockTags.MINEABLE_WITH_PICKAXE) || usual.is(BlockTags.MINEABLE_WITH_SHOVEL) || usual.is(BlockTags.MINEABLE_WITH_HOE);
            if (!tool && usual.getDestroySpeed(h.getLevel(), BlockPos.ZERO) > 0.5f) wrong.add(id(block) + ": no tool");
        }
        // Bars as thin as a paper screen's: the infected break them, and so does a blast.
        if (!WildBlocks.LATTICE_PANEL.get().defaultBlockState().is(tag("apoc", "breakable"))) wrong.add("lattice_panel: apoc:breakable");
        h.assertTrue(wrong.isEmpty(), "not in their tags: " + wrong);
        h.succeed();
    }

    private static TagKey<Block> tag(String namespace, String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(namespace, name));
    }

    /** One climbs and shoots through a lattice that is broken, and not through one that is whole. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aBrokenLatticeLetsOneThrough(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 2, 1);
        for (Look.Condition look : Look.PANE.property().getPossibleValues()) {
            h.setBlock(at, WildBlocks.LATTICE_PANEL.get().defaultBlockState().setValue(Look.PANE.property(), look));
            h.assertValueEqual(h.getBlockState(at).getCollisionShape(h.getLevel(), h.absolutePos(at)).isEmpty(), look == Look.Condition.BROKEN, "whether one gets through a lattice that is " + look.getSerializedName());
        }
        for (Block block : List.of(WildBlocks.LEFT_BEHIND.get(), WildBlocks.WHITE_STRIP.get(), WildBlocks.OFFERING_SET.get(), WildBlocks.STEEL_CABLE.get(), WildBlocks.FERN.get())) {
            h.setBlock(at, block);
            h.assertTrue(h.getBlockState(at).getCollisionShape(h.getLevel(), h.absolutePos(at)).isEmpty(), block + " is in one's way");
        }
        h.succeed();
    }

    /** A look may have a body of its own: the figures by the way are as high as a child, the stone from the brook reaches to one's knee, and over it there is nothing. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theSeventhIsKneeHigh(GameTestHelper h) {
        BigBlock jizo = WildBlocks.JIZO.get();
        BlockPos at = new BlockPos(1, 2, 1);
        for (Look.Figure figure : Look.Figure.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockState foot = jizo.defaultBlockState().setValue(Look.FIGURE.property(), figure).setValue(BigBlock.FACING, facing).setValue(jizo.part(), 0);
                VoxelShape low = foot.getCollisionShape(h.getLevel(), h.absolutePos(at)), high = foot.setValue(jizo.part(), 1).getCollisionShape(h.getLevel(), h.absolutePos(at.above()));
                boolean stone = figure == Look.Figure.RIVER_STONE;
                h.assertTrue(stone ? high.isEmpty() && low.max(Direction.Axis.Y) < 0.7 : !high.isEmpty() && low.max(Direction.Axis.Y) == 1, figure + " facing " + facing + " is as high as " + low + " and " + high);
            }
        }
        h.succeed();
    }

    /** Where the ropes leave the head of a mast, and where they come down beside it, there is none of it: see {@link dev.apoc.facility.wild.RopeBlock}. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theRopesHaveRoomBesideTheMast(GameTestHelper h) {
        BigBlock head = WildBlocks.PYLON_HEAD.get();
        for (int[] at : new int[][] {{0, 0}, {8, 0}, {1, 2}, {7, 2}}) h.assertTrue(head.has(at[0] + 9 * (at[1] + 5)), "no rope in the head at " + at[0] + " " + at[1]);
        for (int[] at : new int[][] {{0, 0}, {8, 0}, {1, 2}, {7, 2}, {1, 1}, {7, 1}, {4, 4}}) {
            for (int z : new int[] {0, 2}) h.assertTrue(!head.has(at[0] + 9 * (at[1] + 5 * z)), "the head is in the rope's way at " + at[0] + " " + at[1] + " " + z);
        }
        h.succeed();
    }

    // --- Banks ---

    /** How high one stands in a quarter of a bank's block, x and z 0 or 1. */
    private static double height(VoxelShape body, int x, int z) {
        double px = 0.25 + 0.5 * x, pz = 0.25 + 0.5 * z;
        return body.toAabbs().stream().filter(box -> box.minX < px && px < box.maxX && box.minZ < pz && pz < box.maxZ).mapToDouble(box -> box.maxY).max().orElse(0);
    }

    /** From its foot to the step it leans on nobody rises more than he does without a jump, on every way up a bank there is. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void oneWalksUpABank(GameTestHelper h) {
        List<Block> banks = all().stream().filter(BankBlock.class::isInstance).toList();
        h.assertValueEqual(banks.size(), 5, "banks");
        BlockPos at = new BlockPos(1, 2, 1);
        for (Block bank : banks) {
            for (BlockState state : bank.getStateDefinition().getPossibleStates()) {
                h.setBlock(at.below(), Blocks.STONE);
                h.setBlock(at, state);
                VoxelShape body = state.getCollisionShape(h.getLevel(), h.absolutePos(at));
                h.assertTrue(state.isPathfindable(PathComputationType.LAND), state + " is no way for a mob");
                Direction behind = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite(), beside = state.getValue(HorizontalDirectionalBlock.FACING).getClockWise();
                for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                    double here = height(body, x, z);
                    for (Direction to : Direction.Plane.HORIZONTAL) {
                        int nx = x + to.getStepX(), nz = z + to.getStepZ();
                        // Out of the block: on to the step where it leans on one, or the foot of the next bank there, else on to the ground.
                        boolean leans = switch (state.getValue(BankBlock.SHAPE)) {
                            case STRAIGHT -> to == behind;
                            case INNER -> to == behind || to == beside;
                            case OUTER -> false;
                        };
                        double there = nx >= 0 && nx < 2 && nz >= 0 && nz < 2 ? height(body, nx, nz) : leans ? 1.25 : here;
                        h.assertTrue(there - here <= 0.6, state + ": one steps " + (there - here) + " to the " + to + " from " + x + ", " + z);
                    }
                }
                // Its highest quarter is where its corner is.
                Vec3i high = behind.getNormal().offset(beside.getNormal());
                h.assertValueEqual(height(body, high.getX() > 0 ? 1 : 0, high.getZ() > 0 ? 1 : 0), 12 / 16.0, "how high " + state + " is in its corner");
                h.assertTrue(state.getValue(BankBlock.SHAPE) != BankBlock.Shape.OUTER || height(body, high.getX() > 0 ? 0 : 1, high.getZ() > 0 ? 0 : 1) == 0, state + " is not low where it ends");
            }
        }
        h.succeed();
    }

    /** Two steps of one up to the east, one right after the other, a bank before each. */
    private static void slope(GameTestHelper h) {
        for (int x = 9; x <= 20; x++) {
            int floor = x < 13 ? 1 : x < 14 ? 2 : 3;
            for (int z = 9; z <= 13; z++) {
                h.setBlock(new BlockPos(x, floor, z), Blocks.STONE);
                if (x == 12 || x == 13) h.setBlock(new BlockPos(x, floor + 1, z), WildBlocks.TURF_BANK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.WEST));
            }
        }
    }

    /** Whoever only ever goes ahead comes up over a slope of banks, and where there is none stops at the step. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void oneGoesUpBanksWithoutAJump(GameTestHelper h) {
        slope(h);
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(10, 2, 11));
        zombie.setNoAi(true);
        for (boolean banks : new boolean[] {true, false}) {
            if (!banks) for (int z = 9; z <= 13; z++) h.setBlock(new BlockPos(12, 2, z), Blocks.AIR);
            Vec3 foot = h.absoluteVec(new Vec3(10.5, 2, 11.5));
            zombie.setPos(foot);
            zombie.setOnGround(true);
            for (int i = 0; i < 80; i++) zombie.move(MoverType.SELF, new Vec3(0.1, -0.1, 0));
            h.assertValueEqual(h.relativeVec(zombie.position()).y, banks ? 4.0 : 2.0, "how high one comes " + (banks ? "over" : "without") + " the banks");
        }
        h.succeed();
    }

    /** The infected find their way up a slope of banks (with a hop, as up stairs). */
    @GameTest(template = ROOM, batch = BATCH, timeoutTicks = 200)
    public static void theInfectedComeUpBanks(GameTestHelper h) {
        slope(h);
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(10, 2, 11));
        BlockPos top = h.absolutePos(new BlockPos(19, 4, 11));
        h.onEachTick(() -> {
            if (zombie.onGround() && zombie.getNavigation().isDone()) zombie.getNavigation().moveTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 1);
        });
        h.succeedWhen(() -> h.assertTrue(zombie.blockPosition().distManhattan(top) <= 1, "it is only at " + h.relativeVec(zombie.position())));
    }

    /** In a mirror and turned, a bank leans on what its step has become. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aBankTurnsWithItsStep(GameTestHelper h) {
        for (BlockState state : WildBlocks.TURF_BANK.get().getStateDefinition().getPossibleStates()) {
            for (Mirror mirror : Mirror.values()) {
                for (Rotation rotation : Rotation.values()) {
                    BlockState turned = state.mirror(mirror).rotate(h.getLevel(), BlockPos.ZERO, rotation);
                    h.assertTrue(turned.getValue(BankBlock.SHAPE) == state.getValue(BankBlock.SHAPE), state + " became " + turned);
                    VoxelShape from = state.getCollisionShape(h.getLevel(), BlockPos.ZERO), to = turned.getCollisionShape(h.getLevel(), BlockPos.ZERO);
                    for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                        BlockPos q = StructureTemplate.transform(new BlockPos(2 * x - 1, 0, 2 * z - 1), mirror, rotation, BlockPos.ZERO);
                        h.assertValueEqual(height(to, q.getX() > 0 ? 1 : 0, q.getZ() > 0 ? 1 : 0), height(from, x, z), state + ", " + mirror + ", " + rotation + ", at " + x + ", " + z);
                    }
                }
            }
        }
        h.succeed();
    }

    /** What measures the land sees the ground under a bank; and it goes with that. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aBankIsNoGround(GameTestHelper h) {
        BlockPos floor = new BlockPos(1, 1, 1);
        for (Block bank : all().stream().filter(BankBlock.class::isInstance).toList()) {
            h.setBlock(floor, Blocks.STONE);
            h.setBlock(floor.above(), bank);
            for (Heightmap.Types map : List.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.OCEAN_FLOOR)) {
                h.assertTrue(!map.isOpaque().test(h.getBlockState(floor.above())), map + " takes " + bank + " for ground");
            }
            h.assertBlockPresent(bank, floor.above());
            h.setBlock(floor, Blocks.AIR);
            h.assertTrue(h.getBlockState(floor.above()).isAir(), bank + " floats");
        }
        h.succeed();
    }

    // --- Their pictures ---

    private static JsonObject file(String path) throws IOException {
        try (InputStream in = WildBlockGameTests.class.getResourceAsStream("/assets/apoc_facility/" + path)) {
            return in == null ? null : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /**
     * Each has its blockstates, its item's model and, if one can bump into it, its shape: see {@link #ALL_DRAWN}. Those that are
     * there say something of every state, and neither they nor the shapes name what the block has not: a hollow thing's
     * blockstates have the cells of its shape file and no others.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachIsDrawn(GameTestHelper h) throws IOException {
        Set<String> blockstates = new TreeSet<>(), items = new TreeSet<>(), shapes = Shapes.missing(), wrong = new TreeSet<>();
        for (Block block : all()) {
            String id = id(block);
            if (file("models/item/" + id + ".json") == null) items.add(id);
            JsonObject shape = file("shapes/" + id + ".json"), drawn = file("blockstates/" + id + ".json");
            if (shape != null) {
                for (String when : shape.keySet()) if (when.contains("=")) values("[" + when + "]").forEach((name, value) -> check(block, name, value, wrong));
            }
            if (drawn == null) {
                blockstates.add(id);
                continue;
            }
            if (drawn.has("variants")) wrong.addAll(wrongs(block, drawn.getAsJsonObject("variants").keySet()));
            if (drawn.has("multipart")) {
                for (JsonElement part : drawn.getAsJsonArray("multipart")) if (part.getAsJsonObject().has("when")) unknown(block, part.getAsJsonObject().getAsJsonObject("when"), wrong);
            }
        }
        shapes.removeIf(id -> all().stream().noneMatch(block -> id(block).equals(id)));
        LOGGER.info("Of {} blocks of the wild, {} have no blockstates: {}", all().size(), blockstates.size(), blockstates);
        LOGGER.info("... {} no item model: {}", items.size(), items);
        LOGGER.info("... {} no shape: {}", shapes.size(), shapes);
        h.assertTrue(wrong.isEmpty(), "blockstates or shapes that are not the block's: " + wrong);
        if (ALL_DRAWN) h.assertTrue(blockstates.isEmpty() && items.isEmpty() && shapes.isEmpty(), "without blockstates: " + blockstates + ", item model: " + items + ", shape: " + shapes);
        h.succeed();
    }

    /** What is wrong with {@code variants}, the keys of the blockstates of {@code block}. */
    private static Set<String> wrongs(Block block, Set<String> variants) {
        Set<String> wrong = new TreeSet<>();
        Map<Map<String, String>, Integer> keys = new HashMap<>();
        Set<Set<String>> kinds = new HashSet<>();
        for (String variant : variants) {
            Map<String, String> key = variant.isEmpty() ? Map.of() : values("[" + variant + "]");
            key.forEach((name, value) -> check(block, name, value, wrong));
            keys.merge(key, 1, Integer::sum);
            kinds.add(Set.copyOf(key.keySet()));
        }
        if (!wrong.isEmpty()) return wrong;
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            int fit = 0;
            for (Set<String> kind : kinds) {
                Map<String, String> key = new HashMap<>();
                for (String name : kind) key.put(name, value(state, block.getStateDefinition().getProperty(name)));
                fit += keys.getOrDefault(key, 0);
            }
            if (fit != 1) wrong.add(state + " has " + fit);
        }
        return wrong;
    }

    private static void unknown(Block block, JsonObject when, Set<String> wrong) {
        for (Map.Entry<String, JsonElement> e : when.entrySet()) {
            if (e.getValue().isJsonArray()) {
                e.getValue().getAsJsonArray().forEach(one -> unknown(block, one.getAsJsonObject(), wrong));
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
