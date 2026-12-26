package dev.apoc.fx.client.kit;

import dev.apoc.fx.client.kit.KitGeometry.BakedPart;
import dev.apoc.fx.client.kit.KitGeometry.Sheet;
import dev.apoc.fx.client.kit.KitGeometry.When;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/**
 * A baked {@link KitGeometry} with sheets or parts: hands each face the piece of its sheet for where the block stands, and
 * adds the parts that show there. Every piece is made once and kept, so a wall costs the chunk builder a look-up a face.
 */
final class KitModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<At> AT = new ModelProperty<>();
    private static final At NOWHERE = new At(0, 0, 0, 0);
    /** For each side, which way is up and to the right on it, seen from outside (as {@link #tile} counts). */
    private static final Direction[][] UP_RIGHT = {
            {Direction.SOUTH, Direction.EAST}, {Direction.NORTH, Direction.EAST},
            {Direction.UP, Direction.WEST}, {Direction.UP, Direction.EAST}, {Direction.UP, Direction.SOUTH}, {Direction.UP, Direction.NORTH}};

    /** Where the block stands, and a bit for each side ({@link Direction#get3DDataValue}) where it joins its neighbour. */
    private record At(int x, int y, int z, int joins) {}

    /** The faces of one side of the block: laid faces with their pieces made so far, others as they are. */
    private static final class Side {
        private final List<BakedQuad> quads;
        private final Sheet[] sheets;
        private final BakedQuad[][] pieces;
        /** For a side of one laid face (a full block): that face alone, a list a piece. */
        @Nullable private final List<BakedQuad>[] lone;
        private final boolean laid;

        @SuppressWarnings("unchecked")
        Side(List<BakedQuad> quads, Map<TextureAtlasSprite, Sheet> laid) {
            this.quads = List.copyOf(quads);
            sheets = new Sheet[quads.size()];
            pieces = new BakedQuad[quads.size()][];
            boolean any = false;
            for (int k = 0; k < sheets.length; k++) {
                Sheet sheet = sheets[k] = laid.get(quads.get(k).getSprite());
                if (sheet == null) continue;
                pieces[k] = new BakedQuad[sheet.wide() * sheet.high()];
                any = true;
            }
            this.laid = any;
            lone = any && sheets.length == 1 ? new List[pieces[0].length] : null;
        }

        private List<BakedQuad> at(At at) {
            if (!laid) return quads;
            if (lone != null) {
                int n = piece(0, at);
                List<BakedQuad> list = lone[n];
                return list != null ? list : (lone[n] = List.of(quad(0, n)));
            }
            List<BakedQuad> out = new ArrayList<>(sheets.length);
            for (int k = 0; k < sheets.length; k++) out.add(sheets[k] == null ? quads.get(k) : quad(k, piece(k, at)));
            return out;
        }

        private int piece(int k, At at) {
            Direction side = quads.get(k).getDirection();
            Sheet sheet = sheets[k];
            return sheet.joined() ? joined(side, at.joins) : tile(side, at.x, at.y, at.z, sheet.wide(), sheet.high());
        }

        private BakedQuad quad(int k, int n) {
            BakedQuad made = pieces[k][n];
            return made != null ? made : (pieces[k][n] = lay(quads.get(k), sheets[k], n));
        }
    }

    private final Side[] sides = new Side[7];
    private final When[] parts;
    /** The faces of the parts, by part and side; null where one has none. */
    private final Side[][] added;
    private final boolean joins;
    /** Properties a neighbour must share to be the same block going on. */
    private final List<String> alike;

    KitModel(BakedModel model, Map<TextureAtlasSprite, Sheet> laid, List<BakedPart> shown, List<String> alike) {
        super(model);
        this.alike = alike;
        RandomSource random = RandomSource.create(0);
        for (int k = 0; k < 7; k++) sides[k] = new Side(model.getQuads(null, k < 6 ? Direction.from3DDataValue(k) : null, random, ModelData.EMPTY, null), laid);
        parts = new When[shown.size()];
        added = new Side[shown.size()][7];
        for (int p = 0; p < parts.length; p++) {
            parts[p] = shown.get(p).when();
            for (int k = 0; k < 7; k++) {
                List<BakedQuad> quads = shown.get(p).sides().get(k);
                if (!quads.isEmpty()) added[p][k] = new Side(quads, laid);
            }
        }
        joins = laid.values().stream().anyMatch(Sheet::joined) || shown.stream().anyMatch(part -> (part.when().joined() | part.when().apart()) != 0);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        At at = new At(pos.getX(), pos.getY(), pos.getZ(), joins ? joins(level, pos, state) : 0);
        return data == ModelData.EMPTY ? ModelData.of(AT, at) : data.derive().with(AT, at).build();
    }

    /** An item is drawn from what this hands back: this model, not the plain one inside it that knows no sheets or parts. */
    @Override
    public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
        super.applyTransform(context, pose, leftHand);
        return this;
    }

    @Override
    public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
        return List.of(this);
    }

    private int joins(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        int out = 0;
        BlockPos.MutableBlockPos next = new BlockPos.MutableBlockPos();
        for (int k = 0; k < 6; k++) {
            BlockState other = level.getBlockState(next.setWithOffset(pos, Direction.from3DDataValue(k)));
            if (other.is(state.getBlock()) && (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    || state.getValue(BlockStateProperties.HORIZONTAL_FACING) == other.getValue(BlockStateProperties.HORIZONTAL_FACING)) && alike(state, other, alike)) out |= 1 << k;
        }
        return out;
    }

    /** Whether two states of a block have the same values of these properties; one the block does not have counts for nothing. */
    static boolean alike(BlockState state, BlockState other, List<String> names) {
        for (String name : names) {
            Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
            if (property != null && !state.getValue(property).equals(other.getValue(property))) return false;
        }
        return true;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
        return getQuads(state, side, random, ModelData.EMPTY, null);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        At at = data.get(AT);
        if (at == null) at = NOWHERE;
        int k = side == null ? 6 : side.get3DDataValue();
        List<BakedQuad> base = sides[k].at(at), out = base;
        for (int p = 0; p < parts.length; p++) {
            if (added[p][k] == null || !parts[p].shows(at.joins, at.x, at.y, at.z)) continue;
            if (out == base) out = new ArrayList<>(base);
            out.addAll(added[p][k].at(at));
        }
        return out;
    }

    /**
     * Which piece of a sheet a face shows: its column plus its row times the sheet's width. On every side the sheet reads the
     * right way round from outside: columns to the right, rows down; on a floor, columns go east and rows south.
     */
    static int tile(Direction side, int x, int y, int z, int wide, int high) {
        int column = switch (side) {
            case NORTH -> -1 - x;
            case WEST -> z;
            case EAST -> -1 - z;
            case SOUTH, UP, DOWN -> x;
        };
        int row = switch (side) {
            case UP -> z;
            case DOWN -> -1 - z;
            default -> -1 - y;
        };
        return Math.floorMod(column, wide) + wide * Math.floorMod(row, high);
    }

    /** Which picture of a joined set a face shows: 1 for a neighbour above, 2 to the right, 4 below, 8 to the left. */
    static int joined(Direction side, int joins) {
        Direction up = UP_RIGHT[side.get3DDataValue()][0], right = UP_RIGHT[side.get3DDataValue()][1];
        return bit(joins, up) | bit(joins, right) << 1 | bit(joins, up.getOpposite()) << 2 | bit(joins, right.getOpposite()) << 3;
    }

    private static int bit(int joins, Direction to) {
        return joins >> to.get3DDataValue() & 1;
    }

    /** The face with its texture taken from piece {@code n} of the sheet, by where its corners lie in the block. */
    static BakedQuad lay(BakedQuad quad, Sheet sheet, int n) {
        int[] data = quad.getVertices().clone();
        TextureAtlasSprite sprite = quad.getSprite();
        float[] u = new float[4], v = new float[4];
        for (int k = 0; k < 4; k++) {
            int at = k * IQuadTransformer.STRIDE + IQuadTransformer.POSITION;
            float x = Float.intBitsToFloat(data[at]), y = Float.intBitsToFloat(data[at + 1]), z = Float.intBitsToFloat(data[at + 2]);
            u[k] = Mth.clamp(switch (quad.getDirection()) {
                case NORTH -> 1 - x;
                case WEST -> z;
                case EAST -> 1 - z;
                case SOUTH, UP, DOWN -> x;
            }, 0, 1);
            v[k] = Mth.clamp(switch (quad.getDirection()) {
                case UP -> z;
                case DOWN -> 1 - z;
                default -> 1 - y;
            }, 0, 1);
        }
        offTheLine(u, sprite.contents().width() / sheet.wide());
        offTheLine(v, sprite.contents().height() / sheet.high());
        float midU = (u[0] + u[1] + u[2] + u[3]) / 4, midV = (v[0] + v[1] + v[2] + v[3]) / 4;
        float shrink = sprite.uvShrinkRatio();
        for (int k = 0; k < 4; k++) {
            int at = k * IQuadTransformer.STRIDE + IQuadTransformer.UV0;
            data[at] = Float.floatToRawIntBits(sprite.getU((n % sheet.wide() + Mth.lerp(shrink, u[k], midU)) / sheet.wide()));
            data[at + 1] = Float.floatToRawIntBits(sprite.getV((n / sheet.wide() + Mth.lerp(shrink, v[k], midV)) / sheet.high()));
        }
        return new BakedQuad(data, quad.getTintIndex(), quad.getDirection(), sprite, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /**
     * A face that lies all past the edge of the block (the end of a beam that stands out of a wall) has no width left on its
     * piece: all of it is on the line to the next one, and would show that one's pixels here and there. It shows its own
     * piece's last row of pixels instead, half a pixel in, a piece being {@code pixels} wide.
     */
    private static void offTheLine(float[] along, int pixels) {
        for (float a : along) if (Math.abs(a - along[0]) > 1e-4f) return;
        Arrays.fill(along, Mth.clamp(along[0], 0.5f / pixels, 1 - 0.5f / pixels));
    }
}
