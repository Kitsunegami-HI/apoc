package dev.apoc.facility.client.radiation;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.reactor.ReactorPayloads;
import dev.apoc.facility.reactor.Reactors;
import dev.apoc.facility.reactor.Sight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

/** A reactor's lid in the air, from the blast until the server lays it down where it falls: end over end, high over the masts. */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
final class LidFlight {
    /** How high over the straight line it goes, in blocks; and how often it turns over. */
    private static final double HIGH = 78;
    private static final int TURNS = 3;

    private LidFlight() {}

    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || mc.level == null || ReactorPayloads.known().isEmpty()) return;
        for (ReactorPayloads.Known known : ReactorPayloads.known().values()) {
            float t = (mc.level.getGameTime() - known.course().blown() + event.getPartialTick().getGameTimeDeltaPartialTick(false)) / Reactors.FLIGHT;
            if (known.course().gone() && t > 0 && t < 1) draw(mc, known.sight(), t, event.getPoseStack(), event.getCamera().getPosition());
        }
    }

    private static void draw(Minecraft mc, Sight sight, float t, PoseStack pose, Vec3 eye) {
        Vec3 way = sight.lidTo().subtract(sight.lidFrom()), at = sight.lidFrom().add(way.scale(t)).add(0, 4 * HIGH * t * (1 - t), 0);
        // Which blocks it is made of is what is drawn of the one that lies there.
        BlockState plate = InteriorBlocks.TANK_SHELL.get().defaultBlockState();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at));
        pose.pushPose();
        pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
        pose.mulPose(Axis.YP.rotation((float) -Mth.atan2(way.z, way.x)));
        pose.mulPose(Axis.ZP.rotationDegrees(-360 * TURNS * t));
        pose.translate(-0.5, -0.5, -0.5);
        int r = Mth.floor(sight.lidRound());
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (x * x + z * z > sight.lidRound() * sight.lidRound()) continue;
            pose.pushPose();
            pose.translate(x, 0, z);
            mc.getBlockRenderer().renderSingleBlock(plate, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, RenderType.solid());
            pose.popPose();
        }
        pose.popPose();
        buffers.endBatch(RenderType.solid());
        buffers.endBatch();
    }
}
