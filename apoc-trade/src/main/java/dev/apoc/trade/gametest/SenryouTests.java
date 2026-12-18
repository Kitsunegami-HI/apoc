package dev.apoc.trade.gametest;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.senryou.ManekiNekoBlock;
import dev.apoc.trade.senryou.NorenBlock;
import dev.apoc.trade.senryou.SenryouBlocks;
import dev.apoc.trade.senryou.SenryouTruckBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StructureBlock;
import net.minecraft.world.level.block.state.properties.StructureMode;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 千両屋, the shopkeeper's truck with its stall open ({@code apoc_trade:senryou_ya}): the template has the truck and every
 * fixture, and placed (as it is, and turned) the truck holds together, faces where the template turned it, and has its
 * maneki-neko on the counter, its noren reading 千 両 屋 from the nose back, its lanterns lit and an aisle for the
 * shopkeeper; none of it breaks in survival. Its rear doors open and shut from the back, and open, one walks in.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class SenryouTests {
    private static final String TEMPLATE = "senryou_ya";

    private SenryouTests() {}

    @GameTest(template = TEMPLATE)
    public static void templateHasTheShop(GameTestHelper h) {
        StructureTemplate template = h.getLevel().getStructureManager().get(ApocTrade.id(TEMPLATE))
                .orElseThrow(() -> new AssertionError("no template " + TEMPLATE));
        h.assertTrue(template.getSize().equals(new Vec3i(4, 5, 7)), TEMPLATE + " is " + template.getSize() + ", not 4 x 5 x 7");
        h.assertTrue(count(template, SenryouBlocks.MANEKI_NEKO.get()) == 1, "not one maneki-neko in " + TEMPLATE);
        h.assertTrue(count(template, SenryouBlocks.NOREN.get()) == 3, "not three noren panels in " + TEMPLATE);
        h.assertTrue(count(template, SenryouBlocks.CHOCHIN.get()) == 3, "not three chōchin in " + TEMPLATE);
        h.assertTrue(count(template, SenryouBlocks.CRYSTAL_LANTERN.get()) == 1, "not one crystal lantern in " + TEMPLATE);
        h.assertTrue(count(template, SenryouBlocks.TRUCK.get()) >= 60, "too little truck in " + TEMPLATE);
        h.succeed();
    }

    /**
     * Its shopkeeper's marker, for apoc-ark to put her in by when it puts the stall in the landing area: one data marker,
     * at her post in the aisle (X 2, Y 1, Z 4), apoc-companion's companion facing the counter, opening shop where she stands.
     */
    @GameTest(template = TEMPLATE)
    public static void templateMarksTheShopkeeper(GameTestHelper h) {
        StructureTemplate template = h.getLevel().getStructureManager().get(ApocTrade.id(TEMPLATE))
                .orElseThrow(() -> new AssertionError("no template " + TEMPLATE));
        List<StructureTemplate.StructureBlockInfo> markers = template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.STRUCTURE_BLOCK);
        h.assertTrue(markers.size() == 1, "markers: " + markers);
        StructureTemplate.StructureBlockInfo marker = markers.getFirst();
        h.assertTrue(marker.pos().equals(new BlockPos(2, 1, 4)) && marker.state().getValue(StructureBlock.MODE) == StructureMode.DATA,
                "the marker is not a data marker at her post: " + marker);
        String metadata = marker.nbt() == null ? "" : marker.nbt().getString("metadata");
        h.assertTrue(metadata.equals("apoc_ark:entity apoc_companion:companion west {open_shop:1b}"), "the marker says " + metadata);
        h.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void shopStands(GameTestHelper h) {
        check(h);
    }

    @GameTest(template = TEMPLATE, rotationSteps = 1)
    public static void shopStandsTurned(GameTestHelper h) {
        check(h);
    }

    @GameTest(template = TEMPLATE, rotationSteps = 2)
    public static void shopStandsTurnedRound(GameTestHelper h) {
        check(h);
    }

    @GameTest(template = TEMPLATE)
    public static void rearDoorsOpenAndShut(GameTestHelper h) {
        doors(h);
    }

    @GameTest(template = TEMPLATE, rotationSteps = 3)
    public static void rearDoorsOpenAndShutTurned(GameTestHelper h) {
        doors(h);
    }

    /**
     * Shut, the doors close the doorway; using the counter leaves them be; using them from behind opens them, in every
     * cell, and then one can stand in the doorway and walk up the aisle; using the back from inside shuts them again.
     */
    private static void doors(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos anyCell = null;
        AABB box = h.getBounds();
        for (BlockPos pos : BlockPos.betweenClosed((int) Math.floor(box.minX), (int) Math.floor(box.minY), (int) Math.floor(box.minZ),
                (int) Math.ceil(box.maxX), (int) Math.ceil(box.maxY), (int) Math.ceil(box.maxZ))) {
            if (level.getBlockState(pos).is(SenryouBlocks.TRUCK.get())) {
                anyCell = pos.immutable();
                break;
            }
        }
        h.assertTrue(anyCell != null, "no truck");
        BlockPos cell = anyCell;
        BlockState some = level.getBlockState(cell);
        BlockPos origin = SenryouTruckBlock.origin(cell, some);
        Direction facing = some.getValue(SenryouTruckBlock.FACING);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        // The shopkeeper's marker in the aisle is apoc-ark's to put her in by (the template placed as it is here keeps it).
        BlockPos post = SenryouTruckBlock.cell(origin, facing, 0).relative(facing.getClockWise(), 1).above(1).relative(facing.getOpposite(), 4);
        if (level.getBlockState(post).is(Blocks.STRUCTURE_BLOCK)) level.setBlock(post, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        // A player standing in the doorway on the box's floor, from inside the box to the step; and further in.
        AABB doorway = new AABB(SenryouTruckBlock.world(origin, facing, 19.2, 12.5, 100), SenryouTruckBlock.world(origin, facing, 28.8, 41, 111.9));
        AABB aisle = new AABB(SenryouTruckBlock.world(origin, facing, 19.2, 12.5, 40), SenryouTruckBlock.world(origin, facing, 28.8, 41, 107));
        h.assertTrue(!level.noCollision(doorway), "the shut doors leave the doorway clear");
        h.assertTrue(level.noCollision(aisle), "the aisle is blocked");

        InteractionResult counter = use(level, player, origin, facing, 8, 24, 72, Direction.UP);
        h.assertTrue(!counter.consumesAction() && !open(level, cell), "using the counter worked the doors");
        h.assertTrue(use(level, player, origin, facing, 24, 30, 110, facing.getOpposite()).consumesAction(), "the doors did not open");
        h.assertTrue(open(level, cell), "the doors are not open");
        for (int part = 0; part < SenryouTruckBlock.WIDTH * SenryouTruckBlock.HEIGHT * SenryouTruckBlock.LENGTH; part++) {
            BlockPos at = SenryouTruckBlock.cell(origin, facing, part);
            BlockState st = level.getBlockState(at);
            if (!st.is(SenryouBlocks.TRUCK.get())) continue;
            h.assertTrue(st.getValue(SenryouTruckBlock.OPEN), "the cell at " + at + " is still shut");
            h.assertTrue(st.getDestroySpeed(level, at) < 0, "open, the truck breaks at " + at);
        }
        h.assertTrue(level.noCollision(doorway), "the open doorway is blocked");
        h.assertTrue(level.noCollision(aisle), "the aisle is blocked with the doors open");

        h.assertTrue(use(level, player, origin, facing, 4, 30, 108, facing).consumesAction(), "the doors did not shut from inside");
        h.assertTrue(!open(level, cell), "the doors are not shut");
        h.assertTrue(!level.noCollision(doorway), "the doors shut again leave the doorway clear");
        h.succeed();
    }

    private static boolean open(ServerLevel level, BlockPos cell) {
        return level.getBlockState(cell).getValue(SenryouTruckBlock.OPEN);
    }

    /** {@code player} uses the truck at the point (x, y, z) in its own pixels, on a face looking {@code side}. */
    private static InteractionResult use(ServerLevel level, ServerPlayer player, BlockPos origin, Direction facing, double x, double y, double z,
            Direction side) {
        Vec3 at = SenryouTruckBlock.world(origin, facing, x, y, z);
        BlockPos pos = BlockPos.containing(at);
        return level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(at, side, pos, false));
    }

    private static int count(StructureTemplate template, Block block) {
        return template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), block).size();
    }

    private static void check(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Map<BlockPos, BlockState> truck = new HashMap<>();
        List<BlockPos> cats = new ArrayList<>(), noren = new ArrayList<>(), chochin = new ArrayList<>(), lanterns = new ArrayList<>();
        AABB box = h.getBounds();
        for (BlockPos pos : BlockPos.betweenClosed((int) Math.floor(box.minX) - 1, (int) Math.floor(box.minY) - 1, (int) Math.floor(box.minZ) - 1,
                (int) Math.ceil(box.maxX), (int) Math.ceil(box.maxY), (int) Math.ceil(box.maxZ))) {
            BlockState s = level.getBlockState(pos);
            if (s.is(SenryouBlocks.TRUCK.get())) truck.put(pos.immutable(), s);
            else if (s.is(SenryouBlocks.MANEKI_NEKO.get())) cats.add(pos.immutable());
            else if (s.is(SenryouBlocks.NOREN.get())) noren.add(pos.immutable());
            else if (s.is(SenryouBlocks.CHOCHIN.get())) chochin.add(pos.immutable());
            else if (s.is(SenryouBlocks.CRYSTAL_LANTERN.get())) lanterns.add(pos.immutable());
        }
        h.assertTrue(truck.size() >= 60, "only " + truck.size() + " cells of the truck");
        // Every cell agrees where the truck's nose-left-bottom cell is and which way it faces, and stands where its part says.
        BlockPos origin = null;
        Direction facing = null;
        for (Map.Entry<BlockPos, BlockState> e : truck.entrySet()) {
            BlockPos o = SenryouTruckBlock.origin(e.getKey(), e.getValue());
            Direction f = e.getValue().getValue(SenryouTruckBlock.FACING);
            if (origin == null) {
                origin = o;
                facing = f;
            }
            h.assertTrue(o.equals(origin) && f == facing, "the cell at " + e.getKey() + " is of another truck: " + o + " " + f);
            h.assertTrue(SenryouTruckBlock.cell(o, f, e.getValue().getValue(SenryouTruckBlock.PART)).equals(e.getKey()),
                    "the cell at " + e.getKey() + " is out of place");
            h.assertTrue(e.getValue().getDestroySpeed(level, e.getKey()) < 0, "the truck breaks at " + e.getKey());
        }
        Direction expected = h.getTestRotation().rotate(Direction.NORTH);
        h.assertTrue(facing == expected, "the truck faces " + facing + ", not " + expected);
        Direction shopSide = facing.getCounterClockWise();
        // The maneki-neko on the counter, beckoning to the shop side.
        h.assertTrue(cats.size() == 1 && cats.getFirst().equals(at(origin, facing, 0, 2, 3)), "no maneki-neko on the counter: " + cats);
        BlockState cat = level.getBlockState(cats.getFirst());
        h.assertTrue(cat.getValue(ManekiNekoBlock.FACING) == shopSide && cat.getValue(ManekiNekoBlock.LOW), "the maneki-neko is " + cat);
        h.assertTrue(cat.getDestroySpeed(level, cats.getFirst()) < 0, "the maneki-neko breaks");
        // The noren over the opening, 千 両 屋 from the nose back, to the shop side.
        h.assertTrue(noren.size() == 3, "noren: " + noren);
        NorenBlock.Glyph[] reads = {NorenBlock.Glyph.SEN, NorenBlock.Glyph.RYO, NorenBlock.Glyph.YA};
        for (int k = 0; k < 3; k++) {
            BlockState panel = level.getBlockState(at(origin, facing, 0, 3, 3 + k));
            h.assertTrue(panel.is(SenryouBlocks.NOREN.get()) && panel.getValue(NorenBlock.GLYPH) == reads[k]
                    && panel.getValue(NorenBlock.FACING) == shopSide, "the noren's panel " + k + " is " + panel);
        }
        // The lanterns: chōchin at both ends of the awning and one inside, the crystal lantern on the roof; all lit.
        List<BlockPos> wantChochin = List.of(at(origin, facing, -1, 3, 2), at(origin, facing, -1, 3, 6), at(origin, facing, 1, 3, 4));
        h.assertTrue(chochin.size() == 3 && chochin.containsAll(wantChochin), "chōchin at " + chochin + ", not " + wantChochin);
        h.assertTrue(lanterns.equals(List.of(at(origin, facing, 1, 4, 2))), "the crystal lantern is at " + lanterns);
        for (BlockPos p : wantChochin) h.assertTrue(level.getLightEmission(p) > 0, "the chōchin at " + p + " is dark");
        h.assertTrue(level.getLightEmission(lanterns.getFirst()) > level.getLightEmission(wantChochin.getFirst()), "the crystal lantern is no brighter");
        // The aisle behind the counter is open, for the shopkeeper: her marker at her post, nothing else.
        for (int y = 1; y <= 2; y++) {
            for (int z = 2; z <= 5; z++) {
                BlockPos p = at(origin, facing, 1, y, z);
                boolean post = y == 1 && z == 4 && level.getBlockState(p).is(Blocks.STRUCTURE_BLOCK);
                h.assertTrue(level.getBlockState(p).isAir() || post, "the aisle is blocked at " + p + ": " + level.getBlockState(p));
            }
        }
        h.succeed();
    }

    /** Where the truck's cell (x, y, z) is; x = -1 is the shop lane on its left. */
    private static BlockPos at(BlockPos origin, Direction facing, int x, int y, int z) {
        return origin.relative(facing.getClockWise(), x).above(y).relative(facing.getOpposite(), z);
    }
}
