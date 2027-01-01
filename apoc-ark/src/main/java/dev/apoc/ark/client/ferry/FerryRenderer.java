package dev.apoc.ark.client.ferry;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryFlight;
import dev.apoc.map.client.FarTerrain;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import javax.annotation.Nullable;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Draws the ferry: {@link FerryModel} with its parts moving, and the light under it ({@link FerryLight}). */
public final class FerryRenderer extends EntityRenderer<Ferry> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ApocArk.id("ferry"), "main");
    private static final ResourceLocation TEXTURE = ApocArk.id("textures/entity/ferry.png"), GLOW = ApocArk.id("textures/entity/ferry_glow.png");
    /**
     * The windows: vanilla's translucent entities, but that they hide nothing drawn after them. Water, clouds and people are,
     * and those aboard look out at them through these windows. Each side of them is a face of its own, the inner one fainter.
     */
    private static final RenderType GLASS = RenderType.create(ApocArk.MODID + ":ferry_glass", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TEXTURE, false, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    /** How far a door slides back, in the model's pixels (16 a block); how far the ramp folds down, in degrees. */
    private static final float DOOR_BACK = 21, RAMP = 59;
    /** How small the legs draw in as it flies: across, and up. */
    private static final float LEGS_ACROSS = 0.45f, LEGS_UP = 0.2f;
    /** From where a leg hangs to the ground, in pixels. */
    private static final float LEG = 14;
    /** The block light inside, whatever it is outside: the cabin's own lamps. */
    private static final int CABIN_LIGHT = 12;
    /** Degrees its thrusters tilt, and its nose dips, for every block a tick it flies on. */
    private static final float TILT = 45, DIP = 12, TILT_MOST = 30;
    /** How far the rings turn in a tick, in degrees: more the harder the thrusters burn. */
    private static final float SPIN = 3;
    /** How far the crystals bob, in pixels, and the lantern swings, in degrees: more as it speeds up or slows down. */
    private static final float BOB = 1.2f, SWING = 4, SWING_ON = 40;

    /** The one in use, for what draws a ferry that is not there ({@link HomecomingScreen}); another after a reload. */
    private static @Nullable FerryRenderer current;

    private final ModelPart root;
    private final List<ModelPart> rings, thrusters, doors, ramps, legs, crystals, lanterns;
    /** The inside, lit by its own lamps, and the windows, see-through: each is drawn on its own. */
    private final ModelPart cabin, glass, panes;
    /** Where the thrusters blow from, in the model's blocks. */
    private final List<Vector3f> nozzles;

    public FerryRenderer(EntityRendererProvider.Context context) {
        super(context);
        current = this;
        root = context.bakeLayer(LAYER);
        rings = parts("ring_left", "ring_right");
        thrusters = parts("thruster_left", "thruster_right");
        doors = parts("door_left", "door_right");
        ramps = parts("ramp");
        crystals = parts("crystal_left", "crystal_right");
        lanterns = parts("lantern");
        TreeSet<String> names = new TreeSet<>();
        root.visit(new PoseStack(), (pose, path, index, cube) -> names.addAll(Arrays.asList(path.split("/"))));
        legs = parts(names.stream().filter(n -> n.startsWith("leg_")).toArray(String[]::new));
        cabin = root.getChild("cabin");
        glass = root.getChild("glass");
        panes = root.getChild("panes");
        nozzles = List.of(nozzle("ring_left"), nozzle("ring_right"));
    }

    private List<ModelPart> parts(String... names) {
        return Arrays.stream(names).map(this::part).flatMap(Optional::stream).toList();
    }

    /** The part of that name, wherever it hangs. */
    private Optional<ModelPart> part(String name) {
        return root.getAllParts().filter(p -> p.hasChild(name)).findFirst().map(p -> p.getChild(name));
    }

    /** The middle of the ring of that name, as modelled. */
    private Vector3f nozzle(String name) {
        Vector3f middle = new Vector3f();
        root.visit(new PoseStack(), (pose, path, index, cube) -> {
            if (path.endsWith("/" + name)) pose.pose().getTranslation(middle);
        });
        return middle;
    }

    @Override
    public void render(Ferry ferry, float yaw, float partialTick, PoseStack stack, MultiBufferSource buffers, int light) {
        double time = ferry.time(partialTick);
        FerryFlight flight = ferry.flight();
        FerryFlight.Pose now = flight.at(time);
        if (flight.gone(time)) return;
        float ahead = (float) (now.on() - flight.at(time - 1).on()) * Mth.cos(now.turned() * Mth.DEG_TO_RAD);

        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(180 - ferry.getYRot() - now.turned()));
        draw(stack, buffers, now, ahead, time, light);
        stack.popPose();

        // The circle lies on the pad, wherever the ferry is over it.
        Vec3 pad = ferry.pad(), at = ferry.getPosition(partialTick);
        stack.pushPose();
        stack.translate(pad.x - at.x, pad.y - at.y, pad.z - at.z);
        FerryLight.circle(stack, buffers, now, time);
        stack.popPose();
        super.render(ferry, yaw, partialTick, stack, buffers, light);
    }

    static @Nullable FerryRenderer current() {
        return current;
    }

    /** Draws one that is as {@code now} says and flies on at {@code ahead} blocks a tick, standing at the middle of {@code stack} with its nose to -z. */
    void draw(PoseStack stack, MultiBufferSource buffers, FerryFlight.Pose now, float ahead, double time, int light) {
        pose(now, ahead, time);
        stack.pushPose();
        stack.mulPose(Axis.XP.rotationDegrees(-ahead * DIP));
        stack.scale(-1, -1, 1);
        stack.translate(0, -1.5f, 0);
        VertexConsumer solid = buffers.getBuffer(RenderType.entityCutout(TEXTURE));
        glass.visible = panes.visible = cabin.visible = false;
        root.render(stack, solid, light, OverlayTexture.NO_OVERLAY);
        cabin.visible = true;
        int inside = LightTexture.pack(Math.max(LightTexture.block(light), CABIN_LIGHT), LightTexture.sky(light));
        cabin.render(stack, solid, inside, OverlayTexture.NO_OVERLAY);
        root.render(stack, buffers.getBuffer(RenderType.eyes(GLOW)), light, OverlayTexture.NO_OVERLAY);
        glass.visible = true;
        glass.render(stack, buffers.getBuffer(GLASS), light, OverlayTexture.NO_OVERLAY);
        // A shader pack may paint a see-through entity as if it were solid: then there is no glass from inside, or no one
        // could look out.
        if (!FarTerrain.shaderPackInUse()) {
            panes.visible = true;
            panes.render(stack, buffers.getBuffer(GLASS), light, OverlayTexture.NO_OVERLAY);
        }
        for (Vector3f nozzle : nozzles) {
            stack.pushPose();
            stack.translate(nozzle.x, nozzle.y, nozzle.z);
            stack.mulPose(Axis.XP.rotationDegrees(tilt(ahead)));
            FerryLight.jet(stack, buffers, now.thrust(), time);
            stack.popPose();
        }
        stack.popPose();
    }

    /** Degrees the thrusters tilt, flying on at {@code ahead} blocks a tick: their jets point back. */
    private static float tilt(float ahead) {
        return Mth.clamp(ahead * TILT, -TILT_MOST, TILT_MOST);
    }

    private void pose(FerryFlight.Pose now, float ahead, double time) {
        root.getAllParts().forEach(ModelPart::resetPose);
        for (ModelPart thruster : thrusters) thruster.xRot += tilt(ahead) * Mth.DEG_TO_RAD;
        for (int i = 0; i < rings.size(); i++) rings.get(i).yRot += (i % 2 == 0 ? 1 : -1) * (float) Math.toRadians(time * SPIN % 360);
        for (int i = 0; i < crystals.size(); i++) crystals.get(i).y += BOB * (float) Math.sin(time * 0.07 + i);
        for (ModelPart lantern : lanterns) {
            lantern.xRot += (SWING * (float) Math.sin(time * 0.09) + SWING_ON * ahead) * Mth.DEG_TO_RAD;
            lantern.zRot += SWING * (float) Math.sin(time * 0.07) * Mth.DEG_TO_RAD;
        }
        for (ModelPart door : doors) door.z += DOOR_BACK * now.doors();
        for (ModelPart ramp : ramps) ramp.xRot -= RAMP * Mth.DEG_TO_RAD * now.doors();
        // Sinking onto its legs, it keeps its feet on the pad.
        float sunk = now.up() < 0 ? (float) -now.up() * 16 : 0;
        for (ModelPart leg : legs) {
            leg.xScale = Mth.lerp(now.legs(), LEGS_ACROSS, 1);
            leg.yScale = Mth.lerp(now.legs(), LEGS_UP, 1) - sunk / LEG;
        }
    }

    @Override
    public ResourceLocation getTextureLocation(Ferry ferry) {
        return TEXTURE;
    }
}
