package dev.apoc.ark.cabin;

import static dev.apoc.ark.block.BathFitting.*;
import static net.minecraft.core.Direction.*;

import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.BathFitting;
import dev.apoc.ark.block.CabinWallBlock;
import dev.apoc.ark.block.LiftFrame;
import dev.apoc.ark.block.SuiteDetail;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

/** Below the foyer, entirely within its existing tickets. Styles share the lift, dry bay and plumbing. */
public final class BathDeck {
    public static final int DEPTH = 9;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final BlockState[][][] plan = new BlockState[17][8][18];
    private final CabinDesign style;
    private final boolean wood;

    private BathDeck(CabinDesign style) {
        this.style = style;
        wood = style == CabinDesign.ONSEN || style == CabinDesign.SENTO;
    }

    public static BlockPos centre(CabinPlot plot) { return plot.centre().south(17).below(DEPTH); }
    public static BlockPos lift(CabinPlot plot) { return centre(plot).south(9); }
    public static boolean lower(BlockPos p) { return p.getY() == CabinPlot.FLOOR_Y - DEPTH; }

    static boolean contains(CabinPlot plot, BlockPos p, boolean shell) {
        var c = centre(plot);
        int extra = shell ? 1 : 0;
        return Math.abs(p.getX() - c.getX()) <= 7 + extra && p.getZ() >= c.getZ() - 6 - extra && p.getZ() <= c.getZ() + 9 + extra
                && p.getY() >= c.getY() - extra && p.getY() <= c.getY() + 5 + extra;
    }

    static Optional<Component> ride(ServerPlayer player, BlockPos from) {
        var level = player.serverLevel();
        var cabin = Cabins.plotAt(level, from).orElse(null);
        if (cabin == null || !Cabins.mayVisit(player, cabin) || !PlayerActionEvent.allowed(player, Cabins.RIDE)) return refused("cannot_now");
        var plot = cabin.plot();
        boolean up = from.equals(lift(plot));
        if (!up && !from.equals(plot.lift(cabin.tier()))) return refused("too_far");
        if (!up) {
            var style = cabin.bath();
            var marker = level.getBlockState(centre(plot).south(3).below());
            if (!marker.is(ArkBlocks.BATH.get()) || marker.getValue(CELL) != DROP ||
                    marker.getValue(FACING) != mark(style) || !level.getBlockState(lift(plot)).is(ArkBlocks.CABIN_LIFT.get())) {
                var result = install(level, plot, style);
                if (result.isPresent()) return result;
            }
        }
        BlockPos target = up ? plot.door(cabin.tier()) : lift(plot).north(3);
        if (!Cabins.travel(player, level, target, NORTH.toYRot())) return refused("cannot_now");
        return Optional.empty();
    }

    private static Direction mark(CabinDesign style) {
        return Direction.from2DDataValue(style.ordinal() - CabinDesign.PARLOUR.ordinal());
    }

    private static Optional<Component> refused(String reason) {
        return Optional.of(Component.translatable("apoc_ark.cabin." + reason));
    }

    static Optional<Component> install(ServerLevel level, CabinPlot plot, CabinDesign style) {
        var c = centre(plot);
        // Never bury an occupant, including a visitor or a companion, in a new pool surround.
        var area = new AABB(c.offset(-7, 0, -6)).expandTowards(14, 5, 15);
        if (!level.getEntitiesOfClass(LivingEntity.class, area, e -> {
            var p = e.blockPosition();
            return Math.abs(p.getX() - c.getX()) > 1 || p.getZ() < c.getZ() + 7;
        }).isEmpty()) return refused("bath_busy");
        var deck = new BathDeck(style);
        deck.build();
        // Validate the entire site before touching either the world or the owner's pattern.
        for (var p : BlockPos.betweenClosed(c.offset(-8, -1, -7), c.offset(8, 6, 10))) {
            var old = level.getBlockState(p);
            if (!old.isAir() && !old.is(Blocks.WATER) && !old.is(ArkBlocks.BATH.get()) && !old.is(ArkBlocks.CABIN_WALL.get())
                    && !old.is(ArkBlocks.SUITE_DETAIL.get()) && !old.is(ArkBlocks.CABIN_LIFT.get())
                    && !old.is(ArkBlocks.LIFT_FRAME.get()) && !old.is(ArkBlocks.AQUARIUM.get()) && !old.is(Blocks.DARK_OAK_DOOR)) return refused("bath_blocked");
        }
        for (int y = -1; y <= 6; y++) for (int x = -8; x <= 8; x++) for (int z = -7; z <= 10; z++) {
            if (Math.abs(x) <= 1 && z >= 7 && z <= 9 && y >= 0 && y <= 3) continue;
            var p = c.offset(x, y, z);
            var state = deck.plan[x + 8][y + 1][z + 7];
            if (state == null) state = Blocks.AIR.defaultBlockState();
            if (level.getBlockState(p) != state) level.setBlock(p, state, FLAGS);
        }
        LiftFrame.install(level, lift(plot), NORTH);
        return Optional.empty();
    }

