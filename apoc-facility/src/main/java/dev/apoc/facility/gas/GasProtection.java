package dev.apoc.facility.gas;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.service.GearQuery;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * How much toxic gas a piece worn on the head or face keeps out (0..1): data map {@code apoc_facility:gas_protection},
 * {@code {"protection": 1.0, "filter": true}}. Full four-piece suits in {@code #apoc_facility:gas_suits} block 100% of
 * exposure without consuming mask filters. With {@code filter: true}, durability is the filter cartridge and stops at
 * {@code maxDamage} without breaking the mask item.
 */
public record GasProtection(float protection, boolean filter) {
    public static final Codec<GasProtection> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0, 1).fieldOf("protection").forGetter(GasProtection::protection),
            Codec.BOOL.optionalFieldOf("filter", false).forGetter(GasProtection::filter)
    ).apply(i, GasProtection::new));

    public static final DataMapType<Item, GasProtection> TYPE =
            DataMapType.builder(ApocFacility.id("gas_protection"), Registries.ITEM, CODEC).build();

    public static final TagKey<Item> GAS_SUITS = ItemTags.create(ApocFacility.id("gas_suits"));

    private static final EquipmentSlot[] ARMOR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static @Nullable Map<Item, GasProtection> testMasks;
    private static @Nullable Set<Item> testSuits;
    private static @Nullable GearQuery testGearQuery;

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterDataMapTypesEvent event) -> event.register(TYPE));
    }

    /** Overrides lookup tables inside single-mod GameTests without altering gameplay data tags. */
    public static void overrideForTest(
            @Nullable Map<Item, GasProtection> masks,
            @Nullable Set<Item> suits,
            @Nullable GearQuery gearQuery) {
        testMasks = masks;
        testSuits = suits;
        testGearQuery = gearQuery;
    }

    public static void clearTestOverrides() {
        testMasks = null;
        testSuits = null;
        testGearQuery = null;
    }

    private static @Nullable GasProtection dataOf(ItemStack stack) {
        if (stack.isEmpty()) return null;
        if (testMasks != null) return testMasks.get(stack.getItem());
        return stack.getItemHolder().getData(TYPE);
    }

    private static boolean isSuitPiece(ItemStack stack) {
        if (stack.isEmpty()) return false;
        boolean tagged = testSuits != null ? testSuits.contains(stack.getItem()) : stack.is(GAS_SUITS);
        if (!tagged) return false;
        return !stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage() - 1;
    }

    /** True when all four armor slots hold intact pieces of {@code #apoc_facility:gas_suits}. */
    public static boolean wearsGasSuit(LivingEntity entity) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!isSuitPiece(entity.getItemBySlot(slot))) return false;
        }
        return true;
    }

    /** True when a filtered mask's durability cartridge is depleted. */
    public static boolean spent(ItemStack stack) {
        if (stack.has(DataComponents.UNBREAKABLE)) return false;
        return !stack.isDamageableItem() || stack.getDamageValue() >= stack.getMaxDamage();
    }

    /** Current gas protection share (0..1) of {@code stack}, accounting for depleted filters. */
    public static float now(ItemStack stack) {
        if (stack.isEmpty()) return 0.0F;
        GasProtection own = dataOf(stack);
        if (own == null || (own.filter() && spent(stack))) return 0.0F;
        return own.protection();
    }

    /**
     * Evaluates gas protection across a full gas suit, {@code EquipmentSlot.HEAD}, and {@code GearQuery.FACE}. When
     * {@code spendFilter} is true, consumes 1 durability point on the chosen filtered mask without breaking it.
     */
    public static float protect(LivingEntity entity, boolean spendFilter) {
        if (wearsGasSuit(entity)) return 1.0F;
        GearQuery gear = testGearQuery != null ? testGearQuery : GearQuery.get();
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        ItemStack face = gear.worn(entity).get(GearQuery.FACE);
        float pHead = now(head);
        float pFace = now(face);
        float best;
        ItemStack chosen;
        boolean fromFace;
        if (pFace >= pHead && pFace > 0.0F) {
            best = pFace;
            chosen = face;
            fromFace = true;
        } else if (pHead > 0.0F) {
            best = pHead;
            chosen = head;
            fromFace = false;
        } else {
            return 0.0F;
        }
        if (spendFilter) {
            GasProtection own = dataOf(chosen);
            if (own != null && own.filter() && !chosen.has(DataComponents.UNBREAKABLE) && chosen.isDamageableItem()) {
                chosen.setDamageValue(Math.min(chosen.getMaxDamage(), chosen.getDamageValue() + 1));
                if (fromFace) gear.changed(entity);
            }
        }
        return best;
    }
}
