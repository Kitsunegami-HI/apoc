package dev.apoc.mystery.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apoc.mystery.Actor;
import dev.apoc.mystery.Mystery;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Vector3f;

/** Static boxes from the three costumes. Bake once per resource reload. */
@EventBusSubscriber(modid = Mystery.ID, value = Dist.CLIENT)
public final class ActorRenderer extends EntityRenderer<Actor> {
    private static final String[] NAMES = {"shen_qingyi", "shen_wanfu", "ciyou"};
    private final List<Figure> figures = new ArrayList<>();

    @SubscribeEvent
    static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Mystery.ACTOR.get(), ActorRenderer::new);
    }

    private ActorRenderer(EntityRendererProvider.Context context) {
        super(context);
        for (String name : NAMES) {
            figures.add(load(name));
            figures.add(load(name + "_blank"));
        }
    }

    private record Figure(ResourceLocation texture, List<Quad> faces) {}

    private record Quad(Vector3f[] points, Vector3f normal, float u, float v, float w, float h) {
        void emit(VertexConsumer out, PoseStack.Pose pose, int light) {
            for (int i = 0; i < 4; i++) {
                Vector3f p = points[i];
                out.addVertex(pose, p.x, p.y, p.z).setColor(-1)
                        .setUv(i == 1 || i == 2 ? u+w : u, i >= 2 ? v+h : v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, normal.x, normal.y, normal.z);
            }
        }
    }

    private static final Quad BORROWED = new Quad(new Vector3f[]{
            new Vector3f(-4,40.6f,-4.04f), new Vector3f(4,40.6f,-4.04f),
            new Vector3f(4,34.6f,-4.04f), new Vector3f(-4,34.6f,-4.04f)
    }, new Vector3f(0,0,-1), .125f,.125f,.125f,.125f);

    private static ResourceLocation asset(String path) {
        return ResourceLocation.fromNamespaceAndPath(Mystery.ID, path);
    }

    private static Figure load(String name) {
        List<Quad> faces = new ArrayList<>();
        var resources = Minecraft.getInstance().getResourceManager();
        try (var in = resources.openAsReader(asset("geo/" + name + ".geo.json"))) {
            var model = JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            for (var bone : model.getAsJsonArray("bones")) {
                var cubes = bone.getAsJsonObject().getAsJsonArray("cubes");
                if (cubes != null) for (var cube : cubes) bake(faces, cube.getAsJsonObject());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Figure(asset("textures/entity/" + name + ".png"), faces);
    }

    private static float part(JsonObject obj, String field, int i) {
        return obj.getAsJsonArray(field).get(i).getAsFloat();
    }

    private static Vector3f vector(JsonObject obj, String field) {
        return new Vector3f(part(obj,field,0), part(obj,field,1), part(obj,field,2));
    }

    private static void bake(List<Quad> faces, JsonObject box) {
        Vector3f lo = vector(box,"origin"), hi = vector(box,"size").add(lo);
        Vector3f a = new Vector3f(lo.x,hi.y,lo.z), b = new Vector3f(hi.x,hi.y,lo.z), c = new Vector3f(hi.x,lo.y,lo.z);
        Vector3f m = new Vector3f(lo.x,hi.y,hi.z), o = new Vector3f(hi.x,lo.y,hi.z), p = new Vector3f(lo.x,lo.y,hi.z);
        if (box.has("rotation")) {
            Vector3f pivot = vector(box,"pivot"), r = vector(box,"rotation").mul((float)(Math.PI / 180));
            for (Vector3f point : List.of(a,b,c,lo,m,hi,o,p)) point.sub(pivot).rotateX(r.x).rotateY(r.y).rotateZ(r.z).add(pivot);
        }
        for (var entry : box.getAsJsonObject("uv").entrySet()) {
            Vector3f[] q = switch (entry.getKey()) {
                case "north" -> new Vector3f[]{a,b,c,lo};
                case "south" -> new Vector3f[]{hi,m,p,o};
                case "east" -> new Vector3f[]{b,hi,o,c};
                case "west" -> new Vector3f[]{m,a,lo,p};
                case "up" -> new Vector3f[]{b,a,m,hi};
                case "down" -> new Vector3f[]{o,p,lo,c};
                default -> throw new IllegalArgumentException(entry.getKey());
            };
            var uv = entry.getValue().getAsJsonObject();
            Vector3f normal = new Vector3f(q[1]).sub(q[0]).cross(new Vector3f(q[3]).sub(q[0])).normalize();
            faces.add(new Quad(q, normal, part(uv,"uv",0)/512, part(uv,"uv",1)/512,
                    part(uv,"uv_size",0)/512, part(uv,"uv_size",1)/512));
        }
    }

    private Figure figure(Actor a) {
        return figures.get(a.role()*2 + (a.face() == 0 ? 0 : 1));
    }

    @Override public ResourceLocation getTextureLocation(Actor a) {
        return figure(a).texture();
    }

    @Override public void render(Actor actor, float yaw, float delta, PoseStack pose, MultiBufferSource source, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180-yaw));
        pose.scale(.044f,.044f,.044f);
        VertexConsumer out = source.getBuffer(RenderType.entityCutout(getTextureLocation(actor)));
        for (Quad q : figure(actor).faces()) q.emit(out, pose.last(), light);
        var connection = Minecraft.getInstance().getConnection();
        if (actor.face() == 2 && connection != null) {
            actor.model().map(connection::getPlayerInfo).ifPresent(info ->
                    BORROWED.emit(source.getBuffer(RenderType.entityCutout(info.getSkin().texture())), pose.last(), light));
        }
        pose.popPose();
    }
}
