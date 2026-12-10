package dev.apoc.medical.radiation;

import dev.apoc.medical.ApocMedical;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A piece of the hazmat suit. The four worn together keep all radiation out ({@link Radiation}); each one missing, or
 * worn through, lets a quarter in. Worn through, it is not gone: it stays, of no use until it is repaired. Placeholder
 * looks: vanilla's leather armour, dyed yellow.
 */
public final class HazmatItem extends ArmorItem {
    public static final int YELLOW = 0xFFE0BC20;
    private static final int PIECES = 4;
    private static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, ApocMedical.MODID);
    private static final ResourceLocation LEATHER = ResourceLocation.withDefaultNamespace("leather");
    /** Cloth, and no more. */
    public static final Holder<ArmorMaterial> MATERIAL = MATERIALS.register("hazmat", () -> new ArmorMaterial(
            new EnumMap<>(Map.of(Type.HELMET, 1, Type.CHESTPLATE, 2, Type.LEGGINGS, 1, Type.BOOTS, 1)),
            0, SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.of(Items.LEATHER),
            List.of(new ArmorMaterial.Layer(LEATHER, "", true), new ArmorMaterial.Layer(LEATHER, "_overlay", false)), 0, 0));

    public HazmatItem(Type type, Properties properties) {
        super(MATERIAL, type, properties.durability(type.getDurability(10)));
    }

    public static void register(IEventBus modBus) {
        MATERIALS.register(modBus);
    }

    /** It wears through, and does not break. */
    @Override
    public <T extends LivingEntity> int damageItem(ItemStack stack, int amount, @Nullable T entity, Consumer<Item> onBroken) {
        return Math.min(amount, stack.getMaxDamage() - 1 - stack.getDamageValue());
    }

    /** Whether {@code stack} is a piece that is not worn through. */
    public static boolean sound(ItemStack stack) {
        return stack.getItem() instanceof HazmatItem && stack.getDamageValue() < stack.getMaxDamage() - 1;
    }

    /** How much of the radiation around it what {@code wearer} wears lets in, 0–1. */
    public static float leak(LivingEntity wearer) {
        int sound = 0;
        for (ItemStack stack : wearer.getArmorSlots()) if (sound(stack)) sound++;
        return 1 - Math.min(sound, PIECES) / (float) PIECES;
    }
}
