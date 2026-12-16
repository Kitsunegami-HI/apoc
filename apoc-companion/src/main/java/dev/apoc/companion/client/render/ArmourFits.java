package dev.apoc.companion.client.render;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.fit.BodyFit;
import dev.apoc.companion.client.fit.Covers;
import dev.apoc.companion.client.fit.FittedMesh;
import dev.apoc.companion.client.fit.PlayerPart;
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

    /** A piece as drawn: its mesh and, for each texture laid on it, the render type and tint. */
    public record Piece(FittedMesh mesh, List<Layer> layers) {}

    public record Layer(RenderType type, int colour, boolean fullBright) {}

    /** What she wears now and what of her it hides. */
    public record Worn(List<Piece> pieces, Set<GeoCube> hidden) {}

    private record Body(BodyFit fit, Map<String, Integer> boneIndex, Covers covers) {}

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
        inner = outer = null;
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

    public static Worn worn(CompanionEntity companion, Rig rig) {
        Body body = body(rig);
        if (body == null) return new Worn(List.of(), Set.of());
        List<Piece> pieces = new ArrayList<>();
        List<Object> key = new ArrayList<>();
        for (EquipmentSlot slot : ARMOUR) armour(companion, rig, body, slot, pieces, key);
        gear(companion, rig, body, pieces, key);
        boolean headGear = !companion.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
        key.add(headGear);
        Set<GeoCube> hidden = HIDDEN.computeIfAbsent(rig, r -> new HashMap<>()).computeIfAbsent(List.copyOf(key),
                k -> body.covers().hidden(pieces.stream().map(Piece::mesh).toList(), headGear));
        return new Worn(pieces, hidden);
    }

    private static void armour(CompanionEntity companion, Rig rig, Body body, EquipmentSlot slot, List<Piece> pieces, List<Object> key) {
        ItemStack stack = companion.getItemBySlot(slot);
        if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot) return;
        boolean legs = slot == EquipmentSlot.LEGS;
        HumanoidModel<?> original = vanilla(legs);
        visibility(original, slot);
        Model model = ClientHooks.getArmorModel(companion, stack, slot, original);
        if (!(model instanceof HumanoidModel<?> humanoid)) return;
        FittedMesh mesh = mesh(rig, body, humanoid, slot, parts(humanoid, slot));
        key.add(mesh);
        List<Layer> layers = new ArrayList<>();
        ArmorMaterial material = armor.getMaterial().value();
        IClientItemExtensions extensions = IClientItemExtensions.of(stack);
        int fallback = extensions.getDefaultDyeColor(stack);
        for (int i = 0; i < material.layers().size(); i++) {
            ArmorMaterial.Layer layer = material.layers().get(i);
            int colour = extensions.getArmorLayerTintColor(stack, companion, layer, i, fallback);
            if (colour == 0) continue;
            ResourceLocation texture = ClientHooks.getArmorTexture(companion, stack, layer, legs, slot);
            layers.add(new Layer(RenderType.armorCutoutNoCull(texture), colour, false));
        }
        if (stack.hasFoil()) layers.add(new Layer(RenderType.armorEntityGlint(), -1, false));
        pieces.add(new Piece(mesh, layers));
    }

    private static void gear(CompanionEntity companion, Rig rig, Body body, List<Piece> pieces, List<Object> key) {
        Gear gear = Gear.of(companion);
        String bodyFit = ApocGear.rigFit(companion.getItemBySlot(EquipmentSlot.CHEST));
        for (GearSlot slot : GearSlot.values()) {
            ItemStack stack = gear.get(slot);
            if (stack.isEmpty()) continue;
            ResourceLocation item = BuiltInRegistries.ITEM.getKey(stack.getItem());
            boolean onBody = slot == GearSlot.RIG || slot == GearSlot.BACKPACK;
            String name = item.getPath() + (onBody ? bodyFit : "");
            if (!item.getNamespace().equals(ApocGear.MODID) || !GearModels.LAYERS.contains(name)) continue;
            FittedMesh mesh = MESHES.computeIfAbsent(rig, r -> new HashMap<>()).computeIfAbsent("gear:" + name, k -> {
                HumanoidModel<?> model = new HumanoidModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(GearLayer.layer(name)));
                ModelPart part = onBody ? model.body : model.head;
                if (part.hasChild("shell")) {
                    ModelPart shell = part.getChild("shell");
                    shell.xScale = shell.yScale = shell.zScale = 0.5F;
                }
                Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
                parts.put(onBody ? PlayerPart.BODY : PlayerPart.HEAD, List.of(part));
                return FittedMesh.build(parts, body.fit(), body.boneIndex());
            });
            key.add(mesh);
            String pattern = stack.get(ApocGear.PATTERN);
            String sheet = pattern != null && exists(ApocGear.id("textures/models/gear/" + item.getPath() + "__" + pattern + ".png"))
                    ? item.getPath() + "__" + pattern : name;
            List<Layer> layers = new ArrayList<>();
            layers.add(new Layer(RenderType.armorCutoutNoCull(ApocGear.id("textures/models/gear/" + sheet + ".png")), -1, false));
            if (GearModels.GLOWS.contains(sheet)) layers.add(new Layer(RenderType.eyes(ApocGear.id("textures/models/gear/" + sheet + "_glow.png")), -1, true));
            pieces.add(new Piece(mesh, layers));
        }
    }

    private static FittedMesh mesh(Rig rig, Body body, HumanoidModel<?> model, EquipmentSlot slot, Map<PlayerPart, List<ModelPart>> parts) {
        return MESHES.computeIfAbsent(rig, r -> new HashMap<>()).computeIfAbsent(List.of(model, slot),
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
