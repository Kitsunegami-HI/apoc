package dev.apoc.ark.cabin;

import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.CabinSkylightBlock;
import dev.apoc.ark.block.CabinWallBlock;
import dev.apoc.ark.block.CabinWallBlock.Finish;
import dev.apoc.lib.service.CompanionQuery;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/**
 * A cabin's room as blocks: the boundary round it (floor and walls of {@code apoc_ark:cabin_wall}, a skylight or a solid
 * ceiling with lamps) and its fixed foyer, ward and workshop. And what counts
 * against its entity cap.
 */
public final class CabinRoom {
    private CabinRoom() {}

    /**
     * Puts up a room at its saved tier. Grown from {@code from} (null for a new room), the old walls, ceiling
     * and the retired length of corridor go first. What is in the room stays where it is; the floor stays at its height and
     * only grows outwards; what hung on the old walls falls off.
     */
    public static void build(ServerLevel level, CabinState.Cabin cabin, @Nullable CabinTier from) {
        CabinPlot plot = cabin.plot();
        CabinTier tier = cabin.tier();
        if (from != null) {
            CabinAnnex.shorten(level, plot, from, tier);
            BoundingBox old = plot.inside(from);
            BoundingBox oldShell = plot.outside(from);
            for (BlockPos p : BlockPos.betweenClosed(oldShell.minX(), CabinPlot.FLOOR_Y, oldShell.minZ(), oldShell.maxX(), oldShell.maxY(), oldShell.maxZ())) {
                if (!old.isInside(p)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        BoundingBox inside = plot.inside(tier);
        BoundingBox shell = plot.outside(tier);
        BlockState wall = ArkBlocks.CABIN_WALL.get().defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(shell.minX(), shell.minY(), shell.minZ(), shell.maxX(), shell.maxY(), shell.maxZ())) {
            if (inside.isInside(p)) continue;
            boolean ceiling = p.getY() == shell.maxY() && p.getX() > shell.minX() && p.getX() < shell.maxX() && p.getZ() > shell.minZ() && p.getZ() < shell.maxZ();
            BlockState want = ceiling ? ceilingAt(p, inside, cabin) : finishAt(p, inside, wall, cabin);
            if (level.getBlockState(p) != want) level.setBlock(p, want, Block.UPDATE_ALL);
        }
        CabinAnnex.connect(level, plot, tier);
    }

    /** Only change the original boundary. No clearing the room, breaking attachments or replacing the lift. */
    static void restyle(ServerLevel level, CabinState.Cabin cabin) {
        BoundingBox inside = cabin.plot().inside(cabin.tier());
        BoundingBox shell = cabin.plot().outside(cabin.tier());
        BlockState plate = ArkBlocks.CABIN_WALL.get().defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(shell.minX(), inside.minY(), shell.minZ(), shell.maxX(), shell.maxY(), shell.maxZ())) {
            if (inside.isInside(pos)) continue;
            boolean ceiling = pos.getY() == shell.maxY();
            if (ceiling && !inside.isInside(pos.below())) continue;
            BlockState old = level.getBlockState(pos);
            if (!old.is(ArkBlocks.CABIN_WALL.get()) && !old.is(ArkBlocks.CABIN_SKYLIGHT.get())) continue;
            BlockState next = ceiling ? ceilingAt(pos, inside, cabin) : finishAt(pos, inside, plate, cabin);
            if (old != next) level.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private static BlockState ceilingAt(BlockPos pos, BoundingBox room, CabinState.Cabin cabin) {
        if (cabin.selected(CabinDesign.SKY)) return ArkBlocks.CABIN_SKYLIGHT.get().pane(pos, room);
        int x = Math.abs(pos.getX() - room.getCenter().getX());
        int z = Math.abs(pos.getZ() - room.getCenter().getZ());
        // Spread the lights over larger rooms, keeping a central chandelier in all sizes.
        int spacing = room.getXSpan() < 13 ? 6 : room.getXSpan() / 2 - 2;
        boolean lamp = x % spacing == 0 && z % spacing == 0;
        Finish finish = cabin.selected(CabinDesign.MAPLE) ? Finish.MAPLE : cabin.selected(CabinDesign.STARS) ? Finish.STARS : Finish.IVORY;
        return ArkBlocks.CABIN_WALL.get().defaultBlockState().setValue(CabinWallBlock.FINISH, lamp ? Finish.PENDANT : finish);
    }

    /** The exterior shell stays plated behind the skylight reveal. */
    private static BlockState finishAt(BlockPos pos, BoundingBox inside, BlockState plate, @Nullable CabinState.Cabin cabin) {
        if (pos.getY() < inside.minY()) {
            return inside.isInside(pos.above()) ? plate.setValue(CabinWallBlock.FINISH, Finish.FLOOR) : plate;
        }
        if (pos.getY() > inside.maxY()) return plate;
        Direction facing;
        int along;
        if (pos.getX() >= inside.minX() && pos.getX() <= inside.maxX()) {
            facing = pos.getZ() < inside.minZ() ? Direction.SOUTH : Direction.NORTH;
            along = pos.getX() - inside.minX();
        } else if (pos.getZ() >= inside.minZ() && pos.getZ() <= inside.maxZ()) {
            facing = pos.getX() < inside.minX() ? Direction.EAST : Direction.WEST;
            along = pos.getZ() - inside.minZ();
        } else {
            return plate;
        }
        int row = pos.getY() - inside.minY();
        Finish finish;
        if (row == 0) finish = Finish.OAK;
        else if (row == 1) finish = Finish.RAIL;
        else if (pos.getY() == inside.maxY()) finish = Finish.CORNICE;
        else finish = (along + 2 * row) % 5 == 1 ? Finish.SPROUT : Finish.LINEN;
        if (cabin != null && row > 0) {
            int offset = Math.abs(along - cabin.tier().half());
            if (cabin.selected(CabinDesign.WINDOWS) && row == inside.getYSpan() - 2 && offset % 4 == 2) {
                var frame = switch (facing) {
                    case NORTH -> CabinSkylightBlock.Frame.PORT_NORTH;
                    case EAST -> CabinSkylightBlock.Frame.PORT_EAST;
                    case SOUTH -> CabinSkylightBlock.Frame.PORT_SOUTH;
                    case WEST -> CabinSkylightBlock.Frame.PORT_WEST;
                    default -> throw new IllegalStateException();
                };
                return ArkBlocks.CABIN_SKYLIGHT.get().defaultBlockState().setValue(CabinSkylightBlock.FRAME, frame);
            }
            if (cabin.selected(CabinDesign.SAGE)) finish = switch (finish) {
                case RAIL -> Finish.SAGE_RAIL;
                case CORNICE -> Finish.SAGE_CORNICE;
                case SPROUT -> Finish.SAGE_LEAF;
                default -> Finish.SAGE;
            };
            if (cabin.selected(CabinDesign.TWILIGHT)) finish = switch (finish) {
                case RAIL -> Finish.TWILIGHT_RAIL;
                case CORNICE -> Finish.TWILIGHT_CORNICE;
                case SPROUT -> Finish.TWILIGHT_STAR;
                default -> Finish.TWILIGHT;
            };
        }
        return plate.setValue(CabinWallBlock.FACING, facing).setValue(CabinWallBlock.FINISH, finish);
    }

    /** Old saves lack interior finishes and window trim. Only touch bare boundary blocks. */
    static void finishInterior(ServerLevel level, CabinPlot plot, CabinTier tier) {
        BoundingBox inside = plot.inside(tier);
        BlockState plate = ArkBlocks.CABIN_WALL.get().defaultBlockState();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        int floor = inside.minY() - 1;
        for (BlockPos pos : BlockPos.betweenClosed(inside.minX(), floor, inside.minZ(), inside.maxX(), floor, inside.maxZ())) {
            if (level.getBlockState(pos) == plate) level.setBlock(pos, finishAt(pos, inside, plate, null), flags);
        }
        BlockState glass = ArkBlocks.CABIN_SKYLIGHT.get().defaultBlockState();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos start = plot.centre().relative(side, tier.half() + 1).relative(side.getCounterClockWise(), tier.half());
            for (int i = 0; i < tier.width(); i++) {
                BlockPos foot = start.relative(side.getClockWise(), i);
                // Step in from the wall. The first and last pane on each side are shared by two sides.
                BlockPos rim = foot.relative(side.getOpposite()).above(tier.height());
                if (level.getBlockState(rim) == glass) {
                    level.setBlock(rim, ArkBlocks.CABIN_SKYLIGHT.get().pane(rim, inside), flags);
                }
                for (int row = 0; row < tier.height(); row++) {
                    BlockPos pos = foot.above(row);
                    if (level.getBlockState(pos) == plate) {
                        level.setBlock(pos, finishAt(pos, inside, plate, null), flags);
                    }
                }
            }
        }
    }

    /**
     * Whether {@code entity} counts against a cabin's entity cap: whatever lives (players aside: armour stands count), and
     * what stays put once placed: item frames and paintings, minecarts and boats, end crystals. Dropped items, XP,
     * projectiles and the like do not.
     */
    public static boolean counts(Entity entity) {
        if (entity instanceof Player) return false;
        // Active squad members enter and leave as visitors, independent of the livestock budget.
        CompanionQuery query = CompanionQuery.get();
        if (query.ownerOf(entity) != null && query.onDuty(entity.getUUID())) return false;
        return entity instanceof LivingEntity || entity instanceof HangingEntity || entity instanceof VehicleEntity || entity instanceof EndCrystal;
    }

    /** What counts against the cap in {@code plot}'s room at {@code tier}, as loaded. */
    public static List<Entity> counted(Level level, CabinPlot plot, CabinTier tier) {
        var c = plot.centre();
        var box = new AABB(c.getX() - CabinAnnex.EDGE, c.getY() - BathDeck.DEPTH, c.getZ() - tier.half(),
                c.getX() + CabinAnnex.EDGE + 1, c.getY() + Math.max(tier.height(), CabinAnnex.HEIGHT), c.getZ() + CabinAnnex.SOUTH + 1);
        var inside = AABB.of(plot.inside(tier));
        return level.getEntities((Entity) null, box, e -> e.isAlive() && counts(e) &&
                (inside.intersects(e.getBoundingBox()) || CabinAnnex.contains(plot, tier, e.blockPosition(), false)));
    }
}
