package dev.apoc.medical.damage;

import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Part;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;

/**
 * Armour by body part (design doc, medical: principle 2, and parts and injuries): a hit is reduced only by the armour
 * covering the parts it lands on. The helmet covers the head; the chestplate the chest, the abdomen and both arms; the
 * leggings and the boots the legs. Armour that comes from anywhere but the four armour slots (an effect, another mod's
 * gear) covers every part.
 *
 * <p>Vanilla's numbers are made for a whole set, so a part covered by one piece alone would be poorly protected. With
 * the server config {@code [armor] fullSetEquivalent} (on by default) each part is protected as if the pieces covering
 * it were the whole set: their armour divided by the share of a set those slots carry, their toughness by the share of
 * the four slots they are. A slot's share is that of the piece worn in it, by its own material (iron: helmet 2 of 15;
 * gold: 2 of 11); for an empty slot or a piece that is not vanilla armour, a diamond set's (helmet 3, chestplate 8,
 * leggings 6, boots 3 of 20). A full set of any material then protects every part as vanilla protects the player, and
 * every missing piece leaves its parts bare. The result is held to the attributes' own limits (armour 30, toughness 20),
 * past which vanilla's formula would heal. Off, each part counts the covering pieces' armour as it is.
 *
 * <p>Only the armour reduction changes. Enchantments (Protection) and effects (Resistance) reduce the whole hit as in
 * vanilla, and every armour piece still wears as in vanilla.
 */
public final class PartArmor {
    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private PartArmor() {}

    /** The armour slots whose pieces cover {@code part}. */
    public static EquipmentSlot[] covering(Part part) {
        return switch (part) {
            case HEAD -> new EquipmentSlot[] {EquipmentSlot.HEAD};
            case CHEST, ABDOMEN, LEFT_ARM, RIGHT_ARM -> new EquipmentSlot[] {EquipmentSlot.CHEST};
            case LEFT_LEG, RIGHT_LEG -> new EquipmentSlot[] {EquipmentSlot.LEGS, EquipmentSlot.FEET};
        };
    }

