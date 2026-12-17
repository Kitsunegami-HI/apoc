package dev.apoc.guns.armour;

import dev.apoc.guns.ApocGuns;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A helmet or a piece of body armour: worn in its slot like vanilla armour, against bullets as its class says
 * ({@link Armours}, {@link Ballistics}), and against everything else by its own armour value. It has no vanilla
 * durability: it wears as guns do ({@link ApocGuns#WEAR}), so that nothing that mends vanilla's gets at it, and worn
 * through it stays, of no use against bullets until it is repaired.
 */
public final class ArmourItem extends ArmorItem {
    private static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, ApocGuns.MODID);
    /**
     * One material for all of them, its shares like a vanilla diamond set's, so that apoc-medical spreads a piece's armour
     * over the body as it does a vanilla piece's. Each piece gives its own armour value; none can be enchanted or repaired
     * on an anvil.
     */
    public static final Holder<ArmorMaterial> MATERIAL = MATERIALS.register("ballistic", () -> new ArmorMaterial(
            new EnumMap<>(Map.of(Type.HELMET, 3, Type.CHESTPLATE, 8, Type.LEGGINGS, 6, Type.BOOTS, 3, Type.BODY, 0)),
            0, SoundEvents.ARMOR_EQUIP_IRON, () -> Ingredient.EMPTY, List.of(new ArmorMaterial.Layer(ApocGuns.id("ballistic"))), 0, 0));
    /** Cloth headwear, camouflage gear, and tactical trousers/boots with leather/fabric equip sound. */
    public static final Holder<ArmorMaterial> CLOTH_MATERIAL = MATERIALS.register("cloth", () -> new ArmorMaterial(
            new EnumMap<>(Map.of(Type.HELMET, 3, Type.CHESTPLATE, 8, Type.LEGGINGS, 6, Type.BOOTS, 3, Type.BODY, 0)),
            0, SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.EMPTY, List.of(new ArmorMaterial.Layer(ApocGuns.id("cloth"))), 0, 0));

    private final ItemAttributeModifiers modifiers;

    /** @param armour its armour value, against all but bullets; zero for unarmoured headwear and civilian gear */
    public ArmourItem(Type type, int armour, Properties properties) {
        super(armour > 0 && type != Type.LEGGINGS && type != Type.BOOTS ? MATERIAL : CLOTH_MATERIAL, type, properties.stacksTo(1));
        modifiers = armour > 0
                ? ItemAttributeModifiers.builder()
                        .add(Attributes.ARMOR, new AttributeModifier(ResourceLocation.withDefaultNamespace("armor." + type.getName()), armour, AttributeModifier.Operation.ADD_VALUE),
                                EquipmentSlotGroup.bySlot(type.getSlot()))
                        .build()
                : ItemAttributeModifiers.EMPTY;
    }

    public static void register(IEventBus modBus) {
        MATERIALS.register(modBus);
    }

    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers() {
        return modifiers;
    }

    @Override
    public int getDefense() {
        return modifiers.modifiers().stream().mapToInt(entry -> (int) entry.modifier().amount()).sum();
    }

    /** With a pattern, the pattern's name ({@code item.apoc_guns.<item>.pattern.<pattern>}) if there is one. */
    @Override
    public Component getName(ItemStack stack) {
        String pattern = Pattern.of(stack);
        if (pattern != null) {
            String key = getDescriptionId() + ".pattern." + pattern;
            if (Language.getInstance().has(key)) return Component.translatable(key);
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String pattern = Pattern.of(stack);
        String patternDesc = pattern == null ? null : getDescriptionId() + ".pattern." + pattern + ".desc";
        if (patternDesc != null && Language.getInstance().has(patternDesc)) {
            tooltip.add(Component.translatable(patternDesc).withStyle(ChatFormatting.GRAY));
        } else if (Language.getInstance().has(getDescriptionId() + ".desc")) {
            tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        }
    }

    /** Each its own, drawn by tools/art: {@code textures/models/armor/<item>[__<pattern>].png}. */
    @Override
    public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, ArmorMaterial.Layer layer, boolean innerModel) {
        String path = BuiltInRegistries.ITEM.getKey(this).getPath();
        String pattern = Pattern.listed(stack);
        String sheet = pattern == null ? path : path + "__" + pattern;
        return ApocGuns.id("textures/models/armor/" + sheet + ".png");
    }
}
