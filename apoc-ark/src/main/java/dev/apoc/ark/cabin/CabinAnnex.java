package dev.apoc.ark.cabin;

import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.CabinLiftBlock;
import dev.apoc.ark.block.CabinWallBlock;
import dev.apoc.ark.block.LiftFrame;
import dev.apoc.ark.block.RecoveryPod;
import dev.apoc.ark.block.SuiteDetail;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

/** A fixed southern wing. The original cabin keeps its floor, coordinates, furnishings and tier. */
final class CabinAnnex {
    static final int NORTH = 14, SOUTH = 26, EDGE = 15, PARTITION = 5, HEIGHT = 5, MID = 20;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final ServerLevel level;
    private final BlockPos c;
    private final BlockState plate = ArkBlocks.CABIN_WALL.get().defaultBlockState();

    private CabinAnnex(ServerLevel level, CabinPlot plot) {
        this.level = level;
        c = plot.centre();
    }

    static boolean contains(CabinPlot plot, CabinTier tier, BlockPos p, boolean shell) {
        if (BathDeck.contains(plot, p, shell)) return true;
        BlockPos c = plot.centre();
        int x = Math.abs(p.getX() - c.getX()), z = p.getZ() - c.getZ(), y = p.getY() - c.getY();
        int in = shell ? 0 : 1;
        if (y < in - 1 || y > HEIGHT - in) return false;
        if (z >= NORTH + in && z <= SOUTH - in && x <= EDGE - in)
            return shell || x != PARTITION || (Math.abs(z - MID) <= 1 && y < 3);
        return z >= tier.half() + 1 && z <= NORTH && x <= 2 - in && y <= 4 - in;
    }

    static boolean workshop(CabinPlot plot, BlockPos p) {
        BlockPos c = plot.centre();
        int x = p.getX() - c.getX(), z = p.getZ() - c.getZ(), y = p.getY() - c.getY();
        return x > PARTITION && x < EDGE && z > NORTH && z < SOUTH && y >= 0 && y < HEIGHT;
    }

    /** At growth, only the old protected corridor will overlap the newly usable floor. */
    static void shorten(ServerLevel level, CabinPlot plot, CabinTier from, CabinTier to) {
        BlockPos c = plot.centre();
        for (int z = from.half() + 2; z <= to.half() + 1; z++) {
            for (int x = -2; x <= 2; x++) for (int y = 0; y <= 4; y++) {
                var p = c.offset(x, y, z);
                var s = level.getBlockState(p);
                if (s.is(ArkBlocks.CABIN_WALL.get()) || s.is(ArkBlocks.SUITE_DETAIL.get()) || s.is(ArkBlocks.CABIN_SKYLIGHT.get()))
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            }
        }
    }

    static void ensure(ServerLevel level, CabinPlot plot, CabinTier tier) {
        WorkshopUnit.install(level, plot);
        var base = plot.lift(tier);
        var annex = new CabinAnnex(level, plot);
        if (level.getBlockState(base).is(ArkBlocks.CABIN_LIFT.get())) {
            for (int x = -1; x <= 1; x++) {
                BlockPos p = plot.centre().offset(x, 0, tier.half() + 1);
                if (!level.getBlockState(p).is(ArkBlocks.SUITE_DETAIL.get()) || !level.getBlockState(p.above()).isAir()) {
                    annex.passage(tier);
                    break;
                }
            }
            return;
        }
        annex.rooms();
        annex.passage(tier);
        LiftFrame.install(level, base, CabinPlot.LIFT_FACING);
    }

    static void connect(ServerLevel level, CabinPlot plot, CabinTier tier) {
        if (!level.getBlockState(plot.lift(tier)).is(ArkBlocks.CABIN_LIFT.get())) ensure(level, plot, tier);
        else new CabinAnnex(level, plot).passage(tier);
    }

    private void set(int x, int y, int z, BlockState desired) {
        var p = c.offset(x, y, z);
        if (level.getBlockState(p) != desired && level.getBlockEntity(p) == null) level.setBlock(p, desired, FLAGS);
    }

    private static BlockState fitting(Direction front, int kind) {
        return ArkBlocks.SUITE_DETAIL.get().defaultBlockState().setValue(SuiteDetail.KIND, kind)
                .setValue(HorizontalDirectionalBlock.FACING, front);
    }

    private void detail(int x, int y, int z, Direction front, int kind) {
        set(x, y, z, fitting(front, kind));
    }

    private BlockState wall(Direction facing, int y, int along) {
        var finish = switch (y) {
            case 0 -> CabinWallBlock.Finish.OAK;
            case 1 -> CabinWallBlock.Finish.SAGE_RAIL;
            case 4 -> CabinWallBlock.Finish.SAGE_CORNICE;
            default -> Math.floorMod(along, 5) == 2 ? CabinWallBlock.Finish.SAGE_LEAF : CabinWallBlock.Finish.SAGE;
        };
        return plate.setValue(CabinWallBlock.FACING, facing).setValue(CabinWallBlock.FINISH, finish);
    }

