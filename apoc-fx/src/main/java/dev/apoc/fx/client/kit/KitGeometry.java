package dev.apoc.fx.client.kit;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.math.Transformation;
import dev.apoc.fx.ApocFx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.GsonHelper;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.RenderTypeGroup;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import net.neoforged.neoforge.client.model.geometry.UnbakedGeometryHelper;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * The model loader {@code apoc_fx:kit}: a block model that also takes sheets several blocks wide, joined frames, and faces
 * at any angle.
 * <pre>{@code
 * {"loader": "apoc_fx:kit", "parent": "minecraft:block/block", "textures": {"all": "...", "frame": "..."},
 *  "sheets": {"all": [4, 4], "frame": "joined"},
 *  "elements": [ ...as in any block model... ],
 *  "quads": [{"texture": "#skin", "points": [[x, y, z, u, v], four of them], "cullface": "north"}], "alike": ["layers"],
 *  "parts": [{"when": {"up": false, "east": true}, "every": ["x", 3, 0], "elements": [...], "quads": [...]}]}
 * }</pre>
 * <ul>
 * <li>A texture named in {@code sheets} with a width and a height in blocks is laid over the world: each face shows the
 * piece of it where the block stands, so a wall runs on for that many blocks before it repeats.</li>
 * <li>A {@code "joined"} texture has 4 by 4 pictures, picked by which neighbours are the same block (facing the same way):
 * 1 above, 2 to the right, 4 below, 8 to the left, added up; the picture is at column n mod 4, row n / 4.</li>
 * <li>{@code quads} are faces with corners anywhere, counter-clockwise seen from the front, in sixteenths of a block; u and
 * v run 0 to 16 as in an element's uv. Optional: {@code shade} (true), {@code light} (0 to 15, it glows),
 * {@code ambientocclusion} (true).</li>
 * <li>{@code parts} show only in some places: {@code when} says on which sides the same block (facing the same way) must be
 * (true) or must not be (false), {@code every} shows it at each so many blocks along an axis, from an offset. So a railing
 * has its post where it ends and a tarpaulin its bar at the top. Sides and axes turn with the model.</li>
 * <li>{@code alike} names properties of the block a neighbour must have the same value of to be the same block: a wall of
 * sandbags ends where the next one is lower.</li>
 * </ul>
 * On a texture of {@code sheets}, a face shows what lies where it is in the block: its own uv and rotation count for
 * nothing, so a decal or a brace needs a texture of its own. An item shows the sheet's first piece, with no neighbours.
 * "Facing the same way" is the horizontal facing alone. In a weighted list of models only the first is asked where it
 * stands: it must be one of these, and one that joins (a joined sheet or a {@code when}) if any other in the list does.
 */
public record KitGeometry(List<BlockElement> elements, List<Free> quads, List<Part> parts, Map<String, Sheet> sheets, List<String> alike) implements IUnbakedGeometry<KitGeometry> {

    /** How a texture is laid out: so many blocks wide and high over the world, or a set of joined pictures. */
    record Sheet(int wide, int high, boolean joined) {
        static final Sheet JOINED = new Sheet(4, 4, true);
    }

    /** A face with corners anywhere: x, y, z in blocks, u and v in 0..1, four times over. */
    record Free(String texture, float[] points, @Nullable Direction cull, boolean shade, int light, boolean ambientOcclusion) {}

    /** What shows only where its neighbours and its place allow. */
    record Part(When when, List<BlockElement> elements, List<Free> quads) {}

    /**
     * Where a part shows: the same block on every side in {@code joined}, on none in {@code apart} (a bit a side,
     * {@link Direction#get3DDataValue}), and at each {@code every}th block along the axis.
     */
    record When(int joined, int apart, Direction.Axis axis, int every, int offset) {
        boolean shows(int joins, int x, int y, int z) {
            return (joins & joined) == joined && (joins & apart) == 0 && (every < 2 || Math.floorMod(axis.choose(x, y, z), every) == offset);
        }

        When turned(ModelState state) {
            Transformation turn = state.getRotation();
            Direction along = turn.rotateTransform(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE));
            return new When(turned(turn, joined), turned(turn, apart), along.getAxis(), every, offset);
        }

        private static int turned(Transformation turn, int sides) {
            int out = 0;
            for (Direction side : Direction.values()) if ((sides & 1 << side.get3DDataValue()) != 0) out |= 1 << turn.rotateTransform(side).get3DDataValue();
            return out;
        }