    private void put(int x, int y, int z, BlockState state) {
        plan[x + 8][y + 1][z + 7] = state;
    }

    private void part(int x, int y, int z, int kind, Direction face) {
        put(x, y, z, ArkBlocks.BATH.get().defaultBlockState().setValue(CELL, kind).setValue(BathFitting.FACING, face));
    }

    private void part(int x, int y, int z, int kind) { part(x, y, z, kind, SOUTH); }

    private void build() {
        var wall = ArkBlocks.CABIN_WALL.get().defaultBlockState();
        var boards = wall.setValue(CabinWallBlock.FINISH, CabinWallBlock.Finish.FLOOR);
        var marble = ArkBlocks.SUITE_DETAIL.get().defaultBlockState().setValue(SuiteDetail.KIND, SuiteDetail.MARBLE);
        boolean roman = style == CabinDesign.THERMAE;
        for (int x = -8; x <= 8; x++) for (int z = -7; z <= 10; z++) {
            int a = Math.abs(x);
            put(x, -1, z, a <= 3 && z >= 1 && !roman ? boards : marble);
            if (roman && (a == 5 || z == 2 && a < 5)) part(x, -1, z, MEANDER, z == 2 ? EAST : SOUTH);
            if (a == 4 && z >= 1 && !roman) part(x, -1, z, DECK);
            if (roman && z >= 3 && a < 5) put(x, -1, z, marble);
            part(x, 6, z, style == CabinDesign.ONSEN ? CEDAR : COFFER);
            if (a == 8 || z == -7 || z == 10) {
                Direction face = a == 8 ? (x < 0 ? EAST : WEST) : z < 0 ? SOUTH : NORTH;
                for (int y = 0; y < 6; y++) {
                    int material = wood ? CEDAR : TILE;
                    if (style == CabinDesign.SENTO) material = y == 3 ? STRIPE : TILE;
                    if (style == CabinDesign.PARLOUR && (y == 0 || y == 5 || z % 4 == 0 && a == 8)) material = GREEN;
                    if (roman && (y == 0 || y == 5)) material = STRIPE;
                    part(x, y, z, material, face);
                }
            }
        }
        part(0, -1, 3, DROP, mark(style));
        for (int z : new int[]{-5, 0, 5, 8}) {
            if (wood) for (int x = -7; x <= 7; x++) part(x, 5, z, BEAM);
            if (wood) part(0, 4, z, LIGHT);
            else for (int x : new int[]{-5, 0, 5}) part(x, 5, z, LIGHT);
        }
        for (int x : new int[]{-7, 7}) {
            Direction face = x < 0 ? EAST : WEST;
            for (int z : new int[]{-4, 4, 8}) part(x, 3, z, LAMP, face);
        }
        // Local +X for a south-facing backdrop points west. The garden spans the wider bay.
        int start = SCENE + (style.ordinal() - CabinDesign.PARLOUR.ordinal()) * 36;
        for (int y = 0; y < 4; y++) for (int x = 0; x < 9; x++) part(4 - x, y + 1, -6, start + y * 9 + x);
        for (int x = -4; x <= 4; x++) {
            part(x, 0, -6, wood ? CEDAR : roman ? STRIPE : GREEN);
            part(x, 5, -6, wood ? SHOJI : LINTEL);
        }
        for (int x : new int[]{-5, 5}) for (int y = 0; y < 6; y++) part(x, y, -6, wood ? CEDAR : FRAME);
        if (wood) for (int x : new int[]{-7, 7}) {
            for (int z : new int[]{-5, 0, 5}) for (int y = 0; y < 5; y++)
                part(x, y, z, BEAM);
        }
        switch (style) {
            case PARLOUR -> parlour();
            case SENTO -> sento();
            case ONSEN -> onsen();
            case THERMAE -> thermae();
            default -> throw new IllegalStateException("Not a bath style " + style);
        }
        dryBay();
    }

