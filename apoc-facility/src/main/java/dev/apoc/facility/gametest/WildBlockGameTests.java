package dev.apoc.facility.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.Shapes;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.town.TownGroundBlock;
import dev.apoc.facility.wild.SnowSlopeBlock;
import dev.apoc.facility.wild.WildBlocks;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredBlock;
import org.slf4j.Logger;

/** The blocks of the open country's places ({@link WildBlocks}): what holds for all of a kind, hollow things among them. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class WildBlockGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty", ROOM = "gametest/empty_48", BATCH = "wild_blocks";
    /** How many there are of all, of the big ones and of those that are searched, batch by batch. */
    private static final int ALL = 67, BIG = 23, SEARCHED = 2;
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
     * cells all of it goes; nothing drops but the wood of trees.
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
        Set<Item> wood = Set.of(Items.SPRUCE_LOG, Items.OAK_LOG, Items.CHARCOAL);
        h.assertTrue(dropped(h).stream().allMatch(stack -> wood.contains(stack.getItem())), "something dropped");
        h.succeed();
    }

    /**
     * A roof under snow climbs a quarter of a block every half: over each half of a piece one stands so high, and where the low one ends the high one goes on. It keeps out
     * the light from above, thin as it looks; and its corners, turned about in a mirror, are those of the other side.
     */
    @GameTest(template = EMPTY)
    public static void aRoofUnderSnowClimbsAndKeepsLightOut(GameTestHelper h) {
        Block roof = WildBlocks.ROOF_SNOW_SLOPE.get();
        Property<SnowSlopeBlock.Slope> slope = SnowSlopeBlock.SLOPE.property();
        for (Direction way : Direction.Plane.HORIZONTAL) {
            BlockState low = roof.defaultBlockState().setValue(BigBlock.FACING, way).setValue(slope, SnowSlopeBlock.Slope.LOW), high = low.setValue(slope, SnowSlopeBlock.Slope.HIGH);
            double[] heights = {top(h, low, way.getOpposite()), top(h, low, way), top(h, high, way.getOpposite()), top(h, high, way)};
            for (int i = 1; i < 4; i++) h.assertTrue(Math.abs(heights[i] - heights[i - 1] - 0.25) < 1e-6, "toward " + way + " it climbs " + Arrays.toString(heights));
        }
        for (BlockState state : roof.getStateDefinition().getPossibleStates()) {
            h.assertTrue(state.canOcclude() && state.useShapeForLightOcclusion() && Block.isFaceFull(state.getOcclusionShape(h.getLevel(), BlockPos.ZERO), Direction.DOWN), "light falls through " + state);
            String its = state.getValue(slope).getSerializedName(), other = state.mirror(Mirror.FRONT_BACK).getValue(slope).getSerializedName();
            h.assertTrue(other.equals(its.endsWith("_left") ? its.replace("_left", "_right") : its.replace("_right", "_left")), its + " is " + other + " in a mirror");
        }
        h.succeed();
    }

    /** How high one stands on the half of {@code state} that lies to {@code side}. */
    private static double top(GameTestHelper h, BlockState state, Direction side) {
        VoxelShape shape = state.getCollisionShape(h.getLevel(), BlockPos.ZERO);
        return shape.max(Direction.Axis.Y, 0.5 + 0.25 * side.getStepZ(), 0.5 + 0.25 * side.getStepX());
    }

    /** What lies about there; it is taken up. */
    private static List<ItemStack> dropped(GameTestHelper h) {
        List<ItemEntity> there = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(MIDDLE)).inflate(16));
        there.forEach(ItemEntity::discard);
        return there.stream().map(ItemEntity::getItem).toList();
    }

    /** The wood of the great trees: how many logs of a live one; as many of another wood of a dead one, half as much charcoal of a burnt one. */
    private static final Map<DeferredBlock<BigBlock>, Integer> LOGS = Map.of(WildBlocks.GREAT_TRUNK, 8, WildBlocks.GREAT_TRUNK_TOP, 4, WildBlocks.GREAT_ROOTS, 6, WildBlocks.GREAT_LOG, 6, WildBlocks.GREAT_STUMP, 3);

    private static ItemStack wood(BlockState state) {
        if (state.is(WildBlocks.TREE_ROOT)) return new ItemStack(Items.STICK);
        int logs = LOGS.entrySet().stream().filter(e -> state.is(e.getKey())).findFirst().orElseThrow().getValue();
        String kind = state.getProperties().stream().filter(p -> p.getName().equals("kind")).findFirst().map(p -> state.getValue(p).toString()).orElse("CEDAR");
        return switch (kind) {
            case "DEAD", "GREY" -> new ItemStack(Items.OAK_LOG, logs);
            case "BURNT" -> new ItemStack(Items.CHARCOAL, Math.max(1, logs / 2));
            default -> new ItemStack(Items.SPRUCE_LOG, logs);
        };
    }

    /** Every piece of a great tree gives its wood, whatever its kind, its cell and what it is cut with; so does a root. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachPieceOfAGreatTreeGivesItsWood(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        for (Block block : Stream.concat(LOGS.keySet().stream(), Stream.of(WildBlocks.TREE_ROOT)).<Block>map(DeferredBlock::get).toList()) {
            h.assertTrue(block.defaultBlockState().is(BlockTags.MINEABLE_WITH_AXE) && !block.defaultBlockState().requiresCorrectToolForDrops(), block + " is not cut with an axe, or with nothing else");
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                for (ItemStack tool : List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_AXE))) {
                    List<ItemStack> got = Block.getDrops(state, h.getLevel(), h.absolutePos(BlockPos.ZERO), null, player, tool);
                    h.assertTrue(got.size() == 1 && ItemStack.matches(got.getFirst(), wood(state)), state + " cut with " + tool + " gives " + got);
                }
            }
        }
        h.succeed();
    }

    /** The whole of it once: by hand, with an axe or in a blast, whichever of its cells is hit, and no other cell gives any more. */
    @GameTest(template = ROOM, batch = BATCH)
    public static void aGreatTreeGivesItsWoodOnce(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "[Woodcutter]"));
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(Vec3.atCenterOf(h.absolutePos(MIDDLE)));
        for (BigBlock block : LOGS.keySet().stream().map(DeferredBlock::get).toList()) {
            List<BlockState> kinds = block.getStateDefinition().getPossibleStates().stream()
                    .filter(s -> s.getValue(block.part()) == block.foot() && s.getValue(BigBlock.FACING) == Direction.NORTH && !s.getValue(BigBlock.WATERLOGGED)).toList();
            List<Integer> parts = parts(block);
            BlockPos corner = corner(block, MIDDLE, Direction.NORTH);
            for (int i = 0; i < Math.max(parts.size(), 3 * kinds.size()); i++) {
                BlockState state = kinds.get(i % kinds.size());
                int part = parts.get(i % parts.size()), how = (i / kinds.size() + i) % 3;
                h.setBlock(MIDDLE, state);
                block.setPlacedBy(level, h.absolutePos(MIDDLE), state, null, ItemStack.EMPTY);
                h.assertTrue(block.isWhole(level, h.absolutePos(MIDDLE), state), state + " is not all there");
                BlockPos cell = h.absolutePos(block.cell(corner, Direction.NORTH, part));
                if (how == 2) {
                    level.explode(null, cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
                } else {
                    player.setItemInHand(InteractionHand.MAIN_HAND, how == 0 ? ItemStack.EMPTY : new ItemStack(Items.IRON_AXE));
                    h.assertTrue(player.gameMode.destroyBlock(cell), state + " was not broken at its cell " + part);
                }
                for (int p : parts) h.assertTrue(h.getBlockState(block.cell(corner, Direction.NORTH, p)).isAir(), "cell " + p + " of " + state + " is left");
                List<ItemStack> got = dropped(h);
                h.assertTrue(got.size() == 1 && ItemStack.matches(got.getFirst(), wood(state)), state + " broken at its cell " + part + (how == 0 ? " by hand" : how == 1 ? " with an axe" : " by a blast") + " gave " + got);
            }
        }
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

    /** Each has a name in both languages. None drops anything but trees ({@link #eachPieceOfAGreatTreeGivesItsWood}) and the ground, which is itself; and nothing grows on that by itself. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void eachHasItsNameAndOnlyTreesAndTheGroundDrop(GameTestHelper h) throws IOException {
        JsonObject english = file("lang/en_us.json"), chinese = file("lang/zh_cn.json");
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        h.assertValueEqual(all().size(), ALL, "blocks");
        for (Block block : all()) {
            BlockState state = block.defaultBlockState();
            h.assertTrue(english.has(block.getDescriptionId()) && chinese.has(block.getDescriptionId()), block + " has no name");
            if (block == WildBlocks.TREE_ROOT.get() || LOGS.keySet().stream().anyMatch(state::is)) continue;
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
        for (Block block : List.of(WildBlocks.LEFT_BEHIND.get(), WildBlocks.WHITE_STRIP.get(), WildBlocks.OFFERING_SET.get(), WildBlocks.STEEL_CABLE.get(), WildBlocks.FERN.get(), WildBlocks.GRAVE_POST.get(), WildBlocks.SPIDER_LILY.get())) {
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
