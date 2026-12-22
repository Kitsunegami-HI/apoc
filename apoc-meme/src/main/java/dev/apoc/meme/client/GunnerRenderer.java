package dev.apoc.meme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.Gunner;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Coordinates in model pixels, with the feet at zero and the muzzle pointing towards -Z. */
public final class GunnerRenderer extends EntityRenderer<Gunner> {
    private static final ResourceLocation TEXTURE = ApocMeme.id("textures/entity/dage.png");
    private final ModelPart rig = model();
    private final ModelPart torso = rig.getChild("torso");
    private final ModelPart aim = torso.getChild("aim");
    private final ModelPart flash = aim.getChild("flash");
    private final WeakHashMap<Gunner, ShotPose> poses = new WeakHashMap<>();

    GunnerRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = .35f;
    }

    @Override public ResourceLocation getTextureLocation(Gunner gunner) { return TEXTURE; }

    @Override public void render(Gunner g, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = g.age() + partial;
        float ramp = Math.clamp((age - 6) / (Gunner.WINDUP - 6), 0, 1);
        float lift = ramp * ramp * (3 - 2 * ramp);
        // Integral of a linear speed ramp. Keep the angle unwrapped across the windup boundary.
        float spin = 72 * (22 * ramp * ramp + Math.max(0, age - Gunner.WINDUP));
        boolean firing = poses.computeIfAbsent(g, ignored -> new ShotPose()).raised(g.shots(), g.tickCount + partial);
        float stride = lift * Mth.sin((age - Gunner.WINDUP) * .31f);
        // Hard cuts: the spin and legs keep moving independently of the two aim poses.
        torso.xRot = firing ? .05f : .21f;
        torso.getChild("head").xRot = firing ? -.15f : .98f;
        aim.xRot = firing ? -.21f : 1.14f;
        aim.z = firing ? -2.2f : -2.8f;
        rig.getChild("left").xRot = .12f + stride * .65f;
        rig.getChild("right").xRot = -.12f - stride * .65f;
        rig.getChild("left").getChild("shin").xRot = -.1f - Math.max(0, stride) * .64f;
        rig.getChild("right").getChild("shin").xRot = -.1f - Math.max(0, -stride) * .64f;
        rig.getChild("left").zRot = -.09f;
        rig.getChild("right").zRot = .09f;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - yaw - spin));
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        var out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        flash.visible = false;
        rig.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        if (firing) {
            torso.translateAndRotate(pose);
            aim.translateAndRotate(pose);
            flash.visible = true;
            flash.render(pose, out, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
        super.render(g, yaw, partial, pose, buffers, light);
    }

    // One 32x32 fabric/metal swatch per material in the generated atlas. Boxes are drawn on both sides, and two faces in one
    // plane flicker: each layer stands out from the one under it by about a quarter of a texel, or ends where it begins.
    private static final class Boxes {
        final CubeListBuilder cubes = CubeListBuilder.create();
        Boxes box(int tile, float x, float y, float z, float w, float h, float d) {
            cubes.texOffs(tile % 4 * 32, tile / 4 * 32).addBox(x, y, z, w, h, d);
            return this;
        }
    }

    private static ModelPart model() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        var body = new Boxes().box(3,-4,-12,-2,8,11.7f,4).box(1,-4.25f,-11,-2.6f,8.5f,9,5.2f)
                .box(0,-4.4f,-2,-2.4f,8.8f,2,4.8f).box(9,-1,-2.1f,-2.8f,2,1.6f,.6f)
                .box(2,-3.6f,-10,2.3f,7.2f,7,2.2f).box(0,-3,-7,4.5f,6,3,.5f)
                .box(11,-4.5f,-12.6f,-2.9f,9,1.7f,5.8f)
                .box(11,-4.1f,-13.9f,2,8.2f,3.2f,2.3f).box(5,-3.8f,-12,3.4f,7.6f,1,1.2f)
                .box(0,-3.3f,-10.5f,4,2,4.5f,1.5f).box(2,-3.1f,-17.1f,4.5f,.45f,7.3f,.45f)
                .box(8,-3.15f,-18,4.45f,.55f,.9f,.55f).box(8,-2,-10,-2.9f,4,.7f,.4f);
        for (int i : new int[]{-1,1}) {
            body.box(2, i * 3 - .8f,-11.5f,-3.15f,1.6f,7,.95f)
                    .box(0, i * 4.2f - 1,-4.3f,-1.5f,2,3.8f,3)
                    .box(4, i * 5.3f - 1.7f,-11.6f,-2.3f,3.4f,4,4.6f);
            var thigh = root.addOrReplaceChild(i < 0 ? "right" : "left",
                    new Boxes().box(4,-1.9f,0,-2,3.8f,6.3f,4).box(1,-2.15f,3,-2.25f,4.3f,1,4.5f)
                            .box(3,i*1.85f-.55f,1,-1.6f,1.1f,3.2f,3.2f).cubes, PartPose.offset(i*2.1f,-12,0));
            thigh.addOrReplaceChild("shin",new Boxes().box(3,-1.65f,0,-1.75f,3.3f,4,3.5f)
                    .box(1,-1.45f,-.8f,-2.4f,2.9f,2.6f,1).box(0,-1.9f,3,-2,3.8f,2.3f,4)
                    .box(1,-2.1f,4.3f,-3,4.2f,1.2f,5.2f).box(2,-2.2f,5.5f,-3.15f,4.4f,.5f,5.6f).cubes,PartPose.offset(0,6,0));
        }
        for (int x=-3;x<=3;x+=2)
            body.box(2,x-.8f,-6.6f,-3.6f,1.6f,3.7f,1.2f).box(0,x-.95f,-6,-3.85f,1.9f,.7f,.35f);
        var torso = root.addOrReplaceChild("torso", body.cubes, PartPose.offset(0,-12,0));
        var head = new Boxes().box(1,-3.7f,-7.6f,-3.7f,7.4f,7.6f,7.4f)
                .box(2,-3.4f,-8,-3.4f,6.8f,1,6.8f).box(0,-.55f,-8.2f,-3.2f,1.1f,.4f,6.4f)
                .box(0,-3.9f,-5.7f,-3.4f,7.8f,1,7.4f)
                .box(2,-2,-3,-4.6f,4,2.6f,1.6f).box(0,-1.45f,-2.8f,-5.6f,2.9f,2.2f,1.4f)
                .box(2,-1,-2.4f,-5.85f,2,1.4f,.5f).box(0,-.7f,-1.9f,-6.1f,1.4f,.5f,.5f)
                .box(0,2.6f,-3,-3,2.3f,2.9f,2.7f).box(3,4.6f,-2.8f,-2.8f,.6f,2.5f,2.3f);
        for (int i : new int[]{-1,1}) {
            float cx = i * 1.87f;
            head.box(5,cx-1,-6.4f,-4.2f,2,3.6f,.75f).box(5,cx-1.67f,-5.85f,-4.35f,3.34f,2.5f,.9f)
                    .box(0,cx-1.35f,-5.6f,-4.65f,2.7f,2,.6f).box(0,cx-.85f,-6.1f,-4.5f,1.7f,3,.5f)
                    .box(12,cx-1,-5.35f,-4.85f,2,1.45f,.35f).box(10,cx-.8f,-5.2f,-5.05f,1.3f,.45f,.35f)
                    .box(13,cx-.9f,-5.05f,-5.25f,.55f,.55f,.35f);
        }
        torso.addOrReplaceChild("head",head.cubes,PartPose.offset(0,-12.2f,0));
        var arms = new Boxes().box(4,-6.7f,-1,0,3.2f,5,3.5f).box(3,-6.45f,1,-5,2.7f,2.8f,6)
                .box(0,-5.3f,.6f,-6.8f,3.3f,3,3.4f).box(4,3.4f,-1,-2,3.2f,5,4.8f)
                .box(3,1,1.2f,-8,5,3,7).box(0,-2,1,-10,4,3,4);
        // Long scoped rifle with a vented handguard and a box magazine.
        arms.box(0,-4,-1,-6,2.5f,2.7f,7).box(2,-3.8f,-1.3f,-9,2.1f,1.8f,5)
                .box(11,-3.65f,-.8f,-13,1.8f,1.7f,4).box(0,-3.3f,-.55f,-19,1.1f,1.1f,6)
                .box(2,-3.55f,-.8f,-20,1.6f,1.6f,2).box(1,-3.7f,.8f,-7.8f,2,4.7f,2.7f)
                .box(7,-3.9f,4.2f,-8,2.4f,.8f,3.1f).box(0,-3.5f,-2.9f,-10,1.5f,1.8f,7)
                .box(1,-3.95f,-3.35f,-11.3f,2.4f,2.4f,2.7f).box(1,-3.8f,-3.15f,-4.7f,2.1f,2.3f,1.9f)
                .box(10,-3.55f,-2.95f,-11.55f,1.6f,1.6f,.4f).box(2,-3.3f,-3.6f,-7.8f,1.1f,.8f,1.2f);
        for (int i=0;i<4;i++) arms.box(1,-3.9f,-.6f,-12.6f+i,2.3f,1.75f,.45f);
        var gun = torso.addOrReplaceChild("aim",arms.cubes,PartPose.offset(0,-10,-2.8f));
        gun.addOrReplaceChild("flash",new Boxes().box(8,-4,-1.2f,-21,2.5f,2.5f,3)
                .box(13,-3.35f,-.65f,-23,1.2f,1.4f,4).box(7,-5.5f,-.3f,-20,5.5f,.7f,1)
                .box(7,-3,-2.8f,-20,.6f,5.6f,1).cubes,PartPose.offset(0,0,-2));
        return LayerDefinition.create(mesh,128,128).bakeRoot();
    }
}
