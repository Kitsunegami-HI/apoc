package dev.apoc.fx.client.view;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.apoc.fx.client.RenderTypeTexture;
import java.util.IdentityHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;

/**
 * What {@link Heat} has the renderers of entities draw into: the faces of their models, by render type, with how warm
 * they are for a colour. Whatever else there is to an entity (its name, a leash, an enchantment's shine) is left out.
 */
public final class HeatBuffers implements MultiBufferSource {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    /** Armour takes the body's warmth, but not all of it. */
    private static final float ARMOUR = 0.6f;
    /** Render types; a mod that makes new ones all the time is not to fill the memory. */
    private static final int MOST = 256;

    private final Map<RenderType, Batch> batches = new IdentityHashMap<>();
    private final Batch heatproof = new Batch(WHITE, VertexFormat.Mode.QUADS);
    private float warmth;
    private boolean burning;
    private int items;

    HeatBuffers() {}

    /** What is drawn from now on is as warm as that, 0–1. */
    void next(float newWarmth, boolean burns) {
        warmth = newWarmth;
        burning = burns;
        items = 0;
    }

    /** An item is being drawn, or is done: what someone holds is not warm. */
    public void item(boolean begins) {
        items += begins ? 1 : -1;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        Batch batch = batches.get(type);
        if (batch == null) {
            boolean shows = (type.mode() == VertexFormat.Mode.QUADS || type.mode() == VertexFormat.Mode.TRIANGLES)
                    && type.format().contains(VertexFormatElement.COLOR) && type.format().contains(VertexFormatElement.UV0)
                    && type.format().contains(VertexFormatElement.NORMAL);
            batch = new Batch(shows ? RenderTypeTexture.of(type) : null, type.mode());
            batches.put(type, batch);
        }
        float share = burning ? 1 : items > 0 ? 0 : batch.armour ? ARMOUR : 1;
        return batch.begin(Math.round(warmth * share * 255), burning ? 255 : 0);
    }

    /** For what only hides others: faces of four corners. */
    VertexConsumer heatproof() {
        return heatproof.begin(0, 0);
    }

    /** All of it, into what is bound. */
    void draw(ShaderInstance sh) {
        batches.values().forEach(b -> b.draw(sh));
        heatproof.draw(sh);
        if (batches.size() <= MOST) return;
        batches.values().forEach(Batch::close);
        batches.clear();
    }

    /** None of it. */
    void drop() {
        batches.values().forEach(Batch::close);
        batches.clear();
        heatproof.close();
    }

    private static final class Batch implements VertexConsumer {
        /** Null: none of it shows. */
        private final @Nullable ResourceLocation texture;
        private final VertexFormat.Mode mode;
        private final boolean armour;
        private @Nullable ByteBufferBuilder bytes;
        private @Nullable BufferBuilder faces;
        private int red, green;

        Batch(@Nullable ResourceLocation texture, VertexFormat.Mode mode) {
            this.texture = texture;
            this.mode = mode;
            armour = texture != null && texture.getPath().contains("armor");
        }

        Batch begin(int newRed, int newGreen) {
            red = newRed;
            green = newGreen;
            if (texture != null && faces == null) {
                if (bytes == null) bytes = new ByteBufferBuilder(8192);
                faces = new BufferBuilder(bytes, mode, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
            }
            return this;
        }

        void draw(ShaderInstance sh) {
            MeshData mesh = faces == null ? null : faces.build();
            faces = null;
            if (mesh == null) return;
            sh.setSampler("SkinSampler", Minecraft.getInstance().getTextureManager().getTexture(texture));
            sh.apply();
            BufferUploader.draw(mesh);
            sh.clear();
        }

        void close() {
            faces = null;
            if (bytes != null) bytes.close();
            bytes = null;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (faces != null) faces.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            if (faces != null) faces.setColor(red, green, 0, a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (faces != null) faces.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (faces != null) faces.setNormal(x, y, z);
            return this;
        }
    }
}