        static When read(JsonObject json) {
            int joined = 0, apart = 0;
            for (var entry : GsonHelper.getAsJsonObject(json, "when", new JsonObject()).entrySet()) {
                Direction side = Direction.byName(entry.getKey());
                if (side == null) throw new JsonParseException("Not a side: " + entry.getKey());
                if (entry.getValue().getAsBoolean()) joined |= 1 << side.get3DDataValue();
                else apart |= 1 << side.get3DDataValue();
            }
            if (!json.has("every")) return new When(joined, apart, Direction.Axis.X, 0, 0);
            JsonArray every = json.getAsJsonArray("every");
            Direction.Axis axis = Direction.Axis.byName(every.get(0).getAsString());
            if (axis == null) throw new JsonParseException("Not an axis: " + every.get(0));
            int step = every.get(1).getAsInt(), offset = every.size() > 2 ? every.get(2).getAsInt() : 0;
            return new When(joined, apart, axis, step, step > 1 ? Math.floorMod(offset, step) : 0);
        }
    }

    /** The baked faces of a part, by side (6: those no neighbour hides). */
    record BakedPart(When when, List<List<BakedQuad>> sides) {}

    @Override
    public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides) {
        Transformation root = context.getRootTransform();
        ModelState turned = root.isIdentity() ? state : UnbakedGeometryHelper.composeRootTransformIntoModelState(state, root);
        TextureAtlasSprite particle = sprites.apply(context.getMaterial("particle"));
        SimpleBakedModel.Builder builder = new SimpleBakedModel.Builder(context.useAmbientOcclusion(), context.useBlockLight(), context.isGui3d(),
                context.getTransforms(), overrides).particle(particle);
        Map<TextureAtlasSprite, Sheet> laid = new HashMap<>();
        sheets.forEach((name, sheet) -> {
            if (!context.hasMaterial(name)) throw new IllegalArgumentException("No texture " + name + " for the sheet of that name, in " + context.getModelName());
            laid.put(sprites.apply(context.getMaterial("#" + name)), sheet);
        });
        bake(elements, quads, context, sprites, turned, (cull, quad) -> {
            if (cull == null) builder.addUnculledFace(quad);
            else builder.addCulledFace(cull, quad);
        });
        List<BakedPart> shown = new ArrayList<>();
        for (Part part : parts) {
            List<List<BakedQuad>> sides = new ArrayList<>();
            for (int k = 0; k < 7; k++) sides.add(new ArrayList<>());
            bake(part.elements, part.quads, context, sprites, turned, (cull, quad) -> sides.get(cull == null ? 6 : cull.get3DDataValue()).add(quad));
            shown.add(new BakedPart(part.when.turned(turned), sides));
        }
        var hint = context.getRenderTypeHint();
        RenderTypeGroup types = hint != null ? context.getRenderType(hint) : RenderTypeGroup.EMPTY;
        BakedModel model = builder.build(types);
        return laid.isEmpty() && shown.isEmpty() ? model : new KitModel(model, laid, shown, alike);
    }

    private static void bake(List<BlockElement> elements, List<Free> quads, IGeometryBakingContext context, Function<Material, TextureAtlasSprite> sprites,
                             ModelState state, BiConsumer<Direction, BakedQuad> out) {
        for (BlockElement element : elements)
            element.faces.forEach((direction, face) -> out.accept(turned(state, face.cullForDirection()),
                    BlockModel.bakeFace(element, face, sprites.apply(context.getMaterial(face.texture())), direction, state)));
        for (Free free : quads) out.accept(turned(state, free.cull), bake(free, sprites.apply(context.getMaterial(free.texture)), state));
    }

    @Nullable
    private static Direction turned(ModelState state, @Nullable Direction side) {
        return side == null ? null : state.getRotation().rotateTransform(side);
    }

    private static BakedQuad bake(Free free, TextureAtlasSprite sprite, ModelState state) {
        Transformation turn = state.getRotation().blockCenterToCorner();
        Vector3f[] at = new Vector3f[4];
        for (int k = 0; k < 4; k++) at[k] = turn.getMatrix().transformPosition(new Vector3f(free.points[k * 5], free.points[k * 5 + 1], free.points[k * 5 + 2]));
        Vector3f normal = new Vector3f(at[2]).sub(at[0]).cross(new Vector3f(at[3]).sub(at[1]));
        if (normal.lengthSquared() < 1e-12f) normal.set(0, 1, 0);
        normal.normalize();
        QuadBakingVertexConsumer out = new QuadBakingVertexConsumer();
        out.setSprite(sprite);
        Direction side = facing(normal);
        out.setDirection(side);
        out.setShade(free.shade);
        out.setHasAmbientOcclusion(free.ambientOcclusion);
        int first = first(at, side);
        for (int n = 0; n < 4; n++) {
            int k = first + n & 3;
            out.addVertex(at[k].x, at[k].y, at[k].z).setColor(255, 255, 255, 255).setUv(sprite.getU(free.points[k * 5 + 3]), sprite.getV(free.points[k * 5 + 4]))
                    .setUv2(free.light << 4, free.light << 4).setNormal(normal.x, normal.y, normal.z);
        }
        return out.bakeQuad();
    }

    /** The side a face is lit as. One at exactly 45 degrees goes up or down before across: rounding must not pick, facet by facet. */
    static Direction facing(Vector3f normal) {
        return Direction.getNearest(normal.x, normal.y * 1.002f, normal.z * 1.001f);
    }

    /**
     * Which corner to begin a face with. The game hands out its soft shadows by a corner's number, in the order its own
     * faces of that side have, so a face must begin where they do.
     */
    static int first(Vector3f[] at, Direction side) {
        Vector3f low = new Vector3f(at[0]), high = new Vector3f(at[0]);
        for (Vector3f corner : at) {
            low.min(corner);
            high.max(corner);
        }
        float[] box = {low.y, high.y, low.z, high.z, low.x, high.x};
        FaceInfo order = FaceInfo.fromFacing(side);
        int best = 0;
        float least = Float.MAX_VALUE;
        for (int first = 0; first < 4; first++) {
            float off = 0;
            for (int n = 0; n < 4; n++) {
                FaceInfo.VertexInfo corner = order.getVertexInfo(n);
                off += at[first + n & 3].distanceSquared(box[corner.xFace], box[corner.yFace], box[corner.zFace]);
            }
            if (off < least - 1e-6f) {
                least = off;
                best = first;
            }
        }
        return best;
    }

    static KitGeometry read(JsonObject json, JsonDeserializationContext context) {
        List<BlockElement> elements = elements(json, context);
        List<Free> quads = quads(json);
        List<Part> parts = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(json, "parts", new JsonArray())) {
            JsonObject part = e.getAsJsonObject();
            parts.add(new Part(When.read(part), elements(part, context), quads(part)));
        }
        if (elements.isEmpty() && quads.isEmpty() && parts.isEmpty()) throw new JsonParseException("A kit model needs elements, quads or parts");
        Map<String, Sheet> sheets = new HashMap<>();
        for (var entry : GsonHelper.getAsJsonObject(json, "sheets", new JsonObject()).entrySet()) sheets.put(entry.getKey(), sheet(entry.getValue()));
        List<String> alike = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(json, "alike", new JsonArray())) alike.add(e.getAsString());
        return new KitGeometry(elements, quads, List.copyOf(parts), Map.copyOf(sheets), List.copyOf(alike));
    }

    private static List<BlockElement> elements(JsonObject json, JsonDeserializationContext context) {
        List<BlockElement> out = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(json, "elements", new JsonArray())) out.add(context.deserialize(e, BlockElement.class));
        return List.copyOf(out);
    }

    private static List<Free> quads(JsonObject json) {
        List<Free> out = new ArrayList<>();
        for (JsonElement e : GsonHelper.getAsJsonArray(json, "quads", new JsonArray())) out.add(free(e.getAsJsonObject()));
        return List.copyOf(out);
    }

    private static Sheet sheet(JsonElement json) {
        if (json.isJsonPrimitive()) {
            if (!json.getAsString().equals("joined")) throw new JsonParseException("A sheet is [wide, high] or \"joined\", not " + json);
            return Sheet.JOINED;
        }
        JsonArray size = json.getAsJsonArray();
        int wide = size.get(0).getAsInt(), high = size.get(1).getAsInt();
        if (wide < 1 || high < 1 || wide > 16 || high > 16) throw new JsonParseException("A sheet is 1 to 16 blocks wide and high, not " + json);
        return new Sheet(wide, high, false);
    }

    private static Free free(JsonObject json) {
        JsonArray points = GsonHelper.getAsJsonArray(json, "points");
        if (points.size() != 4) throw new JsonParseException("A quad has four points, not " + points.size());
        float[] at = new float[20];
        for (int k = 0; k < 4; k++)
            for (int c = 0; c < 5; c++) at[k * 5 + c] = points.get(k).getAsJsonArray().get(c).getAsFloat() / 16;
        String cull = GsonHelper.getAsString(json, "cullface", "");
        return new Free(GsonHelper.getAsString(json, "texture"), at, cull.isEmpty() ? null : Direction.byName(cull), GsonHelper.getAsBoolean(json, "shade", true),
                GsonHelper.getAsInt(json, "light", 0), GsonHelper.getAsBoolean(json, "ambientocclusion", true));
    }

    @EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    static final class Loader {
        private Loader() {}

        @SubscribeEvent
        static void register(ModelEvent.RegisterGeometryLoaders event) {
            event.register(ApocFx.id("kit"), (IGeometryLoader<KitGeometry>) KitGeometry::read);
        }
    }
}