    private void dryBay() {
        // Private WC with a working door across from the changing nook.
        for (int y = 0; y < 4; y++) {
            for (int x = -7; x <= -5; x++) part(x, y, 6, y == 3 ? SHOJI : wood ? CEDAR : GREEN);
            for (int z = 7; z <= 9; z++) part(-5, y, z, y == 3 ? SHOJI : CEDAR);
            part(6, y, 9, y == 3 ? SHOJI : CUBBY, NORTH);
            part(7, y, 9, y == 3 ? SHOJI : CEDAR, NORTH);
        }
        var door = Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, EAST);
        put(-5, 0, 8, door);
        put(-5, 1, 8, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        part(-7, 0, 8, WC, EAST);
        part(-7, 1, 9, SHELF, EAST);
        part(-6, 3, 8, LIGHT);
        for (int x = 3; x <= 5; x++) part(x, 0, 9, x == 5 ? TOWELS : SAUNA, NORTH);
        part(7, 0, 7, FERN);
        part(7, 1, 8, SHELF, WEST);
        part(-7, 0, 3, BASIN, EAST);
        part(-7, 1, 3, MIRROR, EAST);
        part(-7, 2, 3, LAMP, EAST);
        part(-5, 2, 8, SHOJI, EAST);
        part(-7, 0, 4, FERN);
        part(-7, 1, 2, SHELF, EAST);
        part(-7, 0, 2, CONSOLE, EAST);
        part(3, 1, 9, MIRROR, NORTH);
        for (int x : new int[]{-3, 3}) part(x, 3, 9, LAMP, NORTH);
        for (int z = 2; z <= 4; z++) part(7, 0, z, z == 4 ? TOWELS : SAUNA, WEST);
    }

    private void water(int x, int z) {
        part(x, -1, z, style == CabinDesign.ONSEN ? HOT : POOL, z >= -1 ? NORTH : SOUTH);
        put(x, 0, z, Blocks.WATER.defaultBlockState());
    }

    private void pool(int half, int back, int front, int rim) {
        for (int z = back; z <= front; z++) for (int x = -half; x <= half; x++) {
            if (Math.abs(x) == half || z == back || z == front) {
                int cell = rim == TILE_RIM ? rim : rim + (z - back) * (2 * half + 1) + x + half;
                part(x, 0, z, cell, NORTH);
            } else water(x, z);
        }
        if (rim != OVAL) for (int x = -1; x <= 1; x++) part(x, 0, front + 1, STEP);
    }

    private void parlour() {
        pool(2, -4, -1, OVAL);
        for (int i = 0; i < 22; i++) part(5 - i % 11, 4 + i / 11, -5, GABLE + i);
        for (int x : new int[]{-5, 5}) for (int y = 0; y < 4; y++) part(x, y, -5, FRAME);
        for (int x = -3; x <= 3; x++) part(x, 0, 0, STEP);
        put(0, 0, -6, ArkBlocks.AQUARIUM.get().defaultBlockState());
        part(0, 1, -4, TAP);
        for (int x : new int[]{-4, 4}) {
            part(x, 0, -5, GREEN);
            part(x, 1, -5, FERN);
        }
        for (int z = -3; z <= -1; z++) part(6, 0, z, DRAIN);
        for (int y = 0; y <= 2; y++) {
            part(5, y, -3, SCREEN, EAST);
            part(5, y, -2, SCREEN, EAST);
            part(7, y, -2, y == 1 ? VALVE : PIPE, WEST);
        }
        part(6, 2, -2, SHOWER, WEST);
        part(-7, 0, -3, BASIN, EAST);
        part(-7, 1, -3, MIRROR, EAST);
        part(-7, 2, -3, LAMP, EAST);
        part(-7, 0, -2, CONSOLE, EAST);
        part(-7, 0, -1, TOWELS, EAST);
        part(-6, 0, -4, FERN);
    }

