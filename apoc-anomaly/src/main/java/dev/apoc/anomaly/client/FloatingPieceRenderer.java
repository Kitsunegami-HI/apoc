package dev.apoc.anomaly.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.anomaly.place.FloatingPiece;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Draws a floating piece: the faces of its blocks that can be seen, found once, turned as one. */
public class FloatingPieceRenderer extends EntityRenderer<FloatingPiece> {
    /** A block's faces, and where it is from the piece's middle. */
    private record Block(float x, float y, float z, float red, float green, float blue, List<BakedQuad> faces) {}

    private final Map<FloatingPiece.Piece, List<Block>> meshes = new WeakHashMap<>();

    public FloatingPieceRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override
    public void render(FloatingPiece one, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        FloatingPiece.Piece piece = one.piece().orElse(null);
        if (piece == null) return;
        // Each at its own point of its turn, the same for whoever looks.
        double time = (one.level().getGameTime() + (double) partialTick) / 20, own = Math.floorMod(one.getUUID().hashCode(), 1000) / 1000.0;
        pose.pushPose();
        pose.translate(0, piece.bob() * Math.sin((time / piece.period() + own) * Math.TAU), 0);
        pose.mulPose(Axis.YP.rotationDegrees(-one.getYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(piece.lean().get(0)));
        pose.mulPose(Axis.ZP.rotationDegrees(piece.lean().get(1)));
        pose.mulPose(Axis.YP.rotationDegrees((float) Mth.positiveModulo(time * piece.turn(), 360.0)));
        VertexConsumer to = buffers.getBuffer(Sheets.cutoutBlockSheet());
        int lit = LevelRenderer.getLightColor(one.level(), BlockPos.containing(one.position()));
        for (Block block : meshes.computeIfAbsent(piece, FloatingPieceRenderer::mesh)) {
            pose.pushPose();
            pose.translate(block.x(), block.y(), block.z());
            for (BakedQuad face : block.faces()) {
                boolean tinted = face.isTinted();
                to.putBulkData(pose.last(), face, tinted ? block.red() : 1, tinted ? block.green() : 1, tinted ? block.blue() : 1, 1, lit, OverlayTexture.NO_OVERLAY);
            }
            pose.popPose();
        }
        pose.popPose();
        super.render(one, yaw, partialTick, pose, buffers, light);
    }

    private static List<Block> mesh(FloatingPiece.Piece piece) {
        Map<BlockPos, BlockState> all = new HashMap<>();
        for (FloatingPiece.Cell c : piece.blocks()) all.put(c.pos(), c.state());
        AABB box = null;
        for (BlockPos p : all.keySet()) box = box == null ? new AABB(p) : box.minmax(new AABB(p));
        Vec3 middle = box.getCenter();
        List<Block> mesh = new ArrayList<>();
        RandomSource random = RandomSource.create();
        all.forEach((p, state) -> {
            if (state.getRenderShape() != RenderShape.MODEL) return;
            BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            List<BakedQuad> faces = new ArrayList<>();
            for (Direction side : Direction.values()) {
                BlockState beside = all.get(p.relative(side));
                if (beside != null && beside.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) continue;
                random.setSeed(state.getSeed(p));
                faces.addAll(model.getQuads(state, side, random, ModelData.EMPTY, null));
            }
            random.setSeed(state.getSeed(p));
            faces.addAll(model.getQuads(state, null, random, ModelData.EMPTY, null));
            int tint = Minecraft.getInstance().getBlockColors().getColor(state, null, null, 0);
            mesh.add(new Block((float) (p.getX() - middle.x), (float) (p.getY() - middle.y), (float) (p.getZ() - middle.z),
                    (tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, List.copyOf(faces)));
        });
        return mesh;
    }

    @Override
    public ResourceLocation getTextureLocation(FloatingPiece one) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