    private void passage(CabinTier tier) {
        int door = tier.half() + 1;
        BlockState floor = plate.setValue(CabinWallBlock.FINISH, CabinWallBlock.Finish.FLOOR);
        for (int z = door; z <= NORTH; z++) {
            for (int x = -2; x <= 2; x++) {
                if (Math.abs(x) == 2) {
                    if (z == door || z == NORTH) continue;
                    Direction front = x < 0 ? Direction.EAST : Direction.WEST;
                    for (int y = 0; y <= 4; y++) set(x, y, z, wall(front, y, z));
                    continue;
                }
                if (z != door) {
                    set(x, -1, z, floor);
                    set(x, 4, z, plate.setValue(CabinWallBlock.FINISH, x == 0 && z % 3 == 0
                            ? CabinWallBlock.Finish.PENDANT : CabinWallBlock.Finish.IVORY));
                }
                // Only the old wall is opened. Never clear the room itself, even if the owner blocked their aisle.
                if (z == door || z == NORTH) for (int y = 0; y < 3; y++) {
                    var old = level.getBlockState(c.offset(x, y, z));
                    if (old.is(ArkBlocks.CABIN_LIFT.get()) || old.is(ArkBlocks.CABIN_WALL.get())
                            || old.is(ArkBlocks.CABIN_SKYLIGHT.get())) set(x, y, z, Blocks.AIR.defaultBlockState());
                }
                if (z == door) detail(x, 0, z, Direction.NORTH, SuiteDetail.SILL);
                if (z != door && z != NORTH && x == 0 && z % 3 == 1) detail(0, 3, z, Direction.NORTH, SuiteDetail.LAMP);
            }
        }
    }

    private void rooms() {
        for (int x = -EDGE; x <= EDGE; x++) for (int z = NORTH; z <= SOUTH; z++) {
            boolean divider = Math.abs(x) == PARTITION;
            boolean outside = Math.abs(x) == EDGE || z == NORTH || z == SOUTH;
            int dx = Math.abs(x) % 10;
            boolean strip = dx == 0 && (z == 16 || z == MID || z == 24);
            var floor = x > -5 && x < 5 ? plate.setValue(CabinWallBlock.FINISH, CabinWallBlock.Finish.FLOOR)
                    : fitting(Direction.NORTH, SuiteDetail.MARBLE);
            if ((Math.abs(x) == 3 && z >= 16 && z <= 24) || (Math.abs(z - MID) == 2 && Math.abs(x) >= 3))
                floor = fitting(Math.abs(x) == 3 ? Direction.EAST : Direction.NORTH, SuiteDetail.GUIDE);
            set(x, -1, z, floor);
            set(x, HEIGHT, z, plate.setValue(CabinWallBlock.FINISH, strip
                    ? CabinWallBlock.Finish.PENDANT : CabinWallBlock.Finish.IVORY));
            if (outside || divider) {
                Direction front = z == NORTH ? Direction.SOUTH : z == SOUTH ? Direction.NORTH : x > 0 ? Direction.WEST : Direction.EAST;
                for (int y = 0; y < HEIGHT; y++) {
                    if (divider && Math.abs(z - MID) <= 1 && y < 3) continue;
                    set(x, y, z, divider ? fitting(Direction.NORTH, y == 3 ? SuiteDetail.TRIM : SuiteDetail.PANEL)
                            : wall(front, y, z));
                }
            } else if (strip) detail(x, HEIGHT - 1, z, Direction.NORTH, SuiteDetail.LAMP);
        }
        detail(0, -1, MID, Direction.NORTH, SuiteDetail.EMBLEM);
        detail(0, 3, NORTH + 1, Direction.SOUTH, SuiteDetail.SIGN_HOME);
        for (int side : new int[]{-1, 1}) {
            Direction inward = side < 0 ? Direction.EAST : Direction.WEST;
            detail(4 * side, 3, MID, inward, side < 0 ? SuiteDetail.SIGN_MEDICAL : SuiteDetail.SIGN_WORKSHOP);
            for (int z : new int[]{MID - 2, MID + 2}) for (int y = 0; y < HEIGHT; y++)
                detail(4 * side, y, z, inward, SuiteDetail.RIB);
            for (int y = 0; y < HEIGHT; y++) detail(2 * side, y, 15, Direction.SOUTH, SuiteDetail.RIB);
            detail(4 * side, 0, 16, inward, SuiteDetail.PLANTER);
            detail(4 * side, 0, 24, inward, SuiteDetail.PLANTER);
            for (int x = 2; x <= 3; x++) detail(side * x, 0, SOUTH - 1, Direction.NORTH, SuiteDetail.BENCH);
        }
        for (int x = -13; x <= -7; x += 3) for (int row : new int[]{-1, 1}) {
            Direction face = row < 0 ? Direction.SOUTH : Direction.NORTH;
            int back = MID + row * 5;
            for (int y = 0; y < 3; y++) detail(x, y, back, face, y);
            detail(x, 2, back - row, face, SuiteDetail.HOOD);
            detail(x, 1, back - row, face, SuiteDetail.CANOPY);
            for (int s : new int[]{-1, 1}) {
                Direction side = s < 0 ? Direction.WEST : Direction.EAST;
                detail(x + s, 0, back - row, side, SuiteDetail.FIN);
                detail(x + s, 0, back - 2 * row, side, SuiteDetail.GUARD);
            }
            var pod = ArkBlocks.RECOVERY_POD.get().defaultBlockState().setValue(RecoveryPod.FACING, face.getOpposite());
            set(x, 0, back - row, pod);
            set(x, 0, back - 2 * row, pod.setValue(RecoveryPod.PART, BedPart.FOOT));
        }
        for (int z : new int[]{19, 21}) {
            detail(-14, 0, z, Direction.EAST, SuiteDetail.LOCKER);
            detail(-14, 1, z, Direction.EAST, SuiteDetail.LOCKER);
        }
        detail(-14, 1, 20, Direction.EAST, SuiteDetail.SIGN_MEDICAL);
        detail(-14, 2, 20, Direction.EAST, SuiteDetail.RATES);
    }
}
