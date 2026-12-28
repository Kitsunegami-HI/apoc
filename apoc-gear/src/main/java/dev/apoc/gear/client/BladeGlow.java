package dev.apoc.gear.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.fx.client.ShaderPacks;
import dev.apoc.fx.client.veil.Veil;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.BladeLight;
import dev.apoc.gear.Weapons;
import java.util.EnumMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Depth-tested world glow, and a near veil for the first-person blades after a shader pack has finished. */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class BladeGlow extends RenderStateShard {
    static final RenderType HALO = RenderType.create("apoc_gear_blade_glow", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 8192, false, false, RenderType.CompositeState.builder()
                    .setShaderState(RENDERTYPE_LIGHTNING_SHADER).setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setWriteMaskState(COLOR_WRITE).setCullState(NO_CULL).createCompositeState(false));
    private static final float[] DISTANCE = {0, .18f, .32f, .55f, .78f, 1};
    private static final float[] POWER = {.94f, .79f, .45f, .18f, .05f, 0};

    private BladeGlow() {
        super("", () -> {}, () -> {});
    }

    private record Hand(ItemStack item, Matrix4f pose, Matrix4f projection) {}

    private static final EnumMap<ItemDisplayContext, Hand> HANDS = new EnumMap<>(ItemDisplayContext.class);
    private static final Matrix4f INVERSE_WORLD = new Matrix4f();
    private static boolean collect, haveWorld;

    private static boolean luminous(ItemStack stack) {
        return stack.is(Weapons.FLUORESCENT_TUBE.get()) || stack.is(Weapons.THERMAL_KATANA.get())
                || stack.is(Weapons.REAVER_DAGGER.get())
                || stack.is(Weapons.UCHIGATANA.get()) && "moonveil".equals(Patterns.listed(stack));
    }

    static void beginFrame(float partialTick, Consumer<Veil> veils) {
        HANDS.clear();
        haveWorld = false;
        Minecraft mc = Minecraft.getInstance();
        collect = mc.player != null && mc.options.getCameraType().isFirstPerson() && !mc.options.hideGui
                && (luminous(mc.player.getMainHandItem()) || luminous(mc.player.getOffhandItem()));
        if (!collect) return;
        veils.accept(new Veil(mc.gameRenderer.getMainCamera().getPosition(), 1.5, (eye, thin, light) -> {
            if (!haveWorld) return;
            for (Hand hand : HANDS.values()) {
                // The hand has its own FOV. Reproject onto a plane just inside the near clip of the world camera.
                // This keeps the lights attached during bobbing, a swing, and a change of world FOV.
                Matrix4f clip = new Matrix4f(hand.projection).mul(hand.pose);
                if (clip.transform(new Vector4f(.5f, .35f, .5f, 1)).w < .05f
                        || clip.transform(new Vector4f(.5f, 2, .5f, 1)).w < .05f) continue;
                clip.setRow(2, clip.getRow(3, new Vector4f()).mul(-.8f));
                paint(hand.item, hand.pose, new Mesh(light, new Matrix4f(INVERSE_WORLD).mul(clip)));
            }
        }));
    }

    @SubscribeEvent
    static void worldCamera(RenderLevelStageEvent event) {
        if (!collect || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        INVERSE_WORLD.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
        haveWorld = true;
    }

    public static void draw(ItemStack stack, ItemDisplayContext context, Matrix4f pose, MultiBufferSource output) {
        if (!luminous(stack) || Math.abs(pose.determinant3x3()) < 1e-12f) return;
        if (context.firstPerson() && collect) {
            Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix());
            HANDS.put(context, new Hand(stack, new Matrix4f(pose), projection));
        } else {
            paint(stack, pose, new Mesh(output.getBuffer(HALO), null));
        }
    }

    /** The normal batch takes quads; apoc-fx's additive layer takes triangles, two per quad. */
    private static final class Mesh {
        final VertexConsumer out;
        final Matrix4f projection;
        final Vector3f first = new Vector3f(), position = new Vector3f();
        int index, firstColour;

        Mesh(VertexConsumer out, Matrix4f projection) {
            this.out = out;
            this.projection = projection;
        }

        void add(Matrix4f pose, float x, float y, float z, int colour) {
            if (projection == null) {
                out.addVertex(pose, x, y, z).setColor(colour);
                return;
            }
            projection.transformProject(position.set(x, y, z));
            out.addVertex(position).setColor(colour);
            if (index == 0) {
                first.set(position);
                firstColour = colour;
            } else if (index == 2) {
                out.addVertex(first).setColor(firstColour);
                out.addVertex(position).setColor(colour);
            }
            index = (index + 1) & 3;
        }
    }

    private static void paint(ItemStack stack, Matrix4f pose, Mesh vertices) {
        boolean tube = stack.is(Weapons.FLUORESCENT_TUBE.get());
        boolean thermal = stack.is(Weapons.THERMAL_KATANA.get());
        boolean moon = stack.is(Weapons.UCHIGATANA.get()) && "moonveil".equals(Patterns.listed(stack));
        var hue = BladeLight.colour(stack);
        int colour = hue != null ? hue.rgb : moon ? 0x69BFFF : 0xAF67FF;
        Minecraft mc = Minecraft.getInstance();
        boolean still = mc.options.hideLightningFlash().get() || mc.level == null;
        float tick = still ? 0 : mc.level.getGameTime() % 1200 + mc.getTimer().getGameTimeDeltaPartialTick(false);

        // Inverse-transform the eye once, then span the plane perpendicular to its line to the blade axis.
        Vector3f eye = new Matrix4f(pose).invertAffine().transformPosition(new Vector3f()).sub(.5f, .5f, .5f);
        float norm = Math.max(.0001f, Mth.sqrt(eye.x * eye.x + eye.z * eye.z));
        float dx = eye.z / norm, dz = -eye.x / norm;
        // Pull the luminous ridge to the front surface along the view ray. Its silhouette stays put and the
        // white core remains visible over the opaque model, including when the light comes from behind.
        float depth = (tube ? 1.02f : .48f) / (16 * norm);
        Matrix4f front = vertices.projection != null ? pose : new Matrix4f().scaling(1 - Math.min(depth, .12f)).mul(pose);
        boolean packed = vertices.projection == null && ShaderPacks.inUse();
        if (tube) {
            float pulse = .93f + .055f * Mth.sin(tick * Mth.TWO_PI / 40);
            float width = packed ? 1.7f : 3.6f;
            strip(vertices, front, dx, dz, 8, 4.8f, 8, 29.05f, width, pulse, pulse, colour);
            strip(vertices, front, dx, dz, 8, 4.91f, 8, 29.05f, 1.27f, .96f, .96f, 0xFFFFFF);
            cap(vertices, front, dx, dz, 8, 29.05f, 1.27f, .96f, 0xFFFFFF);
            cap(vertices, front, dx, dz, 8, 29.05f, width, pulse, colour);
            cap(vertices, pose, dx, dz, 8, 4.8f, -width, pulse, colour);
        } else if (thermal || moon) {
            // The same parabolic cutting edge as weapon_models._katana. A single hot spot runs from collar to tip.
            float u0 = 0, x0 = 7.1f, y0 = 6.1f, a0 = .42f;
            for (int i = 1; i <= 16; i++) {
                float u = i / 16f, x = 7.1f + 2.4f * u * u, y = 6.1f + 25.2f * u;
                float wave = still ? 0 : Math.max(0, Mth.cos(Mth.TWO_PI * (u * .77f - tick / 30)));
                float power = (moon ? .21f : .45f) + .35f * wave * wave * wave;
                strip(vertices, front, dx, dz, x0, y0, x, y, packed ? .92f : moon ? 1.18f : 2.08f, a0, power, colour);
                if (thermal) strip(vertices, front, dx, dz, x0, y0, x, y, .38f, .54f, .54f, 0xfff7d9);
                if (thermal && !still && wave > .5f) {
                    float offset = .35f * wave;
                    float n = offset * (1 + .62f * Mth.sin(73 * u + tick * .89f));
                    float m = offset * (1 + .62f * Mth.sin(73 * u0 + tick * .89f));
                    strip(vertices, pose, dx, dz, x0 - m, y0, x - n, y, .23f, wave * .72f, wave * .72f, colour);
                }
                x0 = x;
                y0 = y;
                a0 = power;
                u0 = u;
            }
        } else {
            cap(vertices, pose, dx, dz, 8, 7.15f, 1.9f, .65f, colour);
            cap(vertices, pose, dx, dz, 8, 7.15f, -1.9f, .65f, colour);
        }
    }

    private static void strip(Mesh v, Matrix4f pose, float dx, float dz, float x0, float y0,
            float x1, float y1, float radius, float a, float b, int rgb) {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 1; i < DISTANCE.length; i++) {
                float lo = side * radius * DISTANCE[i - 1], hi = side * radius * DISTANCE[i];
                point(v, pose, x0, y0, dx, dz, lo, rgb, POWER[i - 1] * a);
                point(v, pose, x1, y1, dx, dz, lo, rgb, POWER[i - 1] * b);
                point(v, pose, x1, y1, dx, dz, hi, rgb, POWER[i] * b);
                point(v, pose, x0, y0, dx, dz, hi, rgb, POWER[i] * a);
            }
        }
    }

    private static void cap(Mesh v, Matrix4f pose, float dx, float dz, float x, float y, float r, float a, int rgb) {
        for (int j = 0; j < 8; j++) {
            float b = Mth.PI * j / 8, c = Mth.PI * (j + 1) / 8;
            for (int i = 1; i < DISTANCE.length; i++) {
                float lo = r * DISTANCE[i - 1], hi = r * DISTANCE[i];
                point(v, pose, x, y + lo * Mth.sin(b), dx, dz, lo * Mth.cos(b), rgb, POWER[i - 1] * a);
                point(v, pose, x, y + lo * Mth.sin(c), dx, dz, lo * Mth.cos(c), rgb, POWER[i - 1] * a);
                point(v, pose, x, y + hi * Mth.sin(c), dx, dz, hi * Mth.cos(c), rgb, POWER[i] * a);
                point(v, pose, x, y + hi * Mth.sin(b), dx, dz, hi * Mth.cos(b), rgb, POWER[i] * a);
            }
        }
    }

    private static void point(Mesh v, Matrix4f pose, float x, float y, float dx, float dz, float d, int rgb, float alpha) {
        v.add(pose, (x + d * dx) / 16, y / 16, (8 + d * dz) / 16, rgb | Math.round(255 * alpha) << 24);
    }
}
