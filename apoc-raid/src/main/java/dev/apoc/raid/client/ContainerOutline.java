package dev.apoc.raid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.loot.world.SearchableBlocks;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

/**
 * Aimed at a block of a container data makes of more than one block (a tall locker's top, a long case's right half:
 * {@code parts} in the searchable-block data), the outline is the whole container's, as it is for raid's own 2x2 crate:
 * any of its blocks opens it. Only the outline drawn changes; what is aimed at is each block's own shape.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class ContainerOutline {
    private ContainerOutline() {}

    @SubscribeEvent
    static void highlight(RenderHighlightEvent.Block event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        BlockPos pos = event.getTarget().getBlockPos();
        List<BlockPos> blocks = SearchableBlocks.pairedOnClient(level, pos, level.getBlockState(pos));
        if (blocks.isEmpty()) return;
        CollisionContext context = CollisionContext.of(event.getCamera().getEntity());
        VoxelShape whole = Shapes.empty();
        for (BlockPos at : blocks) {
            whole = Shapes.or(whole, level.getBlockState(at).getShape(level, at, context).move(at.getX() - pos.getX(), at.getY() - pos.getY(), at.getZ() - pos.getZ()));
        }
        event.setCanceled(true);
        Vec3 camera = event.getCamera().getPosition();
        outline(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), whole.optimize(),
                pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
    }

    /** {@code shape}'s edges at x, y, z from the camera, as vanilla draws a block's outline. */
    private static void outline(PoseStack poses, VertexConsumer lines, VoxelShape shape, double x, double y, double z) {
        PoseStack.Pose pose = poses.last();
        shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
            float dx = (float) (x2 - x1), dy = (float) (y2 - y1), dz = (float) (z2 - z1);
            float length = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= length;
            dy /= length;
            dz /= length;
            lines.addVertex(pose, (float) (x1 + x), (float) (y1 + y), (float) (z1 + z)).setColor(0, 0, 0, 0.4f).setNormal(pose, dx, dy, dz);
            lines.addVertex(pose, (float) (x2 + x), (float) (y2 + y), (float) (z2 + z)).setColor(0, 0, 0, 0.4f).setNormal(pose, dx, dy, dz);
        });
    }
}