    private void sento() {
        pool(3, -5, -1, TILE_RIM);
        for (int z : new int[]{-4, -2}) {
            part(-7, 0, z, MIXER, EAST);
            part(-7, 1, z, MIRROR, EAST);
            part(-6, 0, z, STOOL, WEST);
        }
        part(-6, 0, -3, BUCKET);
        for (int x = 4; x <= 7; x++) for (int z = -4; z <= 0; z++) {
            part(x, 3, z, CEDAR);
            if (z == -4 || x == 7 || x == 4 || z == 0 && x != 5)
                for (int y = 0; y < 3; y++) part(x, y, z, z == -4 || x == 7 ? CEDAR : SLATS, x == 4 && z != 0 ? WEST : SOUTH);
        }
        part(5, 2, 0, SHOJI);
        for (int z = -3; z < -1; z++) part(6, 0, z, SAUNA, WEST);
        part(6, 0, -1, HEATER);
        part(5, 2, -3, LAMP);
        part(4, 0, 1, BUCKET);
        part(6, 0, 1, TOWELS);
    }

    private void onsen() {
        // An asymmetric shoreline. A low shelf at the front gives bathers a walk-in entry.
        String[] shore = {
                "3332322322333",
                "333.......333",
                "32.........23",
                "22.........33",
                "233........22",
                "3223......232",
                "2332222222323",
                "   1210001   "
        };
        for (int row = 0; row < shore.length; row++) for (int col = 0; col < 13; col++) {
            int x = col - 6, z = row - 5;
            char part = shore[row].charAt(col);
            if (part == '.') water(x, z);
            else if (part != ' ') {
                int variant = Math.floorMod(x * 7 + z * 13 + row * col, 6);
                part(x, 0, z, STONE_BANK + (part - '0') * 6 + variant, Direction.from2DDataValue(x * 3 + z));
            }
        }
        for (int x = -6; x <= 6; x++) {
            for (int y = 0; y < 4; y++) part(x, y + 1, -6, GARDEN + y * 13 + 6 - x);
            part(x, 5, -6, SHOJI);
            part(x, 0, -6, CEDAR);
        }
        for (int z = -5; z <= 1; z++) for (int y = 1; y <= 3; y++) part(6, y, z, REEDS, WEST);
        for (int i = 0; i < 20; i++) part(-2 - i % 5, 1 + i / 5, -5, CANOPY + i);
        part(-5, 1, 0, LANTERN);
        part(-5, 1, -3, LANTERN);
        part(5, 1, -3, BAMBOO, WEST);
        part(5, 1, 1, LANTERN);
        part(-7, 0, -3, FERN);
    }

    private void thermae() {
        pool(3, -5, 0, OCTAGON);
        for (int i = 0; i < 22; i++) part(5 - i % 11, 4 + i / 11, 2, PORTICO + i);
        for (int x : new int[]{-5, 5}) {
            for (int z : new int[]{-5, 2}) {
                part(x, 0, z, BASE);
                for (int y = 1; y < 4; y++) part(x, y, z, SHAFT);
                part(x, 4, z, CAPITAL);
                part(x, 5, z, COFFER);
            }
            part(x, 0, -3, BASE);
            part(x, 1, -3, BRAZIER);
            part(x, 0, -2, FERN);
            for (int z : new int[]{-3, 2}) {
                part(x < 0 ? -7 : 7, 3, z, FLAG, x < 0 ? EAST : WEST);
                part(x < 0 ? -7 : 7, 2, z, TAIL, x < 0 ? EAST : WEST);
            }
        }
        for (int i = 0; i < 22; i++) part(5 - i % 11, 4 + i / 11, -5, ARCH + i);
        part(0, 1, -5, FOUNTAIN);
    }
}
