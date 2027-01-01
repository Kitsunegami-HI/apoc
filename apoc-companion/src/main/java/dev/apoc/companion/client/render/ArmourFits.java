package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.fit.BodyFit;
import dev.apoc.companion.client.fit.Covers;
import dev.apoc.companion.client.fit.FittedMesh;
import dev.apoc.companion.client.fit.PlayerPart;
import dev.apoc.companion.client.fit.TextureMask;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.client.GearLayer;
import dev.apoc.gear.client.GearModels;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * What she wears, put on her body: vanilla's and other mods' armour as their humanoid models draw it (apoc-guns' 3D
 * armour through its own model), and apoc-gear's pieces through apoc-gear's models, each fitted to her ({@link FittedMesh})
 * once per model and kept; and which of her cubes to leave out under them ({@link Covers}), once per set of things worn.
 */
public final class ArmourFits {
    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /**
     * A piece as drawn: its mesh, for each texture laid on it the render type and tint, which of it is painted, and whether
     * it may hide anything of hers that pokes through it ({@link #covers}).
     */
    public record Piece(FittedMesh mesh, List<Layer> layers, List<TextureMask> masks, boolean covers) {}

    public record Layer(RenderType type, int colour, boolean fullBright) {}

    /** What she wears now, what of her it hides, and whether something is drawn on her head (her hair tucked in under it). */
    public record Worn(List<Piece> pieces, Set<GeoCube> hidden, boolean headGear) {}

    private record Body(BodyFit fit, Map<String, Integer> boneIndex, Covers covers) {}

    /** How many fitted models, and sets of things worn, are kept per outfit: a mod handing out a new model each time does not fill memory. */
    private static final int KEPT = 128;

    private static final Map<Rig, Body> BODIES = new IdentityHashMap<>();
    private static final Map<Rig, Map<Object, FittedMesh>> MESHES = new IdentityHashMap<>();
    private static final Map<Rig, Map<List<Object>, Set<GeoCube>>> HIDDEN = new IdentityHashMap<>();
    private static final Map<ResourceLocation, Boolean> TEXTURES = new HashMap<>();
    private static HumanoidModel<?> inner, outer;

    private ArmourFits() {}

    /** Forgets everything fitted: models or textures have been reloaded. */
    public static void clear() {
        BODIES.clear();
        MESHES.clear();
        HIDDEN.clear();
        TEXTURES.clear();
        TextureMask.clear();
        inner = outer = null;
    }

    /** How a player's body maps onto hers; null if she cannot wear things. */
    public static @Nullable BodyFit fit(Rig rig) {
        Body body = body(rig);
        return body == null ? null : body.fit();
    }

    /** The rig's bone indices, in the order {@link CompanionRenderer} records bone poses; null if she cannot wear things. */
    public static @Nullable Map<String, Integer> boneIndex(Rig rig) {
        Body body = body(rig);
        return body == null ? null : body.boneIndex();
    }

    private static @Nullable Body body(Rig rig) {
        if (BODIES.containsKey(rig)) return BODIES.get(rig);
        BodyFit fit = BodyFit.of(rig);
        Body body = null;
        if (fit != null) {
            Map<String, Integer> index = new LinkedHashMap<>();
            for (String name : rig.bones().keySet()) index.put(name, index.size());
            body = new Body(fit, Map.copyOf(index), new Covers(rig, index));
        }
        BODIES.put(rig, body);
        return body;
    }

    /**
     * What she wears, fitted to her, and what of her it hides. In clothes not made to take gear ({@code Outfit#showsGear}:
     * her trader's, the companion spec, section 4) nothing is drawn on her, though it still guards her.
     */
    public static Worn worn(CompanionEntity companion, Rig rig) {
        Body body = body(rig);
        if (body == null || !companion.outfit().showsGear()) return new Worn(List.of(), Set.of(), false);
        List<Piece> pieces = new ArrayList<>();
        List<Object> key = new ArrayList<>();
        boolean headGear = false;
        for (EquipmentSlot slot : ARMOUR) headGear |= armour(companion, rig, body, slot, pieces, key) && slot == EquipmentSlot.HEAD;
        boolean faceGear = gear(companion, rig, body, pieces, key);
        key.add(faceGear);
        key.add(headGear);
        boolean ears = headGear;
        Set<GeoCube> hidden = HIDDEN.computeIfAbsent(rig, r -> kept()).computeIfAbsent(List.copyOf(key),
                k -> {
                    var covered = body.covers().hidden(coverings(pieces), ears);
                    // A fitted respirator replaces the uniform mask. A helmet or goggles alone leave it in place.
                    var cloth = rig.bone("ClothMask");
                    if (faceGear && cloth != null) covered.addAll(cloth.getCubes());
                    return covered;
                });
        return new Worn(pieces, hidden, headGear);
    }

