package dev.apoc.ark.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

/** Static section buffers. Coordinates stay section-local to preserve precision at distant anchor points. */
final class ScopeMesh implements AutoCloseable {
    private record Part(int y, boolean translucent, VertexBuffer buffer) {}
    private final List<Part> parts = new ArrayList<>();

    ScopeMesh(ScopeWorld world, ScopeWorld.Column column) {
        var blocks = Minecraft.getInstance().getBlockRenderer();
        var random = RandomSource.create();
        var stack = new PoseStack();
        var pos = new BlockPos.MutableBlockPos();
        try (var a = new ByteBufferBuilder(196608); var b = new ByteBufferBuilder(32768)) {
            for (int i = 0; i < column.sections.length; i++) {
                var section = column.sections[i];
                if (section.hasOnlyAir()) continue;
                int bottom = (column.bottom + i) << 4;
                var solid = new BufferBuilder(a, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
                var glass = new BufferBuilder(b, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
                for (int j = 0; j < 4096; j++) {
                    int x = j & 15, z = j >> 4 & 15, y = j >> 8;
                    var state = section.getBlockState(x, y, z);
                    if (state.isAir()) continue;
                    pos.set((column.x << 4) + x, bottom + y, (column.z << 4) + z);
                    if (!world.area.contains(pos)) continue;
                    var fluid = state.getFluidState();
                    if (!fluid.isEmpty()) blocks.renderLiquid(pos, world, glass, state, fluid);
                    if (state.getRenderShape() != RenderShape.MODEL) continue;
                    var model = blocks.getBlockModel(state);
                    var data = model.getModelData(world, pos, state, ModelData.EMPTY);
                    random.setSeed(state.getSeed(pos));
                    for (var layer : model.getRenderTypes(state, random, data)) {
                        stack.pushPose();
                        stack.translate(x, y, z);
                        blocks.renderBatched(state, pos, world, stack, layer == RenderType.translucent() ? glass : solid,
                                true, random, data, layer);
                        stack.popPose();
                    }
                }
                upload(bottom, solid, false);
                upload(bottom, glass, true);
            }
        } catch (RuntimeException failure) {
            close();
            throw failure;
        } finally {
            VertexBuffer.unbind();
        }
    }

    private void upload(int y, BufferBuilder builder, boolean translucent) {
        var data = builder.build();
        if (data == null) return;
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        parts.add(new Part(y, translucent, buffer));
        buffer.bind();
        buffer.upload(data);
    }

    void draw(Matrix4f view, Matrix4f projection, ShaderInstance shader, boolean transparent, double x, double eye, double z) {
        for (var part : parts) {
            if (part.translucent != transparent) continue;
            part.buffer.bind();
            var local = view.translate((float) x, (float) (part.y - eye), (float) z, new Matrix4f());
            part.buffer.drawWithShader(local, projection, shader);
        }
    }

    @Override public void close() {
        parts.forEach(part -> part.buffer.close());
        parts.clear();
    }
}
