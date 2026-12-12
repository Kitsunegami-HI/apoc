package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.medical.AmbulanceBlock;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.wreck.WreckVehicleBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The wrecked ambulance, a vehicle of 2 x 3 x 5 cells: it goes up whole, comes down whole, and turns and mirrors whole. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class WreckVehicleGameTests {
    private static final String ROOM = "gametest/empty_48";

    private WreckVehicleGameTests() {}

    /** Puts an ambulance down by its item on the block below {@code origin}, the player looking south. */
    private static void putDown(GameTestHelper h, BlockPos origin) {
        h.setBlock(origin.below(), Blocks.STONE.defaultBlockState());
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(0f);
        BlockPos floor = h.absolutePos(origin.below());
        ItemStack stack = new ItemStack(MedicalBlocks.AMBULANCE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
    }

    /**
     * The nose faces the player who put it down; the cells run back (south) from the nose and to its right (east). Taking
     * out one cell takes them all, and nothing drops.
     */
    @GameTest(template = ROOM)
    public static void anAmbulanceGoesUpWholeAndComesDownWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        AmbulanceBlock block = MedicalBlocks.AMBULANCE.get();
        BlockPos origin = new BlockPos(4, 2, 4);
        putDown(h, origin);
        BlockState nose = h.getBlockState(origin);
        h.assertTrue(nose.is(block) && nose.getValue(WreckVehicleBlock.FACING) == Direction.NORTH && nose.getValue(AmbulanceBlock.PART) == 0,
                "the nose-left-bottom cell is not where it was put, facing the player: " + nose);
        h.assertTrue(block.isWhole(level, h.absolutePos(origin), nose), "the ambulance is not all there");
        h.assertTrue(h.getBlockState(origin.east().above(2).south(4)).getValue(AmbulanceBlock.PART) == 29,
                "the last cell is not at the back right top");
        BlockPos noseTop = origin.above(2);
        h.assertTrue(h.getBlockState(noseTop).getShape(level, h.absolutePos(noseTop)).isEmpty(), "the air over the hood is solid");
        BlockPos backTop = origin.above(2).south(4);
        h.assertFalse(h.getBlockState(backTop).getShape(level, h.absolutePos(backTop)).isEmpty(), "the top of the box is not solid");
        h.assertFalse(h.getBlockState(origin).getCollisionShape(level, h.absolutePos(origin)).isEmpty(), "the nose has nothing to bump into");

        level.destroyBlock(h.absolutePos(origin.east().above().south(2)), true);
        for (int part = 0; part < block.cells(); part++) {
            BlockPos cell = block.cell(origin, Direction.NORTH, part);
            h.assertTrue(h.getBlockState(cell).isAir(), "cell " + part + " is left after the ambulance was broken into");
        }
        AABB around = new AABB(h.absolutePos(origin)).inflate(8);
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, around).isEmpty(), "breaking the ambulance dropped something");
        h.succeed();
    }

    /** Water poured against the air over the hood runs off it: no cell is washed out, so the vehicle stands. */
    @GameTest(template = ROOM, timeoutTicks = 200)
    public static void waterDoesNotWashAnAmbulanceAway(GameTestHelper h) {
        AmbulanceBlock block = MedicalBlocks.AMBULANCE.get();
        BlockPos origin = new BlockPos(4, 2, 4);
        putDown(h, origin);
        BlockPos noseTop = origin.above(2), spring = noseTop.north();
        // Walled in but for the side toward the hood: water goes where it can fall first, so give it nowhere else.
        for (BlockPos wall : new BlockPos[] {spring.below(), spring.north(), spring.east(), spring.west()}) {
            h.setBlock(wall, Blocks.STONE.defaultBlockState());
        }
        h.setBlock(spring, Blocks.WATER.defaultBlockState());
        h.runAfterDelay(100, () -> {
            h.assertTrue(block.isWhole(h.getLevel(), h.absolutePos(origin), h.getBlockState(origin)), "water washed the ambulance away");
            h.assertTrue(h.getBlockState(noseTop).is(block), "water took the cell over the hood");
            h.succeed();
        });
    }

    /** One cell in the way, and none of it goes up. */
    @GameTest(template = ROOM)
    public static void anAmbulanceNeedsRoomForEveryCell(GameTestHelper h) {
        BlockPos origin = new BlockPos(4, 2, 4);
        h.setBlock(origin.east().above(2).south(4), Blocks.STONE.defaultBlockState());
        putDown(h, origin);
        h.assertTrue(h.getBlockState(origin).isAir(), "the ambulance went up with a stone in its way");
        h.succeed();
    }

    /** Placed turned and mirrored, as a structure would put it, every cell still finds its vehicle whole. */
    @GameTest(template = ROOM)
    public static void aTurnedOrMirroredAmbulanceStaysWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        AmbulanceBlock block = MedicalBlocks.AMBULANCE.get();
        BlockPos origin = new BlockPos(2, 2, 2);
        putDown(h, origin);
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, h.absolutePos(origin), new Vec3i(2, 3, 5), false, Blocks.STRUCTURE_VOID);
        Rotation[] rotations = {Rotation.CLOCKWISE_90, Rotation.NONE, Rotation.NONE, Rotation.COUNTERCLOCKWISE_90};
        Mirror[] mirrors = {Mirror.NONE, Mirror.LEFT_RIGHT, Mirror.FRONT_BACK, Mirror.LEFT_RIGHT};
        BlockPos[] places = {new BlockPos(16, 2, 16), new BlockPos(32, 2, 16), new BlockPos(16, 2, 32), new BlockPos(32, 2, 32)};
        for (int i = 0; i < places.length; i++) {
            BlockPos at = h.absolutePos(places[i]);
            template.placeInWorld(level, at, at, new StructurePlaceSettings().setRotation(rotations[i]).setMirror(mirrors[i]),
                    RandomSource.create(i), Block.UPDATE_CLIENTS);
            int cells = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-7, 0, -7), at.offset(7, 3, 7))) {
                BlockState state = level.getBlockState(p);
                if (!state.is(block)) continue;
                cells++;
                h.assertTrue(block.isWhole(level, p, state),
                        "turned " + rotations[i] + ", mirrored " + mirrors[i] + ": the cell at " + p + " (" + state + ") finds no whole vehicle");
            }
            h.assertTrue(cells == block.cells(), "turned " + rotations[i] + ", mirrored " + mirrors[i] + ": " + cells + " cells");
        }
        h.succeed();
    }
}