    /** Puts the piece in {@code slot} on her, if it is armour drawn by a humanoid model; whether it did. */
    private static boolean armour(CompanionEntity companion, Rig rig, Body body, EquipmentSlot slot, List<Piece> pieces, List<Object> key) {
        ItemStack stack = companion.getItemBySlot(slot);
        if (stack.is(dev.apoc.companion.ApocCompanion.SHOP_LINING.get())) return false; // under her clothes: not drawn
        if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot) return false;
        boolean legs = slot == EquipmentSlot.LEGS;
        HumanoidModel<?> original = vanilla(legs);
        visibility(original, slot);
        Model model = ClientHooks.getArmorModel(companion, stack, slot, original);
        // GeckoLib's armour models are humanoid only in name (their parts are stand-ins; they draw themselves): not drawn on her.
        if (!(model instanceof HumanoidModel<?> humanoid) || geckoLib(model)) return false;
        FittedMesh mesh = mesh(rig, body, humanoid, slot, parts(humanoid, slot));
        key.add(mesh);
        List<Layer> layers = new ArrayList<>();
        List<TextureMask> masks = new ArrayList<>();
        ArmorMaterial material = armor.getMaterial().value();
        IClientItemExtensions extensions = IClientItemExtensions.of(stack);
        int fallback = extensions.getDefaultDyeColor(stack);
        for (int i = 0; i < material.layers().size(); i++) {
            ArmorMaterial.Layer layer = material.layers().get(i);
            int colour = extensions.getArmorLayerTintColor(stack, companion, layer, i, fallback);
            if (colour == 0) continue;
            ResourceLocation texture = ClientHooks.getArmorTexture(companion, stack, layer, legs, slot);
            layers.add(new Layer(RenderType.armorCutoutNoCull(texture), colour, false));
            key.add(texture);
            TextureMask mask = TextureMask.of(texture);
            if (mask != null) masks.add(mask);
        }
        if (stack.hasFoil()) layers.add(new Layer(RenderType.armorEntityGlint(), -1, false));
        pieces.add(new Piece(mesh, layers, masks, true));
        return true;
    }

    private static boolean geckoLib(Model model) {
        for (Class<?> c = model.getClass(); c != null; c = c.getSuperclass()) {
            if (c.getName().startsWith("software.bernie.geckolib.")) return true;
        }
        return false;
    }

    /** A map that keeps its last {@link #KEPT} entries. */
    private static <K, V> Map<K, V> kept() {
        return new LinkedHashMap<>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > KEPT;
            }
        };
    }

    private static boolean gear(CompanionEntity companion, Rig rig, Body body, List<Piece> pieces, List<Object> key) {
        boolean faceGear = false;
        Gear gear = Gear.of(companion);
        ItemStack chest = companion.getItemBySlot(EquipmentSlot.CHEST);
        String bodyFit = ApocGear.rigFit(chest);
        boolean pack = !gear.get(GearSlot.BACKPACK).isEmpty(), framed = GearLayer.framed(chest);
        for (GearSlot slot : GearSlot.values()) {
            ItemStack stack = gear.get(slot);
            if (stack.isEmpty()) continue;
            ResourceLocation item = BuiltInRegistries.ITEM.getKey(stack.getItem());
            boolean onBody = slot == GearSlot.RIG || slot == GearSlot.BACKPACK;
            String name = item.getPath() + (onBody ? bodyFit : "");
            if (!item.getNamespace().equals(ApocGear.MODID) || !GearModels.LAYERS.contains(name)) continue;
            // As on a player: a pack takes the place of a rig's rear pouch, and stands off a frame on the armour's back.
            Object worn = onBody ? List.of("gear", name, pack, framed) : List.of("gear", name);
            FittedMesh mesh = MESHES.computeIfAbsent(rig, r -> kept()).computeIfAbsent(worn, k -> {
                ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(GearLayer.layer(name));
                if (onBody) GearLayer.fitCarrier(root.getChild("body").getChild("shell"), pack, framed);
                // The reserve mask sits below the eyes. Keep the half respirator in that same lower face band.
                if (slot == GearSlot.FACE && name.equals("half_respirator") && rig.bone("ClothMask") != null) {
                    var shell = root.getChild("head").getChild("shell");
                    if (shell.hasChild("chin")) {
                        var chin = shell.getChild("chin");
                        chin.yScale = .76F;
                        chin.y += .65F;
                    }
                }
                return gearMesh(root, onBody, slot == GearSlot.BACKPACK ? body.fit().forBackpack(rig) : body.fit(), body.boneIndex());
            });
            key.add(mesh);
            String pattern = stack.get(ApocGear.PATTERN);
            // Each fit has sheets of its own, patterned ones too.
            String sheet = pattern != null && exists(ApocGear.id("textures/models/gear/" + name + "__" + pattern + ".png"))
                    ? name + "__" + pattern : name;
            ResourceLocation texture = ApocGear.id("textures/models/gear/" + sheet + ".png");
            key.add(texture);
            List<Layer> layers = new ArrayList<>();
            layers.add(new Layer(GearLayer.type(sheet, texture), -1, false));
            if (GearModels.GLOWS.contains(sheet)) layers.add(new Layer(RenderType.eyes(ApocGear.id("textures/models/gear/" + sheet + "_glow.png")), -1, true));
            TextureMask mask = TextureMask.of(texture);
            pieces.add(new Piece(mesh, layers, mask == null ? List.of() : List.of(mask), covers(slot)));
            if (slot == GearSlot.FACE) faceGear = true;
        }
        return faceGear;
    }

    /**
     * Whether what is worn in apoc-gear's {@code slot} may hide anything of hers that pokes through it: all but a backpack.
     * A backpack sits on her back and covers nothing of her (the lead, 2026-12-17: hair, chest and top, and ears are
     * hidden only under what covers them); its faces cut through her top's cubes all the same, which hid them.
     */
    public static boolean covers(GearSlot slot) {
        return slot != GearSlot.BACKPACK;
    }

    /** What of {@code pieces} may hide her cubes, for {@link Covers#hidden}. */
    public static List<Covers.Covering> coverings(List<Piece> pieces) {
        return pieces.stream().filter(Piece::covers).map(p -> new Covers.Covering(p.mesh(), p.masks())).toList();
    }

    /**
     * One of apoc-gear's pieces, from its model baked ({@code root}, a humanoid one), fitted to her: on her body (a rig,
     * a backpack) or her head (a mask, goggles); its shell at half size, as apoc-gear's layer draws it.
     */
    public static FittedMesh gearMesh(ModelPart root, boolean onBody, BodyFit fit, Map<String, Integer> boneIndex) {
        HumanoidModel<?> model = new HumanoidModel<>(root);
        ModelPart part = onBody ? model.body : model.head;
        if (part.hasChild("shell")) {
            ModelPart shell = part.getChild("shell");
            shell.xScale = shell.yScale = shell.zScale = 0.5F;
        }
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(onBody ? PlayerPart.BODY : PlayerPart.HEAD, List.of(part));
        return FittedMesh.build(parts, fit, boneIndex);
    }

    private static FittedMesh mesh(Rig rig, Body body, HumanoidModel<?> model, EquipmentSlot slot, Map<PlayerPart, List<ModelPart>> parts) {
        return MESHES.computeIfAbsent(rig, r -> kept()).computeIfAbsent(List.of(model, slot),
                k -> FittedMesh.build(parts, body.fit(), body.boneIndex()));
    }

    /** The parts of a humanoid armour model that a piece in {@code slot} is drawn on, as vanilla's armour layer has it. */
    private static Map<PlayerPart, List<ModelPart>> parts(HumanoidModel<?> model, EquipmentSlot slot) {
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        switch (slot) {
            case HEAD -> parts.put(PlayerPart.HAT, List.of(model.head, model.hat));
            case CHEST -> {
                parts.put(PlayerPart.BODY, List.of(model.body));
                parts.put(PlayerPart.RIGHT_ARM, List.of(model.rightArm));
                parts.put(PlayerPart.LEFT_ARM, List.of(model.leftArm));
            }
            case LEGS -> {
                parts.put(PlayerPart.BODY, List.of(model.body));
                parts.put(PlayerPart.RIGHT_LEG, List.of(model.rightLeg));
                parts.put(PlayerPart.LEFT_LEG, List.of(model.leftLeg));
            }
            case FEET -> {
                parts.put(PlayerPart.RIGHT_LEG, List.of(model.rightLeg));
                parts.put(PlayerPart.LEFT_LEG, List.of(model.leftLeg));
            }
            default -> {}
        }
        return parts;
    }

    /** As vanilla's armour layer shows a model's parts for a slot. */
    private static void visibility(HumanoidModel<?> model, EquipmentSlot slot) {
        model.setAllVisible(false);
        switch (slot) {
            case HEAD -> { model.head.visible = true; model.hat.visible = true; }
            case CHEST -> { model.body.visible = true; model.rightArm.visible = true; model.leftArm.visible = true; }
            case LEGS -> { model.body.visible = true; model.rightLeg.visible = true; model.leftLeg.visible = true; }
            case FEET -> { model.rightLeg.visible = true; model.leftLeg.visible = true; }
            default -> {}
        }
    }

    private static HumanoidModel<?> vanilla(boolean inner) {
        if (ArmourFits.inner == null) {
            ArmourFits.inner = new HumanoidModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER_INNER_ARMOR));
            ArmourFits.outer = new HumanoidModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR));
        }
        return inner ? ArmourFits.inner : ArmourFits.outer;
    }

    private static boolean exists(ResourceLocation texture) {
        return TEXTURES.computeIfAbsent(texture, t -> Minecraft.getInstance().getResourceManager().getResource(t).isPresent());
    }

    /** Full-bright light for a glowing layer. */
    static int light(Layer layer, int light) {
        return layer.fullBright() ? LightTexture.FULL_BRIGHT : light;
    }
}
