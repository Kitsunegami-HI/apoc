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
import net.minecraft.world.level.block.Blocks;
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
 * fell. It stands on ground of its own, made level under it and sloped off round it.
 */
public final class MastPart extends StructurePiece {
    /** How wide, high and deep each is; which cells of that it has its block says. Their classes are apoc-facility's: here they are ids. */
    static final Map<String, Vec3i> SIZES = Map.of("pylon_base", new Vec3i(7, 8, 7), "pylon_body", new Vec3i(3, 4, 3), "pylon_head", new Vec3i(9, 5, 3),
            "pylon_fallen_foot", new Vec3i(9, 8, 12), "pylon_fallen_head", new Vec3i(9, 8, 12));

    /** One of them. {@code corner}: its lowest cell in front on the left, as one who looks out of it has it: {@code x} goes to its right, {@code z} to its back. */
    record Big(String id, BlockPos corner, Direction facing) {
        /** One that stands with the middle of its foot there. */
        static Big on(String id, BlockPos middle, Direction facing) {
            Vec3i size = SIZES.get(id);
            return new Big(id, middle.relative(facing.getClockWise(), -(size.getX() / 2)).relative(facing, size.getZ() / 2), facing);
        }

        BlockPos cell(int part) {
            Vec3i size = SIZES.get(id);
            return corner.relative(facing.getClockWise(), part % size.getX()).above(part / size.getX() % size.getY()).relative(facing.getOpposite(), part / (size.getX() * size.getY()));
        }

        BoundingBox box() {
            Vec3i size = SIZES.get(id);
            return BoundingBox.fromCorners(corner, cell(size.getX() * size.getY() * size.getZ() - 1));
        }
    }

    private final List<Big> of;
    private final int bank;

    /**
     * @param of   what it is of, that on the ground first
     * @param bank so far round that the land is made to meet it; 0: neither that nor the ground under it is touched, and what of it is in the ground is not there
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
        for (Big big : of) {
            Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", big.id)).orElse(null);
            if (block == null) continue;
            BlockState state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, big.facing);
            Property<?> part = block.getStateDefinition().getProperty("part");
            for (Comparable<?> n : part.getPossibleValues()) {
                BlockPos cell = big.cell((Integer) n);
                if (!chunk.isInside(cell) || bank == 0 && level.getBlockState(cell).blocksMotion()) continue;
                level.setBlock(cell, Rope.with(Rope.with(state, "part", (Integer) n), "waterlogged", level.getFluidState(cell).is(Fluids.WATER)), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** Makes the ground under its foot level, and that round it a block higher or lower for each block out at most: by the heights from before anything was built, and only in the chunk that is made. */
    private void level(WorldGenLevel level, BoundingBox chunk) {
        BoundingBox foot = of.getFirst().box();
        int y = foot.minY() - 1;
        Look.Here looks = new Look.Here(level);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), foot.minX() - bank); x <= Math.min(chunk.maxX(), foot.maxX() + bank); x++) for (int z = Math.max(chunk.minZ(), foot.minZ() - bank); z <= Math.min(chunk.maxZ(), foot.maxZ() + bank); z++) {
            int dx = Math.max(0, Math.max(foot.minX() - x, x - foot.maxX())), dz = Math.max(0, Math.max(foot.minZ() - z, z - foot.maxZ())), away = (int) Math.sqrt(dx * dx + dz * dz);
            int top = GroundFeature.top(level, x, z), to = Math.clamp(top, y - away, y + away);
            if (top == to || !level.getFluidState(at.set(x, top + 1, z)).isEmpty()) continue;
            Look look = looks.at(x, top, z);
            // Land that is not ours is made of what it is made of.
            BlockState on = level.getBlockState(at.set(x, top, z)), under = look != null ? look.ground().under() : level.getBlockState(at.set(x, top - 1, z));
            for (int i = top; i > to; i--) level.setBlock(at.set(x, i, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int i = top + 1; i < to; i++) level.setBlock(at.set(x, i, z), under, Block.UPDATE_CLIENTS);
            if (look != null) GroundFeature.lay(level, look.ground(), at, x, to, z, to - look.ground().depth());
            else level.setBlock(at.set(x, to, z), on, Block.UPDATE_CLIENTS);
        }
    }
}
