package dev.apoc.facility.reactor;

import dev.apoc.facility.mixin.StructureTemplateAccessor;
import dev.apoc.facility.sea.SeaBlocks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * What is left once a reactor has blown up, drawn beforehand (tools/structures/icebreaker_torn.py), going up in place of what stood
 * there: a part of it each tick, behind the flash, and only in chunks that are loaded anyway; the others follow as they load.
 */
final class Wreck {
    /** Blocks in a tick at most, and no more once so long has gone by, in nanoseconds. */
    private static final int BLOCKS = 300;
    private static final long LONG = 10_000_000;
    /** As drawn: water stays where it is, and nothing round them is told. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    record Cell(BlockPos at, BlockState state) {}

    /** Its blocks by chunk; and how far each chunk has come. */
    private final Map<Long, List<Cell>> cells;
    private final Map<Long, Integer> done = new HashMap<>();

    private Wreck(Map<Long, List<Cell>> cells) {
        this.cells = cells;
    }

    static Wreck of(ServerLevel level, ResourceLocation template, ReactorData data, BlockPos source, Direction facing) {
        Map<Long, List<Cell>> cells = new HashMap<>();
        for (Cell cell : drawn(level, template, data, source, facing)) cells.computeIfAbsent(new ChunkPos(cell.at).toLong(), c -> new ArrayList<>()).add(cell);
        return new Wreck(cells);
    }

    /** What the template says, each block where it goes in the world. */
    static List<Cell> drawn(ServerLevel level, ResourceLocation template, ReactorData data, BlockPos source, Direction facing) {
        StructureTemplate read = level.getStructureManager().get(template).orElseThrow(() -> new IllegalStateException("No template " + template + " for the reactor at " + source.toShortString()));
        Rotation turned = switch (facing) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
        BlockPos corner = BlockPos.containing(data.corner());
        return ((StructureTemplateAccessor) read).apoc_facility$palettes().getFirst().blocks().stream()
                .map(b -> new Cell(StructureTemplate.transform(b.pos().offset(corner), Mirror.NONE, turned, BlockPos.ZERO).offset(source), b.state().rotate(turned))).toList();
    }

    List<Long> chunks() {
        return List.copyOf(cells.keySet());
    }

    /** The lumps of fuel that lie about: all of it that is over the water. */
    List<BlockPos> lumps(Vec3 pit) {
        return cells.values().stream().flatMap(List::stream).filter(c -> c.state.is(SeaBlocks.FUEL_LATTICE) && c.at.getY() > pit.y).map(Cell::at).toList();
    }

    /** Goes on with it, the chunks nearest the pit first; those done are taken off {@code r}'s list. Returns how many blocks that was. */
    int goOn(ServerLevel level, Reactor r) {
        long began = System.nanoTime();
        int set = 0;
        List<Long> next = new ArrayList<>(r.left);
        next.sort(Comparator.comparingDouble(c -> new ChunkPos(c).getMiddleBlockPosition((int) r.pit().y).distToCenterSqr(r.pit())));
        for (long chunk : next) {
            List<Cell> here = cells.getOrDefault(chunk, List.of());
            if (level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) == null) {
                done.remove(chunk);
                continue;
            }
            int from = done.getOrDefault(chunk, 0);
            if (from == 0) breakBoxes(level, r.pit(), here);
            for (; from < here.size(); from++) {
                if (set >= BLOCKS || (set & 15) == 15 && System.nanoTime() - began > LONG) {
                    done.put(chunk, from);
                    return set;
                }
                Cell cell = here.get(from);
                if (level.setBlock(cell.at, cell.state, FLAGS)) set++;
                // Snow that has fallen on her since she was built is in no template, and nobody tells it that there is nothing under it any more.
                BlockPos over = cell.at.above();
                BlockState fallen = level.getBlockState(over);
                if (fallen.is(Blocks.SNOW) && !fallen.canSurvive(level, over)) level.setBlock(over, Blocks.AIR.defaultBlockState(), FLAGS);
            }
            done.remove(chunk);
            r.left.remove(chunk);
        }
        return set;
    }

    /** The lid is down, if its chunks are loaded; whether they are. */
    boolean allAtOnce(ServerLevel level) {
        if (cells.keySet().stream().anyMatch(c -> level.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c)) == null)) return false;
        cells.values().forEach(here -> here.forEach(cell -> level.setBlock(cell.at, cell.state, FLAGS)));
        return true;
    }

    /**
     * What holds something and is no more afterwards is told as an explosion tells of it before its blocks go: what of its things comes
     * out is up to whoever filled it (apoc-raid's rule for boxes that are blown up).
     */
    private static void breakBoxes(ServerLevel level, Vec3 pit, List<Cell> here) {
        List<BlockPos> boxes = new ArrayList<>();
        for (Cell cell : here) {
            BlockState was = level.getBlockState(cell.at);
            if (!was.isAir() && !was.is(cell.state.getBlock()) && was.getFluidState().isEmpty()) boxes.add(cell.at);
        }
        if (boxes.isEmpty()) return;
        Explosion explosion = new Explosion(level, null, pit.x, pit.y, pit.z, (float) Blast.OPEN, false, Explosion.BlockInteraction.DESTROY, boxes);
        NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, explosion, new ArrayList<>()));
    }
}
