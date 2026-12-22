package dev.apoc.facility.client.jam;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.jam.JamPayloads;
import dev.apoc.facility.jam.Jams;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * What jams a door, drawn over it: {@code textures/door_jam/<path>.png} in the cause's namespace, if there, laid on every
 * face of the door's own model as the cracks of a block being broken are, a block of it to each block of the door.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
public final class JamOverlay {
    /** Further than this it is not drawn (blocks). */
    private static final double FAR = 64;
    /** The texture of each cause met, if it has one. */
    private static final Map<ResourceLocation, Optional<RenderType>> TYPES = new HashMap<>();

    private JamOverlay() {}

    private static Optional<RenderType> type(ResourceLocation cause) {
        return TYPES.computeIfAbsent(cause, c -> {
            ResourceLocation texture = c.withPath(p -> "textures/door_jam/" + p + ".png");
            return Minecraft.getInstance().getResourceManager().getResource(texture).map(r -> RenderType.entityCutoutNoCullZOffset(texture));
        });
    }

    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || level == null || !JamPayloads.any()) return;
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        Set<RenderType> used = new LinkedHashSet<>();
        JamPayloads.each((door, cause) -> {
            Optional<RenderType> type = door.closerToCenterThan(eye, FAR) ? type(cause) : Optional.empty();
            if (type.isEmpty()) return;
            for (BlockPos cell : Jams.cells(level, door)) {
                if (!event.getFrustum().isVisible(new AABB(cell))) continue;
                pose.pushPose();
                pose.translate(cell.getX() - eye.x, cell.getY() - eye.y, cell.getZ() - eye.z);
                Minecraft.getInstance().getBlockRenderer().renderBreakingTexture(level.getBlockState(cell), cell, level, pose,
                        new SheetedDecalTextureGenerator(buffers.getBuffer(type.get()), pose.last(), 1), level.getModelData(cell));
                pose.popPose();
                used.add(type.get());
            }
        });
        used.forEach(buffers::endBatch);
    }

    /** What is told of a chunk comes after it: what was known before is over. A chunk left far behind at once is never said to be unloaded. */
    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel().isClientSide()) JamPayloads.forget(event.getChunk().getPos());
    }

    @SubscribeEvent
    static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) JamPayloads.forget(event.getChunk().getPos());
    }

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) JamPayloads.forgetAll();
    }

    /** On the mod bus. */
    @EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Reload {
        private Reload() {}

        @SubscribeEvent
        static void addListener(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> TYPES.clear());
        }
    }
}