    /** What each slot carries of a set when the piece in it says nothing: a vanilla diamond set's 3, 8, 6, 3 of 20. */
    static double defaultShare(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD, FEET -> 3 / 20.0;
            case CHEST -> 8 / 20.0;
            case LEGS -> 6 / 20.0;
            default -> 0;
        };
    }

    private static final ArmorItem.Type[] SET = {ArmorItem.Type.HELMET, ArmorItem.Type.CHESTPLATE, ArmorItem.Type.LEGGINGS, ArmorItem.Type.BOOTS};

    /** The share of a set {@code stack} carries in {@code slot}: by its own material if it is vanilla armour. */
    static double share(ItemStack stack, EquipmentSlot slot) {
        if (stack.getItem() instanceof ArmorItem armor) {
            Map<ArmorItem.Type, Integer> defense = armor.getMaterial().value().defense();
            int total = 0;
            for (ArmorItem.Type type : SET) total += defense.getOrDefault(type, 0);
            if (total > 0) return defense.getOrDefault(armor.getType(), 0) / (double) total;
        }
        return defaultShare(slot);
    }

    /** Armour and toughness protecting one part. */
    public record Protection(float armor, float toughness) {}

    /**
     * What protects each part of {@code entity}, by part ordinal. Read from the items in the armour slots as they are now
     * (the attribute only catches up with a change of equipment on the entity's next tick), plus every other modifier
     * on the attribute.
     */
    public static Protection[] protection(LivingEntity entity) {
        Map<EquipmentSlot, List<AttributeModifier>> armor = new EnumMap<>(EquipmentSlot.class), toughness = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            List<AttributeModifier> a = new ArrayList<>(), t = new ArrayList<>();
            entity.getItemBySlot(slot).forEachModifier(slot, (attribute, modifier) -> {
                if (is(attribute, Attributes.ARMOR)) a.add(modifier);
                else if (is(attribute, Attributes.ARMOR_TOUGHNESS)) t.add(modifier);
            });
            armor.put(slot, a);
            toughness.put(slot, t);
        }
        AttributeInstance armorAttribute = entity.getAttribute(Attributes.ARMOR), toughnessAttribute = entity.getAttribute(Attributes.ARMOR_TOUGHNESS);
        boolean scaled = MedicalConfig.fullSetEquivalent();
        Protection[] out = new Protection[Part.COUNT];
        for (Part part : Part.ALL) {
            EquipmentSlot[] slots = covering(part);
            double share = 0;
            for (EquipmentSlot slot : slots) share += share(entity.getItemBySlot(slot), slot);
            double a = partValue(armorAttribute, armor, slots, scaled && share > 0 ? 1 / share : 1);
            double t = partValue(toughnessAttribute, toughness, slots, scaled ? ARMOR_SLOTS.length / (double) slots.length : 1);
            // Held to the attributes' limits: past armour 100 vanilla's formula takes off more than the hit. Vanilla floors
            // the armour value (LivingEntity#getArmorValue); toughness it takes as it is. The scaling can land a hair
            // under a whole number.
            if (armorAttribute != null) a = armorAttribute.getAttribute().value().sanitizeValue(a);
            if (toughnessAttribute != null) t = toughnessAttribute.getAttribute().value().sanitizeValue(t);
            out[part.ordinal()] = new Protection((float) Math.floor(a + 1e-6), (float) t);
        }
        return out;
    }

    /**
     * The armour reduction of a hit of {@code damage} split by {@code shares}: each share is reduced by the armour on its
     * part, as vanilla reduces the whole hit by the whole armour. Writes into {@code landed} where the damage that gets
     * through lands, as shares again (left as {@code shares} when nothing gets through).
     */
    public static float reduction(LivingEntity entity, DamageSource source, float damage, float[] shares, float[] landed) {
        if (!(damage > 0)) {
            System.arraycopy(shares, 0, landed, 0, Part.COUNT);
            return 0;
        }
        Protection[] protection = protection(entity);
        float through = 0;
        for (int i = 0; i < Part.COUNT; i++) {
            if (!(shares[i] > 0)) {
                landed[i] = 0;
                continue;
            }
            Protection p = protection[i];
            landed[i] = shares[i] * CombatRules.getDamageAfterAbsorb(entity, damage, source, p.armor(), p.toughness());
            through += landed[i];
        }
        if (through > 0) {
            for (int i = 0; i < Part.COUNT; i++) landed[i] /= through;
        } else {
            System.arraycopy(shares, 0, landed, 0, Part.COUNT);
        }
        return damage - through;
    }

    /**
     * Per-part independent armour reduction for {@link dev.apoc.medical.MedicalTags#HITS_EACH_PART}: {@code damage} is
     * applied independently to each exposed part ({@code exposure[i] > 0}), reduced by that part's armour. Writes
     * normalized post-armour distribution shares into {@code landed}, and returns {@code damage - meanThrough} so the
     * container stays at single-hit scale for vanilla armour durability, enchantments and Resistance.
     */
    public static float reductionEachPart(LivingEntity entity, DamageSource source, float damage, float[] exposure, float[] landed) {
        float count = 0.0F;
        for (int i = 0; i < Part.COUNT; i++) count += exposure[i];
        if (count <= 0.0F) count = 1.0F;
        if (!(damage > 0)) {
            for (int i = 0; i < Part.COUNT; i++) landed[i] = exposure[i] / count;
            return 0;
        }
        Protection[] protection = protection(entity);
        float totalThrough = 0.0F;
        for (int i = 0; i < Part.COUNT; i++) {
            if (!(exposure[i] > 0)) {
                landed[i] = 0;
                continue;
            }
            Protection p = protection[i];
            landed[i] = exposure[i] * CombatRules.getDamageAfterAbsorb(entity, damage * exposure[i], source, p.armor(), p.toughness());
            totalThrough += landed[i];
        }
        if (totalThrough > 0) {
            for (int i = 0; i < Part.COUNT; i++) landed[i] /= totalThrough;
        } else {
            for (int i = 0; i < Part.COUNT; i++) landed[i] = exposure[i] / count;
        }
        return damage - (totalThrough / count);
    }

    /**
     * The attribute's value counting, of the four armour slots, only the pieces in {@code slots}, with what those pieces
     * add multiplied by {@code scale}. Modifiers from anywhere else always count.
     */
    private static double partValue(AttributeInstance instance, Map<EquipmentSlot, List<AttributeModifier>> bySlot, EquipmentSlot[] slots, double scale) {
        if (instance == null) return 0;
        Set<ResourceLocation> fromSlots = new HashSet<>();
        bySlot.values().forEach(list -> list.forEach(m -> fromSlots.add(m.id())));
        List<AttributeModifier> others = new ArrayList<>();
        for (AttributeModifier m : instance.getModifiers()) if (!fromSlots.contains(m.id())) others.add(m);
        List<AttributeModifier> withCovering = new ArrayList<>(others);
        for (EquipmentSlot slot : slots) withCovering.addAll(bySlot.get(slot));
        double bare = value(instance, others), covered = value(instance, withCovering);
        return bare + (covered - bare) * scale;
    }

    /** The attribute's value as vanilla works it out ({@code AttributeInstance#calculateValue}), from these modifiers. */
    static double value(AttributeInstance instance, Collection<AttributeModifier> modifiers) {
        double base = instance.getBaseValue();
        for (AttributeModifier m : modifiers) if (m.operation() == AttributeModifier.Operation.ADD_VALUE) base += m.amount();
        double total = base;
        for (AttributeModifier m : modifiers) if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) total += base * m.amount();
        for (AttributeModifier m : modifiers) if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) total *= 1 + m.amount();
        return instance.getAttribute().value().sanitizeValue(total);
    }

    private static boolean is(Holder<Attribute> attribute, Holder<Attribute> wanted) {
        return attribute.value() == wanted.value();
    }
}
