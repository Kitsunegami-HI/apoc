package dev.apoc.ark.cabin;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/** One housewarming gift on allocation. No furniture is regenerated on login or expansion. */
final class CabinFurnishings {
    private CabinFurnishings() {}

    static void welcome(ServerLevel level, BlockPos centre) {
        Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
        // East: sleeping nook, bedside light and a woven runner.
        BlockState bed = Blocks.GREEN_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        plan.put(centre.offset(3, 0, -3), bed.setValue(BedBlock.PART, BedPart.HEAD));
        plan.put(centre.offset(3, 0, -2), bed.setValue(BedBlock.PART, BedPart.FOOT));
        plan.put(centre.offset(2, 0, -3), Blocks.BARREL.defaultBlockState());
        plan.put(centre.offset(2, 1, -3), Blocks.LANTERN.defaultBlockState());
        for (int x = 1; x <= 2; x++) {
            for (int z = -1; z <= 1; z++) {
                plan.put(centre.offset(x, 0, z), (z == 0 ? Blocks.GREEN_CARPET : Blocks.WHITE_CARPET).defaultBlockState());
            }
        }
        // A small writing desk, a chair and a low bookcase on the opposite wall.
        plan.put(centre.offset(-3, 0, -3), Blocks.BOOKSHELF.defaultBlockState());
        plan.put(centre.offset(-3, 1, -3), Blocks.BOOKSHELF.defaultBlockState());
        plan.put(centre.offset(-3, 2, -3), Blocks.POTTED_FERN.defaultBlockState());
        plan.put(centre.offset(-2, 0, -3), Blocks.CRAFTING_TABLE.defaultBlockState());
        plan.put(centre.offset(-1, 0, -3), Blocks.OAK_PLANKS.defaultBlockState());
        plan.put(centre.offset(-1, 1, -3), Blocks.POTTED_OXEYE_DAISY.defaultBlockState());
        plan.put(centre.offset(-3, 0, -2), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
        plan.put(centre.offset(-3, 0, 1), Blocks.BARREL.defaultBlockState());
        plan.put(centre.offset(-3, 1, 1), Blocks.LANTERN.defaultBlockState());
        plan.forEach((pos, block) -> level.setBlock(pos, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
    }
}
