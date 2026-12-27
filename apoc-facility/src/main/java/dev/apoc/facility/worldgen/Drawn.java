package dev.apoc.facility.worldgen;

import dev.apoc.facility.mixin.SinglePoolElementAccessor;
import dev.apoc.facility.mixin.StructureTemplateAccessor;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * What the templates of a building write where it stands, asked of the templates: the world does not tell, for as a chunk is
 * decorated the building's pieces in the chunks beside it may not be there yet.
 */
final class Drawn {
    /** Templates that are read again after a {@code /reload} are others: those that nobody has any more go by themselves. */
    private static final Map<StructureTemplate, Cells> KNOWN = Collections.synchronizedMap(new WeakHashMap<>());

    /** The cells a template writes, water and air as well; and those of them that hold water out, more or less. */
    private record Cells(Vec3i size, BitSet written, BitSet solid) {
        static Cells of(StructureTemplate template) {
            Vec3i size = template.getSize();
            BitSet written = new BitSet(), solid = new BitSet();
            for (StructureTemplate.Palette palette : ((StructureTemplateAccessor) template).apoc_facility$palettes()) {
                for (StructureTemplate.StructureBlockInfo block : palette.blocks()) {
                    int cell = cell(size, block.pos().getX(), block.pos().getY(), block.pos().getZ());
                    written.set(cell);
                    if (!block.state().isAir() && !block.state().liquid()) solid.set(cell);
                }
                break; // ours have one
            }
            return new Cells(size, written, solid);
        }

        static int cell(Vec3i size, int x, int y, int z) {
            return x + size.getX() * (z + size.getZ() * y);
        }
    }

    private record Piece(BoundingBox box, BlockPos at, Rotation back, Cells cells) {
        /** The cell's number in the template, of one inside the box. */
        int cell(int x, int y, int z) {
            BlockPos p = StructureTemplate.transform(new BlockPos(x - at.getX(), y - at.getY(), z - at.getZ()), Mirror.NONE, back, BlockPos.ZERO);
            return Cells.cell(cells.size, p.getX(), p.getY(), p.getZ());
        }
    }

    private final List<Piece> pieces = new ArrayList<>();

    /** Of the pieces that reach {@code within} at most {@code far} blocks to the side of it. */
    Drawn(StructureTemplateManager templates, List<StructurePiece> of, BoundingBox within, int far) {
        for (StructurePiece piece : of) {
            BoundingBox box = piece.getBoundingBox();
            if (!(piece instanceof PoolElementStructurePiece p) || !(p.getElement() instanceof SinglePoolElementAccessor element)
                    || !box.intersects(within.minX() - far, within.minZ() - far, within.maxX() + far, within.maxZ() + far)) continue;
            Cells cells = KNOWN.computeIfAbsent(element.apoc_facility$template().map(templates::getOrCreate, t -> t), Cells::of);
            Rotation back = switch (p.getRotation()) {
                case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
                case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
                default -> p.getRotation();
            };
            pieces.add(new Piece(box, p.getPosition(), back, cells));
        }
    }

    /** Whether the building has something to say there, if only that there is nothing. */
    boolean writes(int x, int y, int z) {
        return any(x, y, z, false);
    }

    /** Whether it puts something there that is neither air nor water. */
    boolean stands(int x, int y, int z) {
        return any(x, y, z, true);
    }

    private boolean any(int x, int y, int z, boolean solid) {
        for (Piece piece : pieces) {
            if (piece.box.minX() <= x && x <= piece.box.maxX() && piece.box.minZ() <= z && z <= piece.box.maxZ() && piece.box.minY() <= y && y <= piece.box.maxY()
                    && (solid ? piece.cells.solid : piece.cells.written).get(piece.cell(x, y, z))) return true;
        }
        return false;
    }
}
