package dev.apoc.land.place;

import dev.apoc.land.ApocLand;
import dev.apoc.land.look.GroundFeature;
import dev.apoc.land.look.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.material.Fluids;

/**
 * One mast, as a piece of a structure: big things of apoc-facility's set one on the other, or one behind the other as it
 * fell. It stands on ground of its own, made level under it and sloped off round it; one in water with each foot on some.
 */
public final class MastPart extends StructurePiece {
    /** How wide, high and deep each is; which cells of that it has its block says. Their classes are apoc-facility's: here they are ids. */
    static final Map<String, Vec3i> SIZES = Map.of("pylon_base", new Vec3i(7, 8, 7), "pylon_body", new Vec3i(3, 4, 3), "pylon_head", new Vec3i(9, 5, 3),
            "pylon_fallen_foot", new Vec3i(9, 8, 12), "pylon_fallen_head", new Vec3i(9, 8, 12));

    /** One of them, or of the railway's ({@link RailPiece}). {@code corner}: its lowest cell in front on the left, as one who looks out of it has it: {@code x} goes to its right, {@code z} to its back. */
    record Big(String id, Vec3i size, BlockPos corner, Direction facing) {
        Big(String id, BlockPos corner, Direction facing) {
            this(id, SIZES.get(id), corner, facing);
        }

        /** One that stands with the middle of its foot there. */
        static Big on(String id, BlockPos middle, Direction facing) {
            Vec3i size = SIZES.get(id);
            return new Big(id, middle.relative(facing.getClockWise(), -(size.getX() / 2)).relative(facing, size.getZ() / 2), facing);
        }

        BlockPos cell(int part) {
            return corner.relative(facing.getClockWise(), part % size.getX()).above(part / size.getX() % size.getY()).relative(facing.getOpposite(), part / (size.getX() * size.getY()));
        }

        BoundingBox box() {
            return BoundingBox.fromCorners(corner, cell(size.getX() * size.getY() * size.getZ() - 1));
        }
    }

    private final List<Big> of;
    private final int bank;

    /**
     * @param of   what it is of, that on the ground first
     * @param bank so far round that the land is made to meet it; 0: it stands in water, the land is touched only right under its feet, and what of it is in the ground is not there
     */
    MastPart(List<Big> of, int bank) {
        super(ApocLand.MAST.get(), 0, BoundingBox.encapsulatingBoxes(of.stream().map(Big::box).toList()).orElseThrow());
        this.of = of;
        this.bank = bank;
    }

    public MastPart(CompoundTag tag) {
        super(ApocLand.MAST.get(), tag);
        of = tag.getList("Of", Tag.TAG_COMPOUND).stream().map(t -> (CompoundTag) t).map(t -> new Big(t.getString("Id"), BlockPos.of(t.getLong("Corner")), Direction.from2DDataValue(t.getInt("Facing")))).toList();
        bank = tag.getInt("Bank");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        ListTag all = new ListTag();
        for (Big big : of) {
            CompoundTag its = new CompoundTag();
            its.putString("Id", big.id);
            its.putLong("Corner", big.corner.asLong());
            its.putInt("Facing", big.facing.get2DDataValue());
            all.add(its);
        }
        tag.put("Of", all);
        tag.putInt("Bank", bank);
    }

    /** A mast that stands: each on the one before. */
    static MastPart standing(BlockPos foot, Direction facing, List<String> up, int bank) {
        List<Big> all = new ArrayList<>();
        for (String id : up) {
            all.add(Big.on(id, foot, facing));
            foot = foot.above(SIZES.get(id).getY());
        }
        return new MastPart(all, bank);
    }

    /** One that went over, away from the side it faces; where it stood its feet still are. */
    static MastPart fallen(BlockPos foot, Direction facing, int bank) {
        Big low = new Big("pylon_fallen_foot", foot.relative(facing.getCounterClockWise(), 4).relative(facing, 3), facing);
        return new MastPart(List.of(low, new Big("pylon_fallen_head", low.corner.relative(facing.getOpposite(), 12).above(8), facing)), bank);
    }

    /** How far round it the land is not as it was. */
    public int bank() {
        return bank;
    }

    List<Big> of() {
        return of;
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunk, ChunkPos at, BlockPos pivot) {
        if (bank > 0) level(level, chunk);
        Look.Here looks = new Look.Here(level);
        for (Big big : of) {
            Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", big.id)).orElse(null);
            if (block == null) continue;
            BlockState state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, big.facing);
            Property<?> part = block.getStateDefinition().getProperty("part");
            for (Comparable<?> n : part.getPossibleValues()) {
                BlockPos cell = big.cell((Integer) n);
                if (!chunk.isInside(cell)) continue;
                if (bank == 0 && cell.getY() == boundingBox.minY()) prop(level, looks, cell);
                if (bank == 0 && level.getBlockState(cell).blocksMotion()) continue;
                level.setBlock(cell, Rope.with(Rope.with(state, "part", (Integer) n), "waterlogged", level.getFluidState(cell).is(Fluids.WATER)), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Ground up to one of its feet in water. What the noise says of the land is not all: there are puddles a block deeper ({@link Ground}), and ravines. */
    private static void prop(WorldGenLevel level, Look.Here looks, BlockPos foot) {
        int top = GroundFeature.top(level, foot.getX(), foot.getZ());
        if (top >= foot.getY() - 1) return;
        Look look = looks.at(foot.getX(), top, foot.getZ());
        BlockState fill = look != null ? look.ground().under() : level.getBlockState(foot.atY(top));
        for (int y = top + 1; y < foot.getY(); y++) level.setBlock(foot.atY(y), fill, Block.UPDATE_CLIENTS);
    }

    /**
     * Makes the ground under its foot level, be there a puddle or a ravine under water where the plan knew of dry land; and that
     * round it a block higher or lower for each block out at most ({@link Rims#met}), but for water: that stays. By the heights
     * from before anything was built, and only in the chunk that is made.
     */
    private void level(WorldGenLevel level, BoundingBox chunk) {
        BoundingBox foot = of.getFirst().box();
        int y = foot.minY() - 1;
        Look.Here looks = new Look.Here(level);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), foot.minX() - bank); x <= Math.min(chunk.maxX(), foot.maxX() + bank); x++) for (int z = Math.max(chunk.minZ(), foot.minZ() - bank); z <= Math.min(chunk.maxZ(), foot.maxZ() + bank); z++) {
            int dx = Math.max(0, Math.max(foot.minX() - x, x - foot.maxX())), dz = Math.max(0, Math.max(foot.minZ() - z, z - foot.maxZ())), away = (int) Math.sqrt(dx * dx + dz * dz);
            int top = GroundFeature.top(level, x, z), to = away == 0 ? y : Rims.met(top, y - away, y + away, away, bank);
            if (to != top && (away == 0 && to > top || level.getFluidState(at.set(x, top + 1, z)).isEmpty())) Shaping.meet(level, looks, at, x, z, top, to, false);
        }
    }
}
